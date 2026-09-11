package ifybi.mod.reader;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Reads a chunk nobody has loaded, off the server thread
 * (docs/m0/chunk-reads.md, "Unloaded chunks"; docs/mechanics/03-structures.md,
 * "Road link").
 *
 * <p>{@code ChunkMap.read(ChunkPos)} is the level's own IO worker: it answers
 * from its own pending-write map first, then the region file, creates no
 * {@code ChunkHolder}, takes no ticket, and runs no generation and no
 * ticking (confirmed in the M0 spike by the loaded-chunk count being
 * identical before and after 1,000 reads). A chunk nobody has generated comes
 * back {@link Optional#empty()}. This class never writes to the world and
 * never calls anything that would load a chunk.
 *
 * <p>Decoding is the "band-only" tier the spike measured at 0.24-0.29 ms per
 * chunk: {@link SectionCopy}, the same packed form {@link Packing} already
 * decodes for a loaded snapshot, wraps the saved section's palette and its
 * packed {@code long[]} data with no re-encoding — the only difference from
 * the network form is that a saved palette entry is a block-state compound
 * ({@code Name} plus optional {@code Properties}) rather than a registry id,
 * resolved once per palette entry through {@link NbtUtils#readBlockState}.
 *
 * <p>An LRU of the last 256 decoded chunks, so a route walk that doubles back
 * over ground it has already read costs nothing the second time.
 */
public final class UnloadedReader {

	private static final int LRU_SIZE = 256;

	private final ServerLevel level;
	private final HolderGetter<net.minecraft.world.level.block.Block> blocks;
	private final int levelMinY;
	private final int heightmapBits;

	private final Map<Long, ChunkColumns> cache = new LinkedHashMap<>(LRU_SIZE * 2, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<Long, ChunkColumns> eldest) {
			return size() > LRU_SIZE;
		}
	};

	public UnloadedReader(ServerLevel level) {
		this.level = level;
		this.blocks = level.registryAccess().lookupOrThrow(Registries.BLOCK);
		this.levelMinY = level.getMinY();
		this.heightmapBits = Packing.heightmapBits(level.getHeight());
	}

	/**
	 * One chunk's surface, decoded from disk. Safe on the worker: the read
	 * itself goes through the level's thread-safe IO worker
	 * (docs/m0/chunk-reads.md) and decoding touches no live Minecraft object,
	 * only the registries, which are frozen by the time a dawn runs.
	 *
	 * @return empty when the chunk was never generated
	 */
	public synchronized Optional<ChunkColumns> read(ChunkPos pos) {
		long key = pos.toLong();
		ChunkColumns cached = cache.get(key);
		if (cached != null) {
			return Optional.of(cached);
		}
		CompoundTag tag;
		try {
			tag = level.getChunkSource().chunkMap.read(pos).join().orElse(null);
		} catch (RuntimeException e) {
			throw new IllegalStateException("unloaded read of " + pos + " failed", e);
		}
		if (tag == null) {
			return Optional.empty();
		}
		ChunkColumns decoded = decode(tag);
		cache.put(key, decoded);
		return Optional.of(decoded);
	}

	private ChunkColumns decode(CompoundTag root) {
		int[] surface;
		CompoundTag heightmaps = root.getCompoundOrEmpty("Heightmaps");
		long[] raw = heightmaps.getLongArray("MOTION_BLOCKING_NO_LEAVES").orElse(null);
		surface = Packing.unpackHeightmap(raw, heightmapBits, levelMinY);

		Map<Integer, SectionCopy> sections = new LinkedHashMap<>();
		List<Tag> list = root.getListOrEmpty("sections");
		for (Tag t : list) {
			if (!(t instanceof CompoundTag section)) {
				continue;
			}
			int sectionY = section.getByteOr("Y", (byte) 0);
			CompoundTag blockStates = section.getCompoundOrEmpty("block_states");
			List<Tag> paletteTag = blockStates.getListOrEmpty("palette");
			if (paletteTag.isEmpty()) {
				continue;
			}
			int[] palette = new int[paletteTag.size()];
			for (int i = 0; i < paletteTag.size(); i++) {
				if (!(paletteTag.get(i) instanceof CompoundTag entry)) {
					palette[i] = 0;
					continue;
				}
				BlockState state = NbtUtils.readBlockState(blocks, entry);
				palette[i] = net.minecraft.world.level.block.Block.getId(state);
			}
			long[] data = blockStates.getLongArray("data").orElse(new long[0]);
			int bits = Packing.diskBits(palette.length);
			byte[] light = section.getByteArray("BlockLight").orElse(null);
			sections.put(sectionY, new SectionCopy(bits, palette, data, light));
		}
		return new ChunkColumns(surface, sections);
	}

	/** One chunk's surface, plain data, safe on any thread once decoded. */
	public static final class ChunkColumns {
		private final int[] surface;
		private final Map<Integer, SectionCopy> sections;

		ChunkColumns(int[] surface, Map<Integer, SectionCopy> sections) {
			this.surface = surface;
			this.sections = sections;
		}

		public int surfaceY(int x, int z) {
			return surface[(z & 15) << 4 | (x & 15)];
		}

		public int stateId(int x, int y, int z) {
			SectionCopy section = sections.get(y >> 4);
			return section == null ? BlockView.UNKNOWN : section.stateId(x & 15, y & 15, z & 15);
		}

		public int blockLight(int x, int y, int z) {
			SectionCopy section = sections.get(y >> 4);
			return section == null ? 0 : section.blockLight(x & 15, y & 15, z & 15);
		}

		/**
		 * Package-private: the raw 256-entry heightmap, in {@link ChunkCopy}'s
		 * own {@code z << 4 | x} indexing, for {@link SnapshotReader.Copy
		 * #decode(net.minecraft.server.level.ServerLevel)} to fill a missing
		 * chunk's {@link ChunkCopy#surface} with.
		 */
		int[] surfaceArray() {
			return surface;
		}

		/**
		 * Package-private: the decoded section at this absolute section y, or
		 * null when the saved chunk has nothing there — the same meaning a null
		 * entry in {@link ChunkCopy#sections} carries for a loaded chunk outside
		 * its own band.
		 */
		SectionCopy sectionAt(int sectionY) {
			return sections.get(sectionY);
		}
	}
}
