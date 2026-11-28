package me.aap.fermata.addon.stremio;

import static me.aap.utils.async.Completed.completed;
import static me.aap.utils.async.Completed.completedNull;

import androidx.annotation.Nullable;

import me.aap.fermata.media.lib.DefaultMediaLib;
import me.aap.fermata.media.lib.MediaLib.BrowsableItem;
import me.aap.fermata.media.lib.MediaLib.Item;
import me.aap.utils.async.FutureSupplier;
import me.aap.utils.vfs.VirtualResource;
import me.aap.utils.vfs.local.LocalFileSystem;

/**
 * A finished download, played from local storage. It shares the resume position, watched
 * state and Stremio progress sync with the streams of the same video.
 */
final class DownloadedItem extends StremioPlayable {
	static final String SCHEME = "stremiod";
	final String key;

	private DownloadedItem(String id, BrowsableItem parent, VirtualResource res,
												 DownloadManager.Download d) {
		super(id, parent, res, d.video, d.title, d.album, d.stream.optJSONObject("behaviorHints"));
		this.key = d.key;
	}

	static String id(String key) {
		return Ids.join(SCHEME, key);
	}

	/** Null if the file is missing (e.g. deleted outside the app). */
	@Nullable
	static DownloadedItem get(BrowsableItem parent, DownloadManager.Download d) {
		String id = id(d.key);
		DefaultMediaLib lib = (DefaultMediaLib) parent.getLib();
		Item cached = lib.getFromCache(id);
		if (cached instanceof DownloadedItem) return (DownloadedItem) cached;
		String path = d.file;
		VirtualResource res = (path == null) ? null : LocalFileSystem.getInstance().getResource(path);
		return (res == null) ? null : new DownloadedItem(id, parent, res, d);
	}

	static FutureSupplier<DownloadedItem> create(StremioRootItem root, String id) {
		DownloadManager.Download d = DownloadManager.get().find(Ids.split(SCHEME, id)[0]);
		return (d == null) ? completedNull() : completed(get(root.getDownloads(), d));
	}

	@Override
	String scheme() {
		return SCHEME;
	}
}
