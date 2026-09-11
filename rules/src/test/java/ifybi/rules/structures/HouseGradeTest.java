package ifybi.rules.structures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.world.GridSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The five Grade criteria of docs/mechanics/03-structures.md, "Grade", each at
 * its boundary, and the second floor Grade 5 also requires.
 */
class HouseGradeTest {

    private final Config cfg = Config.defaults();

    /** Twelve wide, road along the far side. */
    static final List<String> GROUND12 = List.of(
            ",,,,,,,,,,,,", ",,,,,,,,,,,,", ",,,,,,,,,,,,", ",,,,,,,,,,,,",
            ",,,,,,,,,,,,", ",,,,,,,,,,,,", ",,,,,,,,,,,,", ",,,,,,,,,,,,",
            "::::::::::::");

    /** An eight by four room with two beds: thirty floor blocks exactly. */
    static final List<String> THIRTY = List.of(
            "............",
            ".##########.",
            ".#BB......#.",
            ".#........#.",
            ".#........#.",
            ".#........#.",
            ".####D#####.",
            ".....S......",
            "............");

    static final List<String> GROUND14 = List.of(
            ",,,,,,,,,,,,,,", ",,,,,,,,,,,,,,", ",,,,,,,,,,,,,,", ",,,,,,,,,,,,,,",
            ",,,,,,,,,,,,,,", ",,,,,,,,,,,,,,", ",,,,,,,,,,,,,,", ",,,,,,,,,,,,,,",
            "::::::::::::::");

    /** Ten by four, walls in four materials, ready to earn every criterion. */
    static final List<String> MANOR = List.of(
            "..............",
            ".NNNNNNNNNNNN.",
            ".Y..........Q.",
            ".Y..........Q.",
            ".Y..........Q.",
            ".Y..........Q.",
            ".MMMMMDMMMMMM.",
            "......S.......",
            "..............");

    private HouseCheck check(GridSnapshot g) {
        return HouseRules.check(cfg, g, Grids.sign(g));
    }

    // ---- Floor of 30 -------------------------------------------------------

    @Test
    void thirtyFloorBlocksEarnsTheFloorCriterionAndTwentyNineDoesNot() {
        HouseCheck thirty = check(Grids.town(GROUND12, THIRTY));
        assertEquals(30, thirty.floorBlocks());
        assertTrue(thirty.has(GradeCriterion.FLOOR));

        HouseCheck under = check(Grids.town(GROUND12, Grids.replace(THIRTY, 2, 4, 'B')));
        assertEquals(29, under.floorBlocks());
        assertFalse(under.has(GradeCriterion.FLOOR));
    }

    // ---- Window ------------------------------------------------------------

    @Test
    void aWindowNeedsATransparentBlockAtEyeHeightOntoTheOutdoors() {
        GridSnapshot plain = Grids.town(GROUND12, THIRTY);
        assertFalse(check(plain).has(GradeCriterion.WINDOW));

        GridSnapshot glazed = Grids.town(GROUND12, THIRTY).with(1, 66, 3, 'O');
        assertTrue(check(glazed).has(GradeCriterion.WINDOW));
    }

    @Test
    void glassBelowEyeHeightIsNotAWindow() {
        GridSnapshot low = Grids.town(GROUND12, THIRTY).with(1, 65, 3, 'O');
        assertFalse(check(low).has(GradeCriterion.WINDOW));
    }

    // ---- Three furnishings -------------------------------------------------

    @Test
    void threeDistinctFurnishingsEarnTheCriterionAndTwoDoNot() {
        GridSnapshot two = Grids.town(GROUND12, THIRTY)
                .with(4, 65, 3, 'C').with(5, 65, 3, 'U');
        assertFalse(check(two).has(GradeCriterion.FURNISHINGS));

        GridSnapshot three = two.with(6, 65, 3, 'E');
        assertTrue(check(three).has(GradeCriterion.FURNISHINGS));
    }

    @Test
    void twoOfTheSameFurnishingAreOneKind() {
        GridSnapshot g = Grids.town(GROUND12, THIRTY)
                .with(4, 65, 3, 'C').with(5, 65, 3, 'C').with(6, 65, 3, 'C');
        assertFalse(check(g).has(GradeCriterion.FURNISHINGS));
    }

    // ---- Two rooms ---------------------------------------------------------

    @Test
    void aGapOfTwoStillDividesTwoRoomsAndAGapOfThreeDoesNot() {
        assertTrue(check(partitioned(2)).has(GradeCriterion.ROOMS),
                "a two-block gap divides");
        assertFalse(check(partitioned(3)).has(GradeCriterion.ROOMS),
                "a three-block gap is one room");
        assertFalse(check(Grids.town(GROUND12, THIRTY)).has(GradeCriterion.ROOMS));
    }

    /** The eight by four room with a wall across it and a gap of {@code width}. */
    private GridSnapshot partitioned(int width) {
        GridSnapshot g = Grids.town(GROUND12, THIRTY);
        for (int z = 2; z <= 5; z++) {
            if (z - 2 < width) {
                continue;
            }
            g = g.with(6, 65, z, '#').with(6, 66, z, '#');
        }
        return g;
    }

    // ---- Exterior variety --------------------------------------------------

    @Test
    void oneMaterialIsNotExteriorVariety() {
        assertFalse(check(Grids.town(GROUND12, THIRTY)).has(GradeCriterion.EXTERIOR));
    }

    @Test
    void fourMaterialsUnderSixtyPercentEarnTheCriterion() {
        assertTrue(check(manor()).has(GradeCriterion.EXTERIOR));
    }

    /** The manor with four wall materials but one of them on most of the wall. */
    static final List<String> MOSTLY_ONE = List.of(
            "..............",
            ".NNNNNNNNNNNN.",
            ".Y..........Q.",
            ".N..........N.",
            ".N..........N.",
            ".N..........N.",
            ".NNNNNDNNNNMM.",
            "......S.......",
            "..............");

    @Test
    void oneMaterialOverSixtyPercentLosesTheCriterion() {
        // Four materials on the walls, but one of them past the 60% line; the
        // roof is not counted, so roofing it in something else does not help.
        GridSnapshot box = Grids.town(GROUND14, MOSTLY_ONE, 'X');
        assertFalse(check(box.with(2, 65, 2, 'B')).has(GradeCriterion.EXTERIOR));
    }

    @Test
    void aPlainRoofOverVariedWallsStillEarnsTheCriterion() {
        // Only walls count for variety (03, exterior walls): roofing the manor in
        // a single block must not lose it.
        GridSnapshot roofed = manor().withRoof('N');
        assertTrue(check(roofed).has(GradeCriterion.EXTERIOR));
    }

    // ---- Grade 5 and the second floor --------------------------------------

    /** All five criteria on one level. */
    private GridSnapshot manor() {
        return Grids.town(GROUND14, MANOR, 'X')
                .with(1, 66, 3, 'O')
                .with(10, 65, 2, 'B').with(11, 65, 2, 'B')
                .with(3, 65, 3, 'C').with(4, 65, 3, 'U').with(5, 65, 3, 'E')
                .with(7, 65, 2, '#').with(7, 66, 2, '#')
                .with(7, 65, 4, '#').with(7, 66, 4, '#')
                .with(7, 65, 5, '#').with(7, 66, 5, '#');
    }

    @Test
    void allFiveOnOneLevelIsGradeFourWithANote() {
        HouseCheck c = check(manor());
        assertEquals(List.of(), c.faults());
        assertEquals(5, c.criteria().size(), c.criteria().toString());
        assertFalse(c.secondFloor());
        assertEquals(4, c.grade());
        assertEquals(List.of("Grade 5 needs a second floor"), c.notes());
    }

    @Test
    void aSecondFloorMakesItGradeFive() {
        HouseCheck c = HouseRules.check(cfg, twoStorey(), Grids.sign(twoStorey()));
        assertEquals(List.of(), c.faults());
        assertEquals(5, c.criteria().size(), c.criteria().toString());
        assertTrue(c.secondFloor());
        assertEquals(5, c.grade());
        assertEquals(List.of(), c.notes());
    }

    @Test
    void oneLevelIsNotASecondFloor() {
        assertFalse(check(manor()).secondFloor());
    }

    /** The manor with a deck, a ladder, and the same rooms again above it. */
    private GridSnapshot twoStorey() {
        List<String> walls = List.of(
                "..............",
                ".NNNNNNNNNNNN.",
                ".Y..........Q.",
                ".Y..........Q.",
                ".Y..........Q.",
                ".Y..........Q.",
                ".MMMMMMMMMMMM.",
                "..............",
                "..............");
        List<String> deck = List.of(
                "..............",
                ".NNNNNNNNNNNN.",
                ".YYYYYYYYYYYQ.",
                ".YYYYYYYYYYYQ.",
                ".YYYYYYYYYYYQ.",
                ".YYYYYYYYYYHQ.",
                ".MMMMMMMMMMMM.",
                "..............",
                "..............");
        return Grids.storeys(GROUND14, List.of(MANOR, walls, deck, walls, walls))
                .with(1, 66, 3, 'O')
                .with(11, 65, 5, 'H').with(11, 66, 5, 'H').with(11, 67, 5, 'H')
                .with(10, 65, 2, 'B').with(11, 65, 2, 'B')
                .with(3, 65, 3, 'C').with(4, 65, 3, 'U').with(5, 65, 3, 'E')
                .with(7, 65, 2, '#').with(7, 66, 2, '#')
                .with(7, 65, 4, '#').with(7, 66, 4, '#')
                .with(7, 65, 5, '#').with(7, 66, 5, '#');
    }
}
