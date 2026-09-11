package ifybi.rules.domain;

import java.util.UUID;

/**
 * The record of one villager (docs/mechanics/06-residents-and-jobs.md). The
 * Puppet is the view; this is the source of truth.
 *
 * @param workplace          workers: where they work, null when unemployed.
 *                           children: the School holding their place
 * @param unemployedDays     leaves at {@code residents.unemployedLeaveDays}
 * @param hungryDays         leaves at {@code needs.hungryLeaveDays}
 * @param unpaidDays         a wage-earner quits at {@code mines.unpaidQuitDays}
 * @param moveCooldownUntil  mine changes only; housing moves happen at termEndsOn
 * @param jobSince           the day the current Job was taken; workers re-evaluate weekly
 */
public record Resident(
        UUID id,
        String name,
        UUID household,
        HouseholdRole role,
        UUID lease,
        UUID workplace,
        JobKind job,
        int arrivedOn,
        int unemployedDays,
        int hungryDays,
        int unpaidDays,
        int moveCooldownUntil,
        int jobSince) {

    public static Resident of(UUID id, String name, UUID household, HouseholdRole role,
                              UUID lease, int day) {
        return new Resident(id, name, household, role, lease, null, null, day, 0, 0, 0, 0, day);
    }

    public boolean isWorker() {
        return role == HouseholdRole.WORKER;
    }

    public boolean employed() {
        return workplace != null;
    }

    /** Adults eat a full ration; children eat half (07). */
    public boolean isChild() {
        return role == HouseholdRole.CHILD;
    }

    public Resident withJob(UUID workplace, JobKind job, int day) {
        return new Resident(id, name, household, role, lease, workplace, job, arrivedOn,
                0, hungryDays, 0, moveCooldownUntil, day);
    }

    public Resident unemployed() {
        return new Resident(id, name, household, role, lease, null, null, arrivedOn,
                unemployedDays, hungryDays, 0, moveCooldownUntil, jobSince);
    }

    public Resident withLease(UUID plot) {
        return new Resident(id, name, household, role, plot, workplace, job, arrivedOn,
                unemployedDays, hungryDays, unpaidDays, moveCooldownUntil, jobSince);
    }

    public Resident withUnemployedDays(int days) {
        return new Resident(id, name, household, role, lease, workplace, job, arrivedOn,
                days, hungryDays, unpaidDays, moveCooldownUntil, jobSince);
    }

    public Resident withHungryDays(int days) {
        return new Resident(id, name, household, role, lease, workplace, job, arrivedOn,
                unemployedDays, days, unpaidDays, moveCooldownUntil, jobSince);
    }

    public Resident withUnpaidDays(int days) {
        return new Resident(id, name, household, role, lease, workplace, job, arrivedOn,
                unemployedDays, hungryDays, days, moveCooldownUntil, jobSince);
    }

    public Resident withMoveCooldownUntil(int day) {
        return new Resident(id, name, household, role, lease, workplace, job, arrivedOn,
                unemployedDays, hungryDays, unpaidDays, day, jobSince);
    }
}
