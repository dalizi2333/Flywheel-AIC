package dev.flywheelui.web;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteOrder;
import java.util.Base64;

import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import org.graalvm.polyglot.Value;

/** ImageData is unassociated RGBA. The backing surface uses premultiplied ARGB. */
final class CanvasPixels {
	private CanvasPixels() {}

	static void transfer(BufferedImage image, Value[] a, boolean put) {
		Value bytes = a[1];
		int offset = a[2].asInt(), w = a[3].asInt(), h = a[4].asInt(), dx = a[5].asInt(), dy = a[6].asInt();
		if (!Bitmap.allowed(w, h) || offset < 0 || !bytes.hasBufferElements() || !put && !bytes.isBufferWritable()
				|| offset + 4L * w * h > bytes.getBufferSize()) throw new IllegalArgumentException("Invalid ImageData");
		// getImageData starts with zero-initialized storage, so all out-of-bounds pixels stay transparent.
		int left = (int) Math.max(0, -(long) dx), top = (int) Math.max(0, -(long) dy);
		if (left < 0 || top < 0) return;
		int right = (int) Math.min(w, (long) image.getWidth() - dx);
		int bottom = (int) Math.min(h, (long) image.getHeight() - dy);
		if (put) {
			left = Math.max(left, a[7].asInt());
			top = Math.max(top, a[8].asInt());
			right = Math.min(right, a[9].asInt());
			bottom = Math.min(bottom, a[10].asInt());
		}
		for (int y = top; y < bottom; y++) {
			long i = offset + 4L * (y * w + left);
			for (int x = left; x < right; x++, i += 4) {
				if (put) image.setRGB(x + dx, y + dy, Integer.rotateRight(bytes.readBufferInt(ByteOrder.BIG_ENDIAN, i), 8));
				else bytes.writeBufferInt(ByteOrder.BIG_ENDIAN, i, Integer.rotateLeft(image.getRGB(x + dx, y + dy), 8));
			}
		}
	}

	static String encode(BufferedImage source, boolean jpeg, float quality) {
		var image = source;
		if (jpeg) {
			image = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
			var g = image.createGraphics();
			try {
				g.drawImage(source, 0, 0, null);
			} finally {
				g.dispose();
			}
		}
		String format = jpeg ? "jpeg" : "png";
		var output = new ByteArrayOutputStream();
		try (var stream = new MemoryCacheImageOutputStream(output)) {
			var candidates = ImageIO.getImageWritersByFormatName(format);
			if (!candidates.hasNext()) return "data:,";
			var writer = candidates.next();
			try {
				writer.setOutput(stream);
				var params = writer.getDefaultWriteParam();
				if (jpeg) {
					params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
					params.setCompressionQuality(quality);
				}
				writer.write(null, new javax.imageio.IIOImage(image, null, null), params);
			} finally {
				writer.dispose();
			}
		} catch (IOException e) {
			return "data:,";
		}
		return "data:image/" + format + ";base64," + Base64.getEncoder().encodeToString(output.toByteArray());
	}
}
