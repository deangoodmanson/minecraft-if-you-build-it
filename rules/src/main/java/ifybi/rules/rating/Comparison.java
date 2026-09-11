package ifybi.rules.rating;

import java.util.UUID;

/**
 * One pairwise comparison result against another town of the same Tier
 * (docs/06-rating-service.md, "Judging"; docs/mechanics/10-competition.md).
 * Implemented for M4 but unused until M5's Standing.
 *
 * @param against the other town's id
 * @param won     true or false, or null for a draw (asked twice with the order
 *                swapped; a disagreement is a draw)
 */
public record Comparison(UUID against, Boolean won) {
}
