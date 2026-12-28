package ifybi.rules.claim;

import ifybi.rules.Config;
import ifybi.rules.domain.Tier;
import ifybi.rules.world.Banner;
import ifybi.rules.world.Block;
import ifybi.rules.world.Box;
import ifybi.rules.world.Column;
import ifybi.rules.world.Fluid;
import ifybi.rules.world.Snapshot;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

/**
 * The Border fill (docs/mechanics/02-towns-and-plots.md, "Barrier columns" and
 * "Sealing"). Pure: a Snapshot in, a {@link BorderCheck} out.
 *
 * <p>Sealing is a <b>player-step</b> flood fill in three dimensions. Every
 * column is read for the <b>levels</b> a player could stand at — a solid block
 * with two passable blocks above it, however many such places the column
 * holds: the ground, a cave floor under it, the deck of a bridge over it, the
 * floor of a tunnel through a wall. From the edge of the Tier's search box the
 * fill walks level to level exactly as a player could: one block sideways
 * (including diagonals), and at most one block up (a jump) or one block down
 * (a step). Wherever that walker cannot go is inside. The enclosed Claim may be
 * any continuous region — rectangle, L, river bend, cliff basin, the cave under
 * the square — so long as no such path reaches the Town Hall.
 *
 * <ul>
 * <li>A level is impassable where the block a walker's body would fill is a
 *     fence, wall, pane, bars, lava, or water two or more blocks deep. Water
 *     one block deep is waded: the walker stands on its bed with its head
 *     above the water. A door, trapdoor or gate is a passage for anyone, open
 *     or closed — never a Border block by itself — until a flag closes it
 *     (02, "Flags").
 * <li>A step to a neighbouring level is allowed only when the two differ by at
 *     most one block. A two-block climb cannot be jumped; a two-block drop is a
 *     fall, not a walk — both end the area.
 * <li>A diagonal step is a squeeze between the two orthogonal neighbours it
 *     cuts across. Two full blocks meeting at a corner leave no room for a
 *     player, so a diagonal is blocked when neither of those neighbours has a
 *     level the walker could step to; two fence posts do leave room, so a
 *     missing corner post is a gap.
 * <li>A walkway over the Border is a way in, because a player walks across
 *     it; so is a tunnel under it.
 * <li>A <b>flag line</b> is a run of columns a town's own banner closes (02,
 *     "Flags"): built into the Levels as columns with no level at all, so
 *     every walker — outside and the town's own — stops at it exactly as at a
 *     fence.
 * </ul>
 *
 * <p>The Claim is what that same walker reaches <em>from the Town Hall</em>:
 * the ground a player can walk to, plus the Border and the walls that stop
 * them, plus the built walls over those, plus whatever all that encloses —
 * the far side of a pond, the top of a raised bed. It is <em>not</em>
 * everything the outside cannot reach: a cliff-bound shelf beyond the town's
 * own wall is nobody's, even when no walker could get there from the box edge
 * either. Two towns may share a wall, so a shared Border column lands in both
 * Claims and the earlier town keeps it (02, "Founding") — that tie-break is
 * the Town's, not the geometry's.
 *
 * <p>When the fill does reach the Hall, the result carries the walker's whole
 * route from the box edge in, so the survey can name the gap it came through or,
 * when it passed no Border at all, the side it came from.
 */
public final class BorderRules {

    /** Eight neighbouring column offsets: orthogonal and diagonal. */
    private static final int[] DX = {-1, 0, 1, -1, 1, -1, 0, 1};
    private static final int[] DZ = {-1, -1, -1, 0, 0, 1, 1, 1};

    private BorderRules() {
    }

    /** The Border fill at the Tier's scale with no flags: {@code Claim} in the domain model. */
    public static BorderCheck check(Config cfg, Snapshot snap, Column hall, Tier tier) {
        return check(cfg, snap, hall, tier, null);
    }

    /**
     * The Border fill at the Tier's scale, the town's flags being the banners
     * in the snapshot whose emblem is {@code emblem} (02, "Flags"); null for a
     * town with no emblem, which has no flags.
     */
    public static BorderCheck check(Config cfg, Snapshot snap, Column hall, Tier tier,
                                    String emblem) {
        return check(snap, hall, tier.claimArea(cfg), name(tier), false, emblem);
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

    /** The same, with the town's flags. */
    public static BorderCheck shrink(Config cfg, Snapshot snap, Column hall, Tier tier,
                                     String emblem) {
        return check(cfg, snap, hall, tier, emblem);
    }

    /**
     * The same fill at the scale of a <b>yard</b>: the sealed area outside a
     * Workplace's yard door (docs/mechanics/03-structures.md, "The work area").
     *
     * <p>Two things differ from the Claim, and they are what make "the barn is
     * part of the fence" true. The region grows only where a walker could
     * <em>go</em>, so a barn wall is the yard's boundary and the barn's own
     * footprint is not the yard's inside, and nothing enclosed is filled in.
     * And a yard has no banners of its own to flag a gap closed (02,
     * "Flags"), so its walker keeps the rule the Border check's walkers had
     * before them: a closed door or gate is a barrier, exactly like a fence.
     */
    public static BorderCheck yard(Snapshot snap, Column start, int areaCap) {
        return check(snap, start, areaCap, "Yard", true);
    }

    public static BorderCheck check(Snapshot snap, Column hall, int areaCap, String tierName) {
        return check(snap, hall, areaCap, tierName, false, null);
    }

    private static BorderCheck check(Snapshot snap, Column hall, int areaCap, String tierName,
                                     boolean walkableRegion) {
        return check(snap, hall, areaCap, tierName, walkableRegion, null);
    }

    /**
     * The search box to try next after a check over one {@code side} wide:
     * twice the side when the town read open and {@code claims.searchBoxGrowth}
     * and {@code claims.searchBoxMax} allow it, else the same side. A town may spread any way it likes up to
     * its area cap, and the box must not cut through what it encloses: an
     * enclosure the box edge runs through reads as open on the small box and
     * sealed on the big one, while a real gap reads as open on both, so the
     * reader tries the bigger box before the verdict stands (02, "Sealing").
     */
    public static int grownBox(Config cfg, Tier tier, int side, BorderCheck border) {
        int max = Math.min(tier.searchBox(cfg) * cfg.i("claims.searchBoxGrowth", 4),
                cfg.i("claims.searchBoxMax", 640));
        if (!border.sealed() && side * 2 <= max) {
            return side * 2;
        }
        return side;
    }

    // ---- the column model --------------------------------------------------

    /**
     * Every column's standable levels, flat: {@code y[offset[i] .. offset[i+1])}
     * are column {@code i}'s, ascending. A column a flag line has closed
     * (02, "Flags") is built with none at all, exactly like a fence post.
     */
    private static final class Levels {
        final int[] offset;
        final int[] y;
        /** The topmost level, or the surface block when a column has none. */
        final int[] top;
        /** No level at all: a fence line, a flag line, deep water, a solid pillar. */
        final BitSet none;

        Levels(int[] offset, int[] y, int[] top, BitSet none) {
            this.offset = offset;
            this.y = y;
            this.top = top;
            this.none = none;
        }

        int count(int i) {
            return offset[i + 1] - offset[i];
        }

        /** The flat index of column {@code i}'s level within one block of {@code from}, or -1. */
        int near(int i, int from) {
            for (int k = offset[i]; k < offset[i + 1]; k++) {
                int dy = y[k] - from;
                if (dy >= -1 && dy <= 1) {
                    return k;
                }
            }
            return -1;
        }

        /** The flat index of the lowest level at least two above {@code from}, or -1. */
        int riseNodeAbove(int i, int from) {
            for (int k = offset[i]; k < offset[i + 1]; k++) {
                if (y[k] >= from + 2) {
                    return k;
                }
            }
            return -1;
        }

        /** The topmost level with {@code lo <= y <= hi}, or -1 when none. */
        int highestWithin(int i, int lo, int hi) {
            int best = -1;
            for (int k = offset[i]; k < offset[i + 1]; k++) {
                if (y[k] >= lo && y[k] <= hi) {
                    best = k;
                }
            }
            return best;
        }

        /** The level nearest {@code want}, preferring the topmost on a tie; -1 when none. */
        int nearest(int i, int want) {
            int best = -1;
            for (int k = offset[i]; k < offset[i + 1]; k++) {
                if (best < 0 || Math.abs(y[k] - want) <= Math.abs(y[best] - want)) {
                    best = k;
                }
            }
            return best;
        }
    }

    /** The first pass, over the raw terrain: no flag line has been cut in yet. */
    private static Levels levels(Snapshot snap, Box box, int width, int depth, boolean doorsOpen) {
        return levels(snap, box, width, depth, doorsOpen, null);
    }

    /**
     * {@code flagged}, when given, is a set of columns to build with no level
     * at all — the second pass, once the flag lines are known (02, "Flags") —
     * so a banner's gap closes exactly like a fence post.
     */
    private static Levels levels(Snapshot snap, Box box, int width, int depth, boolean doorsOpen,
                                 BitSet flagged) {
        int n = width * depth;
        int[] offset = new int[n + 1];
        int[] ys = new int[n * 2];
        int[] top = new int[n];
        BitSet none = new BitSet(n);
        int count = 0;
        int minY = box.minY();
        int maxY = box.maxY();
        for (int z = 0; z < depth; z++) {
            for (int x = 0; x < width; x++) {
                int i = index(x, z, width);
                int wx = box.minX() + x;
                int wz = box.minZ() + z;
                offset[i] = count;
                if (flagged != null && flagged.get(i)) {
                    none.set(i);
                    top[i] = snap.groundY(wx, wz);
                    continue;
                }
                int highest = Snapshot.NO_SURFACE;
                Block stand = snap.block(wx, minY, wz);
                Block feet = snap.block(wx, minY + 1, wz);
                for (int y = minY; y <= maxY; y++) {
                    Block head = y + 2 > maxY ? Block.AIR : snap.block(wx, y + 2, wz);
                    if (standable(stand, feet, head, doorsOpen)) {
                        if (count == ys.length) {
                            ys = Arrays.copyOf(ys, ys.length * 2);
                        }
                        ys[count++] = y;
                        highest = y;
                    }
                    stand = feet;
                    feet = head;
                }
                if (highest == Snapshot.NO_SURFACE) {
                    none.set(i);
                    highest = snap.groundY(wx, wz);
                }
                top[i] = highest;
            }
        }
        offset[n] = count;
        return new Levels(offset, Arrays.copyOf(ys, count), top, none);
    }

    /**
     * Whether a player could stand on {@code stand} with {@code feet} and
     * {@code head} above it. A door, trapdoor or gate at the feet is a
     * passage for anyone, open or closed, when {@code doorsOpen} — the Border
     * check's own rule, where the asymmetry between the outside flood and the
     * town's walker is gone (02, "Flags"). A yard's own walker keeps the
     * older rule instead: a yard has no flags to close a gap with, so a
     * closed door there is a barrier still, exactly like a fence
     * ({@link #yard}). Leaves hold a player up but the walker does not climb
     * a canopy: an azalea by the Town Hall of Rob's Minas Caladren was a
     * stair from the square onto the mountain behind it, and the town read
     * 16,134 columns (docs/m4/border-notes.md, "Sixth pass").
     */
    private static boolean standable(Block stand, Block feet, Block head, boolean doorsOpen) {
        if (!stand.solid() || stand.fluid().present() || stand.barrier() || stand.isOutside()
                || stand.leaves()) {
            return false;
        }
        boolean headClear = !head.blocksWalk() || head.isOutside();
        if (feet.fluid() == Fluid.WATER) {
            // One block of water on a firm bed is waded; the head stays dry.
            return headClear && !head.fluid().present();
        }
        if (feet.fluid().present()) {
            return false;
        }
        if (feet.doorLike() && !feet.open()) {
            return doorsOpen && (headClear || head.doorLike());
        }
        return !feet.blocksWalk() && headClear;
    }

    // ---- the fill ------------------------------------------------------------

    private static BorderCheck check(Snapshot snap, Column hall, int areaCap, String tierName,
                                     boolean walkableRegion, String emblem) {
        Box box = snap.bounds();
        int width = box.sizeX();
        int depth = box.sizeZ();
        int n = width * depth;

        // A yard has no flags of its own, so its walker keeps the rule it
        // always had — a closed door is a barrier, like a fence — while the
        // Border check's two walks now agree that a door is a passage for
        // both of them (02, "Flags"); see standable's Javadoc.
        boolean doorsOpen = !walkableRegion;

        // Two passes (02, "Flags"): the first, over the raw terrain, is what a
        // banner's own reach is read against; the second cuts each flag line's
        // columns out of the Levels, so every rule after this — the flood, the
        // walk, the edge, absorbBorder, fillPockets — sees them as it would a
        // fence. Skipped (lv stays the first pass) when nothing is flagged.
        Levels probe = levels(snap, box, width, depth, doorsOpen);
        BitSet flagged = flagLines(snap, box, probe, emblem, width, depth);
        Levels lv = flagged.isEmpty() ? probe : levels(snap, box, width, depth, doorsOpen, flagged);

        // The column's surface block, for what sits on the Border: a fence
        // line is a Border block; deep water and lava are a Border too. A
        // flagged column is one as well, whatever its own surface is.
        boolean[] border = new boolean[n];
        boolean[] fence = new boolean[n];
        for (int z = 0; z < depth; z++) {
            for (int x = 0; x < width; x++) {
                int i = index(x, z, width);
                int wx = box.minX() + x;
                int wz = box.minZ() + z;
                int y = snap.groundY(wx, wz);
                Block surface = y == Snapshot.NO_SURFACE ? Block.OUTSIDE : snap.block(wx, y, wz);
                fence[i] = surface.barrier();
                boolean deepWater = surface.fluid() == Fluid.WATER
                        && snap.block(wx, y - 1, wz).fluid().present();
                border[i] = surface.isOutside() || surface.barrier()
                        || surface.fluid() == Fluid.LAVA || deepWater;
            }
        }
        for (int i = flagged.nextSetBit(0); i >= 0; i = flagged.nextSetBit(i + 1)) {
            fence[i] = true;
            border[i] = true;
        }

        int[] parent = new int[lv.y.length];
        Arrays.fill(parent, -1);
        BitSet outside = floodOutside(lv, border, fence, width, depth, parent);

        // The Hall stands on its surface: the level nearest the ground the
        // reader walked down to, not the topmost — a cave under the square or a
        // roof over it is a level of its own.
        int hallIndex = box.columnIndex(hall.x(), hall.z());
        int hallNode = hallIndex < 0 ? -1 : lv.nearest(hallIndex, snap.groundY(hall.x(), hall.z()));
        boolean sealed = hallIndex >= 0 && (hallNode < 0 || !outside.get(hallNode));

        BitSet walked = new BitSet(n);
        BitSet rises = new BitSet(n);
        int[] floor = new int[n];
        int[] ground = new int[n];
        Arrays.fill(ground, Snapshot.NO_SURFACE);
        BitSet claim = new BitSet(n);
        if (sealed && hallIndex >= 0) {
            claim = region(hallIndex, hallNode, lv, outside, border, fence, width, depth,
                    !walkableRegion, walked, rises, floor, ground);
            if (!walkableRegion) {
                // For the column-wise passes, "outside" is outside at the town's
                // own height: a ceiling the outside walks far above the square,
                // or a cave it walks far below, is another world's floor.
                int low = Integer.MAX_VALUE;
                int high = Integer.MIN_VALUE;
                for (int i = walked.nextSetBit(0); i >= 0; i = walked.nextSetBit(i + 1)) {
                    low = Math.min(low, ground[i]);
                    high = Math.max(high, ground[i]);
                }
                BitSet outsideCol = new BitSet(n);
                for (int i = 0; i < n; i++) {
                    for (int k = lv.offset[i]; k < lv.offset[i + 1]; k++) {
                        if (outside.get(k) && lv.y[k] >= low - 2 && lv.y[k] <= high + 2) {
                            outsideCol.set(i);
                            break;
                        }
                    }
                }
                climbStructures(claim, rises, floor, outsideCol, border, lv.top, width, depth);
                fillPockets(claim, outsideCol, fence, width, depth);
                absorbBorder(claim, fence, width, depth);
            }
        }
        List<Integer> routeNodes = sealed || hallNode < 0
                ? List.of() : routeNodes(lv, parent, hallNode);
        // The route is painted where the walker actually stood: under a tree
        // or an arch, that is not the column's top.
        for (int k : routeNodes) {
            ground[columnOf(lv, k)] = lv.y[k];
        }
        for (int i = 0; i < n; i++) {
            if (ground[i] == Snapshot.NO_SURFACE) {
                ground[i] = lv.top[i];
            }
        }
        List<Column> route = new ArrayList<>();
        for (int k : routeNodes) {
            route.add(box.columnAt(columnOf(lv, k)));
        }
        Column leak = sealed ? null : leak(snap, box, lv, routeNodes, hallIndex, width, depth);
        // A gate or door is the commonest gap of all, open or closed alike (02,
        // "Flags"): the walker's body at the leak stands in the gateway either
        // way, and the survey names it as one that needs a flag.
        boolean openGate = false;
        if (leak != null) {
            for (int k : routeNodes) {
                if (box.columnAt(columnOf(lv, k)).equals(leak)) {
                    Block feet = snap.block(leak.x(), lv.y[k] + 1, leak.z());
                    openGate = feet.doorLike();
                    break;
                }
            }
        }
        int area = claim.cardinality();
        return new BorderCheck(sealed, leak, box, claim, area, areaCap, area > areaCap, tierName,
                route, walked, ground, openGate, flagged);
    }

    // ---- flags (02, "Flags") --------------------------------------------

    /** How far a flag reaches along its line. */
    private static final int FLAG_REACH = 9;
    /** How far below a flag on a wall top the ground its line runs at may lie. */
    private static final int FLAG_DROP = 4;
    /** The four directions, opposite pairs together: east, west; south, north. */
    private static final int[] FLAG_DX = {1, -1, 0, 0};
    private static final int[] FLAG_DZ = {0, 0, 1, -1};

    /**
     * The columns a town's own banners close. A flag line runs through the
     * banner from one thing the walker cannot cross to another, east-west or
     * north-south, each end within {@link #FLAG_REACH} columns of the banner at
     * the walker's level: every column between the two ends is flagged, the
     * banner's own column included when it has a level of its own (a banner
     * standing on a fence post or a wall top has none to flag, and its line
     * runs at the level of the ground beside it, up to {@link #FLAG_DROP}
     * below its foot). A line needs both ends: a
     * flag on a gatepost runs along the wall through the gate to the next post,
     * and not down the road into town, because the road out of town has no
     * end within reach; a flag in a road gap runs across the gap. Nine clear
     * columns, or the edge of the box, is no end. Read off {@code lv}, the
     * Levels before any flag line is cut in, so one banner's reach never
     * depends on another's.
     */
    private static BitSet flagLines(Snapshot snap, Box box, Levels lv, String emblem, int width,
                                    int depth) {
        BitSet flagged = new BitSet(width * depth);
        if (emblem == null) {
            return flagged;
        }
        for (Banner banner : snap.banners()) {
            if (!emblem.equals(banner.emblem())) {
                continue;
            }
            int i = box.columnIndex(banner.pos().x(), banner.pos().z());
            if (i < 0) {
                continue;
            }
            int x = i % width;
            int z = i / width;
            // The level the banner stands over, or its own foot height when the
            // column it stands in (a fence post, say) has no level at all.
            // The banner's own footing: the level it stands over, if its column
            // has one right there; a banner on a post or a wall top has none,
            // and a level on the roof over it, or under the floor, is not its
            // own.
            int want = banner.pos().y() - 1;
            int node = lv.highestWithin(i, want - 1, want + 1);
            int startY = node >= 0 ? lv.y[node] : want;
            int drop = node >= 0 ? 0 : FLAG_DROP;
            int[] reach = new int[FLAG_DX.length];
            for (int d = 0; d < FLAG_DX.length; d++) {
                reach[d] = obstacleAt(lv, x, z, startY, drop, FLAG_DX[d], FLAG_DZ[d], width,
                        depth);
            }
            for (int d = 0; d < FLAG_DX.length; d++) {
                if (reach[d] == Integer.MAX_VALUE || reach[d ^ 1] == Integer.MAX_VALUE) {
                    continue; // a line needs both its ends
                }
                for (int s = 1; s < reach[d]; s++) {
                    flagged.set(index(x + s * FLAG_DX[d], z + s * FLAG_DZ[d], width));
                }
                if (node >= 0) {
                    flagged.set(i);
                }
            }
        }
        return flagged;
    }

    /**
     * How many columns out along one direction the first obstacle stands: the
     * first column with no level within a step of the walker's, stepping the
     * level from the banner outward exactly as {@link Levels#near} does (a door
     * or gate is a passage either way, so it never ends the gap). The first
     * step may drop {@code drop} further, from a wall top to the ground beside
     * it. {@code Integer.MAX_VALUE} when nine columns pass clear or the box's
     * edge comes first — a search box is not the whole world, and a real
     * obstacle just past its edge is found again once the box grows.
     */
    private static int obstacleAt(Levels lv, int x, int z, int startY, int drop, int dx, int dz,
                                  int width, int depth) {
        int y = startY;
        for (int s = 1; s <= FLAG_REACH; s++) {
            int nx = x + s * dx;
            int nz = z + s * dz;
            if (nx < 0 || nz < 0 || nx >= width || nz >= depth) {
                return Integer.MAX_VALUE;
            }
            int ni = index(nx, nz, width);
            int nk = lv.near(ni, y);
            if (nk < 0 && s == 1 && drop > 0) {
                nk = lv.highestWithin(ni, y - drop, y + 1);
            }
            if (nk < 0) {
                return s;
            }
            y = lv.y[nk];
        }
        return Integer.MAX_VALUE;
    }

    /**
     * Flood from every level of every edge column of the box across levels a
     * player could walk or jump between. Whatever this cannot reach is sealed
     * from the outside world. {@code parent} receives each level's predecessor,
     * for the route.
     */
    private static BitSet floodOutside(Levels lv, boolean[] border, boolean[] fence, int width,
                                       int depth, int[] parent) {
        BitSet outside = new BitSet(lv.y.length);
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        for (int z = 0; z < depth; z++) {
            for (int x = 0; x < width; x++) {
                // The outside world begins at the edge of the box, and wherever
                // the snapshot knows nothing: a column beside an unknown one — a
                // chunk never generated, the void past a test plate — is the
                // outside too, or a box grown into the unknown would seal a town
                // with a hole in it.
                int i = index(x, z, width);
                if (x != 0 && z != 0 && x != width - 1 && z != depth - 1
                        && !besideUnknown(lv, x, z, width, depth)) {
                    continue;
                }
                for (int k = lv.offset[i]; k < lv.offset[i + 1]; k++) {
                    if (!outside.get(k)) {
                        outside.set(k);
                        queue.add(k);
                    }
                }
            }
        }
        while (!queue.isEmpty()) {
            int k = queue.poll();
            int i = columnOf(lv, k);
            int x = i % width;
            int z = i / width;
            int y = lv.y[k];
            for (int d = 0; d < 8; d++) {
                int nx = x + DX[d];
                int nz = z + DZ[d];
                if (nx < 0 || nz < 0 || nx >= width || nz >= depth) {
                    continue;
                }
                int ni = index(nx, nz, width);
                int nk = lv.near(ni, y);
                if (nk < 0 || outside.get(nk)) {
                    continue;
                }
                if (DX[d] != 0 && DZ[d] != 0
                        && !canSqueeze(lv, y, index(x + DX[d], z, width), index(x, z + DZ[d], width),
                                fence)) {
                    continue;
                }
                outside.set(nk);
                parent[nk] = k;
                queue.add(nk);
            }
        }
        return outside;
    }

    private static boolean besideUnknown(Levels lv, int x, int z, int width, int depth) {
        for (int d = 0; d < 8; d++) {
            int nx = x + DX[d];
            int nz = z + DZ[d];
            if (nx < 0 || nz < 0 || nx >= width || nz >= depth) {
                continue;
            }
            if (lv.top[index(nx, nz, width)] == Snapshot.NO_SURFACE) {
                return true;
            }
        }
        return false;
    }

    /** The column a flat level index belongs to, by binary search over the offsets. */
    private static int columnOf(Levels lv, int k) {
        int lo = 0;
        int hi = lv.offset.length - 2;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (lv.offset[mid] <= k) {
                lo = mid;
            } else {
                hi = mid - 1;
            }
        }
        return lo;
    }

    /**
     * A player can walk or jump between levels that differ by at most one
     * block — not climb a two-block face, and not fall two or more.
     */
    static boolean canStep(int fromY, int toY) {
        if (fromY == Snapshot.NO_SURFACE || toY == Snapshot.NO_SURFACE) {
            return false;
        }
        int dy = toY - fromY;
        return dy >= -1 && dy <= 1;
    }

    /**
     * A diagonal step from level {@code y} cuts between the two orthogonal
     * neighbours {@code c1} and {@code c2}. A player fits through when either has
     * a level it could step to anyway, or when both are Border blocks, whose
     * posts are thin enough to pass between (a missing fence corner is a real
     * gap). Two blocks of unwalkable terrain meeting at a corner leave no room.
     */
    private static boolean canSqueeze(Levels lv, int y, int c1, int c2, boolean[] fence) {
        return lv.near(c1, y) >= 0 || lv.near(c2, y) >= 0 || (fence[c1] && fence[c2]);
    }

    /**
     * The region a walker reaches from the Hall's level (8-connected, the same
     * step and squeeze rules as the outside fill), plus its <b>edge</b>: the non-outside columns
     * that stop the walker. For a Claim the edge is what stands in the way — a
     * Border block, a wall two blocks up, a column no player could stand in —
     * and never the ground below a drop, which is the world's; what those walls
     * carry and enclose is filled afterwards. For a yard ({@code claimEdge}
     * false) every non-outside neighbour is the edge, drops included, and
     * nothing is filled, so a barn's own footprint is not the yard's inside.
     * {@code walked} receives the walked columns, {@code ground} the level the
     * walker stood at in each, for the scan to paint.
     */
    private static BitSet region(int start, int startNode, Levels lv, BitSet outside,
                                 boolean[] border, boolean[] fence, int width, int depth,
                                 boolean claimEdge, BitSet walked, BitSet rises, int[] floor,
                                 int[] ground) {
        int n = width * depth;
        BitSet claim = new BitSet(n);
        claim.set(start);
        if (startNode < 0) {
            return claim;
        }
        Arrays.fill(floor, Integer.MAX_VALUE);
        BitSet seen = new BitSet(lv.y.length);
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        seen.set(startNode);
        walked.set(start);
        ground[start] = lv.y[startNode];
        queue.add(startNode);
        while (!queue.isEmpty()) {
            int k = queue.poll();
            int i = columnOf(lv, k);
            int x = i % width;
            int z = i / width;
            int y = lv.y[k];
            for (int d = 0; d < 8; d++) {
                int nx = x + DX[d];
                int nz = z + DZ[d];
                if (nx < 0 || nz < 0 || nx >= width || nz >= depth) {
                    continue;
                }
                int ni = index(nx, nz, width);
                boolean orthogonal = DX[d] == 0 || DZ[d] == 0;
                int nk = lv.near(ni, y);
                boolean canWalk = nk >= 0 && !outside.get(nk)
                        && (orthogonal || canSqueeze(lv, y, index(x + DX[d], z, width),
                                index(x, z + DZ[d], width), fence));
                if (canWalk) {
                    if (!seen.get(nk)) {
                        seen.set(nk);
                        claim.set(ni);
                        walked.set(ni);
                        if (ground[ni] == Snapshot.NO_SURFACE) {
                            ground[ni] = lv.y[nk];
                        }
                        queue.add(nk);
                    }
                    continue;
                }
                if (claim.get(ni) || (nk >= 0 && outside.get(nk))) {
                    continue; // outside ground beside the walker is the world's
                }
                int riseNode = lv.riseNodeAbove(ni, y);
                boolean impassable = lv.none.get(ni);
                boolean rise = riseNode >= 0 && !outside.get(riseNode);
                if (!claimEdge || impassable || rise) {
                    claim.set(ni);
                    if (rise && !border[ni]) {
                        rises.set(ni);
                        floor[ni] = Math.min(floor[ni], lv.y[riseNode]);
                    }
                }
            }
        }
        return claim;
    }

    /**
     * What stands above the town is the town's too. From every wall the walker
     * touched — an edge column that is a rise, not a Border block — the Claim
     * follows the wall along its top: at the height it started from or one
     * block higher, never lower, never onto ground the outside walks. Walls
     * are flat-topped, so that takes in the far walls of a house built into
     * the fence line, whose back stands beside outside ground; the columns
     * under its roof read at floor level and are walked or enclosed instead. A
     * hillside rising beyond a two-block ledge gives a strip a block or two
     * wide and then climbs out of the band, and the world keeps the rest.
     */
    private static void climbStructures(BitSet claim, BitSet rises, int[] floor,
                                        BitSet outsideCol, boolean[] border, int[] top,
                                        int width, int depth) {
        int n = width * depth;
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        int[] base = new int[n];
        Arrays.fill(base, Integer.MIN_VALUE);
        for (int i = rises.nextSetBit(0); i >= 0; i = rises.nextSetBit(i + 1)) {
            base[i] = floor[i];
            queue.add(i);
        }
        while (!queue.isEmpty()) {
            int i = queue.poll();
            int x = i % width;
            int z = i / width;
            for (int d = 0; d < 8; d++) {
                int nx = x + DX[d];
                int nz = z + DZ[d];
                if (nx < 0 || nz < 0 || nx >= width || nz >= depth) {
                    continue;
                }
                int ni = index(nx, nz, width);
                if (claim.get(ni) || outsideCol.get(ni) || border[ni]
                        || top[ni] == Snapshot.NO_SURFACE) {
                    continue;
                }
                if (top[ni] < base[i] || top[ni] > base[i] + 1 || !canStep(top[i], top[ni])) {
                    continue;
                }
                claim.set(ni);
                base[ni] = base[i];
                queue.add(ni);
            }
        }
    }

    /**
     * A Border block beside the town's own ground or structures is the town's
     * Border, whichever side the walker touched it from: the fence behind a
     * house built into the fence line, the fence a barn backs onto. One pass,
     * never chaining fence to fence, so a neighbour's fence that runs on from
     * a shared one stays theirs.
     */
    private static void absorbBorder(BitSet claim, boolean[] fence, int width, int depth) {
        BitSet add = new BitSet(width * depth);
        for (int z = 0; z < depth; z++) {
            for (int x = 0; x < width; x++) {
                int i = index(x, z, width);
                if (!fence[i] || claim.get(i)) {
                    continue;
                }
                for (int d = 0; d < 8; d++) {
                    int nx = x + DX[d];
                    int nz = z + DZ[d];
                    if (nx < 0 || nz < 0 || nx >= width || nz >= depth) {
                        continue;
                    }
                    int ni = index(nx, nz, width);
                    if (claim.get(ni) && !fence[ni]) {
                        add.set(i);
                        break;
                    }
                }
            }
        }
        claim.or(add);
    }

    /**
     * What the Claim encloses is the town's too. A <b>pocket</b> is a connected
     * run of columns the Claim does not yet hold: the inside of a house whose
     * door sits under a solid lintel, the far side of a pond, a pit in the
     * yard, a compound across a stream. It joins when it is enclosed — it
     * reaches no column the outside walks and no edge of the search box — and
     * it leans on the Claim through something other than a Border block: walked
     * ground, a wall, water. Border blocks (fence, wall, gate, door, pane, bars)
     * are absorbed into a pocket but never crossed, so a fence behind a house
     * joins with the house, while a neighbour's field that touches the town
     * only through a shared fence is enclosed by its own fence and stays
     * theirs. A cliff-bound shelf past the town's edge reaches the outside at
     * the foot of its cliff and stays the world's, however unreachable.
     */
    private static void fillPockets(BitSet claim, BitSet outside, boolean[] fence,
                                    int width, int depth) {
        int n = width * depth;
        BitSet seen = new BitSet(n);
        for (int start = 0; start < n; start++) {
            if (claim.get(start) || outside.get(start) || seen.get(start) || fence[start]) {
                continue;
            }
            List<Integer> pocket = new ArrayList<>();
            boolean enclosed = true;
            boolean leans = false;
            ArrayDeque<Integer> queue = new ArrayDeque<>();
            seen.set(start);
            queue.add(start);
            while (!queue.isEmpty()) {
                int i = queue.poll();
                pocket.add(i);
                int x = i % width;
                int z = i / width;
                if (x == 0 || z == 0 || x == width - 1 || z == depth - 1) {
                    enclosed = false;
                }
                for (int d = 0; d < 8; d++) {
                    int nx = x + DX[d];
                    int nz = z + DZ[d];
                    if (nx < 0 || nz < 0 || nx >= width || nz >= depth) {
                        continue;
                    }
                    int ni = index(nx, nz, width);
                    if (claim.get(ni)) {
                        if (!fence[ni]) {
                            leans = true;
                        }
                        continue;
                    }
                    if (seen.get(ni)) {
                        continue;
                    }
                    if (outside.get(ni)) {
                        enclosed = false;
                        continue;
                    }
                    seen.set(ni);
                    if (fence[ni]) {
                        pocket.add(ni); // absorbed, never crossed
                        continue;
                    }
                    queue.add(ni);
                }
            }
            if (enclosed && leans) {
                for (int i : pocket) {
                    claim.set(i);
                }
            } else {
                // Absorbed fences may belong to another pocket that is enclosed.
                for (int i : pocket) {
                    if (fence[i]) {
                        seen.clear(i);
                    }
                }
            }
        }
    }

    /**
     * The walker's route from the box edge to the Hall, edge first, read off the
     * fill's parent chain as level nodes, one per column. What {@code /town
     * scan} paints and what the survey takes its direction from.
     */
    private static List<Integer> routeNodes(Levels lv, int[] parent, int hallNode) {
        List<Integer> path = new ArrayList<>();
        for (int k = hallNode, guard = 0; k >= 0 && guard < lv.y.length; k = parent[k], guard++) {
            path.add(k);
        }
        java.util.Collections.reverse(path);
        return path;
    }

    /**
     * Where the fill got in: the gap in the wall. Along the route from the box
     * edge to the Hall, the column where the passage is narrowest — the most
     * impassable columns across the walker's path within two blocks either
     * side — which names a gap up to three wide, a missing corner post, a
     * tunnel through a wall, and never a column the walker merely passed
     * alongside a fence or a cell inside that sits by one. Ties go to the
     * column nearest the box edge, the actual opening. A route with no
     * narrowing at all is a town with no Border, and the survey names the Hall's
     * own column; {@link BorderCheck#noBorder()} reads that back and names the
     * side instead.
     */
    private static Column leak(Snapshot snap, Box box, Levels lv, List<Integer> route,
                               int hallIndex, int width, int depth) {
        if (hallIndex < 0) {
            return box.columnAt(0);
        }
        Column best = box.columnAt(hallIndex);
        int bestScore = 0;
        for (int r = 0; r < route.size(); r++) {
            int k = route.get(r);
            int i = columnOf(lv, k);
            int prev = columnOf(lv, route.get(Math.max(0, r - 1)));
            int next = columnOf(lv, route.get(Math.min(route.size() - 1, r + 1)));
            int dx = next % width - prev % width;
            int dz = next / width - prev / width;
            int x = i % width;
            int z = i / width;
            int y = lv.y[k];
            int score = 0;
            // The walls flank the path: across the direction of travel.
            if (Math.abs(dx) >= Math.abs(dz)) {
                score = Math.max(score, flanked(snap, box, lv, x, z, y, 0, 1, width, depth));
            }
            if (Math.abs(dz) >= Math.abs(dx)) {
                score = Math.max(score, flanked(snap, box, lv, x, z, y, 1, 0, width, depth));
            }
            // One wall beside the path is a walk along a fence; a gap has wall
            // on both sides, so it takes at least two flanking cells to count.
            if (score >= 2 && score > bestScore) {
                bestScore = score;
                best = box.columnAt(i);
            }
        }
        return best;
    }

    /**
     * How many of the four cells across {@code (px, pz)}, two either side, stand
     * in a walker's way at level {@code y}: something the walker's body would
     * meet at that height — a fence, a wall, deep water, solid ground two up. A
     * drop does not count; the ground below a ledge is open country, not a wall.
     */
    private static int flanked(Snapshot snap, Box box, Levels lv, int x, int z, int y, int px,
                               int pz, int width, int depth) {
        int count = 0;
        for (int sign = -1; sign <= 1; sign += 2) {
            for (int step = 1; step <= 2; step++) {
                int nx = x + sign * step * px;
                int nz = z + sign * step * pz;
                if (nx < 0 || nz < 0 || nx >= width || nz >= depth) {
                    break;
                }
                int ni = index(nx, nz, width);
                if (lv.near(ni, y) >= 0) {
                    continue;
                }
                int wx = box.minX() + nx;
                int wz = box.minZ() + nz;
                if (snap.block(wx, y + 1, wz).blocksWalk() || snap.block(wx, y + 2, wz).blocksWalk()) {
                    count++;
                }
            }
        }
        return count;
    }

    private static int index(int x, int z, int width) {
        return z * width + x;
    }

    private static String name(Tier tier) {
        String key = tier.key();
        return Character.toUpperCase(key.charAt(0)) + key.substring(1);
    }
}
