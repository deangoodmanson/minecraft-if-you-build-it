package ifybi.rules.market;

import ifybi.rules.domain.Tier;
import java.util.UUID;

/**
 * One open Lease as the server-wide market sees it
 * (docs/mechanics/05-leases-and-market.md). Households shop across every town,
 * so the pool is a flat list of these, not a per-town view.
 *
 * @param capacity       beds; a Household needs one per member
 * @param freeSchoolPlace whether the town has a free School place for a child
 * @param desirability   the town's Desirability, 0.5 to 2.0
 * @param bestJobIncome  marks per day the worker would earn at the best free Job
 *                       in that town; the affordability test's denominator
 */
public record Listing(
        UUID townId,
        UUID plotId,
        Tier tier,
        int grade,
        int appeal,
        double price,
        int capacity,
        boolean freeSchoolPlace,
        double desirability,
        double bestJobIncome) {
}
