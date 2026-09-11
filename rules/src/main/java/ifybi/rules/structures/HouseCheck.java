package ifybi.rules.structures;

import ifybi.rules.world.Column;
import ifybi.rules.world.Pos;
import java.util.List;
import java.util.Set;

/**
 * What the House checklist found (docs/mechanics/03-structures.md, "House"). A
 * player who reads that section knows exactly why this record says what it says.
 *
 * @param pass       every row of the pass table holds
 * @param faults     every fault found, in the table's order, in its exact words
 * @param notes      what the report says beside the Grade, such as
 *                   "Grade 5 needs a second floor"
 * @param grade      1 to 5 on a pass, 0 on a fail
 * @param capacity   Residents the House sleeps: beds, capped at one per
 *                   {@code structures.house.floorBlocksPerBed} floor blocks
 * @param floorBlocks walkable floor blocks in the enclosure
 * @param criteria   which of the five Grade criteria hold
 * @param secondFloor two levels of floor, far enough apart, joined inside
 * @param enclosure  the interior the fill reached; on a pass it never contains
 *                   the outside
 * @param entryDoors this Plot's entry doors, lowest half, in a stable order
 * @param beds       bed blocks inside
 * @param path       the lit walkable route from a door to a road, empty when none
 * @param roadReached the road column that route ends on, or null
 */
public record HouseCheck(
        boolean pass,
        List<String> faults,
        List<String> notes,
        int grade,
        int capacity,
        int floorBlocks,
        Set<GradeCriterion> criteria,
        boolean secondFloor,
        Set<Pos> enclosure,
        List<Pos> entryDoors,
        List<Pos> beds,
        List<Pos> path,
        Column roadReached) {

    public HouseCheck {
        faults = List.copyOf(faults);
        notes = List.copyOf(notes);
        entryDoors = List.copyOf(entryDoors);
        beds = List.copyOf(beds);
        path = List.copyOf(path);
    }

    /** A fail with nothing to measure: no door to start from. */
    public static HouseCheck failed(List<String> faults) {
        return new HouseCheck(false, faults, List.of(), 0, 0, 0, Set.of(), false, Set.of(),
                List.of(), List.of(), List.of(), null);
    }

    public boolean has(GradeCriterion c) {
        return criteria.contains(c);
    }

    public boolean reachedARoad() {
        return roadReached != null;
    }
}
