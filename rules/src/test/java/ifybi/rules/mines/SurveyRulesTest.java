package ifybi.rules.mines;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.core.Dice;
import ifybi.rules.domain.Claim;
import ifybi.rules.domain.Product;
import ifybi.rules.mines.SurveyRules.Survey;
import ifybi.rules.world.Box;
import ifybi.rules.world.Column;
import ifybi.rules.world.GridFieldReader;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The Inspector's sample of a real field (docs/mechanics/13-mines.md, "The survey"). */
class SurveyRulesTest {

    private final Config cfg = Config.defaults();
    private static final int DEPTH_LINE = 64;
    private static final int ORIGIN_Y = DEPTH_LINE - 8;
    private static final int LAYERS = 17;

    private static Claim claim(int width, int depth) {
        Box box = new Box(0, 0, 0, width - 1, 0, depth - 1);
        BitSet bits = new BitSet(box.columns());
        bits.set(0, box.columns());
        return Claim.of(box.columns(), true, box, bits, null, 1);
    }

    @Test
    void theSurveyQuotesRockDensity() {
        // One column, 17 rock blocks, 2 of them iron: the sample is the whole
        // field, so the density is exact.
        List<List<String>> layers = new ArrayList<>();
        for (int i = 0; i < LAYERS; i++) {
            layers.add(List.of(i == 3 || i == 9 ? "i" : ","));
        }
        GridFieldReader reader = GridFieldReader.layers(0, ORIGIN_Y, 0,
                GridFieldReader.FIELD_LEGEND, layers);
        Claim claim = claim(1, 1);
        Survey s = SurveyRules.survey(cfg, new Dice(1), reader, claim, new Column(0, 0),
                Product.IRON, DEPTH_LINE, Set.of());
        assertEquals(2.0 / 17.0, s.rockDensity(), 1e-9);
        assertEquals(17, s.rockBlocks());
        assertEquals(1, s.fieldColumns());
        long oneIn = MineRules.oneIn(2.0 / 17.0);
        assertEquals("about 1 in " + oneIn + " blocks of rock here", s.oneInText());
    }

    @Test
    void theSurveyEstimatesRockFromTheSample() {
        // Twenty identical columns, each 10 rock blocks of 17 (the rest air); a
        // sample of 5 must still estimate the field's total rock correctly
        // because every column looks the same.
        int width = 20;
        List<List<String>> layers = new ArrayList<>();
        for (int i = 0; i < LAYERS; i++) {
            StringBuilder row = new StringBuilder();
            for (int x = 0; x < width; x++) {
                row.append(i < 10 ? ',' : '.');
            }
            layers.add(List.of(row.toString()));
        }
        GridFieldReader reader = GridFieldReader.layers(0, ORIGIN_Y, 0,
                GridFieldReader.FIELD_LEGEND, layers);
        Claim claim = claim(width, 1);
        Config c = cfg.with("mines.surveyColumns", 5);
        Survey s = SurveyRules.survey(c, new Dice(7), reader, claim, new Column(0, 0),
                Product.IRON, DEPTH_LINE, Set.of());
        assertEquals(width, s.fieldColumns());
        assertEquals(200, s.rockBlocks(), "20 columns x 10 rock blocks each");
    }

    @Test
    void theSurveyIgnoresSweptColumns() {
        // Five columns: two "swept" ones are entirely air, three unswept ones are
        // full rock with one iron ore each. Including the swept ones by mistake
        // would change every number the survey reports.
        List<List<String>> layers = new ArrayList<>();
        for (int i = 0; i < LAYERS; i++) {
            StringBuilder row = new StringBuilder();
            for (int x = 0; x < 5; x++) {
                boolean swept = x < 2;
                if (swept) {
                    row.append('.');
                } else {
                    row.append(i == 4 ? 'i' : ',');
                }
            }
            layers.add(List.of(row.toString()));
        }
        GridFieldReader reader = GridFieldReader.layers(0, ORIGIN_Y, 0,
                GridFieldReader.FIELD_LEGEND, layers);
        Claim claim = claim(5, 1);
        Set<Long> alreadySwept = Set.of(new Column(0, 0).key(), new Column(1, 0).key());
        Survey s = SurveyRules.survey(cfg, new Dice(3), reader, claim, new Column(0, 0),
                Product.IRON, DEPTH_LINE, alreadySwept);
        assertEquals(3, s.fieldColumns());
        assertEquals(51, s.rockBlocks(), "3 unswept columns x 17 rock blocks each");
        assertEquals(1.0 / 17.0, s.rockDensity(), 1e-9,
                "each unswept column holds one iron ore in its 17 rock blocks");
    }
}
