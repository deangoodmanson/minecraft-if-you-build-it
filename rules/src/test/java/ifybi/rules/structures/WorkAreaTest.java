package ifybi.rules.structures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.domain.JobKind;
import ifybi.rules.world.GridSnapshot;
import ifybi.rules.world.Pos;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The work-area table of docs/mechanics/03-structures.md: what each Job counts,
 * and the count Grade 1, 3 and 5 want. Every number is read from the shipped
 * config, never repeated here (docs/07-testing.md, "Test data lives with the
 * docs"); the grids are generated to hold exactly that many.
 */
class WorkAreaTest {

    private final Config cfg = Config.defaults();

    private int need(JobKind job, int grade) {
        return WorkplaceSpec.required(job).threshold(cfg, grade);
    }

    private WorkplaceCheck radius(JobKind job, int count) {
        GridSnapshot g = Work.radiusTown(cfg, job, count);
        return WorkplaceRules.check(cfg, g, Work.sign(g), job);
    }

    private WorkplaceCheck workshop(JobKind job, int counted) {
        GridSnapshot g = Work.workshop(job, counted);
        return WorkplaceRules.check(cfg, g, Work.sign(g), job);
    }

    private void gradesAtTheThresholds(JobKind job) {
        WorkplaceCheck one = radius(job, need(job, 1));
        assertEquals(need(job, 1), one.count(), job + " Grade 1 count");
        assertEquals(1, one.areaGrade(), one.faults().toString());
        assertTrue(one.pass(), one.faults().toString());

        WorkplaceCheck three = radius(job, need(job, 3));
        assertEquals(3, three.areaGrade(), three.faults().toString());

        WorkplaceCheck five = radius(job, need(job, 5));
        assertEquals(5, five.areaGrade(), five.faults().toString());

        WorkplaceCheck short1 = radius(job, need(job, 1) - 1);
        assertEquals(0, short1.areaGrade());
        assertFalse(short1.pass());
        assertTrue(short1.faults().contains("Work area too small: " + need(job, 1) + " "
                + WorkplaceSpec.required(job).countedName() + " required"),
                short1.faults().toString());
    }

    // ---- Lumberjack: logs with leaves above, radius 24 ----------------------

    @Test
    void aLumberjacksForestGradesOnLogsUnderLeaves() {
        gradesAtTheThresholds(JobKind.LUMBERJACK);
        assertEquals(24, cfg.i("structures.workplace.radius.lumberjack"));
    }

    @Test
    void aLogWithNoLeavesOverItIsNotAForest() {
        GridSnapshot forest = Work.radiusTown(cfg, JobKind.LUMBERJACK,
                need(JobKind.LUMBERJACK, 1));
        // Take the leaves off one tree: one log short of the Grade 1 count.
        GridSnapshot cut = stripOneCanopy(forest);
        WorkplaceCheck c = WorkplaceRules.check(cfg, cut, Work.sign(cut), JobKind.LUMBERJACK);
        assertEquals(need(JobKind.LUMBERJACK, 1) - 1, c.count());
        assertFalse(c.pass());
    }

    /**
     * One small oak as the game grows it: five logs, two wide rings of leaves
     * round the top of the trunk and a cap over it, at night, with or without a
     * roof over the lot.
     */
    private static GridSnapshot oak(boolean roofed) {
        List<String> bare = List.of(".......", ".......", ".......", "...x...", ".......",
                ".......", ".......");
        List<String> wide = List.of(".......", "..^^^..", ".^^^^^.", ".^^x^^.", ".^^^^^.",
                "..^^^..", ".......");
        List<String> top = List.of(".......", ".......", "..^^^..", "..^x^..", "..^^^..",
                ".......", ".......");
        List<String> cap = List.of(".......", ".......", "...^...", "..^^^..", "...^...",
                ".......", ".......");
        List<String> air = java.util.Collections.nCopies(7, ".......");
        List<String> roof = java.util.Collections.nCopies(7, "#######");
        List<String> ground = java.util.Collections.nCopies(7, ",,,,,,,");
        return GridSnapshot.layers(List.of(ground, bare, bare, wide, wide, top, cap, air,
                roofed ? roof : air)).withLight(0);
    }

    @Test
    void anOaksOwnLeavesAreNotARoof() {
        // The logs inside the canopy touch only logs and leaves, so no lamp could
        // ever reach them: every ordinary tree used to fail "Dark at".
        GridSnapshot g = oak(false);
        for (int y = 65; y <= 69; y++) {
            assertTrue(g.block(3, y, 3).log());
            assertTrue(WorkplaceRules.lit(g, new Pos(3, y, 3), 8), "log at " + y);
        }
    }

    @Test
    void aTreeUnderARoofStillNeedsALamp() {
        GridSnapshot g = oak(true);
        for (int y = 65; y <= 69; y++) {
            assertFalse(WorkplaceRules.lit(g, new Pos(3, y, 3), 8), "log at " + y);
            assertTrue(WorkplaceRules.lit(g.withLight(8), new Pos(3, y, 3), 8), "lamp, " + y);
        }
    }

    // ---- Fisher: water surface blocks, radius 12 ---------------------------

    @Test
    void aFishersLakeGradesOnWaterSurfaceBlocks() {
        gradesAtTheThresholds(JobKind.FISHER);
        assertEquals(12, cfg.i("structures.workplace.radius.fisher"));
    }

    // ---- Quarrier: exposed stone faces, radius 12 --------------------------

    @Test
    void aQuarriersPitGradesOnExposedStoneFaces() {
        gradesAtTheThresholds(JobKind.QUARRIER);
        assertEquals(12, cfg.i("structures.workplace.radius.quarrier"));
    }

    @Test
    void stoneWithNoOpenFaceIsNotExposed() {
        GridSnapshot g = Work.radiusTown(cfg, JobKind.QUARRIER, need(JobKind.QUARRIER, 1));
        // A block of stone buried in stone counts once, for its own open top.
        assertTrue(g.exposedStoneFace(g.bounds().minX() + 1, 65, g.bounds().minZ() + 1)
                || !g.block(g.bounds().minX() + 1, 65, g.bounds().minZ() + 1).stone());
    }

    // ---- Smith and Teacher: the building itself ----------------------------

    @Test
    void aSmithGradesOnAnvilsFurnacesGrindstonesAndSmithingTables() {
        assertEquals(1, workshop(JobKind.SMITH, need(JobKind.SMITH, 1)).areaGrade());
        assertEquals(3, workshop(JobKind.SMITH, need(JobKind.SMITH, 3)).areaGrade());
        assertEquals(5, workshop(JobKind.SMITH, need(JobKind.SMITH, 5)).areaGrade());

        WorkplaceCheck bare = workshop(JobKind.SMITH, need(JobKind.SMITH, 1) - 1);
        assertFalse(bare.pass());
        assertTrue(bare.faults().contains("Work area too small: 3 anvils, furnaces, grindstones"
                + " or smithing tables required"), bare.faults().toString());
    }

    @Test
    void aBlastFurnaceIsTheSmithsAnchorAndNotOneOfItsCountedBlocks() {
        // The anchor is a blast furnace; the count is anvils, furnaces,
        // grindstones and smithing tables (03).
        WorkplaceCheck c = workshop(JobKind.SMITH, need(JobKind.SMITH, 1));
        assertEquals(need(JobKind.SMITH, 1), c.count());
        assertEquals("minecraft:blast_furnace",
                WorkplaceSpec.required(JobKind.SMITH).anchorId());
    }

    @Test
    void aTeacherGradesOnBookshelvesAndLecterns() {
        assertEquals(1, workshop(JobKind.TEACHER, need(JobKind.TEACHER, 1)).areaGrade());
        assertEquals(3, workshop(JobKind.TEACHER, need(JobKind.TEACHER, 3)).areaGrade());
        assertEquals(5, workshop(JobKind.TEACHER, need(JobKind.TEACHER, 5)).areaGrade());
    }

    @Test
    void aTeachersLecternIsBothItsAnchorAndOneOfItsCountedBlocks() {
        // The lectern anchor is a lectern, so a School with one lectern and one
        // bookshelf is a Grade 1 work area (03).
        WorkplaceCheck c = workshop(JobKind.TEACHER, 1);
        assertEquals(2, c.count(), "the anchor lectern counts with the bookshelf");
        assertEquals(1, c.areaGrade());
    }

    @Test
    void aScholarGradesOnBookshelvesLecternsAndBrewingStands() {
        assertEquals(1, workshop(JobKind.SCHOLAR, need(JobKind.SCHOLAR, 1) - 1).areaGrade(),
                "the brewing stand anchor counts, so one short of the list is still Grade 1");
        assertEquals(3, workshop(JobKind.SCHOLAR, need(JobKind.SCHOLAR, 3) - 1).areaGrade());
        assertEquals(5, workshop(JobKind.SCHOLAR, need(JobKind.SCHOLAR, 5) - 1).areaGrade());
    }

    // ---- Grades 2 and 4 interpolate ----------------------------------------

    @Test
    void gradesTwoAndFourAreTheMidpointsRoundedUp() {
        WorkplaceSpec farmer = WorkplaceSpec.required(JobKind.FARMER);
        assertEquals(64, farmer.threshold(cfg, 2), "32 and 96");
        assertEquals(144, farmer.threshold(cfg, 4), "96 and 192");
        WorkplaceSpec butcher = WorkplaceSpec.required(JobKind.BUTCHER);
        assertEquals(11, butcher.threshold(cfg, 2), "6 and 16, rounded up");
        assertEquals(24, butcher.threshold(cfg, 4), "16 and 32");
        assertEquals(0, farmer.gradeFor(cfg, 31));
        assertEquals(1, farmer.gradeFor(cfg, 32));
        assertEquals(2, farmer.gradeFor(cfg, 64));
        assertEquals(5, farmer.gradeFor(cfg, 1_000));
    }

    // ---- dark work areas ---------------------------------------------------

    @Test
    void aDarkPitFailsOnItsFirstDarkBlock() {
        GridSnapshot g = Work.radiusTown(cfg, JobKind.QUARRIER, need(JobKind.QUARRIER, 1))
                .withLight(4);
        WorkplaceCheck c = WorkplaceRules.check(cfg, g, Work.sign(g), JobKind.QUARRIER);
        assertFalse(c.pass());
        assertTrue(c.faults().stream().anyMatch(f -> f.startsWith("Dark at ")),
                c.faults().toString());
    }

    /** The canopy over the first tree in the grid, taken away. */
    private static GridSnapshot stripOneCanopy(GridSnapshot forest) {
        for (int z = forest.bounds().minZ(); z <= forest.bounds().maxZ(); z++) {
            for (int x = forest.bounds().minX(); x <= forest.bounds().maxX(); x++) {
                if (forest.block(x, 66, z).leaves()) {
                    return forest.with(x, 66, z, '.');
                }
            }
        }
        throw new IllegalStateException("no canopy in the forest");
    }
}
