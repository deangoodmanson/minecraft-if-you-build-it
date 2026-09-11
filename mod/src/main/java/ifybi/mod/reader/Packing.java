package ifybi.mod.reader;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Turning Minecraft's packed block storage into a {@link SectionCopy} without a
 * mixin and without decoding a single block.
 *
 * <p>{@code PalettedContainer.write(FriendlyByteBuf)} is public API and writes
 * exactly what we want: one byte of bits-per-entry, the palette as registry ids,
 * then the raw longs of the bit storage, copied straight out with no re-encoding
 * (see {@code PalettedContainer.Data.write}). Reading it back gives a plain
 * {@code int[]} palette and a plain {@code long[]}, which is the whole snapshot.
 *
 * <p>The alternative, {@code PalettedContainerRO.pack}, re-encodes all 4,096
 * entries through a fresh {@code HashMapPalette}; the alternative to that is a
 * mixin accessor for the private {@code data} field. The buffer round trip costs
 * two memory copies of a few kB and needs neither.
 */
public final class Packing {
	private Packing() {
	}

	/** A reusable scratch buffer. Server-thread only; one per reader. */
	public static FriendlyByteBuf scratch() {
		return new FriendlyByteBuf(Unpooled.buffer(16 * 1024));
	}

	/** Section size for {@code Strategy.SECTION_STATES}. */
	private static final int SECTION_SIZE = 4096;

	/**
	 * Copy one live section's block states, plus an already-copied light array.
	 * The caller owns {@code buf}; it is cleared here.
	 */
	public static SectionCopy copy(PalettedContainerRO<BlockState> states, FriendlyByteBuf buf, byte[] light) {
		buf.clear();
		states.write(buf);
		return read(buf, light);
	}

	/** Decode the network form written by {@code PalettedContainer.write}. */
	public static SectionCopy read(FriendlyByteBuf buf, byte[] light) {
		int bits = buf.readUnsignedByte();
		int[] palette;
		if (bits == 0) {
			palette = new int[] {buf.readVarInt()};
		} else if (bits <= 8) {
			int size = buf.readVarInt();
			palette = new int[size];
			for (int i = 0; i < size; i++) {
				palette[i] = buf.readVarInt();
			}
		} else {
			palette = null; // global palette: the stored values are block state ids
		}
		long[] data;
		if (bits == 0) {
			data = new long[0];
		} else {
			int valuesPerLong = 64 / bits;
			int length = (SECTION_SIZE + valuesPerLong - 1) / valuesPerLong;
			data = new long[length];
			for (int i = 0; i < length; i++) {
				data[i] = buf.readLong();
			}
		}
		return new SectionCopy(bits, palette, data, light);
	}

	/**
	 * Decode a saved section's {@code block_states} bit storage. On disk the
	 * entries are always palette indices and the width is derived from the
	 * palette size, exactly as {@code PalettedContainer.unpack} does it.
	 */
	public static int diskBits(int paletteSize) {
		if (paletteSize <= 1) {
			return 0;
		}
		int bits = Mth.ceillog2(paletteSize);
		return bits <= 4 ? 4 : bits;
	}

	/** Unpack a 9-bit-per-entry heightmap long array into 256 absolute world y values. */
	public static int[] unpackHeightmap(long[] raw, int bits, int minY) {
		int[] out = new int[256];
		if (raw == null || raw.length == 0) {
			java.util.Arrays.fill(out, BlockView.UNKNOWN);
			return out;
		}
		int valuesPerLong = 64 / bits;
		long mask = (1L << bits) - 1L;
		for (int i = 0; i < 256; i++) {
			int cell = i / valuesPerLong;
			int offset = (i - cell * valuesPerLong) * bits;
			int value = (int) ((raw[cell] >>> offset) & mask);
			// Heightmap stores "first available"; the surface block is one below.
			out[i] = value + minY - 1;
		}
		return out;
	}

	/** Bit width Minecraft uses for a heightmap of a level this tall. */
	public static int heightmapBits(int levelHeight) {
		return Mth.ceillog2(levelHeight + 1);
	}
}
