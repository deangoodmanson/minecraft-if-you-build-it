package ifybi.rules.agent;

import ifybi.rules.Config;
import ifybi.rules.domain.Appraisal;
import ifybi.rules.domain.Plot;
import ifybi.rules.rating.AppraisalResult;

/**
 * The Agent: the week before a House can be let, the Appeal multiplier, and the
 * monthly re-appraisal (docs/mechanics/14-agent.md).
 *
 * <p>Every function here is pure: records in, a new Appraisal out.
 */
public final class AgentRules {

    private AgentRules() {
    }

    /** {@code agent.arrivalDays}, default 7. */
    public static int arrivalDays(Config c) {
        return c.i("agent.arrivalDays");
    }

    /**
     * {@code agent.reappraisalDays}, never configurable below 30
     * (docs/02-domain-model.md invariant). The floor is applied here so a bad
     * config cannot break the invariant.
     */
    public static int reappraisalDays(Config c) {
        return Math.max(c.i("agent.reappraisalDays"), c.i("agent.reappraisalDaysFloor"));
    }

    public static int neutralAppeal(Config c) {
        return c.i("agent.appeal.neutral");
    }

    /** m = 0.75 + appeal / 200. */
    public static double multiplier(Config c, int appeal) {
        double lo = c.d("agent.appeal.multiplierMin");
        double hi = c.d("agent.appeal.multiplierMax");
        double a = Math.min(100, Math.max(0, appeal));
        return lo + (hi - lo) * a / 100.0;
    }

    /**
     * The Agent is booked {@code agent.arrivalDays} out when the Inspector
     * certifies a House. A House re-certified after a revocation is booked again
     * like a new one.
     */
    public static Appraisal bookOnCertification(Config c, int today) {
        return Appraisal.unappraised(neutralAppeal(c), today + arrivalDays(c));
    }

    /** True on the booked dawn: the Appraisal is posted and the Lease may list. */
    public static boolean visitDue(Appraisal a, int today) {
        return a != null && a.bookedFor() != null && today >= a.bookedFor();
    }

    /**
     * Post the Appraisal. The first is taken whole; every later one is averaged
     * half-and-half with the standing Appeal, so one odd judgment moves a House
     * at most halfway.
     */
    public static Appraisal appraise(Config c, Appraisal standing, int judged, int today,
                                     String advice) {
        int appeal;
        if (standing == null || !standing.appraised()) {
            appeal = clamp(judged);
        } else {
            double blend = c.d("agent.appeal.blend");
            appeal = clamp((int) Math.round(
                    standing.appeal() * (1 - blend) + clamp(judged) * blend));
        }
        Appraisal base = standing == null
                ? Appraisal.unappraised(neutralAppeal(c), today)
                : standing;
        return base.appraised(appeal, today, advice);
    }

    /**
     * Post the Appraisal from a rating-service result. Delegates to
     * {@link #appraise(Config, Appraisal, int, int, String)} with
     * {@code result.rubric().total()} and {@code result.advice()}; "the first
     * Appraisal is taken whole; every later one is averaged half-and-half with
     * the standing Appeal" (14, "Appeal") is that method's existing behaviour,
     * confirmed by reading it above — unchanged here.
     */
    public static Appraisal appraise(Config c, Appraisal standing, AppraisalResult result,
                                     int today) {
        return appraise(c, standing, result.rubric().total(), today, result.advice());
    }

    /**
     * Whether the interval has passed so a re-appraisal may be requested or a
     * relisted House re-booked.
     */
    public static boolean intervalPassed(Config c, Appraisal a, int today) {
        return a != null && a.appraisedOn() != null
                && today - a.appraisedOn() >= reappraisalDays(c);
    }

    /**
     * Book a later visit: the owner requests one once the interval has passed, or
     * a vacant House is relisted and both the interval has passed and its blocks
     * changed. A relisted House whose Appeal is still current lists immediately,
     * so this returns the Appraisal unchanged.
     */
    public static Appraisal bookIfDue(Config c, Appraisal a, int today, boolean blocksChanged,
                                      boolean requested) {
        if (a == null || a.bookedFor() != null) {
            return a;
        }
        if (!intervalPassed(c, a, today)) {
            return a;
        }
        if (requested || blocksChanged) {
            return a.booked(today + arrivalDays(c));
        }
        return a;
    }

    /**
     * A Grade change from a spot check does not book the Agent; Appeal is about
     * taste, not the checklist.
     */
    public static Appraisal onGradeChange(Appraisal a) {
        return a;
    }

    /** A House with no Appraisal yet takes no Household, whatever its price (05, 14). */
    public static boolean canTakeHousehold(Plot house) {
        return house.certified()
                && house.appraisal() != null
                && house.appraisal().appraised();
    }

    private static int clamp(int appeal) {
        return Math.min(100, Math.max(0, appeal));
    }
}
