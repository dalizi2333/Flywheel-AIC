package dev.flywheelui.web;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;

import org.graalvm.polyglot.Value;
import org.graalvm.polyglot.proxy.ProxyArray;
import org.graalvm.polyglot.proxy.ProxyExecutable;

/**
 * One 2D context. Open no persistent graphics handles. A published Bitmap can be
 * held by an older PreparedFrame on the GL thread, so subsequent writes detach.
 */
final class CanvasSurface implements ProxyExecutable {
	private record State(AffineTransform transform, Area clip) {}
	private final ArrayDeque<State> stack = new ArrayDeque<>();
	private final CanvasPath path = new CanvasPath();
	private AffineTransform transform = new AffineTransform();
	private Area clip;
	private Bitmap image;
	private boolean shared;

	static CanvasSurface create(Value... args) {
		int w = args[0].asInt(), h = args[1].asInt();
		return Bitmap.allowed(w, h) ? new CanvasSurface(w, h) : null;
	}

	private CanvasSurface(int w, int h) {
		image = new Bitmap(new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE));
	}

	private void detach() {
		if (!shared) return;
		BufferedImage prior = image.pixels;
		var copy = new BufferedImage(prior.getWidth(), prior.getHeight(), BufferedImage.TYPE_INT_ARGB_PRE);
		copy.getRaster().setRect(prior.getRaster());
		image = new Bitmap(copy);
		shared = false;
	}

	private static double n(Value[] a, int i) {
		return a[i].asDouble();
	}

	@Override
	public Object execute(Value... a) {
		String op = a[0].asString();
		switch (op) {
			case "snapshot" -> {
				shared = true;
				return image;
			}
			case "save" -> stack.push(new State(new AffineTransform(transform), clip));
			case "restore" -> {
				if (!stack.isEmpty()) {
					var state = stack.pop();
					transform = state.transform;
					clip = state.clip;
				}
			}
			case "transform" -> transform.concatenate(new AffineTransform(n(a, 1), n(a, 2), n(a, 3), n(a, 4), n(a, 5), n(a, 6)));
			case "identity" -> transform.setToIdentity();
			case "matrix" -> {
				return ProxyArray.fromArray(transform.getScaleX(), transform.getShearY(), transform.getShearX(),
						transform.getScaleY(), transform.getTranslateX(), transform.getTranslateY());
			}
			case "beginPath", "closePath", "moveTo", "lineTo", "bezierCurveTo", "quadraticCurveTo",
					"rect", "ellipse", "arcTo" -> path.add(transform, a);
			case "clip" -> {
				var region = new Area(path.shape(a[1].asBoolean()));
				if (clip != null) region.intersect(clip);
				clip = region;
			}
			case "isPointInPath" -> {
				return path.shape(a[3].asBoolean()).contains(n(a, 1), n(a, 2));
			}
			case "isPointInStroke" -> {
				var shape = CanvasPaint.stroke(a[3]).createStrokedShape(path.local(transform, false));
				return transform.createTransformedShape(shape).contains(n(a, 1), n(a, 2));
			}
			case "measureText" -> {
				return CanvasPaint.measure(a[1], a[2].asString());
			}
			case "getImageData" -> CanvasPixels.transfer(image.pixels, a, false);
			case "putImageData" -> {
				detach();
				CanvasPixels.transfer(image.pixels, a, true);
			}
			case "encode" -> {
				return CanvasPixels.encode(image.pixels, a[1].asBoolean(), (float) n(a, 2));
			}
			default -> paint(op, a);
		}
		return null;
	}

	private void paint(String op, Value[] a) {
		detach();
		Graphics2D g = image.pixels.createGraphics();
		try {
			if (clip != null) g.setClip(clip);
			g.transform(transform);
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setComposite(op.equals("clearRect") ? AlphaComposite.Clear :
					AlphaComposite.getInstance(a[1].asInt(), (float) n(a, 2)));
			g.setPaint(CanvasPaint.brush(a[3]));
			if (!a[4].isNull()) g.setStroke(CanvasPaint.stroke(a[4]));
			switch (op) {
				case "clearRect", "fillRect" -> g.fill(CanvasPath.rectangle(a, 5));
				case "strokeRect" -> g.draw(CanvasPath.rectangle(a, 5));
				case "stroke" -> g.draw(path.local(transform, false));
				case "fill" -> g.fill(path.local(transform, a[5].asBoolean()));
				case "fillText", "strokeText" -> CanvasPaint.text(g, a[5], a[6].asString(), n(a, 7), n(a, 8),
						n(a, 9), op.equals("strokeText"));
				case "drawImage" -> drawImage(g, a);
				default -> throw new IllegalArgumentException("Unknown canvas operation");
			}
		} finally {
			g.dispose();
		}
	}

	private static void drawImage(Graphics2D g, Value[] a) {
		Bitmap source = a[5].asProxyObject();
		double sx = n(a, 6), sy = n(a, 7), sw = n(a, 8), sh = n(a, 9);
		double dx = n(a, 10), dy = n(a, 11), dw = n(a, 12), dh = n(a, 13);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, a[14].asBoolean()
				? RenderingHints.VALUE_INTERPOLATION_BILINEAR : RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
		g.clip(new Rectangle2D.Double(dx, dy, dw, dh));
		var place = AffineTransform.getTranslateInstance(dx, dy);
		place.scale(dw / sw, dh / sh);
		place.translate(-sx, -sy);
		g.drawImage(source.pixels, place, null);
	}
}
