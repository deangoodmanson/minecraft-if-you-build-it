package ifybi.rules.rating;

/**
 * The rating service's answer to an Appraisal job (docs/06-rating-service.md,
 * "Contract"; docs/mechanics/14-agent.md, "Appeal"): the House rubric and the
 * advice sentence, against the block hash the service judged.
 *
 * @param blockHash the hash of the exported House box the service judged
 * @param rubric    the five-criterion House rubric
 * @param advice    one sentence, verbatim from the model
 */
public record AppraisalResult(long blockHash, HouseRubric rubric, String advice) {
}
