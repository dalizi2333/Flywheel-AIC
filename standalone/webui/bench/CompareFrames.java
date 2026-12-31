import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import javax.imageio.ImageIO;

/** Compare the opaque test panel after both clients have exited, excluding the moving panorama. */
public final class CompareFrames {
	public static void main(String[] args) throws Exception {
		Path reports = Path.of(args[0]);
		StringBuilder report = new StringBuilder("NeoForge base client and Sodium + Iris composite comparison\n");
		for (String suffix : new String[]{"", "-resized"}) {
			BufferedImage nativeFrame = ImageIO.read(reports.resolve("webUiTest" + suffix + ".png").toFile());
			BufferedImage compatFrame = ImageIO.read(reports.resolve("webUiTestCompat" + suffix + ".png").toFile());
			int w = nativeFrame.getWidth(), h = nativeFrame.getHeight();
			if (compatFrame.getWidth() != w || compatFrame.getHeight() != h)
				throw new AssertionError("Mismatched frame dimensions");
			double scale = Math.min(w / 960., h / 540.);
			int ox = (w - (int) Math.round(scale * 960)) / 2;
			int oy = (h - (int) Math.round(scale * 540)) / 2;
			int left = ox + (int) Math.ceil(62 * scale), right = ox + (int) Math.floor(898 * scale);
			int top = oy + (int) Math.ceil(54 * scale), bottom = oy + (int) Math.floor(486 * scale);
			int changed = 0, inside = 0;
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					if (nativeFrame.getRGB(x, y) == compatFrame.getRGB(x, y)) continue;
					changed++;
					if (x >= left && x < right && y >= top && y < bottom) inside++;
				}
			}
			int total = (right - left) * (bottom - top);
			report.append(String.format(Locale.ROOT,
					"%dx%d, panel interior [%d,%d)-[%d,%d), changed %d/%d pixels. " +
					"Full-frame differences including animated panorama: %d/%d pixels.%n",
					w, h, left, top, right, bottom, inside, total, changed, w * h));
			if (inside != 0 || total <= 0) throw new AssertionError(report.toString());
		}
		System.out.print(report);
		Files.writeString(reports.resolve("comparison.txt"), report);
	}
}
