package ifybi.rules.structures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.domain.JobKind;
import ifybi.rules.world.Box;
import ifybi.rules.world.GridSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * One test per row of the building checklist for a Workplace
 * (docs/mechanics/03-structures.md, "The building"): "the building passes the
 * House checklist with the bed replaced by the Job's anchor", and the faults use
 * the House wording, with the anchor's name where the bed's was.
 */
class WorkplaceRulesTest {

    private final Config cfg = Config.defaults();

    private WorkplaceCheck check(GridSnapshot g) {
        return WorkplaceRules.check(cfg, g, Work.sign(g), JobKind.FARMER);
    }

    // ---- the pass case -----------------------------------------------------

    @Test
    void theBarnAndItsYardPass() {
        WorkplaceCheck c = check(Work.farm());
        assertEquals(List.of(), c.faults());
        assertTrue(c.pass());
        assertEquals(1, c.buildingGrade());
        assertEquals(1, c.areaGrade());
        assertEquals(1, c.grade());
        assertEquals(1, c.capacity());
        assertEquals(32, c.count(), "thirty-two farmed columns behind the barn");
        assertNotNull(c.anchor());
        assertEquals("2, 65, 7", c.anchor().text());
    }

    // ---- Bed, replaced by the anchor ---------------------------------------

    @Test
    void aBarnWithoutItsComposterFailsWithTheHouseWording() {
        WorkplaceCheck c = check(Work.farm().with(2, 65, 7, '.'));
        assertFalse(c.pass());
        assertTrue(c.faults().contains("No composter"), c.faults().toString());
    }

    @Test
    void aBedIsNotAnAnchorAndTheAnchorNeedsNoBed() {
        // A bed where the composter was: the House's row is gone, the Job's stands.
        WorkplaceCheck bed = check(Work.farm().with(2, 65, 7, 'B'));
        assertFalse(bed.pass());
        assertTrue(bed.faults().contains("No composter"), bed.faults().toString());

        // The passing barn has no bed at all and does not want one.
        assertTrue(check(Work.farm()).pass());
    }

    @Test
    void aComposterOnBothSidesOfTheDoorNamesTheDoor() {
        WorkplaceCheck c = WorkplaceRules.check(cfg, bothSides(), Work.sign(bothSides()),
                JobKind.FARMER);
        assertFalse(c.pass());
        assertTrue(c.faults().contains("Composter on both sides of the door at 4, 65, 5"),
                c.faults().toString());
    }

    /**
     * Two rooms sharing one doorway, a composter in each: the House checklist's
     * "Bed on both sides of the door" in the anchor's words (03, "The
     * building"). Both sides are <b>rooms</b>, which is what the fault is about.
     */
    private GridSnapshot bothSides() {
        return GridSnapshot.layers(List.of(Grids.BARE, List.of(
                        ".........",
                        ".#######.",
                        ".#.....#.",
                        ".#@....#.",
                        ".#..S..#.",
                        ".###D###.",
                        ".#@....#.",
                        ".#.....#.",
                        ".#.....#.",
                        ".#######.")), Work.legend(JobKind.FARMER))
                .withSign('S', ifybi.rules.world.Sign.WORK, JobKind.FARMER.key(), "", "")
                .withRoof()
                .withLight(12);
    }

    /**
     * An anchor lying in the open on the far side of the door is nobody's: it is
     * not another unit, so it is not "on both sides". A town's Charter is a
     * lectern standing in the open, and without this every {@code [School]} in
     * every town was told its own lectern was on both sides of its door and was
     * then graded on the outdoors (docs/m1b/integration-notes.md, phase two).
     */
    @Test
    void anAnchorOutdoorsIsNotOnBothSidesOfTheDoor() {
        WorkplaceCheck c = check(Work.farm().with(6, 65, 12, '@'));
        assertTrue(c.pass(), c.faults().toString());
        assertNotNull(c.anchor());
    }

    @Test
    void eachJobsAnchorIsItsOwnWorkstation() {
        // A composter is not a loom, however much of a workstation it is.
        GridSnapshot g = Work.farm();
        WorkplaceCheck asShepherd = WorkplaceRules.check(cfg, g, Work.sign(g), JobKind.SHEPHERD);
        assertTrue(asShepherd.faults().contains("No loom"), asShepherd.faults().toString());
    }

    // ---- Enclosed ----------------------------------------------------------

    @Test
    void aHoleInTheBarnWallIsNotEnclosed() {
        WorkplaceCheck c = check(Work.farm().with(1, 65, 8, '.'));
        assertFalse(c.pass());
        assertTrue(c.faults().contains("Not enclosed: opening at 0, 65, 8"), c.faults().toString());
    }

    @Test
    void aRoofOfLeavesLetsTheFloorSeeTheSky() {
        WorkplaceCheck c = check(Work.farm().with(5, 67, 8, '^'));
        assertFalse(c.pass());
        assertTrue(c.faults().contains("Sky visible at 5, 65, 8"), c.faults().toString());
    }

    // ---- Door --------------------------------------------------------------

    @Test
    void aBarnWithNoDoorHasNoSignedDoor() {
        WorkplaceCheck c = check(Work.farm().withoutDoor());
        assertFalse(c.pass());
        assertEquals(List.of("No signed door"), c.faults());
    }

    // ---- Reachable ---------------------------------------------------------

    @Test
    void aBarnWithNoRoadNearbyIsNotReachable() {
        WorkplaceCheck c = check(Work.farm(Work.farmLayers(32, false)));
        assertFalse(c.pass());
        assertTrue(c.faults().contains("No road within 32 blocks of the door"),
                c.faults().toString());
    }

    @Test
    void aDarkRouteToTheRoadIsADarkHallway() {
        GridSnapshot g = Work.farm().withLight(4, new Box(0, 65, 11, 17, 66, 11));
        WorkplaceCheck c = check(g);
        assertFalse(c.pass());
        assertTrue(c.faults().stream().anyMatch(f -> f.startsWith("Dark hallway at")),
                c.faults().toString());
    }

    // ---- Floor, headroom, light --------------------------------------------

    @Test
    void aBarnUnderTwelveFloorBlocksIsTooSmall() {
        // A wall across the barn leaves the signed door with a one-row room.
        GridSnapshot g = Work.farm();
        for (int x = 2; x <= 9; x++) {
            g = g.with(x, 65, 8, '#').with(x, 66, 8, '#');
        }
        WorkplaceCheck c = check(g);
        assertFalse(c.pass());
        assertTrue(c.faults().contains("Too small: 12 floor blocks required"),
                c.faults().toString());
    }

    @Test
    void aCeilingOneBlockOverTheFloorIsTooLow() {
        WorkplaceCheck c = check(Work.farm().with(5, 66, 8, '#'));
        assertFalse(c.pass());
        assertTrue(c.faults().contains("Headroom under 2 at 5, 65, 8"), c.faults().toString());
    }

    @Test
    void aDarkFloorBlockInTheBarnIsNamed() {
        GridSnapshot g = Work.farm().withLight(4, new Box(4, 65, 7, 6, 66, 9));
        WorkplaceCheck c = check(g);
        assertFalse(c.pass());
        assertTrue(c.faults().contains("Dark at 4, 65, 7"), c.faults().toString());
    }

    // ---- the Grade is the lower of the two ---------------------------------

    @Test
    void theGradeIsTheLowerOfTheBuildingAndTheWorkArea() {
        // A Grade 5 field behind a shack is a Grade 2 farm (03).
        int five = WorkplaceSpec.required(JobKind.FARMER).threshold(cfg, 5);
        GridSnapshot g = furnished(glazed(Work.farm(Work.farmLayers(five))), five);
        WorkplaceCheck c = WorkplaceRules.check(cfg, g, Work.sign(g), JobKind.FARMER);
        assertEquals(List.of(), c.faults());
        assertEquals(five, c.count());
        assertEquals(5, c.areaGrade(), "the field is Grade 5");
        assertEquals(2, c.buildingGrade(), "the barn earns one criterion");
        assertEquals(2, c.grade());
        assertEquals(1, c.capacity(), "Grade 2 employs one");
        assertEquals(List.of("Grade 2 is the lower of the building's 2 and the work area's 5"),
                c.notes());
    }

    // ---- the per-Job furnishing list ---------------------------------------

    @Test
    void threeOfTheJobsFurnishingsEarnTheCriterionAndThreeOthersDoNot() {
        // The barn with a window earns one criterion, so the second is the
        // furnishing one and the Grade says which lists count.
        GridSnapshot bare = glazed(Work.farm());
        assertEquals(1, WorkplaceRules.check(cfg, bare, Work.sign(bare), JobKind.FARMER)
                .buildingGrade());

        // Hay bale, barrel and chest are the Farmer's first three (03).
        GridSnapshot farmers = bare
                .with(4, 65, 7, '1').with(5, 65, 7, '2').with(6, 65, 7, '3');
        WorkplaceCheck c = WorkplaceRules.check(cfg, farmers, Work.sign(farmers), JobKind.FARMER);
        assertEquals(List.of(), c.faults());

        // A crafting table, a bookshelf and a banner are furnishings, and none of
        // them is on the Farmer's list.
        GridSnapshot others = bare
                .with(4, 65, 7, 'C').with(5, 65, 7, 'K').with(6, 65, 7, 'U');
        WorkplaceCheck none = WorkplaceRules.check(cfg, others, Work.sign(others), JobKind.FARMER);
        assertEquals(List.of(), none.faults());
        // The same three cells, the same partitioning, the same window: the one
        // Grade between them is the furnishing criterion, and it counts the Job's
        // list and nothing else.
        assertEquals(none.buildingGrade() + 1, c.buildingGrade(),
                "the Farmer's own furnishings earn a Grade the others do not");
    }

    @Test
    void anItemFrameIsOneOfTheFishersFurnishings() {
        // 03 lists "item frame" for the Fisher; a painting and an item frame are
        // one furnishing kind, and both are entities (EntitySpot). '@' is the
        // Fisher's anchor, a barrel; '2' a chest; '5' an item frame.
        List<String> ground = List.of(
                ",,,,,,,,,,,,",
                ",,,,,,,,,,,,",
                ",,,,,,,,,,,,",
                ",,,,,,,,,,,,",
                ",,,,,,,,,,,,",
                "::::::::::::",
                ",,,,,,,,,,,,");
        List<String> plan = List.of(
                "............",
                ".########...",
                ".#@.....#...",
                ".#...5..#...",
                ".#2.....#...",
                ".###D####...",
                "....S.......",
                "............");
        GridSnapshot g = Work.town(JobKind.FISHER, ground, plan).with(1, 66, 3, 'O');
        WorkplaceCheck c = WorkplaceRules.check(cfg, g, Work.sign(g), JobKind.FISHER);
        assertEquals(2, c.buildingGrade(),
                "barrel, chest and item frame are three of the Fisher's kinds: " + c.faults());
        assertFalse(c.pass(), "a boathouse with no water is no Fisher's workplace");
        assertTrue(c.faults().contains("Work area too small: 40 water surface blocks required"),
                c.faults().toString());
    }

    // ---- dark counted blocks -----------------------------------------------

    @Test
    void darkFarmlandUnderCoverFailsWithTheDarkFault() {
        // "Pens and tunnels that are dark fail" (03), and both are under cover:
        // the first three rows of this yard are roofed and unlit.
        GridSnapshot g = roofed(Work.farm(), 2, 4).withLight(4, new Box(2, 63, 2, 9, 66, 5));
        WorkplaceCheck c = check(g);
        assertFalse(c.pass());
        assertTrue(c.faults().contains("Dark at 2, 64, 2"), c.faults().toString());
        assertEquals(1, c.faults().stream().filter(f -> f.startsWith("Dark at")).count(),
                "one dark fault, not one per farmed column");
    }

    @Test
    void anOpenFieldAtNightNeedsNoLamp() {
        // Snapshot#blockLight is night light and the sun is not in it, so a field
        // open to the sky reads 0 and is not dark: it is the scene the GameTests
        // build and the one 03's "a barn with a fenced field is a farm" describes
        // (docs/m1b/integration-notes.md).
        WorkplaceCheck c = check(Work.farm().withLight(0, new Box(2, 63, 2, 9, 66, 5)));
        assertTrue(c.pass(), c.faults().toString());
        assertEquals(1, c.areaGrade());
        assertEquals(0, c.faults().stream().filter(f -> f.startsWith("Dark at")).count());
    }

    @Test
    void aLitWorkplaceIsLitAtEightExactly() {
        // The barn's own floor is the House Light row, indoors, where the sun
        // never reaches: eight passes and seven fails whatever the yard does.
        assertTrue(check(Work.farm().withLight(8)).pass());
        assertFalse(check(Work.farm().withLight(7)).pass());
    }

    /** A roof over the yard rows {@code fromZ} to {@code toZ}: a covered pen. */
    /**
     * A roof two blocks above the ground (surface 64, air at 65 and 66, roof at
     * 67): low enough to keep the sun out, high enough that a walker or a sheep
     * still fits under it. One block lower would be a crawl space no player
     * can stand in, which the Border fill treats as a wall (02, "Barrier
     * columns": two blocks of headroom).
     */
    static GridSnapshot roofed(GridSnapshot g, int fromZ, int toZ) {
        GridSnapshot out = g;
        for (int z = fromZ; z <= toZ; z++) {
            for (int x = 2; x <= 9; x++) {
                out = out.with(x, 67, z, '#');
            }
        }
        return out;
    }

    // ---- Shared space, with a House next door ------------------------------

    /** A school and a house off one hallway, each with its own signed door. */
    private static final List<String> HALL_GROUND = List.of(
            ",,,,,,,,,,,,,",
            ",,,,,,,,,,,,,",
            ",,,,,,,,,,,,,",
            ",,,,,,,,,,,,,",
            ",,,,,,,,,,,,,",
            ",,,,,,,,,,,,,",
            ",,,,,,,,,,,,,",
            ",,,,,,,,,,,,,",
            ",,,,,,,,,,,,,",
            ":::::::::::::");

    private static final List<String> HALL = List.of(
            ".............",
            ".###########.",
            ".#@...#B...#.",
            ".#1...#....#.",
            ".#....#....#.",
            ".#....#....#.",
            ".##D###D####.",
            ".#.S...%...#.",
            ".#####D#####.",
            ".............");

    private GridSnapshot hall() {
        return Work.town(JobKind.TEACHER, HALL_GROUND, HALL);
    }

    @Test
    void aSchoolAndAHouseOffOneHallwayAreEachTheirOwnPlot() {
        GridSnapshot g = hall();
        WorkplaceCheck school = WorkplaceRules.check(cfg, g, Work.sign(g), JobKind.TEACHER);
        assertEquals(List.of(), school.faults());
        assertEquals(2, school.count(), "the lectern and one bookshelf");
        assertEquals(1, school.areaGrade());

        // The House next door passes too: the [Work] sign's door is boundary for
        // its fill, exactly as another House's would be (03, "Doors").
        ifybi.rules.world.Sign houseSign = g.signs().stream()
                .filter(ifybi.rules.world.Sign::isHouse).findFirst().orElseThrow();
        HouseCheck house = HouseRules.check(cfg, g, houseSign);
        assertEquals(List.of(), house.faults());
        assertFalse(house.enclosure().contains(new ifybi.rules.world.Pos(2, 65, 2)),
                "the House's fill never reaches the school's lectern");
    }

    @Test
    void anUnsignedSecondDoorOntoTheHallwayIsSharedSpace() {
        GridSnapshot g = hall().with(5, 65, 6, 'D').with(5, 66, 6, 'D');
        WorkplaceCheck c = WorkplaceRules.check(cfg, g, Work.sign(g), JobKind.TEACHER);
        assertFalse(c.pass());
        assertTrue(c.faults().contains(
                        "Opens onto shared space at 7, 65, 6; sign every door of the unit"),
                c.faults().toString());
    }

    // ---- capacity ----------------------------------------------------------

    @Test
    void capacityByGradeIsOneOneTwoThreeFour() {
        assertEquals(0, WorkplaceRules.capacity(cfg, 0));
        assertEquals(1, WorkplaceRules.capacity(cfg, 1));
        assertEquals(1, WorkplaceRules.capacity(cfg, 2));
        assertEquals(2, WorkplaceRules.capacity(cfg, 3));
        assertEquals(3, WorkplaceRules.capacity(cfg, 4));
        assertEquals(4, WorkplaceRules.capacity(cfg, 5));
    }

    @Test
    void aSchoolsPlacesAreItsTeachersTimesTheClassSize() {
        // "A Grade 3 School with two Teachers schools ten children" (03).
        assertEquals(10, WorkplaceRules.schoolPlaces(cfg, 2));
        assertEquals(0, WorkplaceRules.schoolPlaces(cfg, 0));
    }

    // ---- grids -------------------------------------------------------------

    /** A window in the barn's side wall: one Grade criterion, so others show. */
    private static GridSnapshot glazed(GridSnapshot g) {
        return g.with(1, 66, 8, 'O');
    }

    /** Three of the Farmer's furnishings in the barn of a farm of {@code farmed} columns. */
    private static GridSnapshot furnished(GridSnapshot g, int farmed) {
        int z = Work.anchorRow(farmed);
        return g.with(4, 65, z, '1').with(5, 65, z, '2').with(6, 65, z, '3');
    }
}
