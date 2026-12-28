package ifybi.rules.structures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.domain.JobKind;
import ifybi.rules.world.Column;
import ifybi.rules.world.GridSnapshot;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The yard (docs/mechanics/03-structures.md, "The work area"): "a sealed area
 * outside one of the building's outdoor doors, found with the Border's barrier
 * rule at small scale, that contains no road, is under 2,048 columns, and shares
 * at least one wall with the building. The barn is part of the fence."
 */
class YardTest {

    private final Config cfg = Config.defaults();

    private WorkplaceCheck check(GridSnapshot g) {
        return WorkplaceRules.check(cfg, g, Work.sign(g), JobKind.FARMER);
    }

    @Test
    void aSealedYardWithTheBarnAsItsFencePasses() {
        WorkplaceCheck c = check(Work.farm());
        assertEquals(List.of(), c.faults());
        assertTrue(c.areaCells().contains(new Column(4, 3)), "the farmed ground is the yard");
        assertTrue(c.areaCells().contains(new Column(2, 6)),
                "the barn's back wall is part of the fence");
        assertFalse(c.areaCells().contains(new Column(5, 8)),
                "the barn's inside is not the yard's inside");
        assertTrue(c.areaColumns() < cfg.i("structures.yard.maxColumns"));
    }

    @Test
    void aGapInTheFenceNamesTheGap() {
        // One fence post taken out of the yard's west wall.
        WorkplaceCheck c = check(Work.farm().with(1, 65, 3, '.'));
        assertFalse(c.pass());
        assertTrue(c.faults().contains("Yard not sealed: opening at 1, 3"),
                c.faults().toString());
    }

    @Test
    void anOpenGateIsAGapToo() {
        WorkplaceCheck c = check(Work.farm().with(1, 65, 3, 'g'));
        assertFalse(c.pass());
        assertTrue(c.faults().stream().anyMatch(f -> f.startsWith("Yard not sealed")),
                c.faults().toString());
        // A closed gate is a barrier and seals (02, "Barrier columns").
        assertTrue(check(Work.farm().with(1, 65, 3, 'G')).pass());
    }

    @Test
    void aRoadThroughTheYardFails() {
        GridSnapshot g = Work.farm();
        for (int x = 2; x <= 9; x++) {
            g = g.with(x, 64, 3, ':').with(x, 65, 3, '.');
        }
        WorkplaceCheck c = check(g);
        assertFalse(c.pass());
        assertTrue(c.faults().contains("Road through the yard at 2, 3"), c.faults().toString());
    }

    @Test
    void aBarnOfStoneBrickIsNotARoadThroughItsOwnYard() {
        // Stone brick and cobblestone are in the road palette (03, "Road"), which
        // is what a barn and a garden wall are built of.
        assertTrue(check(Work.farm()).pass());
    }

    @Test
    void aYardDownACorridorDoesNotTouchTheBuilding() {
        // The barn's back door opens into a one-wide fenced corridor that runs to
        // a fenced field: sealed, roadless, small — and no wall of it is the barn.
        GridSnapshot g = corridorYard();
        WorkplaceCheck c = WorkplaceRules.check(cfg, g, Work.sign(g), JobKind.FARMER);
        assertFalse(c.pass());
        assertTrue(c.faults().contains("Yard does not touch the building"),
                c.faults().toString());
    }

    @Test
    void aYardOverTheColumnCapFails() {
        int cap = cfg.i("structures.yard.maxColumns");
        GridSnapshot g = Work.farm(Work.farmLayers(cap + 64, true, 64));
        WorkplaceCheck c = WorkplaceRules.check(cfg, g, Work.sign(g), JobKind.FARMER);
        assertFalse(c.pass());
        assertTrue(c.faults().stream().anyMatch(f -> f.startsWith("Yard too large: ")),
                c.faults().toString());
        assertTrue(c.faults().stream().anyMatch(f -> f.endsWith("under 2,048 allowed")),
                c.faults().toString());
    }

    @Test
    void aYardJustUnderTheCapIsFine() {
        int cap = cfg.i("structures.yard.maxColumns");
        // The sealed area is the farmed ground plus its fence and the barn, so a
        // yard of 1,500 farmed columns is comfortably under the cap.
        GridSnapshot g = Work.farm(Work.farmLayers(1500, true, 50));
        WorkplaceCheck c = WorkplaceRules.check(cfg, g, Work.sign(g), JobKind.FARMER);
        assertEquals(List.of(), c.faults());
        assertTrue(c.areaColumns() < cap, c.areaColumns() + " columns");
        assertEquals(5, c.areaGrade(), "1,500 farmed columns is well past the Grade 5 count");
    }

    @Test
    void aDoorOntoTheStreetIsNotTheYardDoor() {
        // The barn's front door has road on the other side, so the yard is found
        // through the back door and not through the street (03).
        WorkplaceCheck c = check(Work.farm());
        assertTrue(c.pass());
        assertFalse(c.areaCells().contains(new Column(6, 11)), "the street is not the yard");
    }

    @Test
    void aBuildingWithNoYardDoorHasNoYard() {
        // The back door bricked up: the only outdoor door left opens on the road.
        GridSnapshot g = Work.farm().with(6, 65, 6, '#').with(6, 66, 6, '#');
        WorkplaceCheck c = check(g);
        assertFalse(c.pass());
        assertTrue(c.faults().contains("No yard outside the building"), c.faults().toString());
    }

    // ---- a roof that overhangs the doors -----------------------------------

    /** The farm with its roof carried {@code deep} blocks out over both doorsteps. */
    private static GridSnapshot eaves(int deep) {
        GridSnapshot g = Work.farm();
        for (int x = 1; x <= 10; x++) {
            for (int d = 1; d <= deep; d++) {
                g = g.with(x, 67, 6 - d, '#');
                if (10 + d <= 12) {
                    g = g.with(x, 67, 10 + d, '#');
                }
            }
        }
        return g;
    }

    @Test
    void aBackDoorUnderTheEavesIsStillTheYardDoor() {
        // The doorstep is covered and the field past it is not: the barn's fill
        // used to walk out of the door and report "Not enclosed" in the wheat.
        for (int deep = 1; deep <= Doors.EAVE_REACH - 1; deep++) {
            WorkplaceCheck c = check(eaves(deep));
            assertEquals(List.of(), c.faults(), deep + " deep");
            assertEquals(32, c.count(), deep + " deep");
        }
    }

    @Test
    void aBarnUnderEavesWithoutItsComposterSaysOnlyThat() {
        WorkplaceCheck c = check(eaves(1).with(2, 65, 7, '.'));
        assertEquals(List.of("No composter"), c.faults());
    }

    @Test
    void aRoadThroughAYardBehindEavesStillFails() {
        // The yard's level is its ground, not the roof over the doorstep.
        GridSnapshot g = eaves(1);
        for (int x = 2; x <= 9; x++) {
            g = g.with(x, 64, 3, ':').with(x, 65, 3, '.');
        }
        assertTrue(check(g).faults().contains("Road through the yard at 2, 3"),
                check(g).faults().toString());
    }

    /** A barn, a one-wide fenced corridor out of its back door, and a field. */
    private static GridSnapshot corridorYard() {
        List<String> ground = List.of(
                ",,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,",
                ",,fffffff,,,,,",
                ",,fffffff,,,,,",
                ",,fffffff,,,,,",
                ",,fffffff,,,,,",
                ",,fffffff,,,,,",
                ",,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,",
                ",,,,,,,,,,,,,,",
                "::::::::::::::",
                ",,,,,,,,,,,,,,");
        List<String> plan = List.of(
                "..............",
                ".FFFFFFFFF....",
                ".FqqqqqqqF....",
                ".FqqqqqqqF....",
                ".FqqqqqqqF....",
                ".FqqqqqqqF....",
                ".FqqqqqqqF....",
                ".FFFFFF.FF....",
                "......F.F.....",
                "......F.F.....",
                "..#####D#####.",
                "..#@........#.",
                "..#.........#.",
                "..#####D#####.",
                ".......S......",
                "..............");
        List<String> upper = List.of(
                "..............",
                "..............",
                "..............",
                "..............",
                "..............",
                "..............",
                "..............",
                "..............",
                "..............",
                "..............",
                "..#####D#####.",
                "..#.........#.",
                "..#.........#.",
                "..#####D#####.",
                "..............",
                "..............");
        List<String> roof = List.of(
                "..............",
                "..............",
                "..............",
                "..............",
                "..............",
                "..............",
                "..............",
                "..............",
                "..............",
                "..............",
                "..###########.",
                "..###########.",
                "..###########.",
                "..###########.",
                "..............",
                "..............");
        return GridSnapshot.layers(List.of(ground, plan, upper, roof), Work.legend(JobKind.FARMER))
                .withSign('S', ifybi.rules.world.Sign.WORK, JobKind.FARMER.key(), "", "")
                .withLight(12);
    }
}
