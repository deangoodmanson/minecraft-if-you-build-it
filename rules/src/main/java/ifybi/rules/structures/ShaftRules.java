package ifybi.rules.structures;

import ifybi.rules.Config;
import ifybi.rules.world.Block;
import ifybi.rules.world.Pos;
import ifybi.rules.world.Sign;
import ifybi.rules.world.Snapshot;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Ore Mine checklist (docs/mechanics/13-mines.md, "Inspection and Grade"):
 * a <b>building</b> around the shaft mouth, graded exactly as any Workplace's
 * is, and a <b>shaft</b> — a road down from the door, walkable exactly as
 * {@link Walks} already defines walking — whose reachable, lit, road-palette
 * network both sets the depth line and grades the tunnel, plus a +1 bonus,
 * capped at 5, when rails run along at least half of that same walked route
 * (13, "Inspection and Grade").
 */
public final class ShaftRules {

    private static final Comparator<Pos> ORDER =
            Comparator.comparingInt(Pos::y).thenComparingInt(Pos::z).thenComparingInt(Pos::x);

    /** Generous, not unbounded: a real shaft is dozens of blocks, not thousands. */
    private static final int MAX_SHAFT_STEPS = 4096;

    private ShaftRules() {
    }

    /** The whole checklist, from the Plot's {@code [Mine]} sign. */
    public static MineCheck check(Config cfg, Snapshot snap, Sign sign) {
        Pos door = sign.door();
        if (door == null || !snap.block(door).doorLike()) {
            return MineCheck.failed(List.of(Faults.NO_SIGNED_DOOR));
        }
        return checkFromDoor(cfg, snap, Doors.canonical(snap, door), sign.pos());
    }

    /** The same checklist, entered at a door and a sign position the caller already found. */
    public static MineCheck checkFromDoor(Config cfg, Snapshot snap, Pos door, Pos signPos) {
        HouseCheck building = HouseRules.checkFromDoor(cfg, snap, door,
                // The vanilla block id, not the Block.SMITHING_TABLE furnishing
                // category: Anchor.matches checks Block#isWorkstation, which
                // compares against the id every WorkplaceSpec entry carries
                // ("minecraft:composter" for the Farmer, and so on) — the
                // category is the separate, second thing a workstation block
                // carries (Block.workstation(id, category)), for the furnishing
                // count a House's "three distinct kinds" wants, not for this.
                Anchor.workstation("minecraft:smithing_table", "smithing table"), Set.of());

        List<String> faults = new ArrayList<>(building.faults());
        if (building.enclosure().isEmpty()) {
            // No interior to stand a workstation in, or start the shaft from; the
            // building's own faults already say why (13: "The mine has a
            // building, always").
            return MineCheck.failed(faults);
        }

        Pos output = nearestChest(snap, signPos, Sign.MINE_OUTPUT);
        if (output == null) {
            faults.add(Faults.NO_OUTPUT_CHEST);
        }
        Pos supplies = nearestChest(snap, signPos, Sign.MINE_SUPPLIES);
        if (supplies == null) {
            faults.add(Faults.NO_SUPPLIES_CHEST);
        }

        Shaft shaft = shaft(cfg, snap, building.enclosure(), door);
        faults.addAll(shaft.faults());

        int minTunnel = cfg.i("mines.tunnelBlocks.g1");
        int baseTunnelGrade = shaft.walkable() ? tunnelGradeFor(cfg, shaft.blocks().size()) : 0;
        if (shaft.walkable() && baseTunnelGrade == 0) {
            faults.add(Faults.tunnelTooShort(shaft.blocks().size(), minTunnel));
        }
        // "+1 if rails run along at least half of the main corridor" (13,
        // "Inspection and Grade"): the main corridor is the shaft's own walked
        // route, so a rail block at least half of those positions earns the
        // bonus, capped at 5 same as the base table.
        int tunnelGrade = baseTunnelGrade == 0 ? 0
                : Math.min(5, baseTunnelGrade + (railsOnHalfCorridor(snap, shaft.blocks())
                        ? cfg.i("mines.railBonusGrade") : 0));

        boolean pass = faults.isEmpty();
        int buildingGrade = building.grade();
        int grade = pass ? Math.min(buildingGrade, tunnelGrade) : 0;
        int capacity = pass ? capacity(cfg, grade) : 0;
        Pos anchor = building.beds().isEmpty() ? null : building.beds().get(0);
        int depthLine = shaft.blocks().isEmpty() ? 0
                : shaft.blocks().get(shaft.blocks().size() - 1).y();

        return new MineCheck(pass, faults, buildingGrade, tunnelGrade, grade, capacity, anchor,
                building.enclosure(), output, supplies, depthLine, shaft.blocks().size());
    }

    /** Residents a mine of this Grade employs (13, "Inspection and Grade"). */
    public static int capacity(Config cfg, int grade) {
        return grade < 1 ? 0 : cfg.i("mines.capacity.g" + Math.min(5, grade));
    }

    /** The base tunnel Grade for a lit block count, before any rail bonus. */
    public static int tunnelGradeFor(Config cfg, int blocks) {
        int grade = 0;
        for (int g = 1; g <= 5; g++) {
            if (blocks < cfg.i("mines.tunnelBlocks.g" + g)) {
                break;
            }
            grade = g;
        }
        return grade;
    }

    // ---- the shaft ----------------------------------------------------------

    /**
     * @param blocks every reachable shaft/tunnel position, lit and on
     *               road-palette ground, lowest y last (so the last entry is
     *               the depth line)
     * @param faults why the shaft failed, empty on a pass
     */
    private record Shaft(List<Pos> blocks, List<String> faults) {

        boolean walkable() {
            return faults.isEmpty() && !blocks.isEmpty();
        }
    }

    /**
     * The shaft mouth is the door's own outer side, the side that is not the
     * entrance building's interior — the same "outer side of the door" every
     * Workplace's yard search starts from ({@link WorkplaceRules}). From
     * there, every position a walker could reach without jumping
     * ({@link Walks#reach}) counts as shaft/tunnel exactly when its ground is
     * road palette; the walk simply does not extend past where that stops
     * being true, which is what "the shaft is a road" (13) means read as a
     * boundary rather than a single test. The first unlit one of those, if
     * any, is the fault ({@link Faults#dark}) — the same "first dark one
     * only" reading {@link WorkplaceRules#lit} already uses for a work area.
     */
    private static Shaft shaft(Config cfg, Snapshot snap, Set<Pos> enclosure, Pos door) {
        List<Pos> outerSides = HouseRules.outerSides(snap, enclosure, door);
        if (outerSides.isEmpty()) {
            return new Shaft(List.of(), List.of(Faults.shaftNotWalkable(door)));
        }
        Pos start = outerSides.get(0);
        List<String> palette = RoadRules.palette(cfg);
        Map<Pos, Pos> reach = Walks.reach(snap, start, MAX_SHAFT_STEPS,
                p -> RoadRules.isRoad(palette, snap.block(p.down())));

        if (reach.isEmpty()) {
            return new Shaft(List.of(), List.of(Faults.shaftNotWalkable(start)));
        }

        List<Pos> blocks = new ArrayList<>(reach.keySet());
        blocks.sort(ORDER);

        int minLight = cfg.i("structures.house.minLight");
        for (Pos p : blocks) {
            if (!WorkplaceRules.lit(snap, p, minLight)) {
                return new Shaft(blocks, List.of(Faults.dark(p)));
            }
        }
        // Lowest y last, so the caller reads the depth line off the end
        // without a second pass. Descending, not ascending: the depth line
        // is "the y of the shaft's lowest road block" (13, "The shaft is a
        // road"), the deepest point reached, not the shallowest (the door's
        // own level) — an ascending sort puts the shallowest point last
        // instead, which pinned depthLine to (very close to) the door's own
        // y for any shaft shape that only descends from it (see
        // docs/m3/rules-notes.md).
        List<Pos> byDepth = new ArrayList<>(blocks);
        byDepth.sort(Comparator.comparingInt(Pos::y).reversed());
        return new Shaft(byDepth, List.of());
    }

    /**
     * "Rails run along at least half of the main corridor": the main corridor
     * is the shaft's own walked route, {@code shaftBlocks} above, so this
     * counts how many of those positions themselves carry a
     * {@link Block#rail()} block (a rail sits at the walking position, on top
     * of the road block below it) and compares against half, read as
     * {@code count * 2 >= size} so "half" rounds in the rails' favor exactly
     * as "at least" asks (13, "Inspection and Grade").
     */
    private static boolean railsOnHalfCorridor(Snapshot snap, List<Pos> shaftBlocks) {
        if (shaftBlocks.isEmpty()) {
            return false;
        }
        long rails = shaftBlocks.stream().filter(p -> snap.block(p).rail()).count();
        return rails * 2 >= shaftBlocks.size();
    }

    // ---- the two chests -------------------------------------------------------

    /**
     * The chest under a {@code [Output]}/{@code [Supplies]} sign, within 4
     * blocks of the {@code [Mine]} sign itself (13, "Marking a mine") — the
     * same Manhattan reading every "N blocks" reach in the walking rules uses
     * ({@link Pos#manhattan}), not a Euclidean radius.
     */
    private static Pos nearestChest(Snapshot snap, Pos near, String tag) {
        Pos best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (Sign s : snap.signs()) {
            if (!s.is(tag) || s.attachedTo() == null) {
                continue;
            }
            if (!Block.CHEST.equals(snap.block(s.attachedTo()).furnishing())) {
                continue;
            }
            int distance = s.attachedTo().manhattan(near);
            if (distance <= 4 && distance < bestDistance) {
                best = s.attachedTo();
                bestDistance = distance;
            }
        }
        return best;
    }
}
