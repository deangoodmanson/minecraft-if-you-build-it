package ifybi.rules.structures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.world.Block;
import ifybi.rules.world.Column;
import ifybi.rules.world.GridSnapshot;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The Road section of docs/mechanics/03-structures.md. */
class RoadRulesTest {

    private final Config cfg = Config.defaults();

    // ---- the palette -------------------------------------------------------

    @Test
    void thePaletteIsTheDocsList() {
        assertTrue(RoadRules.isRoad(cfg, Block.solid("minecraft:gravel")));
        assertTrue(RoadRules.isRoad(cfg, Block.solid("minecraft:dirt_path")));
        assertTrue(RoadRules.isRoad(cfg, Block.solid("minecraft:mossy_stone_bricks")));
        assertTrue(RoadRules.isRoad(cfg, Block.solid("minecraft:mossy_cobblestone")));
        assertTrue(RoadRules.isRoad(cfg, Block.solid("minecraft:lime_concrete")));
        assertTrue(RoadRules.isRoad(cfg, Block.solid("minecraft:polished_andesite")));
        assertTrue(RoadRules.isRoad(cfg, Block.solid("minecraft:packed_mud")));
        assertTrue(RoadRules.isRoad(cfg, Block.solid("minecraft:bricks")));
        assertTrue(RoadRules.isRoad(cfg, Block.halfStep("minecraft:stone_brick_slab")));
        assertTrue(RoadRules.isRoad(cfg, Block.halfStep("minecraft:cobblestone_stairs")));

        assertFalse(RoadRules.isRoad(cfg, Block.solid("minecraft:dirt")));
        assertFalse(RoadRules.isRoad(cfg, Block.solid("minecraft:grass_block")));
        assertFalse(RoadRules.isRoad(cfg, Block.solid("minecraft:oak_planks")));
        assertFalse(RoadRules.isRoad(cfg, Block.halfStep("minecraft:oak_slab")));
        assertFalse(RoadRules.isRoad(cfg, Block.OUTSIDE));
    }

    // ---- counting ----------------------------------------------------------

    /** Ground, then a layer of air: light is read one block above the road. */
    private static GridSnapshot road(String... rows) {
        List<String> air = Arrays.stream(rows).map(r -> ".".repeat(r.length())).toList();
        return GridSnapshot.layers(List.of(List.of(rows), air)).withLight(12);
    }

    /** A road out of the Town Hall, and a gravel patch nobody walked to. */
    private GridSnapshot patchTown() {
        return road(
                ",,,,,,,,,,,,,,,,,,,,,,,,",
                ",:::::,,,,,,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,,,,,,,::,,",
                ",,,,,,,,,,,,,,,,,,,,,,,,");
    }

    @Test
    void aGravelPatchNobodyWalkedToDoesNotCount() {
        RoadReport r = RoadRules.measure(cfg, patchTown(), new Column(1, 0), List.of());
        assertEquals(7, r.roadBlocks());
        assertEquals(2, r.segments());
        assertEquals(5, r.countedBlocks());
        assertEquals(1, r.countedSegments());
    }

    @Test
    void aStructureDoorPathMakesItsSegmentCount() {
        RoadReport r = RoadRules.measure(cfg, patchTown(), new Column(1, 0),
                List.of(new Column(20, 3)));
        assertEquals(7, r.countedBlocks());
        assertEquals(2, r.countedSegments());
        // The patch counts, but it does not reach the Hall, so it is not connected.
        assertEquals(List.of(false), r.connected());
        assertEquals(0.0, r.quality().connectivity());
    }

    @Test
    void aStructureOnTheHallsRoadIsConnected() {
        RoadReport r = RoadRules.measure(cfg, patchTown(), new Column(1, 0),
                List.of(new Column(5, 1)));
        assertEquals(List.of(true), r.connected());
        assertEquals(1.0, r.quality().connectivity());
    }

    @Test
    void aStructureFurtherThanTheHallRadiusIsNotConnected() {
        // A long road: its far end is thirteen blocks from the Hall, but the
        // segment comes within eight of it, so the Structure is connected.
        GridSnapshot g = road(
                ",,,,,,,,,,,,,,,,",
                ",:::::::::::::,,",
                ",,,,,,,,,,,,,,,,");
        RoadReport near = RoadRules.measure(cfg, g, new Column(1, 0),
                List.of(new Column(13, 1)));
        assertEquals(List.of(true), near.connected());

        // A road the Hall never reaches: counted, because a door path reaches it,
        // and not connected, because no part of it comes within eight of the Hall.
        GridSnapshot away = road(
                ",,,,,,,,,,,,,,,,,,,,",
                ",:::::,,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,,,,,,,");
        RoadReport far = RoadRules.measure(cfg, away, new Column(18, 4),
                List.of(new Column(1, 1)));
        assertEquals(List.of(false), far.connected());
        assertEquals(5, far.countedBlocks());
    }

    @Test
    void aSignStandingOnTheRoadDoesNotHideIt() {
        // A Plot sign stands beside its own entry door, over the very path the
        // door's road is found on, and the surface heightmap counts it. The road
        // under it is still road (docs/m1b/integration-notes.md).
        GridSnapshot g = GridSnapshot.layers(List.of(
                List.of(",,,,,,,,", ",::::,,,", ",,,,,,,,"),
                List.of("........", "..S.....", "........")))
                .withLight(12);
        RoadReport r = RoadRules.measure(cfg, g, new Column(1, 1), List.of(new Column(2, 1)));
        assertEquals(4, r.roadBlocks(), "the signed column is road too");
        assertEquals(1, r.segments(), "and the sign does not cut the road in two");
        assertEquals(List.of(true), r.connected());
    }

    // ---- segments ----------------------------------------------------------

    @Test
    void aFullBlockStepBreaksASegmentAndASlabDoesNot() {
        GridSnapshot step = GridSnapshot.layers(List.of(
                List.of(",,,,,,,,", ",:::,,,,", ",,,,,,,,"),
                List.of("........", "....::..", "........"))).withLight(12);
        RoadRules.RoadGraph broken = RoadRules.graph(cfg, step);
        assertEquals(5, broken.blocks());
        assertEquals(2, broken.segments());

        GridSnapshot slab = GridSnapshot.layers(List.of(
                List.of(",,,,,,,,", ",:::,,,,", ",,,,,,,,"),
                List.of("........", "....=:..", "........"))).withLight(12);
        RoadRules.RoadGraph joined = RoadRules.graph(cfg, slab);
        assertEquals(5, joined.blocks());
        assertEquals(1, joined.segments());
    }

    @Test
    void aBridgeIsRoadIfItsSurfaceIs() {
        // Water below, gravel deck above: the road graph reads the deck.
        GridSnapshot g = GridSnapshot.layers(List.of(
                List.of(",,,,,", ",~~~,", ",,,,,"),
                List.of(".....", ".:::.", "....."))).withLight(12);
        assertEquals(3, RoadRules.graph(cfg, g).blocks());
    }

    // ---- the four measures -------------------------------------------------

    @Test
    void litWidthAndContinuityAreSharesOfTheCountedBlocks() {
        // A two-wide road: every block has a road block beside it.
        GridSnapshot wide = road(
                ",,,,,,",
                ",::::,",
                ",::::,",
                ",,,,,,");
        RoadReport r = RoadRules.measure(cfg, wide, new Column(1, 0), List.of());
        assertEquals(8, r.countedBlocks());
        assertEquals(1.0, r.quality().lit());
        assertEquals(1.0, r.quality().width());
        assertEquals(1.0, r.quality().continuity());

        GridSnapshot dark = wide.withLight(4);
        assertEquals(0.0, RoadRules.measure(cfg, dark, new Column(1, 0), List.of())
                .quality().lit());
    }

    @Test
    void aSingleFileRoadHasNoWidth() {
        GridSnapshot thin = road(
                ",,,,,,",
                ",::::,",
                ",,,,,,");
        RoadReport r = RoadRules.measure(cfg, thin, new Column(1, 0), List.of());
        assertEquals(4, r.countedBlocks());
        assertEquals(1.0, r.quality().width());
    }

    @Test
    void continuityFallsWithTheNumberOfCountedSegments() {
        // Two counted segments: the Hall's, and one a Structure's door path reaches.
        RoadReport r = RoadRules.measure(cfg, patchTown(), new Column(1, 0),
                List.of(new Column(20, 3)));
        assertEquals(0.5, r.quality().continuity());
    }

    @Test
    void aHouseDoorPathFeedsTheRoadReport() {
        GridSnapshot town = Grids.town(Grids.HOUSE);
        HouseCheck house = HouseRules.check(cfg, town, Grids.sign(town));
        assertTrue(house.pass());
        RoadReport r = RoadRules.measure(cfg, town, new Column(4, 7),
                List.of(house.roadReached()));
        assertEquals(List.of(true), r.connected());
        assertTrue(r.countedBlocks() > 0);
    }
}
