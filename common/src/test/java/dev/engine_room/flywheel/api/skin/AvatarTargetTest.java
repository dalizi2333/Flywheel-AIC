package dev.engine_room.flywheel.api.skin;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class AvatarTargetTest {
	private final UUID a = UUID.fromString("bb195f8f-715f-4ba5-8820-268cfd5ffb15");
	private final UUID b = UUID.fromString("efab8101-c23d-41fd-8862-521febc004a7");

	@Test
	void remoteTargetIsRelativeToOneViewer() {
		String key = AvatarTarget.remote(b);
		assertEquals("ysm:player/" + b, key);
		assertEquals(b, AvatarTarget.player(key));
		assertTrue(AvatarTarget.validFor(a, key));
		assertFalse(AvatarTarget.validFor(b, key));
		assertTrue(AvatarTarget.validFor(b, "ysm:active"));
		assertNull(AvatarTarget.player(AvatarTarget.ACTIVE));
	}

	@Test
	void rejectAliasesAndTargetsOutsideThePlayerNamespace() {
		assertNull(AvatarTarget.player(null));
		for (String target : List.of("ysm:player/1-2-3-4-5", "ysm:player/" + b.toString().toUpperCase(Locale.ROOT),
				"ysm:player/" + b + "/", "other:player/" + b, "flywheel:instance/" + b, "ysm:player/" + "g".repeat(36))) {
			assertNull(AvatarTarget.player(target));
			assertFalse(AvatarTarget.validFor(a, target));
		}
	}
}
