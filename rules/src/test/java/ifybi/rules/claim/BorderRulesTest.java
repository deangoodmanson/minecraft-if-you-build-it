package ifybi.rules.claim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.domain.Tier;
import ifybi.rules.world.Column;
import ifybi.rules.world.GridSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The Border cases of docs/mechanics/02-towns-and-plots.md: a fenced square with
 * a gate open and closed, a one-block gap, a missing corner, an L-shaped yard, a
 * moat, a cliff or pit sealed by a two-block step, a bridge over the
 * Border, two towns sharing a wall, ordinary one-block hills, and the too-large
 * refusal.
 */
class BorderRulesTest {

    private final Config cfg = Config.defaults();
    private static final Column HALL = new Column(4, 3);

    private static GridSnapshot fenced(char gate) {
        return GridSnapshot.grid(
                ".........",
                ".FFFFFFF.",
                ".F.....F.",
                ".F.....F.",
                ".F.....F.",
                ".FFF" + gate + "FFF.",
                ".........");
    }

    private BorderCheck check(GridSnapshot g) {
        return BorderRules.check(cfg, g, HALL, Tier.HAMLET);
    }

    /**
     * A gate is a passage for anyone, open or closed, until a flag closes it
     * (02, "Flags"): the old "a closed gate seals" is gone, replaced by
     * {@link #aFlagBesideTheGateSealsIt()} below.
     */
    @Test
    void aFencedSquareWithAGateOpenOrClosedIsOpenAtTheGate() {
        for (char gate : new char[] {'G', 'g'}) {
            BorderCheck b = check(fenced(gate));
            assertFalse(b.sealed(), "gate '" + gate + "'");
            assertEquals(new Column(4, 5), b.leak());
            assertEquals("Open at 4, 5: the gateway needs a flag", b.openText());
            assertEquals(0, b.area());
        }
    }

    @Test
    void aOneBlockGapIsALeakAtTheGap() {
        BorderCheck b = check(fenced('.'));
        assertFalse(b.sealed());
        assertEquals(new Column(4, 5), b.leak());
    }

    @Test
    void aMissingCornerPostIsALeak() {
        // Same fence without the north-west corner: a walker steps diagonally
        // through the gap, so the area is not sealed.
        GridSnapshot g = GridSnapshot.grid(
                ".........",
                "..FFFFFF.",
                ".F.....F.",
                ".F.....F.",
                ".F.....F.",
                ".FFFFFFF.",
                ".........");
        BorderCheck b = check(g);
        assertFalse(b.sealed());
        assertEquals(new Column(1, 1), b.leak());
    }

    @Test
    void anLShapedEnclosureSeals() {
        // Continuous land of any outline: an L of ground ringed by fence.
        GridSnapshot g = GridSnapshot.grid(
                "...........",
                ".FFFFF.....",
                ".F...F.....",
                ".F...FFFFF.",
                ".F.......F.",
                ".F.......F.",
                ".FFFFFFFFF.",
                "...........");
        BorderCheck b = BorderRules.check(cfg, g, new Column(3, 4), Tier.HAMLET);
        assertTrue(b.sealed());
        assertTrue(b.contains(2, 2), "upper arm of the L");
        assertTrue(b.contains(6, 5), "lower arm of the L");
        assertFalse(b.contains(7, 2), "outside the L, inside the search box");
        assertTrue(b.contains(1, 1), "outer corner post");
        assertTrue(b.contains(5, 3), "inner re-entrant corner post");
    }

    @Test
    void anEnclosureTheBoxEdgeCutsThroughReadsOpenAndGrowsTheBox() {
        // A fenced yard whose east side lies past the edge of the grid: the
        // grid's edge is the outside world, so the fill starts inside the yard
        // and the town reads open. The same yard with room around it seals.
        GridSnapshot cut = GridSnapshot.grid(
                ".........",
                ".FFFFFFFF",
                ".F.......",
                ".F.......",
                ".F.......",
                ".FFFFFFFF",
                ".........");
        BorderCheck open = check(cut);
        assertFalse(open.sealed());
        assertEquals(cut.bounds().sizeX() * 2,
                BorderRules.grownBox(cfg, Tier.HAMLET, cut.bounds().sizeX(), open),
                "an open town gets a box twice the side");
        GridSnapshot roomy = GridSnapshot.grid(
                "............",
                ".FFFFFFFFFF.",
                ".F........F.",
                ".F........F.",
                ".F........F.",
                ".FFFFFFFFFF.",
                "............");
        BorderCheck sealed = check(roomy);
        assertTrue(sealed.sealed());
        assertEquals(roomy.bounds().sizeX(),
                BorderRules.grownBox(cfg, Tier.HAMLET, roomy.bounds().sizeX(), sealed),
                "a sealed town keeps its box");
        int hamlet = Tier.HAMLET.searchBox(cfg);
        int max = hamlet * cfg.i("claims.searchBoxGrowth");
        assertEquals(hamlet * 2, BorderRules.grownBox(cfg, Tier.HAMLET, hamlet, open));
        assertEquals(hamlet * 4, BorderRules.grownBox(cfg, Tier.HAMLET, hamlet * 2, open));
        assertEquals(max, BorderRules.grownBox(cfg, Tier.HAMLET, max, open),
                "and never past the Tier's growth");
        int city = Tier.CITY.searchBox(cfg);
        assertEquals(city * 2, BorderRules.grownBox(cfg, Tier.CITY, city, open));
        assertEquals(city * 2, BorderRules.grownBox(cfg, Tier.CITY, city * 2, open),
                "a City stops at claims.searchBoxMax");
    }

    @Test
    void aDoorInTheWallOpenOrClosedIsOpenAtTheDoor() {
        // A door is the same as a gate here (02, "Flags"): open, it always
        // was a leak; closed, it no longer seals on its own either.
        for (char door : new char[] {'D', 'd'}) {
            assertFalse(check(fenced(door)).sealed(), "door '" + door + "'");
        }
    }

    @Test
    void aMoatTwoDeepSeals() {
        // Two blocks of water: the walker would have to swim.
        List<String> ring = List.of(
                ".........",
                ".~~~~~~~.",
                ".~.....~.",
                ".~.....~.",
                ".~.....~.",
                ".~~~~~~~.",
                ".........");
        List<String> ground = List.of(
                "YYYYYYYYY",
                "Y~~~~~~~Y",
                "Y~YYYYY~Y",
                "Y~YYYYY~Y",
                "Y~YYYYY~Y",
                "Y~~~~~~~Y",
                "YYYYYYYYY");
        assertTrue(check(GridSnapshot.layers(List.of(ground, ring))).sealed());
    }

    @Test
    void aStreamOneDeepIsWadedNotABorder() {
        // One block of water on firm ground: any walker steps down into it and
        // out the other side, so a one-deep moat seals nothing and the survey
        // names a column of it.
        BorderCheck b = check(GridSnapshot.grid(
                ".........",
                ".~~~~~~~.",
                ".~.....~.",
                ".~.....~.",
                ".~.....~.",
                ".~~~~~~~.",
                "........."));
        assertFalse(b.sealed());
        assertTrue(b.noBorder(), b.openText());
    }

    @Test
    void lavaSeals() {
        assertTrue(check(GridSnapshot.grid(
                ".........",
                ".!!!!!!!.",
                ".!.....!.",
                ".!.....!.",
                ".!.....!.",
                ".!!!!!!!.",
                ".........")).sealed());
    }

    @Test
    void aPaneAndBarsSealLikeAFence() {
        assertTrue(check(GridSnapshot.grid(
                ".........",
                ".PPPPPPP.",
                ".P.....I.",
                ".P.....I.",
                ".P.....I.",
                ".WWWWWWW.",
                ".........")).sealed());
    }

    @Test
    void ordinaryOneBlockHillsAreOpenGround() {
        // A ring raised one block: a walker steps up it, so nothing is sealed.
        GridSnapshot g = GridSnapshot.layers(List.of(
                List.of("YYYYYYYYY", "YYYYYYYYY", "YYYYYYYYY", "YYYYYYYYY", "YYYYYYYYY",
                        "YYYYYYYYY", "YYYYYYYYY"),
                List.of(".........", ".YYYYYYY.", ".Y.....Y.", ".Y.....Y.", ".Y.....Y.",
                        ".YYYYYYY.", ".........")));
        assertFalse(check(g).sealed());
    }

    @Test
    void aTwoBlockRiseOrDropEndsTheWalk() {
        // Plateau: outside cannot jump the two-block face.
        GridSnapshot plateau = GridSnapshot.layers(List.of(
                List.of("YYYYYYYYY", "YYYYYYYYY", "YYYYYYYYY", "YYYYYYYYY", "YYYYYYYYY",
                        "YYYYYYYYY", "YYYYYYYYY"),
                List.of(".........", ".YYYYYYY.", ".YYYYYYY.", ".YYYYYYY.", ".YYYYYYY.",
                        ".YYYYYYY.", "........."),
                List.of(".........", ".YYYYYYY.", ".Y.....Y.", ".Y.....Y.", ".Y.....Y.",
                        ".YYYYYYY.", ".........")));
        assertTrue(check(plateau).sealed());

        // Pit / wall-top: outside on the rim (or on top of a tall solid wall)
        // cannot walk or jump down two-plus blocks into town — a fall is not a
        // step — so the basin seals without a fence.
        GridSnapshot pit = GridSnapshot.layers(List.of(
                List.of("YYYYYYYYY", "YYYYYYYYY", "YYYYYYYYY", "YYYYYYYYY", "YYYYYYYYY",
                        "YYYYYYYYY", "YYYYYYYYY"),
                List.of("YYYYYYYYY", "Y.......Y", "Y.......Y", "Y.......Y", "Y.......Y",
                        "Y.......Y", "YYYYYYYYY"),
                List.of("YYYYYYYYY", "Y.......Y", "Y.......Y", "Y.......Y", "Y.......Y",
                        "Y.......Y", "YYYYYYYYY")));
        assertTrue(check(pit).sealed());
    }

    @Test
    void aWalkwayOverTheBorderIsAWayIn() {
        // A two-deep moat with a deck one block above the banks, running from
        // the outside over the moat to the inside: a player steps up onto it,
        // walks across, and steps down into town, so the town is open.
        GridSnapshot g = GridSnapshot.layers(List.of(
                List.of("YYYYYYYYY", "Y~~~~~~~Y", "Y~YYYYY~Y", "Y~YYYYY~Y", "Y~YYYYY~Y",
                        "Y~~~~~~~Y", "YYYYYYYYY"),
                List.of(".........", ".~~~~~~~.", ".~.....~.", "YYYY...~.", ".~.....~.",
                        ".~~~~~~~.", ".........")));
        BorderCheck b = check(g);
        assertFalse(b.sealed(), "the deck is a way in");
        assertTrue(b.route().contains(new Column(1, 3)), "the route crosses the deck");
    }

    @Test
    void aWalkwayHighOverTheBorderIsNotAWayIn() {
        // A deck three blocks up, ending inside the box: nothing can step onto
        // it from the banks, and nothing walks under it into town, so the moat
        // still seals. (A deck that runs to the edge of the box is a walkway
        // arriving from the wider world, and the fill starts on it.)
        GridSnapshot g = GridSnapshot.layers(List.of(
                List.of("YYYYYYYYY", "Y~~~~~~~Y", "Y~YYYYY~Y", "Y~YYYYY~Y", "Y~YYYYY~Y",
                        "Y~~~~~~~Y", "YYYYYYYYY"),
                List.of(".........", ".~~~~~~~.", ".~.....~.", ".~.....~.", ".~.....~.",
                        ".~~~~~~~.", "........."),
                List.of(".........", ".........", ".........", ".........", ".........",
                        ".........", "........."),
                List.of(".........", ".........", ".........", ".YYYYYYY.", ".........",
                        ".........", ".........")));
        assertTrue(check(g).sealed());
    }

    @Test
    void aTunnelUnderTheWallIsAWayIn() {
        // A two-high wall with a two-high hole at its foot on row 3: the walker
        // goes straight through. Close the hole and the wall seals.
        GridSnapshot g = GridSnapshot.layers(List.of(
                List.of(".........", ".YYYYYYY.", ".Y.....Y.", ".Y.......", ".Y.....Y.",
                        ".YYYYYYY.", "........."),
                List.of(".........", ".YYYYYYY.", ".Y.....Y.", ".Y.......", ".Y.....Y.",
                        ".YYYYYYY.", ".........")));
        BorderCheck open = check(g);
        assertFalse(open.sealed());
        assertEquals(new Column(7, 3), open.leak());
        GridSnapshot closed = g.with(7, 64, 3, 'Y').with(7, 65, 3, 'Y');
        assertTrue(check(closed).sealed());
    }

    @Test
    void twoTownsShareAWall() {
        GridSnapshot g = GridSnapshot.grid(
                "..............",
                ".FFFFFFFFFFF.",
                ".F...F.....F.",
                ".F...F.....F.",
                ".F...F.....F.",
                ".FFFFFFFFFFF.",
                "..............");
        BorderCheck west = BorderRules.check(cfg, g, new Column(3, 3), Tier.HAMLET);
        BorderCheck east = BorderRules.check(cfg, g, new Column(8, 3), Tier.HAMLET);
        assertTrue(west.sealed());
        assertTrue(east.sealed());
        assertFalse(west.contains(8, 3));
        assertFalse(east.contains(3, 3));
        // The shared wall lands in both; the earlier town keeps it (02, "Founding").
        assertTrue(west.contains(5, 3));
        assertTrue(east.contains(5, 3));
    }

    @Test
    void aClaimOverTheTierCapIsRefused() {
        // Not about the gate, just a sealed 35-column square: a plain wall in
        // its place (02, "Flags" retired the closed gate that used to do it).
        BorderCheck b = BorderRules.check(fenced('F'), HALL, 10, "Hamlet");
        assertTrue(b.sealed());
        assertTrue(b.tooLarge());
        assertFalse(b.pass());
        assertEquals("Too large: 35 columns, Hamlet allows 10", b.tooLargeText());
    }

    @Test
    void theRefusalReadsWithThousandsSeparators() {
        BorderCheck b = new BorderCheck(true, null, fenced('G').bounds(),
                new java.util.BitSet(), 24000, 6400, true, "Hamlet");
        assertEquals("Too large: 24,000 columns, Hamlet allows 6,400", b.tooLargeText());
    }

    @Test
    void theBreachShrinkKeepsTheRegionThatStillSealsTheHall() {
        // The outer wall is open at the gate; an inner ring still seals the Hall.
        GridSnapshot g = GridSnapshot.grid(
                "...........",
                ".FFFFFFFFF.",
                ".F.......F.",
                ".F.FFFFF.F.",
                ".F.F...F.F.",
                ".F.FFFFF.F.",
                ".F.......F.",
                ".FFFF.FFFF.",
                "...........");
        BorderCheck b = BorderRules.check(cfg, g, new Column(5, 4), Tier.HAMLET);
        assertTrue(b.sealed());
        // Three columns of inner ground and all twelve Border columns around them.
        assertEquals(15, b.area());
        assertFalse(b.contains(2, 2));
        assertTrue(b.contains(3, 3), "inner ring corner is in the shrunk Claim");
    }

    // ---- flags (02, "Flags") -----------------------------------------------

    private static final String EMBLEM = "minecraft:white_banner";
    private static final int SQUARE_WIDTH = 21;
    private static final int SQUARE_DEPTH = 15;
    private static final Column FLAG_HALL = new Column(10, 7);

    private BorderCheck checkFlag(GridSnapshot g, Column hall, String emblem) {
        return BorderRules.check(cfg, g, hall, Tier.HAMLET, emblem);
    }

    /**
     * A square walled on three sides (north, east, west), with a gap
     * {@code gapWidth} wide starting at local x {@code gapX} in the south
     * wall, filled with {@code gapChar} (a gate, or a plain gap). Deep and
     * wide enough (eleven interior rows, twenty-one columns wide) that a flag
     * beside the gap never reaches another wall within
     * {@code BorderRules.FLAG_REACH} (nine) in any other direction, so only
     * the gap itself is ever in play.
     */
    private static GridSnapshot fencedGap(int gapX, int gapWidth, char gapChar) {
        List<String> rows = new java.util.ArrayList<>();
        rows.add(".".repeat(SQUARE_WIDTH));
        rows.add("." + "F".repeat(SQUARE_WIDTH - 2) + ".");
        String interior = "." + "F" + ".".repeat(SQUARE_WIDTH - 4) + "F" + ".";
        for (int z = 2; z < SQUARE_DEPTH - 2; z++) {
            rows.add(interior);
        }
        StringBuilder south = new StringBuilder(".");
        for (int x = 1; x <= SQUARE_WIDTH - 2; x++) {
            south.append(x >= gapX && x < gapX + gapWidth ? gapChar : 'F');
        }
        south.append('.');
        rows.add(south.toString());
        rows.add(".".repeat(SQUARE_WIDTH));
        return GridSnapshot.grid(rows);
    }

    @Test
    void aFlagBesideTheGateSealsIt() {
        // The gate that used to seal on its own (aFencedSquareWithAGateOpenOrClosedIsOpenAtTheGate)
        // now needs a banner beside it, on the fence line, at the gate's level.
        GridSnapshot g = fencedGap(7, 1, 'G').with(6, 64, 13, 'J');
        BorderCheck b = checkFlag(g, FLAG_HALL, EMBLEM);
        assertTrue(b.sealed(), b.surveyText());
        assertTrue(b.flagged(7, 13), "the gate column is flagged");
    }

    @Test
    void aThreeWideRoadGapWithOneBannerSealsAndFlagsAllThreeColumns() {
        GridSnapshot g = fencedGap(6, 3, '.').with(5, 64, 13, 'J');
        BorderCheck b = checkFlag(g, FLAG_HALL, EMBLEM);
        assertTrue(b.sealed(), b.surveyText());
        assertTrue(b.flagged(6, 13));
        assertTrue(b.flagged(7, 13));
        assertTrue(b.flagged(8, 13));
    }

    @Test
    void aGapWiderThanNineWithABannerDoesNotSeal() {
        // Ten columns wide, one more than FLAG_REACH: the banner's reach runs
        // out before it finds the far side, so nothing closes.
        GridSnapshot g = fencedGap(3, 10, '.').with(2, 64, 13, 'J');
        BorderCheck b = checkFlag(g, FLAG_HALL, EMBLEM);
        assertFalse(b.sealed(), b.surveyText());
    }

    @Test
    void aBannerWithNothingWithinReachMarksNothing() {
        // A banner alone in the open: nothing stands within nine columns of
        // it in any direction, so nothing is flagged and nothing is sealed.
        GridSnapshot g = fencedGap(1, SQUARE_WIDTH - 2, '.').with(10, 64, 13, 'J');
        BorderCheck b = checkFlag(g, FLAG_HALL, EMBLEM);
        assertTrue(b.flags().isEmpty());
        assertFalse(b.sealed());
    }

    @Test
    void aBannerOfADifferentEmblemDoesNothing() {
        GridSnapshot g = fencedGap(7, 1, 'G').with(6, 64, 13, 'J');
        BorderCheck b = checkFlag(g, FLAG_HALL, "minecraft:red_banner");
        assertFalse(b.sealed(), b.surveyText());
        assertTrue(b.flags().isEmpty());
    }

    @Test
    void aBannerBesideAGapThatEndsAtATwoBlockCliffSealsIt() {
        // The south wall is fenced except for a three-column gap (x 7-9) east
        // of the banner (x 6, on the fence line), and past the gap, instead
        // of a fence post, a two-block rise (x 10) — not a fence (not
        // barrier(), not absorbed by fence[]), but still something the
        // walker cannot climb, so it closes the gap exactly as a wall would.
        List<String> floor = new java.util.ArrayList<>();
        List<String> upper = new java.util.ArrayList<>();
        List<String> head = new java.util.ArrayList<>();
        floor.add(".".repeat(SQUARE_WIDTH));
        upper.add(".".repeat(SQUARE_WIDTH));
        head.add(".".repeat(SQUARE_WIDTH));
        floor.add("." + "F".repeat(SQUARE_WIDTH - 2) + ".");
        upper.add(".".repeat(SQUARE_WIDTH));
        head.add(".".repeat(SQUARE_WIDTH));
        String interior = "." + "F" + ".".repeat(SQUARE_WIDTH - 4) + "F" + ".";
        for (int z = 2; z < SQUARE_DEPTH - 2; z++) {
            floor.add(interior);
            upper.add(".".repeat(SQUARE_WIDTH));
            head.add(".".repeat(SQUARE_WIDTH));
        }
        // The south row, at z 13: fenced, a gap at x 7-9, and the rise at
        // x 10 standing in for the fence post that would otherwise close it.
        // Solid at the floor and upper layers, open above, so its own level
        // sits two above the ground's — too high for the walker to step to.
        StringBuilder southFloor = new StringBuilder("." + "F".repeat(SQUARE_WIDTH - 2) + ".");
        StringBuilder southUpper = new StringBuilder(".".repeat(SQUARE_WIDTH));
        for (int x = 7; x <= 9; x++) {
            southFloor.setCharAt(x, '.');
        }
        southFloor.setCharAt(10, '#');
        southUpper.setCharAt(10, '#');
        floor.add(southFloor.toString());
        upper.add(southUpper.toString());
        head.add(".".repeat(SQUARE_WIDTH));
        floor.add(".".repeat(SQUARE_WIDTH));
        upper.add(".".repeat(SQUARE_WIDTH));
        head.add(".".repeat(SQUARE_WIDTH));
        GridSnapshot g = GridSnapshot.layers(List.of(floor, upper, head))
                .with(6, 64, 13, 'J');
        BorderCheck b = checkFlag(g, FLAG_HALL, EMBLEM);
        assertTrue(b.sealed(), b.surveyText());
        assertTrue(b.flagged(7, 13), "the gap between the banner and the rise is flagged");
        assertTrue(b.flagged(8, 13));
        assertTrue(b.flagged(9, 13));
    }
}
