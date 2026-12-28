package ifybi.rules.world;

import java.util.List;

/**
 * The immutable copy of a piece of world that every geometry rule reads, and the
 * whole of the boundary between the reader and the rules (ADR-0005).
 *
 * <h2>The contract</h2>
 *
 * <p>The reader builds a Snapshot on the server thread by copying chunk sections,
 * block light, the surface heightmap, and the signs inside a box, and hands it to
 * a worker; the rules run against it and return records and Effects. Nothing here
 * references a Minecraft type, so a Snapshot is safe on any thread, in a JUnit
 * test, and in the economy simulator alike. A claim-sized copy costs about half a
 * millisecond on the server thread (docs/m0/chunk-reads.md), which is why the
 * rules ask for one snapshot and never for more blocks.
 *
 * <p>A Snapshot is a <em>value</em>: two calls with the same arguments give the
 * same answer, no call mutates anything, and no call blocks. Implementations must
 * be safe to share between threads.
 *
 * <h2>What an implementation must guarantee</h2>
 *
 * <ul>
 * <li>{@link #bounds()} is the inclusive block box the copy covers. It never
 *     changes.
 * <li>{@link #block(int, int, int)} returns {@link Block#OUTSIDE} for every
 *     position outside {@code bounds()}, and never null. {@code OUTSIDE} is
 *     neither solid nor passable, so every fill treats it as an edge and reports
 *     itself unbounded rather than guessing.
 * <li>{@link #blockLight(int, int, int)} is the <em>night</em> block light, 0 to
 *     15: the light a mob spawns by and the light the Inspector's "Dark at" fault
 *     reads (docs/mechanics/03-structures.md). Sky light is not part of it, so a
 *     check gives the same answer at any time of day. Outside the bounds it is 0.
 * <li>{@link #surfaceY(int, int)} is the world y of the highest block in the
 *     surface heightmap that ignores leaves, so trees are not walls
 *     (docs/mechanics/02-towns-and-plots.md, "Barrier columns"), and
 *     {@link #NO_SURFACE} for a column outside the bounds or in a chunk that was
 *     never generated. Fluids count: the top of a moat is its water.
 * <li>{@link #signs()} holds every sign inside the bounds, with its four lines,
 *     the block it is attached to, and the door it marks. Order is stable.
 * <li>{@link #entities()} holds every entity inside the bounds that a check can
 *     read: paintings, item frames, glow item frames, armour stands, and cows,
 *     pigs, chickens, rabbits and sheep ({@link EntitySpot}). Order is stable.
 *     The default here is the empty list, which is what a Snapshot built from
 *     blocks alone honestly reports; <b>a reader must override it</b>, or a
 *     painting is not a furnishing and a yard full of sheep grades as empty
 *     (docs/mechanics/03-structures.md; M1b).
 * <li>{@link #changeHash()} moves when any copied block moves and not otherwise.
 *     It is what tells the Inspector and the Reviewer a Structure is worth
 *     another look (02, "Inside the Claim"); it is not a position hash and
 *     carries no meaning beyond equality.
 * </ul>
 *
 * <p>The two derived tests below are on the interface rather than in each rule so
 * that the reader and the grid agree on them by construction.
 *
 * @see GridSnapshot the Layer 1 implementation every rules test builds from a
 *      grid (docs/07-testing.md)
 */
public interface Snapshot {

    /** {@link #surfaceY(int, int)} for a column this snapshot does not cover. */
    int NO_SURFACE = Integer.MIN_VALUE;

    /** The inclusive block box this snapshot covers. */
    Box bounds();

    /** The block at a position; {@link Block#OUTSIDE} beyond {@link #bounds()}. */
    Block block(int x, int y, int z);

    /** Block light at night, 0 to 15; 0 beyond {@link #bounds()}. */
    int blockLight(int x, int y, int z);

    /**
     * World y of the highest block in the heightmap that ignores leaves, or
     * {@link #NO_SURFACE} outside the snapshot.
     */
    int surfaceY(int x, int z);

    /** Every sign inside the bounds, in a stable order. */
    List<Sign> signs();

    /**
     * Every banner inside the bounds, in a stable order, with its emblem: a
     * town's flags among them mark its Border (02, "Flags"). The empty default
     * is correct only for a snapshot with no banner data.
     */
    default List<Banner> banners() {
        return List.of();
    }

    /**
     * Every entity inside the bounds that a check reads, in a stable order. The
     * empty default is correct only for a Snapshot with no entity data; a reader
     * overrides it (see the contract above).
     */
    default List<EntitySpot> entities() {
        return List.of();
    }

    /** Moves when a copied block moves; equality is its only meaning. */
    long changeHash();

    // ---- derived, shared by every rule ------------------------------------

    default Block block(Pos p) {
        return block(p.x(), p.y(), p.z());
    }

    default int blockLight(Pos p) {
        return blockLight(p.x(), p.y(), p.z());
    }

    default int surfaceY(Column c) {
        return surfaceY(c.x(), c.z());
    }

    default boolean contains(int x, int y, int z) {
        return bounds().contains(x, y, z);
    }

    default boolean contains(Pos p) {
        return bounds().contains(p);
    }

    /**
     * True when nothing in the heightmap stands above this position, so the
     * position is outdoors: what "sky-visible column" means for outdoor doors, the
     * Roof check, the window criterion, and the covered walk that joins Plots into
     * one building (docs/mechanics/03-structures.md).
     */
    default boolean skyVisible(int x, int y, int z) {
        int surface = surfaceY(x, z);
        return surface == NO_SURFACE || y >= surface;
    }

    default boolean skyVisible(Pos p) {
        return skyVisible(p.x(), p.y(), p.z());
    }

    /**
     * The surface the Border rule walks: {@link #surfaceY(int, int)}, then down
     * past anything standing on nothing. A bridge or an elevated walkway that
     * crosses the Border is not a leak, because "the surface under it is what is
     * checked" (docs/mechanics/02-towns-and-plots.md, "Barrier columns"), and a
     * deck is exactly a run of blocks with air under it. Roads use
     * {@link #surfaceY(int, int)} instead: a bridge <em>is</em> road if its
     * surface is (03).
     */
    default int groundY(int x, int z) {
        int y = surfaceY(x, z);
        if (y == NO_SURFACE) {
            return NO_SURFACE;
        }
        int floor = bounds().minY();
        // The heightmap counts a banner or a pressure plate as a block; the
        // ground is what they stand on, a flag on a gatepost being the post.
        while (y > floor && !supports(block(x, y, z))) {
            y--;
        }
        while (y > floor) {
            if (supports(block(x, y - 1, z))) {
                return y;
            }
            int below = y - 1;
            while (below > floor && !supports(block(x, below, z))) {
                below--;
            }
            if (below <= floor) {
                return floor;
            }
            y = below;
        }
        return y;
    }

    /**
     * A water block with nothing but air above it: what the Fisher's work area
     * counts (docs/mechanics/03-structures.md, "The work area"). It is derived
     * here rather than asked of the reader because it is a property of a block
     * <em>and its neighbour</em>, and the reader's catalog holds one entry per
     * block state; the same reason {@link #skyVisible(int, int, int)} lives here.
     */
    default boolean waterSurface(int x, int y, int z) {
        return block(x, y, z).fluid() == Fluid.WATER && !block(x, y + 1, z).fluid().present();
    }

    default boolean waterSurface(Pos p) {
        return waterSurface(p.x(), p.y(), p.z());
    }

    /**
     * A stone or deepslate block with an open neighbour: the Quarrier's
     * "exposed stone or deepslate face" (03, "The work area"). Derived, for the
     * reason above; a block inside solid rock is not exposed, and a pit wall is.
     */
    default boolean exposedStoneFace(int x, int y, int z) {
        if (!block(x, y, z).stone()) {
            return false;
        }
        return open(x + 1, y, z) || open(x - 1, y, z) || open(x, y + 1, z)
                || open(x, y - 1, z) || open(x, y, z + 1) || open(x, y, z - 1);
    }

    default boolean exposedStoneFace(Pos p) {
        return exposedStoneFace(p.x(), p.y(), p.z());
    }

    /** Air a pick swings in: passable, not a fluid, and inside the snapshot. */
    private boolean open(int x, int y, int z) {
        Block b = block(x, y, z);
        return !b.isOutside() && b.passable() && !b.fluid().present();
    }

    /** Something a column can rest on: not air, not a plant, not a hole. */
    private static boolean supports(Block b) {
        return b.solid() || b.barrier() || b.fluid().present();
    }
}
