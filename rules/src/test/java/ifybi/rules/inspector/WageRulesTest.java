package ifybi.rules.inspector;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.domain.Product;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Tier;
import ifybi.rules.economy.Economy;
import org.junit.jupiter.api.Test;

/** The wage range and the mine Grade table (docs/mechanics/13-mines.md). */
class WageRulesTest {

    private final Config cfg = Config.defaults();

    @Test
    void theWageFloorLetsAWorkerRentAGradeOneHouseAtEveryTier() {
        double share = cfg.d("leases.affordabilityShare");
        for (Tier tier : Tier.values()) {
            double floor = WageRules.floor(cfg, tier);
            double cheapest = RentRules.baseRange(cfg, tier, 1).min();
            assertTrue(floor * share >= cheapest - 1e-9,
                    tier.key() + ": a worker on " + floor + " cannot pay " + cheapest);
        }
    }

    @Test
    void everyWageRangeIsAtLeastTheMinimumSpread() {
        double spread = cfg.d("wages.minSpread");
        for (Tier tier : new Tier[] {Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
            double floor = WageRules.floor(cfg, tier);
            for (int g = 1; g <= 5; g++) {
                for (Product p : Product.values()) {
                    Range r = WageRules.mineRange(cfg, tier, p, g);
                    assertEquals(floor, r.min(), 1e-9);
                    assertTrue(r.max() >= Math.floor(floor * spread + 1e-9),
                            p.key() + " at " + tier.key() + " Grade " + g + ": " + r);
                    assertTrue(r.max() > r.min(), "a degenerate range at " + p.key());
                }
                Range school = WageRules.schoolRange(cfg, tier, g);
                assertEquals(floor, school.min(), 1e-9);
                assertTrue(school.max() > school.min());
            }
        }
    }

    @Test
    void aSchoolsCeilingIsTheCeilingFactorOfTheBestIncomeTheTierUnlocks() {
        double factor = cfg.d("wages.ceilingFactor");
        for (Tier tier : new Tier[] {Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
            for (int g = 1; g <= 5; g++) {
                double want = Math.floor(factor * Economy.bestWorldPaidIncome(cfg, tier, g)
                        + 1e-9);
                double got = WageRules.schoolRange(cfg, tier, g).max();
                assertTrue(got >= want - 1e-9 && got - want < 1e-9 + WageRules.floor(cfg, tier),
                        tier.key() + " Grade " + g + ": " + got + " against " + want);
            }
        }
    }

    @Test
    void aRicherProductCanOfferAHigherWageThanAPoorerOne() {
        // Copper is the richest thing in the ground (docs/sim/densities.md);
        // granite is among the poorest. At the Grade where the ground starts to
        // matter, copper's ceiling is the higher of the two.
        Range copper = WageRules.mineRange(cfg, Tier.VILLAGE, Product.COPPER, 5);
        Range granite = WageRules.mineRange(cfg, Tier.VILLAGE, Product.GRANITE, 5);
        assertTrue(copper.max() > granite.max(),
                "copper " + copper + " against granite " + granite);
    }

    @Test
    void mineCapacityIsOneWorkerPerGrade() {
        for (int g = 1; g <= 5; g++) {
            assertEquals(g, WageRules.mineCapacity(cfg, g));
        }
    }

    @Test
    void workplaceCapacityMatchesTheStructuresTable() {
        assertEquals(1, WageRules.workplaceCapacity(cfg, 1));
        assertEquals(1, WageRules.workplaceCapacity(cfg, 2));
        assertEquals(2, WageRules.workplaceCapacity(cfg, 3));
        assertEquals(3, WageRules.workplaceCapacity(cfg, 4));
        assertEquals(4, WageRules.workplaceCapacity(cfg, 5));
    }

    @Test
    void tunnelGradeStepsAtTheDocsThresholds() {
        assertEquals(0, WageRules.tunnelGrade(cfg, 59));
        assertEquals(1, WageRules.tunnelGrade(cfg, 60));
        assertEquals(1, WageRules.tunnelGrade(cfg, 119));
        assertEquals(2, WageRules.tunnelGrade(cfg, 120));
        assertEquals(3, WageRules.tunnelGrade(cfg, 200));
        assertEquals(4, WageRules.tunnelGrade(cfg, 320));
        assertEquals(5, WageRules.tunnelGrade(cfg, 500));
        assertEquals(5, WageRules.tunnelGrade(cfg, 5000));
    }

    @Test
    void railsAddAGradeAndTheBuildingCapsIt() {
        assertEquals(4, WageRules.mineGrade(cfg, 200, true, 5), "rails lift Grade 3 to 4");
        assertEquals(3, WageRules.mineGrade(cfg, 200, false, 5));
        assertEquals(2, WageRules.mineGrade(cfg, 200, true, 2), "a shed caps a good mine");
        assertEquals(5, WageRules.mineGrade(cfg, 500, true, 5), "capped at 5");
        assertEquals(0, WageRules.mineGrade(cfg, 59, true, 5), "under 60 lit blocks fails");
    }
}
