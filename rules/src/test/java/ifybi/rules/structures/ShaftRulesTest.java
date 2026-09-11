package ifybi.rules.structures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.world.Block;
import ifybi.rules.world.Box;
import ifybi.rules.world.GridLegend;
import ifybi.rules.world.GridSnapshot;
import ifybi.rules.world.Pos;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The Ore Mine checklist of docs/mechanics/13-mines.md, "Marking a mine" and
 * "Inspection and Grade": the entrance building, the two chests, and the shaft
 * as a road. A local legend and its own small fixtures, not {@link Grids},
 * since a mine's sign, anchor and open-ended corridor are shapes no House or
 * Workplace test needs.
 */
class ShaftRulesTest {

    private final Config cfg = Config.defaults();

    /**
     * 'i' the smithing table anchor, 'm' the {@code [Mine]} sign, 'o'/'u' the
     * {@code [Output]}/{@code [Supplies]} signs, 'E' a chest (shared
     * default). Built before any grid is constructed:
     * {@link GridSnapshot#layers(List)} validates every character against
     * the legend at construction time, so a custom character has to arrive
     * with the grid, not be added afterward — and {@link GridLegend#withSign}
     * only fills a character in when it is not already claimed
     * ({@code Map#putIfAbsent}), so 'i'/'m'/'o'/'u' were picked because
     * {@code GridLegend.DEFAULT} does not use them; the obvious 'M'/'X'/'Y'
     * are already mud bricks, cobblestone and oak planks.
     */
    private static final GridLegend LEGEND = GridLegend.DEFAULT
            .with('i', Block.workstation("minecraft:smithing_table", Block.SMITHING_TABLE))
            .with('v', Block.rail("minecraft:rail"))
            .withSign('m', "[Mine]", "iron")
            .withSign('o', "[Output]")
            .withSign('u', "[Supplies]");

    // A 5x3 room, door south at (4,65,5), a [Mine] sign on the street at
    // (4,65,6) exactly where Grids.HOUSE's own [House] sign sits, the
    // smithing table where the bed was.
    private static final List<String> BUILDING = List.of(
            ".........",
            ".#######.",
            ".#.....#.",
            ".#..i..#.",
            ".#.....#.",
            ".###D###.",
            "....m....",
            ".........");

    /**
     * Ground with gravel starting right outside the door, unlike
     * Grids.GROUND. The street row itself (z6, where the sign stands) is
     * gravel the full 9-wide street, exactly like Grids.HOUSE's own — but
     * every row the corridor adds beyond it is gravel at column 4 only, dirt
     * either side, so the shaft walk cannot spread sideways along a whole
     * street's width and the reachable count stays predictable: 9 (the
     * street) plus one per corridor row.
     */
    private static List<String> groundWithCorridor(int corridorRows) {
        List<String> rows = new java.util.ArrayList<>();
        rows.add(",,,,,,,,,"); // y64 z0
        for (int i = 0; i < 5; i++) {
            rows.add(",,,,,,,,,"); // z1..z5, under the building
        }
        rows.add("::::::::;"); // z6, the street row, full width like Grids.HOUSE
        for (int i = 0; i < corridorRows; i++) {
            rows.add(",,,,:,,,,"); // z7.., a single-column shaft south of the street
        }
        return rows;
    }

    /** The building's own plan, with the corridor's open floor continuing past it. */
    private static List<String> planWithCorridor(int corridorRows) {
        List<String> rows = new java.util.ArrayList<>(BUILDING);
        for (int i = 0; i < corridorRows; i++) {
            rows.add(".........");
        }
        return rows;
    }

    /**
     * Two layers, ground then plan, exactly {@link Grids#town}'s own shape:
     * {@link GridSnapshot#withRoof} reads the walls from the <em>last</em>
     * layer given it and adds the headroom and the cap itself. An earlier
     * version of this fixture passed its own third, all-air layer as that
     * last layer — no walls in it at all — and {@code withRoof} found no
     * interior to roof, which is what "Not enclosed" and "No road within 32
     * blocks" for a shape identical to {@code Grids.HOUSE} traced back to.
     */
    private static GridSnapshot mine(int corridorRows) {
        return GridSnapshot.layers(
                List.of(groundWithCorridor(corridorRows), planWithCorridor(corridorRows)), LEGEND)
                .withRoof('#')
                .withLight(15);
    }

    private ifybi.rules.world.Sign mineSign(GridSnapshot g) {
        for (ifybi.rules.world.Sign s : g.signs()) {
            if (s.is("[Mine]")) {
                return s;
            }
        }
        throw new IllegalStateException("no [Mine] sign in the fixture");
    }

    private MineCheck check(GridSnapshot g) {
        return ShaftRules.check(cfg, g, mineSign(g));
    }

    // ---- tunnelGradeFor / capacity: pure, no snapshot -----------------------

    @Test
    void tunnelGradeFollowsTheGradeTable() {
        assertEquals(0, ShaftRules.tunnelGradeFor(cfg, 59));
        assertEquals(1, ShaftRules.tunnelGradeFor(cfg, 60));
        assertEquals(1, ShaftRules.tunnelGradeFor(cfg, 119));
        assertEquals(2, ShaftRules.tunnelGradeFor(cfg, 120));
        assertEquals(2, ShaftRules.tunnelGradeFor(cfg, 199));
        assertEquals(3, ShaftRules.tunnelGradeFor(cfg, 200));
        assertEquals(3, ShaftRules.tunnelGradeFor(cfg, 319));
        assertEquals(4, ShaftRules.tunnelGradeFor(cfg, 320));
        assertEquals(4, ShaftRules.tunnelGradeFor(cfg, 499));
        assertEquals(5, ShaftRules.tunnelGradeFor(cfg, 500));
        assertEquals(5, ShaftRules.tunnelGradeFor(cfg, 10_000));
    }

    @Test
    void capacityFollowsTheMineCapacityTable() {
        assertEquals(0, ShaftRules.capacity(cfg, 0));
        assertEquals(1, ShaftRules.capacity(cfg, 1));
        assertEquals(2, ShaftRules.capacity(cfg, 2));
        assertEquals(3, ShaftRules.capacity(cfg, 3));
        assertEquals(4, ShaftRules.capacity(cfg, 4));
        assertEquals(5, ShaftRules.capacity(cfg, 5));
    }

    // ---- no signed door -------------------------------------------------------

    @Test
    void noSignedDoorFails() {
        GridSnapshot g = GridSnapshot.grid(",,,,,").withLight(15);
        MineCheck c = ShaftRules.checkFromDoor(cfg, g, new Pos(0, 64, 0), new Pos(0, 64, 0));
        // No enclosure at all reads the same as HouseRules does: no door, no building.
        assertFalse(c.pass());
    }

    // ---- the building, with no shaft beyond the door ---------------------------

    @Test
    void aPassingBuildingWithNoChestsFaultsOnBothChests() {
        GridSnapshot g = mine(0);
        MineCheck c = check(g);
        assertFalse(c.pass());
        assertTrue(c.buildingGrade() > 0, c.faults().toString());
        assertTrue(c.faults().contains(Faults.NO_OUTPUT_CHEST), c.faults().toString());
        assertTrue(c.faults().contains(Faults.NO_SUPPLIES_CHEST), c.faults().toString());
        assertNull(c.outputChest());
        assertNull(c.suppliesChest());
    }

    // ---- the two chests ---------------------------------------------------------

    @Test
    void outputAndSuppliesChestsWithinFourBlocksAreFound() {
        // Chests east and west of the mine sign at (4,65,6): output at
        // (6,65,6), supplies at (2,65,6), each with its own sign one column
        // further out (so GridSnapshot.attachment resolves to the chest
        // beside it).
        GridSnapshot g = mine(0)
                .with(6, 65, 6, 'E')
                .with(7, 65, 6, 'o')
                .with(2, 65, 6, 'E')
                .with(1, 65, 6, 'u');
        MineCheck c = check(g);
        assertFalse(c.faults().contains(Faults.NO_OUTPUT_CHEST), c.faults().toString());
        assertFalse(c.faults().contains(Faults.NO_SUPPLIES_CHEST), c.faults().toString());
        assertEquals(new Pos(6, 65, 6), c.outputChest());
        assertEquals(new Pos(2, 65, 6), c.suppliesChest());
    }

    @Test
    void aSignedChestFartherThanFourBlocksStillFaults() {
        // A short corridor to have room for distance: chest+sign at
        // (8,65,9), Manhattan 4 + 3 = 7 from the mine sign at (4,65,6).
        GridSnapshot g = mine(3).with(8, 65, 9, 'E').with(8, 65, 8, 'o');
        MineCheck c = check(g);
        assertTrue(c.faults().contains(Faults.NO_OUTPUT_CHEST), c.faults().toString());
        assertNull(c.outputChest());
    }

    @Test
    void aChestWithNoSignedTagStillFaults() {
        GridSnapshot g = mine(0).with(5, 65, 6, 'E');
        MineCheck c = check(g);
        assertTrue(c.faults().contains(Faults.NO_OUTPUT_CHEST), c.faults().toString());
    }

    // ---- the shaft ------------------------------------------------------------

    @Test
    void aShortShaftIsWalkableButTooShortForAGrade() {
        int corridor = 10;
        GridSnapshot g = mine(corridor);
        MineCheck c = check(g);
        assertTrue(c.tunnelBlocks() > 0, "expected a walkable shaft, faults: " + c.faults());
        assertEquals(0, c.tunnelGrade());
        boolean hasTooShort = c.faults().stream().anyMatch(f -> f.startsWith("Tunnel too short"));
        assertTrue(hasTooShort, c.faults().toString());
        // 9 for the full-width street row the door opens onto (like
        // Grids.HOUSE's own), plus one per single-column corridor row south
        // of it.
        assertEquals(9 + corridor, c.tunnelBlocks());
        assertEquals(65, c.depthLine());
    }

    @Test
    void noRoadAtAllBeyondTheDoorIsNotWalkable() {
        // Ground with no gravel anywhere past the building, unlike mine(0)'s own.
        List<String> ground = new java.util.ArrayList<>();
        for (int i = 0; i < 8; i++) {
            ground.add(",,,,,,,,,");
        }
        GridSnapshot g = GridSnapshot.layers(List.of(ground, BUILDING), LEGEND)
                .withRoof('#')
                .withLight(15);
        MineCheck c = check(g);
        assertFalse(c.pass());
        assertTrue(c.faults().stream().anyMatch(f -> f.startsWith("Shaft not walkable")),
                c.faults().toString());
    }

    @Test
    void aDarkSegmentOfTheShaftFaultsAtThatPosition() {
        int corridor = 5;
        GridSnapshot g = mine(corridor)
                // A ceiling over the far end of the corridor, the full 3-wide
                // span the light override below also covers, blocking the
                // sky on every column WorkplaceRules.lit's own neighbour
                // fallback would otherwise check — a ceiling over the
                // 1-column shaft alone left x=3 and x=5 sky-visible, which
                // is a lit neighbour of every position at x=4 and defeated
                // the darkness entirely the first time this fixture was
                // built. Then that whole covered span lit below minLight
                // (8): the "first dark one only" reading WorkplaceRules.lit
                // already uses.
                .with(3, 67, 9, '#').with(4, 67, 9, '#').with(5, 67, 9, '#')
                .with(3, 67, 10, '#').with(4, 67, 10, '#').with(5, 67, 10, '#')
                .with(3, 67, 11, '#').with(4, 67, 11, '#').with(5, 67, 11, '#')
                .withLight(4, new Box(3, 65, 9, 5, 66, 11));
        MineCheck c = check(g);
        assertFalse(c.pass());
        assertTrue(c.faults().stream().anyMatch(f -> f.startsWith("Dark at")), c.faults().toString());
    }

    // ---- the rail bonus ---------------------------------------------------

    @Test
    void railsOnHalfTheCorridorAddAGrade() {
        // 9 (the street) + 51 (the corridor) = 60 tunnel blocks: base Grade 1.
        int corridor = 51;
        // Chests inside the building's own interior (row z4, one south of the
        // anchor), not on the street: a chest on the street row would be a solid
        // block breaking the very street segment the corridor extends from.
        GridSnapshot base = mine(corridor)
                .with(2, 65, 4, 'E').with(3, 65, 4, 'o')
                .with(5, 65, 4, 'E').with(6, 65, 4, 'u');
        MineCheck plain = check(base);
        assertEquals(1, plain.tunnelGrade());
        assertEquals(0, plain.faults().size(), plain.faults().toString());

        // Rails the length of the whole corridor: comfortably at least half of
        // the shaft's 60 walked blocks.
        GridSnapshot railed = base;
        for (int i = 0; i < corridor; i++) {
            railed = railed.with(4, 65, 7 + i, 'v');
        }
        MineCheck withRails = check(railed);
        assertEquals(2, withRails.tunnelGrade(), "half the corridor on rails earns +1");
        assertEquals(Math.min(plain.buildingGrade(), 2), withRails.grade());
    }

    @Test
    void theRailBonusIsCappedAtFive() {
        // 500+ tunnel blocks is base Grade 5 already; rails cannot push it past 5.
        int corridor = 500;
        GridSnapshot base = mine(corridor);
        GridSnapshot railed = base;
        for (int i = 0; i < corridor; i++) {
            railed = railed.with(4, 65, 7 + i, 'v');
        }
        MineCheck withRails = check(railed);
        assertEquals(5, withRails.tunnelGrade());
    }

    // ---- the depth line ---------------------------------------------------

    /**
     * "The depth line is the y of the shaft's lowest road block" (13, "The
     * shaft is a road") — a real, grid-built descending shaft, not the flat
     * corridors every other test in this file uses, so this actually
     * exercises the fault the M3 world notes found: an ascending sort put
     * the shaft's <em>shallowest</em> point (the door's own level) last,
     * not its deepest. Ten one-block drops (each free per {@link Walks}),
     * one column over south of the street each time, spiralling nowhere —
     * a straight line is enough since only the y matters here.
     */
    @Test
    void theDepthLineIsTheShaftsLowestBlock() {
        int levels = 10;
        int width = 9;
        int depth = 8 + levels; // BUILDING's own 8 rows (z0..z7), plus one row per level

        List<List<String>> layers = new java.util.ArrayList<>();
        // Layer index i (y = 64+i), i = 0..levels: the ground beneath the
        // building at i == levels (y74, one below the door's own y75), and
        // every other index carries only that level's own floor block —
        // the corridor's k-th step (k = levels - i) sits one column further
        // south each level down, gravel at z = 7 + levels - i so the walk
        // position directly above it reads as a road block.
        for (int i = 0; i <= levels; i++) {
            List<String> rows = new java.util.ArrayList<>();
            if (i == levels) {
                rows.addAll(groundWithCorridor(0)); // z0..z6: room + street
            }
            while (rows.size() < depth) {
                rows.add(".".repeat(width));
            }
            int gravelZ = 7 + levels - i;
            String row = rows.get(gravelZ);
            rows.set(gravelZ, row.substring(0, 4) + ":" + row.substring(5));
            layers.add(rows);
        }
        // Layer index levels+1 (y = 64+levels+1): the building itself, door
        // opening onto the street at y = 64+levels+1, one open row (z7)
        // continuing the descent's first step.
        layers.add(planWithCorridor(levels));

        GridSnapshot g = GridSnapshot.layers(layers, LEGEND).withRoof('#').withLight(15);
        MineCheck c = check(g);
        assertTrue(c.tunnelBlocks() > 0, c.faults().toString());
        int doorY = 64 + levels + 1;
        // Ten free one-block drops (Walks: "a drop of one block is a step
        // down and costs nothing") later, the shaft's lowest road block is
        // ten levels under the door, not at the door's own y — the exact
        // distinction the buggy ascending sort erased.
        assertEquals(doorY - levels, c.depthLine());
    }

    @Test
    void railsOnFewerThanHalfTheCorridorAddNothing() {
        int corridor = 51;
        GridSnapshot base = mine(corridor);
        GridSnapshot mostlyBare = base;
        // Rails on well under half: 10 of the 60 walked blocks.
        for (int i = 0; i < 10; i++) {
            mostlyBare = mostlyBare.with(4, 65, 7 + i, 'v');
        }
        MineCheck c = check(mostlyBare);
        assertEquals(1, c.tunnelGrade(), "rails on fewer than half the corridor earn no bonus");
    }
}
