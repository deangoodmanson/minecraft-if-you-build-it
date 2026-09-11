package ifybi.rules.score;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.domain.HouseholdShape;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Needs;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.RoadQuality;
import ifybi.rules.domain.Score;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import ifybi.rules.support.Towns;
import org.junit.jupiter.api.Test;

/** The live Score's four local dimensions (docs/mechanics/08). */
class ScoreRulesTest {

    private final Config cfg = Config.defaults();

    @Test
    void safetyIsTheMeanOfTheLastSevenDawns() {
        Town t = Towns.hamlet(cfg).withNeeds(Needs.of(100, 1000, 100));
        Needs n = t.needs();
        for (double s : new double[] {60, 60, 60, 60, 60, 60, 60}) {
            n = n.withSafety(s, 7);
        }
        assertEquals(60, ScoreRules.safetyDimension(t.withNeeds(n)), 1e-9);
        n = n.withSafety(0, 7);
        assertEquals(60 * 6 / 7.0, ScoreRules.safetyDimension(t.withNeeds(n)), 1e-9,
                "the oldest sample drops out");
    }

    @Test
    void roadsWeightConnectivityFortyLitThirtyWidthAndContinuityFifteen() {
        assertEquals(100, ScoreRules.roadsDimension(cfg, RoadQuality.PERFECT), 1e-9);
        assertEquals(0, ScoreRules.roadsDimension(cfg, RoadQuality.NONE), 1e-9);
        assertEquals(40, ScoreRules.roadsDimension(cfg, new RoadQuality(1, 0, 0, 0)), 1e-9);
        assertEquals(30, ScoreRules.roadsDimension(cfg, new RoadQuality(0, 1, 0, 0)), 1e-9);
        assertEquals(15, ScoreRules.roadsDimension(cfg, new RoadQuality(0, 0, 1, 0)), 1e-9);
        assertEquals(15, ScoreRules.roadsDimension(cfg, new RoadQuality(0, 0, 0, 1)), 1e-9);
    }

    @Test
    void housingIsMeanGradeAgainstTheTierMaxAndBedsFilled() {
        Town t = Towns.hamlet(cfg);
        Plot house = Towns.house(cfg, Tier.HAMLET, 3, 4, 6, 50, 1);
        t = t.withPlot(house);
        // Grade 3 of a Hamlet max of 3 is the full 60; no beds filled.
        assertEquals(60, ScoreRules.housingDimension(cfg, t), 1e-9);

        Plot work = Towns.workplace(cfg, JobKind.QUARRIER, 3, 4, 1);
        t = t.withPlot(work);
        t = Towns.occupy(cfg, t, house, HouseholdShape.FAMILY_TWO_CHILDREN, work, 1);
        assertEquals(100, ScoreRules.housingDimension(cfg, t), 1e-9, "four of four beds");
    }

    @Test
    void housingIsZeroWithNoCertifiedHouses() {
        assertEquals(0, ScoreRules.housingDimension(cfg, Towns.hamlet(cfg)), 1e-9);
    }

    @Test
    void workIsMeanGradeEmploymentAndDiversity() {
        Town t = Towns.hamlet(cfg);
        Plot quarry = Towns.workplace(cfg, JobKind.QUARRIER, 5, 4, 1);
        Plot farm = Towns.workplace(cfg, JobKind.FARMER, 5, 4, 1);
        Plot house = Towns.house(cfg, Tier.HAMLET, 3, 4, 6, 50, 1);
        t = t.withPlot(quarry).withPlot(farm).withPlot(house);
        // Grade 5 of 5 is the full 40; nobody employed; two of five job types.
        assertEquals(40 + 20 * 2 / 5.0, ScoreRules.workDimension(cfg, t), 1e-9);

        t = Towns.occupy(cfg, t, house, HouseholdShape.SINGLE, quarry, 1);
        assertEquals(40 + 40 + 20 * 2 / 5.0, ScoreRules.workDimension(cfg, t), 1e-9);
    }

    @Test
    void theTotalIsTheWeightedSumAndBeautyIsAQuarterOfIt() {
        Town t = Towns.hamlet(cfg).withRoads(RoadQuality.PERFECT).withBeauty(100);
        Needs n = t.needs();
        for (int i = 0; i < 7; i++) {
            n = n.withSafety(100, 7);
        }
        Score s = ScoreRules.compute(cfg, t.withNeeds(n));
        // Safety 100 x 20 + Roads 100 x 20 + Housing 0 + Work 0 + Beauty 100 x 25, over 100.
        assertEquals(65, s.total(), 1e-9);
        assertEquals(100, s.beauty(), 1e-9);
        assertEquals(25, cfg.d("score.weight.beauty"), 1e-9, "the beauty weight is fixed");
    }

    @Test
    void theThreeLowestItemsAreNamed() {
        Score s = ScoreRules.compute(cfg, Towns.hamlet(cfg).withBeauty(90));
        assertEquals(3, s.lowest().size());
        assertTrue(s.lowest().stream().anyMatch(x -> x.startsWith("Housing")));
        assertTrue(s.lowest().stream().anyMatch(x -> x.startsWith("Work")));
    }

    @Test
    void theWorkLineNamesJobsFreeWhenJobsAndNotBedsAreWhatIsShort() {
        // 08, "The written Review"; docs/sim/findings.md F15. A town with open
        // Leases and no free Job is short of Workplaces, not of Houses.
        Town t = Towns.hamlet(cfg);
        Plot work = Towns.workplace(cfg, JobKind.QUARRIER, 1, 1, 1);
        Plot taken = Towns.house(cfg, Tier.HAMLET, 2, 2, 3, 50, 1);
        t = t.withPlot(work).withPlot(taken);
        t = Towns.occupy(cfg, t, taken, HouseholdShape.SINGLE, work, 1);
        for (int i = 0; i < 3; i++) {
            t = t.withPlot(Towns.house(cfg, Tier.HAMLET, 2, 2, 3, 50, 1));
        }
        assertEquals(0, ScoreRules.freeJobs(cfg, t, 1), "the one Grade 1 Workplace is full");
        assertEquals(3, ScoreRules.openLeases(t, 1));

        Score s = ScoreRules.compute(cfg, t);
        assertTrue(s.lowest().contains("Work: 3 Houses open, 0 Jobs free"),
                "the Work line should name the Jobs, not the number: " + s.lowest());
    }

    @Test
    void beautyIsTakenWholeOnTheFirstVisitAndHalfAfter() {
        assertEquals(80, ScoreRules.blendBeauty(cfg, 50, 80, true), 1e-9);
        assertEquals(65, ScoreRules.blendBeauty(cfg, 50, 80, false), 1e-9);
        assertEquals(50, ScoreRules.blendBeauty(cfg, 50, 50, false), 1e-9);
    }

    @Test
    void theReviewIntervalIsNeverBelowFourteenDays() {
        assertEquals(30, ScoreRules.reviewIntervalDays(cfg));
        assertEquals(14, ScoreRules.reviewIntervalDays(cfg.with("review.intervalDays", 3)));
    }

    @Test
    void theScoreMovesTheDawnAfterAFix() {
        // The Score is live: a player who fixes the roads sees the number move
        // the very next dawn, with no Visit in between (08, "The live Score").
        Town broken = Towns.hamlet(cfg).withRoads(RoadQuality.NONE);
        Score before = ScoreRules.compute(cfg, broken);

        Town fixed = broken.withRoads(RoadQuality.PERFECT);
        Score after = ScoreRules.compute(cfg, fixed);

        assertTrue(after.roads() > before.roads());
        assertTrue(after.total() > before.total());
    }
}
