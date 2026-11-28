package me.aap.fermata.addon.stremio;

import static me.aap.utils.async.Completed.completedEmptyList;

import androidx.annotation.Nullable;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import me.aap.fermata.media.engine.SubtitleStreamInfo;
import me.aap.utils.async.FutureSupplier;

/**
 * Subtitles from the account's subtitle add-ons (e.g. OpenSubtitles), offered in the player's
 * subtitle menu. They're off until picked, unless "Turn on subtitles automatically" is enabled,
 * in which case Fermata's usual subtitle language preference picks one.
 */
final class StremioSubtitles {
	/** Above the ids Fermata uses for embedded tracks and subtitle files next to the media. */
	private static final int BASE_ID = 0x40000;
	private static final int PER_LANGUAGE = 3;
	private static final int MAX = 30;

	private StremioSubtitles() {
	}

	static FutureSupplier<List<SubtitleStreamInfo>> list(StremioRootItem root, Video v,
																											 @Nullable JSONObject hints) {
		List<Addon> addons = root.subtitleAddons(v.type, v.videoId);
		if (addons.isEmpty()) return completedEmptyList();
		boolean auto = root.isAutoSubtitles();

		return StremioApi.subtitles(addons, v.type, v.videoId, extra(hints)).map(entries -> {
			Locale l = Locale.getDefault();
			List<String> preferred = new ArrayList<>(4);
			addLang(preferred, safeIso3(l));
			addLang(preferred, l.getLanguage());
			addLang(preferred, "eng");
			addLang(preferred, "en");

			// Group by language, keeping the add-ons' own ranking within each language.
			Map<String, List<StremioApi.StreamEntry>> byLang = new LinkedHashMap<>();
			for (StremioApi.StreamEntry e : entries) {
				String url = e.stream.optString("url", "");
				if (!url.startsWith("http") || !RemoteSubtitleFile.isSupported(url)) continue;
				String lang = e.stream.optString("lang", "").trim().toLowerCase(Locale.ROOT);
				List<StremioApi.StreamEntry> list = byLang.computeIfAbsent(lang, k -> new ArrayList<>());
				if (list.size() < PER_LANGUAGE) list.add(e);
			}

			List<String> order = new ArrayList<>(byLang.keySet());
			order.sort((a, b) -> Integer.compare(rank(preferred, a), rank(preferred, b)));

			List<SubtitleStreamInfo> result = new ArrayList<>();
			for (String lang : order) {
				List<StremioApi.StreamEntry> list = byLang.get(lang);
				for (int i = 0; (i < list.size()) && (result.size() < MAX); i++) {
					StremioApi.StreamEntry e = list.get(i);
					String desc = e.addon.getName() + ((list.size() > 1) ? " " + (i + 1) : "");
					RemoteSubtitleFile f = new RemoteSubtitleFile(e.stream.optString("url"), lang);
					int id = BASE_ID + result.size();
					result.add(auto ? new SubtitleStreamInfo(id, lang, desc, f)
							: new SubtitleStreamInfo(id, null, displayName(lang) + " · " + desc, f));
				}
			}
			return result;
		});
	}

	@Nullable
	private static String extra(@Nullable JSONObject hints) {
		if (hints == null) return null;
		StringBuilder sb = new StringBuilder();
		String hash = hints.optString("videoHash", "");
		long size = hints.optLong("videoSize", 0);
		String name = hints.optString("filename", "");
		if (!hash.isEmpty()) sb.append(StremioApi.extra("videoHash", hash));
		if (size > 0) append(sb, StremioApi.extra("videoSize", String.valueOf(size)));
		if (!name.isEmpty()) append(sb, StremioApi.extra("filename", name));
		return (sb.length() == 0) ? null : sb.toString();
	}

	private static void append(StringBuilder sb, String s) {
		if (sb.length() > 0) sb.append('&');
		sb.append(s);
	}

	private static String displayName(String lang) {
		if (lang.isEmpty()) return "Unknown";
		String n = new Locale(lang).getDisplayLanguage();
		return (n.isEmpty() || n.equalsIgnoreCase(lang)) ? lang.toUpperCase(Locale.ROOT) : n;
	}

	private static void addLang(List<String> list, @Nullable String lang) {
		if ((lang != null) && !lang.isEmpty() && !list.contains(lang)) list.add(lang);
	}

	private static int rank(List<String> preferred, String lang) {
		int i = preferred.indexOf(lang);
		return (i < 0) ? preferred.size() : i;
	}

	@Nullable
	private static String safeIso3(Locale l) {
		try {
			return l.getISO3Language();
		} catch (Exception ex) {
			return null;
		}
	}
}
