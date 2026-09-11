package ifybi.mod.reader;

/**
 * What a detection rule is allowed to see (ADR-0005): block state ids, block
 * light, and a surface height, and nothing else. Every implementation in this
 * package is a plain data structure with no reference to a live world, so a
 * worker thread can read it safely.
 *
 * <p>M1a's one implementation is {@link WorldSnapshot}, over the packed
 * {@link ChunkCopy} the server thread takes. The M0 spike also had one that
 * streamed unloaded chunks off the region files on the worker; the road link
 * (M2) and the mine field sweep (M3) bring it back, and how it performed is in
 * docs/m0/chunk-reads.md.
 */
public interface BlockView {
	/** Sentinel for a position this view has no data for. */
	int UNKNOWN = -1;

	/** Block state id at a world position, or {@link #UNKNOWN}. */
	int stateId(int x, int y, int z);

	/** Block light 0..15 at a world position; 0 where unknown. */
	int blockLight(int x, int y, int z);

	/**
	 * World y of the highest block in the {@code MOTION_BLOCKING_NO_LEAVES}
	 * heightmap for this column — the surface the Border rule walks
	 * (docs/mechanics/02) — or {@link #UNKNOWN}.
	 */
	int surfaceY(int x, int z);
}
