package ifybi.rules.sim;

import ifybi.rules.agent.AgentRules;
import ifybi.rules.Config;
import ifybi.rules.core.Clock;
import ifybi.rules.core.Dice;
import ifybi.rules.domain.Certification;
import ifybi.rules.domain.Household;
import ifybi.rules.domain.HouseholdShape;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Lease;
import ifybi.rules.domain.Notice;
import ifybi.rules.domain.NoticeKind;
import ifybi.rules.domain.OreMine;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Resident;
import ifybi.rules.domain.Review;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import ifybi.rules.economy.EconomyRules;
import ifybi.rules.inspector.RentRules;
import ifybi.rules.market.Listing;
import ifybi.rules.market.MarketRules;
import ifybi.rules.mines.MineRules;
import ifybi.rules.needs.NeedsRules;
import ifybi.rules.residents.ArrivalRules;
import ifybi.rules.residents.HouseholdRules;
import ifybi.rules.residents.JobRules;
import ifybi.rules.review.ReviewRules;
import ifybi.rules.score.ScoreRules;
import ifybi.rules.tiers.TierRules;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The simulator's driver: several towns, one server-wide market, and a dawn loop
 * that calls the rules in the order the mechanics docs give.
 *
 * <p>This class holds all the state and none of the rules. Every decision is
 * delegated to a pure function in {@code ifybi.rules.*}; the World only moves
 * records around and counts what happened.
 */
public final class World {

    private final Config cfg;
    private final Dice dice;
    /**
     * Its own seeded stream, separate from {@link #dice}: the Reviewer's Visit
     * day is drawn once a dawn per town, and mixing those draws into the same
     * stream every other rule shares would shift the day every later draw in
     * that dawn lands on — arrivals, spot checks, weighted lease choice — for
     * every seeded scenario and test in the project. A Visit day being
     * reproducible from the same seed matters (ADR-0005); which stream it
     * shares randomness with does not.
     */
    private final Dice reviewDice;
    private final Clock.Mutable clock;
    private final Map<UUID, Town> towns = new LinkedHashMap<>();
    private final Map<UUID, TownEnv> envs = new LinkedHashMap<>();
    private final Stats stats = new Stats();
    private final long idSeed;
    private long idCounter;
    private boolean autoPromote;

    /** Day a Lease's price last changed, for the "dawns to move households" measure. */
    private final Map<UUID, Integer> priceChangedOn = new LinkedHashMap<>();

    public World(Config cfg, long seed) {
        this.cfg = cfg;
        this.dice = new Dice(seed);
        this.reviewDice = new Dice(seed ^ 0x5245564945574c4bL);
        this.clock = new Clock.Mutable(1);
        this.idSeed = seed;
    }

    public Config config() {
        return cfg;
    }

    public Dice dice() {
        return dice;
    }

    public int day() {
        return clock.today();
    }

    public Stats stats() {
        return stats;
    }

    public Map<UUID, Town> towns() {
        return towns;
    }

    public Town town(UUID id) {
        return towns.get(id);
    }

    public TownEnv env(UUID id) {
        return envs.get(id);
    }

    public void setEnv(UUID id, TownEnv env) {
        envs.put(id, env);
    }

    public void put(Town town) {
        towns.put(town.id(), town);
    }

    public void add(Town town, TownEnv env) {
        towns.put(town.id(), town);
        envs.put(town.id(), env);
    }

    /** Deterministic ids, so a seeded run reproduces exactly. */
    public UUID newId() {
        return new UUID(idSeed, idCounter++);
    }

    /** When set, a town that meets its next Tier's requirements promotes at dawn. */
    public void autoPromote(boolean on) {
        this.autoPromote = on;
    }

    // ==================================================================
    // The dawn loop
    // ==================================================================

    public void dawn() {
        int today = clock.advance();
        for (UUID id : List.copyOf(towns.keySet())) {
            Town t = towns.get(id);
            // The simulator has no real block data, so it stands in for "the
            // Claim changed since the last Visit" (02, "Inside the Claim") by
            // treating an actively-simulated town as always changing; a town
            // that stops being touched is exactly a town this loop stops
            // advancing. See docs/m2/rules-notes.md.
            put(t.withDay(today).withChangeHash(t.changeHash() + 1));
        }
        recomputeNeeds(today);
        feed(today);
        spotChecks(today);
        agentVisits(today);
        recomputeScores();
        reviews(today);
        assignJobs(today);
        assignSchoolPlaces();
        settle(today);
        payroll(today);
        sweepMines(today);
        renewals(today);
        arrivals(today);
        clocks(today);
        distress(today);
        if (autoPromote) {
            promotions(today);
        }
    }

    public void dawns(int n) {
        for (int i = 0; i < n; i++) {
            dawn();
        }
    }

    // ---- phases --------------------------------------------------------

    private void recomputeNeeds(int today) {
        for (UUID id : List.copyOf(towns.keySet())) {
            Town t = towns.get(id);
            TownEnv e = envs.get(id);
            double safety = NeedsRules.safety(cfg, 0, 0, 0, t.claim().breached(),
                    100 - e.baseSafety());
            // The owner stocks the Granary by hand up to a few days of reserve; the
            // mod never feeds anyone (07, "Monitoring").
            double want = NeedsRules.dailyConsumption(cfg, t) * e.granaryTopUpDays();
            double stock = Math.max(t.needs().granaryHungerPoints(), want);
            Town out = t.withNeeds(t.needs()
                    .withSafety(safety, cfg.i("needs.history.days"))
                    .withShelter(NeedsRules.shelter(t, today))
                    .withGranary(stock));
            put(out);
        }
    }

    private void feed(int today) {
        for (UUID id : List.copyOf(towns.keySet())) {
            NeedsRules.Feeding f = NeedsRules.feed(cfg, towns.get(id));
            put(f.town());
            for (UUID household : f.starvedHouseholds()) {
                removeHousehold(f.town().id(), household, "hunger");
            }
        }
    }

    private void spotChecks(int today) {
        for (UUID id : List.copyOf(towns.keySet())) {
            Town t = towns.get(id);
            TownEnv e = envs.get(id);
            if (e.spotCheckFailChance() <= 0) {
                continue;
            }
            for (Plot p : List.copyOf(t.plots().values())) {
                if (!p.certified()) {
                    continue;
                }
                if (!dice.chance(cfg.d("inspector.spotCheck.chance"))) {
                    continue;
                }
                if (dice.chance(e.spotCheckFailChance())) {
                    Notice n = new Notice(NoticeKind.SPOT_CHECK_FAILED, p.id(),
                            "Dark at the door", today,
                            today + cfg.i("inspector.spotCheck.graceDays"));
                    t = t.withPlot(p.withNotice(n)).withNotice(n);
                } else if (p.notice() != null) {
                    t = t.withPlot(p.withNotice(null));
                }
            }
            put(t);
        }
    }

    private void agentVisits(int today) {
        for (UUID id : List.copyOf(towns.keySet())) {
            Town t = towns.get(id);
            TownEnv e = envs.get(id);
            for (Plot p : List.copyOf(t.plots().values())) {
                if (!p.isHouse() || p.appraisal() == null) {
                    continue;
                }
                if (!AgentRules.visitDue(p.appraisal(), today)) {
                    continue;
                }
                var appraised = AgentRules.appraise(cfg, p.appraisal(), e.houseAppeal(), today,
                        "The lanterns help.");
                Plot out = p.withAppraisal(appraised);
                if (out.lease() != null) {
                    Range range = RentRules.effectiveRange(cfg, t.rentTier(), out.grade(),
                            appraised.appeal());
                    out = out.withLease(MarketRules.clampToRange(out.lease(), range));
                }
                t = t.withPlot(out);
            }
            put(t);
        }
    }

    private void recomputeScores() {
        for (UUID id : List.copyOf(towns.keySet())) {
            Town t = towns.get(id);
            put(t.withScore(ScoreRules.compute(cfg, t)));
        }
    }

    /**
     * The Reviewer's Visit schedule (08, "When the Reviewer visits"): an
     * unchanged town is never visited; otherwise a Visit lands on a random day
     * in the window and produces a Review off the live Score, exactly as
     * {@link ReviewRules} states it. This is the routine, monthly Visit; a
     * promotion Visit is a separate, immediate one in {@link #promotions}.
     */
    private void reviews(int today) {
        for (UUID id : List.copyOf(towns.keySet())) {
            Town t = towns.get(id);
            Integer nextVisitOn = t.nextVisitOn();
            if (nextVisitOn == null) {
                nextVisitOn = ReviewRules.nextVisit(cfg, reviewDice, t, today);
                t = t.withNextVisitOn(nextVisitOn);
            }
            if (nextVisitOn != null && today >= nextVisitOn) {
                Review review = ReviewRules.visit(cfg, t, t.score(), t.review(), false,
                        List.of(), today);
                t = t.withReview(review).withLastVisitHash(t.changeHash()).withNextVisitOn(null);
            }
            put(t);
        }
    }

    private void assignJobs(int today) {
        for (UUID id : List.copyOf(towns.keySet())) {
            Town t = towns.get(id);
            for (Resident r : List.copyOf(t.residents().values())) {
                if (!r.isWorker() || r.employed()) {
                    continue;
                }
                Plot best = bestWorkplace(t, today);
                if (best != null) {
                    t = t.withResident(r.withJob(best.id(), best.job(), today));
                }
            }
            put(t);
        }
    }

    /** The free, certified, connected Workplace with the highest attraction (06, 13). */
    private Plot bestWorkplace(Town t, int today) {
        Map<UUID, Integer> taken = occupancy(t);
        Plot best = null;
        double bestAttraction = -1;
        List<Plot> candidates = new ArrayList<>(t.plots().values());
        candidates.sort(Comparator.comparing(p -> p.id().toString()));
        for (Plot p : candidates) {
            if (!p.employs() || !p.operating(today) || !p.connected() || p.job() == null) {
                continue;
            }
            if (!JobRules.unlocked(cfg, p.job(), t.tier())) {
                continue;
            }
            if (taken.getOrDefault(p.id(), 0) >= p.capacity()) {
                continue;
            }
            double a = JobRules.attraction(cfg, p);
            if (a > bestAttraction) {
                bestAttraction = a;
                best = p;
            }
        }
        return best;
    }

    private Map<UUID, Integer> occupancy(Town t) {
        Map<UUID, Integer> taken = new LinkedHashMap<>();
        for (Resident r : t.residents().values()) {
            if (r.isWorker() && r.workplace() != null) {
                taken.merge(r.workplace(), 1, Integer::sum);
            }
        }
        return taken;
    }

    private void assignSchoolPlaces() {
        for (UUID id : List.copyOf(towns.keySet())) {
            Town t = towns.get(id);
            List<Plot> schools = new ArrayList<>();
            Map<UUID, Integer> teachers = new LinkedHashMap<>();
            for (Resident r : t.residents().values()) {
                if (r.job() == JobKind.TEACHER && r.workplace() != null) {
                    teachers.merge(r.workplace(), 1, Integer::sum);
                }
            }
            for (Plot p : t.plots().values()) {
                if (p.isSchool() && p.certified() && teachers.containsKey(p.id())) {
                    schools.add(p);
                }
            }
            int places = 0;
            for (Plot s : schools) {
                places += teachers.getOrDefault(s.id(), 0) * cfg.i("school.classSize");
            }
            UUID anySchool = schools.isEmpty() ? null : schools.get(0).id();
            int used = 0;
            for (Resident r : List.copyOf(t.residents().values())) {
                if (!r.isChild()) {
                    continue;
                }
                if (used < places && anySchool != null) {
                    used++;
                    t = t.withResident(r.withJob(anySchool, null, r.jobSince()));
                } else {
                    t = t.withResident(r.unemployed());
                }
            }
            put(t);
        }
    }

    private void settle(int today) {
        for (UUID id : List.copyOf(towns.keySet())) {
            Town t = towns.get(id);
            TownEnv e = envs.get(id);
            long room = e.ownerEmptiesTreasury()
                    ? Long.MAX_VALUE / 4 : cfg.l("treasury.capacityUnits");
            EconomyRules.Settlement s = EconomyRules.settleRent(cfg, t, today, room);
            Town out = s.town();
            if (e.ownerEmptiesTreasury()) {
                // The owner empties the chest; the simulator counts what was delivered.
                out = out.withLedger(out.ledger().withTreasury(0));
            }
            stats.effects += s.effects().size();
            stats.rentMarks += s.rentMarks();
            stats.goodsMarks += s.goodsMarks();
            stats.foodPoints += s.foodPoints();
            stats.unitsDelivered += s.unitsDelivered();
            stats.rentByTier.merge(t.tier().key(), s.rentMarks(), Double::sum);
            stats.rentByTown.merge(t.id(), s.rentMarks(), Double::sum);
            put(out);
        }
    }

    private void payroll(int today) {
        for (UUID id : List.copyOf(towns.keySet())) {
            EconomyRules.Payroll p = EconomyRules.payroll(cfg, towns.get(id), today);
            stats.effects += p.effects().size();
            stats.wagesPaid += p.wagesPaid();
            stats.wagesUnpaid += p.wagesDue() - p.wagesPaid();
            put(p.town());
        }
    }

    private void sweepMines(int today) {
        for (UUID id : List.copyOf(towns.keySet())) {
            Town t = towns.get(id);
            TownEnv e = envs.get(id);
            Map<UUID, Integer> taken = occupancy(t);
            for (Plot p : List.copyOf(t.plots().values())) {
                if (p.mine() == null || !p.certified()) {
                    continue;
                }
                int workers = taken.getOrDefault(p.id(), 0);
                MineRules.Sweep s = MineRules.sweep(cfg, t.tier(), p.product(), p.mine(),
                        p.grade(), workers, e.outputRoomBlocks(), t.id(), p.id());
                stats.effects += s.effects().size();
                stats.mineBlocksDelivered += s.deliveredBlocks();
                stats.mineMarks += MineRules.deliveryMarks(cfg, p.product(), s.deliveredBlocks());
                t = t.withPlot(p.withMine(s.mine()));
            }
            put(t);
        }
    }

    private void renewals(int today) {
        List<Listing> pool = marketPool();
        for (UUID id : List.copyOf(towns.keySet())) {
            for (UUID plotId : List.copyOf(towns.get(id).plots().keySet())) {
                // Re-read the Town every time: a move or a departure earlier in
                // this loop rewrote it, and writing a stale copy back would
                // resurrect a Household that has already left.
                Town t = towns.get(id);
                Plot p = t.plots().get(plotId);
                if (p == null) {
                    continue;
                }
                Lease lease = p.lease();
                if (lease == null || !MarketRules.renewalDue(lease, today)) {
                    continue;
                }
                Household h = t.households().get(lease.household());
                if (h == null) {
                    continue;
                }
                Range range = RentRules.effectiveRange(cfg, t.rentTier(), p.grade(),
                        appealOf(p));
                double newPrice = MarketRules.renewalPrice(cfg, lease, range);
                Lease repriced = lease.withPrice(newPrice).withQueuedPrice(null);
                t = t.withPlot(p.withLease(repriced));
                put(t);

                Resident worker = t.residents().get(h.worker());
                double income = worker == null || worker.workplace() == null
                        ? 0 : JobRules.incomeAt(cfg, t.plots().get(worker.workplace()));
                Listing current = new Listing(t.id(), p.id(), t.tier(), p.grade(), appealOf(p),
                        newPrice, p.capacity(), true, ArrivalRules.desirability(cfg, t), income);

                List<Listing> options = poolFor(pool, h.shape(), id);
                MarketRules.Renewal decision =
                        MarketRules.renew(cfg, dice, current, options, h.shape());
                if (decision.betterOffers() > 0) {
                    stats.renewalsWithBetterOffer++;
                }
                if (decision.betterOffers() > 0
                        && decision.betterOffers() == decision.blockedByDesirability()) {
                    stats.renewalsBlockedByDesirability++;
                }
                switch (decision.kind()) {
                    case STAY -> {
                        stats.renewalsStay++;
                        Town cur = towns.get(id);
                        Plot pl = cur.plots().get(p.id());
                        cur = cur.withPlot(pl.withLease(
                                pl.lease().signedBy(h.id(), MarketRules.termEnd(cfg, today))));
                        put(cur);
                    }
                    case MOVE -> {
                        stats.renewalsMove++;
                        stats.movesOutOfTown.merge(id, 1, Integer::sum);
                        stats.movesIntoTown.merge(decision.target().townId(), 1, Integer::sum);
                        relocate(id, h.id(), decision.target(), today);
                        pool = marketPool();
                    }
                    case LEAVE -> {
                        stats.renewalsLeave++;
                        stats.movesOutOfTown.merge(id, 1, Integer::sum);
                        removeHousehold(id, h.id(), "priced out at renewal");
                        pool = marketPool();
                    }
                }
            }
        }
    }

    private void arrivals(int today) {
        for (UUID id : List.copyOf(towns.keySet())) {
            Town t = towns.get(id);
            int n = ArrivalRules.arrivals(cfg, dice, t);
            for (int i = 0; i < n; i++) {
                List<Listing> pool = marketPool();
                int largest = 0;
                for (Listing l : pool) {
                    largest = Math.max(largest, l.capacity());
                }
                List<HouseholdShape> allowed = HouseholdRules.shapesHousable(
                        largest, HouseholdRules.freeSchoolPlaces(cfg, t));
                HouseholdShape shape = HouseholdRules.draw(cfg, dice, allowed);
                if (shape == null) {
                    stats.arrivalsTurnedAway++;
                    continue;
                }
                var chosen = MarketRules.choose(cfg, dice, poolFor(pool, shape), shape);
                if (chosen.isEmpty()) {
                    stats.arrivalsTurnedAway++;
                    continue;
                }
                moveIn(chosen.get(), shape, today);
            }
        }
    }

    private void clocks(int today) {
        for (UUID id : List.copyOf(towns.keySet())) {
            Town t = towns.get(id);
            int unemployedLeave = JobRules.unemployedLeaveDays(cfg);
            for (Resident r : List.copyOf(t.residents().values())) {
                if (!r.isWorker()) {
                    continue;
                }
                if (r.employed()) {
                    t = t.withResident(r.withUnemployedDays(0));
                } else {
                    Resident out = r.withUnemployedDays(r.unemployedDays() + 1);
                    t = t.withResident(out);
                    if (out.unemployedDays() >= unemployedLeave) {
                        put(t);
                        removeHousehold(id, out.household(), "unemployed");
                        t = towns.get(id);
                    }
                }
            }
            put(t);

            t = towns.get(id);
            int unschooledLeave = HouseholdRules.unschooledLeaveDays(cfg);
            Map<UUID, Household> hs = new LinkedHashMap<>(t.households());
            for (Household h : List.copyOf(hs.values())) {
                if (h.children() == 0) {
                    hs.put(h.id(), h.withUnschooledDays(0));
                    continue;
                }
                boolean allPlaced = true;
                for (UUID member : h.members()) {
                    Resident r = t.residents().get(member);
                    if (r != null && r.isChild() && r.workplace() == null) {
                        allPlaced = false;
                    }
                }
                hs.put(h.id(), h.withUnschooledDays(allPlaced ? 0 : h.unschooledDays() + 1));
            }
            t = t.withHouseholds(hs);
            put(t);
            for (Household h : List.copyOf(hs.values())) {
                if (h.unschooledDays() >= unschooledLeave) {
                    removeHousehold(id, h.id(), "unschooled");
                }
            }
        }
    }

    private void distress(int today) {
        for (UUID id : List.copyOf(towns.keySet())) {
            put(NeedsRules.advanceDistress(cfg, towns.get(id), today));
        }
    }

    private void promotions(int today) {
        for (UUID id : List.copyOf(towns.keySet())) {
            Town t = towns.get(id);
            TierRules.Check check = TierRules.check(cfg, t);
            if (!check.passes() || !TierRules.canPayFee(cfg, t, check.next())) {
                continue;
            }
            // "If they pass... a promotion Visit is requested... it is a full
            // Visit and counts as the month's" (08, "When the Reviewer
            // visits"; 09, "The process"). check.passes() already means every
            // deterministic requirement and the Score minimum hold, so the
            // Visit's verdict is a pass with nothing unmet.
            Review promotionReview = ReviewRules.visit(cfg, t, t.score(), t.review(), true,
                    List.of(), today);
            Town promoted = TierRules.promote(cfg, t, today);
            // The owner extends the Border to the new cap; the Claim follows at the
            // next dawn (02, "Growth"). The simulator does it at once.
            promoted = promoted.withClaim(
                    promoted.claim().withArea(check.next().claimArea(cfg)));
            promoted = promoted.withReview(promotionReview)
                    .withLastVisitHash(promoted.changeHash());
            stats.promotedOn.putIfAbsent(t.name() + " -> " + check.next().key(), today);
            put(promoted);
        }
    }

    // ==================================================================
    // Market plumbing
    // ==================================================================

    /** Every open Lease on the server, with its town's Desirability and best free Job. */
    public List<Listing> marketPool() {
        List<Listing> out = new ArrayList<>();
        int today = clock.today();
        for (Town t : towns.values()) {
            double desirability = ArrivalRules.desirability(cfg, t);
            double bestIncome = bestFreeJobIncome(t, today);
            boolean schoolPlace = HouseholdRules.freeSchoolPlaces(cfg, t) > 0;
            for (Plot p : t.housePlots()) {
                Lease lease = p.lease();
                if (lease == null || lease.held() || !p.operating(today)) {
                    continue;
                }
                if (!AgentRules.canTakeHousehold(p)) {
                    continue;
                }
                out.add(new Listing(t.id(), p.id(), t.tier(), p.grade(), appealOf(p),
                        lease.price(), p.capacity(), schoolPlace, desirability, bestIncome));
            }
        }
        return out;
    }

    /** Filter a pool to towns that still have room for this Household's members. */
    private List<Listing> poolFor(List<Listing> pool, HouseholdShape shape) {
        return poolFor(pool, shape, null);
    }

    /**
     * The same, but a Household already living in {@code exemptTown} frees its own
     * beds when it moves, so a move within one town is not blocked by the cap.
     */
    private List<Listing> poolFor(List<Listing> pool, HouseholdShape shape, UUID exemptTown) {
        List<Listing> out = new ArrayList<>();
        for (Listing l : pool) {
            Town t = towns.get(l.townId());
            if (t == null) {
                continue;
            }
            int headroom = ArrivalRules.residentHeadroom(cfg, t);
            if (t.id().equals(exemptTown)) {
                headroom += shape.members();
            }
            if (headroom < shape.members()) {
                continue;
            }
            out.add(l);
        }
        return out;
    }

    /** The best income any certified, free Workplace in the town offers today. */
    public double bestJobIncome(UUID townId) {
        return bestFreeJobIncome(towns.get(townId), clock.today());
    }

    private double bestFreeJobIncome(Town t, int today) {
        Plot best = bestWorkplace(t, today);
        return best == null ? 0 : JobRules.incomeAt(cfg, best);
    }

    public int appealOf(Plot p) {
        if (p.appraisal() == null) {
            return cfg.i("agent.appeal.neutral");
        }
        return p.appraisal().appealOrNeutral(cfg.i("agent.appeal.neutral"));
    }

    // ==================================================================
    // Household movement
    // ==================================================================

    private void moveIn(Listing target, HouseholdShape shape, int today) {
        Town t = towns.get(target.townId());
        Plot p = t.plots().get(target.plotId());
        UUID householdId = newId();
        List<UUID> ids = new ArrayList<>(shape.members());
        for (int i = 0; i < shape.members(); i++) {
            ids.add(newId());
        }
        HouseholdRules.Made made = HouseholdRules.make(shape, householdId, ids, p.id(), today,
                t.name());

        Map<UUID, Household> hs = new LinkedHashMap<>(t.households());
        hs.put(made.household().id(), made.household());
        Map<UUID, Resident> rs = new LinkedHashMap<>(t.residents());
        for (Resident r : made.residents()) {
            rs.put(r.id(), r);
        }
        Town out = t.withHouseholds(hs).withResidents(rs)
                .withPlot(p.withLease(p.lease().signedBy(householdId,
                        MarketRules.termEnd(cfg, today))));
        put(out);
        stats.arrivals += shape.members();
        stats.arrivalsByTown.merge(t.id(), shape.members(), Integer::sum);
    }

    private void relocate(UUID fromTown, UUID householdId, Listing target, int today) {
        Town from = towns.get(fromTown);
        Household h = from.households().get(householdId);
        if (h == null) {
            return;
        }
        List<Resident> people = new ArrayList<>();
        for (UUID m : h.members()) {
            Resident r = from.residents().get(m);
            if (r != null) {
                people.add(r);
            }
        }
        // Vacate the old Lease.
        Plot old = from.plots().get(h.lease());
        Map<UUID, Household> hs = new LinkedHashMap<>(from.households());
        hs.remove(householdId);
        Map<UUID, Resident> rs = new LinkedHashMap<>(from.residents());
        for (Resident r : people) {
            rs.remove(r.id());
        }
        Town after = from.withHouseholds(hs).withResidents(rs);
        if (old != null && old.lease() != null) {
            after = after.withPlot(old.withLease(old.lease().vacated(today)));
        }
        put(after);
        priceChangedOn.remove(h.lease());

        // Sign the new one.
        Town to = towns.get(target.townId());
        Plot p = to.plots().get(target.plotId());
        Map<UUID, Household> hs2 = new LinkedHashMap<>(to.households());
        hs2.put(householdId, h.withLease(p.id()));
        Map<UUID, Resident> rs2 = new LinkedHashMap<>(to.residents());
        for (Resident r : people) {
            rs2.put(r.id(), r.withLease(p.id()).unemployed());
        }
        Town out = to.withHouseholds(hs2).withResidents(rs2)
                .withPlot(p.withLease(p.lease().signedBy(householdId,
                        MarketRules.termEnd(cfg, today))));
        put(out);
    }

    /** Any reason a Resident leaves takes its whole Household with it (06). */
    public void removeHousehold(UUID townId, UUID householdId, String reason) {
        Town t = towns.get(townId);
        if (t == null) {
            return;
        }
        Household h = t.households().get(householdId);
        if (h == null) {
            return;
        }
        Map<UUID, Household> hs = new LinkedHashMap<>(t.households());
        hs.remove(householdId);
        Map<UUID, Resident> rs = new LinkedHashMap<>(t.residents());
        for (UUID m : h.members()) {
            rs.remove(m);
        }
        Town out = t.withHouseholds(hs).withResidents(rs);
        Plot p = t.plots().get(h.lease());
        if (p != null && p.lease() != null) {
            out = out.withPlot(p.withLease(p.lease().vacated(clock.today())));
        }
        put(out.withDeparture(reason, h.size()));
        stats.departure(reason, h.size());
    }

    // ==================================================================
    // Building towns
    // ==================================================================

    /** Certify a House, price it, and book the Agent, as the Inspector's dawn would. */
    public UUID addHouse(UUID townId, int grade, int capacity, double pricePolicy) {
        Town t = towns.get(townId);
        int g = RentRules.certifiableGrade(cfg, t.tier(), grade);
        Range base = RentRules.baseRange(cfg, t.tier(), g);
        Certification cert = Certification.house(g, capacity, base, clock.today());
        var appraisal = AgentRules.bookOnCertification(cfg, clock.today());
        UUID id = newId();
        Plot p = Plot.house(id, cert, appraisal);
        Range effective = RentRules.effectiveRange(cfg, t.rentTier(), g,
                appraisal.appealOrNeutral(cfg.i("agent.appeal.neutral")));
        double price = effective.min() + (effective.max() - effective.min()) * pricePolicy;
        p = p.withLease(Lease.priced(effective.clamp(price), clock.today()));
        put(t.withPlot(p));
        priceChangedOn.put(id, clock.today());
        return id;
    }

    public UUID addWorkplace(UUID townId, JobKind job, int grade, int capacity) {
        Town t = towns.get(townId);
        UUID id = newId();
        put(t.withPlot(Plot.workplace(id, job,
                Certification.workplace(grade, capacity, clock.today()))));
        return id;
    }

    public UUID addSchool(UUID townId, int grade, int teacherCapacity, double wage) {
        Town t = towns.get(townId);
        UUID id = newId();
        Range wageRange = ifybi.rules.inspector.WageRules.schoolRange(cfg, t.tier(), grade);
        Certification cert = Certification.wageEarner(grade, teacherCapacity, wageRange,
                clock.today());
        put(t.withPlot(Plot.school(id, cert, wageRange.clamp(wage))));
        return id;
    }

    /** A mine on the town's own ground: its field is as rocky as its {@link TownEnv} says. */
    public UUID addMine(UUID townId, ifybi.rules.domain.Product product, int grade, double wage,
                        long fieldColumns, double density, int depthLine) {
        TownEnv e = envs.get(townId);
        return addMine(townId, product, grade, wage, fieldColumns, density, depthLine,
                e == null ? cfg.d("sim.mineRockShare") : e.mineRockShare());
    }

    /**
     * The same at a stated rock share, so a scenario can sink a shaft into a
     * mountainside where most of the band is sky (15, "Terrain").
     */
    public UUID addMine(UUID townId, ifybi.rules.domain.Product product, int grade, double wage,
                        long fieldColumns, double density, int depthLine, double rockShare) {
        Town t = towns.get(townId);
        UUID id = newId();
        Range wageRange = ifybi.rules.inspector.WageRules.mineRange(cfg, t.tier(), product,
                grade);
        int capacity = ifybi.rules.inspector.WageRules.mineCapacity(cfg, grade);
        Certification cert = Certification.wageEarner(grade, capacity, wageRange, clock.today());
        OreMine mine = OreMine.of(wageRange.clamp(wage), depthLine, density, fieldColumns,
                MineRules.rockBlocks(cfg, fieldColumns, rockShare));
        put(t.withPlot(Plot.mine(id, product, cert, mine)));
        return id;
    }

    /** Change a Lease's price the way an owner would: at once when open, queued when held. */
    public void setPrice(UUID townId, UUID plotId, double wanted) {
        Town t = towns.get(townId);
        Plot p = t.plots().get(plotId);
        Range range = RentRules.effectiveRange(cfg, t.rentTier(), p.grade(), appealOf(p));
        put(t.withPlot(p.withLease(MarketRules.setPrice(cfg, p.lease(), wanted, range))));
        priceChangedOn.put(plotId, clock.today());
    }

    public Integer priceChangedOn(UUID plotId) {
        return priceChangedOn.get(plotId);
    }

    /** Beds and beds filled across the server, for the report. */
    public int[] beds() {
        int beds = 0;
        int filled = 0;
        int today = clock.today();
        for (Town t : towns.values()) {
            for (Plot p : t.housePlots()) {
                if (!p.operating(today)) {
                    continue;
                }
                beds += p.capacity();
                if (p.lease() != null && p.lease().held()) {
                    Household h = t.households().get(p.lease().household());
                    filled += h == null ? 0 : h.size();
                }
            }
        }
        return new int[] {beds, filled};
    }

    /** Houses and Houses let across the server, the Housing dimension's measure (08). */
    public int[] houses() {
        int all = 0;
        int let = 0;
        int today = clock.today();
        for (Town t : towns.values()) {
            for (Plot p : t.housePlots()) {
                if (!p.operating(today)) {
                    continue;
                }
                all++;
                if (p.lease() != null && p.lease().held()) {
                    let++;
                }
            }
        }
        return new int[] {all, let};
    }

    /** Free Job places and open Leases across the server, the F15 measure. */
    public int[] jobsAndLeases() {
        int free = 0;
        int open = 0;
        int today = clock.today();
        for (Town t : towns.values()) {
            free += ScoreRules.freeJobs(cfg, t, today);
            open += ScoreRules.openLeases(t, today);
        }
        return new int[] {free, open};
    }

    /** Total residents on the server. */
    public int population() {
        int n = 0;
        for (Town t : towns.values()) {
            n += t.residentCount();
        }
        return n;
    }

    public Tier tierOf(UUID townId) {
        return towns.get(townId).tier();
    }
}
