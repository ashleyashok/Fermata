package me.aap.fermata.addon.stremio;

import static me.aap.utils.async.Completed.completed;

import androidx.annotation.Nullable;

import org.json.JSONObject;

import java.util.List;

import me.aap.fermata.media.lib.MediaLib.BrowsableItem;
import me.aap.fermata.media.lib.MediaLib.Item;
import me.aap.utils.async.FutureSupplier;

/**
 * The streams for one movie or episode, reached directly instead of through the catalogs:
 * used by Continue watching and by voice search.
 */
final class VideoItem extends StremioBrowsable {
	static final String SCHEME = "stremiop";
	final Video video;

	private VideoItem(String id, BrowsableItem parent, Video video, String name,
										@Nullable String subtitle) {
		super(id, parent, name, subtitle, video.thumbnail);
		this.video = video;
	}

	static String id(Video v) {
		return Ids.join(SCHEME, v.type, v.metaId, v.videoId);
	}

	static VideoItem get(BrowsableItem parent, Video v, @Nullable String subtitle) {
		String id = id(v);
		String ep = Video.episodeLabel(v.videoId);
		String name = (ep == null) ? v.name : v.name + " · " + ep;
		return cached((me.aap.fermata.media.lib.DefaultMediaLib) parent.getLib(), id, VideoItem.class,
				() -> new VideoItem(id, parent, v, name, subtitle));
	}

	/** From a library entry: resumes the last video watched. */
	static VideoItem fromLibrary(BrowsableItem parent, JSONObject li) {
		String metaId = li.optString("_id");
		Video v = new Video(li.optString("type"), metaId, StremioLibrary.lastVideoId(li),
				li.optString("name", metaId), MetaItem.image(li, "poster"), null);
		JSONObject st = li.optJSONObject("state");
		String sub = null;
		if (st != null) {
			long left = st.optLong("duration") - st.optLong("timeOffset");
			if (left > 60_000) {
				sub = parent.getLib().getContext().getString(R.string.stremio_left, (int) (left / 60_000));
			}
		}
		return get(parent, v, sub);
	}

	static FutureSupplier<VideoItem> create(StremioRootItem root, String id) {
		String[] p = Ids.split(SCHEME, id);
		String type = p[0], metaId = p[1], videoId = p[2];
		JSONObject li = root.getLibrary().get(metaId);
		if (li != null) {
			return completed(get(root.getContinueWatching(), new Video(type, metaId, videoId,
					li.optString("name", metaId), MetaItem.image(li, "poster"), null), null));
		}
		return root.fetchMeta(type, metaId, null).map(m -> get(root.getContinueWatching(),
				new Video(type, metaId, videoId, (m == null) ? metaId : m.optString("name", metaId),
						(m == null) ? null : MetaItem.image(m, "poster"), null), null));
	}

	@Override
	protected FutureSupplier<List<Item>> listChildren() {
		return StreamItem.list(this, video);
	}
}
