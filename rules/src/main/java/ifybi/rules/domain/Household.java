package ifybi.rules.domain;

import java.util.List;
import java.util.UUID;

/**
 * One to four Residents who arrive, live, and leave together
 * (docs/mechanics/06-residents-and-jobs.md). Exactly one member is the worker.
 *
 * @param unschooledDays counts while any child lacks a School place; the
 *                       Household leaves at {@code households.unschooledLeaveDays}
 */
public record Household(
        UUID id,
        HouseholdShape shape,
        UUID lease,
        List<UUID> members,
        int arrivedOn,
        int unschooledDays) {

    public Household {
        members = List.copyOf(members);
        if (members.size() != shape.members()) {
            throw new IllegalArgumentException(
                    "household " + shape + " wants " + shape.members() + " members, got " + members.size());
        }
    }

    public int size() {
        return members.size();
    }

    public int children() {
        return shape.children();
    }

    public UUID worker() {
        return members.get(0);
    }

    public Household withLease(UUID plot) {
        return new Household(id, shape, plot, members, arrivedOn, unschooledDays);
    }

    public Household withUnschooledDays(int days) {
        return new Household(id, shape, lease, members, arrivedOn, days);
    }
}
