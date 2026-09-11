package ifybi.rules.market;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.core.Dice;
import ifybi.rules.domain.HouseholdShape;
import ifybi.rules.domain.Lease;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Tier;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The value formula, affordability, Terms and renewal (docs/mechanics/05). */
class MarketRulesTest {

    private final Config cfg = Config.defaults();

    private static Listing listing(double price, int grade, int appeal, int capacity,
                                   double desirability, double income) {
        return new Listing(UUID.randomUUID(), UUID.randomUUID(), Tier.TOWN, grade, appeal,
                price, capacity, true, desirability, income);
    }

    @Test
    void aGradeThreeHouseAtAppealFiftyIsWorthTen() {
        assertEquals(10.0, MarketRules.quality(cfg, 3, 50), 1e-9);
    }

    @Test
    void qualityIsFourPlusTwoPerGradeTimesTheAppealMultiplier() {
        for (int grade = 1; grade <= 5; grade++) {
            for (int appeal : new int[] {0, 50, 100}) {
                double m = 0.75 + appeal / 200.0;
                assertEquals((4 + 2 * grade) * m, MarketRules.quality(cfg, grade, appeal), 1e-9);
            }
        }
    }

    @Test
    void valueIsQualityOverPriceTimesDesirability() {
        Listing l = listing(5, 3, 50, 4, 1.5, 40);
        assertEquals(10.0 / 5 * 1.5, MarketRules.value(cfg, l), 1e-9);
    }

    @Test
    void rentMayNotExceedHalfTheWorkersIncome() {
        assertTrue(MarketRules.affordable(cfg, 8, 16));
        assertFalse(MarketRules.affordable(cfg, 8.01, 16));
        assertEquals(8.0, MarketRules.affordabilityCeiling(cfg, 16), 1e-9);
    }

    @Test
    void eligibilityWantsABedForEveryMemberASchoolPlaceAndAnAffordablePrice() {
        Listing small = listing(4, 3, 50, 2, 1.0, 40);
        Listing dear = listing(30, 3, 50, 4, 1.0, 40);
        Listing noSchool = new Listing(UUID.randomUUID(), UUID.randomUUID(), Tier.TOWN, 3, 50,
                4, 4, false, 1.0, 40);
        Listing good = listing(4, 3, 50, 4, 1.0, 40);
        List<Listing> pool = List.of(small, dear, noSchool, good);

        assertEquals(List.of(small, noSchool, good),
                MarketRules.eligible(cfg, pool, HouseholdShape.SINGLE),
                "a single needs no School place, and cannot afford the dear one");
        assertEquals(List.of(good),
                MarketRules.eligible(cfg, pool, HouseholdShape.FAMILY_TWO_CHILDREN),
                "a family of four needs four beds and a School place");
    }

    @Test
    void choiceIsWeightedByValueSoTheBetterDealFillsFaster() {
        Listing cheap = listing(2, 3, 50, 4, 1.0, 40);
        Listing dear = listing(8, 3, 50, 4, 1.0, 40);
        Dice dice = new Dice(42);
        int cheapWins = 0;
        for (int i = 0; i < 2000; i++) {
            var pick = MarketRules.choose(cfg, dice, List.of(cheap, dear),
                    HouseholdShape.SINGLE);
            if (pick.orElseThrow().equals(cheap)) {
                cheapWins++;
            }
        }
        // Four times the value, so about four in five, but never all of them.
        assertTrue(cheapWins > 1400 && cheapWins < 1900, "cheap won " + cheapWins + " of 2000");
    }

    @Test
    void aTermIsSixtyDaysAndDoesNotRenewEarly() {
        assertEquals(60, MarketRules.termDays(cfg));
        assertEquals(68, MarketRules.termEnd(cfg, 8));
        Lease held = Lease.priced(6, 8).signedBy(UUID.randomUUID(), 68);
        for (int day = 8; day < 68; day++) {
            assertFalse(MarketRules.renewalDue(held, day), "day " + day);
        }
        assertTrue(MarketRules.renewalDue(held, 68));
    }

    @Test
    void aPriceChangeOnAHeldLeaseIsQueuedAndAppliedAtRenewal() {
        Range range = new Range(4, 10);
        Lease held = Lease.priced(6, 8).signedBy(UUID.randomUUID(), 68);
        Lease queued = MarketRules.setPrice(cfg, held, 9, range);
        assertEquals(6, queued.price(), 1e-9, "the charged price is locked for the Term");
        assertEquals(9, queued.queuedPrice(), 1e-9);
        assertEquals(9, MarketRules.renewalPrice(cfg, queued, range), 1e-9);
    }

    @Test
    void aPriceChangeOnAnOpenLeaseTakesEffectAtOnce() {
        Range range = new Range(4, 10);
        Lease open = Lease.priced(6, 8);
        assertEquals(9, MarketRules.setPrice(cfg, open, 9, range).price(), 1e-9);
    }

    @Test
    void pricesAreAlwaysClampedToTheRange() {
        Range range = new Range(4, 10);
        assertEquals(10, MarketRules.setPrice(cfg, Lease.priced(6, 1), 99, range).price(), 1e-9);
        assertEquals(4, MarketRules.setPrice(cfg, Lease.priced(6, 1), 0, range).price(), 1e-9);

        Lease held = Lease.priced(9, 1).signedBy(UUID.randomUUID(), 61).withQueuedPrice(9.5);
        Lease clamped = MarketRules.clampToRange(held, new Range(4, 7));
        assertEquals(7, clamped.price(), 1e-9, "a fall in Grade lowers the price");
        assertEquals(7, clamped.queuedPrice(), 1e-9, "and the queued one with it");
    }

    @Test
    void aHouseholdStaysUnlessSomethingIsFifteenPercentBetter() {
        Listing here = listing(4, 3, 50, 4, 1.0, 40);
        Listing barelyBetter = listing(3.6, 3, 50, 4, 1.0, 40);   // 1.11x
        Listing clearlyBetter = listing(3.0, 3, 50, 4, 1.0, 40);  // 1.33x
        Dice dice = new Dice(1);

        assertEquals(MarketRules.Renewal.Kind.STAY,
                MarketRules.renew(cfg, dice, here, List.of(barelyBetter),
                        HouseholdShape.SINGLE).kind());
        assertEquals(MarketRules.Renewal.Kind.MOVE,
                MarketRules.renew(cfg, dice, here, List.of(clearlyBetter),
                        HouseholdShape.SINGLE).kind());
    }

    @Test
    void aBetterDealInALessDesirableTownIsTakenBecauseValueAlreadyCarriesDesirability() {
        // docs/sim/findings.md F4: the extra Desirability test was redundant and
        // blocking; `value` already multiplies by Desirability.
        Listing here = listing(4, 3, 50, 4, 1.5, 40);
        Listing cheaperButDrearier = listing(1.5, 3, 50, 4, 1.0, 40);
        var decision = MarketRules.renew(cfg, new Dice(1), here, List.of(cheaperButDrearier),
                HouseholdShape.SINGLE);
        assertEquals(MarketRules.Renewal.Kind.MOVE, decision.kind());
        assertEquals(1, decision.betterOffers());
        assertEquals(1, decision.blockedByDesirability(), "counted for the report only");
    }

    @Test
    void aHouseholdPricedOutMustMoveAndLeavesWhenNothingSuits() {
        Listing unaffordable = listing(30, 3, 50, 4, 1.0, 40);
        Listing elsewhere = listing(4, 3, 50, 4, 0.5, 40);
        assertEquals(MarketRules.Renewal.Kind.MOVE,
                MarketRules.renew(cfg, new Dice(1), unaffordable, List.of(elsewhere),
                        HouseholdShape.SINGLE).kind(),
                "a forced move ignores the 25% bar and the Desirability test");
        assertEquals(MarketRules.Renewal.Kind.LEAVE,
                MarketRules.renew(cfg, new Dice(1), unaffordable, List.of(),
                        HouseholdShape.SINGLE).kind());
    }
}
