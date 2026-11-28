package me.aap.fermata.addon.stremio;

import androidx.annotation.NonNull;

import java.io.ByteArrayInputStream;
import java.io.IOException;

import me.aap.utils.io.AsyncInputStream;
import me.aap.utils.resource.Rid;
import me.aap.utils.vfs.VirtualFile;
import me.aap.utils.vfs.VirtualFileSystem;
import me.aap.utils.vfs.generic.GenericFileSystem;

/**
 * A subtitle file served by a Stremio subtitle add-on. Fermata picks the subtitle parser by
 * file extension, so the name always ends with .srt or .vtt even when the URL has none.
 * The file is downloaded when the subtitles are loaded (on a background thread).
 */
final class RemoteSubtitleFile implements VirtualFile {
	private final String url;
	private final String name;
	private final Rid rid;

	RemoteSubtitleFile(String url, String lang) {
		this.url = url;
		String path = url.toLowerCase(java.util.Locale.ROOT);
		int q = path.indexOf('?');
		if (q >= 0) path = path.substring(0, q);
		this.name = (lang.isEmpty() ? "subtitles" : lang) + (path.endsWith(".vtt") ? ".vtt" : ".srt");
		this.rid = Rid.create(url);
	}

	/** Formats Fermata can't parse (ASS/SSA, archives) are skipped. */
	static boolean isSupported(String url) {
		String p = url.toLowerCase(java.util.Locale.ROOT);
		int q = p.indexOf('?');
		if (q >= 0) p = p.substring(0, q);
		return !(p.endsWith(".ass") || p.endsWith(".ssa") || p.endsWith(".zip") || p.endsWith(".gz")
				|| p.endsWith(".sub") || p.endsWith(".idx"));
	}

	@NonNull
	@Override
	public VirtualFileSystem getVirtualFileSystem() {
		return GenericFileSystem.getInstance();
	}

	@NonNull
	@Override
	public String getName() {
		return name;
	}

	@NonNull
	@Override
	public Rid getRid() {
		return rid;
	}

	@Override
	public AsyncInputStream getInputStream(long offset) throws IOException {
		ByteArrayInputStream in = new ByteArrayInputStream(StremioApi.downloadSmall(url));
		if (offset > 0) //noinspection ResultOfMethodCallIgnored
			in.skip(offset);
		return AsyncInputStream.from(in);
	}

	@Override
	public boolean equals(Object o) {
		return (o instanceof RemoteSubtitleFile) && url.equals(((RemoteSubtitleFile) o).url);
	}

	@Override
	public int hashCode() {
		return url.hashCode();
	}
}
