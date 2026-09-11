package ifybi.rules.rating;

import ifybi.rules.Config;
import ifybi.rules.domain.Appraisal;

/**
 * When the mod submits to and polls the rating service, and when it gives up
 * and marks a Review partial (docs/06-rating-service.md, "Contract";
 * docs/mechanics/08-reviewer-and-scoring.md, "How a Visit sees the town").
 * Pure predicates: no clock, no HTTP, just the day numbers and whether a job
 * is already in flight.
 */
public final class RatingSchedule {

    private RatingSchedule() {
    }

    /**
     * True when a Review should be submitted: a Visit is scheduled within
     * {@code rating.leadDays} dawns from today (inclusive, {@code 0} to
     * {@code leadDays} away), or a promotion Visit was requested (submitted
     * within a day regardless of the ordinary schedule, 08 "On request"), and
     * no job is already pending for this town.
     */
    public static boolean submitDue(Config cfg, Integer nextVisitOn, int today, boolean pending,
                                    boolean promotionRequested) {
        if (pending) {
            return false;
        }
        if (promotionRequested) {
            return true;
        }
        if (nextVisitOn == null) {
            return false;
        }
        int lead = cfg.i("rating.leadDays");
        int daysAway = nextVisitOn - today;
        return daysAway >= 0 && daysAway <= lead;
    }

    /**
     * True when the Visit day has arrived or passed with nothing back: the
     * Review is marked partial and beauty held (06, "The mod submits a
     * Review... if nothing has come back by the Visit the Review is marked
     * partial").
     */
    public static boolean late(Integer nextVisitOn, int today) {
        return nextVisitOn != null && today >= nextVisitOn;
    }

    /**
     * True when an Appraisal should be submitted: booked, the booked day is
     * within {@code rating.leadDays} dawns from today (inclusive), and no job
     * is already pending for this House.
     */
    public static boolean appraisalSubmitDue(Config cfg, Appraisal a, int today, boolean pending) {
        if (pending || a == null || a.bookedFor() == null) {
            return false;
        }
        int lead = cfg.i("rating.leadDays");
        int daysAway = a.bookedFor() - today;
        return daysAway >= 0 && daysAway <= lead;
    }
}
