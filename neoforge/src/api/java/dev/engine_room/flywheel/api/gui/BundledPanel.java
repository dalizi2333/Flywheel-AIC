package dev.engine_room.flywheel.api.gui;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.function.Consumer;

import org.joml.Matrix3x2f;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.logging.LogUtils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.lifecycle.ClientStoppedEvent;

/**
 * A client screen's optional interactive layer. The owner supplies a trusted page from its mod JAR,
 * keeps domain objects and previews in Java, and validates actions during {@link #tick}.
 * Call {@link #close} from Screen.removed(). All operations run on the Minecraft client thread.
 */
public final class BundledPanel implements AutoCloseable {
	private static final Logger LOG = LogUtils.getLogger();
	private static final List<BundledPanel> ACTIVE = new ArrayList<>();
	private final Screen owner;
	private final int width, height;
	private PanelViewport view;
	private BundledPage.Load loading;
	private BundledPage page;
	private TextureTarget target;
	private String requested, sent;
	private boolean pressed, paused, painted, visible, extracted, failed, closed;

	/** Called once by the physical client entry point. Does not initialize the optional runtime. */
	public static void install(IEventBus bus) {
		bus.addListener((RenderFrameEvent.Pre event) -> {
			for (int i = ACTIVE.size() - 1; i >= 0; --i) {
				BundledPanel panel = ACTIVE.get(i);
				if (panel.owner == Minecraft.getInstance().screen && !panel.closed) panel.paint();
			}
		});
		bus.addListener((RenderFrameEvent.Post event) -> {
			for (int i = ACTIVE.size() - 1; i >= 0; --i) {
				BundledPanel panel = ACTIVE.get(i);
				panel.extracted = false;
				if (panel.closed) panel.release();
				else panel.resizeAfterFrame();
			}
		});
		bus.addListener((ClientStoppedEvent event) -> {
			for (BundledPanel panel : List.copyOf(ACTIVE)) {
				panel.extracted = false;
				panel.close();
			}
			BundledPage.shutdown();
		});
	}

	/** Only pass a class and a literal, private resource path from your own code. */
	public static BundledPanel open(Screen owner, Class<?> anchor, String resource, int width, int height) {
		RenderSystem.assertOnRenderThread();
		if (width <= 0 || height <= 0 || !resource.startsWith("/") || resource.startsWith("/assets/")
				|| resource.startsWith("/data/") || resource.contains("..") || resource.contains("\\")
				|| !resource.endsWith(".html")) {
			throw new IllegalArgumentException("Expected a private absolute HTML resource and a positive view size");
		}
		var panel = new BundledPanel(owner, width, height);
		if (System.getProperty("flywheel.webui.bundle", "").isBlank()) {
			panel.failed = true;
			return panel;
		}
		try (var input = anchor.getResourceAsStream(resource)) {
			if (input == null) throw new IOException("Missing GUI resource " + resource);
			String html = new String(input.readAllBytes(), StandardCharsets.UTF_8);
			panel.loading = BundledPage.runtime().loadHtml(html, width, height, panel.view.scale());
			ACTIVE.add(panel);
		} catch (IOException | RuntimeException | LinkageError error) {
			panel.fail(error);
		}
		return panel;
	}

	private BundledPanel(Screen owner, int width, int height) {
		this.owner = Objects.requireNonNull(owner);
		this.width = width;
		this.height = height;
		view = viewport();
	}

	private PanelViewport viewport() {
		var window = Minecraft.getInstance().getWindow();
		return PanelViewport.fit(window.getWidth(), window.getHeight(), window.getGuiScaledWidth(),
				window.getGuiScaledHeight(), window.getGuiScale(), width, height);
	}

	/** Safe to query while loading. Native controls should only give way once the panel is visible. */
	public boolean ready() {
		return visible && !closed;
	}

	/** No runtime was configured, or loading, input or rendering failed. */
	public boolean failed() {
		return failed;
	}

	/** Coalesce updates before handing off to the UI worker. Never pass protected assets or scripts. */
	public void present(String json) {
		if (!failed && !closed) requested = Objects.requireNonNull(json);
	}

	/** Deliver bounded action strings on the screen tick, outside extraction or a render pass. */
	public void tick(Consumer<String> handler) {
		for (int i = 0; i < 32 && ready() && owner == Minecraft.getInstance().screen; i++) {
			String action;
			try {
				action = page.pollAction();
			} catch (RuntimeException | LinkageError error) {
				fail(error);
				return;
			}
			if (action == null) return;
			handler.accept(action);
		}
	}

	/** Submit the last texture, then let the owner submit native item/model previews on top. */
	public boolean extract(GuiGraphicsExtractor graphics) {
		if (!ready()) return false;
		view = viewport();
		var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
		var pose = new Matrix3x2f(graphics.pose()).scale(1f / view.guiScale());
		graphics.submitGuiElementRenderState(new BlitRenderState(
				RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA,
				TextureSetup.singleTexture(target.getColorTextureView(), sampler),
				pose, view.left(), view.top(), view.left() + view.pixelsWide(), view.top() + view.pixelsHigh(),
				0f, 1f, 1f, 0f, -1, graphics.peekScissorStack()));
		extracted = true;
		return true;
	}

	public int guiX(double x) { return view.guiX(x); }
	public int guiY(double y) { return view.guiY(y); }
	public float pageX(double x) { return view.pageX(x); }
	public float pageY(double y) { return view.pageY(y); }

	// Pre follows GUI extraction. Resize or release a previously submitted texture only after Post.
	private void paint() {
		RenderSystem.assertOnRenderThread();
		try {
			if (!extracted) view = viewport();
			if (loading != null) {
				loading.resize(view.scale());
				page = loading.poll();
				if (page == null) return;
				loading = null;
				if (!(Minecraft.getInstance().getMainRenderTarget().getColorTexture() instanceof GlTexture)) {
					throw new IllegalStateException("The optional GUI runtime requires OpenGL");
				}
				target = new TextureTarget("Flywheel GUI panel", view.pixelsWide(), view.pixelsHigh(), false);
			}
			focus();
			if (!Objects.equals(requested, sent)) {
				page.present(requested);
				sent = requested;
			}
			boolean dirty = page.dirty();
			// The first draw kicks the queued state update. Keep the native screen live
			// until the first state has been consumed, so no empty template is clickable.
			boolean show = visible || sent == null || (painted && (dirty || page.settled()));
			if (!painted || dirty) {
				var encoder = RenderSystem.getDevice().createCommandEncoder();
				try (var pass = encoder.createRenderPass(() -> "Flywheel GUI panel", target.getColorTextureView(), OptionalInt.of(0))) {
					page.draw(width, height, view.scale());
				}
				painted = true;
			}
			if (!visible && show) {
				visible = true;
				LOG.debug("Showing Flywheel GUI on {} at {}x{}", owner.getClass().getName(), target.width, target.height);
			}
		} catch (RuntimeException | LinkageError error) {
			fail(error);
		}
	}

	private void resizeAfterFrame() {
		if (target == null || (target.width == view.pixelsWide() && target.height == view.pixelsHigh())) return;
		try {
			target.resize(view.pixelsWide(), view.pixelsHigh());
			painted = false;
		} catch (RuntimeException | LinkageError error) {
			fail(error);
		}
	}

	private void focus() {
		boolean inactive = !Minecraft.getInstance().isWindowActive();
		if (inactive == paused) return;
		paused = inactive;
		if (paused) pressed = false;
		page.paused(paused);
	}

	private boolean input(Consumer<BundledPage> action) {
		if (!ready() || owner != Minecraft.getInstance().screen) return false;
		try {
			focus();
			if (paused) return false;
			action.accept(page);
		} catch (RuntimeException | LinkageError error) {
			fail(error);
		}
		return true;
	}

	public boolean mouseMoved(double x, double y) {
		return input(p -> p.move(pageX(x), pageY(y)));
	}

	private boolean inside(float x, float y) {
		return x >= 0 && y >= 0 && x < width && y < height;
	}

	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
		float x = pageX(event.x());
		float y = pageY(event.y());
		if (!inside(x, y)) return false;
		return input(p -> {
			pressed = true;
			p.mouse(x, y, true);
		});
	}

	public boolean mouseReleased(MouseButtonEvent event) {
		if (event.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT || !pressed) return false;
		pressed = false;
		return input(p -> p.mouse(pageX(event.x()), pageY(event.y()), false));
	}

	public boolean mouseScrolled(double x, double y, double dx, double dy) {
		float px = pageX(x), py = pageY(y);
		return inside(px, py) && input(p -> p.wheel(px, py, (float) dx, (float) -dy));
	}

	public boolean keyPressed(KeyEvent event) {
		String key = switch (event.key()) {
			case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> "Enter";
			case GLFW.GLFW_KEY_SPACE -> " ";
			case GLFW.GLFW_KEY_BACKSPACE -> "Backspace";
			case GLFW.GLFW_KEY_TAB -> "Tab";
			case GLFW.GLFW_KEY_DELETE -> "Delete";
			case GLFW.GLFW_KEY_LEFT -> "ArrowLeft";
			case GLFW.GLFW_KEY_RIGHT -> "ArrowRight";
			case GLFW.GLFW_KEY_UP -> "ArrowUp";
			case GLFW.GLFW_KEY_DOWN -> "ArrowDown";
			case GLFW.GLFW_KEY_HOME -> "Home";
			case GLFW.GLFW_KEY_END -> "End";
			case GLFW.GLFW_KEY_PAGE_UP -> "PageUp";
			case GLFW.GLFW_KEY_PAGE_DOWN -> "PageDown";
			case GLFW.GLFW_KEY_A -> event.hasControlDownWithQuirk() ? "a" : null;
			default -> null;
		};
		return key != null && input(p -> p.key(key, event.hasShiftDown(), event.hasControlDownWithQuirk()));
	}

	public boolean charTyped(CharacterEvent event) {
		return event.isAllowedChatCharacter() && input(p -> p.input(event.codepointAsString()));
	}

	private void fail(Throwable cause) {
		failed = true;
		LOG.warn("Flywheel GUI unavailable for {}, returning to the native screen", owner.getClass().getName(), cause);
		close();
	}

	@Override
	public void close() {
		RenderSystem.assertOnRenderThread();
		closed = true;
		if (!extracted) release();
	}

	private void release() {
		ACTIVE.remove(this);
		requested = sent = null;
		try {
			if (loading != null) loading.abandon();
			if (page != null) page.close();
		} catch (RuntimeException | LinkageError error) {
			LOG.warn("Failed to close Flywheel GUI for {}", owner.getClass().getName(), error);
		} finally {
			loading = null;
			page = null;
			if (target != null) target.destroyBuffers();
			target = null;
		}
	}
}
