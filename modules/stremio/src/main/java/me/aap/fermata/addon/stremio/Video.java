package me.aap.fermata.addon.stremio;

import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a stream plays: a movie (videoId == metaId) or one episode of a series. Resume
 * positions, watched state, subtitles and Stremio library sync are all keyed by this, so every
 * stream of the same episode shares them.
 */
final class Video {
	private static final Pattern EPISODE = Pattern.compile(":(\\d+):(\\d+)$");
	final String type;
	final String metaId;
	final String videoId;
	/** The movie or series name. */
	final String name;
	@Nullable
	final String poster;
	@Nullable
	final String thumbnail;

	Video(String type, String metaId, String videoId, String name, @Nullable String poster,
				@Nullable String thumbnail) {
		this.type = type;
		this.metaId = metaId;
		this.videoId = videoId;
		this.name = name;
		this.poster = poster;
		this.thumbnail = (thumbnail != null) ? thumbnail : poster;
	}

	boolean isMovie() {
		return metaId.equals(videoId);
	}

	/** Live TV channels can't seek; movies and series are on-demand files. */
	boolean isSeekable() {
		return !"tv".equals(type);
	}

	/** "S2 E5" for Stremio series ids like "tt0903747:2:5", otherwise null. */
	@Nullable
	static String episodeLabel(String videoId) {
		Matcher m = EPISODE.matcher(videoId);
		return m.find() ? String.format(Locale.ROOT, "S%s E%s", m.group(1), m.group(2)) : null;
	}

	JSONObject toJson() throws JSONException {
		return new JSONObject().put("type", type).put("metaId", metaId).put("videoId", videoId)
				.put("name", name).put("poster", poster).put("thumbnail", thumbnail);
	}

	static Video fromJson(JSONObject o) {
		String metaId = o.optString("metaId");
		return new Video(o.optString("type"), metaId, o.optString("videoId", metaId),
				o.optString("name", metaId), str(o, "poster"), str(o, "thumbnail"));
	}

	@Nullable
	private static String str(JSONObject o, String key) {
		String v = o.optString(key, "");
		return (v.isEmpty() || "null".equals(v)) ? null : v;
	}
}
