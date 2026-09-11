package ifybi.rules.inspector;

import ifybi.rules.Config;
import ifybi.rules.economy.Economy;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Tier;

/**
 * The Inspector's rent range: a function of Grade and Tier, nothing else
 * (docs/mechanics/04-inspector.md). The Agent later scales the maximum by
 * Appeal; the minimum is never scaled.
 */
public final class RentRules {

    private RentRules() {
    }

    /**
     * The Grade a House of this Grade is certified at in this Tier. A dash in the
     * table means the house passes at the highest Grade the Tier allows and the
     * report says so.
     */
    public static int certifiableGrade(Config c, Tier tier, int grade) {
        return Math.max(1, Math.min(grade, tier.maxHouseGrade(c)));
    }

    /** True when this Grade can be certified at this Tier at all. */
    public static boolean available(Config c, Tier tier, int grade) {
        return grade >= 1 && grade <= tier.maxHouseGrade(c);
    }

    /**
     * The base range in marks per day, before the Agent's Appeal multiplier.
     * Derived: the maximum is {@code leases.affordabilityShare} of the best
     * world-paid income the Tier unlocks at that Grade, so the top of the range
     * is always reachable by somebody; the minimum is
     * {@code leases.rentFloorShare} of it (docs/mechanics/12-economy.md).
     */
    public static Range baseRange(Config c, Tier tier, int grade) {
        return Economy.rentRange(c, tier, certifiableGrade(c, tier, grade));
    }

    /**
     * The range the owner actually prices inside: the base minimum to the base
     * maximum scaled by Appeal (04, 14). A town in distress prices from the
     * Hamlet column (07, 09) — pass {@code Town.rentTier()}.
     */
    public static Range effectiveRange(Config c, Tier rentTier, int grade, int appeal) {
        return baseRange(c, rentTier, grade).scaleMax(appealMultiplier(c, appeal));
    }

    /** m = 0.75 + appeal / 200: 0.75 at 0, 1.00 at 50, 1.25 at 100 (14). */
    public static double appealMultiplier(Config c, int appeal) {
        double lo = c.d("agent.appeal.multiplierMin");
        double hi = c.d("agent.appeal.multiplierMax");
        double a = Math.min(100, Math.max(0, appeal));
        return lo + (hi - lo) * a / 100.0;
    }

}
