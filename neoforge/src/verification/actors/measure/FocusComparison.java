import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;
import javax.imageio.ImageIO;

/**
 * Compare only the public, local Mare-io captures produced by actors/lighting.
 * Camera, materials, size, exposure settings and shader pack must match. Change only focus.
 */
public final class FocusComparison {
	private record Detail(double brightness, double laplacian) {}

	private static BufferedImage image(Path folder, String name) throws IOException {
		var result = ImageIO.read(folder.resolve(name + ".png").toFile());
		if (result.getWidth() != 854 || result.getHeight() != 480) throw new AssertionError("Use the default 854 x 480 camera");
		return result;
	}

	private static double y(BufferedImage image, int x, int y) {
		int c = image.getRGB(x, y);
		return (c >> 16 & 255) * .2126 + (c >> 8 & 255) * .7152 + (c & 255) * .0722;
	}

	private static Detail detail(BufferedImage image, int x0, int x1, int y0, int y1) {
		int count = (x1 - x0) * (y1 - y0);
		double sum = 0, energy = 0;
		for (int x = x0; x < x1; x++) {
			for (int r = y0; r < y1; r++) {
				double value = y(image, x, r);
				double high = 4 * value - y(image, x+1, r) - y(image, x-1, r) - y(image, x, r+1) - y(image, x, r-1);
				energy += high * high;
				sum += value;
			}
		}
		return new Detail(sum / count, Math.sqrt(energy / count));
	}

	// Keep the face and jacket clear of the silhouette, and the bricks clear of poles and sky.
	private static Detail actor(BufferedImage image) { return detail(image, 407, 447, 232, 327); }
	private static Detail wall(BufferedImage image) { return detail(image, 328, 392, 138, 212); }

	// A fixed patch left of the feet, and an equally sized control further left on the floor.
	private static void shadow(Path near) throws IOException {
		var cast = image(near, "restored");
		var off = image(near, "no-caster");
		var back = image(near, "caster-back");
		double a = detail(cast, 338, 374, 325, 343).brightness;
		double b = detail(off, 338, 374, 325, 343).brightness;
		double c = detail(back, 338, 374, 325, 343).brightness;
		double control = Math.abs(detail(cast, 225, 261, 325, 343).brightness - detail(off, 225, 261, 325, 343).brightness);
		System.out.printf(Locale.ROOT, "LIGHT_CASTER floor=%.2f->%.2f->%.2f controlDelta=%.2f%n", a, b, c, control);
		if (b - Math.max(a, c) < 20 + control || Math.abs(a - c) > 15)
			throw new AssertionError("Missing cast shadow or unreliable A/B control");
	}

	public static void main(String[] args) throws IOException {
		if (args.length != 2) throw new IllegalArgumentException("Supply the near and far ViewerA folders");
		var near = Path.of(args[0]);
		var far = Path.of(args[1]);
		shadow(near);
		var direct = image(near, "local-actor");
		var distant = image(far, "local-actor");
		var actor = actor(direct);
		var shaded = actor(image(near, "shade"));
		var restored = actor(image(near, "restored"));
		var blurred = actor(distant);
		var brick = wall(direct);
		var focused = wall(distant);
		System.out.printf(Locale.ROOT, "LIGHT_COMPARE actorBrightness=%.2f shade=%.2f restored=%.2f actorDetail=%.2f->%.2f wallDetail=%.2f->%.2f%n",
				actor.brightness, shaded.brightness, restored.brightness, actor.laplacian, blurred.laplacian, brick.laplacian, focused.laplacian);
		if (!(shaded.brightness < .9 * actor.brightness && Math.abs(actor.brightness - restored.brightness) < .1 * actor.brightness))
			throw new AssertionError("Lighting did not respond to the roof or failed to recover");
		if (!(blurred.laplacian < .9 * actor.laplacian && focused.laplacian > 1.1 * brick.laplacian))
			throw new AssertionError("Expected subject and background to respond in opposite directions");
		System.out.println("LIGHT_COMPARE_PASS");
	}
}
