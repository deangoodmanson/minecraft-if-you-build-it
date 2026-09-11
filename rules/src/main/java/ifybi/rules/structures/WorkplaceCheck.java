package ifybi.rules.structures;

import ifybi.rules.world.Column;
import ifybi.rules.world.Pos;
import java.util.List;
import java.util.Set;

/**
 * What the Workplace checklist found (docs/mechanics/03-structures.md,
 * "Workplace"): a <b>building</b> and a <b>work area</b>, graded separately, and
 * "the Workplace Grade is the lower of the two. A Grade 5 field behind a shack is
 * a Grade 2 farm."
 *
 * @param pass          every row holds, of the building and of the work area
 * @param faults        every fault, the building's first, in the House's wording
 *                      (03, "The building")
 * @param buildingGrade 1 to 5 on a passing building, 0 on a failed one
 * @param areaGrade     1 to 5 from the count against the Job's thresholds, 0 when
 *                      the area holds less than the Grade 1 count
 * @param grade         the lower of the two; 0 on a fail
 * @param capacity      Residents it employs, by Grade: 1, 1, 2, 3, 4
 *                      ({@code structures.workplace.capacity})
 * @param anchor        the Job's workstation inside the building, or null
 * @param enclosure     the building's interior, the fill from its entry door
 * @param areaCells     the work area as columns: the yard, the radius, or the
 *                      building's own footprint
 * @param counted       what the area counted, in scan order: farmland, animals,
 *                      logs, water, stone faces, or the Job's blocks
 * @param notes         what the report says beside the Grade
 */
public record WorkplaceCheck(
        boolean pass,
        List<String> faults,
        int buildingGrade,
        int areaGrade,
        int grade,
        int capacity,
        Pos anchor,
        Set<Pos> enclosure,
        Set<Column> areaCells,
        List<Pos> counted,
        List<String> notes) {

    public WorkplaceCheck {
        faults = List.copyOf(faults);
        counted = List.copyOf(counted);
        notes = List.copyOf(notes);
    }

    /** A fail with nothing to measure: no signed door to start from. */
    public static WorkplaceCheck failed(List<String> faults) {
        return new WorkplaceCheck(false, faults, 0, 0, 0, 0, null, Set.of(), Set.of(), List.of(),
                List.of());
    }

    /** How many things the work area counted. */
    public int count() {
        return counted.size();
    }

    /** Columns in the work area: the yard's cap is on this (03). */
    public int areaColumns() {
        return areaCells.size();
    }
}
