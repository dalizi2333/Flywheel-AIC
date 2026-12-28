package dev.engine_room.flywheel.scene;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;

/** Read-only routing hints, never validation or import of an archive. */
public enum ModelInput {
	DIRECTORY, ASSET_CONTAINER, LEGACY_V3, LEGACY_RAW, UNKNOWN;

	public static ModelInput probe(Path path) throws IOException {
		if (Files.isDirectory(path)) return DIRECTORY;
		if (!Files.isRegularFile(path)) throw new IOException("Expected a regular file or directory: " + path);
		try (var in = Files.newInputStream(path)) {
			var prefix = in.readNBytes(10);
			// Newer containers also match the shorter legacy prefix. Test the full magic first.
			if (Arrays.equals(prefix, new byte[]{-17,-69,-65,'Y','S','G','P','2',10,10})) return ASSET_CONTAINER;
			if (prefix.length >= 7 && Arrays.equals(prefix, 0, 7, new byte[]{-17,-69,-65,'Y','S','G','P'}, 0, 7))
				return LEGACY_V3;
			if (prefix.length >= 8 && ByteBuffer.wrap(prefix).getInt() == 0x59534750) {
				int version = ByteBuffer.wrap(prefix).getInt(4);
				if (version == 1 || version == 2) return LEGACY_RAW;
			}
			return UNKNOWN;
		}
	}

	static void check(Path path, boolean allowScene) throws IOException {
		var kind = probe(path);
		if (kind == DIRECTORY) return;
		String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
		if (allowScene && kind == UNKNOWN && !name.endsWith(".ysm") && !name.endsWith(".mxc")) return;
		String detail = switch (kind) {
			case LEGACY_V3 -> "YSM legacy v3 (encrypted). Stage does not include the YSM Native legacy importer";
			case LEGACY_RAW -> "YSM legacy v1/v2 archive. Stage does not include the raw archive reader";
			case ASSET_CONTAINER -> "YSM Asset Container. Stage does not include the container reader";
			default -> "Unknown model file";
		};
		throw new IOException(detail + ". Expected an unpacked YSM spec 2 directory: " + path.getFileName());
	}
}
