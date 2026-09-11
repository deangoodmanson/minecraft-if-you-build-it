package ifybi.rules.domain;

import java.util.List;

/**
 * The shapes a Household arrives in, drawn from {@code households.mix}
 * (docs/mechanics/06-residents-and-jobs.md).
 */
public enum HouseholdShape {
    SINGLE("single", 1, 0),
    COUPLE("couple", 2, 0),
    FAMILY_ONE_CHILD("familyOneChild", 3, 1),
    FAMILY_TWO_CHILDREN("familyTwoChildren", 4, 2);

    private final String key;
    private final int members;
    private final int children;

    HouseholdShape(String key, int members, int children) {
        this.key = key;
        this.members = members;
        this.children = children;
    }

    /** The config key segment: {@code households.mix.<key>}. */
    public String key() {
        return key;
    }

    /** Total members, children included. All count toward the Tier's Resident cap. */
    public int members() {
        return members;
    }

    /** How many School places this Household needs. */
    public int children() {
        return children;
    }

    /** Adults: the worker plus any partner. */
    public int adults() {
        return members - children;
    }

    /** The roles in order, worker first. */
    public List<HouseholdRole> roles() {
        return switch (this) {
            case SINGLE -> List.of(HouseholdRole.WORKER);
            case COUPLE -> List.of(HouseholdRole.WORKER, HouseholdRole.PARTNER);
            case FAMILY_ONE_CHILD ->
                    List.of(HouseholdRole.WORKER, HouseholdRole.PARTNER, HouseholdRole.CHILD);
            case FAMILY_TWO_CHILDREN ->
                    List.of(HouseholdRole.WORKER, HouseholdRole.PARTNER,
                            HouseholdRole.CHILD, HouseholdRole.CHILD);
        };
    }
}
