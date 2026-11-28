package me.aap.fermata.addon.stremio;

import static me.aap.utils.async.Completed.completedNull;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import me.aap.fermata.media.lib.MediaLib.Item;
import me.aap.utils.async.FutureSupplier;
import me.aap.utils.log.Log;

/**
 * "Hey Google, play Severance season 1 episode 3 on Fermata". Titles in the Stremio library are
 * matched first (so "play Severance" resumes the episode you were watching), then the add-ons'
 * search catalogs. HTTP/debrid streams are preferred over torrents because they start faster.
 */
final class VoiceSearch {
	private static final Pattern SEASON_EPISODE = Pattern.compile(
			"^(.*?)[\\s,]+(?:season|series|s)\\s*(\\d+)[\\s,]*(?:episode|ep|e)\\s*(\\d+)\\s*$",
			Pattern.CASE_INSENSITIVE);
	private static final Pattern PREFIX =
			Pattern.compile("^(?:play|watch|resume|continue|put on|start)\\s+", Pattern.CASE_INSENSITIVE);
	private static final Pattern SUFFIX =
			Pattern.compile("\\s+(?:on|in|with|using)\\s+(?:fermata|stremio)\\b.*$", Pattern.CASE_INSENSITIVE);

	private VoiceSearch() {
	}

	static FutureSupplier<StreamItem> find(StremioRootItem root, String query) {
		String q = SUFFIX.matcher(PREFIX.matcher(query.trim()).replaceFirst("")).replaceFirst("").trim();
		int season = -1, episode = -1;
		Matcher m = SEASON_EPISODE.matcher(q);
		if (m.matches()) {
			q = m.group(1).trim();
			season = Integer.parseInt(m.group(2));
			episode = Integer.parseInt(m.group(3));
		}
		if (q.isEmpty()) return completedNull();

		String title = q;
		int s = season, e = episode;
		StremioLibrary lib = root.getLibrary();
		return lib.load(false).<StreamItem>then(map -> {
			JSONObject li = lib.findByName(title);
			if (li != null) {
				return resolve(root, li.optString("type"), li.optString("_id"), li.optString("name", title),
						MetaItem.image(li, "poster"), s, e, StremioLibrary.lastVideoId(li));
			}
			return search(root, title, s >= 0).<StreamItem>then(meta -> (meta == null) ? completedNull()
					: resolve(root, meta.optString("type"), meta.optString("id"), meta.optString("name", title),
					MetaItem.image(meta, "poster"), s, e, null));
		});
	}

	/** The best match across all add-ons' search catalogs: an exact title match wins. */
	private static FutureSupplier<JSONObject> search(StremioRootItem root, String title,
																									 boolean series) {
		return StremioApi.async(() -> {
			JSONObject first = null;
			String t = title.toLowerCase(Locale.ROOT);
			for (Addon a : root.getAddons()) {
				for (JSONObject c : a.getSearchCatalogs()) {
					String type = c.optString("type");
					JSONArray metas;
					try {
						metas = StremioApi.catalogSync(a, type, c.optString("id"), StremioApi.extra("search", title));
					} catch (Exception ex) {
						Log.w(ex, "Stremio search failed: ", a.getName());
						continue;
					}
					for (int i = 0; i < metas.length(); i++) {
						JSONObject mt = metas.optJSONObject(i);
						if (mt == null) continue;
						if (!mt.has("type")) mt.put("type", type);
						boolean typeOk = !series || "series".equals(mt.optString("type"));
						if (typeOk && mt.optString("name").toLowerCase(Locale.ROOT).equals(t)) return mt;
						if (typeOk && (first == null)) first = mt;
					}
				}
			}
			return first;
		});
	}

	private static FutureSupplier<StreamItem> resolve(StremioRootItem root, String type, String metaId,
																										String name, @Nullable String poster,
																										int season, int episode,
																										@Nullable String lastVideo) {
		if (!"series".equals(type)) return play(root, new Video(type, metaId, metaId, name, poster, null));
		if ((season < 0) && (lastVideo != null) && !lastVideo.equals(metaId)) {
			return play(root, new Video(type, metaId, lastVideo, name, poster, null));
		}

		return root.fetchMeta(type, metaId, null).<StreamItem>then(m -> {
			JSONArray videos = (m == null) ? null : m.optJSONArray("videos");
			if ((videos == null) || (videos.length() == 0)) {
				return play(root, new Video(type, metaId, metaId, name, poster, null));
			}

			JSONObject pick = null;
			for (int i = 0; i < videos.length(); i++) {
				JSONObject v = videos.optJSONObject(i);
				if (v == null) continue;
				int s = v.optInt("season", 1);
				int e = v.optInt("episode", v.optInt("number", 0));
				if (season >= 0) {
					if ((s == season) && (e == episode)) {
						pick = v;
						break;
					}
				} else if ((s > 0) && ((pick == null) || (s < pick.optInt("season", 1)) ||
						((s == pick.optInt("season", 1)) &&
								(e < pick.optInt("episode", pick.optInt("number", 0)))))) {
					pick = v; // No position saved: start from the first episode.
				}
			}
			if (pick == null) return completedNull();
			return play(root, new Video(type, metaId, pick.optString("id"), name, poster,
					MetaItem.image(pick, "thumbnail")));
		});
	}

	private static FutureSupplier<StreamItem> play(StremioRootItem root, Video v) {
		VideoItem parent = VideoItem.get(root.getContinueWatching(), v, null);
		return parent.<Item>getUnsortedChildren().map(items -> {
			StreamItem first = null;
			for (Item i : items) {
				if (!(i instanceof StreamItem s)) continue;
				if (!s.isTorrent()) return s;
				if (first == null) first = s;
			}
			return first;
		});
	}
}
