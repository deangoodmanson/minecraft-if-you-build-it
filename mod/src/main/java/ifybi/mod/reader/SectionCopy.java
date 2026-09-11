package ifybi.mod.reader;

/**
 * One 16x16x16 chunk section, copied out of the world in its packed form.
 *
 * <p>This is the whole trick behind the main-thread budget: the server thread
 * never decodes a block. It copies the section's palette (tens of ints) and the
 * section's bit storage (a few hundred longs) and moves on. Decoding a position
 * to a block state id is arithmetic, and it happens on the worker.
 *
 * <p>The layout is Minecraft's own {@code PalettedContainer.Strategy.SECTION_STATES}:
 * index {@code (y << 4 | z) << 4 | x}, entries never straddling a long.
 */
public final class SectionCopy {
	/** Bits per entry; 0 means the whole section is {@code palette[0]}. */
	private final int bits;
	/** Palette of block state ids, or null when the section uses the global palette. */
	private final int[] palette;
	/** Packed indices; empty when {@code bits == 0}. */
	private final long[] data;
	/** Packed nibbles of block light, or null for "all dark". */
	private final byte[] light;

	private final int valuesPerLong;
	private final long mask;

	public SectionCopy(int bits, int[] palette, long[] data, byte[] light) {
		this.bits = bits;
		this.palette = palette;
		this.data = data;
		this.light = light;
		this.valuesPerLong = bits == 0 ? 0 : 64 / bits;
		this.mask = bits == 0 || bits >= 64 ? -1L : (1L << bits) - 1L;
	}


	public int stateId(int x, int y, int z) {
		if (bits == 0) {
			return palette[0];
		}
		int index = (y << 4 | z) << 4 | x;
		int cell = index / valuesPerLong;
		int offset = (index - cell * valuesPerLong) * bits;
		int raw = (int) ((data[cell] >>> offset) & mask);
		return palette == null ? raw : palette[raw];
	}

	public int blockLight(int x, int y, int z) {
		if (light == null) {
			return 0;
		}
		int index = y << 8 | z << 4 | x;
		return light[index >> 1] >> ((index & 1) * 4) & 15;
	}

	/** Bytes this copy holds, for the cost report. */
	public int bytes() {
		return (palette == null ? 0 : palette.length * 4) + data.length * 8 + (light == null ? 0 : light.length);
	}

	/**
	 * FNV-1a over the packed form. Hashing the longs rather than the decoded
	 * blocks is what makes the change hash of docs/mechanics/02 cheap: it is one
	 * sequential pass over the same words the copy just wrote.
	 */
	public long hash(long seed) {
		long h = seed;
		for (int value : palette == null ? EMPTY_INTS : palette) {
			h = (h ^ value) * 0x100000001b3L;
		}
		for (long value : data) {
			h = (h ^ value) * 0x100000001b3L;
		}
		return h;
	}

	private static final int[] EMPTY_INTS = new int[0];

}
