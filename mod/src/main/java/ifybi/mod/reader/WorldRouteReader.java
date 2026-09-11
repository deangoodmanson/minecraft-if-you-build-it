package ifybi.mod.reader;

import ifybi.rules.world.Block;
import ifybi.rules.world.RouteReader;
import ifybi.rules.world.Snapshot;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/**
 * The road link search's {@link RouteReader} over the real world
 * (docs/mechanics/03-structures.md, "Road link").
 *
 * <p>Two sources, cheapest first: a column inside the searching town's own
 * Claim box answers from the {@link Snapshot} the dawn already copied
 * ({@link RouteReader#of(Snapshot)}) — no chunk read at all, since the server
 * thread copied that ground a moment ago. Everything else, which is most of a
 * road link search (03: "far outside any one Claim's box"), answers from
 * {@link UnloadedReader}, which may cost a chunk read (docs/m0/chunk-reads.md).
 *
 * <p>The {@link ServerLevel} reference this class holds is used for nothing
 * but {@code UnloadedReader}'s {@code chunkMap.read}, which is thread-safe and
 * touches no live chunk object (docs/m0/chunk-reads.md, "Unloaded chunks"), so
 * every method here is safe to call on the worker thread the road link search
 * runs on.
 */
public final class WorldRouteReader implements RouteReader {

	private final RouteReader claimReader;
	private final Snapshot snapshot;
	private final UnloadedReader unloaded;
	private final BlockCatalog catalog = BlockCatalog.get();
	private final int minY;

	public WorldRouteReader(ServerLevel level, Snapshot snapshot) {
		this.snapshot = snapshot;
		this.claimReader = RouteReader.of(snapshot);
		this.unloaded = new UnloadedReader(level);
		this.minY = level.getMinY();
	}

	@Override
	public Surface surface(int x, int z) {
		if (snapshot.bounds().containsColumn(x, z)) {
			return claimReader.surface(x, z);
		}
		var chunk = unloaded.read(new ChunkPos(x >> 4, z >> 4));
		if (chunk.isEmpty()) {
			return Surface.UNKNOWN;
		}
		UnloadedReader.ChunkColumns cc = chunk.get();
		int y = cc.surfaceY(x, z);
		if (y == BlockView.UNKNOWN) {
			return Surface.UNKNOWN;
		}
		Block b = catalog.of(cc.stateId(x, y, z));
		// "Down past a sign or anything else standing on the path" — the same
		// walk RouteReader.of(Snapshot) does for the loaded half of a search.
		while (y > minY && !solidEnough(b)) {
			y--;
			b = catalog.of(cc.stateId(x, y, z));
		}
		int light = cc.blockLight(x, y + 1, z);
		return new Surface(b, y, light);
	}

	/**
	 * Down past a door, gate, or trapdoor too, "open or closed" — the same
	 * exception {@link RouteReader#of(Snapshot)} makes, mirrored here for the
	 * unloaded half of a search (docs/m2/world-notes.md; docs/mechanics/03,
	 * "Reachability").
	 */
	private static boolean solidEnough(Block b) {
		return !b.doorLike() && (b.solid() || b.barrier() || b.fluid().present());
	}
}
