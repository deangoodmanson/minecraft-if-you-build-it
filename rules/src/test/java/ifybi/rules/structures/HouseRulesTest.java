package ifybi.rules.structures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.world.Box;
import ifybi.rules.world.GridSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * One test per row of the pass table in docs/mechanics/03-structures.md: the pass
 * case, and the fail case with the exact fault text and position.
 */
class HouseRulesTest {

    private final Config cfg = Config.defaults();

    private HouseCheck check(GridSnapshot g) {
        return HouseRules.check(cfg, g, Grids.sign(g));
    }

    private HouseCheck check(List<String> plan) {
        return check(Grids.town(plan));
    }

    // ---- the pass case -----------------------------------------------------

    @Test
    void thePlainHousePasses() {
        HouseCheck c = check(Grids.HOUSE);
        assertEquals(List.of(), c.faults());
        assertTrue(c.pass());
        assertEquals(1, c.grade());
        assertEquals(1, c.capacity());
        assertEquals(14, c.floorBlocks());
        assertEquals(1, c.entryDoors().size());
        assertTrue(c.reachedARoad());
    }

    // ---- Enclosed ----------------------------------------------------------

    @Test
    void aHoleInTheWallIsNotEnclosed() {
        HouseCheck c = check(Grids.town(Grids.HOUSE).with(1, 65, 3, '.'));
        assertFalse(c.pass());
        assertTrue(c.faults().contains("Not enclosed: opening at 0, 65, 3"), c.faults().toString());
    }

    /** The plain house with its roof carried {@code deep} blocks out over the front step. */
    private static GridSnapshot frontEave(int deep) {
        GridSnapshot g = Grids.town(Grids.HOUSE);
        for (int x = 1; x <= 7; x++) {
            for (int d = 1; d <= deep; d++) {
                g = g.with(x, 67, 5 + d, '#');
            }
        }
        return g;
    }

    @Test
    void aHouseWithAnEaveOverItsDoorPasses() {
        assertEquals(List.of(), check(frontEave(1)).faults());
    }

    @Test
    void aHoleInTheRoofIsNamedWhereItIsEvenUnderAnEave() {
        // The eave covers the doorstep, so both sides of the door start in the
        // shade; the street used to win and the report named the doorstep.
        for (int deep = 0; deep <= 2; deep++) {
            HouseCheck c = check(frontEave(deep).with(2, 67, 2, '.'));
            assertEquals(List.of("Not enclosed: opening at 2, 65, 2"), c.faults(), deep + " deep");
        }
    }

    @Test
    void aHoleInTheRoofDoesNotLoseTheRoad() {
        // A wide-open roof lets the fill run down the street the door opens onto.
        GridSnapshot g = Grids.town(Grids.HOUSE);
        for (int x = 2; x <= 6; x++) {
            g = g.with(x, 67, 2, '.');
        }
        assertEquals(List.of("Not enclosed: opening at 5, 65, 2"), check(g).faults());
    }

    @Test
    void aHoleJustInsideTheDoorIsStillTheHouses() {
        // Straight in from the door the sky shows as soon as it does straight out.
        HouseCheck c = check(frontEave(1).with(4, 67, 4, '.'));
        assertEquals(List.of("Not enclosed: opening at 4, 65, 4"), c.faults());
    }

    @Test
    void aHouseWithAHoleAndNoBedSaysBoth() {
        HouseCheck c = check(frontEave(1).with(2, 67, 2, '.').with(4, 65, 3, '.'));
        assertEquals(List.of("Not enclosed: opening at 2, 65, 2", "No bed"), c.faults());
    }

    @Test
    void aRoofOfLeavesLetsTheFloorSeeTheSky() {
        HouseCheck c = check(Grids.town(Grids.HOUSE).with(3, 67, 3, '^'));
        assertFalse(c.pass());
        assertTrue(c.faults().contains("Sky visible at 3, 65, 3"), c.faults().toString());
    }

    // ---- Door --------------------------------------------------------------

    @Test
    void aHouseWithNoDoorHasNoSignedDoor() {
        HouseCheck c = check(Grids.town(Grids.HOUSE).withoutDoor());
        assertFalse(c.pass());
        assertEquals(List.of("No signed door"), c.faults());
    }

    // ---- Reachable ---------------------------------------------------------

    @Test
    void aHouseWithNoRoadNearbyIsNotReachable() {
        HouseCheck c = check(Grids.town(Grids.BARE, Grids.HOUSE));
        assertFalse(c.pass());
        assertTrue(c.faults().contains("No road within 32 blocks of the door"),
                c.faults().toString());
    }

    @Test
    void aDarkRouteToTheRoadIsADarkHallway() {
        GridSnapshot g = Grids.town(Grids.HOUSE).withLight(4, new Box(0, 65, 6, 8, 66, 7));
        HouseCheck c = check(g);
        assertFalse(c.pass());
        assertTrue(c.faults().contains("Dark hallway at 4, 65, 6"), c.faults().toString());
    }

    @Test
    void aFullBlockStepToTheRoadIsAJumpAndASlabIsNot() {
        // The road runs one block above the doorstep. A full block is a jump.
        List<String> ground = List.of(
                ",,,,,,,,,", ",,,,,,,,,", ",,,,,,,,,", ",,,,,,,,,", ",,,,,,,,,",
                ",,,,,,,,,", ",,,,,,,,,", ",,,,,,,,,", ",,,,,,,,,");
        List<String> stepPlan = List.of(
                ".........",
                ".#######.",
                ".#.....#.",
                ".#..B..#.",
                ".#.....#.",
                ".###D###.",
                "....S....",
                "....Y....",
                "....:....");
        HouseCheck jump = HouseRules.check(cfg, Grids.town(ground, stepPlan),
                Grids.sign(Grids.town(ground, stepPlan)));
        assertTrue(jump.faults().contains("No road within 32 blocks of the door"),
                jump.faults().toString());

        List<String> slabPlan = Grids.replace(stepPlan, 7, 4, '+');
        HouseCheck slab = HouseRules.check(cfg, Grids.town(ground, slabPlan),
                Grids.sign(Grids.town(ground, slabPlan)));
        assertEquals(List.of(), slab.faults());
        assertTrue(slab.pass());
    }

    // ---- Bed ---------------------------------------------------------------

    @Test
    void aHouseWithNoBedFails() {
        HouseCheck c = check(Grids.replace(Grids.HOUSE, 3, 4, '.'));
        assertFalse(c.pass());
        assertTrue(c.faults().contains("No bed"), c.faults().toString());
    }

    @Test
    void aBedOnBothSidesOfTheDoorNamesTheDoor() {
        HouseCheck c = HouseRules.check(cfg, bothSides(), Grids.sign(bothSides()));
        assertFalse(c.pass());
        assertTrue(c.faults().contains("Bed on both sides of the door at 4, 65, 5"),
                c.faults().toString());
    }

    private ifybi.rules.world.GridSnapshot bothSides() {
        return Grids.town(Grids.BARE, List.of(
                ".........",
                ".#######.",
                ".#.....#.",
                ".#B....#.",
                ".#..S..#.",
                ".###D###.",
                ".#B....#.",
                ".#.....#.",
                ".#.....#.",
                ".#######."));
    }

    // ---- Floor -------------------------------------------------------------

    @Test
    void aHouseUnderTwelveFloorBlocksIsTooSmall() {
        HouseCheck c = check(List.of(
                ".........",
                ".#####...",
                ".#...#...",
                ".#B..#...",
                ".##D##...",
                "...S.....",
                ".........",
                "........."));
        assertFalse(c.pass());
        assertTrue(c.faults().contains("Too small: 12 floor blocks required"),
                c.faults().toString());
    }

    @Test
    void twelveFloorBlocksIsTheBoundary() {
        // Four by three, one taken by the bed, plus the cell the bed stands beside.
        HouseCheck small = check(List.of(
                ".........",
                ".######..",
                ".#....#..",
                ".#..B.#..",
                ".#....#..",
                ".###D#...",
                "....S....",
                "........."));
        assertEquals(11, small.floorBlocks());
        assertTrue(small.faults().contains("Too small: 12 floor blocks required"));

        HouseCheck big = check(List.of(
                ".........",
                ".#######.",
                ".#.....#.",
                ".#...B.#.",
                ".#.....#.",
                ".###D###.",
                "....S....",
                "........."));
        assertEquals(14, big.floorBlocks());
        assertFalse(big.faults().contains("Too small: 12 floor blocks required"));
    }

    // ---- Headroom ----------------------------------------------------------

    @Test
    void aCeilingOneBlockOverTheFloorIsTooLow() {
        HouseCheck c = check(Grids.town(Grids.HOUSE).with(3, 66, 3, '#'));
        assertFalse(c.pass());
        assertTrue(c.faults().contains("Headroom under 2 at 3, 65, 3"), c.faults().toString());
    }

    // ---- Light -------------------------------------------------------------

    @Test
    void aDarkFloorBlockIsNamed() {
        GridSnapshot g = Grids.town(Grids.HOUSE).withLight(4, new Box(2, 65, 2, 6, 66, 4));
        HouseCheck c = check(g);
        assertFalse(c.pass());
        assertTrue(c.faults().contains("Dark at 2, 65, 2"), c.faults().toString());
    }

    @Test
    void lightOfExactlyEightPasses() {
        GridSnapshot lit = Grids.town(Grids.HOUSE).withLight(8);
        assertTrue(check(lit).pass());
        GridSnapshot dim = Grids.town(Grids.HOUSE).withLight(7);
        assertFalse(check(dim).pass());
    }

    // ---- Capacity ----------------------------------------------------------

    @Test
    void capacityIsBedsCappedAtOnePerSixFloorBlocks() {
        // Fourteen floor blocks hold two beds however many are crammed in.
        HouseCheck two = check(List.of(
                ".........",
                ".#######.",
                ".#BB...#.",
                ".#BB...#.",
                ".#.....#.",
                ".#.....#.",
                ".###D###.",
                "....S....",
                "........."));
        assertTrue(two.pass(), two.faults().toString());
        assertEquals(2, two.capacity());
    }
}
