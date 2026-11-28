package me.aap.fermata.addon.stremio;

import static me.aap.utils.async.Completed.completed;
import static me.aap.utils.async.Completed.completedEmptyList;
import static me.aap.utils.async.Completed.completedNull;

import android.content.Context;

import java.util.List;
import java.util.Locale;

import me.aap.fermata.media.lib.MediaLib.BrowsableItem;
import me.aap.fermata.media.lib.MediaLib.Item;
import me.aap.utils.async.FutureSupplier;

/** A download that isn't finished: shows its progress; it becomes playable once done. */
final class PendingDownloadItem extends StremioBrowsable {
	static final String SCHEME = "stremiodp";
	final String key;

	private PendingDownloadItem(String id, BrowsableItem parent, DownloadManager.Download d) {
		super(id, parent, d.title, null, d.video.thumbnail);
		this.key = d.key;
	}

	static String id(String key) {
		return Ids.join(SCHEME, key);
	}

	static PendingDownloadItem get(BrowsableItem parent, DownloadManager.Download d) {
		String id = id(d.key);
		return cached((me.aap.fermata.media.lib.DefaultMediaLib) parent.getLib(), id,
				PendingDownloadItem.class, () -> new PendingDownloadItem(id, parent, d));
	}

	static FutureSupplier<PendingDownloadItem> create(StremioRootItem root, String id) {
		DownloadManager.Download d = DownloadManager.get().find(Ids.split(SCHEME, id)[0]);
		return (d == null) ? completedNull() : completed(get(root.getDownloads(), d));
	}

	@Override
	protected FutureSupplier<String> buildSubtitle() {
		DownloadManager.Download d = DownloadManager.get().find(key);
		if (d == null) return completed("");
		return completed(d.album + " · " + status(getLib().getContext(), d));
	}

	@Override
	protected FutureSupplier<List<Item>> listChildren() {
		return completedEmptyList();
	}

	static String status(Context ctx, DownloadManager.Download d) {
		switch (d.state) {
			case QUEUED:
				return ctx.getString(R.string.stremio_download_queued);
			case WAITING_WIFI:
				return ctx.getString(R.string.stremio_download_waiting_wifi);
			case FAILED:
				return ctx.getString(R.string.stremio_download_failed, d.error);
			case DONE:
				return ctx.getString(R.string.stremio_downloaded);
			default:
				if (d.size <= 0) return ctx.getString(R.string.stremio_download_connecting);
				String s = String.format(Locale.getDefault(), "%d%% · %s / %s", d.percent(),
						size(d.done), size(d.size));
				return (d.peers >= 0) ? s + " · " + ctx.getString(R.string.stremio_peers, d.peers) : s;
		}
	}

	private static String size(long bytes) {
		if (bytes >= (1L << 30)) return String.format(Locale.getDefault(), "%.1f GB", bytes / (double) (1L << 30));
		return String.format(Locale.getDefault(), "%d MB", bytes >> 20);
	}
}
