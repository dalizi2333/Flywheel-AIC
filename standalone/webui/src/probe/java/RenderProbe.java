import dev.flywheelui.gl.GlUiRenderer;

public final class RenderProbe {
	public static void main(String[] args) {
		try (var window = new ProbeWindow(false)) {
			try (var renderer = new GlUiRenderer()) {
				PixelProbe.run(renderer);
			}
			HostStateProbe.run();
		}
	}
}
