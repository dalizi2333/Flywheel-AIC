package dev.engine_room.flywheel.webui;

import java.util.OptionalInt;

import org.joml.Matrix3x2f;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.network.chat.Component;

/**
 * Render the page in its own Minecraft color pass. The extracted GUI samples the
 * texture later in the same frame, using Minecraft's premultiplied pipeline.
 */
final class WebUiScreen extends Screen {
	static final int WIDTH = 960;
	static final int HEIGHT = 540;
	private static final Logger LOG = LoggerFactory.getLogger(WebUiScreen.class);
	private final Screen previous;
	private final BundledPage.Bundle bundle;
	private final WebUiProbe probe;
	private TextureTarget target;
	private BundledPage page;
	private int left, top;
	private float pageScale;
	private boolean painted, extracted, pressed;

	WebUiScreen(Screen previous, BundledPage.Bundle bundle, WebUiProbe probe) {
		super(Component.literal("Flywheel Web UI"));
		this.previous = previous;
		this.bundle = bundle;
		this.probe = probe;
	}

	@Override
	protected void init() {
		RenderSystem.assertOnRenderThread();
		var window = minecraft.getWindow();
		int w = Math.max(1, window.getWidth());
		int h = Math.max(1, window.getHeight());
		pageScale = Math.min((float) w / WIDTH, (float) h / HEIGHT);
		int targetWidth = Math.round(WIDTH * pageScale);
		int targetHeight = Math.round(HEIGHT * pageScale);
		left = (w - targetWidth) / 2;
		top = (h - targetHeight) / 2;
		if (target == null) {
			if (!(minecraft.getMainRenderTarget().getColorTexture() instanceof GlTexture)) {
				throw new IllegalStateException("Flywheel Web UI requires an OpenGL host");
			}
			target = new TextureTarget("Flywheel Web UI", targetWidth, targetHeight, false);
			try {
				page = bundle.open();
			} catch (RuntimeException | Error failure) {
				target.destroyBuffers();
				target = null;
				throw failure;
			}
			painted = false;
		} else if (target.width != targetWidth || target.height != targetHeight) {
			target.resize(targetWidth, targetHeight);
			painted = false;
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		// The GUI projection scales back by the integer GUI scale. Use integral framebuffer
		// coordinates so one atlas pixel lands on one display pixel even at fractional DPI.
		var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
		var pose = new Matrix3x2f(graphics.pose()).scale(1f / minecraft.getWindow().getGuiScale());
		graphics.submitGuiElementRenderState(new BlitRenderState(
				RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA,
				TextureSetup.singleTexture(target.getColorTextureView(), sampler),
				pose, left, top, left + target.width, top + target.height,
				0f, 1f, 1f, 0f, -1, graphics.peekScissorStack()));
		extracted = true;
	}

	// RenderFrameEvent.Pre follows extraction. No GL calls run during extractRenderState.
	void paint() {
		RenderSystem.assertOnRenderThread();
		if (!extracted || (painted && !page.dirty())) return;
		var encoder = RenderSystem.getDevice().createCommandEncoder();
		try (var pass = encoder.createRenderPass(() -> "Flywheel Web UI", target.getColorTextureView(), OptionalInt.of(0))) {
			if (probe != null) probe.beforeDraw();
			page.draw(WIDTH, HEIGHT, pageScale);
			if (probe != null) probe.afterDraw(page, target.width, target.height, pageScale);
		}
		if (!painted) LOG.info("Painted {} Web UI page at {}x{}",
				System.getProperty("flywheel.webui.page") == null ? "bundled" : "local", target.width, target.height);
		painted = true;
	}

	void afterRender() {
		if (!extracted) return;
		extracted = false;
		if (probe != null && minecraft.getOverlay() == null) {
			probe.afterRender(this, left, top, pageScale);
		}
	}

	@Override
	public void mouseMoved(double x, double y) {
		// During the probe, synthetic button events already supply the pointer position.
		if (probe == null) page.move(pageX(x), pageY(y));
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
		float x = pageX(event.x());
		float y = pageY(event.y());
		if (x < 0 || x >= WIDTH || y < 0 || y >= HEIGHT) return false;
		pressed = true;
		handleMouse(event, true);
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (!pressed || event.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
		pressed = false;
		handleMouse(event, false);
		return true;
	}

	private void handleMouse(MouseButtonEvent event, boolean down) {
		page.mouse(pageX(event.x()), pageY(event.y()), down);
		drainActions();
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		String key = switch (event.key()) {
			case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> "Enter";
			case GLFW.GLFW_KEY_SPACE -> " ";
			case GLFW.GLFW_KEY_BACKSPACE -> "Backspace";
			case GLFW.GLFW_KEY_TAB -> "Tab";
			default -> null;
		};
		if (key == null) return super.keyPressed(event);
		page.key(key);
		drainActions();
		return true;
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (!event.isAllowedChatCharacter()) return false;
		page.input(event.codepointAsString());
		drainActions();
		return true;
	}

	private void drainActions() {
		String action;
		while ((action = page.pollAction()) != null) {
			LOG.info("Web UI action {}", action);
			if (probe != null) probe.action(action);
		}
	}

	private float pageX(double x) {
		// MouseHandler uses the rounded GUI size, unlike the projection matrix.
		return (float) ((x * minecraft.getWindow().getWidth() / width - left) / pageScale);
	}

	private float pageY(double y) {
		return (float) ((y * minecraft.getWindow().getHeight() / height - top) / pageScale);
	}

	@Override
	public void onClose() {
		minecraft.setScreen(previous);
	}

	@Override
	public void removed() {
		RenderSystem.assertOnRenderThread();
		try {
			if (page != null) page.close();
		} finally {
			page = null;
			if (target != null) {
				var texture = (GlTexture) target.getColorTexture();
				target.destroyBuffers();
				if (probe != null) probe.released(texture);
			}
			target = null;
			pressed = extracted = false;
		}
	}
}
