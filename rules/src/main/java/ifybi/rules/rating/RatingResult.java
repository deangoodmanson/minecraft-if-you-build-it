package ifybi.rules.rating;

import ifybi.rules.domain.Review;
import java.util.List;

/**
 * The rating service's answer to a Review job (docs/06-rating-service.md,
 * "Contract"): the rubric, the feedback paragraph, the Notebook lines, and the
 * pairwise comparisons, against the change hash the service actually judged.
 *
 * <p>{@link #changeHash()} need not equal the town's current
 * {@code changeHash} by the time the result comes back — the town may have
 * changed again while the job was in flight. The service judged the snapshot it
 * was sent, so the result is still accepted; see
 * {@link ifybi.rules.review.ReviewRules#visit}.
 *
 * @param changeHash  the hash the service judged
 * @param rubric      the five-criterion rubric
 * @param feedback    one paragraph, verbatim from the judge
 * @param notes       the Notebook, one line per Section
 * @param comparisons pairwise results against other towns of the same Tier;
 *                    implemented, unused until M5
 */
public record RatingResult(long changeHash, Rubric rubric, String feedback,
                           List<Review.SectionNote> notes, List<Comparison> comparisons) {

    public RatingResult {
        notes = List.copyOf(notes);
        comparisons = List.copyOf(comparisons);
    }
}
