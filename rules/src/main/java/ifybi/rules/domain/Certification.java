package ifybi.rules.domain;

import java.util.List;

/**
 * The Inspector's stamp (docs/mechanics/04-inspector.md, docs/02-domain-model.md).
 * Deterministic: Grade, capacity, and the base range the player prices inside.
 *
 * @param grade         1 to 5
 * @param capacity      beds for a House, staff for a Workplace or a mine
 * @param buildingGrade Workplaces and mines: the building's own Grade, or null
 * @param areaGrade     Workplaces and mines: the work area's Grade, or null.
 *                      {@code grade} is the lower of the two
 *                      (docs/mechanics/03-structures.md, "Grade and capacity")
 * @param rentRange     Houses; the base range before the Agent scales its maximum
 * @param wageRange     mines and Schools
 * @param faults        from the last check; empty on pass
 * @param checkedOn     the day of the last check
 */
public record Certification(
        int grade,
        int capacity,
        Integer buildingGrade,
        Integer areaGrade,
        Range rentRange,
        Range wageRange,
        List<String> faults,
        int checkedOn) {

    public Certification {
        if (grade < 1 || grade > 5) {
            throw new IllegalArgumentException("grade out of 1..5: " + grade);
        }
        faults = List.copyOf(faults);
    }

    /** A stamp with no building and area Grades: a House, or a scenario's Workplace. */
    public Certification(int grade, int capacity, Range rentRange, Range wageRange,
                         List<String> faults, int checkedOn) {
        this(grade, capacity, null, null, rentRange, wageRange, faults, checkedOn);
    }

    public static Certification house(int grade, int capacity, Range rentRange, int day) {
        return new Certification(grade, capacity, rentRange, null, List.of(), day);
    }

    public static Certification workplace(int grade, int capacity, int day) {
        return new Certification(grade, capacity, null, null, null, null, List.of(), day);
    }

    /**
     * The Workplace stamp the Inspector gives: both Grades, and {@code grade} the
     * lower of them (03, "Grade and capacity").
     */
    public static Certification workplace(int buildingGrade, int areaGrade, int capacity,
                                          int day) {
        return new Certification(Math.min(buildingGrade, areaGrade), capacity, buildingGrade,
                areaGrade, null, null, List.of(), day);
    }

    public static Certification wageEarner(int grade, int capacity, Range wageRange, int day) {
        return new Certification(grade, capacity, null, wageRange, List.of(), day);
    }

    public Certification withGrade(int newGrade, Range newRentRange, Range newWageRange, int day) {
        return new Certification(newGrade, capacity, buildingGrade, areaGrade, newRentRange,
                newWageRange, faults, day);
    }

    public Certification withCapacity(int newCapacity) {
        return new Certification(grade, newCapacity, buildingGrade, areaGrade, rentRange,
                wageRange, faults, checkedOn);
    }

    /** True for a Workplace or a mine, whose Grade is the lower of two. */
    public boolean graded() {
        return buildingGrade != null && areaGrade != null;
    }

    /** The faults from a failed spot check, kept while the Grade stands under notice (04). */
    public Certification withFaults(List<String> newFaults) {
        return new Certification(grade, capacity, buildingGrade, areaGrade, rentRange, wageRange,
                newFaults, checkedOn);
    }

    public Certification withCheckedOn(int day) {
        return new Certification(grade, capacity, buildingGrade, areaGrade, rentRange, wageRange,
                faults, day);
    }
}
