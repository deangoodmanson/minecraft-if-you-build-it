package ifybi.rules.residents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.domain.Certification;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.OreMine;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Product;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Tier;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Job income, attraction, and unlocks (docs/mechanics/06 and 13). */
class JobRulesTest {

    private final Config cfg = Config.defaults();

    @Test
    void incomeIsBaseTimesTheGradeCurveTimesTheJobMultiplier() {
        double base = cfg.d("economy.baseIncome");
        for (JobKind job : JobKind.values()) {
            if (!job.worldPaid()) {
                continue;
            }
            double m = cfg.d("jobs.multiplier." + job.key());
            for (int g = 1; g <= 5; g++) {
                assertEquals(base * cfg.d("economy.gradeCurve." + g) * m,
                        JobRules.income(cfg, job, g), 1e-9, job.key() + " Grade " + g);
            }
        }
        // The headline numbers the docs quote.
        assertEquals(8, JobRules.income(cfg, JobKind.QUARRIER, 1), 1e-9);
        assertEquals(16, JobRules.income(cfg, JobKind.QUARRIER, 3), 1e-9);
        assertEquals(26, JobRules.income(cfg, JobKind.QUARRIER, 5), 1e-9);
        assertEquals(28, JobRules.income(cfg, JobKind.SMITH, 3), 1e-9);
    }

    @Test
    void everyGradeIsWorthMoreThanTheOneBelow() {
        for (JobKind job : JobKind.values()) {
            if (!job.worldPaid()) {
                continue;
            }
            for (int g = 2; g <= 5; g++) {
                assertTrue(JobRules.income(cfg, job, g) > JobRules.income(cfg, job, g - 1),
                        job.key() + " Grade " + g);
            }
        }
    }

    @Test
    void aGradeThreeQuarrierPayingHalfDeliversAboutEightMarksOfStone() {
        // The design target in 06: "about 8 marks of stone a day".
        double half = JobRules.income(cfg, JobKind.QUARRIER, 3)
                * cfg.d("leases.affordabilityShare");
        assertEquals(8.0, half, 1e-9);
    }

    @Test
    void ownerPaidJobsHaveNoIncomeRow() {
        assertThrows(IllegalArgumentException.class,
                () -> JobRules.income(cfg, JobKind.MINE_WORKER, 3));
        assertThrows(IllegalArgumentException.class,
                () -> JobRules.income(cfg, JobKind.TEACHER, 3));
        assertFalse(JobKind.MINE_WORKER.worldPaid());
        assertFalse(JobKind.TEACHER.worldPaid());
    }

    @Test
    void theAdminKnobsScaleIncome() {
        Config halved = cfg.with("payout.multiplier", 0.5);
        assertEquals(6, JobRules.income(halved, JobKind.FARMER, 3), 1e-9);
        Config farmersOnly = cfg.with("payout.job.farmer", 2.0);
        assertEquals(24, JobRules.income(farmersOnly, JobKind.FARMER, 3), 1e-9);
        assertEquals(16, JobRules.income(farmersOnly, JobKind.QUARRIER, 3), 1e-9);
    }

    @Test
    void aMineAttractsLikeAWageFiftyPercentHigherAtGradeFive() {
        Plot mine = Plot.mine(UUID.randomUUID(), Product.IRON,
                Certification.wageEarner(5, 5, new Range(8, 32), 1),
                OreMine.of(20, 16, 0.01, 20000, 340000));
        assertEquals(20 * 1.5, JobRules.attraction(cfg, mine), 1e-9);
    }

    @Test
    void aWorldPaidWorkplaceAttractsAtItsIncome() {
        Plot farm = Plot.workplace(UUID.randomUUID(), JobKind.FARMER,
                Certification.workplace(3, 2, 1));
        assertEquals(12, JobRules.attraction(cfg, farm), 1e-9);
    }

    @Test
    void jobsUnlockAtTheirTier() {
        assertTrue(JobRules.unlocked(cfg, JobKind.FARMER, Tier.HAMLET));
        assertFalse(JobRules.unlocked(cfg, JobKind.MINE_WORKER, Tier.HAMLET));
        assertTrue(JobRules.unlocked(cfg, JobKind.MINE_WORKER, Tier.VILLAGE));
        assertFalse(JobRules.unlocked(cfg, JobKind.TEACHER, Tier.HAMLET));
        assertTrue(JobRules.unlocked(cfg, JobKind.TEACHER, Tier.VILLAGE));
        assertFalse(JobRules.unlocked(cfg, JobKind.SMITH, Tier.VILLAGE));
        assertTrue(JobRules.unlocked(cfg, JobKind.SMITH, Tier.TOWN));
        assertTrue(JobRules.unlocked(cfg, JobKind.SMITH, Tier.CITY));
    }

    @Test
    void workersReEvaluateWeeklyAndSwitchForTwentyFivePercentMore() {
        assertFalse(JobRules.mayReevaluate(cfg, 10, 16));
        assertTrue(JobRules.mayReevaluate(cfg, 10, 17));
        assertTrue(JobRules.worthSwitching(cfg, 16, 20));
        assertFalse(JobRules.worthSwitching(cfg, 16, 19));
        assertEquals(14, JobRules.switchCooldownDays(cfg));
    }

    @Test
    void anUnemployedWorkerLeavesAtSeven() {
        assertEquals(7, JobRules.unemployedLeaveDays(cfg));
    }
}
