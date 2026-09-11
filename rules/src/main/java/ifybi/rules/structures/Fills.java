package ifybi.rules.structures;

import ifybi.rules.world.Block;
import ifybi.rules.world.Pos;
import ifybi.rules.world.Snapshot;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The bounded fill of docs/mechanics/03-structures.md, "Detection". Each side of
 * a door is its own fill; filling both at once runs out of the door into the
 * world every time (docs/m0/chunk-reads.md, "What the docs should change").
 */
public final class Fills {

    private Fills() {
    }

    /**
     * Fill from {@code start}, treating entry and outdoor doors as boundary and
     * passing through interior ones, and stopping at {@code limit} cells.
     */
    public static Fill from(Snapshot snap, Pos start, Set<Pos> entryDoors, int limit) {
        Set<Pos> cells = new LinkedHashSet<>();
        Set<Pos> boundary = new LinkedHashSet<>();
        Set<Pos> touched = new LinkedHashSet<>();
        List<Pos> beds = new ArrayList<>();
        Set<Pos> seen = new HashSet<>();
        Deque<Pos> queue = new ArrayDeque<>();
        boolean bounded = true;
        Pos sky = null;
        Pos edge = null;

        seen.add(start);
        queue.add(start);
        while (!queue.isEmpty()) {
            Pos p = queue.poll();
            if (!snap.contains(p)) {
                bounded = false;
                if (edge == null) {
                    edge = p;
                }
                continue;
            }
            Block b = snap.block(p);
            if (b.bed()) {
                beds.add(p);
            }
            boolean open;
            if (b.doorLike()) {
                if (entryDoors.contains(p)) {
                    boundary.add(p);
                    touched.add(Doors.canonical(snap, p));
                    continue;
                }
                if (Doors.outdoor(snap, p)) {
                    boundary.add(p);
                    continue;
                }
                open = true;
            } else {
                open = b.passable();
            }
            if (!open) {
                boundary.add(p);
                continue;
            }
            cells.add(p);
            if (sky == null && snap.skyVisible(p)) {
                sky = p;
            }
            if (cells.size() >= limit) {
                bounded = false;
                break;
            }
            // The six neighbours, written out: a fill visits thousands of cells
            // and the list this used to allocate per cell was a third of its cost.
            enqueue(seen, queue, p.offset(1, 0, 0));
            enqueue(seen, queue, p.offset(-1, 0, 0));
            enqueue(seen, queue, p.offset(0, 0, 1));
            enqueue(seen, queue, p.offset(0, 0, -1));
            enqueue(seen, queue, p.up());
            enqueue(seen, queue, p.down());
        }

        Pos opening = sky != null ? sky : edge != null ? edge : start;
        // The doorstep itself, before the walk began: what tells the outdoors
        // apart from a hole punched in an otherwise real roof (HouseRulesTest,
        // "aRoofOfLeavesLetsTheFloorSeeTheSky" — that fill's own start is under
        // cover; only a floor cell deeper in sees the sky through the gap).
        boolean outdoor = snap.contains(start) && snap.skyVisible(start);
        return new Fill(frozen(cells), frozen(boundary), bounded, opening,
                List.copyOf(beds), frozen(touched), outdoor);
    }

    private static void enqueue(Set<Pos> seen, Deque<Pos> queue, Pos p) {
        if (seen.add(p)) {
            queue.add(p);
        }
    }

    /**
     * Insertion order kept: every rule downstream must be deterministic. The set
     * is the fill's own and nothing writes to it again, so this wraps rather than
     * copies — a copy of three four-thousand-cell sets is real time on every
     * House check.
     */
    private static Set<Pos> frozen(Set<Pos> set) {
        return java.util.Collections.unmodifiableSet(set);
    }

    static List<Pos> neighbours(Pos p) {
        return List.of(p.offset(1, 0, 0), p.offset(-1, 0, 0), p.offset(0, 0, 1),
                p.offset(0, 0, -1), p.up(), p.down());
    }
}
