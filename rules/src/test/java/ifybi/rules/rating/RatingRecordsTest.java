package ifybi.rules.rating;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import ifybi.rules.domain.Review;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Rubric validation and total()/list-copying on the rating result records. */
class RatingRecordsTest {

    @Test
    void rubricTotalsToTheSumOfItsFiveCriteria() {
        Rubric r = new Rubric(20, 20, 20, 20, 20);
        assertEquals(100, r.total());
        Rubric zero = new Rubric(0, 0, 0, 0, 0);
        assertEquals(0, zero.total());
        Rubric mixed = new Rubric(15, 16, 12, 10, 14);
        assertEquals(67, mixed.total());
    }

    @Test
    void rubricRejectsAnyCriterionOutside0To20() {
        assertThrows(IllegalArgumentException.class, () -> new Rubric(-1, 10, 10, 10, 10));
        assertThrows(IllegalArgumentException.class, () -> new Rubric(21, 10, 10, 10, 10));
        assertThrows(IllegalArgumentException.class, () -> new Rubric(10, -1, 10, 10, 10));
        assertThrows(IllegalArgumentException.class, () -> new Rubric(10, 10, 21, 10, 10));
        assertThrows(IllegalArgumentException.class, () -> new Rubric(10, 10, 10, -1, 10));
        assertThrows(IllegalArgumentException.class, () -> new Rubric(10, 10, 10, 10, 21));
    }

    @Test
    void houseRubricTotalsAndValidatesTheSameShape() {
        HouseRubric r = new HouseRubric(20, 20, 20, 20, 20);
        assertEquals(100, r.total());
        assertThrows(IllegalArgumentException.class, () -> new HouseRubric(21, 0, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new HouseRubric(0, 0, 0, 0, -1));
    }

    @Test
    void comparisonAllowsANullWonAsADraw() {
        Comparison draw = new Comparison(UUID.randomUUID(), null);
        assertEquals(null, draw.won());
    }

    @Test
    void ratingResultCopiesItsLists() {
        List<Review.SectionNote> notes = new ArrayList<>();
        notes.add(new Review.SectionNote(0, 0, 1L, "here"));
        List<Comparison> comparisons = new ArrayList<>();
        comparisons.add(new Comparison(UUID.randomUUID(), true));

        RatingResult result = new RatingResult(1L, new Rubric(1, 1, 1, 1, 1), "feedback",
                notes, comparisons);

        notes.add(new Review.SectionNote(1, 0, 2L, "elsewhere"));
        comparisons.add(new Comparison(UUID.randomUUID(), false));

        assertEquals(1, result.notes().size(), "defensive copy, not a view");
        assertEquals(1, result.comparisons().size(), "defensive copy, not a view");
    }

    @Test
    void appraisalResultCarriesItsFields() {
        HouseRubric rubric = new HouseRubric(10, 10, 10, 10, 10);
        AppraisalResult result = new AppraisalResult(7L, rubric, "advice");
        assertEquals(7L, result.blockHash());
        assertEquals(rubric, result.rubric());
        assertEquals("advice", result.advice());
    }
}
