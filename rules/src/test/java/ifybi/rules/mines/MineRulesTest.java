package ifybi.rules.mines;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.domain.OreMine;
import ifybi.rules.domain.Product;
import ifybi.rules.domain.Tier;
import ifybi.rules.economy.Economy;
import org.junit.jupiter.api.Test;

/** The field, the sweep, and the yield table (docs/mechanics/13-mines.md). */
class MineRulesTest {

    private final Config cfg = Config.defaults();
    private static final long VILLAGE_COLUMNS = 20000;

    /** A field cut entirely out of rock: 20,000 columns x 17 levels. */
    private long allRock(long columns) {
        return MineRules.rockBlocks(cfg, columns, 1.0);
    }

    @Test
    void theBandIsSeventeenLevels() {
        assertEquals(17, MineRules.bandLevels(cfg), "8 below, 8 above, and the line itself");
    }

    @Test
    void digRateIsTheTiersRateTimesTheGradeFactorTimesTheWorkers() {
        // 13: digRate x (0.8 + 0.1 x Grade), so a better-laid-out mine digs faster
        // (docs/sim/findings.md F5, F6).
        assertEquals(720, MineRules.digPerDay(cfg, Tier.VILLAGE, 1, 1));
        assertEquals(880, MineRules.digPerDay(cfg, Tier.VILLAGE, 3, 1));
        assertEquals(1040, MineRules.digPerDay(cfg, Tier.VILLAGE, 5, 1));
        assertEquals(3120, MineRules.digPerDay(cfg, Tier.VILLAGE, 5, 3));
        assertEquals(1100, MineRules.digPerDay(cfg, Tier.TOWN, 3, 1));
        assertEquals(1320, MineRules.digPerDay(cfg, Tier.CITY, 3, 1));
        assertEquals(0, MineRules.digPerDay(cfg, Tier.VILLAGE, 3, 0),
                "an unstaffed mine digs nothing");
    }

    @Test
    void theYieldTableIsTheMeasuredDensitiesTimesTheDropsTimesTheBoost() {
        double reference = cfg.d("mines.referenceDigRate");
        for (Product p : Product.values()) {
            Config atReference = cfg.with("mines.digRate.village", reference);
            double expectedItems = reference * p.density(cfg) * p.recovery(cfg)
                    * p.itemsPerBlock(cfg) * Economy.outputBoost(atReference, p);
            OreMine mine = OreMine.of(10, p.bestDepth(cfg), p.density(cfg), VILLAGE_COLUMNS,
                    allRock(VILLAGE_COLUMNS));
            double items = MineRules.surveyPerDay(atReference, Tier.VILLAGE, p, mine, 1)
                    / (cfg.d("mines.digRateGrade.base")
                            + cfg.d("mines.digRateGrade.perGrade") * 3);
            assertEquals(expectedItems, items, 1e-6, p.key());
        }
    }

    @Test
    void recoveryIsPerProduct() {
        // Stone and deepslate are most of the ground, so a tenth is plenty; the
        // decorative stones are a few percent of it and are kept whole.
        assertEquals(0.1, Product.STONE.recovery(cfg), 1e-9);
        assertEquals(0.1, Product.DEEPSLATE.recovery(cfg), 1e-9);
        assertEquals(1.0, Product.ANDESITE.recovery(cfg), 1e-9);
        assertEquals(1.0, Product.TUFF.recovery(cfg), 1e-9);
        assertEquals(1.0, Product.IRON.recovery(cfg), 1e-9);
        assertTrue(Product.STONE.isStone(cfg));
        assertTrue(Product.GRANITE.isStone(cfg));
        assertTrue(!Product.IRON.isStone(cfg));
    }

    @Test
    void multiDropsAreCountedAsItemsNotBlocks() {
        assertEquals(3.5, Product.COPPER.itemsPerBlock(cfg), 1e-9);
        assertEquals(4.5, Product.REDSTONE.itemsPerBlock(cfg), 1e-9);
        assertEquals(6.5, Product.LAPIS.itemsPerBlock(cfg), 1e-9);
        assertEquals(1.0, Product.COAL.itemsPerBlock(cfg), 1e-9);
    }

    @Test
    void theOutputMultiplierScalesEveryDelivery() {
        Config doubled = cfg.with("mines.outputMultiplier", 2.0);
        OreMine mine = OreMine.of(10, 16, Product.IRON.density(cfg), VILLAGE_COLUMNS,
                allRock(VILLAGE_COLUMNS));
        assertEquals(2 * MineRules.surveyPerDay(cfg, Tier.VILLAGE, Product.IRON, mine, 1),
                MineRules.surveyPerDay(doubled, Tier.VILLAGE, Product.IRON, mine, 1), 1e-9);
    }

    @Test
    void aSweepDeliversWhatTheGroundHeldAndAdvancesTheField() {
        OreMine mine = OreMine.of(10, 16, 0.01, VILLAGE_COLUMNS, allRock(VILLAGE_COLUMNS));
        MineRules.Sweep s = MineRules.sweep(cfg, Tier.VILLAGE, Product.IRON, mine, 3, 3,
                Long.MAX_VALUE / 4);
        assertEquals(2640, s.sweptBlocks(), "800 x (0.8 + 0.1 x 3) x 3 workers");
        assertEquals(26, s.deliveredBlocks(), "2,640 blocks at 1% iron, one raw iron each");
        assertEquals(2640, s.mine().sweptBlocks());
        assertTrue(!s.exhausted());
        assertNull(s.mine().halted());
    }

    @Test
    void aFullOutputChestLosesTheDaysProduct() {
        OreMine mine = OreMine.of(10, 16, 0.01, VILLAGE_COLUMNS, allRock(VILLAGE_COLUMNS));
        MineRules.Sweep s = MineRules.sweep(cfg, Tier.VILLAGE, Product.IRON, mine, 3, 3, 10);
        assertEquals(10, s.deliveredBlocks());
        assertEquals(16, s.lostBlocks());
        assertTrue(s.outputFull());
        assertEquals(OreMine.HaltReason.OUTPUT_FULL, s.mine().halted());
    }

    @Test
    void aFieldSweptOutHaltsAsExhausted() {
        OreMine mine = OreMine.of(10, 16, 0.01, 1, allRock(1));
        MineRules.Sweep s = MineRules.sweep(cfg, Tier.VILLAGE, Product.IRON, mine, 3, 3,
                Long.MAX_VALUE / 4);
        assertEquals(17, s.sweptBlocks(), "the whole 17-block column");
        assertTrue(s.exhausted());
        assertEquals(OreMine.HaltReason.EXHAUSTED, s.mine().halted());

        MineRules.Sweep again = MineRules.sweep(cfg, Tier.VILLAGE, Product.IRON, s.mine(), 3, 3,
                Long.MAX_VALUE / 4);
        assertEquals(0, again.sweptBlocks());
        assertEquals(0, again.deliveredBlocks());
    }

    @Test
    void aVillageFieldOfTwentyThousandColumnsLastsAboutASeason() {
        OreMine mine = OreMine.of(10, 16, 0.01, VILLAGE_COLUMNS, allRock(VILLAGE_COLUMNS));
        assertEquals(340000, mine.fieldBlocks(MineRules.bandLevels(cfg)));
        assertEquals(340000, mine.rockBlocks(), "all rock below y 48");
        // Grade 1, one worker: years. Grade 5, five workers: about a season.
        double small = MineRules.dawnsRemaining(cfg, Tier.VILLAGE, 1, mine, 1);
        assertTrue(small > 400 && small < 500, "a Grade 1 mine ran " + small + " dawns");
        double middling = MineRules.dawnsRemaining(cfg, Tier.VILLAGE, 3, mine, 3);
        assertTrue(middling > 110 && middling < 145, "a Grade 3 mine ran " + middling);
        double atFullStaff = MineRules.dawnsRemaining(cfg, Tier.VILLAGE, 5, mine, 5);
        assertTrue(atFullStaff > 55 && atFullStaff < 80,
                "a Grade 5 mine ran " + atFullStaff + " dawns");
    }

    @Test
    void extendingTheShaftOpensAFreshBand() {
        OreMine mine = OreMine.of(16, 16, 0.01, 100, allRock(100)).withSwept(1700);
        assertEquals(0, mine.remaining());
        OreMine deeper = mine.deepened(-16, 0.003, 100, allRock(100));
        assertEquals(1700, deeper.remaining());
        assertEquals(-16, deeper.depthLine());
        assertNull(deeper.halted());
    }

    @Test
    void theCapsMatchTheDoc() {
        assertEquals(2, MineRules.minesPerSponsor(cfg));
        assertEquals(0, MineRules.minesAllowed(cfg, Tier.HAMLET));
        assertEquals(1, MineRules.minesAllowed(cfg, Tier.VILLAGE));
        assertEquals(2, MineRules.minesAllowed(cfg, Tier.TOWN));
        assertEquals(3, MineRules.minesAllowed(cfg, Tier.CITY));
    }

    @Test
    void theCapCountsSponsorAndTown() {
        // A Town allows 2 mines per town, 2 per sponsor: room for one more either way.
        MineRules.CapCheck ok = MineRules.capCheck(cfg, Tier.TOWN, 1, 1);
        assertTrue(ok.allowed());
        assertEquals(1, ok.sponsorMines());
        assertEquals(2, ok.sponsorLimit());
        assertEquals(1, ok.townMines());
        assertEquals(2, ok.townLimit());

        // The sponsor is already at the cap across every town.
        assertTrue(!MineRules.capCheck(cfg, Tier.TOWN, 2, 0).allowed());
        // The town itself is already at its Tier's cap.
        assertTrue(!MineRules.capCheck(cfg, Tier.TOWN, 0, 2).allowed());
        // A Hamlet allows no mines at all.
        assertTrue(!MineRules.capCheck(cfg, Tier.HAMLET, 0, 0).allowed());
    }

    @Test
    void remainingShareFallsFromOneToZero() {
        OreMine mine = OreMine.of(16, 16, 0.01, 100, allRock(100));
        assertEquals(1.0, mine.remainingShare(), 1e-9);
        assertEquals(0.5, mine.withSwept(850).remainingShare(), 1e-9);
        assertEquals(0.0, mine.withSwept(1700).remainingShare(), 1e-9);
    }

    @Test
    void theSurveyQuotesTheProductShareOfTheRockAndTheRockTheFieldHolds() {
        // 15, "The survey". Coal at its best line is about 1 in 75 blocks of rock,
        // and a plains band at y 91 is mostly sky, so the mine is short, not poor.
        assertEquals(75, MineRules.oneIn(Product.COAL.density(cfg)));
        assertEquals(0, MineRules.oneIn(0));

        long deep = MineRules.rockBlocks(cfg, VILLAGE_COLUMNS, 1.0);
        long plains = MineRules.rockBlocks(cfg, VILLAGE_COLUMNS, 0.12);
        assertEquals(340000, deep);
        assertEquals(40800, plains);
        OreMine shallow = OreMine.of(4, 91, Product.COAL.density(cfg), VILLAGE_COLUMNS, plains);
        assertEquals(0.12, shallow.rockShare(MineRules.bandLevels(cfg)), 1e-9);
        // 40,800 blocks of rock at 800 a worker-day: about 51 worker-days.
        double workerDays = MineRules.workerDaysRemaining(cfg, Tier.VILLAGE, 3, shallow);
        assertTrue(workerDays > 45 && workerDays < 50,
                "a plains coal mine ran " + workerDays + " worker-days");
        assertTrue(MineRules.workerDaysRemaining(cfg, Tier.VILLAGE, 3,
                        OreMine.of(4, 48, Product.COAL.density(cfg), VILLAGE_COLUMNS, deep))
                        > workerDays * 5,
                "deep rock is a far longer mine at the same density");
    }

    @Test
    void airAndWaterCostNothingToPass() {
        // F14: the dig rate is rock swept, so two fields at the same density
        // deliver the same per day and differ only in how long they last.
        OreMine deep = OreMine.of(10, 48, 0.01, VILLAGE_COLUMNS,
                MineRules.rockBlocks(cfg, VILLAGE_COLUMNS, 1.0));
        OreMine airy = OreMine.of(10, 91, 0.01, VILLAGE_COLUMNS,
                MineRules.rockBlocks(cfg, VILLAGE_COLUMNS, 0.2));
        MineRules.Sweep a = MineRules.sweep(cfg, Tier.VILLAGE, Product.IRON, deep, 3, 3,
                Long.MAX_VALUE / 4);
        MineRules.Sweep b = MineRules.sweep(cfg, Tier.VILLAGE, Product.IRON, airy, 3, 3,
                Long.MAX_VALUE / 4);
        assertEquals(a.deliveredBlocks(), b.deliveredBlocks(),
                "the same rock, the same day's product");
        assertTrue(MineRules.dawnsRemaining(cfg, Tier.VILLAGE, 3, deep, 3)
                        > MineRules.dawnsRemaining(cfg, Tier.VILLAGE, 3, airy, 3),
                "but the airy field is the shorter mine");
    }
}
