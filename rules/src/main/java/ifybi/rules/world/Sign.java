package ifybi.rules.world;

import java.util.List;

/**
 * A sign the reader found inside the snapshot, with the block it hangs on and
 * the door it marks. Players mark every intent with signs
 * (docs/mechanics/02-towns-and-plots.md, "Plots and signs"), so this is the only
 * way a geometry rule learns where to start.
 *
 * @param pos        where the sign is
 * @param lines      the four lines, always four entries, never null, trimmed
 * @param attachedTo the block the sign hangs on or stands on, or null
 * @param door       the adjacent door, trapdoor, or gate this sign marks, or
 *                   null when the sign marks no door. For a {@code [House]} sign
 *                   this is the entry door (02, the signs table)
 */
public record Sign(Pos pos, List<String> lines, Pos attachedTo, Pos door) {

    public static final String HOUSE = "[House]";
    public static final String WORK = "[Work]";
    public static final String SCHOOL = "[School]";
    public static final String TREASURY = "[Treasury]";
    public static final String GRANARY = "[Granary]";
    public static final String NOTICE = "[Notice]";
    public static final String MINE = "[Mine]";
    /** On the chest the product arrives in, within 4 blocks of the {@code [Mine]} sign (13). */
    public static final String MINE_OUTPUT = "[Output]";
    /** On the chest the tunnels' torches and planks come from, phase 2 (13). */
    public static final String MINE_SUPPLIES = "[Supplies]";

    public Sign {
        if (pos == null) {
            throw new IllegalArgumentException("a Sign needs a position");
        }
        List<String> four = new java.util.ArrayList<>(4);
        for (int i = 0; i < 4; i++) {
            String s = lines != null && i < lines.size() && lines.get(i) != null ? lines.get(i) : "";
            four.add(s.trim());
        }
        lines = List.copyOf(four);
    }

    public static Sign of(Pos pos, String... lines) {
        return new Sign(pos, List.of(lines), null, null);
    }

    public String line(int i) {
        return lines.get(i);
    }

    /** The first line, which is the tag the mod validates on placement (02). */
    public String tag() {
        return lines.get(0);
    }

    public boolean is(String tag) {
        return tag.equalsIgnoreCase(lines.get(0));
    }

    public boolean isHouse() {
        return is(HOUSE);
    }

    /** A {@code [Work]} sign; its second line names the Job (02, the signs table). */
    public boolean isWork() {
        return is(WORK);
    }

    /** A {@code [School]} sign, which is {@code [Work] teacher} with the Job filled in (03). */
    public boolean isSchool() {
        return is(SCHOOL);
    }

    /**
     * A sign that marks a Plot with an entry door: {@code [House]}, {@code [Work]},
     * {@code [School]} or {@code [Mine]} (02, "Plots and signs"). Every one of
     * these doors is boundary for every fill, which is what keeps one Plot's fill
     * out of the next one (03, "Doors").
     */
    public boolean isPlot() {
        return isHouse() || isWork() || isSchool() || is(MINE);
    }

    /** The Job a {@code [Work]} sign names, its second line; empty for other signs. */
    public String jobName() {
        return isWork() ? lines.get(1) : isSchool() ? "teacher" : "";
    }

    public Sign withDoor(Pos newDoor) {
        return new Sign(pos, lines, attachedTo, newDoor);
    }

    public Sign withAttachedTo(Pos newAttachedTo) {
        return new Sign(pos, lines, newAttachedTo, door);
    }
}
