package ifybi.rules.economy;

import ifybi.rules.Config;
import ifybi.rules.domain.JobKind;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The anchors the whole economy is derived from
 * (docs/mechanics/12-economy.md, "Anchors").
 *
 * <p>Nothing in the game holds a rent, an income, a wage, a ceiling or a fee as
 * a number. Every one of them is computed from these dozen values by
 * {@link Economy}, so a relation the docs state — rent is affordable, a wage
 * floor houses its worker, a mine returns its target, a fee is N days of the
 * ceiling — holds by construction instead of by review.
 *
 * @param baseIncome         a Grade 1 Hamlet worker's income, marks per day
 * @param gradeCurve         what each Grade is worth as a multiple of Grade 1
 * @param jobMultiplier      what each world-paid Job earns as a multiple of base
 * @param affordabilityShare the share of income a Household's rent may reach
 * @param rentFloorShare     a rent range's minimum as a share of its maximum
 * @param wageFloorShare     the wage floor as a multiple of the wage that just
 *                           rents a Grade 1 House at the affordability share
 * @param wageCeilingFactor  a School's wage ceiling as a multiple of the best
 *                           world-paid income the Tier unlocks at that Grade
 * @param wageMinSpread      the narrowest a wage range may ever be, as a
 *                           multiple of its floor
 * @param mineReturnTarget   what a mine must return on its wage bill
 * @param referenceDigRate   the dig rate yields and the output boost are quoted at
 * @param feeDays            days of the current Tier's ceiling one charter fee is
 * @param typicalRentShare   a typical rent as a share of the Grade-appropriate max
 * @param peg                marks per currency item
 */
public record EconomyParameters(
        double baseIncome,
        Map<Integer, Double> gradeCurve,
        Map<JobKind, Double> jobMultiplier,
        double affordabilityShare,
        double rentFloorShare,
        double wageFloorShare,
        double wageCeilingFactor,
        double wageMinSpread,
        double mineReturnTarget,
        double referenceDigRate,
        int feeDays,
        double typicalRentShare,
        double peg) {

    private static final Map<Config, EconomyParameters> CACHE =
            Collections.synchronizedMap(new WeakHashMap<>());

    public EconomyParameters {
        gradeCurve = Map.copyOf(gradeCurve);
        jobMultiplier = Map.copyOf(jobMultiplier);
    }

    /** Read the anchors out of the shipped config. Cached per Config instance. */
    public static EconomyParameters of(Config c) {
        return CACHE.computeIfAbsent(c, EconomyParameters::read);
    }

    private static EconomyParameters read(Config c) {
        Map<Integer, Double> curve = new LinkedHashMap<>();
        for (int g = 1; g <= 5; g++) {
            curve.put(g, c.d("economy.gradeCurve." + g));
        }
        Map<JobKind, Double> multipliers = new EnumMap<>(JobKind.class);
        for (JobKind job : JobKind.values()) {
            String key = "jobs.multiplier." + job.key();
            if (c.has(key)) {
                multipliers.put(job, c.d(key));
            }
        }
        return new EconomyParameters(
                c.d("economy.baseIncome"),
                curve,
                multipliers,
                c.d("leases.affordabilityShare"),
                c.d("leases.rentFloorShare"),
                c.d("wages.floorShare"),
                c.d("wages.ceilingFactor"),
                c.d("wages.minSpread"),
                c.d("mines.returnTarget"),
                c.d("mines.referenceDigRate"),
                c.i("tiers.feeDays"),
                c.d("tiers.typicalRentShare"),
                c.d("currency.marksPerUnit"));
    }

    /** What Grade {@code g} is worth, as a multiple of Grade 1. Clamped to 1..5. */
    public double grade(int g) {
        return gradeCurve.get(Math.max(1, Math.min(5, g)));
    }

    /** True for a Job the world pays, which therefore has a multiplier. */
    public boolean worldPaid(JobKind job) {
        return jobMultiplier.containsKey(job);
    }

    public double multiplier(JobKind job) {
        Double m = jobMultiplier.get(job);
        if (m == null) {
            throw new IllegalArgumentException(job.key() + " is owner-paid; use its wage");
        }
        return m;
    }
}
