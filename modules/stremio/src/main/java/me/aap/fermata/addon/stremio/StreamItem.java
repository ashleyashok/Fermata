package me.aap.fermata.addon.stremio;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import me.aap.fermata.addon.stremio.torrent.TorrentFile;
import me.aap.fermata.addon.stremio.torrent.TorrentFileSystem;
import me.aap.fermata.media.lib.DefaultMediaLib;
import me.aap.fermata.media.lib.MediaLib.BrowsableItem;
import me.aap.fermata.media.lib.MediaLib.Item;
import me.aap.utils.async.FutureSupplier;
import me.aap.utils.vfs.VirtualResource;
import me.aap.utils.vfs.generic.GenericFileSystem;

/**
 * A playable Stremio stream: either a direct HTTP(S) URL (including debrid links) or a
 * torrent (infoHash + fileIdx) served through the embedded torrent engine.
 */
final class StreamItem extends StremioPlayable {
	static final String SCHEME = "stremiot";
	/** The add-on's stream object, kept for downloads. */
	final JSONObject stream;
	@Nullable
	private final String userAgent;

	private StreamItem(String id, BrowsableItem parent, VirtualResource res, Video video, String name,
										 String details, JSONObject stream) {
		super(id, parent, res, video, name, details, stream.optJSONObject("behaviorHints"));
		this.stream = stream;
		this.userAgent = userAgent(stream);
	}

	static FutureSupplier<List<Item>> list(StremioBrowsable parent, Video v) {
		StremioRootItem root = parent.getStremioRoot();
		return StremioApi.streams(root.streamAddons(v.type, v.videoId), v.type, v.videoId)
				.map(entries -> {
					List<Item> items = new ArrayList<>(entries.size());
					for (StremioApi.StreamEntry e : entries) {
						StreamItem s = from(parent, e, v);
						if (s != null) items.add(s);
					}
					return items;
				});
	}

	static FutureSupplier<StreamItem> create(StremioRootItem root, String id) {
		String parentId = Ids.split(SCHEME, id)[0];
		return StremioBrowsable.findChild(root.getLib(), parentId, id, StreamItem.class);
	}

	@Nullable
	private static StreamItem from(BrowsableItem parent, StremioApi.StreamEntry e, Video v) {
		JSONObject s = e.stream;
		String url = s.optString("url", "");
		String hash = s.optString("infoHash", "").toLowerCase(Locale.ROOT);
		String title = title(s);
		String key;
		VirtualResource res;

		if (url.startsWith("http://") || url.startsWith("https://")) {
			key = 'u' + url;
			res = GenericFileSystem.getInstance().create(url);
		} else if (hash.matches("[0-9a-f]{40}")) {
			int idx = s.optInt("fileIdx", -1);
			key = 't' + hash + '/' + idx;
			res = TorrentFileSystem.getInstance().create(hash, idx, filename(s, title), trackers(s));
		} else {
			return null; // ytId / externalUrl streams can't be played inside Fermata.
		}

		String id = Ids.join(SCHEME, parent.getId(), key);
		String details = label(e);
		return StremioBrowsable.cached((DefaultMediaLib) parent.getLib(), id, StreamItem.class,
				() -> new StreamItem(id, parent, res, v, title, details, s));
	}

	@Override
	String scheme() {
		return SCHEME;
	}

	boolean isTorrent() {
		return getResource() instanceof TorrentFile;
	}

	/** Stremio puts the release name and stats in "title" (or "description"), one per line. */
	static String title(JSONObject s) {
		String t = s.optString("title", "");
		if (t.isEmpty()) t = s.optString("description", "");
		if (t.isEmpty()) t = s.optString("name", "Stream");
		return t.replace('\n', ' ').replaceAll("\\s+", " ").trim();
	}

	/** The add-on's short label, e.g. "Torrentio 1080p". */
	private static String label(StremioApi.StreamEntry e) {
		String n = e.stream.optString("name", "").replace('\n', ' ').trim();
		return n.isEmpty() ? e.addon.getName() : n;
	}

	@Nullable
	static String filename(JSONObject s, @Nullable String fallback) {
		JSONObject hints = s.optJSONObject("behaviorHints");
		String f = (hints != null) ? hints.optString("filename", "") : "";
		return f.isEmpty() ? fallback : f;
	}

	static List<String> trackers(JSONObject s) {
		List<String> list = new ArrayList<>();
		JSONArray src = s.optJSONArray("sources");
		if (src == null) return list;
		for (int i = 0; i < src.length(); i++) {
			String v = src.optString(i, "");
			if (v.startsWith("tracker:")) list.add(v.substring("tracker:".length()));
		}
		return list;
	}

	@Nullable
	static String userAgent(JSONObject s) {
		JSONObject hints = s.optJSONObject("behaviorHints");
		JSONObject proxy = (hints != null) ? hints.optJSONObject("proxyHeaders") : null;
		JSONObject req = (proxy != null) ? proxy.optJSONObject("request") : null;
		String ua = (req != null) ? req.optString("User-Agent", "") : "";
		return ua.isEmpty() ? null : ua;
	}

	@Nullable
	@Override
	public String getUserAgent() {
		return userAgent;
	}
}
