package me.aap.fermata.addon.stremio;

import static me.aap.utils.async.Completed.completed;

import java.util.ArrayList;
import java.util.List;

import me.aap.fermata.media.lib.MediaLib.Item;
import me.aap.utils.async.FutureSupplier;

/** Streams downloaded (or downloading) for offline playback. */
final class DownloadsItem extends StremioBrowsable {
	static final String SCHEME = "stremiodl";
	static final String ID = SCHEME + ':';

	DownloadsItem(StremioRootItem root) {
		super(ID, root, root.getLib().getContext().getString(R.string.stremio_downloads), null, null);
	}

	@Override
	protected FutureSupplier<String> buildSubtitle() {
		int done = 0, total = 0;
		for (DownloadManager.Download d : DownloadManager.get().getAll()) {
			total++;
			if (d.state == DownloadManager.State.DONE) done++;
		}
		return completed(getLib().getContext().getString(R.string.stremio_downloads_count, done, total));
	}

	@Override
	protected FutureSupplier<List<Item>> listChildren() {
		List<Item> children = new ArrayList<>();
		for (DownloadManager.Download d : DownloadManager.get().getAll()) {
			Item i = (d.state == DownloadManager.State.DONE) ? DownloadedItem.get(this, d) : null;
			children.add((i != null) ? i : PendingDownloadItem.get(this, d));
		}
		return completed(children);
	}
}
