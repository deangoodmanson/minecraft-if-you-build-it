package ifybi.rules.property;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.agent.AgentRules;
import ifybi.rules.Config;
import ifybi.rules.core.Dice;
import ifybi.rules.domain.Household;
import ifybi.rules.domain.HouseholdShape;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Lease;
import ifybi.rules.domain.Link;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Resident;
import ifybi.rules.domain.RoadQuality;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import ifybi.rules.inspector.RentRules;
import ifybi.rules.market.Listing;
import ifybi.rules.market.MarketRules;
import ifybi.rules.mines.MineRules;
import ifybi.rules.needs.NeedsRules;
import ifybi.rules.residents.ArrivalRules;
import ifybi.rules.residents.HouseholdRules;
import ifybi.rules.residents.JobRules;
import ifybi.rules.score.ScoreRules;
import ifybi.rules.sim.Setup;
import ifybi.rules.sim.TownEnv;
import ifybi.rules.tiers.TierRules;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Property tests over the Domain Model's invariants (docs/02-domain-model.md,
 * docs/07-testing.md "Property tests"): random scenarios, asserting that prices
 * stay inside ranges, Households are always housed within capacity, the ledger is
 * never negative after payroll, Tiers never decrease, and no rule ever throws.
 */
class InvariantTest {

    private final Config cfg = Config.defaults();

    // ==================================================================
    // A random server, run for many dawns, checked every dawn
    // ==================================================================

    @ParameterizedTest
    @ValueSource(longs = {1L, 2L, 3L, 5L, 8L, 13L, 21L, 34L, 20260907L})
    void aRandomServerHoldsEveryInvariantForFourHundredDawns(long seed) {
        Dice setup = new Dice(seed);
        ifybi.rules.sim.World world = new ifybi.rules.sim.World(cfg, seed);
        world.autoPromote(true);

        int towns = 2 + setup.nextInt(5);
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < towns; i++) {
            TownEnv env = new TownEnv(
                    20 + setup.nextInt(80),           // Safety anywhere from red to green
                    setup.nextInt(12),                // days of Granary the owner keeps
                    setup.chance(0.5),                // does the owner empty the chest?
                    setup.nextInt(2000),              // Output chest room
                    setup.next() * 0.3,               // spot-check failure rate
                    setup.nextInt(101));              // Appeal
            UUID id = Setup.found(world, "Rand" + i, env,
                    new RoadQuality(setup.next(), setup.next(), setup.next(), setup.next()),
                    setup.chance(0.7)
                            ? Link.connected(setup.nextInt(8000), setup.next(), 1)
                            : Link.unconnected(setup.nextInt(4000), 1),
                    setup.nextInt(101));
            ids.add(id);
        }

        Map<UUID, Tier> highest = new java.util.LinkedHashMap<>();
        for (UUID id : ids) {
            highest.put(id, world.town(id).tier());
        }

        for (int dawn = 0; dawn < 400; dawn++) {
            final int d = dawn;
            assertDoesNotThrow(world::dawn, "a rule threw on dawn " + d + ", seed " + seed);

            if (dawn % 5 == 0) {
                for (UUID id : ids) {
                    Town t = world.town(id);
                    // Build something at random, sometimes badly.
                    if (t.plots().size() < t.tier().buildingCap(cfg)) {
                        if (setup.chance(0.6)) {
                            world.addHouse(id, 1 + setup.nextInt(5), 1 + setup.nextInt(4),
                                    setup.next());
                        } else {
                            JobKind[] jobs = {JobKind.QUARRIER, JobKind.FARMER,
                                    JobKind.LUMBERJACK, JobKind.FISHER, JobKind.BUTCHER,
                                    JobKind.SHEPHERD};
                            world.addWorkplace(id, jobs[setup.nextInt(jobs.length)],
                                    1 + setup.nextInt(5), 1 + setup.nextInt(4));
                        }
                    }
                    // Owners fiddle with prices, sometimes outside the range.
                    for (Plot p : t.housePlots()) {
                        if (p.lease() != null && setup.chance(0.1)) {
                            world.setPrice(id, p.id(), setup.next() * 60 - 10);
                        }
                    }
                }
            }

            for (UUID id : ids) {
                Town t = world.town(id);
                assertInvariants(t, world.day(), seed);
                assertTrue(t.tier().ordinal() >= highest.get(id).ordinal(),
                        "Tier decreased in " + t.name() + " at seed " + seed);
                highest.put(id, t.tier());
            }
        }
    }

    private void assertInvariants(Town t, int today, long seed) {
        String where = t.name() + " on dawn " + today + " at seed " + seed;

        // Lease.price and queuedPrice are inside the effective range.
        for (Plot p : t.housePlots()) {
            Lease lease = p.lease();
            if (lease == null) {
                continue;
            }
            int appeal = p.appraisal() == null
                    ? cfg.i("agent.appeal.neutral")
                    : p.appraisal().appealOrNeutral(cfg.i("agent.appeal.neutral"));
            Range range = RentRules.effectiveRange(cfg, t.rentTier(), p.grade(), appeal);
            assertTrue(range.contains(lease.price()),
                    "price " + lease.price() + " outside " + range + " in " + where);
            if (lease.queuedPrice() != null) {
                assertTrue(range.contains(lease.queuedPrice()),
                        "queued price outside the range in " + where);
            }
            // A Lease has a Household only once the Agent has been.
            if (lease.held()) {
                assertTrue(AgentRules.canTakeHousehold(p),
                        "a Household in an unappraised House in " + where);
            }
        }

        // OreMine.wage is inside its wage range.
        for (Plot p : t.minePlots()) {
            if (p.mine() != null && p.certification().wageRange() != null) {
                assertTrue(p.certification().wageRange().contains(p.mine().wage()),
                        "wage outside its range in " + where);
            }
        }

        // Households are housed, within capacity, and every member is a Resident.
        for (Household h : t.households().values()) {
            Plot house = t.plots().get(h.lease());
            assertTrue(house != null && house.isHouse(), "Household off a House in " + where);
            assertTrue(house.certified(), "Household in an uncertified House in " + where);
            assertTrue(h.size() <= house.capacity(),
                    "Household of " + h.size() + " in a " + house.capacity()
                            + "-bed House in " + where);
            assertTrue(house.lease() != null && h.id().equals(house.lease().household()),
                    "the Lease does not point back at its Household in " + where);
            for (UUID member : h.members()) {
                Resident r = t.residents().get(member);
                assertTrue(r != null, "a Household member is not a Resident in " + where);
                assertTrue(h.lease().equals(r.lease()),
                        "a Resident's Lease is not its Household's in " + where);
            }
        }

        // Every Resident belongs to exactly one Household.
        for (Resident r : t.residents().values()) {
            assertTrue(t.households().containsKey(r.household()),
                    "an orphaned Resident in " + where);
        }

        // The Tier's Resident cap counts every member.
        assertTrue(t.residentCount() <= t.tier().residentCap(cfg),
                "residents " + t.residentCount() + " over the "
                        + t.tier().key() + " cap in " + where);

        // The ledger is never negative once the dawn is over.
        assertTrue(t.ledger().marks() >= 0,
                "ledger " + t.ledger().marks() + " negative in " + where);
        assertTrue(t.ledger().treasuryUnits() >= 0, "negative Treasury in " + where);

        // The Claim never exceeds the Tier's cap.
        assertTrue(t.claim().area() <= t.tier().claimArea(cfg),
                "Claim over the cap in " + where);

        // The Score and its dimensions stay in 0..100.
        for (double v : new double[] {t.score().safety(), t.score().roads(),
                t.score().housing(), t.score().work(), t.score().beauty(), t.score().total()}) {
            assertTrue(v >= 0 && v <= 100, "a Score dimension left 0..100 in " + where);
        }

        // Desirability stays inside its documented band.
        double desirability = ArrivalRules.desirability(cfg, t);
        assertTrue(desirability >= cfg.d("desirability.min") - 1e-9
                        && desirability <= cfg.d("desirability.max") + 1e-9,
                "Desirability " + desirability + " out of band in " + where);

        // Travel stays inside 0.125 to 1.
        double travel = ArrivalRules.travel(cfg, t.link());
        assertTrue(travel >= 0.125 - 1e-9 && travel <= 1 + 1e-9,
                "Travel " + travel + " out of band in " + where);
    }

    // ==================================================================
    // No rule throws on random input
    // ==================================================================

    @Test
    void noRuleThrowsOnRandomInput() {
        Dice dice = new Dice(99);
        for (int i = 0; i < 20000; i++) {
            int grade = 1 + dice.nextInt(5);
            int appeal = dice.nextInt(101);
            Tier tier = Tier.values()[dice.nextInt(4)];
            double price = dice.next() * 100 - 20;
            double income = dice.next() * 60;

            assertDoesNotThrow(() -> {
                RentRules.effectiveRange(cfg, tier, grade, appeal);
                RentRules.certifiableGrade(cfg, tier, grade);
                AgentRules.multiplier(cfg, appeal);
                MarketRules.quality(cfg, grade, appeal);
                MarketRules.affordable(cfg, price, income);
                MarketRules.affordabilityCeiling(cfg, income);
                ifybi.rules.inspector.WageRules.range(cfg, grade);
                ifybi.rules.inspector.WageRules.mineCapacity(cfg, grade);
                ifybi.rules.inspector.WageRules.workplaceCapacity(cfg, grade);
                ifybi.rules.inspector.WageRules.tunnelGrade(cfg, dice.nextInt(1000));
                for (JobKind job : JobKind.values()) {
                    if (job.worldPaid()) {
                        JobRules.income(cfg, job, grade);
                    }
                    JobRules.unlocked(cfg, job, tier);
                }
                NeedsRules.safety(cfg, dice.next() * 2 - 0.5, dice.next() * 2 - 0.5,
                        dice.nextInt(200), dice.chance(0.5), dice.next() * 200);
                NeedsRules.safetyLevel(cfg, dice.next() * 200 - 50);
                NeedsRules.provisionsLevel(cfg, dice.next() * 20);
                NeedsRules.shelterLevel(cfg, dice.next() * 120);
                ScoreRules.roadsDimension(cfg, new RoadQuality(dice.next(), dice.next(),
                        dice.next(), dice.next()));
                ScoreRules.blendBeauty(cfg, dice.next() * 200 - 50, dice.next() * 200 - 50,
                        dice.chance(0.5));
                ifybi.rules.domain.OreMine mine = ifybi.rules.domain.OreMine.of(
                        dice.next() * 40, dice.nextInt(200) - 64, dice.next(),
                        dice.nextInt(50000), dice.nextInt(800000));
                for (ifybi.rules.domain.Product product : ifybi.rules.domain.Product.values()) {
                    MineRules.sweep(cfg, tier, product, mine, dice.nextInt(6),
                            dice.nextInt(100000));
                    MineRules.surveyPerDay(cfg, tier, product, mine, dice.nextInt(6));
                    MineRules.dawnsRemaining(cfg, tier, mine, dice.nextInt(6));
                }
            }, "threw on iteration " + i);
        }
    }

    @Test
    void randomRenewalsNeverThrowAndAlwaysDecideSomething() {
        Dice dice = new Dice(1234);
        for (int i = 0; i < 5000; i++) {
            List<Listing> pool = new ArrayList<>();
            int n = dice.nextInt(8);
            for (int j = 0; j < n; j++) {
                pool.add(new Listing(UUID.randomUUID(), UUID.randomUUID(),
                        Tier.values()[dice.nextInt(4)], 1 + dice.nextInt(5), dice.nextInt(101),
                        dice.next() * 40, 1 + dice.nextInt(4), dice.chance(0.5),
                        0.5 + dice.next() * 1.5, dice.next() * 50));
            }
            Listing current = new Listing(UUID.randomUUID(), UUID.randomUUID(), Tier.TOWN,
                    1 + dice.nextInt(5), dice.nextInt(101), dice.next() * 40,
                    1 + dice.nextInt(4), dice.chance(0.5), 0.5 + dice.next() * 1.5,
                    dice.next() * 50);
            HouseholdShape shape = HouseholdShape.values()[dice.nextInt(4)];
            var decision = assertDoesNotThrow(
                    () -> MarketRules.renew(cfg, dice, current, pool, shape));
            if (decision.kind() == MarketRules.Renewal.Kind.MOVE) {
                assertTrue(decision.target() != null);
                assertTrue(decision.target().capacity() >= shape.members(),
                        "moved into a House with too few beds");
                assertTrue(MarketRules.affordable(cfg, decision.target().price(),
                        decision.target().bestJobIncome()), "moved into an unaffordable House");
            } else {
                assertTrue(decision.target() == null);
            }
        }
    }

    @Test
    void aHouseholdIsNeverDrawnThatTheTownCannotHouse() {
        Dice dice = new Dice(555);
        for (int i = 0; i < 5000; i++) {
            int largest = dice.nextInt(6);
            int places = dice.nextInt(4);
            List<HouseholdShape> allowed = HouseholdRules.shapesHousable(largest, places);
            HouseholdShape shape = HouseholdRules.draw(cfg, dice, allowed);
            if (shape == null) {
                assertTrue(allowed.isEmpty() || mixIsAllZero(allowed));
                continue;
            }
            assertTrue(shape.members() <= largest, "drew a Household with nowhere to sleep");
            assertTrue(shape.children() <= places, "drew children with no School place");
        }
    }

    private boolean mixIsAllZero(List<HouseholdShape> allowed) {
        Map<HouseholdShape, Double> mix = new EnumMap<>(HouseholdRules.mix(cfg));
        for (HouseholdShape s : allowed) {
            if (mix.getOrDefault(s, 0.0) > 0) {
                return false;
            }
        }
        return true;
    }

    @Test
    void promotionNeverLeavesTheLedgerNegative() {
        Dice dice = new Dice(777);
        for (int i = 0; i < 2000; i++) {
            Tier from = Tier.values()[dice.nextInt(3)];
            Tier to = from.next();
            Town t = ifybi.rules.support.Towns.town(cfg, from);
            double fee = TierRules.feeMarks(cfg, to);
            double marks = dice.next() * fee;
            long units = (long) Math.ceil((fee - marks) / cfg.d("currency.marksPerUnit"))
                    + dice.nextInt(5);
            t = t.withLedger(new ifybi.rules.domain.Ledger(marks, 0, Math.max(0, units), 1));
            if (!TierRules.canPayFee(cfg, t, to)) {
                continue;
            }
            Town after = TierRules.promote(cfg, t, to);
            assertTrue(after.ledger().marks() >= -1e-9,
                    "ledger " + after.ledger().marks() + " after promotion to " + to);
            assertTrue(after.ledger().treasuryUnits() >= 0);
            assertTrue(after.tier().ordinal() > t.tier().ordinal());
            assertFalse(after.tier().ordinal() < t.tier().ordinal());
        }
    }
}
