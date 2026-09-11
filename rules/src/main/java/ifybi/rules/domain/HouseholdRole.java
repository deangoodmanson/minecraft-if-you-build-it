package ifybi.rules.domain;

/**
 * A Resident's place in its Household (docs/mechanics/06-residents-and-jobs.md).
 * Exactly one member is the worker; a partner does not work; children go to School.
 */
public enum HouseholdRole {
    WORKER,
    PARTNER,
    CHILD;

    /** Children eat half an adult's hunger points (07). */
    public boolean isChild() {
        return this == CHILD;
    }
}
