package ifybi.rules.claim;

import ifybi.rules.Config;
import ifybi.rules.domain.Tier;
import ifybi.rules.world.Block;
import ifybi.rules.world.Box;
import ifybi.rules.world.Column;
import ifybi.rules.world.Snapshot;
import java.util.ArrayDeque;
import java.util.BitSet;

/**
 * The Border fill (docs/mechanics/02-towns-and-plots.md, "Barrier columns" and
 * "Sealing"). Pure: a Snapshot in, a {@link BorderCheck} out.
 *
 * <p>The fill runs from the edge of the Tier's search box across every column a
 * walking creature could cross, and whatever it cannot reach is inside. The
 * barrier rule is <b>directional</b>, as the M0 spike made it
 * (docs/m0/chunk-reads.md, "What the docs should change"):
 *
 * <ul>
 * <li>A column is impassable outright where its surface is a fence, wall, pane,
 *     bars, closed gate, closed door or trapdoor, or water or lava.
 * <li>A step from one column to the next is blocked by a <b>rise</b> of two or
 *     more blocks. A <b>drop</b> is never a barrier, because anything can walk
 *     down a cliff, so the fill flows downhill freely and stops only where the
 *     ground climbs. That is what makes a cliff seal a plateau from below and not
 *     from above, and what leaves ordinary one-block hills open ground.
 * <li>The surface is the heightmap that ignores leaves, taken down past anything
 *     resting on air, so trees are not walls and a bridge over the Border is not a
 *     leak ({@link Snapshot#groundY(int, int)}).
 * </ul>
 *
 * <p>The Claim is the region of that inside which holds the Town Hall, plus the
 * barrier columns around it: the Border it is sealed by. Other sealed pockets in
 * the box are nobody's. Two towns may share a wall, so a shared barrier column
 * lands in both Claims and the earlier town keeps it (02, "Founding") — that
 * tie-break is the Town's, not the geometry's.
 */
public final class BorderRules {

    private BorderRules() {
    }

    /** The survey and the dawn check: the Claim around a Town Hall, against a Tier's cap. */
    public static BorderCheck check(Config cfg, Snapshot snap, Column hall, Tier tier) {
        return check(snap, hall, tier.claimArea(cfg), name(tier));
    }

    /**
     * After three days of breach, the Claim shrinks to "the largest sealed area
     * that still contains the Town Hall" (02, "Breach"). Sealed regions are
     * disjoint, so at most one holds the Hall and it is the same region
     * {@link #check} finds: a Border whose outer wall is open shrinks to whatever
     * inner ring still seals the Hall, and to nothing when none does.
     */
    public static BorderCheck shrink(Config cfg, Snapshot snap, Column hall, Tier tier) {
        return check(cfg, snap, hall, tier);
    }

    /**
     * The same fill at the scale of a <b>yard</b>: the sealed area outside a
     * Workplace's yard door (docs/mechanics/03-structures.md, "The work area").
     *
     * <p>One thing differs from the Claim, and it is the thing that makes "the
     * barn is part of the fence" true: the region grows only where a walker could
     * <em>go</em>, so a barn wall is the yard's boundary and the barn's own
     * footprint is not the yard's inside. A Claim, by contrast, holds everything
     * the outside fill could not reach, buildings included, because a town
     * contains its buildings (02, "Claim"; docs/m1b/geometry-notes.md, note 2).
     */
    public static BorderCheck yard(Snapshot snap, Column start, int areaCap) {
        return check(snap, start, areaCap, "Yard", true);
    }

    public static BorderCheck check(Snapshot snap, Column hall, int areaCap, String tierName) {
        return check(snap, hall, areaCap, tierName, false);
    }

    private static BorderCheck check(Snapshot snap, Column hall, int areaCap, String tierName,
                                     boolean walkableRegion) {
        Box box = snap.bounds();
        int side = box.sizeX();
        int rows = box.sizeZ();
        int n = side * rows;

        int[] ground = new int[n];
        boolean[] barrier = new boolean[n];
        for (int z = 0; z < rows; z++) {
            for (int x = 0; x < side; x++) {
                int wx = box.minX() + x;
                int wz = box.minZ() + z;
                int y = snap.groundY(wx, wz);
                ground[z * side + x] = y;
                barrier[z * side + x] = y == Snapshot.NO_SURFACE || blocks(snap.block(wx, y, wz));
            }
        }

        int[] from = new int[n];
        java.util.Arrays.fill(from, -1);
        BitSet outside = new BitSet(n);
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int z = 0; z < rows; z++) {
            for (int x = 0; x < side; x++) {
                if (x != 0 && z != 0 && x != side - 1 && z != rows - 1) {
                    continue;
                }
                int i = z * side + x;
                if (barrier[i] || outside.get(i)) {
                    continue;
                }
                outside.set(i);
                queue.add(i);
            }
        }
        while (!queue.isEmpty()) {
            int i = queue.poll();
            int x = i % side;
            int z = i / side;
            for (int d = 0; d < 4; d++) {
                int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0);
                int nz = z + (d == 2 ? 1 : d == 3 ? -1 : 0);
                if (nx < 0 || nz < 0 || nx >= side || nz >= rows) {
                    continue;
                }
                int ni = nz * side + nx;
                if (outside.get(ni) || barrier[ni]) {
                    continue;
                }
                if (ground[ni] - ground[i] >= 2) {
                    continue;
                }
                outside.set(ni);
                from[ni] = i;
                queue.add(ni);
            }
        }

        int hallIndex = box.columnIndex(hall.x(), hall.z());
        boolean sealed = hallIndex >= 0 && !outside.get(hallIndex);
        BitSet claim = sealed
                ? region(hallIndex, side, rows, outside, barrier, walkableRegion ? ground : null)
                : new BitSet(n);
        Column leak = sealed ? null : leak(box, from, hallIndex, side, rows, barrier);
        int area = claim.cardinality();
        return new BorderCheck(sealed, leak, box, claim, area, areaCap, area > areaCap, tierName);
    }

    /** Fence, wall, pane, bars, a closed gate or door, water, lava (02). */
    private static boolean blocks(Block b) {
        return b.barrier() || b.fluid().present() || b.isOutside();
    }

    /**
     * The sealed region holding the Hall: the inside columns it joins across open
     * ground, plus the barrier columns that ring them, which are the Border.
     */
    private static BitSet region(int start, int side, int rows, BitSet outside,
                                 boolean[] barrier, int[] walkable) {
        BitSet claim = new BitSet(side * rows);
        if (barrier[start]) {
            claim.set(start);
            return claim;
        }
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        claim.set(start);
        queue.add(start);
        while (!queue.isEmpty()) {
            int i = queue.poll();
            int x = i % side;
            int z = i / side;
            for (int d = 0; d < 4; d++) {
                int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0);
                int nz = z + (d == 2 ? 1 : d == 3 ? -1 : 0);
                if (nx < 0 || nz < 0 || nx >= side || nz >= rows) {
                    continue;
                }
                int ni = nz * side + nx;
                if (claim.get(ni) || outside.get(ni)) {
                    continue;
                }
                claim.set(ni);
                // A Claim spreads through everything sealed, its buildings
                // included; a yard spreads only where a walker could follow, so a
                // wall two blocks up is its edge and not its inside.
                boolean canWalk = walkable == null || walkable[ni] - walkable[i] < 2;
                if (!barrier[ni] && canWalk) {
                    queue.add(ni);
                }
            }
        }
        return claim;
    }

    /**
     * Where the fill got in. The edge fill's parent chain from the Hall back to the
     * box edge is the route a walker took inside; the leak is the column on it
     * pinched by the most Border, which is the gap in the wall, nearest the Hall on
     * a tie. A route that touches no barrier at all is a town with no Border, and
     * the survey names the Hall's own column.
     */
    private static Column leak(Box box, int[] from, int hallIndex, int side, int rows,
                               boolean[] barrier) {
        if (hallIndex < 0) {
            return box.columnAt(0);
        }
        int best = hallIndex;
        int bestCount = 0;
        for (int i = hallIndex, guard = 0; i >= 0 && guard < side * rows; i = from[i], guard++) {
            int count = 0;
            int x = i % side;
            int z = i / side;
            for (int d = 0; d < 4; d++) {
                int nx = x + (d == 0 ? 1 : d == 1 ? -1 : 0);
                int nz = z + (d == 2 ? 1 : d == 3 ? -1 : 0);
                if (nx < 0 || nz < 0 || nx >= side || nz >= rows) {
                    continue;
                }
                if (barrier[nz * side + nx]) {
                    count++;
                }
            }
            if (count > bestCount) {
                bestCount = count;
                best = i;
            }
        }
        return box.columnAt(best);
    }

    private static String name(Tier tier) {
        String key = tier.key();
        return Character.toUpperCase(key.charAt(0)) + key.substring(1);
    }
}
