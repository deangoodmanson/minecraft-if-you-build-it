package ifybi.rules.review;

import ifybi.rules.Config;
import ifybi.rules.core.Dice;
import ifybi.rules.domain.Review;
import ifybi.rules.domain.Score;
import ifybi.rules.domain.Town;
import ifybi.rules.rating.RatingResult;
import ifybi.rules.score.ScoreRules;
import java.util.List;

/**
 * When and how the Reviewer visits (docs/mechanics/08-reviewer-and-scoring.md,
 * "When the Reviewer visits" and "The written Review"). The four local Score
 * dimensions are live and read every dawn ({@code ScoreRules}); this class is
 * only the rare, thorough, once-a-month (or on-request) part that leaves the
 * server.
 */
public final class ReviewRules {

    private ReviewRules() {
    }

    /**
     * The next scheduled Visit day, or null. An unchanged town — its change hash
     * has not moved since the Visit that set {@code lastVisitHash} — is never
     * re-visited and never costs a rating call. Otherwise a day drawn uniformly
     * from {@code [today + 1, today + review.intervalDays]}, the interval never
     * below {@code review.intervalDaysFloor} (14).
     */
    public static Integer nextVisit(Config cfg, Dice dice, Town town, int today) {
        if (town.changeHash() == town.lastVisitHash()) {
            return null;
        }
        int interval = ScoreRules.reviewIntervalDays(cfg);
        return today + 1 + dice.nextInt(interval);
    }

    /**
     * The Review a Visit produces without a rating result: the dimension table
     * as of the Visit (the change since {@code previous} is
     * {@code score.dimension - previous.score.dimension}, 0 when there was no
     * previous Visit), the three lowest items {@link Score#lowest()} already
     * names, no beauty judgment or Notebook ({@code partial = true}), and a
     * Tier verdict only when this is a promotion Visit: pass when
     * {@code unmet} is empty, else fail naming it. Delegates to the 8-arg
     * overload with a null rating.
     *
     * <p>The caller sets the returned town's {@code lastVisitHash} to the change
     * hash this Visit judged and stores the Review; this method only builds the
     * report.
     */
    public static Review visit(Config cfg, Town town, Score score, Review previous,
                               boolean promotionRequested, List<String> unmet, int today) {
        return visit(cfg, town, score, previous, promotionRequested, unmet, today, null);
    }

    /**
     * The Review a Visit produces. Everything the 7-arg overload builds, plus:
     * when {@code rating} is null this is exactly the current partial Review
     * (no rating service, or nothing came back by the Visit day, 06 "if
     * nothing has come back by the Visit the Review is marked partial");
     * otherwise the Review is not partial, {@code beautyRaw} is
     * {@code rating.rubric().total()}, {@code beautyText} is
     * {@code rating.feedback()}, {@code notes} is {@code rating.notes()}, and
     * the Review's {@code changeHash} is {@code rating.changeHash()} — the hash
     * the service actually judged, not necessarily the town's current
     * {@code changeHash}: <b>a result whose changeHash is not the town's
     * current changeHash is still accepted</b>, because the service judged the
     * snapshot it was sent, and a town can change again while a job is in
     * flight (06, "Contract").
     *
     * <p>The caller sets the returned town's {@code lastVisitHash} to the
     * returned Review's {@code changeHash} and stores the Review; this method
     * only builds the report. Beauty itself is not set here — see
     * {@link #beautyAfter}.
     */
    public static Review visit(Config cfg, Town town, Score score, Review previous,
                               boolean promotionRequested, List<String> unmet, int today,
                               RatingResult rating) {
        Review.Verdict verdict = !promotionRequested ? null
                : unmet.isEmpty() ? Review.Verdict.passed() : Review.Verdict.failed(unmet);
        if (rating == null) {
            return new Review(today, score, null, null, List.of(), true, verdict,
                    town.changeHash());
        }
        return new Review(today, score, (double) rating.rubric().total(), rating.feedback(),
                rating.notes(), false, verdict, rating.changeHash());
    }

    /**
     * The beauty dimension at each Visit: half weight against the standing
     * value, the first Visit taken whole (08, "How a Visit sees the town").
     * Delegates to {@link ScoreRules#blendBeauty}, the one place the formula is
     * defined.
     */
    public static double blendBeauty(Config cfg, double standing, double raw, boolean first) {
        return ScoreRules.blendBeauty(cfg, standing, raw, first);
    }

    /**
     * The beauty dimension after a rated Visit: {@link #blendBeauty}, taken
     * whole on the first Visit — the first {@code rating}-bearing Review, not
     * merely the first Review ever, since a partial Review carries no rubric to
     * blend from (08, "The first Visit is taken whole"). "No previous Visit" is
     * {@code previous == null} or {@code previous.partial()}. The caller stores
     * the result with {@link Town#withBeauty}.
     */
    public static double beautyAfter(Config cfg, Town town, Review previous, RatingResult rating) {
        boolean first = previous == null || previous.partial();
        return blendBeauty(cfg, town.beauty(), rating.rubric().total(), first);
    }
}
