package ifybi.mod.rating;

import ifybi.rules.world.Box;
import ifybi.rules.world.Pos;
import java.util.UUID;

/**
 * One House's Appraisal, ready to submit (docs/06-rating-service.md, "An
 * Appraisal's carries the town id, plot id, block hash, and entry door
 * position"; docs/mechanics/14-agent.md, "The first visit").
 *
 * @param plotId     the House Plot's id
 * @param houseBox   {@code SectionRules.houseBox} of the Building's bounding
 *                   box: the {@code house} export part is positioned relative
 *                   to this box's min corner, which the metadata's own
 *                   {@code box} field also carries so the service can place
 *                   the entry door inside the export
 * @param entryDoor  the House's entry door, in absolute world coordinates
 * @param facing     the door's own facing: {@code north}, {@code south},
 *                   {@code east}, or {@code west}
 * @param blockHash  the House box's own block hash, from the last inspection
 *                   that measured it
 */
public record AppraisalPlan(UUID plotId, Box houseBox, Pos entryDoor, String facing,
		long blockHash) {
}
