package ifybi.rules.mines;

import ifybi.rules.Config;
import ifybi.rules.domain.Claim;
import ifybi.rules.domain.OreMine;
import ifybi.rules.domain.Product;
import ifybi.rules.domain.Tier;
import ifybi.rules.economy.Economy;
import ifybi.rules.world.Block;
import ifybi.rules.world.Column;
import ifybi.rules.world.FieldReader;
import ifybi.rules.world.Pos;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Sweeping the <b>real</b> field: single blocks read one at a time from a
 * {@link FieldReader}, not the statistical model {@link MineRules} runs for
 * the simulator (docs/mechanics/13-mines.md, "The field"; ADR-0005).
 *
 * <p>A day's dig budget, {@link MineRules#digPerDay}, is spent one block at a
 * time on the nearest unswept columns of the Claim, band by band: a
 * {@link Block#rock()} block costs one of the budget, a block whose
 * {@link Block#product()} is the mine's product is <em>found</em> and, unless
 * the product is a stone (13, "The field": "nothing but the product ever
 * leaves the ground"), swapped for plain rock the next time its chunk loads;
 * everything else — air, water, lava, cave space — costs nothing to pass. When
 * the budget runs out mid-column that column still counts as swept, because
 * the column, not the block, is the field's unit of work.
 */
public final class FieldRules {

    private FieldRules() {
    }

    /**
     * The band of levels a depth line sweeps: {@code depthLine} plus or minus
     * half of {@link MineRules#bandLevels}, the same 17-level band the
     * statistical model uses (13, "The field").
     */
    public record Field(int depthLine, int minY, int maxY) {

        public static Field of(Config cfg, int depthLine) {
            int half = (MineRules.bandLevels(cfg) - 1) / 2;
            return new Field(depthLine, depthLine - half, depthLine + half);
        }
    }

    /**
     * One dawn's real sweep.
     *
     * @param mine               the mine after the sweep: sweptBlocks, swept columns
     *                           and carry advanced, halted set on exhaustion
     * @param itemsDelivered     whole items, the fraction carried on {@code mine}
     * @param rockSwept          blocks of rock the budget actually paid for
     * @param columnsSwept       column keys ({@link Column#key()}) started this dawn
     * @param swaps              positions of found ore to swap for plain rock; empty
     *                           for a stone product, which is never swapped
     * @param exhausted          true when every candidate column in the Claim at this
     *                           depth line was started this dawn: nothing unswept is left
     */
    public record SweepResult(
            OreMine mine,
            long itemsDelivered,
            long rockSwept,
            List<Long> columnsSwept,
            List<Pos> swaps,
            boolean exhausted) {

        public SweepResult {
            columnsSwept = List.copyOf(columnsSwept);
            swaps = List.copyOf(swaps);
        }
    }

    /**
     * Sweep one dawn's worth of the field, nearest columns to the shaft first.
     *
     * @param claim              the town's Claim; only its columns are ever swept
     * @param shaft              the shaft bottom column, the field's own origin
     * @param mine                the mine before the sweep: its {@code swept} set and
     *                           {@code carry} pick up where the last sweep left off
     * @param sweptByOtherMines  column keys another mine in the town has already
     *                           swept at this depth line; skipped here too (13, "Where
     *                           a town has several mines, each column belongs to the
     *                           nearest shaft")
     * @param today              unused by the sweep itself; carried for callers that
     *                           post a notice or a report against the day
     */
    public static SweepResult sweep(Config cfg, FieldReader reader, Claim claim, Column shaft,
                                    OreMine mine, Product product, Tier tier, int grade,
                                    int workers, Set<Long> sweptByOtherMines, int today) {
        List<Column> candidates = candidates(reader, claim, mine, sweptByOtherMines, shaft);
        if (candidates.isEmpty()) {
            return new SweepResult(mine.withHalted(OreMine.HaltReason.EXHAUSTED), 0, 0, List.of(),
                    List.of(), true);
        }

        Field field = Field.of(cfg, mine.depthLine());
        long budget = MineRules.digPerDay(cfg, tier, grade, workers);
        long rockSwept = 0;
        long found = 0;
        List<Long> columnsSwept = new ArrayList<>();
        List<Pos> swaps = new ArrayList<>();

        for (Column c : candidates) {
            if (budget <= 0) {
                break;
            }
            columnsSwept.add(c.key());
            for (int y = field.minY(); y <= field.maxY(); y++) {
                if (budget <= 0) {
                    break;
                }
                Block b = reader.block(c.x(), y, c.z());
                if (!b.rock()) {
                    continue;
                }
                budget--;
                rockSwept++;
                if (b.product() == product) {
                    found++;
                    if (!product.isStone(cfg)) {
                        swaps.add(new Pos(c.x(), y, c.z()));
                    }
                }
            }
        }

        double perBlock = product.itemsPerBlock(cfg) * product.recovery(cfg)
                * Economy.outputBoost(cfg, product) * cfg.d("mines.outputMultiplier");
        double raw = mine.carry() + found * perBlock;
        long itemsDelivered = (long) Math.floor(raw);
        double newCarry = raw - itemsDelivered;

        boolean exhausted = columnsSwept.size() == candidates.size();
        OreMine after = mine.withFieldSweep(mine.sweptBlocks() + rockSwept, columnsSwept, newCarry);
        if (exhausted) {
            after = after.withHalted(OreMine.HaltReason.EXHAUSTED);
        }
        return new SweepResult(after, itemsDelivered, rockSwept, columnsSwept, swaps, exhausted);
    }

    /**
     * Every column of the Claim, at this depth line, this mine has not swept,
     * no other mine has swept, and whose chunk is known — nearest the shaft
     * first (Euclidean, ties by x then z). Unknown columns are left out, not
     * swept: they simply are not candidates yet (13, "The field").
     */
    private static List<Column> candidates(FieldReader reader, Claim claim, OreMine mine,
                                           Set<Long> sweptByOtherMines, Column shaft) {
        List<Column> out = new ArrayList<>();
        if (!claim.measured()) {
            return out;
        }
        BitSet bits = claim.columns();
        for (int i = bits.nextSetBit(0); i >= 0; i = bits.nextSetBit(i + 1)) {
            Column c = claim.box().columnAt(i);
            long key = c.key();
            if (mine.isSwept(key) || sweptByOtherMines.contains(key)) {
                continue;
            }
            if (!reader.known(c.x(), c.z())) {
                continue;
            }
            out.add(c);
        }
        out.sort(Comparator.<Column>comparingLong(c -> distance2(c, shaft))
                .thenComparingInt(Column::x)
                .thenComparingInt(Column::z));
        return out;
    }

    private static long distance2(Column a, Column b) {
        long dx = a.x() - b.x();
        long dz = a.z() - b.z();
        return dx * dx + dz * dz;
    }
}
