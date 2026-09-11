package ifybi.rules.domain;

/**
 * The four road measures the Reviewer reads (docs/mechanics/03-structures.md,
 * "Road quality"). The road graph is the reader's job; the rules take the four
 * shares, and a simulator scenario states them.
 *
 * @param connectivity share of certified Structures connected to the centre
 * @param lit          share of road blocks lit to 8 or more
 * @param width        share of road blocks with a road block on at least one side
 * @param continuity   fewer segments for the same coverage, expressed 0 to 1
 */
public record RoadQuality(double connectivity, double lit, double width, double continuity) {

    public static final RoadQuality NONE = new RoadQuality(0, 0, 0, 0);
    public static final RoadQuality PERFECT = new RoadQuality(1, 1, 1, 1);

    public RoadQuality {
        connectivity = clamp01(connectivity);
        lit = clamp01(lit);
        width = clamp01(width);
        continuity = clamp01(continuity);
    }

    private static double clamp01(double v) {
        return Math.min(1, Math.max(0, v));
    }
}
