package ifybi.rules.domain;

import ifybi.rules.Config;

/**
 * What a worker does (docs/mechanics/06-residents-and-jobs.md). All but
 * {@link #MINE_WORKER} and {@link #TEACHER} are world-paid: their income appears
 * with the work and the owner's share is rent. Those two are owner-paid from the
 * Treasury on the payroll.
 */
public enum JobKind {
    FARMER("farmer", true),
    BUTCHER("butcher", true),
    SHEPHERD("shepherd", true),
    LUMBERJACK("lumberjack", true),
    FISHER("fisher", true),
    QUARRIER("quarrier", true),
    SMITH("smith", true),
    SCHOLAR("scholar", true),
    TEACHER("teacher", false),
    MINE_WORKER("mineWorker", false);

    private final String key;
    private final boolean worldPaid;

    JobKind(String key, boolean worldPaid) {
        this.key = key;
        this.worldPaid = worldPaid;
    }

    public String key() {
        return key;
    }

    /** True when the world pays; false when the owner pays a Wage (13). */
    public boolean worldPaid() {
        return worldPaid;
    }

    public static JobKind of(String key) {
        for (JobKind j : values()) {
            if (j.key.equalsIgnoreCase(key)) {
                return j;
            }
        }
        throw new IllegalArgumentException("no JobKind '" + key + "'");
    }

    /** The Tier at which this Job unlocks. */
    public Tier unlocksAt(Config c) {
        return Tier.of(c.str("jobs.unlock." + key));
    }

    /**
     * True for a Job that needs something else in the town before anyone can work
     * it: the Smith wants a certified iron Ore Mine. A rent maximum is never
     * derived from a gated Job, because a town without the gate could not pay it
     * (docs/mechanics/04-inspector.md, "Rent range"; docs/sim/findings.md F13).
     */
    public boolean gated(Config c) {
        return c.bool("jobs.gated." + key, false);
    }

    /** Farmers deliver rent as food to the Granary in every settlement mode (07, 12). */
    public boolean feedsGranary() {
        return this == FARMER;
    }
}
