package ifybi.rules.mines;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.domain.Claim;
import ifybi.rules.domain.OreMine;
import ifybi.rules.domain.Product;
import ifybi.rules.domain.Tier;
import ifybi.rules.economy.Economy;
import ifybi.rules.mines.FieldRules.SweepResult;
import ifybi.rules.world.Box;
import ifybi.rules.world.Column;
import ifybi.rules.world.GridFieldReader;
import ifybi.rules.world.Pos;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The real-block sweep (docs/mechanics/13-mines.md, "The field"), read off a
 * {@link GridFieldReader} rather than the statistical model {@link MineRules}
 * runs for the simulator.
 */
class FieldRulesTest {

    private final Config cfg = Config.defaults();
    private static final int DEPTH_LINE = 64;
    // depthLine +/- 8: originY 56 through 72, 17 layers, matches bandLevels.
    private static final int ORIGIN_Y = DEPTH_LINE - 8;
    private static final int LAYERS = 17;

    private static String rockRow(int width) {
        return ",".repeat(width);
    }

    private static List<String> rockLayer(int width, int depth) {
        List<String> rows = new ArrayList<>();
        for (int z = 0; z < depth; z++) {
            rows.add(rockRow(width));
        }
        return rows;
    }

    /** {@code layers} identical rock layers, {@code width} x {@code depth} each. */
    private static GridFieldReader field(int width, int depth) {
        List<List<String>> layers = Collections.nCopies(LAYERS, rockLayer(width, depth));
        return GridFieldReader.layers(0, ORIGIN_Y, 0, GridFieldReader.FIELD_LEGEND, layers);
    }

    /** A Claim whose box is exactly {@code width} x {@code depth} columns, every one inside it. */
    private static Claim claim(int width, int depth) {
        Box box = new Box(0, 0, 0, width - 1, 0, depth - 1);
        BitSet bits = new BitSet(box.columns());
        bits.set(0, box.columns());
        return Claim.of(box.columns(), true, box, bits, null, 1);
    }

    /** A mine with a dig budget of exactly {@code budget} rock blocks a day (grade 2, one worker). */
    private OreMine mine(double density) {
        return OreMine.of(10, DEPTH_LINE, density, 1, 1);
    }

    private Config budgetOf(long budget) {
        // digRate(tier, grade) = mines.digRate.village x (base + perGrade x grade);
        // at grade 2 the factor is exactly 1.0 (0.8 + 0.1 x 2), so one worker's
        // budget is exactly mines.digRate.village.
        return cfg.with("mines.digRate.village", budget);
    }

    @Test
    void theSweepTakesNearestColumnsFirst() {
        // Three columns in a row, shaft at the nearest one; a budget of exactly
        // one column's rock (17) processes only that column.
        GridFieldReader reader = field(3, 1);
        Claim claim = claim(3, 1);
        Column shaft = new Column(0, 0);
        Config c = budgetOf(17);
        SweepResult r = FieldRules.sweep(c, reader, claim, shaft, mine(0.01), Product.IRON,
                Tier.VILLAGE, 2, 1, Set.of(), 1);
        assertEquals(17, r.rockSwept());
        assertEquals(1, r.columnsSwept().size());
        assertEquals(new Column(0, 0).key(), r.columnsSwept().get(0));
        assertFalse(r.exhausted());
    }

    @Test
    void airAndWaterCostNoDig() {
        // Roughly half the band is air/water, the rest rock.
        List<List<String>> layers = new ArrayList<>();
        for (int i = 0; i < LAYERS; i++) {
            layers.add(List.of(i % 2 == 0 ? "," : (i % 4 == 1 ? "." : "~")));
        }
        GridFieldReader mixed = GridFieldReader.layers(0, ORIGIN_Y, 0,
                GridFieldReader.FIELD_LEGEND, layers);
        Claim claim = claim(1, 1);
        Column shaft = new Column(0, 0);
        Config c = budgetOf(1000);
        SweepResult r = FieldRules.sweep(c, mixed, claim, shaft, mine(0.01), Product.IRON,
                Tier.VILLAGE, 2, 1, Set.of(), 1);
        long expectedRock = layers.stream().filter(row -> row.get(0).equals(",")).count();
        assertEquals(expectedRock, r.rockSwept());
        assertEquals(1, r.columnsSwept().size());
        assertTrue(r.exhausted());
    }

    @Test
    void foundProductIsDeliveredAndSwapped() {
        List<List<String>> layers = new ArrayList<>();
        for (int i = 0; i < LAYERS; i++) {
            // Two iron ore blocks, the rest plain rock.
            layers.add(List.of(i == 3 || i == 9 ? "i" : ","));
        }
        GridFieldReader reader = GridFieldReader.layers(0, ORIGIN_Y, 0,
                GridFieldReader.FIELD_LEGEND, layers);
        Claim claim = claim(1, 1);
        Column shaft = new Column(0, 0);
        Config c = budgetOf(1000);
        SweepResult r = FieldRules.sweep(c, reader, claim, shaft, mine(0.01), Product.IRON,
                Tier.VILLAGE, 2, 1, Set.of(), 1);
        assertEquals(17, r.rockSwept());
        double perBlock = Product.IRON.itemsPerBlock(c) * Product.IRON.recovery(c)
                * Economy.outputBoost(c, Product.IRON) * c.d("mines.outputMultiplier");
        double raw = 2 * perBlock;
        assertEquals((long) Math.floor(raw), r.itemsDelivered());
        assertEquals(raw - Math.floor(raw), r.mine().carry(), 1e-9);
        assertEquals(2, r.swaps().size());
        assertTrue(r.swaps().contains(new Pos(0, ORIGIN_Y + 3, 0)));
        assertTrue(r.swaps().contains(new Pos(0, ORIGIN_Y + 9, 0)));
    }

    @Test
    void aStoneProductIsRecoveredAtItsShareAndNotSwapped() {
        // The whole column is plain rock, which IS the stone product itself.
        GridFieldReader reader = field(1, 1);
        Claim claim = claim(1, 1);
        Column shaft = new Column(0, 0);
        Config c = budgetOf(1000);
        SweepResult r = FieldRules.sweep(c, reader, claim, shaft, mine(0.01), Product.STONE,
                Tier.VILLAGE, 2, 1, Set.of(), 1);
        assertEquals(17, r.rockSwept());
        double perBlock = Product.STONE.itemsPerBlock(c) * Product.STONE.recovery(c)
                * Economy.outputBoost(c, Product.STONE) * c.d("mines.outputMultiplier");
        double raw = 17 * perBlock;
        assertEquals((long) Math.floor(raw), r.itemsDelivered());
        assertTrue(r.swaps().isEmpty(), "a stone product is never swapped");
    }

    @Test
    void theBudgetStopsMidColumnAndTheColumnCountsAsSwept() {
        // Three columns; a budget under one column's rock (17) stops mid-column,
        // but that column still counts as started/swept, and two more columns
        // remain untouched, so the field is not exhausted.
        GridFieldReader reader = field(3, 1);
        Claim claim = claim(3, 1);
        Column shaft = new Column(0, 0);
        Config c = budgetOf(5);
        SweepResult r = FieldRules.sweep(c, reader, claim, shaft, mine(0.01), Product.IRON,
                Tier.VILLAGE, 2, 1, Set.of(), 1);
        assertEquals(5, r.rockSwept());
        assertEquals(1, r.columnsSwept().size());
        assertEquals(new Column(0, 0).key(), r.columnsSwept().get(0));
        assertFalse(r.exhausted());
        assertNull(r.mine().halted());
        assertTrue(r.mine().isSwept(new Column(0, 0).key()),
                "the started column is swept even though its budget ran out");
    }

    @Test
    void columnsSweptByAnotherMineAreSkipped() {
        GridFieldReader reader = field(3, 1);
        Claim claim = claim(3, 1);
        Column shaft = new Column(0, 0);
        Config c = budgetOf(17);
        Set<Long> other = Set.of(new Column(0, 0).key());
        SweepResult r = FieldRules.sweep(c, reader, claim, shaft, mine(0.01), Product.IRON,
                Tier.VILLAGE, 2, 1, other, 1);
        assertEquals(1, r.columnsSwept().size());
        assertEquals(new Column(1, 0).key(), r.columnsSwept().get(0),
                "the next-nearest column, since (0,0) belongs to another mine");
    }

    @Test
    void unknownColumnsAreSkipped() {
        GridFieldReader reader = field(3, 1).withUnknown(0, 0);
        Claim claim = claim(3, 1);
        Column shaft = new Column(0, 0);
        Config c = budgetOf(17);
        SweepResult r = FieldRules.sweep(c, reader, claim, shaft, mine(0.01), Product.IRON,
                Tier.VILLAGE, 2, 1, Set.of(), 1);
        assertEquals(1, r.columnsSwept().size());
        assertEquals(new Column(1, 0).key(), r.columnsSwept().get(0));
        assertFalse(r.columnsSwept().contains(new Column(0, 0).key()),
                "an unknown column is skipped, not swept");
    }

    @Test
    void aSweptOutFieldIsExhausted() {
        GridFieldReader reader = field(1, 1);
        Claim claim = claim(1, 1);
        Column shaft = new Column(0, 0);
        Config c = budgetOf(10_000);
        SweepResult r = FieldRules.sweep(c, reader, claim, shaft, mine(0.01), Product.IRON,
                Tier.VILLAGE, 2, 1, Set.of(), 1);
        assertTrue(r.exhausted());
        assertEquals(OreMine.HaltReason.EXHAUSTED, r.mine().halted());

        SweepResult again = FieldRules.sweep(c, reader, claim, shaft, r.mine(), Product.IRON,
                Tier.VILLAGE, 2, 1, Set.of(), 2);
        assertEquals(0, again.rockSwept());
        assertEquals(0, again.itemsDelivered());
        assertTrue(again.exhausted());
    }

    @Test
    void aNewDepthLineReopensTheMine() {
        GridFieldReader reader = field(1, 1);
        Claim claim = claim(1, 1);
        Column shaft = new Column(0, 0);
        Config c = budgetOf(10_000);
        SweepResult r = FieldRules.sweep(c, reader, claim, shaft, mine(0.01), Product.IRON,
                Tier.VILLAGE, 2, 1, Set.of(), 1);
        assertTrue(r.exhausted());
        OreMine exhausted = r.mine();
        assertEquals(DEPTH_LINE, exhausted.bandDepth());
        assertFalse(exhausted.swept().isEmpty());

        OreMine deeper = exhausted.deepened(DEPTH_LINE - 17, 0.01, 1, 1);
        assertNull(deeper.halted());
        assertTrue(deeper.swept().isEmpty());
        assertEquals(DEPTH_LINE - 17, deeper.bandDepth());
        assertEquals(DEPTH_LINE - 17, deeper.depthLine());
    }

    @Test
    void theCarryRoundsItemsOverDays() {
        // Copper: 3.5 items a block, recovery and boost both 1.0 by default (the
        // default, unmodified config, so the boost stays exactly what the doc's
        // yield table says), so one found block a day is a clean fractional
        // case: 3.5, 3.5 -> delivered 3, 4, and the running carry loses nothing.
        // Two independent single-column fields, far enough apart that their
        // column keys never collide, chained through the same OreMine.
        GridFieldReader day1Reader = oneOreColumn(0);
        Claim day1Claim = claim(1, 1);
        Column day1Shaft = new Column(0, 0);
        SweepResult day1 = FieldRules.sweep(cfg, day1Reader, day1Claim, day1Shaft, mine(0.01),
                Product.COPPER, Tier.VILLAGE, 3, 1, Set.of(), 1);
        assertEquals(17, day1.rockSwept(), "the single column, fully swept");
        assertEquals(3, day1.itemsDelivered(), "floor(3.5)");
        assertEquals(0.5, day1.mine().carry(), 1e-9);

        GridFieldReader day2Reader = oneOreColumn(100);
        Claim day2Claim = Claim.of(1, true, new Box(100, 0, 0, 100, 0, 0), fullBits(1), null, 2);
        Column day2Shaft = new Column(100, 0);
        SweepResult day2 = FieldRules.sweep(cfg, day2Reader, day2Claim, day2Shaft, day1.mine(),
                Product.COPPER, Tier.VILLAGE, 3, 1, Set.of(), 2);
        assertEquals(4, day2.itemsDelivered(), "floor(0.5 + 3.5)");
        assertEquals(0.0, day2.mine().carry(), 1e-9);
        assertEquals(7, day1.itemsDelivered() + day2.itemsDelivered(), "2 x 3.5, nothing lost");
    }

    /** A single column at {@code x}, one copper ore among 16 plain rock blocks. */
    private static GridFieldReader oneOreColumn(int x) {
        List<List<String>> layers = new ArrayList<>();
        for (int i = 0; i < LAYERS; i++) {
            layers.add(List.of(i == 5 ? "p" : ","));
        }
        return GridFieldReader.layers(x, ORIGIN_Y, 0, GridFieldReader.FIELD_LEGEND, layers);
    }

    private static BitSet fullBits(int columns) {
        BitSet bits = new BitSet(columns);
        bits.set(0, columns);
        return bits;
    }

    @Test
    @Tag("timing")
    void aFieldOfAThousandColumnsSweepsInUnderTwentyMilliseconds() {
        int side = 32; // 1,024 columns
        List<List<String>> layers = new ArrayList<>();
        for (int i = 0; i < LAYERS; i++) {
            List<String> rows = new ArrayList<>();
            for (int z = 0; z < side; z++) {
                StringBuilder row = new StringBuilder();
                for (int x = 0; x < side; x++) {
                    row.append((x + z) % 37 == 0 ? 'i' : ',');
                }
                rows.add(row.toString());
            }
            layers.add(rows);
        }
        GridFieldReader reader = GridFieldReader.layers(0, ORIGIN_Y, 0,
                GridFieldReader.FIELD_LEGEND, layers);
        Claim claim = claim(side, side);
        Column shaft = new Column(0, 0);
        OreMine fresh = mine(0.01);

        List<Long> times = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            long start = System.nanoTime();
            FieldRules.sweep(cfg, reader, claim, shaft, fresh, Product.IRON, Tier.VILLAGE, 5, 20,
                    Set.of(), 1);
            times.add(System.nanoTime() - start);
        }
        Collections.sort(times);
        long medianNanos = times.get(times.size() / 2);
        assertTrue(medianNanos < 20_000_000L,
                "median sweep of a 1,024-column field took " + (medianNanos / 1_000_000.0) + " ms");
    }
}
