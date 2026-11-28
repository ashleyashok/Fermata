package me.aap.fermata.addon;

import androidx.annotation.Nullable;

import me.aap.fermata.media.lib.DefaultMediaLib;
import me.aap.fermata.media.lib.MediaLib.Item;
import me.aap.fermata.media.lib.MediaLib.PlayableItem;
import me.aap.utils.async.FutureSupplier;

/**
 * @author Andrey Pavlenko
 */
public interface MediaLibAddon extends FermataFragmentAddon {

	boolean isSupportedItem(Item i);

	Item getRootItem(DefaultMediaLib lib);

	@Nullable
	FutureSupplier<? extends Item> getItem(DefaultMediaLib lib, @Nullable String scheme, String id);

	/**
	 * Finds something to play for a voice search ("play ...") that the local library didn't match.
	 * Returns null when the add-on doesn't support search; the future may complete with null.
	 */
	@Nullable
	default FutureSupplier<? extends PlayableItem> findPlayable(DefaultMediaLib lib, String query) {
		return null;
	}
}
