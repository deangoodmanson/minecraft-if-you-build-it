package ifybi.rules.domain;

import java.util.List;

/**
 * The Town's live 0-to-100 rating (docs/mechanics/08-reviewer-and-scoring.md).
 * Four dimensions are recomputed every dawn; beauty is whatever the last Visit
 * found.
 *
 * @param lowest the three lowest measurable items, in words
 */
public record Score(
        double safety,
        double roads,
        double housing,
        double work,
        double beauty,
        double total,
        List<String> lowest) {

    public Score {
        lowest = List.copyOf(lowest);
    }

    public static Score neutral(double beauty) {
        return new Score(0, 0, 0, 0, beauty, 0, List.of());
    }
}
