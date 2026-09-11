package ifybi.rules.tiers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.domain.Certification;
import ifybi.rules.domain.HouseholdShape;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Ledger;
import ifybi.rules.domain.Link;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.RoadQuality;
import ifybi.rules.domain.Score;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import ifybi.rules.structures.RoadReport;
import ifybi.rules.support.Towns;
import ifybi.rules.world.Pos;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Promotion requirements and fees (docs/mechanics/09-charter-tiers.md). */
class TierRulesTest {

    private final Config cfg = Config.defaults();

    @Test
    void theLadderMatchesTheDoc() {
        assertEquals(6400, Tier.HAMLET.claimArea(cfg));
        assertEquals(20000, Tier.VILLAGE.claimArea(cfg));
        assertEquals(44000, Tier.TOWN.claimArea(cfg));
        assertEquals(92000, Tier.CITY.claimArea(cfg));
        assertEquals(List.of(80, 144, 208, 304),
                List.of(Tier.HAMLET.searchBox(cfg), Tier.VILLAGE.searchBox(cfg),
                        Tier.TOWN.searchBox(cfg), Tier.CITY.searchBox(cfg)));
        assertEquals(List.of(8, 16, 40, 100),
                List.of(Tier.HAMLET.buildingCap(cfg), Tier.VILLAGE.buildingCap(cfg),
                        Tier.TOWN.buildingCap(cfg), Tier.CITY.buildingCap(cfg)));
        assertEquals(List.of(6, 16, 40, 100),
                List.of(Tier.HAMLET.residentCap(cfg), Tier.VILLAGE.residentCap(cfg),
                        Tier.TOWN.residentCap(cfg), Tier.CITY.residentCap(cfg)));
        assertEquals(List.of(3, 4, 5, 5),
                List.of(Tier.HAMLET.maxHouseGrade(cfg), Tier.VILLAGE.maxHouseGrade(cfg),
                        Tier.TOWN.maxHouseGrade(cfg), Tier.CITY.maxHouseGrade(cfg)));
        assertEquals(List.of(0, 1, 2, 3),
                List.of(Tier.HAMLET.minesPerTown(cfg), Tier.VILLAGE.minesPerTown(cfg),
                        Tier.TOWN.minesPerTown(cfg), Tier.CITY.minesPerTown(cfg)));
    }

    @Test
    void aFreshHamletFailsEveryVillageRequirementByName() {
        TierRules.Check check = TierRules.check(cfg, Towns.hamlet(cfg).withRoads(
                RoadQuality.NONE).withLink(ifybi.rules.domain.Link.unconnected(900, 1)));
        assertFalse(check.passes());
        assertEquals(Tier.VILLAGE, check.next());
        assertTrue(check.unmet().stream().anyMatch(u -> u.startsWith("Residents: 0 of 5")));
        assertTrue(check.unmet().stream().anyMatch(u -> u.contains("Basics green")));
        assertTrue(check.unmet().stream().anyMatch(u -> u.startsWith("Workplaces: 0 certified of 3")));
        assertTrue(check.unmet().stream().anyMatch(u -> u.startsWith("Job types: 0 of 2")));
        assertTrue(check.unmet().stream().anyMatch(u -> u.contains("Roads connected")));
        assertTrue(check.unmet().stream().anyMatch(u -> u.contains("No road link")));
        assertTrue(check.unmet().stream().anyMatch(u -> u.startsWith("Score")));
    }

    @Test
    void aQualifyingHamletPasses() {
        assertTrue(qualifiedForVillage().passes());
    }

    @Test
    void oneShortResidentFails() {
        Town t = villageReady(4);
        assertFalse(TierRules.check(cfg, t).passes());
        assertTrue(TierRules.check(cfg, t).unmet().get(0).startsWith("Residents: 4 of 5"));
    }

    @Test
    void aFeeIsAWholeNumberOfCurrencyItemsAndAboutTwelveDaysOfTheCeiling() {
        double peg = cfg.d("currency.marksPerUnit");
        for (Tier reaching : List.of(Tier.VILLAGE, Tier.TOWN, Tier.CITY)) {
            double fee = TierRules.feeMarks(cfg, reaching);
            assertEquals(TierRules.feeUnits(cfg, reaching) * peg, fee, 1e-9);
            double days = fee / Tier.values()[reaching.ordinal() - 1].ceilingMarks(cfg);
            assertTrue(days >= 10 && days <= 14,
                    reaching.key() + " fee is " + days + " days of the ceiling");
        }
        assertTrue(TierRules.feeMarks(cfg, Tier.VILLAGE) < TierRules.feeMarks(cfg, Tier.TOWN));
        assertTrue(TierRules.feeMarks(cfg, Tier.TOWN) < TierRules.feeMarks(cfg, Tier.CITY));
    }

    @Test
    void theFeeIsTakenFromTheChestAndTheLedgerTogether() {
        Town t = villageReady(6);
        double fee = TierRules.feeMarks(cfg, Tier.VILLAGE);

        Town poor = t.withLedger(new Ledger(10, 0, 1, 1));
        assertFalse(TierRules.canPayFee(cfg, poor, Tier.VILLAGE), "50 marks is not the fee");

        long units = TierRules.feeUnits(cfg, Tier.VILLAGE) + 1;
        Town rich = t.withLedger(new Ledger(20, 0, units, 1));
        assertTrue(TierRules.canPayFee(cfg, rich, Tier.VILLAGE));
        Town promoted = TierRules.promote(cfg, rich, Tier.VILLAGE);
        assertEquals(Tier.VILLAGE, promoted.tier());
        assertEquals(20 + units * 40 - fee, promoted.ledger().spendableMarks(40), 1e-9);
        assertTrue(promoted.ledger().marks() >= 0);
    }

    @Test
    void tiersNeverDecrease() {
        Town t = villageReady(6).withLedger(new Ledger(
                TierRules.feeMarks(cfg, Tier.VILLAGE) + 80, 0, 0, 1));
        Town promoted = TierRules.promote(cfg, t, Tier.VILLAGE);
        assertTrue(promoted.tier().ordinal() > t.tier().ordinal());
        assertEquals(Tier.CITY, Tier.TOWN.next());
        org.junit.jupiter.api.Assertions.assertNull(Tier.CITY.next());
    }

    @Test
    void aCityHasNowhereToGo() {
        Town city = Towns.town(cfg, Tier.CITY);
        TierRules.Check check = TierRules.check(cfg, city);
        assertFalse(check.passes());
        assertEquals(List.of("Already a City"), check.unmet());
    }

    @Test
    void meanHouseGradeIsTheTownRequirement() {
        Town t = Towns.hamlet(cfg)
                .withPlot(Towns.house(cfg, Tier.HAMLET, 3, 4, 6, 50, 1))
                .withPlot(Towns.house(cfg, Tier.HAMLET, 2, 4, 5, 50, 1));
        assertEquals(2.5, TierRules.meanHouseGrade(t), 1e-9);
        assertEquals(2.5, cfg.d("promote.town.meanHouseGrade"), 1e-9);
    }

    // ---- the new unmet(...) wording, one requirement per test (09) ---------

    private static final RoadReport PERFECT_ROADS =
            new RoadReport(0, 0, 0, 0, 0, 0, List.of(), RoadQuality.PERFECT, null);
    private static final Score PERFECT_SCORE = new Score(100, 100, 100, 100, 100, 100, List.of());
    private static final Link CONNECTED_LINK = Link.connected(10, 1.0, 1);

    @Test
    void residentsUnmetWording() {
        List<String> unmet = TierRules.unmet(cfg, Towns.hamlet(cfg), PERFECT_ROADS,
                PERFECT_SCORE, List.of(), CONNECTED_LINK);
        assertTrue(unmet.contains("Residents: 0 of 5"));
    }

    @Test
    void basicsGreenUnmetWording() {
        Town t = Towns.hamlet(cfg).withClocks(4, 0, null);
        List<String> unmet = TierRules.unmet(cfg, t, PERFECT_ROADS, PERFECT_SCORE, List.of(),
                CONNECTED_LINK);
        assertTrue(unmet.contains("Basics green for 4 of 7 days"));
    }

    @Test
    void workplacesUnmetWording() {
        Plot work = Towns.workplace(cfg, JobKind.QUARRIER, 3, 10, 1);
        Town t = Towns.hamlet(cfg).withPlot(work);
        List<String> unmet = TierRules.unmet(cfg, t, PERFECT_ROADS, PERFECT_SCORE, List.of(),
                CONNECTED_LINK);
        assertTrue(unmet.contains("Workplaces: 1 certified of 3, 1 Job type of 2"));
    }

    @Test
    void roadsConnectedUnmetWording() {
        RoadReport half = new RoadReport(0, 0, 0, 0, 0, 0, List.of(),
                new RoadQuality(0.5, 1, 1, 1), null);
        List<String> unmet = TierRules.unmet(cfg, Towns.hamlet(cfg), half, PERFECT_SCORE,
                List.of(), CONNECTED_LINK);
        assertTrue(unmet.contains("Roads: 50% connected of 100%"));
    }

    @Test
    void roadLinkUnmetWording() {
        Link broken = Link.unconnected(null, new Pos(812, 64, -240), List.of(), 900, 1);
        List<String> unmet = TierRules.unmet(cfg, Towns.hamlet(cfg), PERFECT_ROADS,
                PERFECT_SCORE, List.of(), broken);
        assertTrue(unmet.contains("Road link: none; the road ends at 812, 64, -240"));
    }

    @Test
    void housingUnmetWording() {
        // Town's requirement, since Village's meanHouseGrade is 0 (not asked).
        Town t = Towns.town(cfg, Tier.VILLAGE);
        List<Certification> houses = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            houses.add(Certification.house(2, 4, null, 1));
        }
        houses.add(Certification.house(3, 4, null, 1));
        List<String> unmet = TierRules.unmet(cfg, t, PERFECT_ROADS, PERFECT_SCORE, houses,
                CONNECTED_LINK);
        assertTrue(unmet.contains("Housing: mean Grade 2.1 of 2.5"));
    }

    @Test
    void scoreUnmetWording() {
        Score low = new Score(0, 0, 0, 0, 0, 38, List.of());
        List<String> unmet = TierRules.unmet(cfg, Towns.hamlet(cfg), PERFECT_ROADS, low,
                List.of(), CONNECTED_LINK);
        assertTrue(unmet.contains("Score: 38 of 40"));
    }

    @Test
    void theFeeIsTenToFourteenDaysOfCeiling() {
        for (Tier current : List.of(Tier.HAMLET, Tier.VILLAGE, Tier.TOWN)) {
            TierRules.Fee fee = TierRules.fee(cfg, current);
            double days = fee.marks() / current.ceilingMarks(cfg);
            assertTrue(days >= 10 && days <= 14, current.key() + " fee is " + days + " days");
            assertFalse(fee.materials().isBlank());
        }
    }

    @Test
    void promoteRaisesTheTierAndNothingElse() {
        Town t = villageReady(6)
                .withLedger(new Ledger(TierRules.feeMarks(cfg, Tier.VILLAGE) + 80, 0, 0, 1))
                .withNextVisitOn(999);
        Town promoted = TierRules.promote(cfg, t, 42);
        assertEquals(Tier.VILLAGE, promoted.tier());
        assertNull(promoted.nextVisitOn(), "a promotion Visit resets the review interval");
        assertEquals(t.residentCount(), promoted.residentCount());
        assertEquals(t.needs(), promoted.needs());
        assertEquals(t.roads(), promoted.roads());
        assertEquals(t.beauty(), promoted.beauty(), 1e-9);
    }

    private TierRules.Check qualifiedForVillage() {
        return TierRules.check(cfg, villageReady(6));
    }

    /** A Hamlet that meets every Village requirement but for the Resident count. */
    private Town villageReady(int residents) {
        Town t = Towns.hamlet(cfg).withRoads(RoadQuality.PERFECT)
                .withScore(new Score(90, 90, 90, 90, 50, 80, List.of()))
                .withClocks(10, 0, null);
        Plot quarry = Towns.workplace(cfg, JobKind.QUARRIER, 3, 4, 1);
        Plot farm = Towns.workplace(cfg, JobKind.FARMER, 3, 4, 1);
        Plot mill = Towns.workplace(cfg, JobKind.LUMBERJACK, 3, 4, 1);
        t = t.withPlot(quarry).withPlot(farm).withPlot(mill);
        int placed = 0;
        while (placed < residents) {
            HouseholdShape shape = residents - placed >= 2
                    ? HouseholdShape.COUPLE : HouseholdShape.SINGLE;
            Plot house = Towns.house(cfg, Tier.HAMLET, 3, 4, 6, 50, 1);
            t = t.withPlot(house);
            t = Towns.occupy(cfg, t, house, shape, quarry, 1);
            placed += shape.members();
        }
        return t;
    }
}
