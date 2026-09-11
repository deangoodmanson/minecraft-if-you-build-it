package ifybi.rules.structures;

import ifybi.rules.Config;
import ifybi.rules.domain.RoadQuality;
import ifybi.rules.world.Block;
import ifybi.rules.world.Box;
import ifybi.rules.world.Column;
import ifybi.rules.world.Snapshot;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Roads (docs/mechanics/03-structures.md, "Road"). Roads are not marked: a road
 * block is any block in the configured palette, joined into <b>segments</b> that
 * can be walked without jumping, and a segment counts only once it reaches the
 * Town Hall's road graph or a certified Structure's door path.
 *
 * <p>That last rule is what keeps the measures honest. Gravel generates in
 * patches and beaches, and the M0 spike found a fresh 144 box holding 316 road
 * blocks in 37 segments of which only 120 were the road someone built
 * (docs/m0/chunk-reads.md, finding 2).
 *
 * <p>The surface here is {@link Snapshot#surfaceY(int, int)}, not the Border's
 * ground: bridges and tunnels are road if their surface is.
 */
public final class RoadRules {

    private RoadRules() {
    }

    /** The palette from {@code roads.palette}. */
    public static List<String> palette(Config cfg) {
        return cfg.list("roads.palette");
    }

    /** True when a block is in the palette, slabs and stairs of it included. */
    public static boolean isRoad(Config cfg, Block b) {
        return isRoad(palette(cfg), b);
    }

    /**
     * The same test against a palette read once. Every column of a search box asks
     * it, so the config lookup does not belong in the loop.
     */
    public static boolean isRoad(List<String> palette, Block b) {
        if (b == null || b.isOutside()) {
            return false;
        }
        String id = b.id();
        if (id.endsWith("_slab")) {
            id = id.substring(0, id.length() - 5);
        } else if (id.endsWith("_stairs")) {
            id = id.substring(0, id.length() - 7);
        }
        for (String pattern : palette) {
            if (matches(pattern, id)) {
                return true;
            }
        }
        return false;
    }

    /** Glob match on {@code *}; the palette's one bit of syntax. */
    static boolean matches(String pattern, String id) {
        int star = pattern.indexOf('*');
        if (star < 0) {
            return pattern.equals(id);
        }
        String head = pattern.substring(0, star);
        String rest = pattern.substring(star + 1);
        if (!id.startsWith(head)) {
            return false;
        }
        return matchesTail(rest, id.substring(head.length()));
    }

    private static boolean matchesTail(String pattern, String id) {
        int star = pattern.indexOf('*');
        if (star < 0) {
            return id.endsWith(pattern);
        }
        String head = pattern.substring(0, star);
        for (int i = 0; i + head.length() <= id.length(); i++) {
            if (id.startsWith(head, i) && matchesTail(pattern.substring(star + 1),
                    id.substring(i + head.length()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * The road graph over the snapshot's columns: every road-palette surface
     * column, joined to a neighbour only where the surface changes by at most half
     * a block, which means a slab or a stair. A full-block step, up or down, ends
     * the segment, because a road is walked both ways.
     *
     * <p>The surface here is {@link Snapshot#surfaceY} with anything standing on
     * it walked past. The heightmap counts a sign, a torch, a carpet and a
     * pressure plate, and a road with a sign over it is still a road: 03's
     * palette is about the ground a walker walks on. It matters more than it
     * sounds — a Plot sign stands beside its own entry door, which is exactly
     * over the path the door's road is found on, so without this a signed Plot
     * can hide the road that connects it (docs/m1b/integration-notes.md). The
     * walk stops at the first solid block or fluid, so a jetty over water is
     * still a jetty and the riverbed under it is not a road.
     */
    public static RoadGraph graph(Config cfg, Snapshot snap) {
        List<String> palette = palette(cfg);
        // A search box holds tens of thousands of columns and a handful of block
        // ids; matching the palette once per id rather than once per column is the
        // difference between a road graph that fits the dawn budget and one that
        // does not.
        java.util.Map<String, Boolean> memo = new java.util.HashMap<>();
        Box box = snap.bounds();
        int side = box.sizeX();
        int rows = box.sizeZ();
        int n = side * rows;
        int[] surface = new int[n];
        boolean[] half = new boolean[n];
        BitSet road = new BitSet(n);
        int blocks = 0;
        for (int z = 0; z < rows; z++) {
            for (int x = 0; x < side; x++) {
                int wx = box.minX() + x;
                int wz = box.minZ() + z;
                int y = surfaceUnder(snap, box, wx, wz);
                surface[z * side + x] = y;
                if (y == Snapshot.NO_SURFACE) {
                    continue;
                }
                Block b = snap.block(wx, y, wz);
                if (!memo.computeIfAbsent(b.id(), id -> isRoad(palette, b))) {
                    continue;
                }
                road.set(z * side + x);
                half[z * side + x] = b.halfStep();
                blocks++;
            }
        }

        int[] parent = new int[n];
        for (int i = 0; i < n; i++) {
            parent[i] = i;
        }
        for (int z = 0; z < rows; z++) {
            for (int x = 0; x < side; x++) {
                int i = z * side + x;
                if (!road.get(i)) {
                    continue;
                }
                for (int d = 0; d < 2; d++) {
                    int nx = x + (d == 0 ? 1 : 0);
                    int nz = z + (d == 1 ? 1 : 0);
                    if (nx >= side || nz >= rows) {
                        continue;
                    }
                    int ni = nz * side + nx;
                    if (!road.get(ni)) {
                        continue;
                    }
                    int step = Math.abs(surface[ni] - surface[i]);
                    boolean walkable = step == 0
                            || (step == 1 && (surface[ni] > surface[i] ? half[ni] : half[i]));
                    if (walkable) {
                        union(parent, i, ni);
                    }
                }
            }
        }
        return new RoadGraph(box, road, parent, surface, blocks);
    }

    /**
     * The four road measures, taken over counted blocks only. Each Structure is
     * given as the road column its entry door or anchor reaches, or null when its
     * door path found no road.
     */
    public static RoadReport measure(Config cfg, Snapshot snap, Column hall,
                                     List<Column> structureRoads) {
        return measure(cfg, snap, graph(cfg, snap), hall, structureRoads);
    }

    /**
     * The same four measures over a graph the caller has already built. A dawn
     * asks for the graph itself as well — the door paths are matched against it
     * and the Reviewer walks it (docs/mechanics/08) — and building it three
     * times over the same snapshot is three times the cost for one answer.
     */
    public static RoadReport measure(Config cfg, Snapshot snap, RoadGraph g, Column hall,
                                     List<Column> structureRoads) {
        int radius = cfg.i("roads.hallRadius");
        int minLight = cfg.i("roads.minLight");
        Box box = g.box();
        int side = box.sizeX();

        // The Town Hall's own road graph: the segments that touch the Hall block.
        Set<Integer> hallRoots = new HashSet<>();
        // The segments that come within roads.hallRadius of it: what "connected" means.
        Set<Integer> nearHall = new HashSet<>();
        for (int i = g.road().nextSetBit(0); i >= 0; i = g.road().nextSetBit(i + 1)) {
            Column c = box.columnAt(i);
            int dx = Math.abs(c.x() - hall.x());
            int dz = Math.abs(c.z() - hall.z());
            if (dx <= 1 && dz <= 1) {
                hallRoots.add(g.root(i));
            }
            if (dx <= radius && dz <= radius) {
                nearHall.add(g.root(i));
            }
        }
        Set<Integer> doorRoots = new HashSet<>();
        List<Boolean> connected = new ArrayList<>(structureRoads.size());
        for (Column c : structureRoads) {
            int i = c == null ? -1 : box.columnIndex(c.x(), c.z());
            boolean isRoad = i >= 0 && g.road().get(i);
            if (isRoad) {
                doorRoots.add(g.root(i));
            }
            connected.add(isRoad && nearHall.contains(g.root(i)));
        }
        Set<Integer> counted = new HashSet<>(hallRoots);
        counted.addAll(doorRoots);

        BitSet countedColumns = new BitSet(side * box.sizeZ());
        for (int i = g.road().nextSetBit(0); i >= 0; i = g.road().nextSetBit(i + 1)) {
            if (counted.contains(g.root(i))) {
                countedColumns.set(i);
            }
        }
        int countedBlocks = countedColumns.cardinality();
        int lit = 0;
        int wide = 0;
        ifybi.rules.world.Pos unlitAt = null;
        for (int i = countedColumns.nextSetBit(0); i >= 0; i = countedColumns.nextSetBit(i + 1)) {
            Column c = box.columnAt(i);
            if (snap.blockLight(c.x(), g.surfaceAt(i) + 1, c.z()) >= minLight) {
                lit++;
            } else if (unlitAt == null) {
                unlitAt = c.at(g.surfaceAt(i));
            }
            for (Column side4 : List.of(c.offset(1, 0), c.offset(-1, 0), c.offset(0, 1),
                    c.offset(0, -1))) {
                int ni = box.columnIndex(side4.x(), side4.z());
                if (ni >= 0 && countedColumns.get(ni)) {
                    wide++;
                    break;
                }
            }
        }

        int structures = structureRoads.size();
        long connectedCount = connected.stream().filter(Boolean::booleanValue).count();
        RoadQuality quality = new RoadQuality(
                structures == 0 ? 0 : (double) connectedCount / structures,
                countedBlocks == 0 ? 0 : (double) lit / countedBlocks,
                countedBlocks == 0 ? 0 : (double) wide / countedBlocks,
                counted.isEmpty() ? 0 : 1.0 / counted.size());
        return new RoadReport(g.blocks(), countedBlocks, g.segments(), counted.size(), lit, wide,
                connected, quality, unlitAt);
    }

    /**
     * The heightmap, then down past whatever is standing on the ground: a sign,
     * a torch, a carpet, a plant, or a door, gate, or trapdoor — "Reachability"
     * (03) already walks through those "open or closed", and a Border's own
     * gate is the road's one way in or out of a sealed Claim, so a search that
     * stopped at a shut gate could never leave one at all. Stops at the first
     * block a walker cannot pass one way or another, or at a fluid, which is a
     * surface of its own.
     */
    private static int surfaceUnder(Snapshot snap, Box box, int x, int z) {
        int y = snap.surfaceY(x, z);
        if (y == Snapshot.NO_SURFACE) {
            return y;
        }
        while (y > box.minY()) {
            Block b = snap.block(x, y, z);
            if (b.doorLike()) {
                y--;
                continue;
            }
            if (b.solid() || b.barrier() || b.fluid().present()) {
                return y;
            }
            y--;
        }
        return y;
    }

    private static int find(int[] parent, int i) {
        while (parent[i] != i) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
    }

    private static void union(int[] parent, int a, int b) {
        int ra = find(parent, a);
        int rb = find(parent, b);
        if (ra != rb) {
            parent[ra] = rb;
        }
    }

    /**
     * The road graph over a box: which columns are road, which segment each is in,
     * and the surface it sits at.
     */
    public record RoadGraph(Box box, BitSet road, int[] parent, int[] surface, int blocks) {

        public boolean isRoad(int x, int z) {
            int i = box.columnIndex(x, z);
            return i >= 0 && road.get(i);
        }

        public int root(int index) {
            return find(parent, index);
        }

        /** The segment a column is in, or -1; equal numbers mean one segment. */
        public int segmentAt(int x, int z) {
            int i = box.columnIndex(x, z);
            return i >= 0 && road.get(i) ? find(parent, i) : -1;
        }

        /**
         * The y this graph reads a column's road at — the heightmap walked down
         * past whatever stands on the ground — or {@link Snapshot#NO_SURFACE}
         * outside the box. A road block at any other y in the same column is
         * not this graph's road: a mine's own shaft is road palette twenty
         * levels down (docs/mechanics/13-mines.md, "The shaft is a road") and
         * a door path that walks down it must not report the column above as
         * connected road.
         */
        public int surfaceOf(int x, int z) {
            int i = box.columnIndex(x, z);
            return i < 0 ? Snapshot.NO_SURFACE : surface[i];
        }

        public int surfaceAt(int index) {
            return surface[index];
        }

        public int segments() {
            Set<Integer> roots = new HashSet<>();
            for (int i = road.nextSetBit(0); i >= 0; i = road.nextSetBit(i + 1)) {
                roots.add(find(parent, i));
            }
            return roots.size();
        }
    }
}
