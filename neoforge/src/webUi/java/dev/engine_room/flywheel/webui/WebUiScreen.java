package dev.engine_room.flywheel.webui;

import java.util.OptionalInt;
import java.util.function.Consumer;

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
	private BundledPage.Load loading;
	private BundledPage page;
	private String failure;
	private int left, top, targetWidth, targetHeight;
	private float pageScale;
	private boolean painted, extracted, pressed, loadingFrame;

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
		targetWidth = Math.round(WIDTH * pageScale);
		targetHeight = Math.round(HEIGHT * pageScale);
		left = (w - targetWidth) / 2;
		top = (h - targetHeight) / 2;
		if (loading != null) {
			loading.resize(pageScale);
		} else if (page == null && failure == null) {
			loading = bundle.load(WIDTH, HEIGHT, pageScale);
		} else if (target != null && (target.width != targetWidth || target.height != targetHeight)) {
			target.resize(targetWidth, targetHeight);
			painted = false;
		}
	}

	@Override
	public void tick() {
		if (loading == null) return;
		RenderSystem.assertOnRenderThread();
		try {
			page = loading.poll();
			if (page == null) return;
			loading = null;
			if (!(minecraft.getMainRenderTarget().getColorTexture() instanceof GlTexture)) {
				throw new IllegalStateException("Flywheel Web UI requires an OpenGL host");
			}
			target = new TextureTarget("Flywheel Web UI", targetWidth, targetHeight, false);
			painted = false;
			drainActions();
		} catch (RuntimeException error) {
			fail(error);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		if (failure != null || loading != null) {
			int x = width / 2, y = height / 2;
			if (failure == null) {
				loadingFrame = true;
				graphics.centeredText(font, "Loading Web UI...", x, y - 12, 0xffffffff);
				graphics.centeredText(font, "Esc to cancel", x, y + 6, 0xffd2dae1);
			} else {
				graphics.centeredText(font, "Could not open Web UI", x, y - 24, 0xffffb49e);
				graphics.centeredText(font, font.plainSubstrByWidth(failure, Math.max(1, width - 24)), x, y - 6, 0xffffffff);
				graphics.centeredText(font, "Enter to retry    Esc to return", x, y + 14, 0xffd2dae1);
			}
			return;
		}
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
		if (page == null || failure != null) return;
		try {
			// Poll on every frame. This also sends queued input to the JS worker.
			boolean dirty = page.dirty();
			drainActions();
			if (!extracted || (painted && !dirty)) return;
			var encoder = RenderSystem.getDevice().createCommandEncoder();
			try (var pass = encoder.createRenderPass(() -> "Flywheel Web UI", target.getColorTextureView(), OptionalInt.of(0))) {
				if (probe != null) probe.beforeDraw();
				page.draw(WIDTH, HEIGHT, pageScale);
				if (probe != null) probe.afterDraw(page, target.width, target.height, pageScale);
			}
			if (!painted) LOG.info("Painted {} Web UI page at {}x{}", bundle.custom() ? "local" : "bundled", target.width, target.height);
			painted = true;
		} catch (RuntimeException error) {
			fail(error);
		}
	}

	void afterRender() {
		if (loadingFrame) {
			loadingFrame = false;
			if (probe != null) probe.afterLoadingFrame(this);
			return;
		}
		if (!extracted) return;
		extracted = false;
		if (failure != null) {
			// The extracted GUI kept a texture view alive through this frame.
			release();
		} else if (probe != null && minecraft.getOverlay() == null) {
			if (page.settled()) {
				drainActions();
				probe.afterRender(this, left, top, pageScale);
			} else {
				probe.waitingForUpdate();
			}
		}
	}

	@Override
	public void mouseMoved(double x, double y) {
		// During the probe, synthetic button events already supply the pointer position.
		if (probe == null) input(p -> p.move(pageX(x), pageY(y)));
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (page == null || event.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
		float x = pageX(event.x());
		float y = pageY(event.y());
		if (x < 0 || x >= WIDTH || y < 0 || y >= HEIGHT) return false;
		pressed = true;
		return input(p -> p.mouse(x, y, true));
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (!pressed || event.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT) return false;
		pressed = false;
		return input(p -> p.mouse(pageX(event.x()), pageY(event.y()), false));
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (failure != null && (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER)) {
			failure = null;
			loading = bundle.load(WIDTH, HEIGHT, pageScale);
			return true;
		}
		String key = switch (event.key()) {
			case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> "Enter";
			case GLFW.GLFW_KEY_SPACE -> " ";
			case GLFW.GLFW_KEY_BACKSPACE -> "Backspace";
			case GLFW.GLFW_KEY_TAB -> "Tab";
			default -> null;
		};
		if (key == null) return super.keyPressed(event);
		return input(p -> p.key(key));
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		return event.isAllowedChatCharacter() && input(p -> p.input(event.codepointAsString()));
	}

	private boolean input(Consumer<BundledPage> action) {
		if (page == null || failure != null) return false;
		try {
			action.accept(page);
		} catch (RuntimeException error) {
			fail(error);
		}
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
		release();
	}

	private void fail(RuntimeException error) {
		if (probe != null || !bundle.custom()) throw error;
		LOG.error("Local Web UI page failed. Enter retries the file.", error);
		Throwable cause = error;
		while (cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause();
		String message = cause.getMessage();
		failure = message == null || message.isBlank() ? cause.getClass().getSimpleName() : message.lines().findFirst().orElse("");
		if (!extracted) release();
	}

	private void release() {
		RenderSystem.assertOnRenderThread();
		if (loading != null) {
			loading.abandon();
			loading = null;
		}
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
			pressed = extracted = loadingFrame = false;
		}
	}
}
