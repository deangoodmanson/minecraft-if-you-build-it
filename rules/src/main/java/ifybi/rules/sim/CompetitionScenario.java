package ifybi.rules.sim;

import ifybi.rules.Config;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import ifybi.rules.inspector.RentRules;
import ifybi.rules.market.MarketRules;
import ifybi.rules.residents.ArrivalRules;
import ifybi.rules.residents.JobRules;
import ifybi.rules.score.ScoreRules;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Scenario (a): two to ten towns of varied quality competing for Households over
 * 400 dawns (docs/05-roadmap.md, the Simulator track).
 *
 * <p>Each town differs in Appeal, Safety, road quality, distance to the hub, and
 * how close to the top of its rent range the owner prices. Every town builds a
 * new certified structure every few dawns up to its Tier's Building cap, and
 * promotes as soon as it qualifies and can pay the fee.
 */
public final class CompetitionScenario implements Scenario {

    private final int townCount;
    private final int dawns;

    public CompetitionScenario(int townCount, int dawns) {
        this.townCount = townCount;
        this.dawns = dawns;
    }

    @Override
    public String id() {
        return "market";
    }

    @Override
    public String title() {
        return "(a) Towns competing for Households";
    }

    @Override
    public String run(Config cfg, long seed) {
        World world = new World(cfg, seed);
        world.autoPromote(true);

        List<UUID> ids = new ArrayList<>();
        Map<UUID, Double> pricePolicy = new LinkedHashMap<>();
        Map<UUID, Integer> houseGrade = new LinkedHashMap<>();
        Map<UUID, Integer> workGrade = new LinkedHashMap<>();
        for (int i = 0; i < townCount; i++) {
            double q = townCount == 1 ? 1.0 : (double) i / (townCount - 1);
            int appeal = (int) Math.round(25 + 60 * q);
            double beauty = 30 + 45 * q;
            int distance = (int) Math.round(3200 - 2700 * q);
            double lit = 0.2 + 0.75 * q;
            UUID id = q >= 0.6
                    ? Setup.goodTown(world, "Town" + (i + 1), appeal, beauty)
                    : Setup.plainTown(world, "Town" + (i + 1), appeal, beauty, distance, lit);
            world.setEnv(id, world.env(id).withAppeal(appeal));
            ids.add(id);
            // The greedy owners are the appealing ones; the plain ones undercut.
            pricePolicy.put(id, 0.25 + 0.6 * q);
            houseGrade.put(id, 1 + (int) Math.round(3 * q));
            // Housing and work have to grow together: a town of Grade 5 houses and
            // Grade 1 workplaces cannot afford its own rent (05, "Affordability").
            workGrade.put(id, 1 + (int) Math.round(4 * q));
        }

        // Seed each town with two Houses and two Workplaces.
        for (UUID id : ids) {
            world.addHouse(id, houseGrade.get(id), 4, pricePolicy.get(id));
            world.addHouse(id, houseGrade.get(id), 2, pricePolicy.get(id));
            int wg = workGrade.get(id);
            int cap = ifybi.rules.inspector.WageRules.workplaceCapacity(cfg, wg);
            world.addWorkplace(id, JobKind.QUARRIER, wg, cap);
            world.addWorkplace(id, JobKind.FARMER, wg, cap);
        }

        int buildEvery = 6;
        // From the over-building dawn on, the best-placed towns keep building
        // past what the ladder asks for: a Workplace and two cheap Houses every
        // twelve dawns, so the market has vacancies worth moving to and the
        // relocation rule (05, "Terms") is exercised rather than starved (F16).
        int overbuildFrom = cfg.i("sim.overbuildFromDawn");
        List<UUID> overbuilders = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            double q = townCount == 1 ? 1.0 : (double) i / (townCount - 1);
            if (q >= 0.8) {
                overbuilders.add(ids.get(i));
            }
        }
        for (int d = 0; d < dawns; d++) {
            world.dawn();
            if (world.day() % buildEvery == 0) {
                for (UUID id : ids) {
                    develop(world, id, houseGrade.get(id), workGrade.get(id),
                            pricePolicy.get(id));
                }
            }
            if (world.day() >= overbuildFrom && world.day() % 12 == 0) {
                for (UUID id : overbuilders) {
                    Town t = world.town(id);
                    if (t.plots().size() + 3 > t.tier().buildingCap(cfg)) {
                        continue;
                    }
                    int places = t.workplacePlots().size() + t.minePlots().size();
                    addWorkplace(world, id, places, workGrade.get(id));
                    world.addHouse(id, houseGrade.get(id), 4, 0.0);
                    world.addHouse(id, houseGrade.get(id), 2, 0.0);
                }
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%d towns, %d dawns, seed %d.%n%n", townCount, dawns, seed));

        sb.append(affordability(cfg));

        Md towns = new Md("Town", "Tier", "Appeal", "Work Grade", "Residents", "Houses",
                "Houses let", "Leases open", "Jobs free", "Asking price",
                "Ceiling on the best free Job", "Rent, marks/day", "Desirability", "Score");
        for (UUID id : ids) {
            Town t = world.town(id);
            int let = 0;
            for (Plot p : t.housePlots()) {
                if (p.lease() != null && p.lease().held()) {
                    let++;
                }
            }
            double rent = world.stats().rentByTown.getOrDefault(id, 0.0) / dawns;
            double asking = 0;
            int open = 0;
            for (Plot p : t.housePlots()) {
                if (p.lease() != null && !p.lease().held()) {
                    asking += p.lease().price();
                    open++;
                }
            }
            double ceiling = MarketRules.affordabilityCeiling(cfg, world.bestJobIncome(id));
            towns.row(t.name(), t.tier().key(), world.env(id).houseAppeal(), workGrade.get(id),
                    t.residentCount(), t.housePlots().size(),
                    let + "/" + t.housePlots().size(),
                    ScoreRules.openLeases(t, world.day()),
                    ScoreRules.freeJobs(cfg, t, world.day()),
                    open == 0 ? "-" : Md.n1(asking / open),
                    ceiling <= 0 ? "none free" : Md.n1(ceiling),
                    Md.n(rent), Md.n(ArrivalRules.desirability(cfg, t)),
                    Md.n1(t.score().total()));
        }
        sb.append(towns).append('\n');

        Md byTier = new Md("Tier", "Rent collected, marks", "Share");
        double total = 0;
        for (double v : world.stats().rentByTier.values()) {
            total += v;
        }
        for (Tier tier : Tier.values()) {
            double v = world.stats().rentByTier.getOrDefault(tier.key(), 0.0);
            if (v <= 0) {
                continue;
            }
            byTier.row(tier.key(), Md.n(v), total == 0 ? "-" : Md.pct(v / total));
        }
        sb.append("**Income by Tier over the run**\n\n").append(byTier).append('\n');

        int[] beds = world.beds();
        int[] houses = world.houses();
        Stats s = world.stats();
        Md summary = new Md("Measure", "Value");
        summary.row("Population", world.population());
        summary.row("Houses", houses[0]);
        summary.row("Houses let (the Housing dimension)", houses[1] + " ("
                + Md.pct(houses[0] == 0 ? 0 : (double) houses[1] / houses[0]) + ")");
        summary.row("Beds", beds[0]);
        summary.row("Beds filled", beds[1] + " (" + Md.pct(beds[0] == 0 ? 0
                : (double) beds[1] / beds[0]) + ")");
        summary.row("Arrivals (members)", s.arrivals);
        summary.row("Arrival draws with no affordable open Lease", s.arrivalsTurnedAway);
        int[] work = world.jobsAndLeases();
        summary.row("Jobs free across the server", work[0]);
        summary.row("Leases open across the server", work[1]);
        summary.row("Departures (members)", s.departures);
        summary.row("Renewals reached", s.renewals());
        summary.row("Renewal rate (signed again)", Md.pct(s.renewalRate()));
        summary.row("Relocation rate (moved)", Md.pct(s.relocationRate()));
        summary.row("Left at renewal", s.renewalsLeave);
        summary.row("Renewals that saw a "
                + Md.pct(cfg.d("leases.relocationImprovement")) + "-better Lease",
                s.renewalsWithBetterOffer);
        summary.row("...of those, in a less desirable town (no longer refused)",
                s.renewalsBlockedByDesirability);
        summary.row("Rent collected, marks", Md.n(s.rentMarks));
        summary.row("Currency items delivered", s.unitsDelivered);
        summary.row("Food to Granaries, hunger points", Md.n(s.foodPoints));
        summary.row("Effects handed to the reader", s.effects);
        sb.append("**Server totals**\n\n").append(summary).append('\n');

        if (!s.departuresByReason.isEmpty()) {
            Md why = new Md("Reason", "Members");
            s.departuresByReason.forEach((k, v) -> why.row(k, v));
            sb.append("**Why Households left**\n\n").append(why).append('\n');
        }

        if (!s.promotedOn.isEmpty()) {
            Md promo = new Md("Promotion", "Dawn");
            s.promotedOn.forEach((k, v) -> promo.row(k, v));
            sb.append("**Promotions**\n\n").append(promo).append('\n');
        }
        return sb.toString();
    }

    /**
     * The 50% affordability rule against the Inspector's rent ranges: what the
     * best Job a Tier offers can actually pay for (05, 06, 04).
     */
    static String affordability(Config cfg) {
        StringBuilder sb = new StringBuilder();
        sb.append("**What a worker can afford against the rent range**\n\n")
                .append("A Household's rent may not exceed `leases.affordabilityShare` of its\n")
                .append("worker's income (05). The ceiling column is half the income of the best\n")
                .append("**ungated** world-paid Job the Tier unlocks, at Grade 5: a gated Job is\n")
                .append("one a town may not have, so no rent is derived from it (04, F13). The\n")
                .append("gated column says what a town that did build the gate could pay.\n\n");
        Md t = new Md("Tier", "Best ungated Job at Grade 5", "Income, marks/day", "Rent ceiling",
                "Best Job counting the gated ones", "Top of the Grade range at Appeal 50",
                "at Appeal 100", "Reachable?");
        for (Tier tier : Tier.values()) {
            JobKind bestJob = ifybi.rules.economy.Economy.bestWorldPaidJob(cfg, tier, 5);
            double bestIncome = bestJob == null ? 0 : JobRules.income(cfg, bestJob, 5);
            JobKind withGated = ifybi.rules.economy.Economy.bestWorldPaidJob(cfg, tier, 5, true);
            double ceiling = MarketRules.affordabilityCeiling(cfg, bestIncome);
            int topGrade = tier.maxHouseGrade(cfg);
            var base = RentRules.baseRange(cfg, tier, topGrade);
            var atMax = RentRules.effectiveRange(cfg, tier, topGrade, 100);
            t.row(tier.key(), bestJob == null ? "-" : bestJob.key() + " (Grade " + topGrade
                            + " House)", Md.n1(bestIncome), Md.n1(ceiling),
                    withGated == null ? "-" : withGated.key() + " at "
                            + Md.n1(JobRules.income(cfg, withGated, 5)),
                    Md.n1(base.max()), Md.n1(atMax.max()),
                    ceiling >= base.max() ? "yes" : "no, capped at " + Md.n1(ceiling));
        }
        sb.append(t).append('\n');
        return sb.toString();
    }

    /**
     * One building's worth of work: whatever the next Tier is short of. A
     * diligent owner builds the Workplaces the promotion asks for first, then
     * beds up to the Resident cap, then keeps alternating.
     */
    static void develop(World world, UUID townId, int grade, double pricePolicy) {
        develop(world, townId, grade, 3, pricePolicy);
    }

    static void develop(World world, UUID townId, int grade, int workGrade,
                        double pricePolicy) {
        var cfg = world.config();
        Town t = world.town(townId);
        if (t.plots().size() >= t.tier().buildingCap(cfg)) {
            return;
        }
        int places = t.workplacePlots().size() + t.minePlots().size();
        int beds = 0;
        for (Plot p : t.housePlots()) {
            beds += p.capacity();
        }
        Tier next = t.tier().next();
        int wantPlaces = next == null
                ? places + 1 : cfg.i("promote." + next.key() + ".workplaces");
        int wantBeds = t.tier().residentCap(cfg);

        // The derived rent maxima at Town and City are set by the Smith, and the
        // Smith is gated on a certified iron Ore Mine (06). A town that means to
        // charge the top of its range builds both.
        if (t.tier().atLeast(Tier.VILLAGE) && t.minePlots().isEmpty()
                && ifybi.rules.mines.MineRules.minesAllowed(cfg, t.tier()) > 0) {
            world.addMine(townId, ifybi.rules.domain.Product.IRON, Math.min(3, workGrade),
                    ifybi.rules.inspector.WageRules.mineRange(cfg, t.tier(),
                            ifybi.rules.domain.Product.IRON, Math.min(3, workGrade)).min(),
                    t.claim().area(), ifybi.rules.domain.Product.IRON.density(cfg),
                    ifybi.rules.domain.Product.IRON.bestDepth(cfg));
            return;
        }
        if (t.tier().atLeast(Tier.TOWN) && !t.minePlots().isEmpty()
                && t.workplacePlots().stream().noneMatch(p -> p.job() == JobKind.SMITH)) {
            world.addWorkplace(townId, JobKind.SMITH, workGrade,
                    ifybi.rules.inspector.WageRules.workplaceCapacity(cfg, workGrade));
            return;
        }
        // The Scholar is the City's own world-paid Job and is ungated, so it is what
        // sets the City rent column (06, 09). A City owner builds one early.
        if (t.tier().atLeast(Tier.CITY)
                && t.workplacePlots().stream().noneMatch(p -> p.job() == JobKind.SCHOLAR)) {
            world.addWorkplace(townId, JobKind.SCHOLAR, workGrade,
                    ifybi.rules.inspector.WageRules.workplaceCapacity(cfg, workGrade));
            return;
        }
        if (places < wantPlaces) {
            addWorkplace(world, townId, places, workGrade);
        } else if (beds < wantBeds) {
            world.addHouse(townId, grade, 4, pricePolicy);
        } else if (t.housePlots().size() > places * 2) {
            addWorkplace(world, townId, places, workGrade);
        } else {
            world.addHouse(townId, grade, 4, pricePolicy);
        }
    }

    private static final JobKind[] JOBS = {
            JobKind.QUARRIER, JobKind.FARMER, JobKind.LUMBERJACK, JobKind.FISHER,
            JobKind.SHEPHERD, JobKind.BUTCHER};

    private static void addWorkplace(World world, UUID townId, int existing, int grade) {
        JobKind job = JOBS[existing % JOBS.length];
        int capacity = ifybi.rules.inspector.WageRules.workplaceCapacity(world.config(), grade);
        world.addWorkplace(townId, job, grade, capacity);
    }
}
