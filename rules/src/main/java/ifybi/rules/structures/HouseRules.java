package ifybi.rules.structures;

import ifybi.rules.Config;
import ifybi.rules.world.Block;
import ifybi.rules.world.Column;
import ifybi.rules.world.Pos;
import ifybi.rules.world.Sign;
import ifybi.rules.world.Snapshot;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The House checklist (docs/mechanics/03-structures.md, "House"). A House is one
 * dwelling: a street house, a row house, or one unit of an apartment building,
 * and what makes apartments work is being precise about which doors are walls
 * ({@link Doors}).
 *
 * <p>Detection fills each side of the sign's entry door <b>separately</b>, two
 * bounded fills; the side that contains a bed is the House. Filling both at once
 * runs out of the door into the world every time
 * (docs/m0/chunk-reads.md, finding 3).
 *
 * <p>The same checklist is the Workplace building's, "with the bed replaced by
 * the Job's anchor" and the furnishing list specialized per Job (03, "The
 * building"): {@link #checkFromDoor(Config, Snapshot, Pos, Anchor, Set)} is that
 * one generalization, and {@link WorkplaceRules} is its only other caller.
 */
public final class HouseRules {

    private static final Comparator<Pos> ORDER =
            Comparator.comparingInt(Pos::y).thenComparingInt(Pos::z).thenComparingInt(Pos::x);

    private HouseRules() {
    }

    /** The whole checklist, from one of the Plot's {@code [House]} signs. */
    public static HouseCheck check(Config cfg, Snapshot snap, Sign sign) {
        Pos door = sign.door();
        if (door == null || !snap.block(door).doorLike()) {
            return HouseCheck.failed(List.of(Faults.NO_SIGNED_DOOR));
        }
        return checkFromDoor(cfg, snap, Doors.canonical(snap, door));
    }

    /** The same checklist, entered at a door the caller already found. */
    public static HouseCheck checkFromDoor(Config cfg, Snapshot snap, Pos door) {
        return checkFromDoor(cfg, snap, door, Anchor.BED, null);
    }

    /**
     * The checklist over any anchor and any furnishing list: a House is
     * {@link Anchor#BED} with every furnishing category counting, and a Workplace
     * building is the Job's workstation with the Job's list (03, "The building").
     *
     * @param anchor      what the enclosure must contain, and the side of the door
     *                    the Plot is on
     * @param furnishings the categories the Grade's furnishing criterion counts,
     *                    or null for "every category", which is the House's rule
     */
    public static HouseCheck checkFromDoor(Config cfg, Snapshot snap, Pos door, Anchor anchor,
                                           Set<String> furnishings) {
        int limit = cfg.i("structures.house.fillLimit");
        Map<Pos, Sign> plotDoors = plotDoors(snap);
        Set<Pos> entryDoors = Doors.entryDoorBlocks(snap);
        if (!entryDoors.contains(door)) {
            entryDoors = new LinkedHashSet<>(entryDoors);
            entryDoors.addAll(Doors.run(snap, door));
        }

        List<Fill> sides = sides(snap, door, entryDoors, limit);
        List<Fill> withAnchor = new ArrayList<>(2);
        for (Fill side : sides) {
            // Only a *bounded*, non-outdoor side can be the Plot, and only such
            // a side can be the other Plot that "Bed on both sides of the door"
            // is about. An unbounded side is the outdoors, and an anchor lying
            // in it belongs to nobody: a town's Charter is a lectern standing in
            // the open, and without this every [School] in every town was
            // graded on the outdoors and told its lectern was on both sides of
            // its door (docs/m1b/integration-notes.md, phase two). A side can
            // also come back *bounded* and still be the outdoors — an open
            // street between two doors, walled in by neighbouring buildings'
            // own entry doors as boundary — which is what let a second House on
            // one street silently join the first (docs/m2/ui-notes.md, "A
            // blocking defect found"); {@link Fill#outdoor()} is what tells the
            // two apart.
            if (side.bounded() && !side.outdoor() && !anchorsIn(snap, side, anchor).isEmpty()) {
                withAnchor.add(side);
            }
        }

        List<String> faults = new ArrayList<>();
        Fill house = pick(sides, withAnchor);
        if (house == null) {
            // Both sides of the door are solid: nothing to enclose.
            return HouseCheck.failed(List.of(Faults.notEnclosed(door), anchor.missing()));
        }

        // 1. Enclosed.
        if (!house.bounded()) {
            faults.add(Faults.notEnclosed(house.opening()));
        }

        // 2. Shared space: another Plot's entry door reached from the inside. The
        // door the sign marks is this Plot's own, however many beds are behind it.
        List<Pos> touched = sorted(house.entryDoorsTouched());
        Set<Pos> shared = new LinkedHashSet<>();
        for (Pos other : touched) {
            if (other.equals(door)) {
                continue;
            }
            if (opensOntoAnotherPlot(snap, house, other, entryDoors, plotDoors, limit)) {
                shared.add(other);
                if (house.bounded()) {
                    // Past a hole every door on the street is "shared".
                    faults.add(Faults.sharedSpace(other));
                }
            }
        }

        // 3. Door. The Plot's doors are the ones it owns.
        List<Pos> mine = new ArrayList<>(touched);
        mine.removeAll(shared);
        if (mine.isEmpty()) {
            mine = List.of(door);
        }

        // 4. Reachable: a lit walkable path to a road.
        Roads road = reach(cfg, snap, house, mine);
        if (house.bounded()) {
            // Past a hole the street is "inside", so a path from the door says nothing.
            faults.addAll(road.faults());
        }

        // 5. The anchor: a bed for a House, the Job's workstation for a Workplace.
        List<Pos> anchors = anchorsIn(snap, house, anchor);
        if (withAnchor.size() >= 2) {
            faults.add(anchor.onBothSides(door));
        } else if (withAnchor.isEmpty() && (house.bounded() || anchors.isEmpty())) {
            // An open house still has its bed: the hole is the fault, not the bed.
            faults.add(anchor.missing());
        }

        // 6 to 9. Floor, headroom, light, roof, over the floor blocks.
        List<Pos> floor = floorBlocks(snap, house);
        int minFloor = cfg.i("structures.house.minFloorBlocks");
        if (floor.size() < minFloor) {
            faults.add(Faults.tooSmall(minFloor));
        }
        if (house.bounded()) {
            int minLight = cfg.i("structures.house.minLight");
            for (Pos p : floor) {
                if (!snap.block(p.up()).passable()) {
                    faults.add(Faults.headroom(p));
                }
            }
            for (Pos p : floor) {
                if (snap.blockLight(p) < minLight) {
                    faults.add(Faults.dark(p));
                }
            }
            for (Pos p : floor) {
                if (snap.skyVisible(p)) {
                    faults.add(Faults.skyVisible(p));
                }
            }
        }

        boolean pass = faults.isEmpty();
        Set<GradeCriterion> criteria = pass
                ? Grades.of(cfg, snap, house, floor, furnishings)
                : Set.of();
        boolean secondFloor = pass && Grades.secondFloor(cfg, snap, house, floor);
        List<String> notes = new ArrayList<>();
        int grade = 0;
        if (pass) {
            grade = Math.max(1, criteria.size());
            // "A house that meets all five criteria on one level is Grade 4" — a
            // Workplace building is graded on the five criteria alone (03, Grade).
            if (grade == 5 && anchor.isBed() && !secondFloor) {
                grade = 4;
                notes.add(Faults.GRADE_5_SECOND_FLOOR);
            }
        }
        int capacity = pass && anchor.isBed() ? capacity(cfg, snap, house, floor.size()) : 0;

        return new HouseCheck(pass, faults, notes, grade, capacity, floor.size(), criteria,
                secondFloor, house.cells(), mine, anchors, road.path(), road.road());
    }

    // ---- apartments: which signs are one Plot -----------------------------

    /**
     * The enclosure behind a Plot sign's door: the interior fill the checklist
     * runs over, empty when the sign marks no door.
     *
     * <p>02 joins signs into Plots by enclosure — "a second {@code [House]} sign
     * on another door of the same enclosure joins that Plot" — and M1a
     * approximated that with "the same door", which two doors of one house never
     * are. The world half calls this per sign, or {@link #group(Config, Snapshot,
     * List)} for the whole answer at once.
     */
    public static Set<Pos> enclosureOf(Config cfg, Snapshot snap, Sign sign) {
        Pos door = sign.door();
        if (door == null || !snap.block(door).doorLike()) {
            return Set.of();
        }
        // A [House] sign anchors on its bed; a [Work] sign's building has none, and
        // the fill falls back to the bounded side of the door, which is its inside.
        return enclosureOf(cfg, snap, Doors.canonical(snap, door), Anchor.BED);
    }

    /** The same, at a door the caller already found, over any anchor. */
    public static Set<Pos> enclosureOf(Config cfg, Snapshot snap, Pos door, Anchor anchor) {
        int limit = cfg.i("structures.house.fillLimit");
        Set<Pos> entryDoors = Doors.entryDoorBlocks(snap);
        if (!entryDoors.contains(door)) {
            entryDoors = new LinkedHashSet<>(entryDoors);
            entryDoors.addAll(Doors.run(snap, door));
        }
        List<Fill> sides = sides(snap, door, entryDoors, limit);
        List<Fill> withAnchor = new ArrayList<>(2);
        for (Fill side : sides) {
            // Only a *bounded*, non-outdoor side can be the Plot — see the
            // identical comment on checkFromDoor. The join test above is
            // exactly where this mattered: a second House's door on the same
            // open street used to pick up the street itself here, a bounded
            // fill walled in by both doors, and read it as "the same
            // enclosure" as the first House's own interior.
            if (side.bounded() && !side.outdoor() && !anchorsIn(snap, side, anchor).isEmpty()) {
                withAnchor.add(side);
            }
        }
        Fill house = pick(sides, withAnchor);
        return house == null || house.outdoor() ? Set.of() : house.cells();
    }

    /**
     * One Plot number per sign, in the order given: signs whose doors open on the
     * same enclosure share a number (02, "Plots and signs"). Numbers are small and
     * dense, starting at 0, exactly like {@link BuildingRules.Buildings}.
     *
     * <p>Two signed doors of one house are one Plot; two units of an apartment
     * block are two, however close their doors stand. A sign that marks no door,
     * or whose door leads nowhere, gets a number of its own.
     */
    public static Enclosures group(Config cfg, Snapshot snap, List<Sign> signs) {
        int n = signs.size();
        int[] plot = new int[n];
        List<Set<Pos>> enclosures = new ArrayList<>(n);
        for (Sign sign : signs) {
            enclosures.add(enclosureOf(cfg, snap, sign));
        }
        Map<Pos, Integer> owner = new HashMap<>();
        int[] parent = new int[n];
        for (int i = 0; i < n; i++) {
            parent[i] = i;
        }
        for (int i = 0; i < n; i++) {
            for (Pos p : enclosures.get(i)) {
                Integer first = owner.putIfAbsent(p, i);
                if (first != null) {
                    union(parent, first, i);
                }
            }
        }
        Map<Integer, Integer> dense = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            plot[i] = dense.computeIfAbsent(find(parent, i), k -> dense.size());
        }
        return new Enclosures(plot, dense.size());
    }

    /**
     * @param plot  one Plot number per sign, in the order given
     * @param count how many distinct Plots the signs make up
     */
    public record Enclosures(int[] plot, int count) {

        public boolean same(int signA, int signB) {
            return plot[signA] == plot[signB];
        }
    }

    // ---- the rows ---------------------------------------------------------

    /**
     * Residents the House sleeps: the number of beds, capped at one bed per
     * {@code structures.house.floorBlocksPerBed} floor blocks (03, "Capacity").
     */
    static int capacity(Config cfg, Snapshot snap, Fill house, int floorBlocks) {
        int feet = 0;
        int heads = 0;
        for (Pos p : house.beds()) {
            if (snap.block(p).head()) {
                heads++;
            } else {
                feet++;
            }
        }
        int beds = feet > 0 ? feet : heads;
        return Math.min(beds, floorBlocks / cfg.i("structures.house.floorBlocksPerBed"));
    }

    /**
     * Walkable floor: an interior block standing on the floor. The block under it
     * must be floor, not furniture — standing on a bed or a chest is not a floor
     * block, or every furnished house would fail Headroom under its own roof.
     */
    static List<Pos> floorBlocks(Snapshot snap, Fill house) {
        List<Pos> out = new ArrayList<>();
        for (Pos p : house.cells()) {
            if (snap.block(p).fluid().present()) {
                continue;
            }
            Block below = snap.block(p.down());
            if (below.solid() && !below.bed() && below.furnishing() == null) {
                out.add(p);
            }
        }
        out.sort(ORDER);
        return out;
    }

    /**
     * Every anchor block the enclosure holds: inside it, or standing against it,
     * because a bed and a composter are both solid and therefore boundary of the
     * fill that found them.
     */
    static List<Pos> anchorsIn(Snapshot snap, Fill fill, Anchor anchor) {
        List<Pos> out = new ArrayList<>();
        for (Pos p : fill.cells()) {
            if (anchor.matches(snap.block(p))) {
                out.add(p);
            }
        }
        for (Pos p : fill.boundary()) {
            if (anchor.matches(snap.block(p))) {
                out.add(p);
            }
        }
        out.sort(ORDER);
        return List.copyOf(out);
    }

    /**
     * One bounded fill per side of the door, skipping sides already covered. The
     * indoor side is filled first, so that when a house with a hole in it merges
     * with the outdoors the fill still starts indoors and names the hole rather
     * than the doorstep.
     *
     * <p>The outdoor side is the one the sky shows on, straight out from the door
     * and past any eave ({@link Doors#opensOut}). Where that cannot tell them
     * apart, a porch too deep or a hole just inside the door, it is the side the
     * Plot's own sign stands on.
     */
    private static List<Fill> sides(Snapshot snap, Pos door, Set<Pos> entryDoors, int limit) {
        List<Fill> out = new ArrayList<>(2);
        Set<Pos> covered = new HashSet<>();
        List<Pos> order = new ArrayList<>(Doors.sides(door));
        Pos sign = signAt(snap, door);
        order.sort(Comparator.comparingInt((Pos p) -> Doors.opensOut(snap, door, p) ? 1 : 0)
                .thenComparingInt(p -> sign == null ? 0 : -apart(sign, p)));
        for (Pos side : order) {
            if (covered.contains(side)) {
                continue;
            }
            Fill fill = Fills.from(snap, side, entryDoors, limit);
            if (fill.isEmpty()) {
                continue;
            }
            covered.addAll(fill.cells());
            out.add(fill);
        }
        return out;
    }

    /** Where the sign that marks this door stands, or null. */
    private static Pos signAt(Snapshot snap, Pos door) {
        for (Sign sign : snap.signs()) {
            if (sign.isPlot() && sign.door() != null
                    && Doors.canonical(snap, sign.door()).equals(door)) {
                return sign.pos();
            }
        }
        return null;
    }

    /** Blocks between two columns, counted along the grid. */
    private static int apart(Pos a, Pos b) {
        return Math.abs(a.x() - b.x()) + Math.abs(a.z() - b.z());
    }

    /**
     * The side that holds the anchor is the Plot; otherwise the bounded one, then
     * the biggest. When neither is bounded the first is, because {@link #sides}
     * fills the indoor side first and size says nothing: both ran outdoors.
     */
    private static Fill pick(List<Fill> sides, List<Fill> withAnchor) {
        if (!withAnchor.isEmpty()) {
            return withAnchor.get(0);
        }
        // Bounded beats unbounded, as before; among bounded sides, one that is
        // not itself the outdoors beats one that is, so an open street walled
        // in by two doors never wins the size tie-break over a building's own
        // small interior (docs/m2/ui-notes.md, "A blocking defect found").
        return sides.stream()
                .max(Comparator.comparing(Fill::bounded)
                        .thenComparing((Fill f) -> f.bounded() && !f.outdoor())
                        .thenComparingInt(f -> f.bounded() ? f.size() : 0))
                .orElse(null);
    }

    /** Every Plot sign's door, canonical block to the sign that marks it. */
    private static Map<Pos, Sign> plotDoors(Snapshot snap) {
        Map<Pos, Sign> out = new LinkedHashMap<>();
        for (Sign sign : snap.signs()) {
            if (sign.isPlot() && sign.door() != null) {
                out.putIfAbsent(Doors.canonical(snap, sign.door()), sign);
            }
        }
        return out;
    }

    /**
     * True when the enclosure has run out of an unsigned door into shared space and
     * reached another Plot's entry door: the far side of that door is a bounded
     * enclosure of its own, not this one, and somebody lives or works in it — a
     * bed for a {@code [House]} sign, the sign itself for a {@code [Work]},
     * {@code [School]} or {@code [Mine]} one, whose building needs no bed.
     *
     * <p>A street door's far side is the outdoors, unbounded, so a house with two
     * signed doors is one Plot; a hallway's far side is bounded and empty, so a
     * unit off a hallway is fine; only a neighbouring Plot trips it.
     */
    private static boolean opensOntoAnotherPlot(Snapshot snap, Fill house, Pos other,
                                                Set<Pos> entryDoors, Map<Pos, Sign> plotDoors,
                                                int limit) {
        Sign sign = plotDoors.get(other);
        boolean needsBed = sign == null || sign.isHouse();
        for (Pos side : Doors.sides(other)) {
            if (house.cells().contains(side) || !snap.contains(side)) {
                continue;
            }
            Fill far = Fills.from(snap, side, entryDoors, limit);
            if (!far.bounded() || !java.util.Collections.disjoint(far.cells(), house.cells())) {
                continue;
            }
            if (!needsBed || far.hasBed()) {
                return true;
            }
        }
        return false;
    }

    /** The reachability row: a lit walkable path of 32 blocks or fewer to a road. */
    private record Roads(List<String> faults, List<Pos> path, Column road) {
    }

    private static Roads reach(Config cfg, Snapshot snap, Fill house, List<Pos> doors) {
        int within = cfg.i("structures.house.roadWithin");
        int minLight = cfg.i("structures.house.minLight");
        List<Pos> darkRoute = List.of();
        for (Pos door : doors) {
            for (Pos outer : outerSides(snap, house, door)) {
                Map<Pos, Pos> lit = Walks.reach(snap, outer, within,
                        p -> snap.blockLight(p) >= minLight);
                Pos goal = nearestRoad(cfg, snap, lit.keySet());
                if (goal != null) {
                    List<Pos> path = Walks.path(lit, goal);
                    return new Roads(List.of(), path, goal.down().column());
                }
                if (darkRoute.isEmpty()) {
                    Map<Pos, Pos> any = Walks.reach(snap, outer, within, p -> true);
                    Pos reached = nearestRoad(cfg, snap, any.keySet());
                    if (reached != null) {
                        darkRoute = Walks.path(any, reached);
                    }
                }
            }
        }
        if (!darkRoute.isEmpty()) {
            for (Pos p : darkRoute) {
                if (snap.blockLight(p) < minLight) {
                    return new Roads(List.of(Faults.darkHallway(p)), List.of(), null);
                }
            }
        }
        return new Roads(List.of(Faults.noRoad(within)), List.of(), null);
    }

    /** The outer side of an entry door: a standing position that is not the House. */
    static List<Pos> outerSides(Snapshot snap, Fill house, Pos door) {
        return outerSides(snap, house.cells(), door);
    }

    /** The same, against an enclosure the caller already has. */
    public static List<Pos> outerSides(Snapshot snap, Set<Pos> enclosure, Pos door) {
        List<Pos> out = new ArrayList<>(2);
        for (Pos side : Doors.sides(door)) {
            if (enclosure.contains(side)) {
                continue;
            }
            if (Walks.standable(snap, side)) {
                out.add(side);
            } else if (Walks.standable(snap, side.down())) {
                out.add(side.down());
            }
        }
        return out;
    }

    private static Pos nearestRoad(Config cfg, Snapshot snap, Set<Pos> reached) {
        java.util.List<String> palette = RoadRules.palette(cfg);
        Pos best = null;
        for (Pos p : reached) {
            if (RoadRules.isRoad(palette, snap.block(p.down()))
                    && (best == null || ORDER.compare(p, best) < 0)) {
                best = p;
            }
        }
        return best;
    }

    private static List<Pos> sorted(Set<Pos> set) {
        List<Pos> out = new ArrayList<>(set);
        out.sort(ORDER);
        return List.copyOf(out);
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
}
