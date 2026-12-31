package dev.flywheelui.web;

import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.NoninvertibleTransformException;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;

import org.graalvm.polyglot.Value;

/** The default path survives save/restore. Each segment captures the transform at construction. */
final class CanvasPath {
	private final Path2D.Double path = new Path2D.Double();

	private static Point2D point(AffineTransform transform, Value[] a, int i) {
		return transform.transform(new Point2D.Double(a[i].asDouble(), a[i + 1].asDouble()), null);
	}

	static Rectangle2D rectangle(Value[] a, int i) {
		double x = a[i].asDouble(), y = a[i + 1].asDouble(), w = a[i + 2].asDouble(), h = a[i + 3].asDouble();
		return new Rectangle2D.Double(Math.min(x, x + w), Math.min(y, y + h), Math.abs(w), Math.abs(h));
	}

	void add(AffineTransform transform, Value[] a) {
		String op = a[0].asString();
		if (op.equals("beginPath")) {
			path.reset();
			return;
		}
		if (op.equals("closePath")) {
			if (path.getCurrentPoint() != null) path.closePath();
			return;
		}
		if (op.equals("rect")) {
			double x = a[1].asDouble(), y = a[2].asDouble(), w = a[3].asDouble(), h = a[4].asDouble();
			var rect = new Path2D.Double();
			rect.moveTo(x, y);
			rect.lineTo(x + w, y);
			rect.lineTo(x + w, y + h);
			rect.lineTo(x, y + h);
			rect.closePath();
			path.append(rect.getPathIterator(transform), false);
			path.moveTo(path.getCurrentPoint().getX(), path.getCurrentPoint().getY());
			return;
		}
		if (op.equals("ellipse")) {
			double rx = a[3].asDouble(), ry = a[4].asDouble();
			var m = new AffineTransform(transform);
			m.translate(a[1].asDouble(), a[2].asDouble());
			m.rotate(a[5].asDouble());
			var arc = new Arc2D.Double(-rx, -ry, rx * 2, ry * 2,
					-Math.toDegrees(a[6].asDouble()), -Math.toDegrees(a[7].asDouble()), Arc2D.OPEN);
			path.append(arc.getPathIterator(m), true);
			return;
		}
		var p = point(transform, a, 1);
		boolean empty = path.getCurrentPoint() == null;
		if (empty || op.equals("moveTo")) path.moveTo(p.getX(), p.getY());
		if (op.equals("moveTo")) return;
		if (op.equals("lineTo")) {
			if (!empty) path.lineTo(p.getX(), p.getY());
			return;
		}
		var q = point(transform, a, 3);
		switch (op) {
			case "quadraticCurveTo" -> path.quadTo(p.getX(), p.getY(), q.getX(), q.getY());
			case "bezierCurveTo" -> {
				var end = point(transform, a, 5);
				path.curveTo(p.getX(), p.getY(), q.getX(), q.getY(), end.getX(), end.getY());
			}
			case "arcTo" -> arcTo(transform, p, q, a[5].asDouble());
			default -> throw new IllegalArgumentException("Unknown path operation");
		}
	}

	private void arcTo(AffineTransform transform, Point2D p, Point2D q, double radius) {
		try {
			var inv = transform.createInverse();
			var a = inv.transform(path.getCurrentPoint(), null);
			var b = inv.transform(p, null);
			var c = inv.transform(q, null);
			if (radius == 0 || Math.abs((b.getX() - a.getX()) * (c.getY() - b.getY())
					- (b.getY() - a.getY()) * (c.getX() - b.getX())) < 1e-12) {
				path.lineTo(p.getX(), p.getY());
				return;
			}
			var arc = new Arc2D.Double();
			arc.setArcByTangent(a, b, c, radius);
			path.append(arc.getPathIterator(transform), true);
		} catch (NoninvertibleTransformException ignored) {
			path.lineTo(p.getX(), p.getY());
		}
	}

	Shape shape(boolean evenOdd) {
		path.setWindingRule(evenOdd ? Path2D.WIND_EVEN_ODD : Path2D.WIND_NON_ZERO);
		return path;
	}

	Shape local(AffineTransform transform, boolean evenOdd) {
		try {
			return transform.createInverse().createTransformedShape(shape(evenOdd));
		} catch (NoninvertibleTransformException ignored) {
			return new Path2D.Double();
		}
	}
}
