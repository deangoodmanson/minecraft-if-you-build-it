package ifybi.rules.rating;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.domain.Claim;
import ifybi.rules.rating.SectionRules.Grid;
import ifybi.rules.rating.SectionRules.Section;
import ifybi.rules.world.Box;
import ifybi.rules.world.Column;
import ifybi.rules.world.GridSnapshot;
import ifybi.rules.world.Snapshot;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The Section grid, its export boxes, and its compass words
 * (docs/06-rating-service.md, "Export"; docs/mechanics/08-reviewer-and-scoring.md,
 * "How a Visit sees the town").
 */
class SectionRulesTest {

    private final Config cfg = Config.defaults();

    /** A measured Claim whose box is exactly the given inclusive column range. */
    private static Claim claim(int minX, int minZ, int maxX, int maxZ) {
        Box box = new Box(minX, 0, minZ, maxX, 0, maxZ);
        BitSet bits = new BitSet(box.columns());
        bits.set(0, box.columns());
        return Claim.of(box.columns(), true, box, bits, null, 1);
    }

    private static Optional<Section> find(Grid grid, int gx, int gz) {
        return grid.sections().stream().filter(s -> s.gx() == gx && s.gz() == gz).findFirst();
    }

    @Test
    void gridAlignsToTheHall() {
        Column hall = new Column(300, -200);
        Snapshot snap = GridSnapshot.grid(".").at(hall.x(), 64, hall.z());
        Claim claim = claim(hall.x(), hall.z(), hall.x() + 127, hall.z() + 63);
        List<Column> structures = List.of(hall.offset(70, 5));
        List<Box> boxes = List.of(new Box(hall.x() + 70, 64, hall.z() + 5,
                hall.x() + 70, 64, hall.z() + 5));

        Grid grid = SectionRules.grid(cfg, snap, claim, hall, structures, List.of(), boxes);

        Optional<Section> landed = find(grid, 1, 0);
        assertTrue(landed.isPresent(), "a structure at hall.x+70 lands in Section gx=1");
        Box columns = landed.get().columns();
        assertEquals(hall.x() + 64, columns.minX());
        assertEquals(hall.x() + 127, columns.maxX());
        assertEquals(hall.z(), columns.minZ());
        assertEquals(hall.z() + 63, columns.maxZ());
    }

    @Test
    void emptySectionsAreSkipped() {
        Column hall = new Column(0, 0);
        int size = cfg.i("rating.sectionSize");
        Snapshot snap = GridSnapshot.grid(".");
        // Three Sections in a row: gx=-1 has a road, gx=0 has nothing, gx=1 has a structure.
        Claim claim = claim(-size, 0, 2 * size - 1, size - 1);
        List<Column> structures = List.of(new Column(size + 1, 1));
        List<Column> roads = List.of(new Column(-1, 1));

        Grid grid = SectionRules.grid(cfg, snap, claim, hall, structures, roads, List.of());

        assertEquals(2, grid.sections().size());
        assertTrue(find(grid, -1, 0).isPresent(), "the road-only Section is kept");
        assertTrue(find(grid, 1, 0).isPresent(), "the structure-only Section is kept");
        assertFalse(find(grid, 0, 0).isPresent(), "the empty Section between them is skipped");
    }

    @Test
    void sectionsAreInAscendingGzThenGxOrder() {
        Column hall = new Column(0, 0);
        int size = cfg.i("rating.sectionSize");
        Snapshot snap = GridSnapshot.grid(".");
        Claim claim = claim(-size, -size, size - 1, size - 1);
        // One structure column per Section of a 2x2 block: (gx,gz) in {-1,0} x {-1,0}.
        List<Column> structures = List.of(
                new Column(-size + 1, -size + 1), new Column(1, -size + 1),
                new Column(-size + 1, 1), new Column(1, 1));

        Grid grid = SectionRules.grid(cfg, snap, claim, hall, structures, List.of(), List.of());

        assertEquals(4, grid.sections().size());
        List<int[]> order = new ArrayList<>();
        for (Section s : grid.sections()) {
            order.add(new int[] {s.gz(), s.gx()});
        }
        List<int[]> expected = List.of(
                new int[] {-1, -1}, new int[] {-1, 0}, new int[] {0, -1}, new int[] {0, 0});
        for (int i = 0; i < expected.size(); i++) {
            assertEquals(expected.get(i)[0], order.get(i)[0], "gz at index " + i);
            assertEquals(expected.get(i)[1], order.get(i)[1], "gx at index " + i);
        }
    }

    @Test
    void aSectionsHashChangesWhenOneBlockInsideItChangesAndNoOtherSectionMoves() {
        Config small = cfg.with(java.util.Map.of("rating.sectionSize", 8));
        Column hall = new Column(0, 0);
        // 16 wide (two 8-column Sections), 8 deep (one Section), two solid layers.
        List<String> layer = solidRows(16, 8);
        GridSnapshot base = GridSnapshot.layers(List.of(layer, layer));
        GridSnapshot mutated = base.with(3, 64, 3, '#');

        Claim claim = claim(0, 0, 15, 7);
        List<Column> structures = List.of(new Column(2, 3), new Column(10, 3));
        List<Box> boxes = List.of(new Box(0, 64, 0, 15, 64, 7));

        Grid baseGrid = SectionRules.grid(small, base, claim, hall, structures, List.of(), boxes);
        Grid mutatedGrid = SectionRules.grid(small, mutated, claim, hall, structures, List.of(),
                boxes);

        assertEquals(2, baseGrid.sections().size());
        assertEquals(baseGrid.minY(), mutatedGrid.minY(), "unrelated to the mutated block");
        assertEquals(baseGrid.maxY(), mutatedGrid.maxY(), "the mutated block is below the roof");

        Section baseZero = find(baseGrid, 0, 0).orElseThrow();
        Section mutatedZero = find(mutatedGrid, 0, 0).orElseThrow();
        assertNotEquals(baseZero.hash(), mutatedZero.hash(), "the changed Section's hash moves");

        Section baseOne = find(baseGrid, 1, 0).orElseThrow();
        Section mutatedOne = find(mutatedGrid, 1, 0).orElseThrow();
        assertEquals(baseOne.hash(), mutatedOne.hash(), "the other Section's hash does not");
    }

    @Test
    void exportBoxGrowsTheSkirtHorizontallyAndKeepsTheGridsVerticalBounds() {
        Section s = new Section(0, 0, new Box(0, 10, 0, 63, 30, 63), 1L);
        Grid g = new Grid(new Column(0, 0), 64, 10, 30, List.of(s));

        Box exported = SectionRules.exportBox(s, g, 4);

        assertEquals(-4, exported.minX());
        assertEquals(-4, exported.minZ());
        assertEquals(67, exported.maxX());
        assertEquals(67, exported.maxZ());
        assertEquals(10, exported.minY());
        assertEquals(30, exported.maxY());
    }

    @Test
    void houseBoxGrowsSixHorizontallyAndFourBelowOnly() {
        Box building = new Box(100, 64, 200, 110, 70, 210);
        Box exported = SectionRules.houseBox(building);

        assertEquals(94, exported.minX());
        assertEquals(116, exported.maxX());
        assertEquals(194, exported.minZ());
        assertEquals(216, exported.maxZ());
        assertEquals(60, exported.minY(), "4 below");
        assertEquals(70, exported.maxY(), "unchanged above");
    }

    @Test
    void compassNamesAllNineNeighbours() {
        assertEquals("here", SectionRules.compass(section(0, 0)));
        assertEquals("north", SectionRules.compass(section(0, -1)));
        assertEquals("south", SectionRules.compass(section(0, 1)));
        assertEquals("east", SectionRules.compass(section(1, 0)));
        assertEquals("west", SectionRules.compass(section(-1, 0)));
        assertEquals("north-east", SectionRules.compass(section(1, -1)));
        assertEquals("north-west", SectionRules.compass(section(-1, -1)));
        assertEquals("south-east", SectionRules.compass(section(1, 1)));
        assertEquals("south-west", SectionRules.compass(section(-1, 1)));
    }

    @Test
    void gridNeverReturnsTwoSectionsWithTheSameCoordinates() {
        Random rng = new Random(20260910);
        Snapshot snap = GridSnapshot.grid(".");
        for (int trial = 0; trial < 200; trial++) {
            int size = 4 + rng.nextInt(5); // 4..8
            Config trialCfg = cfg.with(java.util.Map.of("rating.sectionSize", size));
            Column hall = new Column(rng.nextInt(21) - 10, rng.nextInt(21) - 10);
            int span = size * (2 + rng.nextInt(3));
            Claim claim = claim(hall.x() - span, hall.z() - span,
                    hall.x() + span - 1, hall.z() + span - 1);

            List<Column> structures = new ArrayList<>();
            List<Column> roads = new ArrayList<>();
            int count = rng.nextInt(30);
            for (int i = 0; i < count; i++) {
                int x = hall.x() - span + rng.nextInt(2 * span);
                int z = hall.z() - span + rng.nextInt(2 * span);
                (rng.nextBoolean() ? structures : roads).add(new Column(x, z));
            }

            Grid grid = SectionRules.grid(trialCfg, snap, claim, hall, structures, roads,
                    List.of());

            Set<List<Integer>> seen = new HashSet<>();
            for (Section s : grid.sections()) {
                assertTrue(seen.add(List.of(s.gx(), s.gz())),
                        "duplicate Section (" + s.gx() + ", " + s.gz() + ") at trial " + trial);
            }
        }
    }

    private static Section section(int gx, int gz) {
        return new Section(gx, gz, new Box(0, 0, 0, 0, 0, 0), 0L);
    }

    private static List<String> solidRows(int width, int depth) {
        List<String> rows = new ArrayList<>();
        for (int z = 0; z < depth; z++) {
            rows.add("X".repeat(width));
        }
        return rows;
    }
}
