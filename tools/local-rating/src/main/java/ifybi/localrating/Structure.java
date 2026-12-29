package ifybi.localrating;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;

/**
 * A box of blocks, decoded from the gzipped vanilla structure NBT the mod sends
 * or from one of the repository's {@code .snbt} templates. Positions are
 * relative to the box's own minimum corner. A cell nobody listed is air.
 */
final class Structure {

	/** One block state: its id without {@code minecraft:}, and its properties. */
	record State(String name, Map<String, String> props) {
		static final State AIR = new State("air", Map.of());

		String prop(String key, String otherwise) {
			return props.getOrDefault(key, otherwise);
		}

		boolean isAir() {
			return name.equals("air") || name.equals("cave_air") || name.equals("void_air");
		}
	}

	/** More cells than any Claim needs; a larger size is a broken or hostile export. */
	private static final long MAX_CELLS = 60_000_000L;
	private static final int MAX_DEPTH = 32;

	final int sizeX;
	final int sizeY;
	final int sizeZ;
	private final List<State> palette;
	private final int[] cells;

	private Structure(int sizeX, int sizeY, int sizeZ, List<State> palette) {
		if (sizeX < 1 || sizeY < 1 || sizeZ < 1 || (long) sizeX * sizeY * sizeZ > MAX_CELLS) {
			throw new IllegalArgumentException("bad structure size " + sizeX + "x" + sizeY + "x" + sizeZ);
		}
		this.sizeX = sizeX;
		this.sizeY = sizeY;
		this.sizeZ = sizeZ;
		this.palette = palette;
		this.cells = new int[sizeX * sizeY * sizeZ];
	}

	boolean inside(int x, int y, int z) {
		return x >= 0 && y >= 0 && z >= 0 && x < sizeX && y < sizeY && z < sizeZ;
	}

	State at(int x, int y, int z) {
		if (!inside(x, y, z)) {
			return State.AIR;
		}
		int i = cells[(y * sizeZ + z) * sizeX + x];
		return i == 0 ? State.AIR : palette.get(i - 1);
	}

	private void set(int x, int y, int z, int state) {
		if (!inside(x, y, z) || state < 0 || state >= palette.size()) {
			throw new IllegalArgumentException("block outside the structure at " + x + "," + y + "," + z);
		}
		cells[(y * sizeZ + z) * sizeX + x] = state + 1;
	}

	// ---- NBT --------------------------------------------------------------

	static Structure fromNbt(byte[] gzipped) throws IOException {
		try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(
				new GZIPInputStream(new ByteArrayInputStream(gzipped))))) {
			if (in.readByte() != 10) {
				throw new IOException("not a structure: the root is not a compound");
			}
			in.readUTF();
			Map<?, ?> root = (Map<?, ?>) read(in, 10, 0);
			List<?> size = (List<?>) root.get("size");
			List<State> palette = new ArrayList<>();
			for (Object o : (List<?>) root.get("palette")) {
				Map<?, ?> entry = (Map<?, ?>) o;
				Map<String, String> props = new HashMap<>();
				if (entry.get("Properties") instanceof Map<?, ?> p) {
					p.forEach((k, v) -> props.put((String) k, String.valueOf(v)));
				}
				palette.add(new State(bare((String) entry.get("Name")), props));
			}
			Structure s = new Structure(num(size, 0), num(size, 1), num(size, 2), palette);
			for (Object o : (List<?>) root.get("blocks")) {
				Map<?, ?> b = (Map<?, ?>) o;
				List<?> pos = (List<?>) b.get("pos");
				s.set(num(pos, 0), num(pos, 1), num(pos, 2), ((Number) b.get("state")).intValue());
			}
			return s;
		} catch (ClassCastException | NullPointerException | IndexOutOfBoundsException e) {
			throw new IOException("not a structure: " + e, e);
		}
	}

	private static int num(List<?> list, int i) {
		return ((Number) list.get(i)).intValue();
	}

	private static String bare(String id) {
		return id.startsWith("minecraft:") ? id.substring(10) : id;
	}

	private static Object read(DataInputStream in, int type, int depth) throws IOException {
		if (depth > MAX_DEPTH) {
			throw new IOException("NBT nested too deeply");
		}
		switch (type) {
			case 1: return in.readByte();
			case 2: return in.readShort();
			case 3: return in.readInt();
			case 4: return in.readLong();
			case 5: return in.readFloat();
			case 6: return in.readDouble();
			case 8: return in.readUTF();
			case 7: return skip(in, 1);
			case 11: return skip(in, 4);
			case 12: return skip(in, 8);
			case 9: {
				int of = in.readByte();
				int n = in.readInt();
				List<Object> list = new ArrayList<>();
				for (int i = 0; i < n && of != 0; i++) {
					list.add(read(in, of, depth + 1));
				}
				return list;
			}
			case 10: {
				Map<String, Object> map = new HashMap<>();
				for (int t = in.readByte(); t != 0; t = in.readByte()) {
					String key = in.readUTF();
					map.put(key, read(in, t, depth + 1));
				}
				return map;
			}
			default: throw new IOException("unknown NBT tag " + type);
		}
	}

	/** Arrays never appear in the parts of a structure this reads. */
	private static Object skip(DataInputStream in, int width) throws IOException {
		in.skipNBytes((long) in.readInt() * width);
		return List.of();
	}

	// ---- templates --------------------------------------------------------

	private static final Pattern SIZE = Pattern.compile("size: \\[(\\d+), (\\d+), (\\d+)]");
	private static final Pattern BLOCK = Pattern.compile(
			"pos: \\[(\\d+), (\\d+), (\\d+)], state: \"minecraft:(\\w+)(?:\\{([^}]*)})?\"");

	/** Reads the one-block-per-line layout of {@code mod/.../structure/*.snbt}. */
	static Structure fromTemplate(String snbt) {
		Matcher size = SIZE.matcher(snbt);
		if (!size.find()) {
			throw new IllegalArgumentException("no size in the template");
		}
		List<State> palette = new ArrayList<>();
		Map<State, Integer> index = new HashMap<>();
		Structure s = new Structure(Integer.parseInt(size.group(1)), Integer.parseInt(size.group(2)),
				Integer.parseInt(size.group(3)), palette);
		for (Matcher m = BLOCK.matcher(snbt); m.find();) {
			Map<String, String> props = new HashMap<>();
			if (m.group(5) != null) {
				for (String pair : m.group(5).split(",")) {
					String[] kv = pair.split("[:=]", 2);
					props.put(kv[0].trim(), kv[1].trim());
				}
			}
			State state = new State(m.group(4), props);
			Integer i = index.get(state);
			if (i == null) {
				i = palette.size();
				index.put(state, i);
				palette.add(state);
			}
			s.set(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)),
					Integer.parseInt(m.group(3)), i);
		}
		return s;
	}
}
