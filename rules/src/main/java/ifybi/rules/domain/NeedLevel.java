package ifybi.rules.domain;

/** Derived from thresholds (docs/mechanics/07-basic-needs.md). */
public enum NeedLevel {
    GREEN,
    YELLOW,
    RED;

    public boolean atLeastYellow() {
        return this != RED;
    }
}
