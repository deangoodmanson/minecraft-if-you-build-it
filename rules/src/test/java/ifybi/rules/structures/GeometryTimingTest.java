package ifybi.rules.structures;

import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.claim.BorderCheck;
import ifybi.rules.claim.BorderRules;
import ifybi.rules.domain.JobKind;
import ifybi.rules.world.Column;
import ifybi.rules.world.GridSnapshot;
import ifybi.rules.world.Sign;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The two off-thread rules against a Village-sized search box, 144 columns square
 * (docs/mechanics/09-charter-tiers.md). The reader's copy is already measured at
 * about half a millisecond on the server thread (docs/m0/chunk-reads.md); this is
 * the worker's half of the budget, and the spike measured 0.86 ms for the Border
 * fill and 0.16 ms for a House fill on real terrain.
 *
 * <p>Tagged {@code timing}: a wall-clock budget is a fact about the machine as
 * much as the code, and a shared CI runner under load has missed it by a few
 * milliseconds (docs/07-testing.md, "Timing tests"). {@code ./gradlew
 * :rules:timingTest} runs these; the ordinary {@code test} task skips them.
 */
@Tag("timing")
class GeometryTimingTest {

    private static final int SIDE = 144;
    private static final int BUDGET_MS = 5;

    private final Config cfg = Config.defaults();

    @Test
    void aBorderFillOverA144BoxIsUnderFiveMilliseconds() {
        GridSnapshot g = village();
        Column hall = new Column(72, 72);
        double median = median(200, 50, () -> {
            BorderCheck b = BorderRules.check(g, hall, 40000, "Village");
            return b.area();
        });
        System.out.printf("Border fill, %d box: %.3f ms%n", SIDE, median);
        assertTrue(median < BUDGET_MS, "Border fill took " + median + " ms");
    }

    @Test
    void aHouseCheckInsideA144BoxIsUnderFiveMilliseconds() {
        GridSnapshot g = village();
        Sign sign = g.signs().stream().filter(Sign::isHouse).findFirst().orElseThrow();
        double median = median(200, 50, () -> HouseRules.check(cfg, g, sign).floorBlocks());
        System.out.printf("House check, %d box: %.3f ms%n", SIDE, median);
        assertTrue(median < BUDGET_MS, "House check took " + median + " ms");
    }

    @Test
    void aFarmerWithATwoThousandColumnYardIsUnderFiveMilliseconds() {
        // The heaviest Workplace check there is: a yard at the cap of
        // structures.yard.maxColumns, whose Border fill, road test and farmland
        // count all run over every column of it (03, "The work area").
        int cap = cfg.i("structures.yard.maxColumns");
        GridSnapshot farm = Work.farm(Work.farmLayers(1800, true, 60));
        Sign sign = Work.sign(farm);
        WorkplaceCheck first = WorkplaceRules.check(cfg, farm, sign, JobKind.FARMER);
        assertTrue(first.pass(), first.faults().toString());
        assertTrue(first.areaColumns() > 1900 && first.areaColumns() <= cap,
                first.areaColumns() + " columns");
        double median = median(200, 50,
                () -> WorkplaceRules.check(cfg, farm, sign, JobKind.FARMER).count());
        System.out.printf("Farmer, %d-column yard: %.3f ms%n", first.areaColumns(), median);
        assertTrue(median < BUDGET_MS, "the Workplace check took " + median + " ms");
    }

    @Test
    void aRoadGraphOverA144BoxIsUnderFiveMilliseconds() {
        GridSnapshot g = village();
        double median = median(200, 50,
                () -> RoadRules.measure(cfg, g, new Column(72, 72), List.of()).countedBlocks());
        System.out.printf("Road graph, %d box: %.3f ms%n", SIDE, median);
        assertTrue(median < BUDGET_MS, "Road graph took " + median + " ms");
    }

    private static double median(int runs, int warmup, java.util.function.IntSupplier work) {
        int sink = 0;
        for (int i = 0; i < warmup; i++) {
            sink += work.getAsInt();
        }
        double[] times = new double[runs];
        for (int i = 0; i < runs; i++) {
            long start = System.nanoTime();
            sink += work.getAsInt();
            times[i] = (System.nanoTime() - start) / 1_000_000.0;
        }
        Arrays.sort(times);
        assertTrue(sink != Integer.MIN_VALUE);
        return times[runs / 2];
    }

    /**
     * A Village search box: a fenced ring, two-block rises inside it, a road, and
     * one eleven by eleven house with a door, a bed and a sign.
     */
    private static GridSnapshot village() {
        char[][] ground = fill(',');
        char[][] low = fill('.');
        char[][] high = fill('.');
        char[][] roof = fill('.');

        // The Border: a fence ring five columns in from the edge.
        for (int i = 5; i <= SIDE - 6; i++) {
            low[5][i] = 'F';
            low[SIDE - 6][i] = 'F';
            low[i][5] = 'F';
            low[i][SIDE - 6] = 'F';
        }
        // Terrain: two-block rises, the shape that used to seal a whole box.
        for (int z = 12; z < SIDE - 12; z += 7) {
            for (int x = 12; x < SIDE - 12; x += 5) {
                low[z][x] = 'Z';
                high[z][x] = 'Z';
            }
        }
        // A road across the claim, past the house door.
        for (int x = 6; x < SIDE - 6; x++) {
            ground[32][x] = ';';
        }
        // The house: walls at the perimeter of 20..30, a door, a bed, a sign.
        for (int i = 20; i <= 30; i++) {
            low[20][i] = '#';
            low[30][i] = '#';
            low[i][20] = '#';
            low[i][30] = '#';
        }
        for (int z = 20; z <= 30; z++) {
            for (int x = 20; x <= 30; x++) {
                high[z][x] = low[z][x] == '#' ? '#' : '.';
                roof[z][x] = '#';
            }
        }
        low[30][25] = 'D';
        high[30][25] = 'D';
        low[22][22] = 'B';
        low[31][25] = 'S';

        return GridSnapshot.layers(List.of(rows(ground), rows(low), rows(high), rows(roof)))
                .withLight(12);
    }

    private static char[][] fill(char c) {
        char[][] out = new char[SIDE][SIDE];
        for (char[] row : out) {
            Arrays.fill(row, c);
        }
        return out;
    }

    private static List<String> rows(char[][] grid) {
        List<String> out = new ArrayList<>(grid.length);
        for (char[] row : grid) {
            out.add(new String(row));
        }
        return out;
    }
}
