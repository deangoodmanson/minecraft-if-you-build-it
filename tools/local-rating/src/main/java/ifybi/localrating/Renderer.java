package ifybi.localrating;

import ifybi.localrating.Blocks.Part;
import ifybi.localrating.Structure.State;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;

/**
 * Draws a {@link Structure} in software: flat-coloured boxes, a depth buffer,
 * one brightness per face direction, and a darker line round each block so its
 * size can be read. X is east, Y is up, Z is south.
 */
final class Renderer {

	/** A picture and what is in it: block ids in view with how many of each. */
	record Picture(byte[] png, Map<String, Integer> visible) {

		/** "120 oak_planks, 44 glass", most common first. */
		String inventory(int limit) {
			return visible.entrySet().stream()
					.sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder())
							.thenComparing(Map.Entry.comparingByKey()))
					.limit(limit).map(e -> e.getValue() + " " + e.getKey())
					.collect(Collectors.joining(", "));
		}
	}

	private static final int SKY = 0xFFC8DDF0;
	private static final int OVERSAMPLE = 2;
	private static final double NEAR = 0.2;
	private static final int[][] NORMALS = {{0, 1, 0}, {0, -1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
	private static final double[] SHADE = {1.0, 0.5, 0.8, 0.8, 0.62, 0.62};

	private final Structure s;
	private final int width;
	private final int height;
	private final int[] pixels;
	private final double[] depth;
	private final Map<String, Integer> visible = new TreeMap<>();
	/** Per palette entry, which is one object however many blocks share it. */
	private final Map<State, List<Part>> parts = new IdentityHashMap<>();
	private final Map<State, Boolean> hides = new IdentityHashMap<>();

	private double[] right;
	private double[] up;
	private double[] forward;
	/** The eye for a perspective view, or null for a parallel one. */
	private double[] eye;
	private double scale;
	private double midX;
	private double midY;

	private Renderer(Structure s, int width, int height) {
		this.s = s;
		this.width = width * OVERSAMPLE;
		this.height = height * OVERSAMPLE;
		this.pixels = new int[this.width * this.height];
		this.depth = new double[pixels.length];
		Arrays.fill(pixels, SKY);
		Arrays.fill(depth, Double.NEGATIVE_INFINITY);
	}

	/** From above one corner: {@code east} and {@code south} say which, as +1 or -1. */
	static Picture corner(Structure s, int east, int south) {
		Renderer r = new Renderer(s, 1024, 768);
		double pitch = Math.toRadians(35);
		double flat = Math.cos(pitch) / Math.sqrt(2);
		r.look(new double[] {-east * flat, -Math.sin(pitch), -south * flat}, new double[] {0, 1, 0});
		r.fit();
		return r.draw();
	}

	/** Straight down, north at the top. */
	static Picture overhead(Structure s) {
		Renderer r = new Renderer(s, 1024, 1024);
		r.look(new double[] {0, -1, 0}, new double[] {0, 0, -1});
		r.fit();
		return r.draw();
	}

	/** At eye level from one point towards another. */
	static Picture street(Structure s, double[] from, double[] to) {
		Renderer r = new Renderer(s, 1024, 640);
		double[] f = {to[0] - from[0], to[1] - from[1], to[2] - from[2]};
		if (Math.hypot(f[0], f[2]) < 0.5) {
			f = new double[] {1, 0, 0};
		}
		r.eye = from;
		r.look(f, new double[] {0, 1, 0});
		r.scale = r.width / (2 * Math.tan(Math.toRadians(40)));
		return r.draw();
	}

	private void look(double[] towards, double[] over) {
		forward = unit(towards);
		right = unit(cross(forward, over));
		up = cross(right, forward);
	}

	private void fit() {
		int[] lo = {s.sizeX, s.sizeY, s.sizeZ};
		int[] hi = {0, 0, 0};
		for (int y = 0; y < s.sizeY; y++) {
			for (int z = 0; z < s.sizeZ; z++) {
				for (int x = 0; x < s.sizeX; x++) {
					if (!s.at(x, y, z).isAir()) {
						int[] p = {x, y, z};
						for (int a = 0; a < 3; a++) {
							lo[a] = Math.min(lo[a], p[a]);
							hi[a] = Math.max(hi[a], p[a] + 1);
						}
					}
				}
			}
		}
		double minR = 1e9;
		double maxR = -1e9;
		double minU = 1e9;
		double maxU = -1e9;
		for (int i = 0; i < 8; i++) {
			double[] p = {(i & 1) == 0 ? lo[0] : hi[0], (i & 2) == 0 ? lo[1] : hi[1],
					(i & 4) == 0 ? lo[2] : hi[2]};
			minR = Math.min(minR, dot(p, right));
			maxR = Math.max(maxR, dot(p, right));
			minU = Math.min(minU, dot(p, up));
			maxU = Math.max(maxU, dot(p, up));
		}
		midX = (minR + maxR) / 2;
		midY = (minU + maxU) / 2;
		scale = 0.96 * Math.min(width / Math.max(1, maxR - minR), height / Math.max(1, maxU - minU));
	}

	private Picture draw() {
		pass(false);
		pass(true);
		BufferedImage big = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		big.setRGB(0, 0, width, height, pixels, 0, width);
		BufferedImage out = new BufferedImage(width / OVERSAMPLE, height / OVERSAMPLE,
				BufferedImage.TYPE_INT_RGB);
		Graphics2D g = out.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.drawImage(big, 0, 0, out.getWidth(), out.getHeight(), null);
		g.dispose();
		ByteArrayOutputStream png = new ByteArrayOutputStream();
		try {
			ImageIO.write(out, "png", png);
		} catch (IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
		return new Picture(png.toByteArray(), visible);
	}

	/** Solid blocks first, then glass and water over them. */
	private void pass(boolean clear) {
		for (int y = 0; y < s.sizeY; y++) {
			for (int z = 0; z < s.sizeZ; z++) {
				for (int x = 0; x < s.sizeX; x++) {
					State state = s.at(x, y, z);
					if (state.isAir() || clear == ((Blocks.colour(state.name()) >>> 24) == 0xFF)) {
						continue;
					}
					boolean seen = false;
					for (Part p : parts.computeIfAbsent(state, Blocks::parts)) {
						for (int face = 0; face < 6; face++) {
							seen |= !hidden(state, x, y, z, p, face) && face(x, y, z, p, face);
						}
					}
					if (seen) {
						visible.merge(state.name(), 1, Integer::sum);
					}
				}
			}
		}
	}

	private boolean hidden(State state, int x, int y, int z, Part p, int face) {
		boolean flush = switch (face) {
			case 0 -> p.y1() == 16;
			case 1 -> p.y0() == 0;
			case 2 -> p.z0() == 0;
			case 3 -> p.z1() == 16;
			case 4 -> p.x0() == 0;
			default -> p.x1() == 16;
		};
		int[] n = NORMALS[face];
		State next = s.at(x + n[0], y + n[1], z + n[2]);
		if (next.name().equals(state.name()) && (p.argb() >>> 24) != 0xFF) {
			return true;
		}
		return flush && hides.computeIfAbsent(next, Blocks::hides);
	}

	/** Draws one face; true when at least one of its pixels is in front. */
	private boolean face(int x, int y, int z, Part p, int face) {
		double x0 = x + p.x0() / 16.0;
		double x1 = x + p.x1() / 16.0;
		double y0 = y + p.y0() / 16.0;
		double y1 = y + p.y1() / 16.0;
		double z0 = z + p.z0() / 16.0;
		double z1 = z + p.z1() / 16.0;
		double[][] q = switch (face) {
			case 0 -> new double[][] {{x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}};
			case 1 -> new double[][] {{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}};
			case 2 -> new double[][] {{x0, y0, z0}, {x1, y0, z0}, {x1, y1, z0}, {x0, y1, z0}};
			case 3 -> new double[][] {{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}};
			case 4 -> new double[][] {{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}};
			default -> new double[][] {{x1, y0, z0}, {x1, y0, z1}, {x1, y1, z1}, {x1, y1, z0}};
		};
		int[] n = NORMALS[face];
		double[] view = eye == null ? forward
				: new double[] {q[0][0] - eye[0], q[0][1] - eye[1], q[0][2] - eye[2]};
		if (view[0] * n[0] + view[1] * n[1] + view[2] * n[2] >= 0) {
			return false;
		}
		// Corners as (right, up, forward, u, v) in camera space.
		double[][] c = new double[4][];
		for (int i = 0; i < 4; i++) {
			double[] d = eye == null ? q[i]
					: new double[] {q[i][0] - eye[0], q[i][1] - eye[1], q[i][2] - eye[2]};
			c[i] = new double[] {dot(d, right), dot(d, up), dot(d, forward), i == 1 || i == 2 ? 1 : 0,
					i >= 2 ? 1 : 0};
		}
		if (eye != null) {
			c = clip(c);
		}
		double[][] v = new double[c.length][];
		for (int i = 0; i < c.length; i++) {
			double w = eye == null ? 1 : 1 / c[i][2];
			v[i] = new double[] {width / 2.0 + (c[i][0] * w - (eye == null ? midX : 0)) * scale,
					height / 2.0 - (c[i][1] * w - (eye == null ? midY : 0)) * scale,
					eye == null ? -c[i][2] : w, c[i][3] * w, c[i][4] * w, w};
		}
		boolean seen = false;
		for (int i = 2; i < v.length; i++) {
			seen |= triangle(v[0], v[i - 1], v[i], p.argb(), SHADE[face]);
		}
		return seen;
	}

	private static double[][] clip(double[][] poly) {
		List<double[]> out = new java.util.ArrayList<>();
		for (int i = 0; i < poly.length; i++) {
			double[] a = poly[i];
			double[] b = poly[(i + 1) % poly.length];
			if (a[2] >= NEAR) {
				out.add(a);
			}
			if (a[2] >= NEAR != b[2] >= NEAR) {
				double t = (NEAR - a[2]) / (b[2] - a[2]);
				double[] m = new double[5];
				for (int k = 0; k < 5; k++) {
					m[k] = a[k] + t * (b[k] - a[k]);
				}
				out.add(m);
			}
		}
		return out.toArray(new double[0][]);
	}

	private boolean triangle(double[] a, double[] b, double[] c, int argb, double shade) {
		double area = (b[0] - a[0]) * (c[1] - a[1]) - (c[0] - a[0]) * (b[1] - a[1]);
		if (Math.abs(area) < 1e-9) {
			return false;
		}
		int minX = (int) Math.max(0, Math.floor(Math.min(a[0], Math.min(b[0], c[0]))));
		int maxX = (int) Math.min(width - 1, Math.ceil(Math.max(a[0], Math.max(b[0], c[0]))));
		int minY = (int) Math.max(0, Math.floor(Math.min(a[1], Math.min(b[1], c[1]))));
		int maxY = (int) Math.min(height - 1, Math.ceil(Math.max(a[1], Math.max(b[1], c[1]))));
		int alpha = argb >>> 24;
		boolean seen = false;
		for (int py = minY; py <= maxY; py++) {
			for (int px = minX; px <= maxX; px++) {
				double x = px + 0.5;
				double y = py + 0.5;
				double wb = ((x - a[0]) * (c[1] - a[1]) - (c[0] - a[0]) * (y - a[1])) / area;
				double wc = ((b[0] - a[0]) * (y - a[1]) - (x - a[0]) * (b[1] - a[1])) / area;
				double wa = 1 - wb - wc;
				if (wa < 0 || wb < 0 || wc < 0) {
					continue;
				}
				double d = wa * a[2] + wb * b[2] + wc * c[2];
				int i = py * width + px;
				if (d <= depth[i]) {
					continue;
				}
				seen = true;
				double w = wa * a[5] + wb * b[5] + wc * c[5];
				double u = (wa * a[3] + wb * b[3] + wc * c[3]) / w;
				double v = (wa * a[4] + wb * b[4] + wc * c[4]) / w;
				boolean edge = u < 0.05 || v < 0.05 || u > 0.95 || v > 0.95;
				int lit = tint(argb, edge ? shade * 0.86 : shade);
				if (alpha == 0xFF) {
					depth[i] = d;
					pixels[i] = lit;
				} else {
					pixels[i] = blend(pixels[i], lit, alpha / 255.0);
				}
			}
		}
		return seen;
	}

	private static int tint(int rgb, double k) {
		return 0xFF000000 | (int) ((rgb >> 16 & 255) * k) << 16 | (int) ((rgb >> 8 & 255) * k) << 8
				| (int) ((rgb & 255) * k);
	}

	private static int blend(int under, int over, double a) {
		int out = 0xFF000000;
		for (int shift = 0; shift <= 16; shift += 8) {
			out |= (int) ((under >> shift & 255) * (1 - a) + (over >> shift & 255) * a) << shift;
		}
		return out;
	}

	private static double dot(double[] a, double[] b) {
		return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	}

	private static double[] cross(double[] a, double[] b) {
		return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
	}

	private static double[] unit(double[] a) {
		double n = Math.sqrt(dot(a, a));
		return new double[] {a[0] / n, a[1] / n, a[2] / n};
	}
}
