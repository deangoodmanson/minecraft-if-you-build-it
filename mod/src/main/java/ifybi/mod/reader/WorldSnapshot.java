package ifybi.mod.reader;

import ifybi.rules.world.Banner;
import ifybi.rules.world.Block;
import ifybi.rules.world.Box;
import ifybi.rules.world.EntitySpot;
import ifybi.rules.world.Sign;
import ifybi.rules.world.Snapshot;
import java.util.List;

/**
 * The {@link Snapshot} of ADR-0005, over the packed chunk copies the server
 * thread made.
 *
 * <p>Nothing here holds a Minecraft object. The block state ids came out of the
 * world as packed longs, the light as nibble arrays, the heightmap as ints, and
 * the {@link BlockCatalog} that turns a state id into a {@link Block} is an
 * immutable array built once at startup. Decoding therefore happens entirely on
 * the worker, one array index at a time, which is why the server thread's half
 * of the copy is half a millisecond for a Village claim
 * (docs/m0/chunk-reads.md).
 */
public final class WorldSnapshot implements Snapshot {

	private final Box bounds;
	private final int chunkMinX;
	private final int chunkMinZ;
	private final int chunkCountX;
	private final int chunkCountZ;
	private final ChunkCopy[] chunks;
	private final BlockCatalog catalog;
	private final List<Sign> signs;
	private final List<Banner> banners;
	private final List<EntitySpot> entities;
	private final long changeHash;
	private final int missingChunks;

	WorldSnapshot(Box bounds, int chunkMinX, int chunkMinZ, int chunkCountX, int chunkCountZ,
			ChunkCopy[] chunks, BlockCatalog catalog, List<Sign> signs, List<Banner> banners,
			List<EntitySpot> entities, long changeHash, int missingChunks) {
		this.entities = List.copyOf(entities);
		this.bounds = bounds;
		this.chunkMinX = chunkMinX;
		this.chunkMinZ = chunkMinZ;
		this.chunkCountX = chunkCountX;
		this.chunkCountZ = chunkCountZ;
		this.chunks = chunks;
		this.catalog = catalog;
		this.signs = List.copyOf(signs);
		this.banners = List.copyOf(banners);
		this.changeHash = changeHash;
		this.missingChunks = missingChunks;
	}

	/**
	 * Chunks in the box that were not loaded and, for a snapshot built by
	 * {@link SnapshotReader.Copy#decode()}, are still absent; their columns
	 * read as no surface. A snapshot built by {@link
	 * SnapshotReader.Copy#decode(net.minecraft.server.level.ServerLevel)}
	 * fills these from disk first, so this is only the chunks that were
	 * never generated at all.
	 */
	public int missingChunks() {
		return missingChunks;
	}

	/**
	 * Every entity inside the bounds a checklist reads: paintings, item frames
	 * and armour stands, which are furnishings that happen not to be blocks (03,
	 * "Grade"), and the yard animals a Butcher or a Shepherd is counted on (03,
	 * "The work area"). The reader builds them on the server thread, where the
	 * entity list is safe to touch, so this is a copy that is already the
	 * contract's ({@link Snapshot#entities()}).
	 */
	@Override
	public List<EntitySpot> entities() {
		return entities;
	}

	@Override
	public Box bounds() {
		return bounds;
	}

	@Override
	public Block block(int x, int y, int z) {
		ChunkCopy chunk = chunkAt(x, z);
		if (chunk == null || y < bounds.minY() || y > bounds.maxY()) {
			return Block.OUTSIDE;
		}
		int id = chunk.stateId(x, y, z);
		return id < 0 ? Block.OUTSIDE : catalog.of(id);
	}

	/**
	 * The raw vanilla block state id at a position, or {@link BlockView#UNKNOWN}
	 * when the position is outside this snapshot. {@link BlockCatalog}'s array
	 * is indexed by this same id (built straight off
	 * {@code net.minecraft.world.level.block.Block#getId}), so a caller can
	 * recover the exact vanilla {@code BlockState} — and with it every block
	 * state property — with {@code net.minecraft.world.level.block.Block
	 * #stateById(int)}. {@link ifybi.rules.world.Block} deliberately carries no
	 * such properties (ADR-0005: the rules never see a {@code BlockState}), so
	 * this is only for mod-side code that needs the real geometry, such as
	 * {@code ifybi.mod.rating.StructureExport}.
	 */
	public int stateId(int x, int y, int z) {
		ChunkCopy chunk = chunkAt(x, z);
		if (chunk == null || y < bounds.minY() || y > bounds.maxY()) {
			return BlockView.UNKNOWN;
		}
		return chunk.stateId(x, y, z);
	}

	@Override
	public int blockLight(int x, int y, int z) {
		ChunkCopy chunk = chunkAt(x, z);
		return chunk == null ? 0 : chunk.blockLight(x, y, z);
	}

	@Override
	public int surfaceY(int x, int z) {
		ChunkCopy chunk = chunkAt(x, z);
		if (chunk == null) {
			return Snapshot.NO_SURFACE;
		}
		int y = chunk.surfaceY(x, z);
		return y == BlockView.UNKNOWN ? Snapshot.NO_SURFACE : y;
	}

	@Override
	public List<Sign> signs() {
		return signs;
	}

	@Override
	public List<Banner> banners() {
		return banners;
	}

	@Override
	public long changeHash() {
		return changeHash;
	}

	private ChunkCopy chunkAt(int x, int z) {
		int cx = (x >> 4) - chunkMinX;
		int cz = (z >> 4) - chunkMinZ;
		if (cx < 0 || cz < 0 || cx >= chunkCountX || cz >= chunkCountZ) {
			return null;
		}
		return chunks[cz * chunkCountX + cx];
	}
}
