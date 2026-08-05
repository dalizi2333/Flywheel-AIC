package dev.engine_room.flywheel.backend.iris;

import org.junit.jupiter.api.Test;

import dev.engine_room.flywheel.api.layout.Layout;

class IrisVertexLayoutTest {
	@Test
	void layoutOffsets() {
		Layout layout = IrisVertex.LAYOUT;

		System.out.println("STRIDE = " + layout.byteSize());
		for (Layout.Element element : layout.elements()) {
			System.out.println(element.name() + " @ " + element.byteOffset() + " size=" + element.type().byteSize() + " padded=" + element.paddedByteSize());
		}

		org.junit.jupiter.api.Assertions.assertEquals(56, layout.byteSize());
		org.junit.jupiter.api.Assertions.assertEquals(0, layout.asMap().get("position").byteOffset());
		org.junit.jupiter.api.Assertions.assertEquals(12, layout.asMap().get("color").byteOffset());
		org.junit.jupiter.api.Assertions.assertEquals(16, layout.asMap().get("tex").byteOffset());
		org.junit.jupiter.api.Assertions.assertEquals(24, layout.asMap().get("light").byteOffset());
		org.junit.jupiter.api.Assertions.assertEquals(28, layout.asMap().get("normal").byteOffset());
		org.junit.jupiter.api.Assertions.assertEquals(32, layout.asMap().get("entity").byteOffset());
		org.junit.jupiter.api.Assertions.assertEquals(36, layout.asMap().get("midTexCoord").byteOffset());
		org.junit.jupiter.api.Assertions.assertEquals(44, layout.asMap().get("tangent").byteOffset());
		org.junit.jupiter.api.Assertions.assertEquals(48, layout.asMap().get("midBlock").byteOffset());
		org.junit.jupiter.api.Assertions.assertEquals(52, layout.asMap().get("overlay").byteOffset());
	}
}
