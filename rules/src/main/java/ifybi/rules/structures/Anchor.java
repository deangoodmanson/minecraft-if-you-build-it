package ifybi.rules.structures;

import ifybi.rules.world.Block;
import ifybi.rules.world.Pos;

/**
 * What a checked building must contain: a <b>bed</b> for a House, the Job's
 * <b>workstation</b> for a Workplace. "The building passes the House checklist
 * with the bed replaced by the Job's anchor" (docs/mechanics/03-structures.md,
 * "The building"), and detection means the same thing either way — the side of
 * the entry door that holds the anchor is the Plot.
 *
 * <p>The fault wording follows the House's, with the anchor's name in place of
 * the bed's: "No bed" becomes "No composter", and "Bed on both sides of the door
 * at 4, 65, 5" becomes "Composter on both sides of the door at 4, 65, 5". 03 asks
 * for the House's wording and a farmer told "No bed" would go looking for a
 * mattress (docs/m1b/geometry-notes.md, note 1).
 *
 * @param name          how the anchor reads in a fault: "bed", "composter"
 * @param workstationId the vanilla workstation the anchor is
 *                      ({@link Block#workstation()}), or null for the bed
 */
public record Anchor(String name, String workstationId) {

    /** A House: at least one bed inside (03, the pass table). */
    public static final Anchor BED = new Anchor("bed", null);

    public Anchor {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("an Anchor needs a name");
        }
    }

    /** A Workplace: the Job's vanilla workstation inside the building (03). */
    public static Anchor workstation(String workstationId, String name) {
        return new Anchor(name, workstationId);
    }

    public boolean matches(Block b) {
        return workstationId == null ? b.bed() : b.isWorkstation(workstationId);
    }

    /** True for the House's anchor, which is also what sets capacity (03, "Capacity"). */
    public boolean isBed() {
        return workstationId == null;
    }

    /** "No bed", "No composter". */
    public String missing() {
        return "No " + name;
    }

    /** "Bed on both sides of the door at 4, 65, 5". */
    public String onBothSides(Pos door) {
        return Character.toUpperCase(name.charAt(0)) + name.substring(1)
                + " on both sides of the door at " + door.text();
    }
}
