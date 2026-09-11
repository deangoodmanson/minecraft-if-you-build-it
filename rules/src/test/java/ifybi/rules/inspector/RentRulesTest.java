package ifybi.rules.inspector;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Tier;
import ifybi.rules.economy.Economy;
import org.junit.jupiter.api.Test;

/**
 * The rent range, derived (docs/mechanics/04-inspector.md,
 * docs/mechanics/12-economy.md "Anchors"). There is no table to check row by
 * row any more; there are relations, and they are what is asserted.
 */
class RentRulesTest {

    private final Config cfg = Config.defaults();

    @Test
    void everyMaximumIsTheAffordabilityShareOfTheBestIncomeTheTierUnlocks() {
        double share = cfg.d("leases.affordabilityShare");
        for (Tier tier : Tier.values()) {
            for (int g = 1; g <= tier.maxHouseGrade(cfg); g++) {
                JobKind best = Economy.bestWorldPaidJob(cfg, tier, g);
                double ceiling = share * ifybi.rules.residents.JobRules.income(cfg, best, g);
                Range r = RentRules.baseRange(cfg, tier, g);
                assertTrue(r.max() <= ceiling + 1e-9,
                        tier.key() + " Grade " + g + ": max " + r.max()
                                + " above what " + best.key() + " can pay, " + ceiling);
                assertTrue(ceiling - r.max() < 1,
                        "rounding lost more than a mark at " + tier.key() + " Grade " + g);
            }
        }
    }

    @Test
    void everyMinimumIsTheRentFloorShareOfItsMaximum() {
        double floorShare = cfg.d("leases.rentFloorShare");
        for (Tier tier : Tier.values()) {
            for (int g = 1; g <= tier.maxHouseGrade(cfg); g++) {
                Range r = RentRules.baseRange(cfg, tier, g);
                assertEquals(Math.max(1, Math.ceil(floorShare * r.max() - 1e-9)), r.min(), 1e-9,
                        tier.key() + " Grade " + g);
                assertTrue(r.min() <= r.max());
            }
        }
    }

    @Test
    void aRangeNeverFallsAsGradeOrTierRises() {
        for (Tier tier : Tier.values()) {
            for (int g = 2; g <= tier.maxHouseGrade(cfg); g++) {
                assertTrue(RentRules.baseRange(cfg, tier, g).max()
                                > RentRules.baseRange(cfg, tier, g - 1).max(),
                        tier.key() + " Grade " + g);
            }
        }
        for (int g = 1; g <= 3; g++) {
            double previous = 0;
            for (Tier tier : Tier.values()) {
                double max = RentRules.baseRange(cfg, tier, g).max();
                assertTrue(max >= previous, "Grade " + g + " fell at " + tier.key());
                previous = max;
            }
        }
    }

    @Test
    void aDashMeansTheHousePassesAtTheHighestGradeTheTierAllows() {
        assertFalse(RentRules.available(cfg, Tier.HAMLET, 4));
        assertFalse(RentRules.available(cfg, Tier.VILLAGE, 5));
        assertEquals(3, RentRules.certifiableGrade(cfg, Tier.HAMLET, 5));
        assertEquals(4, RentRules.certifiableGrade(cfg, Tier.VILLAGE, 5));
        assertEquals(5, RentRules.certifiableGrade(cfg, Tier.CITY, 5));
        // A Grade 5 House in a Hamlet is priced on the Grade 3 row.
        assertEquals(RentRules.baseRange(cfg, Tier.HAMLET, 3),
                RentRules.baseRange(cfg, Tier.HAMLET, 5));
    }

    @Test
    void appealScalesOnlyTheMaximum() {
        Range base = RentRules.baseRange(cfg, Tier.TOWN, 3);
        Range at0 = RentRules.effectiveRange(cfg, Tier.TOWN, 3, 0);
        Range at50 = RentRules.effectiveRange(cfg, Tier.TOWN, 3, 50);
        Range at100 = RentRules.effectiveRange(cfg, Tier.TOWN, 3, 100);
        assertEquals(base.min(), at0.min(), 1e-9);
        assertEquals(base.min(), at100.min(), 1e-9);
        assertEquals(base.max() * 0.75, at0.max(), 1e-9);
        assertEquals(base.max(), at50.max(), 1e-9);
        assertEquals(base.max() * 1.25, at100.max(), 1e-9);
    }

    @Test
    void theAppealMultiplierIsPointSevenFivePlusAppealOverTwoHundred() {
        for (int appeal = 0; appeal <= 100; appeal += 5) {
            assertEquals(0.75 + appeal / 200.0, RentRules.appealMultiplier(cfg, appeal), 1e-9);
        }
    }

    @Test
    void thePlayerFacingWeeklyPricesAreTwoDecimalsAtThePeg() {
        double peg = cfg.d("currency.marksPerUnit");
        assertEquals("0.35-0.70", RentRules.baseRange(cfg, Tier.HAMLET, 1).perWeek(peg));
        assertEquals("0.70-1.40", RentRules.baseRange(cfg, Tier.VILLAGE, 3).perWeek(peg));
        assertEquals("1.40-3.33", RentRules.baseRange(cfg, Tier.CITY, 5).perWeek(peg));
    }

    @Test
    void distressPricesFromTheHamletColumn() {
        // Town.rentTier() returns HAMLET while in distress (07, 09).
        assertTrue(RentRules.baseRange(cfg, Tier.HAMLET, 3).max()
                < RentRules.baseRange(cfg, Tier.CITY, 3).max());
    }
}
