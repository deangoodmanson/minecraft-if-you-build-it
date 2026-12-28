package ifybi.rules.structures;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.claim.BorderCheck;
import ifybi.rules.claim.BorderRules;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Tier;
import ifybi.rules.world.Column;
import ifybi.rules.world.GridSnapshot;
import ifybi.rules.world.Pos;
import ifybi.rules.world.Sign;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Property tests over random grids (docs/07-testing.md, "Property tests"): no
 * rule ever throws, and a passing House's enclosure never contains the outside.
 */
class GeometryPropertyTest {

    private final Config cfg = Config.defaults();

    /**
     * Everything the legend understands that a random grid may sensibly hold,
     * the entities and the work-area blocks of M1b included.
     */
    private static final char[] ALPHABET =
            (".. ..##XYQNMZ,OPIFWGgDdTtBbSH~!^=/+:;CUEKVL_J*" + "xfqRw" + "AankcprsS")
                    .toCharArray();

    private GridSnapshot randomGrid(long seed) {
        Random random = new Random(seed);
        int width = 5 + random.nextInt(12);
        int depth = 5 + random.nextInt(12);
        int layerCount = 1 + random.nextInt(3);
        List<List<String>> layers = new ArrayList<>();
        for (int i = 0; i < layerCount; i++) {
            List<String> rows = new ArrayList<>(depth);
            for (int z = 0; z < depth; z++) {
                StringBuilder row = new StringBuilder(width);
                for (int x = 0; x < width; x++) {
                    row.append(ALPHABET[random.nextInt(ALPHABET.length)]);
                }
                rows.add(row.toString());
            }
            layers.add(rows);
        }
        return GridSnapshot.layers(layers).withLight(random.nextInt(16));
    }

    @ParameterizedTest
    @ValueSource(longs = {1, 2, 3, 5, 8, 13, 21, 34, 55, 89, 144, 233, 377, 610, 987, 1597})
    void noRuleThrowsOnARandomGrid(long seed) {
        for (int n = 0; n < 40; n++) {
            GridSnapshot g = randomGrid(seed * 1000 + n);
            Column hall = new Column(g.bounds().minX() + g.bounds().sizeX() / 2,
                    g.bounds().minZ() + g.bounds().sizeZ() / 2);

            BorderCheck border = BorderRules.check(cfg, g, hall, Tier.HAMLET);
            assertTrue(border.area() >= 0);
            border.surveyText();
            BorderRules.shrink(cfg, g, hall, Tier.HAMLET);

            RoadReport roads = RoadRules.measure(cfg, g, hall, List.of());
            assertTrue(roads.roadBlocks() >= roads.countedBlocks());

            List<List<Pos>> doors = new ArrayList<>();
            for (Sign sign : g.signs()) {
                if (!sign.isHouse()) {
                    continue;
                }
                HouseCheck house = HouseRules.check(cfg, g, sign);
                assertTrue(house.grade() >= 0 && house.grade() <= 5);
                assertTrue(house.capacity() >= 0);
                assertTrue(house.pass() == house.faults().isEmpty());
                if (sign.door() != null) {
                    doors.add(List.of(Doors.canonical(g, sign.door())));
                }
            }
            BuildingRules.group(cfg, g, doors);
            HouseRules.group(cfg, g, g.signs());

            // Every Workplace checklist over every door in the grid: a random
            // grid never holds a barn, but no rule may throw on one either.
            for (Sign sign : g.signs()) {
                if (sign.door() == null) {
                    continue;
                }
                for (JobKind job : List.of(JobKind.FARMER, JobKind.SHEPHERD, JobKind.LUMBERJACK,
                        JobKind.FISHER, JobKind.QUARRIER, JobKind.TEACHER)) {
                    WorkplaceCheck w = WorkplaceRules.checkFromDoor(cfg, g,
                            Doors.canonical(g, sign.door()), job);
                    assertTrue(w.grade() >= 0 && w.grade() <= 5);
                    assertTrue(w.buildingGrade() >= 0 && w.buildingGrade() <= 5);
                    assertTrue(w.areaGrade() >= 0 && w.areaGrade() <= 5);
                    assertTrue(w.pass() == w.faults().isEmpty());
                    assertTrue(!w.pass()
                            || w.grade() == Math.min(w.buildingGrade(), w.areaGrade()),
                            "the Grade is the lower of the two");
                    assertTrue(w.capacity() >= 0 && w.capacity() <= 4);
                    assertTrue(w.count() == w.counted().size());
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {7, 11, 17, 23, 29, 31, 37, 41})
    void aPassingHousesEnclosureNeverContainsTheOutside(long seed) {
        for (int n = 0; n < 60; n++) {
            GridSnapshot g = randomGrid(seed * 1000 + n);
            for (Sign sign : g.signs()) {
                if (!sign.isHouse()) {
                    continue;
                }
                HouseCheck house = HouseRules.check(cfg, g, sign);
                if (!house.pass()) {
                    continue;
                }
                for (Pos p : house.enclosure()) {
                    assertTrue(g.contains(p), "enclosure left the snapshot at " + p);
                    assertFalse(g.skyVisible(p), "enclosure holds the outside at " + p);
                }
            }
        }
    }

    @Test
    void aPassingHouseAlwaysHasABedAFloorAndADoor() {
        for (int n = 0; n < 400; n++) {
            GridSnapshot g = randomGrid(4242L * n + 1);
            for (Sign sign : g.signs()) {
                if (!sign.isHouse()) {
                    continue;
                }
                HouseCheck house = HouseRules.check(cfg, g, sign);
                if (!house.pass()) {
                    continue;
                }
                assertFalse(house.beds().isEmpty());
                assertFalse(house.entryDoors().isEmpty());
                assertTrue(house.floorBlocks() >= cfg.i("structures.house.minFloorBlocks"));
                assertTrue(house.capacity() >= 0);
                assertTrue(house.reachedARoad());
            }
        }
    }

    @Test
    void aSealedClaimNeverHoldsAColumnTheFillReached() {
        for (int n = 0; n < 300; n++) {
            GridSnapshot g = randomGrid(99L * n + 5);
            Column hall = new Column(g.bounds().minX() + g.bounds().sizeX() / 2,
                    g.bounds().minZ() + g.bounds().sizeZ() / 2);
            BorderCheck b = BorderRules.check(cfg, g, hall, Tier.HAMLET);
            if (!b.sealed()) {
                assertFalse(b.contains(hall));
                continue;
            }
            assertTrue(b.contains(hall));
            // Nothing on the edge of the search box can be inside a sealed Claim
            // unless it is barrier, which the fill never entered.
            for (int x = g.bounds().minX(); x <= g.bounds().maxX(); x++) {
                if (b.contains(x, g.bounds().minZ())) {
                    assertTrue(barrier(g, x, g.bounds().minZ()),
                            "open edge column " + x + " inside a sealed Claim");
                }
            }
        }
    }

    /** What the fill never enters: a Border block, a fluid, or a column with no headroom. */
    private boolean barrier(GridSnapshot g, int x, int z) {
        int y = g.groundY(x, z);
        if (g.block(x, y, z).barrier() || g.block(x, y, z).fluid().present()) {
            return true;
        }
        return g.block(x, y + 1, z).blocksWalk() || g.block(x, y + 2, z).blocksWalk();
    }
}
