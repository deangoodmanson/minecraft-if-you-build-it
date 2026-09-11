package ifybi.rules.needs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.domain.HouseholdShape;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.NeedLevel;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import ifybi.rules.support.Towns;
import org.junit.jupiter.api.Test;

/** Provisions, hunger, Shelter and distress (docs/mechanics/07-basic-needs.md). */
class NeedsRulesTest {

    private final Config cfg = Config.defaults();

    private Town familyTown(double granaryPoints) {
        Town t = Towns.hamlet(cfg);
        Plot house = Towns.house(cfg, Tier.HAMLET, 3, 4, 6, 50, 1);
        Plot work = Towns.workplace(cfg, JobKind.QUARRIER, 3, 2, 1);
        t = t.withPlot(house).withPlot(work);
        t = Towns.occupy(cfg, t, house, HouseholdShape.FAMILY_TWO_CHILDREN, work, 1);
        return t.withNeeds(t.needs().withGranary(granaryPoints));
    }

    @Test
    void adultsEatFourAndChildrenTwo() {
        Town t = familyTown(100);
        // Two adults at 4 plus two children at 2.
        assertEquals(12, NeedsRules.dailyConsumption(cfg, t), 1e-9);
    }

    @Test
    void provisionsIsDaysOfReserve() {
        Town t = familyTown(120);
        assertEquals(10, NeedsRules.provisionsDays(cfg, t), 1e-9);
        assertEquals(NeedLevel.GREEN, NeedsRules.provisionsLevel(cfg, 10));
        assertEquals(NeedLevel.GREEN, NeedsRules.provisionsLevel(cfg, 7));
        assertEquals(NeedLevel.YELLOW, NeedsRules.provisionsLevel(cfg, 6.9));
        assertEquals(NeedLevel.YELLOW, NeedsRules.provisionsLevel(cfg, 2));
        assertEquals(NeedLevel.RED, NeedsRules.provisionsLevel(cfg, 1.9));
    }

    @Test
    void safetyAndShelterThresholdsMatchTheDoc() {
        assertEquals(NeedLevel.GREEN, NeedsRules.safetyLevel(cfg, 70));
        assertEquals(NeedLevel.YELLOW, NeedsRules.safetyLevel(cfg, 69));
        assertEquals(NeedLevel.YELLOW, NeedsRules.safetyLevel(cfg, 40));
        assertEquals(NeedLevel.RED, NeedsRules.safetyLevel(cfg, 39));
        assertEquals(NeedLevel.GREEN, NeedsRules.shelterLevel(cfg, 100));
        assertEquals(NeedLevel.YELLOW, NeedsRules.shelterLevel(cfg, 99));
        assertEquals(NeedLevel.YELLOW, NeedsRules.shelterLevel(cfg, 90));
        assertEquals(NeedLevel.RED, NeedsRules.shelterLevel(cfg, 89));
    }

    @Test
    void theSafetyFormulaSubtractsEachPenalty() {
        assertEquals(100, NeedsRules.safety(cfg, 0, 0, 0, false, 0), 1e-9);
        assertEquals(70, NeedsRules.safety(cfg, 1.0, 0, 0, false, 0), 1e-9,
                "all ground spawnable costs 30");
        assertEquals(80, NeedsRules.safety(cfg, 0, 1.0, 0, false, 0), 1e-9,
                "all road dark costs 20");
        assertEquals(90, NeedsRules.safety(cfg, 0, 0, 10, false, 0), 1e-9,
                "ten mobs costs the full 10");
        assertEquals(90, NeedsRules.safety(cfg, 0, 0, 40, false, 0), 1e-9, "capped at 10");
        assertEquals(85, NeedsRules.safety(cfg, 0, 0, 0, true, 0), 1e-9, "breach costs 15");
        assertEquals(85, NeedsRules.safety(cfg, 0, 0, 0, false, 15), 1e-9,
                "a killed Puppet costs 15");
        assertEquals(0, NeedsRules.safety(cfg, 1, 1, 100, true, 100), 1e-9, "floored at 0");
    }

    @Test
    void aFedTownKeepsItsHungerClockAtZero() {
        Town t = familyTown(120);
        NeedsRules.Feeding f = NeedsRules.feed(cfg, t);
        assertEquals(108, f.town().needs().granaryHungerPoints(), 1e-9);
        assertTrue(f.starvedHouseholds().isEmpty());
        f.town().residents().values().forEach(r -> assertEquals(0, r.hungryDays()));
    }

    @Test
    void anEmptyGranaryTakesTheHouseholdAtThreeDays() {
        Town t = familyTown(0);
        for (int day = 1; day <= 2; day++) {
            NeedsRules.Feeding f = NeedsRules.feed(cfg, t);
            t = f.town();
            assertTrue(f.starvedHouseholds().isEmpty(), "day " + day);
        }
        NeedsRules.Feeding third = NeedsRules.feed(cfg, t);
        assertEquals(1, third.starvedHouseholds().size());
        assertEquals(3, cfg.i("needs.hungryLeaveDays"));
    }

    @Test
    void householdsAreFedInOrderOfArrival() {
        Town t = Towns.hamlet(cfg);
        Plot early = Towns.house(cfg, Tier.HAMLET, 3, 4, 6, 50, 1);
        Plot late = Towns.house(cfg, Tier.HAMLET, 3, 4, 6, 50, 1);
        Plot work = Towns.workplace(cfg, JobKind.QUARRIER, 3, 4, 1);
        t = t.withPlot(early).withPlot(late).withPlot(work);
        t = Towns.occupy(cfg, t, early, HouseholdShape.SINGLE, work, 1);
        t = Towns.occupy(cfg, t, late, HouseholdShape.SINGLE, work, 5);
        // Only one ration in the Granary.
        t = t.withNeeds(t.needs().withGranary(4));

        NeedsRules.Feeding f = NeedsRules.feed(cfg, t);
        var fed = f.town().residents().values().stream()
                .filter(r -> r.hungryDays() == 0).findFirst().orElseThrow();
        assertEquals(1, fed.arrivedOn(), "the newest people go hungry first");
    }

    @Test
    void shelterIsTheShareOfResidentsInAnUnNoticedCertifiedLease() {
        Town t = familyTown(100);
        assertEquals(100, NeedsRules.shelter(t, 10), 1e-9);
        Plot house = t.housePlots().get(0);
        t = t.withPlot(house.withNotice(new ifybi.rules.domain.Notice(
                ifybi.rules.domain.NoticeKind.SPOT_CHECK_FAILED, house.id(), "Dark", 10, 13)));
        assertEquals(0, NeedsRules.shelter(t, 11), 1e-9, "under notice, nobody is sheltered");
        assertEquals(100, NeedsRules.shelter(t, 14), 1e-9, "the notice expired");
    }

    @Test
    void distressTakesSevenRedDawnsAndClearsAtYellow() {
        Town t = Towns.hamlet(cfg).withNeeds(
                ifybi.rules.domain.Needs.of(10, 0, 100));
        assertEquals(NeedLevel.RED, NeedsRules.worstLevel(cfg, t));
        for (int day = 1; day <= 6; day++) {
            t = NeedsRules.advanceDistress(cfg, t, day);
            assertNull(t.distressSince(), "day " + day);
        }
        t = NeedsRules.advanceDistress(cfg, t, 7);
        assertNotNull(t.distressSince());
        assertEquals(Tier.HAMLET, t.rentTier(), "distress prices from the Hamlet column");

        Town recovered = t.withNeeds(t.needs().withSafety(50, 7).withGranary(1000));
        recovered = NeedsRules.advanceDistress(cfg, recovered, 8);
        assertNull(recovered.distressSince());
        assertFalse(recovered.inDistress());
    }

    @Test
    void greenDaysCountOnlyWhileEveryNeedIsGreen() {
        Town t = familyTown(1000);
        for (int day = 1; day <= 7; day++) {
            t = NeedsRules.advanceDistress(cfg, t, day);
        }
        assertEquals(7, t.greenDays());
        assertEquals(0, t.redDays());
    }

    @Test
    void tenPercentLeaveEachDawnUnderRedSafety() {
        assertEquals(0.10, NeedsRules.redSafetyExodusShare(cfg), 1e-9);
    }
}
