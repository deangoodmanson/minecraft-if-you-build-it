package ifybi.rules.sim;

import ifybi.rules.Config;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Tier;
import ifybi.rules.inspector.RentRules;
import ifybi.rules.inspector.WageRules;
import ifybi.rules.market.MarketRules;
import ifybi.rules.residents.JobRules;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * How many dawns a price change takes to move Households
 * (docs/07-testing.md, the simulator's report list).
 *
 * <p>Two Towns of equal quality. Greedy has 8 Houses, Fair 16, so there is
 * somewhere to move to: a Household takes a whole House, and a server with as
 * many Households as Houses cannot relocate anyone. Arrivals are throttled with
 * {@code arrivals.rate} for the second and third experiments so vacancies survive
 * to the next renewal; at the shipped rate every Lease is taken the dawn it opens
 * and the market has no slack at all, which is the first experiment.
 *
 * <ol>
 *   <li><b>Priced out.</b> Greedy queues the top of the range, which is above the
 *       50% affordability ceiling. Tenants must go at renewal.
 *   <li><b>Poor value.</b> Greedy queues a price that is still affordable but
 *       several times Fair's. Tenants may go, if the 25% bar is cleared.
 * </ol>
 */
public final class PriceChangeScenario implements Scenario {

    private final int settleDawns;
    private final int observeDawns;

    public PriceChangeScenario(int settleDawns, int observeDawns) {
        this.settleDawns = settleDawns;
        this.observeDawns = observeDawns;
    }

    @Override
    public String id() {
        return "prices";
    }

    @Override
    public String title() {
        return "How long a price change takes to move Households";
    }

    @Override
    public String run(Config cfg, long seed) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(
                "Two Towns of equal quality, Greedy with 8 Houses and Fair with 16. Both%n"
                        + "settle for %d dawns at mid-range prices, then Greedy changes its price%n"
                        + "and Fair drops to the bottom of its range. Terms are %d dawns, so a%n"
                        + "change reaches a tenant only when its Term ends.%n%n",
                settleDawns, MarketRules.termDays(cfg)));

        double ceiling = MarketRules.affordabilityCeiling(cfg,
                JobRules.income(cfg, JobKind.QUARRIER, 5));
        var range = RentRules.effectiveRange(cfg, Tier.TOWN, 3, 55);
        sb.append(String.format(
                "A Grade 3 House in a Town at Appeal 55 rents for %s to %s marks a day. Its%n"
                        + "worker is a Grade 5 Quarrier on %s marks, so the affordability ceiling%n"
                        + "is %s marks: the top of the range is already above what the tenant may%n"
                        + "be charged.%n%n",
                Md.n1(range.min()), Md.n1(range.max()),
                Md.n1(JobRules.income(cfg, JobKind.QUARRIER, 5)), Md.n1(ceiling)));

        Result saturated = experiment(cfg, seed, PriceMove.TO_MAX);
        sb.append("**At the shipped arrival rate of ")
                .append(Md.n(cfg.d("arrivals.rate") / cfg.d("time.daysPerWeek")))
                .append(" Households a dawn, Greedy queueing the top of the range**\n\n")
                .append(summary(cfg, saturated)).append('\n');

        Config slack = cfg.with("arrivals.rate", 0.35);
        Result pricedOut = experiment(slack, seed, PriceMove.TO_MAX);
        sb.append("**Priced out, with `arrivals.rate` at 0.35 so vacancies survive**\n\n")
                .append(trace(pricedOut)).append('\n')
                .append(summary(slack, pricedOut)).append('\n');

        Result poorValue = experiment(slack, seed, PriceMove.TO_AFFORDABLE_HIGH);
        sb.append("**Poor value: Greedy queues ")
                .append(Md.n1(Math.min(ceiling, range.max())))
                .append(" marks, still affordable, against Fair's ")
                .append(Md.n1(range.min())).append(", same `arrivals.rate`**\n\n")
                .append(trace(poorValue)).append('\n')
                .append(summary(slack, poorValue)).append('\n');
        return sb.toString();
    }

    private enum PriceMove { TO_MAX, TO_AFFORDABLE_HIGH }

    private Result experiment(Config cfg, long seed, PriceMove move) {
        World world = new World(cfg, seed);
        UUID greedy = Setup.goodTown(world, "Greedy", 55, 60);
        UUID fair = Setup.goodTown(world, "Fair", 55, 60);

        int workGrade = 5;
        int workCap = WageRules.workplaceCapacity(cfg, workGrade);
        for (UUID id : List.of(greedy, fair)) {
            world.put(world.town(id).withTier(Tier.TOWN));
            int houses = id.equals(fair) ? 16 : 8;
            for (int i = 0; i < houses; i++) {
                world.addHouse(id, 3, 4, 0.5);
            }
            world.addWorkplace(id, JobKind.QUARRIER, workGrade, workCap);
            world.addWorkplace(id, JobKind.FARMER, workGrade, workCap);
            world.addWorkplace(id, JobKind.LUMBERJACK, workGrade, workCap);
            world.addWorkplace(id, JobKind.FISHER, workGrade, workCap);
        }

        world.dawns(settleDawns);
        int greedyBefore = world.town(greedy).residentCount();
        int fairBefore = world.town(fair).residentCount();
        int changedOn = world.day();

        double ceiling = MarketRules.affordabilityCeiling(cfg,
                JobRules.income(cfg, JobKind.QUARRIER, workGrade));
        for (Plot p : world.town(greedy).housePlots()) {
            var r = RentRules.effectiveRange(cfg, world.town(greedy).rentTier(), p.grade(),
                    world.appealOf(p));
            double wanted = move == PriceMove.TO_MAX ? r.max() : Math.min(ceiling, r.max());
            world.setPrice(greedy, p.id(), wanted);
        }
        for (Plot p : world.town(fair).housePlots()) {
            var r = RentRules.effectiveRange(cfg, world.town(fair).rentTier(), p.grade(),
                    world.appealOf(p));
            world.setPrice(fair, p.id(), r.min());
        }

        List<int[]> trace = new ArrayList<>();
        int movesOutBefore = world.stats().movesOutOfTown.getOrDefault(greedy, 0);
        int movesInBefore = world.stats().movesIntoTown.getOrDefault(fair, 0);
        int firstOut = -1;
        int firstMove = -1;
        for (int d = 0; d < observeDawns; d++) {
            world.dawn();
            int out = world.stats().movesOutOfTown.getOrDefault(greedy, 0) - movesOutBefore;
            int in = world.stats().movesIntoTown.getOrDefault(fair, 0) - movesInBefore;
            if (firstOut < 0 && out > 0) {
                firstOut = world.day();
            }
            if (firstMove < 0 && in > 0) {
                firstMove = world.day();
            }
            if (d % 15 == 0 || d == observeDawns - 1) {
                trace.add(new int[] {world.day(), world.town(greedy).residentCount(),
                        world.town(fair).residentCount(), out, in});
            }
        }
        return new Result(world, greedy, fair, greedyBefore, fairBefore, changedOn, firstOut,
                firstMove, trace);
    }

    private static Md trace(Result r) {
        Md t = new Md("Dawn", "Greedy residents", "Fair residents",
                "Households out of Greedy", "Households into Fair");
        for (int[] row : r.trace()) {
            t.row(row[0], row[1], row[2], row[3], row[4]);
        }
        return t;
    }

    private static Md summary(Config cfg, Result r) {
        Stats s = r.world().stats();
        Md m = new Md("Measure", "Value");
        m.row("Residents in Greedy at the change", r.greedyBefore());
        m.row("Residents in Fair at the change", r.fairBefore());
        m.row("Price changed on dawn", r.changedOn());
        m.row("First Household out of Greedy",
                r.firstOut() < 0 ? "none" : "dawn " + r.firstOut());
        m.row("Dawns from the change to that",
                r.firstOut() < 0 ? "-" : r.firstOut() - r.changedOn());
        m.row("First Household into Fair",
                r.firstMove() < 0 ? "none" : "dawn " + r.firstMove());
        m.row("Term length", MarketRules.termDays(cfg));
        m.row("Residents in Greedy at the end", r.world().town(r.greedy()).residentCount());
        m.row("Residents in Fair at the end", r.world().town(r.fair()).residentCount());
        m.row("Renewals reached", s.renewals());
        m.row("Renewal rate (signed again)", Md.pct(s.renewalRate()));
        m.row("Relocation rate (moved)", Md.pct(s.relocationRate()));
        m.row("Left at renewal", s.renewalsLeave);
        m.row("Renewals that saw a " + Md.pct(cfg.d("leases.relocationImprovement"))
                + "-better Lease", s.renewalsWithBetterOffer);
        m.row("...of those, in a less desirable town (no longer refused)",
                s.renewalsBlockedByDesirability);
        return m;
    }

    private record Result(World world, UUID greedy, UUID fair, int greedyBefore, int fairBefore,
                          int changedOn, int firstOut, int firstMove, List<int[]> trace) {
    }
}
