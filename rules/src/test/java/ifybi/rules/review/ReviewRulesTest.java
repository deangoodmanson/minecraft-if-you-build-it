package ifybi.rules.review;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.core.Dice;
import ifybi.rules.domain.Review;
import ifybi.rules.domain.Score;
import ifybi.rules.domain.Town;
import ifybi.rules.rating.Comparison;
import ifybi.rules.rating.RatingResult;
import ifybi.rules.rating.Rubric;
import ifybi.rules.support.Towns;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** When and how the Reviewer visits (docs/mechanics/08-reviewer-and-scoring.md). */
class ReviewRulesTest {

    private final Config cfg = Config.defaults();

    @Test
    void anUnchangedTownIsNeverVisited() {
        // Fresh change hash and last-visit hash both default to 0: unchanged.
        Town t = Towns.hamlet(cfg);
        assertNull(ReviewRules.nextVisit(cfg, new Dice(1), t, 10));
    }

    @Test
    void theVisitDayIsInsideTheWindow() {
        Town t = Towns.hamlet(cfg).withChangeHash(7);
        Dice dice = new Dice(11);
        for (int trial = 0; trial < 200; trial++) {
            Integer day = ReviewRules.nextVisit(cfg, dice, t, 100);
            assertTrue(day != null && day >= 101 && day <= 130,
                    "day " + day + " outside [101, 130]");
        }
    }

    @Test
    void theReviewCarriesTheChangeSinceLastVisit() {
        Score previousScore = new Score(50, 50, 50, 50, 50, 50, List.of());
        Review previous = new Review(1, previousScore, null, null, List.of(), true, null, 0);
        Score now = new Score(60, 55, 50, 50, 50, 53, List.of());

        Review review = ReviewRules.visit(cfg, Towns.hamlet(cfg), now, previous, false,
                List.of(), 31);

        assertEquals(now, review.score());
        assertEquals(10, review.score().safety() - previous.score().safety(), 1e-9);
        assertEquals(3, review.score().total() - previous.score().total(), 1e-9);
        assertTrue(review.partial(), "no rating service in the rules layer");
        assertNull(review.verdict(), "not a promotion Visit");
    }

    @Test
    void aPromotionVisitPassesWhenNothingIsUnmet() {
        Score score = new Score(90, 90, 90, 90, 90, 90, List.of());
        Review review = ReviewRules.visit(cfg, Towns.hamlet(cfg), score, null, true, List.of(),
                31);
        assertTrue(review.verdict().pass());
        assertTrue(review.verdict().unmet().isEmpty());
    }

    @Test
    void aPromotionVisitFailsWithTheUnmetList() {
        Score score = new Score(30, 30, 30, 30, 30, 30, List.of());
        List<String> unmet = List.of("Residents: 3 of 5", "Score: 30 of 40");
        Review review = ReviewRules.visit(cfg, Towns.hamlet(cfg), score, null, true, unmet, 31);
        assertFalse(review.verdict().pass());
        assertEquals(unmet, review.verdict().unmet());
    }

    @Test
    void beautyBlendsAtHalfWeightAfterTheFirstVisit() {
        assertEquals(80, ReviewRules.blendBeauty(cfg, 50, 80, true), 1e-9);
        assertEquals(65, ReviewRules.blendBeauty(cfg, 50, 80, false), 1e-9);
        assertEquals(50, ReviewRules.blendBeauty(cfg, 50, 50, false), 1e-9);
    }

    private static RatingResult rating(long changeHash) {
        Rubric rubric = new Rubric(15, 16, 12, 10, 14);
        return new RatingResult(changeHash, rubric, "The roofs vary; the paths are unlit.",
                List.of(new Review.SectionNote(0, 0, 42, "Six oak houses, unlit path.")),
                List.of(new Comparison(UUID.randomUUID(), true)));
    }

    @Test
    void aNullRatingReproducesTheCurrentPartialReviewExactly() {
        Score score = new Score(60, 55, 50, 50, 50, 53, List.of());
        Town town = Towns.hamlet(cfg).withChangeHash(9);
        Review withNull = ReviewRules.visit(cfg, town, score, null, false, List.of(), 31, null);
        Review sevenArg = ReviewRules.visit(cfg, town, score, null, false, List.of(), 31);
        assertEquals(sevenArg, withNull);
        assertTrue(withNull.partial());
        assertNull(withNull.beautyRaw());
        assertNull(withNull.beautyText());
        assertTrue(withNull.notes().isEmpty());
        assertEquals(9, withNull.changeHash());
    }

    @Test
    void aRatedVisitIsNonPartialWithTheNotesAndFeedbackAndTheVerdictLogicUnchanged() {
        Score score = new Score(60, 55, 50, 50, 50, 53, List.of());
        Town town = Towns.hamlet(cfg).withChangeHash(9);
        RatingResult rating = rating(9);

        Review notPromotion = ReviewRules.visit(cfg, town, score, null, false, List.of(), 31,
                rating);
        assertFalse(notPromotion.partial());
        assertEquals(rating.rubric().total(), notPromotion.beautyRaw(), 1e-9);
        assertEquals(rating.feedback(), notPromotion.beautyText());
        assertEquals(rating.notes(), notPromotion.notes());
        assertEquals(rating.changeHash(), notPromotion.changeHash());
        assertNull(notPromotion.verdict(), "not a promotion Visit");

        Review pass = ReviewRules.visit(cfg, town, score, null, true, List.of(), 31, rating);
        assertTrue(pass.verdict().pass());

        List<String> unmet = List.of("Roads: 3 of 11 not connected");
        Review fail = ReviewRules.visit(cfg, town, score, null, true, unmet, 31, rating);
        assertFalse(fail.verdict().pass());
        assertEquals(unmet, fail.verdict().unmet());
    }

    @Test
    void aRatedResultIsAcceptedEvenAgainstAStaleChangeHash() {
        Score score = new Score(60, 55, 50, 50, 50, 53, List.of());
        Town town = Towns.hamlet(cfg).withChangeHash(99);
        RatingResult stale = rating(9);

        Review review = ReviewRules.visit(cfg, town, score, null, false, List.of(), 31, stale);
        assertFalse(review.partial(), "still accepted though the town has moved on");
        assertEquals(9, review.changeHash(), "records the hash the service actually judged");
    }

    @Test
    void beautyAfterIsWholeOnTheFirstVisitAndHalfWeightAfter() {
        Town town = Towns.hamlet(cfg).withBeauty(50);
        RatingResult rating = rating(9);

        assertEquals(rating.rubric().total(),
                ReviewRules.beautyAfter(cfg, town, null, rating), 1e-9, "no previous Visit");

        Review previousPartial = ReviewRules.visit(cfg, town, town.score(), null, false,
                List.of(), 20);
        assertEquals(rating.rubric().total(),
                ReviewRules.beautyAfter(cfg, town, previousPartial, rating), 1e-9,
                "no previous non-partial Visit");

        Review previousRated = ReviewRules.visit(cfg, town, town.score(), null, false, List.of(),
                20, rating);
        double expectedHalf = halfBlend(town.beauty(), rating.rubric().total());
        assertEquals(expectedHalf, ReviewRules.beautyAfter(cfg, town, previousRated, rating),
                1e-9);
    }

    private static double halfBlend(double standing, double judged) {
        return standing * 0.5 + judged * 0.5;
    }
}
