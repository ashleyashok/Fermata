package me.aap.fermata.addon.stremio;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import me.aap.fermata.addon.stremio.torrent.TorrentEngine;
import me.aap.utils.app.App;
import me.aap.utils.log.Log;

/**
 * Downloads Stremio streams (HTTP/debrid or torrent) for offline playback, e.g. before a road
 * trip. Downloads run one at a time in a foreground service, wait for Wi-Fi unless that's
 * turned off, survive app restarts, and HTTP downloads resume where they stopped.
 */
final class DownloadManager {
	enum State {QUEUED, RUNNING, WAITING_WIFI, DONE, FAILED}

	interface Listener {
		void progress(Download d);

		/** listChanged: a download was added or removed (the Downloads folder may appear/disappear). */
		void changed(boolean listChanged);
	}

	static final class Download {
		final String key;
		final Video video;
		final String title;
		final String album;
		final JSONObject stream;
		volatile State state = State.QUEUED;
		volatile long size;
		volatile long done;
		volatile int peers = -1;
		@Nullable
		volatile String file;
		@Nullable
		volatile String error;

		Download(String key, Video video, String title, String album, JSONObject stream) {
			this.key = key;
			this.video = video;
			this.title = title;
			this.album = album;
			this.stream = stream;
		}

		boolean isTorrent() {
			return !stream.optString("url", "").startsWith("http");
		}

		int percent() {
			return (size > 0) ? (int) Math.min(100, done * 100 / size) : 0;
		}

		JSONObject toJson() throws Exception {
			return new JSONObject().put("key", key).put("video", video.toJson()).put("title", title)
					.put("album", album).put("stream", stream).put("state", state.name()).put("size", size)
					.put("done", done).put("file", file).put("error", error);
		}

		static Download fromJson(JSONObject o) {
			Download d = new Download(o.optString("key"), Video.fromJson(o.optJSONObject("video")),
					o.optString("title"), o.optString("album"), o.optJSONObject("stream"));
			try {
				d.state = State.valueOf(o.optString("state", "QUEUED"));
			} catch (IllegalArgumentException ex) {
				d.state = State.QUEUED;
			}
			// An app restart interrupts a running download; it will continue from the queue.
			if ((d.state == State.RUNNING) || (d.state == State.WAITING_WIFI)) d.state = State.QUEUED;
			d.size = o.optLong("size");
			d.done = o.optLong("done");
			String f = o.optString("file", "");
			d.file = (f.isEmpty() || "null".equals(f)) ? null : f;
			String e = o.optString("error", "");
			d.error = (e.isEmpty() || "null".equals(e)) ? null : e;
			return d;
		}
	}

	private static final long FREE_SPACE_MARGIN = 100L * 1024 * 1024;
	private static final long PROGRESS_INTERVAL = 1500;
	private static DownloadManager instance;
	private final SharedPreferences prefs;
	private final File dir;
	private final List<Download> list = new ArrayList<>();
	private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Stremio-Download");
		t.setDaemon(true);
		return t;
	});
	@Nullable
	private volatile Listener listener;
	@Nullable
	private volatile DownloadService service;
	@Nullable
	private volatile Download current;
	private volatile boolean cancelCurrent;
	private boolean running;

	private DownloadManager(Context ctx) {
		prefs = ctx.getSharedPreferences("stremio_downloads", Context.MODE_PRIVATE);
		File ext = ctx.getExternalFilesDir("stremio-downloads");
		dir = (ext != null) ? ext : new File(ctx.getFilesDir(), "stremio-downloads");
		//noinspection ResultOfMethodCallIgnored
		dir.mkdirs();
		try {
			JSONArray arr = new JSONArray(prefs.getString("list", "[]"));
			for (int i = 0; i < arr.length(); i++) {
				JSONObject o = arr.optJSONObject(i);
				if (o != null) list.add(Download.fromJson(o));
			}
		} catch (Exception ex) {
			Log.e(ex, "Failed to load Stremio downloads");
		}
	}

	static synchronized DownloadManager get() {
		if (instance == null) instance = new DownloadManager(App.get());
		return instance;
	}

	void setListener(@Nullable Listener l) {
		listener = l;
	}

	boolean isWifiOnly() {
		return prefs.getBoolean("wifi_only", true);
	}

	void setWifiOnly(boolean wifiOnly) {
		prefs.edit().putBoolean("wifi_only", wifiOnly).apply();
	}

	synchronized boolean hasDownloads() {
		return !list.isEmpty();
	}

	synchronized List<Download> getAll() {
		return new ArrayList<>(list);
	}

	@Nullable
	synchronized Download find(String key) {
		for (Download d : list) if (d.key.equals(key)) return d;
		return null;
	}

	/** Queues a stream; queuing the same stream again retries it if it failed. */
	Download enqueue(StreamItem s) {
		String key = key(s.getId());
		Download d;
		boolean added = false;
		synchronized (this) {
			d = find(key);
			if (d == null) {
				d = new Download(key, s.video, s.getName(), s.getParent().getName(), s.stream);
				list.add(d);
				added = true;
			} else if (d.state == State.FAILED) {
				d.state = State.QUEUED;
				d.error = null;
			}
			save();
		}
		notifyChanged(added);
		start();
		return d;
	}

	/** Queues a failed download again. */
	void retry(String key) {
		Download d = find(key);
		if ((d == null) || (d.state != State.FAILED)) return;
		d.state = State.QUEUED;
		d.error = null;
		saveAndNotify(d, false);
		start();
	}

	/** Cancels (if running) and deletes a download and its file. */
	void remove(String key) {
		Download d;
		synchronized (this) {
			d = find(key);
			if (d == null) return;
			list.remove(d);
			if (current == d) cancelCurrent = true;
			save();
		}
		deleteFiles(d);
		notifyChanged(true);
	}

	/** Restarts unfinished downloads after the app was closed. */
	void resumePending() {
		synchronized (this) {
			boolean pending = false;
			for (Download d : list) if (d.state == State.QUEUED) pending = true;
			if (!pending) return;
		}
		start();
	}

	private void start() {
		synchronized (this) {
			if (running) return;
			running = true;
		}
		try {
			Context ctx = App.get();
			ContextCompat.startForegroundService(ctx, new Intent(ctx, DownloadService.class));
		} catch (Exception ex) {
			// E.g. not allowed to start a foreground service from the background; retried later.
			Log.w(ex, "Failed to start Stremio downloads");
			synchronized (this) {
				running = false;
			}
		}
	}

	/** Called by the service once it's in the foreground. */
	void serviceStarted(DownloadService svc) {
		service = svc;
		worker.execute(this::runQueue);
	}

	private void runQueue() {
		for (; ; ) {
			Download d;
			synchronized (this) {
				d = null;
				for (Download x : list) {
					if (x.state == State.QUEUED) {
						d = x;
						break;
					}
				}
				if (d == null) {
					running = false;
					current = null;
					DownloadService svc = service;
					service = null;
					if (svc != null) svc.finish();
					return;
				}
				current = d;
				cancelCurrent = false;
			}
			process(d);
		}
	}

	private void process(Download d) {
		d.state = State.RUNNING;
		d.error = null;
		saveAndNotify(d, false);

		try {
			File out = d.isTorrent() ? downloadTorrent(d) : downloadHttp(d);
			d.file = out.getAbsolutePath();
			d.done = d.size = out.length();
			d.state = State.DONE;
		} catch (CancellationException ex) {
			deleteFiles(d); // Removed by the user; delete anything written since.
			return;
		} catch (Throwable ex) {
			Log.e(ex, "Stremio download failed: ", d.title);
			d.state = State.FAILED;
			d.error = (ex.getLocalizedMessage() != null) ? ex.getLocalizedMessage() : ex.toString();
		}

		synchronized (this) {
			if (!list.contains(d)) return;
		}
		saveAndNotify(d, false);
	}

	// ---- HTTP (direct and debrid links) ----

	private File downloadHttp(Download d) throws Exception {
		String url = d.stream.optString("url");
		String ua = StreamItem.userAgent(d.stream);
		File folder = new File(dir, d.key);
		//noinspection ResultOfMethodCallIgnored
		folder.mkdirs();
		File out = new File(folder, fileName(d, url));

		for (int attempt = 0; ; attempt++) {
			waitForNetwork(d);
			long have = out.isFile() ? out.length() : 0;
			HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
			try {
				c.setConnectTimeout(20000);
				c.setReadTimeout(60000);
				c.setInstanceFollowRedirects(true);
				c.setRequestProperty("User-Agent", (ua != null) ? ua : StremioApi.UA);
				if (have > 0) c.setRequestProperty("Range", "bytes=" + have + '-');

				int code = c.getResponseCode();
				if ((code == 416) && (have > 0)) return out; // Already complete.
				if (code >= 400) throw new IOException("HTTP " + code + " from " + StremioApi.hostOf(url));
				boolean append = (code == 206) && (have > 0);
				if (!append) have = 0;
				long len = c.getContentLengthLong();
				d.size = (len > 0) ? have + len : 0;
				if ((len > 0) && (folder.getUsableSpace() < len + FREE_SPACE_MARGIN)) {
					throw new IOException("Not enough free space for " + (len >> 20) + " MB");
				}

				try (InputStream in = c.getInputStream();
						 OutputStream os = new FileOutputStream(out, append)) {
					byte[] buf = new byte[64 * 1024];
					long last = 0;
					d.done = have;
					for (int n; (n = in.read(buf)) != -1; ) {
						os.write(buf, 0, n);
						d.done += n;
						checkCancelled();
						long now = System.currentTimeMillis();
						if (now - last > PROGRESS_INTERVAL) {
							last = now;
							notifyProgress(d);
							if (mustWaitForWifi()) throw new WifiLostException();
						}
					}
				}
				if ((d.size > 0) && (d.done < d.size)) throw new IOException("Connection closed early");
				return out;
			} catch (CancellationException ex) {
				throw ex;
			} catch (WifiLostException ex) {
				attempt = -1; // Not a failure: wait for Wi-Fi and resume.
			} catch (IOException ex) {
				if (attempt >= 4) throw ex;
				Log.w(ex, "Stremio download interrupted, retrying: ", d.title);
				//noinspection BusyWait
				Thread.sleep(5000L * (attempt + 1));
			} finally {
				c.disconnect();
			}
		}
	}

	private static String fileName(Download d, String url) {
		String name = StreamItem.filename(d.stream, null);
		if (name == null) {
			String path = url;
			int q = path.indexOf('?');
			if (q >= 0) path = path.substring(0, q);
			String last = path.substring(path.lastIndexOf('/') + 1);
			name = last.matches(".+\\.(mkv|mp4|avi|mov|webm|m4v|ts)$") ? last : d.title + ".mp4";
		}
		name = name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
		return name.isEmpty() ? "video.mp4" : name;
	}

	// ---- Torrent ----

	private File downloadTorrent(Download d) throws Exception {
		String hash = d.stream.optString("infoHash").toLowerCase(Locale.ROOT);
		int idx = d.stream.optInt("fileIdx", -1);
		return TorrentEngine.get().downloadFile(hash, idx, StreamItem.trackers(d.stream),
				new File(dir, d.key), new TorrentEngine.DownloadCallback() {
					private long last;

					@Override
					public void progress(long done, long total, int peers) {
						d.done = done;
						d.size = total;
						d.peers = peers;
						long now = System.currentTimeMillis();
						if (now - last > PROGRESS_INTERVAL) {
							last = now;
							notifyProgress(d);
						}
					}

					@Override
					public boolean isCancelled() {
						return cancelCurrent;
					}

					@Override
					public boolean shouldPause() {
						boolean wait = mustWaitForWifi();
						State st = wait ? State.WAITING_WIFI : State.RUNNING;
						if (d.state != st) {
							d.state = st;
							notifyProgress(d);
						}
						return wait;
					}
				});
	}

	// ---- Helpers ----

	private void waitForNetwork(Download d) throws InterruptedException {
		while (mustWaitForWifi()) {
			checkCancelled();
			if (d.state != State.WAITING_WIFI) {
				d.state = State.WAITING_WIFI;
				notifyProgress(d);
			}
			//noinspection BusyWait
			Thread.sleep(10000);
		}
		if (d.state != State.RUNNING) {
			d.state = State.RUNNING;
			notifyProgress(d);
		}
	}

	private boolean mustWaitForWifi() {
		if (!isWifiOnly()) return false;
		ConnectivityManager cm = (ConnectivityManager) App.get().getSystemService(Context.CONNECTIVITY_SERVICE);
		return (cm == null) || cm.isActiveNetworkMetered();
	}

	private void checkCancelled() {
		if (cancelCurrent) throw new CancellationException();
	}

	private void deleteFiles(Download d) {
		deleteRecursive(new File(dir, d.key));
	}

	private static void deleteRecursive(File f) {
		File[] children = f.listFiles();
		if (children != null) for (File c : children) deleteRecursive(c);
		//noinspection ResultOfMethodCallIgnored
		f.delete();
	}

	private static String key(String streamId) {
		try {
			byte[] h = MessageDigest.getInstance("SHA-1").digest(streamId.getBytes(StandardCharsets.UTF_8));
			StringBuilder sb = new StringBuilder();
			for (int i = 0; i < 8; i++) sb.append(String.format(Locale.ROOT, "%02x", h[i]));
			return sb.toString();
		} catch (Exception ex) {
			return Integer.toHexString(streamId.hashCode());
		}
	}

	private synchronized void save() {
		JSONArray arr = new JSONArray();
		for (Download d : list) {
			try {
				arr.put(d.toJson());
			} catch (Exception ex) {
				Log.e(ex, "Failed to save download ", d.title);
			}
		}
		prefs.edit().putString("list", arr.toString()).apply();
	}

	private void saveAndNotify(Download d, boolean listChanged) {
		save();
		notifyProgress(d);
		notifyChanged(listChanged);
	}

	private void notifyProgress(Download d) {
		DownloadService svc = service;
		if (svc != null) svc.update(d);
		Listener l = listener;
		if (l != null) App.get().getHandler().post(() -> l.progress(d));
	}

	private void notifyChanged(boolean listChanged) {
		Listener l = listener;
		if (l != null) App.get().getHandler().post(() -> l.changed(listChanged));
	}

	private static final class WifiLostException extends Exception {
	}
}
