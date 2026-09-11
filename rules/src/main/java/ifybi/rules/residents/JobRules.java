package ifybi.rules.residents;

import ifybi.rules.Config;
import ifybi.rules.economy.Economy;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Tier;

/**
 * Job income, attraction, and who takes what
 * (docs/mechanics/06-residents-and-jobs.md, docs/mechanics/13-mines.md).
 */
public final class JobRules {

    private JobRules() {
    }

    /**
     * Income in marks per day, derived:
     * {@code economy.baseIncome x economy.gradeCurve[grade] x jobs.multiplier[job]}
     * (docs/mechanics/12-economy.md, "Anchors"). Owner-paid Jobs have no
     * multiplier: their income is the Wage. The admin knobs
     * {@code payout.multiplier} and {@code payout.job.&lt;name&gt;} scale the
     * result (12).
     */
    public static double income(Config c, JobKind job, int grade) {
        if (!job.worldPaid()) {
            throw new IllegalArgumentException(job.key() + " is owner-paid; use its wage");
        }
        return Economy.income(c, job, grade)
                * c.d("payout.multiplier") * c.d("payout.job." + job.key(), 1.0);
    }

    /** An owner-paid Job's income is its wage, scaled by the same admin knobs. */
    public static double wageIncome(Config c, JobKind job, double wage) {
        return wage * c.d("payout.multiplier") * c.d("payout.job." + job.key(), 1.0);
    }

    /** What a Resident earns at this Plot, world-paid or owner-paid. */
    public static double incomeAt(Config c, Plot plot) {
        JobKind job = plot.job();
        if (job == null || !plot.certified()) {
            return 0;
        }
        if (job.worldPaid()) {
            return income(c, job, plot.grade());
        }
        return wageIncome(c, job, plot.effectiveWage());
    }

    /**
     * Attraction: for world-paid Jobs the income; for a mine or a School the wage
     * times {@code 1 + mines.attractionPerGrade x Grade}, so a nicer mine is
     * cheaper to staff (13).
     */
    public static double attraction(Config c, Plot plot) {
        JobKind job = plot.job();
        if (job == null || !plot.certified()) {
            return 0;
        }
        if (job.worldPaid()) {
            return income(c, job, plot.grade());
        }
        return plot.effectiveWage() * (1 + c.d("mines.attractionPerGrade") * plot.grade());
    }

    /** True when this Tier has unlocked the Job (09). */
    public static boolean unlocked(Config c, JobKind job, Tier tier) {
        return tier.atLeast(job.unlocksAt(c));
    }

    /** Workers re-evaluate every {@code mines.reevaluateDays}. */
    public static boolean mayReevaluate(Config c, int jobSince, int today) {
        return today - jobSince >= c.i("mines.reevaluateDays");
    }

    /** A mine paying this much better attraction takes them, with a cooldown. */
    public static boolean worthSwitching(Config c, double current, double offered) {
        return offered >= current * (1 + c.d("mines.switchImprovement"));
    }

    public static int switchCooldownDays(Config c) {
        return c.i("mines.moveCooldownDays");
    }

    /** A worker leaves at {@code residents.unemployedLeaveDays} without a Job. */
    public static int unemployedLeaveDays(Config c) {
        return c.i("residents.unemployedLeaveDays");
    }

}
