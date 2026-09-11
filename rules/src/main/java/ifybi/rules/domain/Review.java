package ifybi.rules.domain;

import java.util.List;

/**
 * The report from one Visit (docs/02-domain-model.md, "Review";
 * docs/mechanics/08-reviewer-and-scoring.md). Beauty is judged in two steps,
 * describe then judge, but nothing before the rating service exists reaches
 * the rules: a Review here carries whatever
 * {@code ifybi.rules.review.ReviewRules#visit} was given.
 *
 * @param on         the day of the Visit
 * @param score      the live Score as of the Visit
 * @param beautyRaw  the judge's rubric total before half-weighting; null
 *                   without the rating service (a partial Review)
 * @param beautyText from the judge, verbatim; null when partial
 * @param notes      the Notebook, one line per Section; empty when partial
 * @param partial    true when the rating service was unreachable or late
 * @param verdict    only for a promotion Visit
 * @param changeHash the change hash this Visit judged
 */
public record Review(
        int on,
        Score score,
        Double beautyRaw,
        String beautyText,
        List<SectionNote> notes,
        boolean partial,
        Verdict verdict,
        long changeHash) {

    public Review {
        notes = List.copyOf(notes);
    }

    /** One line of the Notebook, placed by Section grid coordinates from the Town Hall. */
    public record SectionNote(int x, int z, long hash, String text) {
    }

    /** {@code pass} or {@code fail} with reasons, for a promotion Visit only. */
    public record Verdict(boolean pass, List<String> unmet) {

        public Verdict {
            unmet = List.copyOf(unmet);
        }

        public static Verdict passed() {
            return new Verdict(true, List.of());
        }

        public static Verdict failed(List<String> unmet) {
            return new Verdict(false, unmet);
        }
    }
}
