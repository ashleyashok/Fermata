package me.aap.fermata.addon.stremio;

import static me.aap.utils.async.Completed.completed;

import androidx.annotation.Nullable;

import org.json.JSONObject;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import me.aap.utils.async.FutureSupplier;
import me.aap.utils.log.Log;

/**
 * The signed-in account's Stremio library (datastore collection "libraryItem"): it holds the
 * watch progress behind Stremio's "Continue watching", so positions sync between this app,
 * the Stremio apps and the web.
 */
final class StremioLibrary {
	private static final long TTL = TimeUnit.MINUTES.toMillis(5);
	private static final DateTimeFormatter TIME =
			DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT)
					.withZone(ZoneOffset.UTC);
	private final StremioRootItem root;
	private volatile Map<String, JSONObject> items = Collections.emptyMap();
	private volatile long loadedAt;
	@Nullable
	private FutureSupplier<Map<String, JSONObject>> loading;

	StremioLibrary(StremioRootItem root) {
		this.root = root;
	}

	FutureSupplier<Map<String, JSONObject>> load(boolean force) {
		String key = root.getAuthKey();
		if (key.isEmpty()) return completed(Collections.emptyMap());

		synchronized (this) {
			if (!force && (System.currentTimeMillis() - loadedAt < TTL)) return completed(items);
			if ((loading != null) && !loading.isDone()) return loading;
			return loading = StremioApi.library(key).map(arr -> {
				Map<String, JSONObject> map = new HashMap<>(arr.length() * 2);
				for (int i = 0; i < arr.length(); i++) {
					JSONObject o = arr.optJSONObject(i);
					if (o != null) map.put(o.optString("_id"), o);
				}
				items = map;
				loadedAt = System.currentTimeMillis();
				return map;
			}).ifFail(err -> {
				Log.w(err, "Failed to load the Stremio library");
				return items;
			});
		}
	}

	void clear() {
		synchronized (this) {
			items = Collections.emptyMap();
			loadedAt = 0;
		}
	}

	@Nullable
	JSONObject get(String metaId) {
		return items.get(metaId);
	}

	/** Titles with a saved position, most recently watched first (Stremio's own rule). */
	List<JSONObject> continueWatching() {
		List<JSONObject> list = new ArrayList<>();
		for (JSONObject o : items.values()) {
			if ("other".equals(o.optString("type"))) continue;
			if (o.optBoolean("removed") && !o.optBoolean("temp")) continue;
			JSONObject st = o.optJSONObject("state");
			if ((st != null) && (st.optLong("timeOffset") > 0)) list.add(o);
		}
		list.sort((a, b) -> Long.compare(lastWatched(b), lastWatched(a)));
		return list;
	}

	/** Case-insensitive title match, preferring exact matches and recently watched titles. */
	@Nullable
	JSONObject findByName(String name) {
		String n = name.trim().toLowerCase(Locale.ROOT);
		if (n.isEmpty()) return null;
		JSONObject best = null;
		boolean bestExact = false;
		for (JSONObject o : items.values()) {
			if (o.optBoolean("removed") && !o.optBoolean("temp")) continue;
			String t = o.optString("name").toLowerCase(Locale.ROOT);
			boolean exact = t.equals(n);
			if (!exact && !t.contains(n)) continue;
			if ((best == null) || (exact && !bestExact) ||
					((exact == bestExact) && (lastWatched(o) > lastWatched(best)))) {
				best = o;
				bestExact = exact;
			}
		}
		return best;
	}

	/** The last video watched for this title (the episode id for series). */
	static String lastVideoId(JSONObject item) {
		JSONObject st = item.optJSONObject("state");
		String v = (st == null) ? "" : st.optString("video_id", "");
		return (v.isEmpty() || "null".equals(v)) ? item.optString("_id") : v;
	}

	/**
	 * The position to resume from: Stremio's, when it is for this video and newer than the
	 * position saved on this device.
	 */
	long resumePosition(Video v, long local, long localTime) {
		JSONObject it = items.get(v.metaId);
		if ((it == null) || !v.videoId.equals(lastVideoId(it))) return local;
		if (time(it.optString("_mtime")) <= localTime) return local;
		JSONObject st = it.optJSONObject("state");
		long off = (st == null) ? 0 : st.optLong("timeOffset");
		return (off > 0) ? off : local;
	}

	/** Saves progress to the Stremio account; called when playback pauses, stops or ends. */
	void update(Video v, long position, long duration, boolean finished) {
		String key = root.getAuthKey();
		if (key.isEmpty() || "tv".equals(v.type)) return;

		try {
			String now = TIME.format(Instant.now());
			JSONObject old = items.get(v.metaId);
			JSONObject it = (old != null) ? new JSONObject(old.toString()) : new JSONObject()
					.put("_id", v.metaId).put("name", v.name).put("type", v.type)
					.put("poster", (v.poster != null) ? v.poster : "").put("posterShape", "poster")
					// Like Stremio: played but not added to the library shows in Continue watching only.
					.put("removed", true).put("temp", true).put("_ctime", now)
					.put("behaviorHints", new JSONObject());

			JSONObject st = it.optJSONObject("state");
			if (st == null) st = new JSONObject();
			boolean sameVideo = v.videoId.equals(st.optString("video_id", ""));
			for (String n : new String[]{"timeWatched", "timeOffset", "overallTimeWatched", "timesWatched",
					"flaggedWatched", "duration"}) {
				if (!st.has(n)) st.put(n, 0);
			}
			if (!sameVideo) st.put("timeWatched", 0);

			st.put("lastWatched", now).put("video_id", v.videoId);
			if (duration > 0) st.put("duration", duration);
			if (finished) {
				st.put("timeOffset", 0).put("timesWatched", st.optInt("timesWatched") + 1);
				if (v.isMovie()) st.put("flaggedWatched", 1);
			} else {
				st.put("timeOffset", Math.max(0, position));
				st.put("timeWatched", Math.max(st.optLong("timeWatched"), position));
			}
			it.put("state", st).put("_mtime", now);

			Map<String, JSONObject> map = new HashMap<>(items);
			map.put(v.metaId, it);
			items = map;
			StremioApi.libraryPut(key, it).onFailure(err ->
					Log.w(err, "Failed to save progress to the Stremio library"));
		} catch (Exception ex) {
			Log.w(ex, "Failed to update the Stremio library");
		}
	}

	private static long lastWatched(JSONObject o) {
		JSONObject st = o.optJSONObject("state");
		long t = (st == null) ? 0 : time(st.optString("lastWatched"));
		return (t != 0) ? t : time(o.optString("_mtime"));
	}

	static long time(@Nullable String iso) {
		if ((iso == null) || iso.isEmpty() || "null".equals(iso)) return 0;
		try {
			return Instant.parse(iso).toEpochMilli();
		} catch (Exception ex) {
			return 0;
		}
	}
}
