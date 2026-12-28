package dev.engine_room.flywheel.s0;

import java.util.List;

import com.mojang.blaze3d.vertex.MeshData;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.DynamicUniforms;
import net.minecraft.client.renderer.SubmitNodeStorage.ItemSubmit;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;

/** Render-thread counters for one single-material gear with no foil or outline. */
public final class FrameStats {
	private static final int GEAR_QUADS = 66;
	static final Identifier GEAR = Identifier.fromNamespaceAndPath("flywheel_s0", "gear");
	public static FrameStats current;

	enum Scene {
		REDRAW, READY, HAND
	}

	final Scene scene;
	final int subdivisions;
	final int vertices;
	private List<BakedQuad> mesh;
	private RenderType pending;
	private boolean drawing;

	int lookups;
	int redraws;
	int hand;
	int gui;
	int cpuVertices;
	int streamedBytes;
	int staticBytes;
	int uniformBytes;
	int draws;
	int indices;

	FrameStats(Scene scene, int subdivisions, List<BakedQuad> mesh) {
		this.scene = scene;
		this.subdivisions = subdivisions;
		this.vertices = GEAR_QUADS * 4 * subdivisions * subdivisions;
		this.mesh = mesh;
	}

	// Only mark the gear. Recipe toasts can also use this atlas.
	public boolean isGear(ItemStackRenderState item) {
		return item instanceof TrackingItemStackRenderState tracked && tracked.getModelIdentity() instanceof List<?> key
				&& !key.isEmpty() && key.getFirst() == Minecraft.getInstance().getModelManager().getItemModel(GEAR);
	}

	public boolean forceRedraw() {
		return scene == Scene.REDRAW;
	}

	public List<BakedQuad> selectMesh(List<BakedQuad> quads) {
		if (quads.isEmpty()) {
			return quads;
		}
		var sprite = quads.getFirst().materialInfo().sprite().contents().name();
		if (!sprite.getNamespace().equals("flywheel_testmodelmod") || !sprite.getPath().startsWith("block/gpu_item_probe/")) {
			return quads;
		}
		if (mesh == null) {
			if (quads.size() != GEAR_QUADS || quads.stream().anyMatch(q -> q.materialInfo().itemRenderType() != quads.getFirst().materialInfo().itemRenderType())) {
				throw new IllegalStateException("Expected the 66-quad gear in one batch");
			}
			mesh = GearMesh.subdivide(quads, subdivisions);
		}
		return mesh;
	}

	List<BakedQuad> mesh() {
		return mesh;
	}

	public void beginItem(ItemSubmit item) {
		if (item.quads() != mesh) {
			return;
		}
		if (item.foilType() != ItemStackRenderState.FoilType.NONE || item.outlineColor() != 0) {
			throw new IllegalStateException("S0 expects a gear without foil or outline");
		}
		if (item.displayContext().firstPerson()) {
			hand++;
		} else if (item.displayContext() == ItemDisplayContext.GUI) {
			gui++;
		} else {
			throw new IllegalStateException("Unexpected gear context " + item.displayContext());
		}
		drawing = true;
	}

	public void endItem(boolean taken) {
		if (drawing && !taken) {
			// Vanilla queues its batch until endBatch. Account for the actual mesh there.
			pending = mesh.getFirst().materialInfo().itemRenderType();
		}
		drawing = false;
	}

	public void beginBatch(RenderType type, MeshData data) {
		if (type == pending) {
			int count = data.drawState().vertexCount();
			if (count != vertices) {
				throw new IllegalStateException("Mixed or split gear batch: " + count);
			}
			drawing = true;
			pending = null;
			// No foil or outline. Each vertex in this immediate batch was posed once by putBakedQuad.
			cpuVertices += count;
			streamedBytes += data.vertexBuffer().remaining();
		}
	}

	public void endBatch() {
		drawing = false;
	}

	public void upload(int bytes) {
		if (drawing) {
			staticBytes += bytes;
		}
	}

	public void transform() {
		if (drawing) {
			uniformBytes += DynamicUniforms.TRANSFORM_UBO_SIZE;
		}
	}

	public void draw(int count, int instances) {
		if (drawing) {
			draws++;
			indices += count * instances;
		}
	}

	public void lookup() {
		lookups++;
	}

	public void redraw() {
		redraws++;
	}

	void check(boolean gpu) {
		int expected = scene == Scene.READY ? 0 : 1;
		int expectedGui = scene == Scene.REDRAW ? 1 : 0;
		int expectedCpu = gpu ? 0 : expected * vertices;
		if (mesh == null || pending != null || drawing || lookups != 1 || redraws != expectedGui || gui != expectedGui
				|| hand != expected - expectedGui || draws != expected || indices != expected * vertices / 2 * 3
				|| cpuVertices != expectedCpu || streamedBytes != expectedCpu * mesh.getFirst().materialInfo().itemRenderType().format().getVertexSize()
				|| staticBytes != 0 || (gpu && uniformBytes != expected * DynamicUniforms.TRANSFORM_UBO_SIZE)) {
			throw new IllegalStateException("Invalid sample " + scene + ", vertices=" + vertices + ", lookups=" + lookups
					+ ", redraws=" + redraws + ", hand=" + hand + ", gui=" + gui + ", draws=" + draws + ", indices=" + indices
					+ ", CPU vertices=" + cpuVertices + ", stream=" + streamedBytes + ", static=" + staticBytes + ", UBO=" + uniformBytes);
		}
	}
}
