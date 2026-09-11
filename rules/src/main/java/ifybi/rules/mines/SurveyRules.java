package ifybi.rules.mines;

import ifybi.rules.Config;
import ifybi.rules.core.Dice;
import ifybi.rules.domain.Claim;
import ifybi.rules.domain.Product;
import ifybi.rules.mines.FieldRules.Field;
import ifybi.rules.world.Block;
import ifybi.rules.world.Column;
import ifybi.rules.world.FieldReader;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Set;

/**
 * The Inspector's survey of a real field: a sample, not a count
 * (docs/mechanics/13-mines.md, "The survey"; 15, "The survey"). It reports the
 * same two numbers the statistical model's {@link MineRules#oneIn} and
 * {@link MineRules#rockBlocks} already give a scenario, but read off actual
 * blocks: "Coal: about 1 in 75 blocks of rock here; the field holds about
 * 41,000 blocks of rock, 51 worker-days."
 */
public final class SurveyRules {

    private SurveyRules() {
    }

    /**
     * @param rockDensity the product's share of the rock in the sample: what a
     *                    worker brings up per block cut
     * @param rockBlocks  the field's whole rock, estimated from the sample's own
     *                    rock share over every unswept column
     * @param fieldColumns unswept columns of the Claim at this depth line, the
     *                    sample's own population
     * @param oneInText   "about 1 in N blocks of rock here", the survey's own
     *                    wording (13, "The survey")
     */
    public record Survey(double rockDensity, long rockBlocks, long fieldColumns,
                         String oneInText) {

        public static Survey empty() {
            return new Survey(0, 0, 0, "no rock surveyed here");
        }
    }

    /**
     * Sample {@code mines.surveyColumns} unswept columns of the field
     * uniformly, at random with {@code dice}, and count rock and product
     * blocks in the band at each. Spot checks re-survey, which is exactly a
     * second call here (13, "The survey").
     *
     * @param alreadySwept every column, this mine's own or another mine's,
     *                     already swept at this depth line — never sampled and
     *                     never counted into {@code fieldColumns}
     */
    public static Survey survey(Config cfg, Dice dice, FieldReader reader, Claim claim,
                                Column shaft, Product product, int depthLine,
                                Set<Long> alreadySwept) {
        List<Column> unswept = unsweptColumns(claim, reader, alreadySwept);
        long fieldColumns = unswept.size();
        if (fieldColumns == 0) {
            return Survey.empty();
        }

        int sampleSize = Math.min(unswept.size(), cfg.i("mines.surveyColumns"));
        List<Column> sample = sampleUniform(dice, unswept, sampleSize);

        Field field = Field.of(cfg, depthLine);
        long rockInSample = 0;
        long productInSample = 0;
        for (Column c : sample) {
            for (int y = field.minY(); y <= field.maxY(); y++) {
                Block b = reader.block(c.x(), y, c.z());
                if (!b.rock()) {
                    continue;
                }
                rockInSample++;
                if (b.product() == product) {
                    productInSample++;
                }
            }
        }

        double rockDensity = rockInSample <= 0 ? 0 : (double) productInSample / rockInSample;
        long rockBlocks = Math.round((double) rockInSample / sample.size() * fieldColumns);
        long oneIn = MineRules.oneIn(rockDensity);
        String oneInText = oneIn <= 0 ? "no " + product.key() + " found in the sample here"
                : "about 1 in " + oneIn + " blocks of rock here";
        return new Survey(rockDensity, rockBlocks, fieldColumns, oneInText);
    }

    /** Every column of the Claim not yet swept by any mine at this depth line, known chunks only. */
    private static List<Column> unsweptColumns(Claim claim, FieldReader reader,
                                                Set<Long> alreadySwept) {
        List<Column> out = new ArrayList<>();
        if (!claim.measured()) {
            return out;
        }
        BitSet bits = claim.columns();
        for (int i = bits.nextSetBit(0); i >= 0; i = bits.nextSetBit(i + 1)) {
            Column c = claim.box().columnAt(i);
            if (alreadySwept.contains(c.key()) || !reader.known(c.x(), c.z())) {
                continue;
            }
            out.add(c);
        }
        return out;
    }

    /** {@code count} columns drawn uniformly without replacement, order irrelevant to the sample. */
    private static List<Column> sampleUniform(Dice dice, List<Column> from, int count) {
        List<Column> pool = new ArrayList<>(from);
        List<Column> out = new ArrayList<>(count);
        for (int i = 0; i < count && !pool.isEmpty(); i++) {
            int pick = dice.nextInt(pool.size());
            out.add(pool.remove(pick));
        }
        return out;
    }
}
