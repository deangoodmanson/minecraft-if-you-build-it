package ifybi.rules.structures;

import ifybi.rules.world.Block;
import ifybi.rules.world.Pos;
import ifybi.rules.world.Snapshot;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Walking without jumping (docs/mechanics/03-structures.md, "Reachability" and
 * "Road"). A walker moves through air with two blocks of headroom and through
 * doors, climbs only by slab, stair, or ladder, and never jumps: a full-block
 * step up is not a path. A drop of one block is a step down and costs nothing;
 * anything deeper is a fall, and a fall is not a path back.
 */
public final class Walks {

    private Walks() {
    }

    /** A walker fits here and something holds it up. */
    public static boolean standable(Snapshot snap, Pos p) {
        Block here = snap.block(p);
        if (!fits(here) || !fits(snap.block(p.up()))) {
            return false;
        }
        if (here.ladder()) {
            return true;
        }
        Block below = snap.block(p.down());
        return below.solid() || below.ladder();
    }

    /** A walker's body fits: air, a plant, an open door, a door it can open. */
    private static boolean fits(Block b) {
        return !b.isOutside() && (b.passable() || b.doorLike()) && !b.fluid().present();
    }

    /** Every standing position one step from {@code p}, in a fixed order. */
    public static List<Pos> steps(Snapshot snap, Pos p) {
        List<Pos> out = new ArrayList<>(6);
        for (Pos side : Doors.sides(p)) {
            // Level, then a half-block rise, then a one-block drop.
            if (standable(snap, side)) {
                out.add(side);
                continue;
            }
            Pos up = side.up();
            if (snap.block(side).halfStep() && standable(snap, up)) {
                out.add(up);
                continue;
            }
            Pos down = side.down();
            if (standable(snap, down)) {
                out.add(down);
            }
        }
        if (snap.block(p).ladder() || snap.block(p.up()).ladder()) {
            if (standable(snap, p.up())) {
                out.add(p.up());
            }
        }
        if (snap.block(p).ladder() || snap.block(p.down()).ladder()) {
            if (standable(snap, p.down())) {
                out.add(p.down());
            }
        }
        return out;
    }

    /**
     * Breadth-first over standing positions, at most {@code maxSteps} steps from
     * the start, over positions {@code allowed} admits. The map is each position's
     * predecessor; the start maps to itself.
     */
    public static Map<Pos, Pos> reach(Snapshot snap, Pos start, int maxSteps,
                                      Predicate<Pos> allowed) {
        Map<Pos, Pos> from = new HashMap<>();
        if (!standable(snap, start) || !allowed.test(start)) {
            return Map.of();
        }
        Map<Pos, Integer> depth = new HashMap<>();
        Deque<Pos> queue = new ArrayDeque<>();
        from.put(start, start);
        depth.put(start, 0);
        queue.add(start);
        while (!queue.isEmpty()) {
            Pos p = queue.poll();
            int d = depth.get(p);
            if (d >= maxSteps) {
                continue;
            }
            for (Pos n : steps(snap, p)) {
                if (from.containsKey(n) || !allowed.test(n)) {
                    continue;
                }
                from.put(n, p);
                depth.put(n, d + 1);
                queue.add(n);
            }
        }
        return from;
    }

    /** The route back to the start, start first. */
    public static List<Pos> path(Map<Pos, Pos> from, Pos end) {
        if (!from.containsKey(end)) {
            return List.of();
        }
        List<Pos> out = new ArrayList<>();
        Pos p = end;
        while (true) {
            out.add(p);
            Pos prev = from.get(p);
            if (prev.equals(p)) {
                break;
            }
            p = prev;
        }
        Collections.reverse(out);
        return List.copyOf(out);
    }
}
