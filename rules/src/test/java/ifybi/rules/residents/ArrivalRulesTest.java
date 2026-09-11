package ifybi.rules.residents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.core.Dice;
import ifybi.rules.domain.Link;
import ifybi.rules.domain.Needs;
import ifybi.rules.domain.Score;
import ifybi.rules.domain.Town;
import ifybi.rules.support.Towns;
import org.junit.jupiter.api.Test;

/** Travel, Desirability and arrivals (docs/mechanics/06-residents-and-jobs.md). */
class ArrivalRulesTest {

    private final Config cfg = Config.defaults();

    @Test
    void travelIsOneForALitRoadInsideFiveHundredBlocks() {
        assertEquals(1.0, ArrivalRules.travel(cfg, Link.connected(400, 1.0, 1)), 1e-9);
        assertEquals(1.0, ArrivalRules.travel(cfg, Link.connected(500, 1.0, 1)), 1e-9);
    }

    @Test
    void aFullyLitRoadTwoThousandBlocksOutLetsThreeQuartersThrough() {
        assertEquals(0.75, ArrivalRules.travel(cfg, Link.connected(2000, 1.0, 1)), 1e-9);
    }

    @Test
    void anUnlitTrackFiveThousandBlocksOutLetsOneInEightThrough() {
        assertEquals(0.125, ArrivalRules.travel(cfg, Link.connected(5000, 0.0, 1)), 1e-9);
    }

    @Test
    void farIsFlooredAtAQuarter() {
        assertEquals(0.25, ArrivalRules.travel(cfg, Link.connected(50000, 0.0, 1)) * 2, 1e-9,
                "far 0.25 times lit 0.5");
    }

    @Test
    void anUnconnectedTownCountsTwiceItsStraightLineDistanceAndIsUnlit() {
        // 300 blocks straight line counts as 600: far = 1 - 100/6000, lit = 0.5.
        double expected = (1 - 100.0 / 6000) * 0.5;
        assertEquals(expected, ArrivalRules.travel(cfg, Link.unconnected(300, 1)), 1e-9);
    }

    @Test
    void aHamletAFewHundredBlocksOutWithNoRoadRunsAtAboutHalf() {
        // The doc's worked example.
        double travel = ArrivalRules.travel(cfg, Link.unconnected(250, 1));
        assertTrue(travel > 0.45 && travel < 0.51, "travel was " + travel);
    }

    @Test
    void desirabilityStaysBetweenAHalfAndTwo() {
        Town best = Towns.hamlet(cfg)
                .withNeeds(Needs.of(100, 100000, 100))
                .withScore(new Score(100, 100, 100, 100, 100, 100, java.util.List.of()));
        assertEquals(2.0, ArrivalRules.desirability(cfg, best), 1e-9);

        Town worst = Towns.hamlet(cfg)
                .withNeeds(Needs.of(0, 0, 0))
                .withScore(new Score(0, 0, 0, 0, 0, 0, java.util.List.of()));
        assertEquals(0.5, ArrivalRules.desirability(cfg, worst), 1e-9);
    }

    @Test
    void desirabilityWeightsNeedsSixtyAndScoreForty() {
        Town t = Towns.hamlet(cfg)
                .withNeeds(Needs.of(100, 100000, 100))
                .withScore(new Score(0, 0, 0, 0, 0, 0, java.util.List.of()));
        assertEquals(0.5 + 1.5 * 0.6, ArrivalRules.desirability(cfg, t), 1e-9);
    }

    @Test
    void aRedNeedStopsArrivalsEntirely() {
        Town t = Towns.hamlet(cfg).withNeeds(Needs.of(10, 100000, 100));
        assertEquals(0, ArrivalRules.expectedArrivals(cfg, t), 1e-9);
        assertEquals(0, ArrivalRules.arrivals(cfg, new Dice(1), t));
    }

    @Test
    void aYellowNeedHalvesArrivals() {
        Town green = Towns.hamlet(cfg).withNeeds(Needs.of(90, 100000, 100))
                .withScore(new Score(0, 0, 0, 0, 0, 0, java.util.List.of()));
        Town yellow = green.withNeeds(green.needs().withSafety(50, 7));
        assertEquals(ArrivalRules.expectedArrivals(cfg, green) * 0.5
                        * ArrivalRules.desirability(cfg, yellow)
                        / ArrivalRules.desirability(cfg, green),
                ArrivalRules.expectedArrivals(cfg, yellow), 1e-9);
        assertTrue(ArrivalRules.expectedArrivals(cfg, yellow)
                < ArrivalRules.expectedArrivals(cfg, green));
    }

    @Test
    void aBreachedBorderStopsArrivals() {
        Town t = Towns.hamlet(cfg);
        t = t.withClaim(t.claim().breach(3));
        assertEquals(0, ArrivalRules.expectedArrivals(cfg, t), 1e-9);
    }

    @Test
    void theFractionalPartArrivesWithItsOwnProbability() {
        Dice dice = new Dice(11);
        int total = 0;
        for (int i = 0; i < 10000; i++) {
            total += dice.wholeOrFraction(1.4);
        }
        assertEquals(1.4, total / 10000.0, 0.05);
    }

    @Test
    void headroomCountsEveryMemberAgainstTheTierCap() {
        Town t = Towns.hamlet(cfg);
        assertEquals(6, ArrivalRules.residentHeadroom(cfg, t));
    }
}
