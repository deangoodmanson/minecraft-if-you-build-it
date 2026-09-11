package ifybi.rules.structures;

/**
 * The five Grade criteria of docs/mechanics/03-structures.md, "Grade". The Grade
 * is how many of them hold, 1 to 5, with at least Grade 1 for any passing house;
 * Grade 5 also wants a second floor.
 */
public enum GradeCriterion {
    /** Floor of {@code structures.house.gradeFloorBlocks} or more. */
    FLOOR,
    /** A transparent boundary block at eye height whose far side is outdoors. */
    WINDOW,
    /** Three distinct furnishing blocks. */
    FURNISHINGS,
    /** Two rooms: interior regions joined by an interior door or a gap of at most 2. */
    ROOMS,
    /** Four exterior block types with no one type over 60%. */
    EXTERIOR
}
