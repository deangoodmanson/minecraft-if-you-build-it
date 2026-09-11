package ifybi.rules.rating;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.domain.Appraisal;
import org.junit.jupiter.api.Test;

/**
 * The submit-ahead-and-hold-if-late predicates (docs/06-rating-service.md,
 * "Contract"; docs/mechanics/08-reviewer-and-scoring.md). {@code rating.leadDays}
 * is 5 in the shipped config.
 */
class RatingScheduleTest {

    private final Config cfg = Config.defaults();

    @Test
    void submitDueInsideTheLeadWindowAndNotOutsideIt() {
        int today = 100;
        // Scheduled today: due. Scheduled leadDays away: still due (inclusive).
        assertTrue(RatingSchedule.submitDue(cfg, today, today, false, false));
        assertTrue(RatingSchedule.submitDue(cfg, today + 5, today, false, false));
        // One day further out: not yet due.
        assertFalse(RatingSchedule.submitDue(cfg, today + 6, today, false, false));
        // No Visit scheduled at all.
        assertFalse(RatingSchedule.submitDue(cfg, null, today, false, false));
    }

    @Test
    void submitDueIsFalseWhileAJobIsPending() {
        int today = 100;
        assertFalse(RatingSchedule.submitDue(cfg, today, today, true, false));
        assertFalse(RatingSchedule.submitDue(cfg, null, today, true, true),
                "pending beats even a promotion request");
    }

    @Test
    void aPromotionRequestIsDueRegardlessOfTheOrdinarySchedule() {
        int today = 100;
        assertTrue(RatingSchedule.submitDue(cfg, null, today, false, true));
        assertTrue(RatingSchedule.submitDue(cfg, today + 400, today, false, true));
    }

    @Test
    void lateOnOrAfterTheVisitDayWithNothingBack() {
        assertFalse(RatingSchedule.late(null, 100), "no Visit scheduled");
        assertFalse(RatingSchedule.late(101, 100), "the day before");
        assertTrue(RatingSchedule.late(100, 100), "the Visit day itself");
        assertTrue(RatingSchedule.late(90, 100), "past the Visit day");
    }

    @Test
    void appraisalSubmitDueBookedInsideTheLeadWindowAndNotPending() {
        int today = 100;
        Appraisal booked = new Appraisal(50, null, today + 5, "");
        assertTrue(RatingSchedule.appraisalSubmitDue(cfg, booked, today, false));

        Appraisal tooFarOut = new Appraisal(50, null, today + 6, "");
        assertFalse(RatingSchedule.appraisalSubmitDue(cfg, tooFarOut, today, false));

        assertFalse(RatingSchedule.appraisalSubmitDue(cfg, booked, today, true), "pending");

        Appraisal notBooked = new Appraisal(50, today - 40, null, "");
        assertFalse(RatingSchedule.appraisalSubmitDue(cfg, notBooked, today, false));

        assertFalse(RatingSchedule.appraisalSubmitDue(cfg, null, today, false));
    }
}
