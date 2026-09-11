package ifybi.rules.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Product;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Tier;
import ifybi.rules.inspector.RentRules;
import ifybi.rules.inspector.WageRules;
import ifybi.rules.tiers.TierRules;
import org.junit.jupiter.api.Test;

/**
 * The relations the derived economy exists to guarantee
 * (docs/mechanics/12-economy.md, "Anchors"; docs/sim/findings.md F1).
 *
 * <p>These are the tests that used to be a reviewer's job. Every one of them
 * failed silently against the hand-written tables the derivation replaced.
 */
class EconomyTest {

    private final Config cfg = Config.defaults();

    // ==================================================================
    // Rent
    // ==================================================================

    @Test
    void everyRentMaximumIsAffordableBySomeJobTheTierUnlocksAtThatGrade() {
        double share = cfg.d("leases.affordabilityShare");
        for (Tier tier : Tier.values()) {
            for (int g = 1; g <= tier.maxHouseGrade(cfg); g++) {
                JobKind best = Economy.bestWorldPaidJob(cfg, tier, g);
                assertTrue(best != null, tier.key() + " unlocks no world-paid Job");
                double ceiling = share * Economy.income(cfg, best, g);
                double max = Economy.rentMax(cfg, tier, g);
                assertTrue(max <= ceiling + 1e-9,
                        tier.key() + " Grade " + g + ": rent max " + max
                                + " is above the " + ceiling + " a " + best.key() + " may pay");
            }
        }
    }

    @Test
    void aRentRangeIsNeverInvertedAndNeverFree() {
        for (Tier tier : Tier.values()) {
            for (int g = 1; g <= 5; g++) {
                Range r = RentRules.baseRange(cfg, tier, g);
                assertTrue(r.min() >= 1, tier.key() + " Grade " + g + " lets housing be free");
                assertTrue(r.max() >= r.min());
            }
        }
    }

    // ==================================================================
    // Wages
    // ==================================================================

    @Test
    void everyWageFloorLetsAWorkerRentAGradeOneHouse() {
        double share = cfg.d("leases.affordabilityShare");
        for (Tier tier : Tier.values()) {
            double floor = Economy.wageFloor(cfg, tier);
            double cheapest = Economy.rentMin(cfg, tier, 1);
            assertTrue(floor * share >= cheapest - 1e-9,
                    tier.key() + ": the floor wage of " + floor + " affords "
                            + floor * share + ", short of the cheapest Grade 1 House at "
                            + cheapest);
        }
    }

    @Test
    void aWageRangeIsNeverNarrowerThanTheMinimumSpread() {
        double spread = cfg.d("wages.minSpread");
        for (Tier tier : new Tier[] {Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
            double floor = Economy.wageFloor(cfg, tier);
            for (int g = 1; g <= 5; g++) {
                for (Product p : Product.values()) {
                    Range r = WageRules.mineRange(cfg, tier, p, g);
                    assertTrue(r.max() >= Math.floor(floor * spread + 1e-9),
                            p.key() + " at " + tier.key() + " Grade " + g + ": " + r);
                }
                assertTrue(WageRules.schoolRange(cfg, tier, g).max()
                        >= Math.floor(floor * spread + 1e-9));
            }
        }
    }

    // ==================================================================
    // Mines
    // ==================================================================

    @Test
    void everyProductReturnsTheTargetOnTheFloorWageAtEveryGradeAndTier() {
        // The boost is sized at the WEAKEST mine that can be built — a Grade 1 mine
        // at the Tier mines unlock — and not at `mines.referenceDigRate`, so the
        // promise holds at the bottom of the game and not only on paper
        // (docs/sim/findings.md F14). Every richer cell digs faster and returns more.
        double target = cfg.d("mines.returnTarget");
        for (Tier tier : new Tier[] {Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
            double floor = Economy.wageFloor(cfg, tier);
            for (int g = 1; g <= 5; g++) {
                for (Product p : Product.values()) {
                    double value = Economy.productMarksPerWorkerDay(cfg, p, tier, g);
                    assertTrue(value / floor >= target - 0.01,
                            p.key() + " at " + tier.key() + " Grade " + g + " returns "
                                    + value / floor + " on the floor wage of " + floor);
                }
            }
        }
    }

    @Test
    void everyProductStillReturnsThreeQuartersOfTheTargetAtItsCeiling() {
        // An owner who pays the top of the range still gets most of the target
        // back, whatever the product, the Grade or the Tier. Nothing is a money
        // printer either.
        double target = cfg.d("mines.returnTarget");
        for (Tier tier : new Tier[] {Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
            for (int g = 1; g <= 5; g++) {
                for (Product p : Product.values()) {
                    double value = Economy.productMarksPerWorkerDay(cfg, p, tier, g);
                    double ceiling = WageRules.mineRange(cfg, tier, p, g).max();
                    double got = value / ceiling;
                    assertTrue(got >= target * 0.75,
                            p.key() + " at " + tier.key() + " Grade " + g
                                    + " returns " + got + " at its ceiling of " + ceiling);
                    assertTrue(got <= target * 1.5,
                            p.key() + " at " + tier.key() + " Grade " + g
                                    + " returns " + got + ", a money printer");
                }
            }
        }
    }

    @Test
    void everyMineCanAtLeastPayItsFloorWageOutOfTheGround() {
        for (Tier tier : new Tier[] {Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
            double floor = Economy.wageFloor(cfg, tier);
            for (int g = 1; g <= 5; g++) {
                for (Product p : Product.values()) {
                    double value = Economy.productMarksPerWorkerDay(cfg, p, tier, g);
                    assertTrue(value >= floor,
                            p.key() + " at " + tier.key() + " Grade " + g
                                    + " returns " + value + " against a floor wage of " + floor);
                }
            }
        }
    }

    @Test
    void aBoostIsNeverBelowOneAndTheRichProductsKeepWhatTheyFind() {
        double weakest = Economy.weakestDigRate(cfg);
        double wanted = Economy.wageFloor(cfg, Economy.mineUnlockTier(cfg))
                * cfg.d("mines.returnTarget");
        for (Product p : Product.values()) {
            double boost = Economy.outputBoost(cfg, p);
            assertTrue(boost >= 1, p.key() + " boost " + boost);
            if (Economy.unboostedMarksAt(cfg, p, weakest) >= wanted) {
                assertEquals(1.0, boost, 1e-9, p.key() + " is rich and should keep what it finds");
            }
        }
        assertTrue(Economy.outputBoost(cfg, Product.STONE) > 1,
                "a stone mine cannot pay a living wage from the ground alone and is boosted");
        assertEquals(1.0, Economy.outputBoost(cfg, Product.COPPER), 1e-9);
        assertEquals(1.0, Economy.outputBoost(cfg, Product.COAL), 1e-9,
                "coal on the rock basis pays its own way at y 93");
    }

    // ==================================================================
    // Gated Jobs (docs/sim/findings.md F13)
    // ==================================================================

    @Test
    void noRentMaximumIsDerivedFromAGatedJob() {
        for (Tier tier : Tier.values()) {
            for (int g = 1; g <= tier.maxHouseGrade(cfg); g++) {
                JobKind best = Economy.bestWorldPaidJob(cfg, tier, g);
                assertTrue(best != null && !best.gated(cfg),
                        tier.key() + " Grade " + g + " derives its rent from the gated "
                                + (best == null ? "nothing" : best.key()));
            }
        }
        assertTrue(JobKind.SMITH.gated(cfg), "the Smith needs a certified iron Ore Mine");
        assertTrue(!JobKind.SCHOLAR.gated(cfg), "the Scholar needs nothing but a City");
    }

    @Test
    void everyTierBuysSomethingBesidesRoom() {
        // Village unlocks no world-paid Job, so it shares Hamlet's column and buys
        // room, Ore Mines and a School. Town and City each unlock one, so their
        // columns rise (04, 09).
        double hamlet = Economy.rentMax(cfg, Tier.HAMLET, 3);
        double town = Economy.rentMax(cfg, Tier.TOWN, 5);
        double city = Economy.rentMax(cfg, Tier.CITY, 5);
        assertEquals(8, hamlet, 1e-9);
        assertEquals(10, Economy.rentMax(cfg, Tier.VILLAGE, 4), 1e-9);
        assertEquals(13, town, 1e-9);
        assertEquals(19, city, 1e-9);
        assertTrue(city > town, "City must buy more than room");
        assertEquals(JobKind.SCHOLAR, Economy.bestWorldPaidJob(cfg, Tier.CITY, 5));
    }

    // ==================================================================
    // Tiers
    // ==================================================================

    @Test
    void tierCeilingsRiseMonotonically() {
        double previous = 0;
        for (Tier tier : Tier.values()) {
            double ceiling = Economy.tierCeilingMarks(cfg, tier);
            assertTrue(ceiling > previous,
                    tier.key() + " ceiling " + ceiling + " does not rise above " + previous);
            previous = ceiling;
        }
    }

    @Test
    void everyCharterFeeIsTenToFourteenDaysOfTheCurrentTiersCeiling() {
        for (Tier reaching : new Tier[] {Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
            double days = Economy.charterFeeDays(cfg, reaching);
            assertTrue(days >= 10 && days <= 14,
                    reaching.key() + " costs " + days + " days of the ceiling");
            assertEquals(Economy.charterFeeUnits(cfg, reaching) * cfg.d("currency.marksPerUnit"),
                    TierRules.feeMarks(cfg, reaching), 1e-9,
                    "a fee is a whole number of currency items");
        }
    }

    @Test
    void theDailyCapIsTheCapFactorTimesTheTiersCeiling() {
        for (Tier tier : Tier.values()) {
            assertEquals(Economy.tierCeilingMarks(cfg, tier) * cfg.d("payout.dailyCapFactor"),
                    tier.dailyCap(cfg), 1e-9, tier.key());
        }
    }
}
