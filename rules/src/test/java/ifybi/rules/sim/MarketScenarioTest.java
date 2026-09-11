package ifybi.rules.sim;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.agent.AgentRules;
import ifybi.rules.Config;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Lease;
import ifybi.rules.domain.Plot;
import ifybi.rules.inspector.RentRules;
import ifybi.rules.inspector.WageRules;
import ifybi.rules.market.MarketRules;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The two market assertions docs/07-testing.md names as the first two in the
 * market suite: "a House certified on day 1 takes no Household before day 8, and
 * a Household's rent does not change until its Term ends."
 */
class MarketScenarioTest {

    private final Config cfg = Config.defaults();

    private World filledTown() {
        World world = new World(cfg, 20260907L);
        UUID town = Setup.goodTown(world, "Market", 55, 60);
        int cap = WageRules.workplaceCapacity(cfg, 5);
        world.addWorkplace(town, JobKind.QUARRIER, 5, cap);
        world.addWorkplace(town, JobKind.FARMER, 5, cap);
        return world;
    }

    @Test
    void aHouseCertifiedOnDayOneTakesNoHouseholdBeforeDayEight() {
        World world = filledTown();
        UUID town = world.towns().keySet().iterator().next();
        assertEquals(1, world.day(), "certified on day 1");
        UUID house = world.addHouse(town, 3, 4, 0.5);
        assertEquals(1 + AgentRules.arrivalDays(cfg),
                world.town(town).plots().get(house).appraisal().bookedFor());

        for (int day = 2; day <= 7; day++) {
            world.dawn();
            Plot p = world.town(town).plots().get(house);
            assertFalse(p.lease().held(),
                    "a Household moved in on dawn " + day + ", before the Agent");
            assertFalse(p.appraisal().appraised(), "the Agent has not been on dawn " + day);
            assertTrue(world.marketPool().isEmpty(),
                    "an unappraised House must not be listed on dawn " + day);
        }

        world.dawn();
        assertEquals(8, world.day());
        Plot p = world.town(town).plots().get(house);
        assertTrue(p.appraisal().appraised(), "the Agent came on the booked dawn");
        assertEquals(8, p.appraisal().appraisedOn());
        assertTrue(p.lease().held(), "and the House let the same dawn");
    }

    @Test
    void aHouseholdsRentDoesNotChangeUntilItsTermEnds() {
        World world = filledTown();
        UUID town = world.towns().keySet().iterator().next();
        UUID house = world.addHouse(town, 3, 4, 0.5);
        while (!world.town(town).plots().get(house).lease().held()) {
            world.dawn();
        }
        Plot p = world.town(town).plots().get(house);
        double signedAt = p.lease().price();
        int termEnds = p.lease().termEndsOn();
        assertEquals(world.day() + MarketRules.termDays(cfg), termEnds);

        // The owner asks for the top of the range the very next dawn.
        var range = RentRules.effectiveRange(cfg, world.town(town).rentTier(), p.grade(),
                world.appealOf(p));
        world.setPrice(town, house, range.max());
        assertTrue(range.max() > signedAt, "the ask really is higher");

        UUID household = p.lease().household();
        while (world.day() < termEnds) {
            Lease lease = world.town(town).plots().get(house).lease();
            assertEquals(signedAt, lease.price(), 1e-9,
                    "the charged price moved on dawn " + world.day());
            assertNotNull(lease.queuedPrice(), "the change is queued, not applied");
            assertEquals(household, lease.household(), "and the Household is undisturbed");
            world.dawn();
        }

        Lease renewed = world.town(town).plots().get(house).lease();
        assertEquals(range.max(), renewed.price(), 1e-9,
                "the queued price applies on the renewal dawn");
    }
}
