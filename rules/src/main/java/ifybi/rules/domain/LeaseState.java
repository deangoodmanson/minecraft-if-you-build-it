package ifybi.rules.domain;

/**
 * Derived from a Lease and its House's Appraisal (docs/mechanics/05-leases-and-market.md).
 */
public enum LeaseState {
    /** Certified, priced or not, but the Agent has not been. Not listed. */
    AWAITING_AGENT,
    /** Appraised and priced, nobody there. Listed on the market. */
    OPEN,
    /** A Household lives there under a Term. */
    HELD
}
