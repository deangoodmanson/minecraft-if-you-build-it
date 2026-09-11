package ifybi.rules.domain;

import ifybi.rules.Config;

/** Hamlet, Village, Town, City. The Charter's level (docs/mechanics/09-charter-tiers.md). */
public enum Tier {
    HAMLET("hamlet"),
    VILLAGE("village"),
    TOWN("town"),
    CITY("city");

    private final String key;

    Tier(String key) {
        this.key = key;
    }

    /** The config key segment for this Tier: {@code tiers.<key>.residentCap}. */
    public String key() {
        return key;
    }

    public static Tier of(String key) {
        for (Tier t : values()) {
            if (t.key.equalsIgnoreCase(key)) {
                return t;
            }
        }
        throw new IllegalArgumentException("no Tier '" + key + "'");
    }

    /** The next Tier up, or empty at City. Tiers never decrease. */
    public Tier next() {
        return this == CITY ? null : values()[ordinal() + 1];
    }

    public boolean atLeast(Tier other) {
        return ordinal() >= other.ordinal();
    }

    public int claimArea(Config c) {
        return c.i("tiers." + key + ".claimArea");
    }

    public int searchBox(Config c) {
        return c.i("tiers." + key + ".searchBox");
    }

    public int buildingCap(Config c) {
        return c.i("tiers." + key + ".buildingCap");
    }

    public int residentCap(Config c) {
        return c.i("tiers." + key + ".residentCap");
    }

    public int maxHouseGrade(Config c) {
        return c.i("tiers." + key + ".maxHouseGrade");
    }

    public int minesPerTown(Config c) {
        return c.i("mines.perTown." + key);
    }

    /** The Tier's ceiling income, derived (docs/mechanics/09-charter-tiers.md). */
    public double ceilingMarks(Config c) {
        return ifybi.rules.economy.Economy.tierCeilingMarks(c, this);
    }

    /** {@code payout.dailyCapFactor} times the ceiling (12, Admin knobs). */
    public double dailyCap(Config c) {
        return ifybi.rules.economy.Economy.dailyCapMarks(c, this);
    }

    /** Blocks swept per worker per day before the mine's Grade factor. */
    public int digRate(Config c) {
        return c.i("mines.digRate." + key);
    }
}
