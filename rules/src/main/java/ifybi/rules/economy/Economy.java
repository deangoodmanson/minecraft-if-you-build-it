package ifybi.rules.economy;

import ifybi.rules.Config;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Product;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Tier;

/**
 * The derived economy: every rent, income, wage, ceiling, fee and mine yield,
 * computed from the anchors in {@link EconomyParameters}
 * (docs/mechanics/12-economy.md, "Anchors").
 *
 * <p>There are no tables. There are relations:
 *
 * <ul>
 *   <li>income = base x the Grade curve x the Job's multiplier;
 *   <li>a rent maximum is the affordability share of the best world-paid income
 *       the Tier unlocks at that Grade, so the top of a range is always
 *       reachable by somebody;
 *   <li>a wage floor is what rents the cheapest Grade 1 House at that share, so a worker
 *       on the minimum legal wage is never homeless;
 *   <li>a mine's wage ceiling is what its product can pay and still return
 *       {@code mines.returnTarget};
 *   <li>a Tier's ceiling is a full town at a typical rent, and a charter fee is
 *       {@code tiers.feeDays} of it.
 * </ul>
 *
 * <p><b>Rounding.</b> Marks per day are whole numbers where a player sees them
 * as a bound: a maximum rounds <em>down</em> and a minimum rounds <em>up</em>,
 * so rounding can only tighten a range, never break the relation it came from.
 * Incomes and mine yields are not bounds and stay exact; the docs print them to
 * one decimal, and prices to two decimals in currency items per week.
 */
public final class Economy {

    private Economy() {
    }

    // ==================================================================
    // Incomes
    // ==================================================================

    /**
     * A world-paid Job's income in marks per day:
     * {@code baseIncome x gradeCurve[grade] x multiplier[job]}. Exact, not
     * rounded; the admin knobs in 12 scale it afterwards.
     */
    public static double income(Config c, JobKind job, int grade) {
        EconomyParameters p = EconomyParameters.of(c);
        return p.baseIncome() * p.grade(grade) * p.multiplier(job);
    }

    /**
     * The best-paid <em>ungated</em> world-paid Job this Tier unlocks, or null at
     * no Tier. Gated Jobs are excluded because a town without the thing that
     * gates them — the Smith wants a certified iron Ore Mine — could not pay a
     * rent derived from one (04, "Rent range"; docs/sim/findings.md F13). A town
     * that does build the Smith reaches higher through Appeal, which is already
     * the mechanism for "this house is worth more than the column says".
     */
    public static JobKind bestWorldPaidJob(Config c, Tier tier, int grade) {
        return bestWorldPaidJob(c, tier, grade, false);
    }

    /** The same, optionally counting the gated Jobs a well-found town has. */
    public static JobKind bestWorldPaidJob(Config c, Tier tier, int grade, boolean includeGated) {
        EconomyParameters p = EconomyParameters.of(c);
        JobKind best = null;
        double bestIncome = -1;
        for (JobKind job : JobKind.values()) {
            if (!p.worldPaid(job) || !tier.atLeast(job.unlocksAt(c))) {
                continue;
            }
            if (!includeGated && job.gated(c)) {
                continue;
            }
            double v = income(c, job, grade);
            if (v > bestIncome) {
                bestIncome = v;
                best = job;
            }
        }
        return best;
    }

    /** What the best ungated world-paid Job this Tier unlocks earns at this Grade. */
    public static double bestWorldPaidIncome(Config c, Tier tier, int grade) {
        JobKind best = bestWorldPaidJob(c, tier, grade);
        return best == null ? 0 : income(c, best, grade);
    }

    // ==================================================================
    // Rent
    // ==================================================================

    /**
     * The Inspector's base rent range in marks per day: the maximum is the
     * affordability share of the best <em>ungated</em> world-paid income the Tier
     * unlocks at that Grade, and the minimum is {@code leases.rentFloorShare} of
     * the maximum.
     */
    public static Range rentRange(Config c, Tier tier, int grade) {
        EconomyParameters p = EconomyParameters.of(c);
        double max = down(p.affordabilityShare() * bestWorldPaidIncome(c, tier, grade));
        max = Math.max(1, max);
        double min = Math.min(max, Math.max(1, up(p.rentFloorShare() * max)));
        return new Range(min, max);
    }

    /** The top of the rent range at a Tier and Grade, in marks per day. */
    public static double rentMax(Config c, Tier tier, int grade) {
        return rentRange(c, tier, grade).max();
    }

    /** The bottom of the rent range at a Tier and Grade, in marks per day. */
    public static double rentMin(Config c, Tier tier, int grade) {
        return rentRange(c, tier, grade).min();
    }

    // ==================================================================
    // Wages
    // ==================================================================

    /**
     * The wage floor at a Tier: what a worker needs to rent the cheapest Grade 1
     * House at the affordability share. Same for every product and every Grade,
     * because the constraint is housing, not the ground.
     */
    public static double wageFloor(Config c, Tier tier) {
        EconomyParameters p = EconomyParameters.of(c);
        return Math.max(1, up(p.wageFloorShare() * rentMin(c, tier, 1) / p.affordabilityShare()));
    }

    /**
     * An Ore Mine's wage range for one product: the living-wage floor, and a
     * ceiling the product can actually pay — its expected value per worker-day at
     * that Grade's dig rate over {@code mines.returnTarget} — but never narrower
     * than {@code wages.minSpread}, or the owner has no slider to move.
     */
    public static Range mineWageRange(Config c, Tier tier, Product product, int grade) {
        EconomyParameters p = EconomyParameters.of(c);
        double floor = wageFloor(c, tier);
        double canPay = productMarksPerWorkerDay(c, product, tier, grade) / p.mineReturnTarget();
        double ceiling = down(Math.max(canPay, floor * p.wageMinSpread()));
        return new Range(floor, Math.max(floor + 1, ceiling));
    }

    /**
     * A School's wage range. A School has no product, so its ceiling is
     * {@code wages.ceilingFactor} times the best world-paid income the Tier
     * unlocks at the School's Grade: a Teacher may be paid a quarter more than
     * the best Job in town, and no more.
     */
    public static Range schoolWageRange(Config c, Tier tier, int grade) {
        EconomyParameters p = EconomyParameters.of(c);
        double floor = wageFloor(c, tier);
        double ceiling = down(Math.max(p.wageCeilingFactor() * bestWorldPaidIncome(c, tier, grade),
                floor * p.wageMinSpread()));
        return new Range(floor, Math.max(floor + 1, ceiling));
    }

    // ==================================================================
    // Mines
    // ==================================================================

    /** The Tier at which Ore Mines unlock. */
    public static Tier mineUnlockTier(Config c) {
        return Tier.of(c.str("mines.unlockTier"));
    }

    /** {@code digRate(tier) x (base + perGrade x Grade)}: a better mine digs faster. */
    public static double digRate(Config c, Tier tier, int grade) {
        int g = Math.max(1, Math.min(5, grade));
        return tier.digRate(c)
                * (c.d("mines.digRateGrade.base") + c.d("mines.digRateGrade.perGrade") * g);
    }

    /**
     * Marks of product one worker brings up in a day at {@code blocksPerDay}
     * blocks of <em>rock</em>, before the boost. Air, water and cave space cost
     * nothing to pass, so the density is the product's share of the rock (13).
     */
    public static double unboostedMarksAt(Config c, Product product, double blocksPerDay) {
        return blocksPerDay * product.density(c) * product.recovery(c)
                * product.itemsPerBlock(c) * product.marks(c);
    }

    /**
     * The dig rate of the <em>weakest mine that can be built</em>: a Grade 1 mine
     * at the Tier Ore Mines unlock. The output boost is sized here rather than at
     * {@code mines.referenceDigRate}, so the worst mine in the game returns the
     * target at its floor wage instead of 72% of it (docs/sim/findings.md F14).
     */
    public static double weakestDigRate(Config c) {
        return digRate(c, mineUnlockTier(c), 1);
    }

    /**
     * The per-product output boost: what the ground is multiplied by so that the
     * weakest mine that can be built can pay a living wage and return
     * {@code mines.returnTarget} on it. One where the ground already manages
     * that, more where it does not.
     */
    public static double outputBoost(Config c, Product product) {
        EconomyParameters p = EconomyParameters.of(c);
        double measured = unboostedMarksAt(c, product, weakestDigRate(c));
        if (measured <= 0) {
            return 1;
        }
        double wanted = wageFloor(c, mineUnlockTier(c)) * p.mineReturnTarget();
        return Math.max(1, round2(wanted / measured));
    }

    /** Product items one worker brings up in a day, boost and admin knob included. */
    public static double productItemsPerWorkerDay(Config c, Product product, Tier tier,
                                                  int grade) {
        return digRate(c, tier, grade) * product.density(c) * product.recovery(c)
                * product.itemsPerBlock(c) * outputBoost(c, product)
                * c.d("mines.outputMultiplier");
    }

    /** The mark value of that day's work, which is what a wage ceiling is set from. */
    public static double productMarksPerWorkerDay(Config c, Product product, Tier tier,
                                                  int grade) {
        return productItemsPerWorkerDay(c, product, tier, grade) * product.marks(c);
    }

    // ==================================================================
    // Tiers
    // ==================================================================

    /**
     * A Tier's ceiling income in marks per day: every Resident housed, at
     * {@code tiers.typicalRentShare} of the rent maximum for the Tier's top
     * House Grade.
     */
    public static double tierCeilingMarks(Config c, Tier tier) {
        EconomyParameters p = EconomyParameters.of(c);
        double rent = rentMax(c, tier, tier.maxHouseGrade(c));
        return Math.rint(tier.residentCap(c) * p.typicalRentShare() * rent);
    }

    /** {@code payout.dailyCapFactor} times the Tier's ceiling (12, Admin knobs). */
    public static double dailyCapMarks(Config c, Tier tier) {
        return tierCeilingMarks(c, tier) * c.d("payout.dailyCapFactor");
    }

    /**
     * The currency part of a charter fee, in marks: {@code tiers.feeDays} of the
     * <em>current</em> Tier's ceiling, rounded to whole currency items so the fee
     * reads as "9 diamonds" and not as a fraction of one.
     */
    public static double charterFeeMarks(Config c, Tier reaching) {
        return charterFeeUnits(c, reaching) * EconomyParameters.of(c).peg();
    }

    /** The same fee in whole currency items, which is how 09 states it. */
    public static long charterFeeUnits(Config c, Tier reaching) {
        EconomyParameters p = EconomyParameters.of(c);
        Tier from = previous(reaching);
        double marks = p.feeDays() * tierCeilingMarks(c, from);
        return Math.max(1, Math.round(marks / p.peg()));
    }

    /** Days of the current Tier's ceiling that the fee actually works out at. */
    public static double charterFeeDays(Config c, Tier reaching) {
        return charterFeeMarks(c, reaching) / tierCeilingMarks(c, previous(reaching));
    }

    private static Tier previous(Tier reaching) {
        if (reaching.ordinal() == 0) {
            throw new IllegalArgumentException("nothing is promoted to " + reaching.key());
        }
        return Tier.values()[reaching.ordinal() - 1];
    }

    // ==================================================================
    // Rounding
    // ==================================================================

    /** A maximum rounds down, so it can never exceed the relation it came from. */
    public static double down(double marks) {
        return Math.floor(marks + 1e-9);
    }

    /** A minimum rounds up, for the same reason in the other direction. */
    public static double up(double marks) {
        return Math.ceil(marks - 1e-9);
    }

    /** Boosts and other multipliers print and store to two decimals. */
    public static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }
}
