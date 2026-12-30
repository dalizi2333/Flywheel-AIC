package dev.engine_room.flywheel.protectedprobe;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import dev.engine_room.flywheel.api.skin.ItemSkinInstance;
import net.minecraft.resources.Identifier;

import com.mojang.logging.LogUtils;

/** Only test settings, barriers and measurements cross this directory. The game transports the asset. */
final class Probe {
	static final String A = "ViewerA", B = "ViewerB", C = "ViewerC";
	static final Path DIR = Path.of(System.getProperty("flywheel.s2c.dir"));
	static final boolean TRANSFER = has("instance");
	static final boolean AVATAR = has("avatar");
	static final boolean MIXED = has("mixed-avatar");
	static final boolean MIXED_ITEM = has("mixed-item");
	// The rejoining process repeats the regular selector check, without another live revoke.
	static final boolean SELECTOR = has("selector") && !(MIXED && has("detached4"));
	static final boolean ACTIONS = has("actions");
	static final boolean WARDROBE = has("wardrobe");
	static final boolean WORKBENCH = has("workbench");
	static final boolean PARTS = has("parts");
	static final boolean REFIT = has("refit");
	static final boolean OPTICS = has("optics");
	static final boolean MATERIAL = has("item-material");
	static final boolean SHADERS = has("shaderpack");
	static final boolean REQUIRE_PBR = has("require-pbr");
	static final int MENUS = SHADERS ? 4 : 3;
	static final boolean SHARED = has("shared-avatars");
	static final boolean SPLIT = has("split-views");
	static final boolean HOT = has("hot-swap");
	static final boolean THREE = SHARED || SPLIT || HOT;
	static final int B_OFFLINE = HOT ? -1 : SPLIT ? SplitViews.OFFLINE : SharedAvatars.OFFLINE;
	static final boolean COMBINED = has("combined");
	static final boolean OBSERVERS = TRANSFER && has("observers");
	static final boolean CLUSTER = OBSERVERS && has("cluster");
	static final boolean HANDOFF = CLUSTER && has("handoff");
	static final boolean HANDOFF_AVATAR = HANDOFF && has("handoff-avatar");
	static final boolean REMOTE_PAIR = COMBINED || HANDOFF_AVATAR;
	static final boolean TWO_GUNS = CLUSTER && !HANDOFF;
	static final boolean REALMS = CLUSTER && has("realms");
	static final boolean RETRY = has("retry");
	static final boolean BURST = has("burst");
	static final boolean REUSE = has("reuse");
	static final boolean MANY = BURST || REUSE;
	static final int BATCH = 24;
	static final List<Identifier> KEYS = MANY ? IntStream.rangeClosed(1, BATCH * 2 + (REUSE ? 2 : 0))
			.mapToObj(i -> ItemSkinInstance.key(new UUID(0, i))).toList() : List.of();
	static final boolean TRACKING = OBSERVERS && has("tracking");
	static final UUID ITEM = TRANSFER ? UUID.fromString(read("instance")) : null;
	static final UUID SECOND = TWO_GUNS ? UUID.fromString(read("other")) : null;
	static final Identifier TARGET = AVATAR ? Identifier.parse("ysm:active") :
			TRANSFER ? ItemSkinInstance.key(ITEM) : Identifier.parse("fwprobe:gear");
	static final Identifier OTHER = TWO_GUNS ? ItemSkinInstance.key(SECOND) : HANDOFF_AVATAR ? Combined.BODY.key() : null;
	static final String HASH_X = CLUSTER || MANY || COMBINED || THREE || MIXED || MIXED_ITEM ? read("hash-x") : "";
	static final String HASH_Y = TWO_GUNS || REMOTE_PAIR || SPLIT || HOT ? read("hash-y") : "";
	static final int[] MASK = ClusterOperator.grants(HANDOFF, REALMS, HANDOFF_AVATAR);
	static final int REVOKED_LOGIN = 3, GRANTED_LOGIN = 5;
	static final int AWAY = 10, RETURN = 11, REJOIN = 12;
	static final int LAST = HOT ? HotSwap.END : SPLIT ? SplitViews.END : SHARED ? SharedAvatars.END : COMBINED ? Combined.RETURN : MIXED ? 4 : AVATAR ? 3 : REUSE ? 8 : BURST ? 5 : CLUSTER ? MASK.length - 1 : TRACKING ? REJOIN : OBSERVERS ? 9 : TRANSFER ? 5 : 6;
	// Cumulative server traffic to A. Stow, revoke and untrack clear the session.
	// Disconnect releases locally. A fresh grant, tracking start or login installs once.
	static final int[] REFERENCES = {0, 23, 23, 24, 24, 24, 24, 25, 26};
	static final int[] MODELS = AVATAR ? new int[]{0, 1, 1, 2, 3} : REUSE ? new int[]{0, 1, 1, 1, 1, 1, 2, 3, 4}
			: BURST ? new int[]{0, 24, 24, 24, 48, 72}
			: OBSERVERS ? new int[]{0, 1, 1, 1, 1, 1, 1, 2, 2, 3, 3, 4, 5}
			: TRANSFER ? new int[]{0, 1, 1, 1, 1, 1} : new int[]{0, 1, 1, 1, 2, 3, 3};
	static final int[] CLEARS = REUSE ? new int[]{0, 0, 23, 23, 24, 25, 25, 25, 25}
			: BURST ? new int[]{0, 0, 23, 24, 24, 24}
			: OBSERVERS ? new int[]{0, 0, 0, 0, 0, 0, 1, 1, 2, 2, 3, 3, 3}
			: TRANSFER ? new int[]{0, 0, 0, 0, 1, 1} : new int[]{0, 0, 1, 1, 1, 1, 2};

	static int deliveries(int phase) {
		return MODELS[phase] + (RETRY && phase > 0 ? 1 : 0);
	}

	static boolean restartAt(int next) {
		if (MIXED) return next == LAST;
		if (REUSE) return next == LAST;
		if (BURST || AVATAR) return false;
		return TRACKING && next == REJOIN || !TRANSFER && (next == REVOKED_LOGIN || next == GRANTED_LOGIN);
	}

	static boolean active(int phase) {
		if (COMBINED) return Combined.GUN.active(phase);
		if (AVATAR) return phase == 1 || phase == 3 || MIXED && phase == LAST;
		if (REUSE) return phase != 0 && phase != 5;
		if (BURST) return phase == 1 || phase == 2 || phase == 5;
		return TRANSFER ? MODELS[phase] > CLEARS[phase] : phase == 1 || phase == 4 || phase == GRANTED_LOGIN;
	}

	static String hash(Identifier key) {
		if (SHARED && SharedAvatars.KEYS.contains(key)) return HASH_X;
		if (TARGET.equals(key) || MANY && KEYS.contains(key)) return HASH_X;
		if (TWO_GUNS && OTHER.equals(key)) return HASH_Y;
		if (REMOTE_PAIR && Combined.BODY.key().equals(key)) return HASH_Y;
		throw new IllegalArgumentException("Unexpected target " + key);
	}

	static String read(String name) {
		try {
			return Files.readString(DIR.resolve(name)).trim();
		} catch (IOException error) {
			throw new UncheckedIOException(error);
		}
	}

	static boolean has(String name) {
		return Files.isRegularFile(DIR.resolve(name));
	}

	static void mark(String name) {
		try {
			Files.createFile(DIR.resolve(name));
		} catch (IOException error) {
			throw new UncheckedIOException(error);
		}
	}

	static void fail(String role, Throwable error) {
		LogUtils.getLogger().error("PROTECTED_FAIL " + role, error);
		mark("FAIL-" + role);
	}
}
