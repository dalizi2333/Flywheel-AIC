package dev.engine_room.flywheel.api.asset;

import java.io.IOException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

import dev.engine_room.flywheel.api.database.PackSource;
import dev.engine_room.flywheel.api.skin.SkinAsset;

/**
 * Host codecs for enabled, server-local data packs. Register once at mod construction.
 * No network, client resource or permission input. The owner of a codec defines its
 * manifest and parser version. Each entry owns the files under one directory.
 */
public final class ServerAssetPacks {
	private static final Map<String, Codec> CODECS = new ConcurrentHashMap<>();
	private static final String FORMAT = "skin-wire-2";

	private ServerAssetPacks() {
	}

	@FunctionalInterface
	public interface Compiler {
		/** The inputs are relative to data/namespace/flywheel/codec/name/. Never retain them. */
		byte[] compile(Map<String, PackSource.Input> files) throws IOException;
	}

	private record Codec(String manifest, String parser, boolean avatar, Compiler compiler) {}
	private record Folder(String id, Codec codec) {}

	public static void register(String folder, String manifest, String parser, boolean avatar, Compiler compiler) {
		if (!folder.matches("[a-z0-9_-]{1,64}") || folder.equals("ready") || !manifest.matches("[a-z0-9_-]+\\.json")
				|| parser.isBlank() || parser.length() > 256)
			throw new IllegalArgumentException("Invalid server asset codec");
		var previous = CODECS.putIfAbsent(folder, new Codec(manifest, parser, avatar, Objects.requireNonNull(compiler)));
		if (previous != null) throw new IllegalStateException("Duplicate server asset codec " + folder);
	}

	/** Names are namespace:codec/name/relative-path, with the leading flywheel/ directory removed. */
	public static Collection<PackSource> sources(Map<String, PackSource.Input> selected) {
		var folders = new LinkedHashMap<Folder, Map<String, PackSource.Input>>();
		var result = new TreeMap<String, PackSource>();
		for (var entry : selected.entrySet()) {
			String name = entry.getKey();
			int colon = name.indexOf(':');
			if (colon < 1 || colon == name.length() - 1) throw new IllegalArgumentException("Unqualified pack entry");
			String[] path = name.substring(colon + 1).split("/", 3);
			if (path.length < 2) continue;
			if (path[0].equals("ready")) {
				boolean avatar = name.endsWith(".fwavatar");
				if (!avatar && !name.endsWith(".fwskin")) continue;
				result.put(name, new PackSource(name, "ready-1", FORMAT, Map.of(name, entry.getValue()), () -> {
					try (var stream = entry.getValue().open()) {
						return validate(stream.readNBytes(SkinAsset.MAX_BYTES + 1), avatar);
					}
				}));
				continue;
			}
			var codec = CODECS.get(path[0]);
			if (codec == null || path.length != 3) continue;
			String id = name.substring(0, colon + 1) + path[0] + "/" + path[1];
			folders.computeIfAbsent(new Folder(id, codec), ignored -> new TreeMap<>()).put(path[2], entry.getValue());
		}
		folders.forEach((folder, entries) -> {
			var codec = folder.codec;
			if (!entries.containsKey(codec.manifest)) return;
			var inputs = Map.copyOf(entries);
			result.put(folder.id, new PackSource(folder.id, codec.parser, FORMAT, inputs,
					() -> validate(codec.compiler.compile(inputs), codec.avatar)));
		});
		return List.copyOf(result.values());
	}

	private static byte[] validate(byte[] body, boolean avatar) throws IOException {
		if (body.length < 5125 || body.length > SkinAsset.MAX_BYTES || SkinAsset.decode(body).isAvatar() != avatar)
			throw new IOException("Server pack produced an incompatible skin");
		return body;
	}
}
