package ifybi.rules.domain;

import ifybi.rules.world.Box;
import ifybi.rules.world.Column;
import java.util.BitSet;

/**
 * The set of surface columns the Border seals (docs/mechanics/02-towns-and-plots.md,
 * docs/02-domain-model.md, "Claim").
 *
 * <p>The geometry arrives from {@code ifybi.rules.claim.BorderRules}; membership
 * is a pure function of {@link #box()} and {@link #columns()}. A Claim built by a
 * scenario or the simulator carries the area and the seal state only, and its
 * {@code box} and {@code columns} are null and empty.
 *
 * @param area         columns inside the Border; never above the Tier's cap
 * @param sealed       result of the last dawn's fill
 * @param breachSince  the first unsealed dawn, or null when sealed
 * @param lastSealedOn the day the Border last closed
 * @param box          bounding box the bitset is indexed against, or null
 * @param columns      one bit per column of {@code box} inside the Claim
 * @param leak         the first open column found when not sealed, else null
 */
public record Claim(
        int area,
        boolean sealed,
        Integer breachSince,
        int lastSealedOn,
        Box box,
        BitSet columns,
        Column leak) {

    public Claim {
        columns = columns == null ? new BitSet() : (BitSet) columns.clone();
    }

    /** The abstract form: an area and a seal, with no geometry. */
    public static Claim sealed(int area, int day) {
        return new Claim(area, true, null, day, null, null, null);
    }

    /** The measured form: the Border fill's own result. */
    public static Claim of(int area, boolean sealed, Box box, BitSet columns, Column leak,
                           int day) {
        return new Claim(area, sealed, sealed ? null : day, sealed ? day : 0, box, columns,
                leak);
    }

    public Claim withArea(int newArea) {
        return new Claim(newArea, sealed, breachSince, lastSealedOn, box, columns, leak);
    }

    /** True while the Border is open; Safety takes a penalty and arrivals stop (02, 07). */
    public boolean breached() {
        return !sealed;
    }

    public Claim breach(int day) {
        return new Claim(area, false, breachSince == null ? day : breachSince, lastSealedOn,
                box, columns, leak);
    }

    public Claim seal(int day) {
        return new Claim(area, true, null, day, box, columns, null);
    }

    /** True when this column is inside the Claim; false when no geometry was measured. */
    public boolean contains(int x, int z) {
        if (box == null) {
            return false;
        }
        int i = box.columnIndex(x, z);
        return i >= 0 && columns.get(i);
    }

    public boolean contains(Column c) {
        return contains(c.x(), c.z());
    }

    /** True when the fill measured this Claim's columns, not just its area. */
    public boolean measured() {
        return box != null;
    }
}
