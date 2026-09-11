package ifybi.mod.reader;

import ifybi.rules.world.Block;
import ifybi.rules.world.FieldReader;
import ifybi.rules.world.Snapshot;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/**
 * The mine field sweep's own view of the world (docs/mechanics/13-mines.md,
 * "The field"; ADR-0005): a dawn's own snapshot inside its bounds, and the
 * real, possibly-unloaded chunk data outside it, for any y in the world's
 * range — a field's 17-level band commonly reaches past the dawn's own
 * snapshot band (which is scoped to the surface, {@code SnapshotReader.BAND}
 * above and below), let alone its horizontal box.
 *
 * <p>Modeled on {@link WorldRouteReader}: cheapest source first. A column
 * inside the snapshot's own bounds answers from it directly, no chunk read at
 * all. Everything else answers from {@link UnloadedReader}, shared with
 * {@link SnapshotReader}'s own per-level cache ({@link
 * SnapshotReader#unloadedReaderFor}) so a field sweep and a dawn's disk fill
 * never decode the same chunk twice, and so a sweep that walks back over
 * ground it has already read (the nearest-columns-first order of {@code
 * FieldRules.sweep}) costs nothing the second time (docs/m0/chunk-reads.md,
 * "an LRU of the last 256 decoded chunks").
 */
public final class WorldFieldReader implements FieldReader {

	private final Snapshot snapshot;
	private final FieldReader inBounds;
	private final UnloadedReader unloaded;
	private final BlockCatalog catalog = BlockCatalog.get();

	public WorldFieldReader(ServerLevel level, Snapshot snapshot) {
		this.snapshot = snapshot;
		this.inBounds = FieldReader.of(snapshot);
		this.unloaded = SnapshotReader.unloadedReaderFor(level);
	}

	@Override
	public Block block(int x, int y, int z) {
		if (snapshot.bounds().containsColumn(x, z)) {
			return inBounds.block(x, y, z);
		}
		Optional<UnloadedReader.ChunkColumns> chunk =
				unloaded.read(new ChunkPos(x >> 4, z >> 4));
		if (chunk.isEmpty()) {
			return Block.OUTSIDE;
		}
		int id = chunk.get().stateId(x, y, z);
		return id < 0 ? Block.OUTSIDE : catalog.of(id);
	}

	@Override
	public boolean known(int x, int z) {
		if (snapshot.bounds().containsColumn(x, z)) {
			return inBounds.known(x, z);
		}
		return unloaded.read(new ChunkPos(x >> 4, z >> 4)).isPresent();
	}
}
