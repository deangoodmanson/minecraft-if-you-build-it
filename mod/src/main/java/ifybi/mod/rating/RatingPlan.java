package ifybi.mod.rating;

import ifybi.rules.rating.SectionRules;
import ifybi.rules.world.Box;
import ifybi.rules.world.Column;
import java.util.List;

/**
 * What one dawn decided to submit for a Review, handed from
 * {@code ifybi.mod.dawn.TownDawn} (the worker) to {@code ifybi.mod.dawn.DawnLoop}
 * (the server thread), which hands it to {@link RatingClient} together with
 * the dawn's own immutable snapshot (docs/06-rating-service.md, "Export").
 *
 * <p>Every non-empty Section of {@code grid} is sent on every submission,
 * including a resubmission after a {@code failed} poll named
 * {@code missingSections} (06, "Contract"): 06 also says "a repeat request for
 * a known hash costs nothing", so the mod does not track which Section hashes
 * the service already has and always sends the whole current grid rather than
 * a partial one — simpler, and free by the service's own contract.
 *
 * @param grid       the Section grid this Visit is scheduled or overdue for
 * @param townBox    the whole-town export box: the Claim's box at the grid's
 *                   vertical bounds
 * @param changeHash the town's change hash as of this dawn's snapshot — what
 *                   the metadata's {@code changeHash} carries, and what the
 *                   eventual result's {@code changeHash} is compared against
 * @param roads      every road column of the Claim's road graph, for the
 *                   metadata's {@code roads} field (06, "A Review's
 *                   metadata.json carries... the road blocks")
 */
public record RatingPlan(SectionRules.Grid grid, Box townBox, long changeHash,
		List<Column> roads) {
}
