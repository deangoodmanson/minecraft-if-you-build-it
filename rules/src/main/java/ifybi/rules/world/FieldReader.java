package ifybi.rules.world;

/**
 * What the mine's field sweep reads: single blocks anywhere in a Claim's
 * underground, lazily (docs/mechanics/13-mines.md, "The field"; ADR-0005).
 *
 * <p>Modeled on {@link RouteReader}, not {@link Snapshot}: a field is a whole
 * band of the Claim, columns and levels a dawn's snapshot is not scoped to
 * hold in one copy, and a sweep stops as soon as its dig budget runs out
 * rather than reading everything up front. So a FieldReader reads one block at
 * a time, and every call may cost a chunk read, 0.24 to 1.5 ms depending on how
 * much of the chunk is decoded (docs/m0/chunk-reads.md).
 *
 * <p>A FieldReader is a value in the same sense a {@link Snapshot} or a
 * {@link RouteReader} is: two calls with the same arguments give the same
 * answer and nothing here references a Minecraft type, so a sweep runs
 * identically on a worker, in a JUnit test, or in the economy simulator.
 */
public interface FieldReader {

    /** The block at a position, or {@link Block#OUTSIDE} if the chunk was never generated. */
    Block block(int x, int y, int z);

    default Block block(Pos p) {
        return block(p.x(), p.y(), p.z());
    }

    /** True if the column's chunk exists on disk or in memory. */
    boolean known(int x, int z);

    default boolean known(Column c) {
        return known(c.x(), c.z());
    }

    /**
     * A reader over a {@link Snapshot}: every position inside its bounds reads
     * straight off the copy. A column outside the bounds, or one inside them
     * whose chunk the snapshot never generated ({@link Snapshot#surfaceY} reads
     * {@link Snapshot#NO_SURFACE}), reads as unknown — the same "chunk was
     * never generated" a real reader reports.
     */
    static FieldReader of(Snapshot snapshot) {
        return new FieldReader() {
            @Override
            public Block block(int x, int y, int z) {
                if (!known(x, z) || !snapshot.contains(x, y, z)) {
                    return Block.OUTSIDE;
                }
                return snapshot.block(x, y, z);
            }

            @Override
            public boolean known(int x, int z) {
                return snapshot.bounds().containsColumn(x, z)
                        && snapshot.surfaceY(x, z) != Snapshot.NO_SURFACE;
            }
        };
    }
}
