package me.aap.fermata.addon.stremio;

import java.util.ArrayList;
import java.util.List;

import me.aap.fermata.media.lib.MediaLib.Item;
import me.aap.utils.async.FutureSupplier;

/**
 * Stremio's "Continue watching" from the signed-in account: every title with a saved position,
 * most recent first. Each entry opens the streams for the episode or movie you were watching.
 */
final class ContinueWatchingItem extends StremioBrowsable {
	static final String SCHEME = "stremiow";
	static final String ID = SCHEME + ':';

	ContinueWatchingItem(StremioRootItem root) {
		super(ID, root, root.getLib().getContext().getString(R.string.stremio_continue_watching),
				null, null);
	}

	@Override
	protected FutureSupplier<List<Item>> listChildren() {
		StremioLibrary lib = getStremioRoot().getLibrary();
		return lib.load(false).map(m -> {
			List<Item> children = new ArrayList<>();
			for (org.json.JSONObject li : lib.continueWatching()) children.add(VideoItem.fromLibrary(this, li));
			return children;
		});
	}
}
