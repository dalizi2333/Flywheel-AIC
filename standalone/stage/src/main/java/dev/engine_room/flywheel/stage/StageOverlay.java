package dev.engine_room.flywheel.stage;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.util.function.Consumer;
import org.lwjgl.BufferUtils;

/** Native UI is available before the first browser paint, even with an empty offline cache. */
final class StageOverlay {
	private static final Color INK = new Color(0x402619);
	private static final Color PAPER = new Color(255, 249, 225, 247);

	private static ByteBuffer paint(Consumer<Graphics2D> draw) {
		var image = new BufferedImage(Stage.W, Stage.H, BufferedImage.TYPE_INT_ARGB_PRE);
		var g = image.createGraphics();
		try {
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			draw.accept(g);
		} finally { g.dispose(); }
		var pixels = BufferUtils.createByteBuffer(Stage.W * Stage.H * 4);
		pixels.asIntBuffer().put(((java.awt.image.DataBufferInt)image.getRaster().getDataBuffer()).getData());
		return pixels;
	}

	static ByteBuffer loading(String phase) {
		String task = switch (phase) {
			case "EXTRACTING" -> "Installing interface";
			case "VERIFYING", "CHECKING" -> "Checking local files";
			case "DOWNLOADING" -> "Downloading interface";
			case "WAITING" -> "Waiting for installation";
			case "LAYOUT" -> "Preparing interface";
			default -> "Opening stage";
		};
		return paint(g -> {
			g.setColor(INK);
			g.setFont(new Font(Font.SERIF, Font.BOLD, 42));
			g.drawString("Flywheel", 76, 140);
			g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
			g.drawString("A I C     /     S T A G E", 79, 169);
			g.setColor(PAPER);
			g.drawString(task, (Stage.W - g.getFontMetrics().stringWidth(task)) / 2, 455);
		});
	}

	private static void label(Graphics2D g, String s, int x, int y, int width, int size) {
		g.setColor(INK);
		do g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, size--));
		while (size >= 11 && g.getFontMetrics().stringWidth(s) > width);
		g.drawString(s, x, y);
	}

	static ByteBuffer menu(StageProject project) {
		var state = project.presentation();
		return paint(g -> {
			label(g, state.get("subtitle").getAsString(), 59, 71, 425, 15);
			label(g, state.get("title").getAsString(), 56, 129, 565, 45);
			int y = 170;
			int index = 1;
			for (var action : project.actions()) {
				g.setColor(PAPER);
				g.fillRoundRect(56, y, 374, 51, 15, 15);
				boolean detail = !action.detail().isEmpty();
				label(g, (index++) + "    " + action.label(), 76, y+(detail ? 22 : 32), 330, 18);
				if (detail) label(g, action.detail(), 109, y+41, 309, 13);
				y += 59;
			}
			if (state.has("error")) {
				g.setColor(PAPER);
				g.fillRoundRect(56, 475, 840, 42, 15, 15);
				label(g, state.get("error").getAsString(), 73, 502, 804, 15);
			}
		});
	}

	static void toolbar(Graphics2D g, StageProject project) {
		int x = 548;
		for (var action : project.actions()) {
			g.setColor(PAPER);
			g.fillRoundRect(x, 27, 114, 37, 12, 12);
			label(g, action.label(), x + 10, 51, 94, 15);
			x += 124;
		}
	}
}
