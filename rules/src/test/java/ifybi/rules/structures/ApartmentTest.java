package ifybi.rules.structures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.world.GridSnapshot;
import ifybi.rules.world.Pos;
import ifybi.rules.world.Sign;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The apartment cases of the PRD (docs/03-prd.md US-2.4) and
 * docs/mechanics/03-structures.md, "Doors": a unit with its own signed entry door
 * off a lit hallway is certified as a House; an unsigned second door onto the
 * hallway fails with the shared-space fault; and a unit with no wall facing
 * outdoors cannot earn the window, as a real one could not.
 */
class ApartmentTest {

    private final Config cfg = Config.defaults();

    private static final List<String> GROUND = List.of(
            "..................".replace('.', ','), "..................".replace('.', ','),
            "..................".replace('.', ','), "..................".replace('.', ','),
            "..................".replace('.', ','), "..................".replace('.', ','),
            "..................".replace('.', ','), "..................".replace('.', ','),
            "..................".replace('.', ','), "..................".replace('.', ','),
            "..................".replace('.', ','), "..................".replace('.', ':'));

    /** Three units off one hallway, one front door onto the street. */
    private static final List<String> BLOCK = List.of(
            "..................",
            ".################.",
            ".#B...#B...#B...#.",
            ".#....#....#....#.",
            ".#....#....#....#.",
            ".#....#....#....#.",
            ".#....#....#....#.",
            ".##D###D#####D###.",
            ".#.S...S.....S..#.",
            ".#######D########.",
            "..................",
            "..................");

    private GridSnapshot block() {
        return Grids.town(GROUND, BLOCK);
    }

    private HouseCheck unit(GridSnapshot g, int index) {
        List<Sign> signs = Grids.signs(g);
        return HouseRules.check(cfg, g, signs.get(index));
    }

    @Test
    void aUnitOffALitHallwayPasses() {
        HouseCheck a = unit(block(), 0);
        assertEquals(List.of(), a.faults());
        assertTrue(a.pass());
        assertEquals(1, a.grade());
        assertEquals(1, a.capacity());
        assertEquals(19, a.floorBlocks());
    }

    @Test
    void everyUnitInTheBlockPasses() {
        GridSnapshot g = block();
        assertEquals(3, Grids.signs(g).size());
        for (int i = 0; i < 3; i++) {
            assertTrue(unit(g, i).pass(), "unit " + i + ": " + unit(g, i).faults());
        }
    }

    @Test
    void anUnsignedSecondDoorOntoTheHallwayIsSharedSpace() {
        // A back door from the first unit onto the hallway, with no sign on it.
        GridSnapshot g = block().with(5, 65, 7, 'D').with(5, 66, 7, 'D');
        HouseCheck a = unit(g, 0);
        assertFalse(a.pass());
        assertTrue(a.faults().contains(
                        "Opens onto shared space at 7, 65, 7; sign every door of the unit"),
                a.faults().toString());
    }

    @Test
    void signingTheSecondDoorJoinsItToTheSamePlot() {
        // The same back door, with its own sign: two entry doors, one enclosure.
        GridSnapshot g = block().with(5, 65, 7, 'D').with(5, 66, 7, 'D').with(5, 65, 8, 'S');
        HouseCheck a = unit(g, 0);
        assertTrue(a.pass(), a.faults().toString());
        assertEquals(2, a.entryDoors().size());
    }

    @Test
    void aDarkHallwayFailsTheUnitBehindIt() {
        GridSnapshot g = block().withLight(4,
                new ifybi.rules.world.Box(2, 65, 8, 15, 66, 8));
        HouseCheck a = unit(g, 0);
        assertFalse(a.pass());
        assertTrue(a.faults().contains("Dark hallway at 3, 65, 8"), a.faults().toString());
    }

    @Test
    void glassOntoTheHallwayIsNotAWindowAndGlassOntoTheStreetIs() {
        // The middle unit's only glass looks into its neighbour: no window.
        HouseCheck inner = unit(block().with(6, 66, 3, 'O'), 1);
        assertTrue(inner.pass(), inner.faults().toString());
        assertFalse(inner.has(GradeCriterion.WINDOW));

        // The end unit's glass looks at the street.
        HouseCheck outer = unit(block().with(1, 66, 3, 'O'), 0);
        assertTrue(outer.pass(), outer.faults().toString());
        assertTrue(outer.has(GradeCriterion.WINDOW));
    }

    // ---- which signs are one Plot (02, "Plots and signs") ------------------

    @Test
    void twoSignedDoorsOnOneUnitAreOnePlotAndTwoUnitsAreTwo() {
        // 02: "a second [House] sign on another door of the same enclosure joins
        // that Plot". M1a grouped by the same door, which two doors never are.
        GridSnapshot g = block().with(5, 65, 7, 'D').with(5, 66, 7, 'D').with(5, 65, 8, 'S');
        List<Sign> signs = Grids.signs(g);
        assertEquals(4, signs.size());
        HouseRules.Enclosures plots = HouseRules.group(cfg, g, signs);
        assertEquals(3, plots.count(), "three units, four signs");
        assertTrue(plots.same(0, 1), "both of the first unit's doors are one Plot");
        assertFalse(plots.same(1, 2), "the unit next door is another Plot");
        assertFalse(plots.same(2, 3));
    }

    @Test
    void everyUnitOfTheBlockIsItsOwnPlot() {
        GridSnapshot g = block();
        HouseRules.Enclosures plots = HouseRules.group(cfg, g, Grids.signs(g));
        assertEquals(3, plots.count());
        assertFalse(plots.same(0, 1));
        assertFalse(plots.same(1, 2));
    }

    @Test
    void anEnclosureIsTheInteriorBehindTheSignsDoor() {
        GridSnapshot g = block();
        Set<Pos> first = HouseRules.enclosureOf(cfg, g, Grids.signs(g).get(0));
        Set<Pos> second = HouseRules.enclosureOf(cfg, g, Grids.signs(g).get(1));
        assertFalse(first.isEmpty());
        assertTrue(java.util.Collections.disjoint(first, second),
                "two units never share an enclosure");
        assertTrue(first.contains(new Pos(2, 65, 3)), first.toString());
    }

    @Test
    void aHouseWithTwoStreetDoorsIsOnePlot() {
        // Two signed doors onto the same room: one Plot, and no shared-space fault
        // (03, "Detection": a street door's far side is the outdoors).
        GridSnapshot g = Grids.town(List.of(
                ".........",
                ".#######.",
                ".#.....#.",
                ".#..B..#.",
                ".#.....#.",
                ".##D#D##.",
                "...S.S...",
                "........."));
        List<Sign> signs = Grids.signs(g);
        assertEquals(2, signs.size());
        HouseRules.Enclosures plots = HouseRules.group(cfg, g, signs);
        assertEquals(1, plots.count());
        assertTrue(plots.same(0, 1));
        assertTrue(HouseRules.check(cfg, g, signs.get(0)).pass(),
                HouseRules.check(cfg, g, signs.get(0)).faults().toString());
    }

    @Test
    void theFrontDoorOntoTheStreetIsAnOutdoorDoorAndBoundsTheHallway() {
        GridSnapshot g = block();
        assertTrue(Doors.outdoor(g, new ifybi.rules.world.Pos(8, 65, 9)));
        assertFalse(Doors.outdoor(g, new ifybi.rules.world.Pos(3, 65, 7)));
    }

    // ---- M2: two Houses on one open street (docs/m2/ui-notes.md, "A blocking
    // defect found") ----------------------------------------------------------

    /**
     * Two identical 7x7 Houses, four columns of open street apart, on one
     * street, the whole plate ringed by a fenced Border. {@code withRoof()}
     * roofs each House's own small interior — the only columns its flood fill
     * finds enclosed, since the grid's true edge stays open ground, letting the
     * street correctly read as reachable from outside before the fence is added
     * around the *outside* of that margin.
     *
     * <p>Before the fix, {@code Apartments.joins}/{@code HouseRules.enclosureOf}
     * could hand back the open street itself for the second door — a fill that
     * is also {@code bounded} once neighbouring entry doors wall it in, and
     * which used to beat the House's own tiny bed-side interior in {@code
     * HouseRules.pick}'s size tie-break — so the second House silently joined
     * the first's Plot. Comparing the two doors' enclosures for equality, and
     * never handing back a fill that started outdoors, keeps them separate.
     */
    private static GridSnapshot twoHousesOnOneStreet() {
        // Ground at y 64 (gravel under the shared street, dirt elsewhere), the
        // walls, doors, beds and signs at y 65 — the same two-layer shape every
        // other Layer 1 town in this file uses.
        List<String> ground = List.of(
                ",,,,,,,,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,,,,,,,",
                "::::::::::::::::::::",
                ",,,,,,,,,,,,,,,,,,,,");
        List<String> plan = List.of(
                "....................",
                ".#######....#######.",
                ".#.....#....#.....#.",
                ".#..B..#....#..B..#.",
                ".#.....#....#.....#.",
                ".###D###....###D###.",
                "....S..........S....",
                "....................");
        GridSnapshot g = GridSnapshot.layers(List.of(ground, plan)).withRoof().withLight(12);
        // The Border fence, added after roofing so it never confuses
        // withRoof()'s own "what does the top layer enclose" flood fill: a
        // fence around a street that the flood fill was never asked about
        // roofing is not a room, whatever HouseRules.pick used to think.
        int maxX = plan.get(0).length() - 1;
        int maxZ = plan.size() - 1;
        for (int x = 0; x <= maxX; x++) {
            g = g.with(x, 65, 0, 'F').with(x, 65, maxZ, 'F');
        }
        for (int z = 0; z <= maxZ; z++) {
            g = g.with(0, 65, z, 'F').with(maxX, 65, z, 'F');
        }
        return g;
    }

    @Test
    void twoHousesOnOneStreetAreTwoPlots() {
        GridSnapshot g = twoHousesOnOneStreet();
        List<Sign> signs = Grids.signs(g);
        assertEquals(2, signs.size());

        HouseCheck first = HouseRules.check(cfg, g, signs.get(0));
        HouseCheck second = HouseRules.check(cfg, g, signs.get(1));
        assertTrue(first.pass(), first.faults().toString());
        assertTrue(second.pass(), second.faults().toString());

        HouseRules.Enclosures plots = HouseRules.group(cfg, g, signs);
        assertEquals(2, plots.count(), "two separate Houses, not one apartment");
        assertFalse(plots.same(0, 1));

        Set<Pos> mine = HouseRules.enclosureOf(cfg, g, signs.get(0));
        Set<Pos> theirs = HouseRules.enclosureOf(cfg, g, signs.get(1));
        assertFalse(mine.isEmpty());
        assertFalse(theirs.isEmpty());
        assertTrue(java.util.Collections.disjoint(mine, theirs),
                "each House's own bed-side interior, never the street between them");
    }

    @Test
    void twoHousesTouchingAreStillTwoPlots() {
        // The zero-column-gap end of the range ui-notes measured: the two walls
        // meet, no street left between them at all.
        List<String> ground = List.of(
                ",,,,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,,,",
                "::::::::::::::::",
                ",,,,,,,,,,,,,,,,");
        List<String> plan = List.of(
                "................",
                ".##############.",
                ".#.....##.....#.",
                ".#..B..##..B..#.",
                ".#.....##.....#.",
                ".###D######D###.",
                "....S......S....",
                "................");
        GridSnapshot g = GridSnapshot.layers(List.of(ground, plan)).withRoof().withLight(12);
        List<Sign> signs = Grids.signs(g);
        assertEquals(2, signs.size());
        HouseRules.Enclosures plots = HouseRules.group(cfg, g, signs);
        assertEquals(2, plots.count());
        assertFalse(plots.same(0, 1));
    }
}
