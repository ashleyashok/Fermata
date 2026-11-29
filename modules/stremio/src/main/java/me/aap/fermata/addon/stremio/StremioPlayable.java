package me.aap.fermata.addon.stremio;

import static me.aap.utils.async.Completed.completed;
import static me.aap.utils.async.Completed.completedNull;

import android.net.Uri;
import android.support.v4.media.MediaMetadataCompat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONObject;

import java.util.List;

import me.aap.fermata.media.engine.MetadataBuilder;
import me.aap.fermata.media.engine.SubtitleStreamInfo;
import me.aap.fermata.media.lib.MediaLib.BrowsableItem;
import me.aap.fermata.media.lib.PlayableItemBase;
import me.aap.utils.async.FutureSupplier;
import me.aap.utils.function.LongSupplier;
import me.aap.utils.vfs.VirtualResource;

/**
 * Something that plays a Stremio video: a stream or a downloaded file. All of them share the
 * resume position, watched state and bookmarks of their {@link Video}, so switching to another
 * stream of the same episode resumes where you stopped. Progress is synced with the Stremio
 * account's library when signed in.
 */
abstract class StremioPlayable extends PlayableItemBase implements StremioItem {
	/** When the position was last saved here, to decide whether Stremio's position is newer. */
	static final Pref<LongSupplier> POS_TIME = Pref.l("STREMIO_POS_TIME", 0).withInheritance(false);
	final Video video;
	private final String title;
	private final String details;
	@Nullable
	final JSONObject hints;

	StremioPlayable(String id, BrowsableItem parent, VirtualResource res, Video video, String title,
									String details, @Nullable JSONObject hints) {
		super(id, parent, res);
		this.video = video;
		this.title = title;
		this.details = details;
		this.hints = hints;
	}

	abstract String scheme();

	StremioRootItem getStremioRoot() {
		return (StremioRootItem) getParent().getRoot();
	}

	@NonNull
	@Override
	public String getName() {
		return title;
	}

	@Override
	public boolean isVideo() {
		return true;
	}

	/** Android Auto's autoplay mustn't start a video when the car starts: only play it when picked. */
	@Override
	public boolean isAutoResumable() {
		return false;
	}

	/**
	 * Fermata treats plain URLs as live radio and hides the seek bar for them. Stremio HTTP
	 * streams (including debrid links) are files that support range requests, so allow seeking.
	 */
	@Override
	public boolean isSeekable() {
		return video.isSeekable();
	}

	@NonNull
	@Override
	public FutureSupplier<Uri> getIconUri() {
		String i = video.thumbnail;
		return (i == null) ? completedNull() : completed(Uri.parse(i));
	}

	/** Skip the default metadata probe: it would open the stream (or start the torrent). */
	@NonNull
	@Override
	protected FutureSupplier<MediaMetadataCompat> loadMeta() {
		return buildMeta(new MetadataBuilder());
	}

	@NonNull
	@Override
	protected FutureSupplier<MediaMetadataCompat> buildMeta(MetadataBuilder meta) {
		meta.putString(MediaMetadataCompat.METADATA_KEY_TITLE, title);
		meta.putString(MediaMetadataCompat.METADATA_KEY_ARTIST, details);
		meta.putString(MediaMetadataCompat.METADATA_KEY_ALBUM, getParent().getName());
		if (video.thumbnail != null) meta.setImageUri(video.thumbnail);
		return super.buildMeta(meta);
	}

	@Override
	public String getOrigId() {
		String id = getId();
		String s = scheme();
		if (id.startsWith(s)) return id;
		return id.substring(id.indexOf(s));
	}

	// ---- Progress shared per video and synced with Stremio ----

	@Override
	public String getPreferenceKey(Pref<?> key) {
		String n = key.getName();
		if (n.equals(POSITION.getName()) || n.equals(WATCHED.getName()) ||
				n.equals(BOOKMARKS.getName()) || n.equals(POS_TIME.getName())) {
			return "stremio#" + video.type + ':' + video.videoId + '#' + n;
		}
		return super.getPreferenceKey(key);
	}

	@Override
	public long getPositionPref() {
		long local = super.getPositionPref();
		return getStremioRoot().getLibrary().resumePosition(video, local, getLongPref(POS_TIME));
	}

	@Override
	public void setPositionPref(long pos) {
		super.setPositionPref(pos);
		applyLongPref(POS_TIME, System.currentTimeMillis());
		getStremioRoot().getLibrary().update(video, pos, getDuration().peek(0L), false);
	}

	@Override
	public void setWatchedPref(boolean watched) {
		super.setWatchedPref(watched);
		applyLongPref(POS_TIME, System.currentTimeMillis());
		if (watched) getStremioRoot().getLibrary().update(video, 0, getDuration().peek(0L), true);
	}

	// ---- Subtitles from Stremio subtitle add-ons ----

	@NonNull
	@Override
	public FutureSupplier<List<SubtitleStreamInfo>> getExternalSubtitles() {
		return StremioSubtitles.list(getStremioRoot(), video, hints);
	}
}
