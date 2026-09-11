package ifybi.rules.claim;

import ifybi.rules.world.Box;
import ifybi.rules.world.Column;
import java.util.BitSet;

/**
 * What the Border fill found (docs/mechanics/02-towns-and-plots.md, "Sealing").
 * The survey reports it in the same words the Inspector uses, and a Charter is
 * refused unless {@link #pass()}.
 *
 * @param sealed   the Town Hall's column is not reachable from the search box edge
 * @param leak     the first open column when not sealed, else null
 * @param box      the search box the fill ran over; the bitset is indexed against it
 * @param columns  one bit per column of {@code box}: the Claim, the sealed region
 *                 holding the Town Hall plus the Border it is sealed by
 * @param area     population count of {@code columns}
 * @param areaCap  the Tier's cap
 * @param tooLarge {@code area} is over the cap; the Charter is refused
 * @param tierName the Tier's name, for the refusal text
 */
public record BorderCheck(
        boolean sealed,
        Column leak,
        Box box,
        BitSet columns,
        int area,
        int areaCap,
        boolean tooLarge,
        String tierName) {

    public BorderCheck {
        columns = (BitSet) columns.clone();
    }

    /** The Charter may be placed: sealed and inside the Tier's cap. */
    public boolean pass() {
        return sealed && !tooLarge;
    }

    public boolean contains(int x, int z) {
        int i = box.columnIndex(x, z);
        return i >= 0 && columns.get(i);
    }

    public boolean contains(Column c) {
        return contains(c.x(), c.z());
    }

    /** "Open at 120, -35" (02, "Founding"). Empty when sealed. */
    public String openText() {
        return sealed ? "" : "Open at " + leak.text();
    }

    /** "Too large: 24,000 columns, Hamlet allows 6,400" (02, "Sealing"). Empty when it fits. */
    public String tooLargeText() {
        return tooLarge
                ? String.format("Too large: %,d columns, %s allows %,d", area, tierName, areaCap)
                : "";
    }

    /** The survey's one line: the refusal reason, or empty on a pass. */
    public String surveyText() {
        if (!sealed) {
            return openText();
        }
        return tooLarge ? tooLargeText() : "";
    }
}
