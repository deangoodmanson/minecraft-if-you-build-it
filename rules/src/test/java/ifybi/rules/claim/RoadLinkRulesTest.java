package ifybi.rules.claim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.domain.Claim;
import ifybi.rules.domain.Link;
import ifybi.rules.world.Box;
import ifybi.rules.world.Column;
import ifybi.rules.world.GridRouteReader;
import ifybi.rules.world.Pos;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The road link search (docs/mechanics/03-structures.md, "Road link"). */
class RoadLinkRulesTest {

    private final Config cfg = Config.defaults();

    /** A Claim whose every column of the box is claimed, for the search's starts. */
    private static Claim claimOf(Box box) {
        BitSet bits = new BitSet(box.columns());
        bits.set(0, box.columns());
        return Claim.of(box.columns(), true, box, bits, null, 1);
    }

    @Test
    void aStraightRoadToTheHubConnects() {
        Config cfg = this.cfg.with("roads.hubRadius", 1);
        GridRouteReader reader = GridRouteReader.grid("##########");
        Claim claim = claimOf(new Box(0, 64, 0, 2, 64, 0));
        Link link = RoadLinkRules.search(cfg, reader, claim, new Column(1, 0),
                List.of(new Column(9, 0)), List.of(), 1);
        assertTrue(link.connected());
        assertEquals("hub", link.via());
        // Nearest Claim road block is x=2; x=8 is the first column within the
        // hubRadius of 1 from the hub at x=9: six steps.
        assertEquals(6, link.length());
        assertEquals(1.0, link.litShare(), 1e-9);
        assertEquals(7, link.route().size(), "x=2 through x=8 inclusive");
    }

    @Test
    void viaAConnectedVillageAddsItsLength() {
        GridRouteReader reader = GridRouteReader.grid("##########");
        Claim ours = claimOf(new Box(0, 64, 0, 2, 64, 0));
        Claim theirs = claimOf(new Box(7, 64, 0, 9, 64, 0));
        RoadLinkRules.ConnectedTown village = new RoadLinkRules.ConnectedTown(theirs,
                Link.connected(50, 1.0, 1));
        Link link = RoadLinkRules.search(cfg, reader, ours, new Column(1, 0),
                List.of(), List.of(village), 1);
        assertTrue(link.connected());
        assertEquals("town", link.via());
        // Five steps from x=2 to x=7, plus the village's own 50.
        assertEquals(5 + 50, link.length());
    }

    @Test
    void aRoadThroughAHamletOnToTheHubConnects() {
        // Another town's Claim is just more road to walk (03: "Roads through
        // other towns' Claims count"). A Hamlet is never a stop, because it has
        // never proven a link, but a road that runs through it to the hub is a
        // road to the hub.
        Config cfg = this.cfg.with("roads.hubRadius", 1);
        GridRouteReader reader = GridRouteReader.grid("###################");
        Claim ours = claimOf(new Box(0, 64, 0, 2, 64, 0));
        Claim hamlet = claimOf(new Box(7, 64, 0, 9, 64, 0));
        RoadLinkRules.ConnectedTown isolatedHamlet = new RoadLinkRules.ConnectedTown(hamlet,
                Link.unconnected(500, 1));
        Link link = RoadLinkRules.search(cfg, reader, ours, new Column(1, 0),
                List.of(new Column(18, 0)), List.of(isolatedHamlet), 1);
        assertTrue(link.connected());
        assertEquals("hub", link.via());
        // The whole road was walked, x=2 through x=17: fifteen steps.
        assertEquals(15, link.length());
    }

    @Test
    void aHamletAtTheEndOfARoadIsNotAStop() {
        // "A connected town for this purpose is one of Village or higher whose
        // link held at its last check, so two isolated Hamlets cannot connect
        // each other" (03). Reaching a Hamlet proves nothing; the road has to
        // go on. Here it dead-ends inside the Hamlet, so there is no link.
        Config cfg = this.cfg.with("roads.hubRadius", 1);
        GridRouteReader reader = GridRouteReader.grid("##########");
        Claim ours = claimOf(new Box(0, 64, 0, 2, 64, 0));
        Claim theirs = claimOf(new Box(7, 64, 0, 9, 64, 0));
        RoadLinkRules.ConnectedTown isolatedHamlet = new RoadLinkRules.ConnectedTown(theirs,
                Link.unconnected(500, 1));
        Link link = RoadLinkRules.search(cfg, reader, ours, new Column(1, 0),
                List.of(new Column(1000, 0)), List.of(isolatedHamlet), 1);
        assertFalse(link.connected());
        // The walk runs off the end of the ten-character road, x=9.
        assertEquals(new Pos(9, 64, 0), link.endsAt());
    }

    @Test
    void theCapStopsTheSearchAndNamesWhereTheRoadEnds() {
        Config cfg = this.cfg.with("roads.hubRadius", 1).with("roads.linkMaxLength", 5);
        GridRouteReader reader = GridRouteReader.grid("##########");
        Claim claim = claimOf(new Box(0, 64, 0, 0, 64, 0));
        Link link = RoadLinkRules.search(cfg, reader, claim, new Column(0, 0),
                List.of(new Column(1000, 0)), List.of(), 1);
        assertFalse(link.connected());
        assertEquals(new Pos(4, 64, 0), link.endsAt());
        assertEquals(5, link.route().size());
    }

    @Test
    void anUnknownChunkIsNotRoad() {
        Config cfg = this.cfg.with("roads.hubRadius", 1);
        GridRouteReader reader = GridRouteReader.grid("#####").withUnknown(2, 0);
        Claim claim = claimOf(new Box(0, 64, 0, 0, 64, 0));
        Link link = RoadLinkRules.search(cfg, reader, claim, new Column(0, 0),
                List.of(new Column(1000, 0)), List.of(), 1);
        assertFalse(link.connected());
        assertEquals(new Pos(1, 64, 0), link.endsAt());
    }

    @Test
    void aFullBlockStepBreaksTheRoute() {
        Config cfg = this.cfg.with("roads.hubRadius", 1);
        GridRouteReader reader = GridRouteReader.grid("####").withY(3, 0, 65);
        Claim claim = claimOf(new Box(0, 64, 0, 0, 64, 0));
        Link link = RoadLinkRules.search(cfg, reader, claim, new Column(0, 0),
                List.of(new Column(1000, 0)), List.of(), 1);
        assertFalse(link.connected());
        assertEquals(new Pos(2, 64, 0), link.endsAt());
    }

    @Test
    void aSlabStepPasses() {
        Config cfg = this.cfg.with("roads.hubRadius", 0);
        GridRouteReader reader = GridRouteReader.grid("###=#")
                .withY(3, 0, 65).withY(4, 0, 65);
        Claim claim = claimOf(new Box(0, 64, 0, 0, 64, 0));
        Link link = RoadLinkRules.search(cfg, reader, claim, new Column(0, 0),
                List.of(new Column(4, 0)), List.of(), 1);
        assertTrue(link.connected());
        assertEquals(4, link.length());
    }

    @Test
    void litShareCountsTheRoutesLitColumns() {
        Config cfg = this.cfg.with("roads.hubRadius", 0);
        GridRouteReader reader = GridRouteReader.grid("#####").withDark(2, 0);
        Claim claim = claimOf(new Box(0, 64, 0, 0, 64, 0));
        Link link = RoadLinkRules.search(cfg, reader, claim, new Column(0, 0),
                List.of(new Column(4, 0)), List.of(), 1);
        assertTrue(link.connected());
        assertEquals(0.8, link.litShare(), 1e-9, "one of the five route columns is dark");
    }

    @Test
    void verifyPassesAnUnchangedRouteAndFailsABrokenOne() {
        Config cfg = this.cfg.with("roads.hubRadius", 0);
        GridRouteReader good = GridRouteReader.grid("#####");
        Claim claim = claimOf(new Box(0, 64, 0, 0, 64, 0));
        Link link = RoadLinkRules.search(cfg, good, claim, new Column(0, 0),
                List.of(new Column(4, 0)), List.of(), 1);
        assertTrue(link.connected());
        assertTrue(RoadLinkRules.verify(cfg, good, link));

        GridRouteReader broken = GridRouteReader.grid("##,##");
        assertFalse(RoadLinkRules.verify(cfg, broken, link), "x=2 is dirt, not road, now");
    }

    @Test
    @Tag("timing")
    void aFourThousandBlockRoadSearchesInUnderFiftyMilliseconds() {
        Config cfg = this.cfg.with("roads.hubRadius", 0).with("roads.linkMaxLength", 5000);
        GridRouteReader reader = GridRouteReader.grid("#".repeat(4000));
        Claim claim = claimOf(new Box(0, 64, 0, 0, 64, 0));
        List<Column> hubs = List.of(new Column(3999, 0));

        List<Long> nanos = new ArrayList<>();
        Link last = null;
        for (int i = 0; i < 20; i++) {
            long t0 = System.nanoTime();
            last = RoadLinkRules.search(cfg, reader, claim, new Column(0, 0), hubs, List.of(), 1);
            nanos.add(System.nanoTime() - t0);
        }
        assertTrue(last.connected());
        assertEquals(3999, last.length());

        List<Long> sorted = new ArrayList<>(nanos);
        Collections.sort(sorted);
        double medianMs = sorted.get(sorted.size() / 2) / 1_000_000.0;
        assertTrue(medianMs < 50, "median search time was " + medianMs + " ms");
    }
}
