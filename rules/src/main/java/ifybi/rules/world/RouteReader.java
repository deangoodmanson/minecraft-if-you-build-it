package ifybi.rules.world;

/**
 * What the road link search reads, column by column, far outside any snapshot
 * (docs/mechanics/03-structures.md, "Road link"). A {@link Snapshot} is built
 * once and scoped to the Claim (ADR-0005); the link search instead walks out
 * from the Claim toward a hub or another town, over ground nobody may have
 * loaded, so it cannot ask for a box up front. Every call may cost a chunk
 * read — 0.24 to 1.5 ms depending on how much of the chunk is decoded
 * (docs/m0/chunk-reads.md) — so callers read lazily, one column at a time,
 * and stop as soon as the walk can stop.
 *
 * <p>A RouteReader is a value in the same sense a Snapshot is: two calls with
 * the same arguments give the same answer and nothing here references a
 * Minecraft type, so the search runs identically on a worker, in a JUnit test,
 * or in the economy simulator.
 */
public interface RouteReader {

    /**
     * The surface at a column: the top block per the heightmap that ignores
     * leaves (so trees are not walls), its y, and the block light at the
     * standing position above it — the night value, exactly as
     * {@link Snapshot#blockLight(int, int, int)} reads it. {@link Surface#UNKNOWN}
     * for a column in a chunk that was never generated, so the walk reports
     * itself unbounded there rather than guessing.
     */
    Surface surface(int x, int z);

    /** True when this column's chunk has been generated; {@link Surface#unknown()} negated. */
    default boolean known(int x, int z) {
        return surface(x, z) != Surface.UNKNOWN;
    }

    /**
     * @param block      the surface block, read at the ground the way the road
     *                   graph reads it: down past a sign or anything else
     *                   standing on the path (03, "Road")
     * @param y          the surface's world y
     * @param blockLight block light at night, 0 to 15, one above the surface
     */
    record Surface(Block block, int y, int blockLight) {

        /** A column whose chunk was never generated: unknown, never road. */
        public static final Surface UNKNOWN = new Surface(Block.OUTSIDE, Integer.MIN_VALUE, 0);

        public boolean unknown() {
            return this == UNKNOWN;
        }
    }

    /**
     * A reader over a {@link Snapshot}, for the part of a route that falls
     * inside a Claim's own box: the search starts on the Claim's road blocks,
     * which the snapshot already covers, before it ever has to step outside.
     * Columns outside the snapshot's bounds are {@link Surface#UNKNOWN}, exactly
     * as a chunk nobody generated would be.
     */
    static RouteReader of(Snapshot snapshot) {
        return (x, z) -> {
            int y = snapshot.surfaceY(x, z);
            if (y == Snapshot.NO_SURFACE) {
                return Surface.UNKNOWN;
            }
            Block b = snapshot.block(x, y, z);
            while (y > snapshot.bounds().minY() && !solidEnough(b)) {
                y--;
                b = snapshot.block(x, y, z);
            }
            return new Surface(b, y, snapshot.blockLight(x, y + 1, z));
        };
    }

    /**
     * The same "down past a sign" walk the road graph uses (03, "Road") — and
     * past a door, gate, or trapdoor exactly as "Reachability" (03) already
     * does, "open or closed": a Border's own gate is the road's one way out
     * of a sealed Claim, and a search that stopped at a shut gate could never
     * leave one at all.
     */
    private static boolean solidEnough(Block b) {
        return !b.doorLike() && (b.solid() || b.barrier() || b.fluid().present());
    }
}
