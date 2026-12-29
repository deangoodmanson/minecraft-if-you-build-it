package ifybi.rules.structures;

import ifybi.rules.world.Block;
import ifybi.rules.world.Pos;
import ifybi.rules.world.Sign;
import ifybi.rules.world.Snapshot;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Which doors are walls (docs/mechanics/03-structures.md, "Doors"). A door is an
 * <b>entry door</b> when a {@code [House]} sign is adjacent to it, an
 * <b>outdoor door</b> when a sky-visible column lies straight out of either side
 * of it, beside it or just past an eave or a porch, and <b>interior</b>
 * otherwise. Entry and outdoor doors are boundary for every fill;
 * an interior door the fill passes through. Getting this right is what makes
 * apartments work.
 *
 * <p>A door is two blocks tall and its halves are one door, so every test here
 * runs over the whole vertical run: an upper half that counted as interior would
 * let the fill walk out over the doorstep.
 */
public final class Doors {

    /**
     * How far straight out of a door the open sky may start and the door still be
     * an outdoor one: the depth of an eave or a porch, plus the first open block.
     */
    static final int EAVE_REACH = 3;

    private Doors() {
    }

    /** The vertical run of door blocks this position belongs to, lowest first. */
    public static List<Pos> run(Snapshot snap, Pos door) {
        if (!snap.block(door).doorLike()) {
            return List.of();
        }
        Pos low = door;
        while (snap.block(low.down()).doorLike()) {
            low = low.down();
        }
        List<Pos> out = new ArrayList<>(2);
        for (Pos p = low; snap.block(p).doorLike(); p = p.up()) {
            out.add(p);
        }
        return List.copyOf(out);
    }

    /** The lowest block of the door's run: how a door is named in a fault and a Plot. */
    public static Pos canonical(Snapshot snap, Pos door) {
        List<Pos> run = run(snap, door);
        return run.isEmpty() ? door : run.get(0);
    }

    /**
     * True when the open sky is straight out of either side of any half of the
     * door, within {@link #EAVE_REACH} blocks (03). The doorstep alone is not
     * enough: a roof that overhangs its own back door covers it, and the door
     * would read as interior and let the fill walk out into the yard.
     */
    public static boolean outdoor(Snapshot snap, Pos door) {
        for (Pos p : run(snap, door)) {
            for (Pos n : sides(p)) {
                if (opensOnSky(snap, n, n.x() - p.x(), n.z() - p.z())) {
                    return true;
                }
            }
        }
        return false;
    }

    /** True when {@code side}, a block beside the door, leads straight out to the sky. */
    static boolean opensOut(Snapshot snap, Pos door, Pos side) {
        return opensOnSky(snap, side, side.x() - door.x(), side.z() - door.z());
    }

    /**
     * From the block beside the door, straight on until the sky, something in the
     * way, or the reach runs out. Another door is in the way even when it stands
     * open: what is past it is that door's outdoors and not this one's.
     */
    private static boolean opensOnSky(Snapshot snap, Pos first, int dx, int dz) {
        Pos p = first;
        for (int i = 0; i < EAVE_REACH && snap.contains(p); i++) {
            if (snap.skyVisible(p)) {
                return true;
            }
            Block b = snap.block(p);
            if (b.doorLike() || !b.passable()) {
                return false;
            }
            p = p.offset(dx, 0, dz);
        }
        return false;
    }

    /**
     * Every block of every door a Plot sign marks, in the whole snapshot:
     * {@code [House]}, and also {@code [Work]}, {@code [School]} and
     * {@code [Mine]}, whose signs stand beside their building's entry door
     * "exactly like a {@code [House]} sign" (03, "Workplace"). A Workplace next
     * door is as much a wall to a House's fill as another unit is.
     */
    public static Set<Pos> entryDoorBlocks(Snapshot snap) {
        Set<Pos> out = new LinkedHashSet<>();
        for (Sign sign : snap.signs()) {
            if (sign.isPlot() && sign.door() != null) {
                out.addAll(run(snap, sign.door()));
            }
        }
        return out;
    }

    /** The four horizontal neighbours of a position, in a fixed order. */
    public static List<Pos> sides(Pos p) {
        return List.of(p.offset(1, 0, 0), p.offset(-1, 0, 0), p.offset(0, 0, 1),
                p.offset(0, 0, -1));
    }
}
