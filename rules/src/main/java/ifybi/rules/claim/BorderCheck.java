package ifybi.rules.claim;

import ifybi.rules.world.Box;
import ifybi.rules.world.Column;
import java.util.BitSet;
import java.util.List;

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
 * @param route    when open, the walker's route from the search box edge to the
 *                 Town Hall, edge first; empty when sealed
 * @param walked   one bit per column of {@code box}: the ground a walker reaches
 *                 from the Town Hall, the part of the Claim a player stands on;
 *                 empty when open
 * @param ground   the standable surface y of every column of {@code box}, as the
 *                 fill walked it ({@link ifybi.rules.world.Snapshot#groundY}), or
 *                 empty for a check built by hand
 * @param openGate when open, whether the leak's own column is a gate or door —
 *                 open or closed, a passage like any other until a flag stands
 *                 beside it (02, "Flags")
 * @param flags    one bit per column of {@code box}: the flag lines, the columns
 *                 a town's banners close (02, "Flags"); empty when none
 */
public record BorderCheck(
        boolean sealed,
        Column leak,
        Box box,
        BitSet columns,
        int area,
        int areaCap,
        boolean tooLarge,
        String tierName,
        List<Column> route,
        BitSet walked,
        int[] ground,
        boolean openGate,
        BitSet flags) {

    public BorderCheck {
        columns = (BitSet) columns.clone();
        route = route == null ? List.of() : List.copyOf(route);
        walked = walked == null ? new BitSet() : (BitSet) walked.clone();
        ground = ground == null ? new int[0] : ground.clone();
        flags = flags == null ? new BitSet() : (BitSet) flags.clone();
    }

    /** The shape before {@code flags}. */
    public BorderCheck(boolean sealed, Column leak, Box box, BitSet columns, int area,
                       int areaCap, boolean tooLarge, String tierName, List<Column> route,
                       BitSet walked, int[] ground, boolean openGate) {
        this(sealed, leak, box, columns, area, areaCap, tooLarge, tierName, route, walked,
                ground, openGate, null);
    }

    /** True where a flag line closes the column. */
    public boolean flagged(int x, int z) {
        int i = box.columnIndex(x, z);
        return i >= 0 && flags.get(i);
    }

    /** The pre-route shape, for callers that build a check by hand. */
    public BorderCheck(boolean sealed, Column leak, Box box, BitSet columns, int area,
                       int areaCap, boolean tooLarge, String tierName) {
        this(sealed, leak, box, columns, area, areaCap, tooLarge, tierName, List.of(), null,
                null, false);
    }

    /** The shape before {@code openGate}. */
    public BorderCheck(boolean sealed, Column leak, Box box, BitSet columns, int area,
                       int areaCap, boolean tooLarge, String tierName, List<Column> route,
                       BitSet walked, int[] ground) {
        this(sealed, leak, box, columns, area, areaCap, tooLarge, tierName, route, walked,
                ground, false);
    }

    /** True where a player can stand and walk, reached from the Town Hall. */
    public boolean walkable(int x, int z) {
        int i = box.columnIndex(x, z);
        return i >= 0 && walked.get(i);
    }

    /** The surface the fill walked at this column, or {@code NO_SURFACE} when unknown. */
    public int groundY(int x, int z) {
        int i = box.columnIndex(x, z);
        return i >= 0 && i < ground.length ? ground[i] : ifybi.rules.world.Snapshot.NO_SURFACE;
    }

    /**
     * Open with no Border on the walker's route at all: the fill reached the Hall
     * without passing a single barrier, so there is no gap to name, only a side.
     * The leak is the Hall's own column in that case.
     */
    public boolean noBorder() {
        return !sealed && leak != null && !route.isEmpty()
                && leak.equals(route.get(route.size() - 1));
    }

    /** Where the walker came from, as a compass word from the Hall: "north-east". */
    public String openFrom() {
        if (route.isEmpty()) {
            return "";
        }
        Column edge = route.get(0);
        Column hall = route.get(route.size() - 1);
        int dx = edge.x() - hall.x();
        int dz = edge.z() - hall.z();
        String ns = dz < 0 ? "north" : dz > 0 ? "south" : "";
        String ew = dx > 0 ? "east" : dx < 0 ? "west" : "";
        // Only name the minor axis when it is at least half the major one.
        if (Math.abs(dx) * 2 < Math.abs(dz)) {
            ew = "";
        } else if (Math.abs(dz) * 2 < Math.abs(dx)) {
            ns = "";
        }
        if (ns.isEmpty()) {
            return ew;
        }
        return ew.isEmpty() ? ns : ns + "-" + ew;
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

    /**
     * "Open at 120, -35" for a gap in the Border, "Open at 120, -35: the
     * gateway needs a flag" when the gap is a gate or door, open or closed
     * (02, "Flags"), or, when the walker passed no Border at all, "Open from
     * the north-east: nothing stops a walker between 80, -70 and the Town
     * Hall" (02, "Founding"). Empty when sealed.
     */
    public String openText() {
        if (sealed) {
            return "";
        }
        if (noBorder()) {
            return "Open from the " + openFrom() + ": nothing stops a walker between "
                    + route.get(0).text() + " and the Town Hall";
        }
        if (openGate) {
            return "Open at " + leak.text() + ": the gateway needs a flag";
        }
        return "Open at " + leak.text();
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
