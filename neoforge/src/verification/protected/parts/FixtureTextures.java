import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;

import javax.imageio.ImageIO;

/** Headless JDK-only generator. Input is the public test gear's icon. */
class FixtureTextures {
	public static void main(String[] args) throws IOException {
		Path out = Path.of(args[0]);
		BufferedImage icon = ImageIO.read(out.resolve("gear_icon.png").toFile());
		if (icon.getWidth() != 32 || icon.getHeight() != 8) throw new IOException("Expected 32x8 test gear");
		BufferedImage gear = new BufferedImage(64, 8, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 8; y++) {
			for (int x = 0; x < 32; x++) {
				gear.setRGB(x, y, icon.getRGB(x, y));
				gear.setRGB(x + 32, y, 0x8056dbff);
			}
		}
		ImageIO.write(gear, "png", out.resolve("gear.png").toFile());
		part(out, "muzzle", 0xffbd5123, 0xffffc34b);
		part(out, "brake", 0xff008384, 0xff32edd7);
		part(out, "grip", 0xff512b38, 0xffec894b);
		part(out, "scope", 0xff3a2330, 0xffffd96e);
		BufferedImage optic = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 32; y++)
			for (int x = 0; x < 64; x++) optic.setRGB(x, y, y < 8 ? 0xff261832 : 0xffff164d);
		ImageIO.write(optic, "png", out.resolve("optic.png").toFile());
	}

	private static void part(Path out, String name, int base, int trim) throws IOException {
		BufferedImage texture = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) texture.setRGB(x, y, y < 8 ? base : trim);
		}
		ImageIO.write(texture, "png", out.resolve(name + ".png").toFile());
	}
}
