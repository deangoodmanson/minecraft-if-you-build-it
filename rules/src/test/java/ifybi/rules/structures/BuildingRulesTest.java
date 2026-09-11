package ifybi.rules.structures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.domain.Tier;
import ifybi.rules.structures.BuildingRules.Buildings;
import ifybi.rules.structures.BuildingRules.CapCheck;
import ifybi.rules.world.GridSnapshot;
import ifybi.rules.world.Pos;
import ifybi.rules.world.Sign;
import ifybi.rules.world.Snapshot;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Buildings (docs/mechanics/03-structures.md, "Buildings"): every unit off one
 * hallway is one building; two row houses with street doors are two buildings.
 */
class BuildingRulesTest {

    private final Config cfg = Config.defaults();

    private static List<List<Pos>> doorsOf(Snapshot snap) {
        List<List<Pos>> out = new ArrayList<>();
        for (Sign s : snap.signs()) {
            if (s.isHouse() && s.door() != null) {
                out.add(List.of(Doors.canonical(snap, s.door())));
            }
        }
        return out;
    }

    @Test
    void twoStreetHousesAreTwoBuildings() {
        GridSnapshot g = Grids.town(
                List.of(",,,,,,,,,,,,,,,", ",,,,,,,,,,,,,,,", ",,,,,,,,,,,,,,,",
                        ",,,,,,,,,,,,,,,", ",,,,,,,,,,,,,,,", ",,,,,,,,,,,,,,,",
                        ",,,,,,,,,,,,,,,", ":::::::::::::::"),
                List.of(
                        "...............",
                        ".#####..#####..",
                        ".#B..#..#B..#..",
                        ".#...#..#...#..",
                        ".#...#..#...#..",
                        ".##D##..##D##..",
                        "...S......S....",
                        "..............."));
        BuildingRules.Buildings b = BuildingRules.group(cfg, g, doorsOf(g));
        assertEquals(2, b.count());
        assertFalse(b.same(0, 1));
    }

    @Test
    void everyUnitOffOneHallwayIsOneBuilding() {
        GridSnapshot g = Grids.town(
                List.of("..................".replace('.', ','),
                        "..................".replace('.', ','),
                        "..................".replace('.', ','),
                        "..................".replace('.', ','),
                        "..................".replace('.', ','),
                        "..................".replace('.', ','),
                        "..................".replace('.', ','),
                        "..................".replace('.', ','),
                        "..................".replace('.', ','),
                        "..................".replace('.', ','),
                        "..................".replace('.', ','),
                        "..................".replace('.', ':')),
                List.of(
                        "..................",
                        ".################.",
                        ".#B...#B...#B...#.",
                        ".#....#....#....#.",
                        ".#....#....#....#.",
                        ".#....#....#....#.",
                        ".#....#....#....#.",
                        ".##D###D#####D###.",
                        ".#.S...S.....S..#.",
                        ".#######D########.",
                        "..................",
                        ".................."));
        BuildingRules.Buildings b = BuildingRules.group(cfg, g, doorsOf(g));
        assertEquals(3, b.building().length);
        assertEquals(1, b.count());
        assertTrue(b.same(0, 2));
    }

    @Test
    void aHouseWithTwoSignedDoorsIsOneBuilding() {
        GridSnapshot g = Grids.town(Grids.HOUSE);
        BuildingRules.Buildings b = BuildingRules.group(cfg, g, doorsOf(g));
        assertEquals(1, b.count());
    }

    // ---- the per-Tier Building cap (09, the ladder table) -------------------

    @Test
    void theSeventhBuildingAtHamletIsRefused() {
        Config sixCap = cfg.with("tiers.hamlet.buildingCap", 6);
        Buildings six = new Buildings(new int[] {0, 1, 2, 3, 4, 5}, 6);
        CapCheck check = BuildingRules.capCheck(sixCap, Tier.HAMLET, six, false);
        assertFalse(check.allowed());
        assertEquals(7, check.count());
        assertEquals(6, check.cap());
    }

    @Test
    void aSignJoiningAnExistingBuildingDoesNotCount() {
        Config sixCap = cfg.with("tiers.hamlet.buildingCap", 6);
        Buildings six = new Buildings(new int[] {0, 1, 2, 3, 4, 5}, 6);
        CapCheck check = BuildingRules.capCheck(sixCap, Tier.HAMLET, six, true);
        assertTrue(check.allowed());
        assertEquals(6, check.count(), "the sign joins an existing building, not a new one");
    }
}
