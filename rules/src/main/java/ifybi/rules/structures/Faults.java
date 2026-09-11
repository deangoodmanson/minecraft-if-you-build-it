package ifybi.rules.structures;

import ifybi.rules.world.Column;
import ifybi.rules.world.Pos;

/**
 * The fault strings of docs/mechanics/03-structures.md, "Pass requirements",
 * word for word and in one place. A player who reads that table knows exactly
 * why a building passed or failed, which only holds while these strings and that
 * table agree; the tests assert both.
 *
 * <p>Positions read as {@code "12, 64, -8"}, the form the Notice examples use
 * (docs/02-domain-model.md, Notice).
 */
public final class Faults {

    public static final String NO_SIGNED_DOOR = "No signed door";
    public static final String NO_BED = "No bed";
    /** The report's note when a house meets all five criteria on one level (03, Grade). */
    public static final String GRADE_5_SECOND_FLOOR = "Grade 5 needs a second floor";

    private Faults() {
    }

    public static String notEnclosed(Pos p) {
        return "Not enclosed: opening at " + p.text();
    }

    public static String sharedSpace(Pos p) {
        return "Opens onto shared space at " + p.text() + "; sign every door of the unit";
    }

    public static String noRoad(int within) {
        return "No road within " + within + " blocks of the door";
    }

    public static String darkHallway(Pos p) {
        return "Dark hallway at " + p.text();
    }

    public static String bedOnBothSides(Pos door) {
        return "Bed on both sides of the door at " + door.text();
    }

    public static String tooSmall(int minFloorBlocks) {
        return "Too small: " + minFloorBlocks + " floor blocks required";
    }

    public static String headroom(Pos p) {
        return "Headroom under 2 at " + p.text();
    }

    public static String dark(Pos p) {
        return "Dark at " + p.text();
    }

    public static String skyVisible(Pos p) {
        return "Sky visible at " + p.text();
    }

    // ---- the Workplace's work area (03, "The work area") -------------------

    /**
     * "Yard not sealed: opening at 12, -8". A column, not a position: a yard is
     * found with the Border's barrier rule, and the Border speaks in columns
     * (docs/mechanics/02-towns-and-plots.md, "Founding").
     */
    public static String yardNotSealed(Column c) {
        return "Yard not sealed: opening at " + c.text();
    }

    /** 03, "The work area", word for word. */
    public static final String YARD_NOT_TOUCHING = "Yard does not touch the building";

    /**
     * No door of the building has a yard behind it: it has no outdoor door, or
     * every one of them opens onto a road, and "a door that opens onto the street
     * has road on the other side and is not the yard door" (03).
     */
    public static final String NO_YARD = "No yard outside the building";

    /** A yard "contains no road" (03); the wording is this document's, not 03's. */
    public static String roadInYard(Column c) {
        return "Road through the yard at " + c.text();
    }

    /** A yard is "under 2,048 columns" (03); the wording follows 02's "Too large". */
    public static String yardTooLarge(int columns, int cap) {
        return String.format("Yard too large: %,d columns, under %,d allowed", columns, cap);
    }

    /**
     * The work area holds less than the Grade 1 count, so there is no Grade to
     * give. 03 tabulates the counts and never words this one; the shape follows
     * the House's "Too small: 12 floor blocks required".
     */
    public static String workAreaTooSmall(int required, String counted) {
        return "Work area too small: " + required + " " + counted + " required";
    }

    // ---- the Ore Mine's shaft and field (13, "The shaft is a road") --------

    /**
     * "The route fails with 'Shaft not walkable at x,y,z'" (13): the door's own
     * outer side found no connected road-palette ground to walk down at all, or
     * the walk stopped before reaching two blocks of headroom, a slab or stair
     * rise, or a road-palette surface — {@link #dark} covers the one remaining
     * reason a shaft stops, which is worded separately because it names a place
     * a fix reaches rather than a place the walk could never have gone.
     */
    public static String shaftNotWalkable(Pos p) {
        return "Shaft not walkable at " + p.text();
    }

    /**
     * "Output ... on a chest within 4 blocks of the anchor" (13); no such
     * chest, or no chest at all under the {@code [Output]} sign.
     */
    public static final String NO_OUTPUT_CHEST = "No [Output] chest within 4 blocks";

    /** As {@link #NO_OUTPUT_CHEST}, for {@code [Supplies]} (13). */
    public static final String NO_SUPPLIES_CHEST = "No [Supplies] chest within 4 blocks";

    /**
     * Fewer than 60 lit tunnel blocks reachable from the shaft — the Grade 1
     * floor of 13's own table — so there is no Grade to give, the same shape as
     * {@link #workAreaTooSmall}.
     */
    public static String tunnelTooShort(int blocks, int required) {
        return "Tunnel too short: " + blocks + " lit blocks, " + required + " required";
    }
}
