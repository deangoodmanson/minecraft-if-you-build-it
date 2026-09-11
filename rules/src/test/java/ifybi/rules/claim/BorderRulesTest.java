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
 * a gate open and closed, a one-block gap, a moat, a cliff edge that seals from
 * below and not from above, a bridge over the Border, two towns sharing a wall,
 * ordinary one-block hills, and the too-large refusal.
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

    @Test
    void aFencedSquareWithAClosedGateIsSealed() {
        BorderCheck b = check(fenced('G'));
        assertTrue(b.sealed());
        assertTrue(b.pass());
        assertTrue(b.contains(HALL));
        // 15 columns of ground and the 16 Border columns that ring them.
        assertEquals(31, b.area());
    }

    @Test
    void anOpenGateIsALeakAtTheGate() {
        BorderCheck b = check(fenced('g'));
        assertFalse(b.sealed());
        assertEquals(new Column(4, 5), b.leak());
        assertEquals("Open at 4, 5", b.openText());
        assertEquals(0, b.area());
    }

    @Test
    void aOneBlockGapIsALeakAtTheGap() {
        BorderCheck b = check(fenced('.'));
        assertFalse(b.sealed());
        assertEquals(new Column(4, 5), b.leak());
    }

    @Test
    void aClosedDoorInTheWallSeals() {
        assertTrue(check(fenced('D')).sealed());
    }

    @Test
    void anOpenDoorInTheWallLeaks() {
        assertFalse(check(fenced('d')).sealed());
    }

    @Test
    void aMoatSeals() {
        assertTrue(check(GridSnapshot.grid(
                ".........",
                ".~~~~~~~.",
                ".~.....~.",
                ".~.....~.",
                ".~.....~.",
                ".~~~~~~~.",
                ".........")).sealed());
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
    void aCliffSealsFromBelowAndNotFromAbove() {
        // The ring stands two blocks proud: the fill outside cannot climb in.
        GridSnapshot plateau = GridSnapshot.layers(List.of(
                List.of("YYYYYYYYY", "YYYYYYYYY", "YYYYYYYYY", "YYYYYYYYY", "YYYYYYYYY",
                        "YYYYYYYYY", "YYYYYYYYY"),
                List.of(".........", ".YYYYYYY.", ".YYYYYYY.", ".YYYYYYY.", ".YYYYYYY.",
                        ".YYYYYYY.", "........."),
                List.of(".........", ".YYYYYYY.", ".Y.....Y.", ".Y.....Y.", ".Y.....Y.",
                        ".YYYYYYY.", ".........")));
        assertTrue(check(plateau).sealed());

        // The same terrain read the other way: the town is in the pit, and the
        // fill drops into it, because a drop is never a barrier.
        GridSnapshot pit = GridSnapshot.layers(List.of(
                List.of("YYYYYYYYY", "YYYYYYYYY", "YYYYYYYYY", "YYYYYYYYY", "YYYYYYYYY",
                        "YYYYYYYYY", "YYYYYYYYY"),
                List.of("YYYYYYYYY", "Y.......Y", "Y.......Y", "Y.......Y", "Y.......Y",
                        "Y.......Y", "YYYYYYYYY"),
                List.of("YYYYYYYYY", "Y.......Y", "Y.......Y", "Y.......Y", "Y.......Y",
                        "Y.......Y", "YYYYYYYYY")));
        assertFalse(check(pit).sealed());
    }

    @Test
    void aBridgeOverTheBorderIsNotALeak() {
        // A moat with a walkway two blocks above it: the surface under the deck is
        // what is checked, so the moat still seals.
        GridSnapshot g = GridSnapshot.layers(List.of(
                List.of(".........", ".~~~~~~~.", ".~.....~.", ".~.....~.", ".~.....~.",
                        ".~~~~~~~.", "........."),
                List.of(".........", ".........", ".........", ".........", ".........",
                        ".........", "........."),
                List.of(".........", ".........", ".........", "YYYYYYYYY", ".........",
                        ".........", ".........")));
        BorderCheck b = check(g);
        assertTrue(b.sealed());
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
        BorderCheck b = BorderRules.check(fenced('G'), HALL, 10, "Hamlet");
        assertTrue(b.sealed());
        assertTrue(b.tooLarge());
        assertFalse(b.pass());
        assertEquals("Too large: 31 columns, Hamlet allows 10", b.tooLargeText());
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
        // Three columns of inner ground and the eight Border columns around them.
        assertEquals(11, b.area());
        assertFalse(b.contains(2, 2));
    }
}
