package ifybi.rules.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** The grid DSL of docs/07-testing.md against the {@link Snapshot} contract. */
class GridSnapshotTest {

    private static final List<String> PLAN = List.of(
            ".......",
            ".#####.",
            ".#...#.",
            ".#.B.#.",
            ".##D##.",
            "...S...");

    @Test
    void oneLayerSitsOnAnImplicitGroundPlane() {
        GridSnapshot g = GridSnapshot.grid(PLAN);
        assertEquals(new Box(0, 63, 0, 6, 64, 5), g.bounds());
        assertEquals("minecraft:oak_planks", g.block(0, 63, 0).id());
        assertEquals("minecraft:air", g.block(0, 64, 0).id());
        assertEquals("minecraft:stone_bricks", g.block(1, 64, 1).id());
    }

    @Test
    void beyondTheBoundsIsOutside() {
        GridSnapshot g = GridSnapshot.grid(PLAN);
        assertSame(Block.OUTSIDE, g.block(-1, 64, 0));
        assertSame(Block.OUTSIDE, g.block(0, 99, 0));
        assertEquals(Snapshot.NO_SURFACE, g.surfaceY(-1, 0));
        assertEquals(0, g.blockLight(-1, 64, 0));
    }

    @Test
    void theSurfaceIsTheHeightmapThatIgnoresLeaves() {
        GridSnapshot g = GridSnapshot.layers(List.of(
                List.of("YY", "YY"),
                List.of("^.", "Y.")));
        assertEquals(64, g.surfaceY(0, 0), "leaves are not the surface");
        assertEquals(65, g.surfaceY(0, 1));
        assertEquals(64, g.surfaceY(1, 0));
    }

    @Test
    void anOpenDoorIsNotTheSurfaceAndAClosedOneIs() {
        GridSnapshot g = GridSnapshot.grid("Gg");
        assertEquals(64, g.surfaceY(0, 0));
        assertEquals(63, g.surfaceY(1, 0));
    }

    @Test
    void aSignCarriesItsLinesItsAttachmentAndItsDoor() {
        GridSnapshot g = GridSnapshot.grid(PLAN);
        assertEquals(1, g.signs().size());
        Sign s = g.signs().get(0);
        assertEquals(new Pos(3, 64, 5), s.pos());
        assertTrue(s.isHouse());
        assertEquals("[House]", s.tag());
        assertEquals(4, s.lines().size());
        assertEquals(new Pos(3, 64, 4), s.door());
    }

    @Test
    void aSignCharacterCanCarryOtherText() {
        GridSnapshot g = GridSnapshot.grid("S.").withSign('S', "[Work]", "farmer", "", "");
        assertTrue(g.signs().get(0).is(Sign.WORK));
        assertEquals("farmer", g.signs().get(0).line(1));
    }

    @Test
    void withoutDoorTakesEveryDoorAway() {
        GridSnapshot g = GridSnapshot.grid(PLAN).withoutDoor();
        assertFalse(g.block(3, 64, 4).doorLike());
        assertEquals(null, g.signs().get(0).door());
    }

    @Test
    void withRoofCoversTheEnclosureAndLeavesTheStreetAlone() {
        GridSnapshot g = GridSnapshot.grid(PLAN).withRoof();
        // Two blocks of headroom inside, then the cap.
        assertEquals("minecraft:stone_bricks", g.block(2, 66, 2).id());
        assertEquals(66, g.surfaceY(2, 2));
        assertFalse(g.skyVisible(2, 64, 2));
        // The street is still open to the sky.
        assertTrue(g.skyVisible(0, 64, 0));
    }

    @Test
    void withLightSetsTheNightValueEverywhereOrInABox() {
        GridSnapshot g = GridSnapshot.grid(PLAN).withLight(9);
        assertEquals(9, g.blockLight(2, 64, 2));
        GridSnapshot patch = g.withLight(3, new Box(2, 64, 2, 2, 64, 2));
        assertEquals(3, patch.blockLight(2, 64, 2));
        assertEquals(9, patch.blockLight(1, 64, 1));
    }

    @Test
    void theChangeHashMovesWithTheBlocksAndTheLight() {
        GridSnapshot g = GridSnapshot.grid(PLAN);
        assertEquals(g.changeHash(), GridSnapshot.grid(PLAN).changeHash());
        assertNotEquals(g.changeHash(), g.withoutDoor().changeHash());
        assertNotEquals(g.changeHash(), g.withLight(3).changeHash());
    }

    @Test
    void theGroundIsTakenFromUnderAWalkway() {
        // A deck two blocks over a moat: the Border reads the water, not the deck.
        GridSnapshot g = GridSnapshot.layers(List.of(
                List.of("~"),
                List.of("."),
                List.of("Y")));
        assertEquals(66, g.surfaceY(0, 0));
        assertEquals(64, g.groundY(0, 0));
    }

    @Test
    void parseReadsLayersSeparatedByABlankLineAndStripsComments() {
        GridSnapshot g = GridSnapshot.parse("""
                ##  // the ground
                ##

                .B  // the room
                ..
                """);
        assertEquals("minecraft:stone_bricks", g.block(0, 64, 0).id());
        assertTrue(g.block(1, 65, 0).bed());
    }

    @Test
    void rowsArePaddedWithAir() {
        GridSnapshot g = GridSnapshot.grid("###", "#");
        assertEquals("minecraft:air", g.block(1, 64, 1).id());
        assertEquals(3, g.bounds().sizeX());
    }

    @Test
    void theOriginMoves() {
        GridSnapshot g = GridSnapshot.grid(PLAN).at(100, 70, -40);
        assertEquals(new Box(100, 69, -40, 106, 70, -35), g.bounds());
        assertEquals(new Pos(103, 70, -35), g.signs().get(0).pos());
    }
}
