package ifybi.rules.market;

import ifybi.rules.agent.AgentRules;
import ifybi.rules.Config;
import ifybi.rules.core.Dice;
import ifybi.rules.domain.HouseholdShape;
import ifybi.rules.domain.Lease;
import ifybi.rules.domain.Range;
import ifybi.rules.inspector.RentRules;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * How Households choose, what they can afford, and what happens when a Term ends
 * (docs/mechanics/05-leases-and-market.md).
 *
 * <p>Pure functions over records. Randomness comes in as a {@link Dice}, so a
 * market run reproduces (ADR-0005).
 */
public final class MarketRules {

    private MarketRules() {
    }

    /** quality = (4 + 2 x Grade) x m. A Grade 3 house at Appeal 50 is worth 10. */
    public static double quality(Config c, int grade, int appeal) {
        double base = c.d("leases.quality.base");
        double perGrade = c.d("leases.quality.perGrade");
        return (base + perGrade * grade) * AgentRules.multiplier(c, appeal);
    }

    /** value = (quality / price) x desirability. Unit-free, so any peg behaves the same. */
    public static double value(Config c, Listing l) {
        if (l.price() <= 0) {
            return Double.POSITIVE_INFINITY;
        }
        return quality(c, l.grade(), l.appeal()) / l.price() * l.desirability();
    }

    /** A Household's rent may not exceed {@code leases.affordabilityShare} of its worker's income. */
    public static boolean affordable(Config c, double price, double workerIncome) {
        return price <= workerIncome * c.d("leases.affordabilityShare") + 1e-9;
    }

    /** The highest rent a worker on this income may be charged. */
    public static double affordabilityCeiling(Config c, double workerIncome) {
        return workerIncome * c.d("leases.affordabilityShare");
    }

    /**
     * Every open Lease this Household could take: a bed for each member, a free
     * School place if it has children, and a rent it can afford.
     */
    public static List<Listing> eligible(Config c, List<Listing> pool, HouseholdShape shape) {
        List<Listing> out = new ArrayList<>();
        for (Listing l : pool) {
            if (l.capacity() < shape.members()) {
                continue;
            }
            if (shape.children() > 0 && !l.freeSchoolPlace()) {
                continue;
            }
            if (!affordable(c, l.price(), l.bestJobIncome())) {
                continue;
            }
            out.add(l);
        }
        return out;
    }

    /**
     * Pick one Lease weighted by value. Proportional, not winner-take-all, so a
     * slightly worse deal still fills, just more slowly.
     */
    public static Optional<Listing> choose(Config c, Dice dice, List<Listing> pool,
                                           HouseholdShape shape) {
        List<Listing> options = eligible(c, pool, shape);
        if (options.isEmpty()) {
            return Optional.empty();
        }
        List<Double> weights = new ArrayList<>(options.size());
        for (Listing l : options) {
            weights.add(Math.max(0, value(c, l)));
        }
        int i = dice.weighted(weights);
        return i < 0 ? Optional.empty() : Optional.of(options.get(i));
    }

    /** {@code leases.termDays}, default 60. */
    public static int termDays(Config c) {
        return c.i("leases.termDays");
    }

    /** The dawn a Term signed today ends on. */
    public static int termEnd(Config c, int today) {
        return today + termDays(c);
    }

    /** True on the renewal dawn. A Term never ends early for market reasons. */
    public static boolean renewalDue(Lease lease, int today) {
        return lease.held() && lease.termEndsOn() != null && today >= lease.termEndsOn();
    }

    /**
     * The price a held Lease renews at: whatever the owner queued, clamped to the
     * current effective range. A fall in Appeal or Grade can lower a queued price.
     */
    public static double renewalPrice(Config c, Lease lease, Range effectiveRange) {
        return effectiveRange.clamp(lease.nextPrice());
    }

    /**
     * The renewal decision (05, "Terms"). The Household moves when some open
     * Lease offers at least {@code leases.relocationImprovement} better value.
     * Desirability is not tested separately: {@code value} already multiplies by
     * it (docs/sim/findings.md F4). When the renewal price is unaffordable the
     * Household must move, and leaves if nothing suits.
     */
    public static Renewal renew(Config c, Dice dice, Listing current, List<Listing> pool,
                                HouseholdShape shape) {
        boolean canStay = affordable(c, current.price(), current.bestJobIncome())
                && current.capacity() >= shape.members()
                && (shape.children() == 0 || current.freeSchoolPlace());
        double here = value(c, current);
        double bar = 1 + c.d("leases.relocationImprovement");

        List<Listing> options = new ArrayList<>();
        int betterOffers = 0;
        int blockedByDesirability = 0;
        for (Listing l : eligible(c, pool, shape)) {
            if (l.plotId().equals(current.plotId())) {
                continue;
            }
            if (canStay) {
                if (value(c, l) < here * bar) {
                    continue;
                }
                betterOffers++;
                if (l.desirability() < current.desirability()) {
                    // Counted for the report only; value already carries Desirability.
                    blockedByDesirability++;
                }
            }
            options.add(l);
        }
        if (options.isEmpty()) {
            return canStay
                    ? new Renewal(Renewal.Kind.STAY, null, betterOffers, blockedByDesirability)
                    : new Renewal(Renewal.Kind.LEAVE, null, betterOffers, blockedByDesirability);
        }
        List<Double> weights = new ArrayList<>(options.size());
        for (Listing l : options) {
            weights.add(Math.max(0, value(c, l)));
        }
        int i = dice.weighted(weights);
        if (i < 0) {
            return canStay
                    ? new Renewal(Renewal.Kind.STAY, null, betterOffers, blockedByDesirability)
                    : new Renewal(Renewal.Kind.LEAVE, null, betterOffers, blockedByDesirability);
        }
        return new Renewal(Renewal.Kind.MOVE, options.get(i), betterOffers,
                blockedByDesirability);
    }

    /**
     * The owner changes a price. On an open Lease it takes effect at the next
     * dawn; on a held Lease it is queued and takes effect at renewal. Always
     * clamped to the current range.
     */
    public static Lease setPrice(Config c, Lease lease, double wanted, Range effectiveRange) {
        double clamped = effectiveRange.clamp(wanted);
        return lease.held() ? lease.withQueuedPrice(clamped) : lease.withPrice(clamped);
    }

    /**
     * Re-clamp a Lease after a spot check changed the Grade or the Agent changed
     * the Appeal (docs/02-domain-model.md invariant).
     */
    public static Lease clampToRange(Lease lease, Range effectiveRange) {
        Lease out = lease.withPrice(effectiveRange.clamp(lease.price()));
        if (out.queuedPrice() != null) {
            out = out.withQueuedPrice(effectiveRange.clamp(out.queuedPrice()));
        }
        return out;
    }

    /** Convenience: the effective range for a House, honouring distress (04, 07, 14). */
    public static Range rangeFor(Config c, ifybi.rules.domain.Tier rentTier, int grade,
                                 int appeal) {
        return RentRules.effectiveRange(c, rentTier, grade, appeal);
    }

    /**
     * What a renewal decided, and why.
     *
     * @param betterOffers          open Leases that cleared the 25% value bar
     * @param blockedByDesirability of those, how many were refused only because
     *                              their town's Desirability was lower
     */
    public record Renewal(Kind kind, Listing target, int betterOffers,
                          int blockedByDesirability) {
        public enum Kind { STAY, MOVE, LEAVE }

        public static Renewal stay() {
            return new Renewal(Kind.STAY, null, 0, 0);
        }

        public static Renewal move(Listing to) {
            return new Renewal(Kind.MOVE, to, 0, 0);
        }

        public static Renewal leave() {
            return new Renewal(Kind.LEAVE, null, 0, 0);
        }
    }
}
