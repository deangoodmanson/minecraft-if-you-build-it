package ifybi.rules.structures;

import ifybi.rules.Config;
import ifybi.rules.world.Block;
import ifybi.rules.world.Pos;
import ifybi.rules.world.Snapshot;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The five Grade criteria and the second floor
 * (docs/mechanics/03-structures.md, "Grade"). Pure functions over one
 * {@link Fill} and its floor blocks.
 */
final class Grades {

    private Grades() {
    }

    static Set<GradeCriterion> of(Config cfg, Snapshot snap, Fill fill, List<Pos> floor) {
        return of(cfg, snap, fill, floor, null);
    }

    /**
     * The five criteria, counting only the furnishing categories {@code allowed}
     * admits: the House counts every category (null), a Workplace building counts
     * the Job's list (03, "The building").
     */
    static Set<GradeCriterion> of(Config cfg, Snapshot snap, Fill fill, List<Pos> floor,
                                  Set<String> allowed) {
        Set<GradeCriterion> out = EnumSet.noneOf(GradeCriterion.class);
        if (floor.size() >= cfg.i("structures.house.gradeFloorBlocks")) {
            out.add(GradeCriterion.FLOOR);
        }
        if (window(snap, fill, floor)) {
            out.add(GradeCriterion.WINDOW);
        }
        if (furnishings(snap, fill, allowed) >= cfg.i("structures.house.gradeFurnishings")) {
            out.add(GradeCriterion.FURNISHINGS);
        }
        if (rooms(cfg, snap, floor) >= 2) {
            out.add(GradeCriterion.ROOMS);
        }
        if (exterior(cfg, snap, fill)) {
            out.add(GradeCriterion.EXTERIOR);
        }
        return out;
    }

    /**
     * A transparent boundary block at eye height whose far side is outdoors. Eye
     * height is one above a floor block, so an interior apartment unit cannot earn
     * this, as a real one could not.
     */
    static boolean window(Snapshot snap, Fill fill, List<Pos> floor) {
        for (Pos p : floor) {
            Pos eye = p.up();
            if (!fill.cells().contains(eye)) {
                continue;
            }
            for (Pos side : Doors.sides(eye)) {
                Block b = snap.block(side);
                if (!b.transparent()) {
                    continue;
                }
                Pos far = side.offset(side.x() - eye.x(), 0, side.z() - eye.z());
                if (snap.skyVisible(far)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Distinct furnishing categories inside the enclosure or standing against it,
     * blocks and entities alike. Paintings and item frames are entities, not
     * blocks, and count once the reader copies them (03, "Grade"; M1b): they are
     * one category between them, so a wall of item frames is one kind.
     *
     * @param allowed the categories that count, or null for every category
     */
    static int furnishings(Snapshot snap, Fill fill, Set<String> allowed) {
        Set<String> kinds = new HashSet<>();
        for (Pos p : fill.cells()) {
            add(kinds, snap.block(p).furnishing(), allowed);
        }
        for (Pos p : fill.boundary()) {
            add(kinds, snap.block(p).furnishing(), allowed);
        }
        for (ifybi.rules.world.EntitySpot e : snap.entities()) {
            if (fill.cells().contains(e.pos()) || fill.boundary().contains(e.pos())) {
                add(kinds, e.furnishing(), allowed);
            }
        }
        return kinds.size();
    }

    private static void add(Set<String> kinds, String category, Set<String> allowed) {
        if (category != null && (allowed == null || allowed.contains(category))) {
            kinds.add(category);
        }
    }

    /**
     * How many rooms the interior partitions into. Floor blocks join across a level
     * unless they lie in a <b>throat</b>: a run of at most
     * {@code structures.house.roomGapBlocks} floor blocks along one axis with a
     * wall at each end. That is exactly the shape of an interior doorway and of a
     * gap in an internal wall, and it leaves an ordinary room whole.
     */
    static int rooms(Config cfg, Snapshot snap, List<Pos> floor) {
        int gap = cfg.i("structures.house.roomGapBlocks");
        Set<Pos> cells = new HashSet<>(floor);
        Set<Pos> open = new HashSet<>(floor);
        for (Pos p : floor) {
            if (throat(snap, cells, p, 1, 0, gap) || throat(snap, cells, p, 0, 1, gap)) {
                open.remove(p);
            }
        }
        Set<Pos> seen = new HashSet<>();
        int regions = 0;
        for (Pos start : floor) {
            if (!open.contains(start) || !seen.add(start)) {
                continue;
            }
            regions++;
            List<Pos> stack = new ArrayList<>();
            stack.add(start);
            while (!stack.isEmpty()) {
                Pos p = stack.remove(stack.size() - 1);
                for (Pos n : Doors.sides(p)) {
                    if (open.contains(n) && seen.add(n)) {
                        stack.add(n);
                    }
                }
            }
        }
        return regions;
    }

    private static boolean throat(Snapshot snap, Set<Pos> cells, Pos p, int dx, int dz, int gap) {
        int length = 1;
        Pos low = p;
        while (cells.contains(low.offset(-dx, 0, -dz))) {
            low = low.offset(-dx, 0, -dz);
            length++;
        }
        Pos high = p;
        while (cells.contains(high.offset(dx, 0, dz))) {
            high = high.offset(dx, 0, dz);
            length++;
        }
        if (length > gap) {
            return false;
        }
        return walled(snap, low.offset(-dx, 0, -dz)) && walled(snap, high.offset(dx, 0, dz));
    }

    private static boolean walled(Snapshot snap, Pos p) {
        Block b = snap.block(p);
        return !b.passable() && !b.doorLike();
    }

    /**
     * At least four distinct block types on the exterior boundary, the roof
     * included: a roof is boundary with outdoors on the far side. of which at most
     * {@code structures.house.exteriorMaxShare} is any one type. Only boundary
     * blocks with outdoors on the far side count, so shared walls between units are
     * not judged, and a unit with fewer than
     * {@code structures.house.exteriorMinBlocks} of them cannot earn this.
     */
    static boolean exterior(Config cfg, Snapshot snap, Fill fill) {
        Map<String, Integer> counts = exteriorCounts(snap, fill);
        int total = counts.values().stream().mapToInt(Integer::intValue).sum();
        if (total < cfg.i("structures.house.exteriorMinBlocks")) {
            return false;
        }
        if (counts.size() < cfg.i("structures.house.exteriorMaterials")) {
            return false;
        }
        int most = counts.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        return (double) most / total <= cfg.d("structures.house.exteriorMaxShare") + 1e-9;
    }

    static Map<String, Integer> exteriorCounts(Snapshot snap, Fill fill) {
        Map<String, Integer> counts = new HashMap<>();
        Set<Pos> done = new HashSet<>();
        for (Pos cell : fill.cells()) {
            for (Pos n : Fills.neighbours(cell)) {
                if (!fill.boundary().contains(n) || !done.add(n)) {
                    continue;
                }
                Block b = snap.block(n);
                if (!b.wallLike() && !b.doorLike()) {
                    continue;
                }
                // The roof is not a wall: the variety rule is about what a
                // passer-by sees, and a plain roof over varied walls is fine
                // (docs/mechanics/03, exterior variety; geometry note 12).
                if (n.y() > cell.y()) {
                    continue;
                }
                Pos far = n.offset(n.x() - cell.x(), n.y() - cell.y(), n.z() - cell.z());
                if (snap.skyVisible(far)) {
                    counts.merge(b.id(), 1, Integer::sum);
                }
            }
        }
        return counts;
    }

    /**
     * Grade 5 also requires a second floor: walkable floor on two levels at least
     * {@code structures.house.grade5SecondFloorGap} apart, each with
     * {@code structures.house.minFloorBlocks} or more, joined inside the enclosure
     * by stairs, a ladder, or slabs.
     */
    static boolean secondFloor(Config cfg, Snapshot snap, Fill fill, List<Pos> floor) {
        int gap = cfg.i("structures.house.grade5SecondFloorGap");
        int min = cfg.i("structures.house.minFloorBlocks");
        Map<Integer, Integer> levels = new HashMap<>();
        for (Pos p : floor) {
            levels.merge(p.y(), 1, Integer::sum);
        }
        List<Integer> big = new ArrayList<>();
        levels.forEach((y, count) -> {
            if (count >= min) {
                big.add(y);
            }
        });
        big.sort(Integer::compare);
        boolean twoLevels = false;
        for (int i = 0; i < big.size() && !twoLevels; i++) {
            for (int j = i + 1; j < big.size(); j++) {
                if (big.get(j) - big.get(i) >= gap) {
                    twoLevels = true;
                    break;
                }
            }
        }
        if (!twoLevels) {
            return false;
        }
        for (Pos p : fill.cells()) {
            Block b = snap.block(p);
            if (b.ladder() || b.halfStep()) {
                return true;
            }
        }
        for (Pos p : fill.boundary()) {
            Block b = snap.block(p);
            if (b.ladder() || b.halfStep()) {
                return true;
            }
        }
        return false;
    }
}
