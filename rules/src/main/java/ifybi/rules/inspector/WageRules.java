package ifybi.rules.inspector;

import ifybi.rules.Config;
import ifybi.rules.domain.Product;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Tier;
import ifybi.rules.economy.Economy;

/**
 * The Inspector's wage range for an Ore Mine or a School
 * (docs/mechanics/13-mines.md, "Wage range").
 *
 * <p>Both share one floor — the wage that lets a worker rent a Grade 1 House at
 * the affordability share, per Tier — and differ in the ceiling. A mine's
 * ceiling is what its own product can pay and still return
 * {@code mines.returnTarget}, so a copper mine may offer a high wage and a
 * granite mine a low one. A School has no product, so its ceiling is
 * {@code wages.ceilingFactor} times the best world-paid income the Tier unlocks.
 */
public final class WageRules {

    private WageRules() {
    }

    /** The living-wage floor at a Tier: what rents a Grade 1 House. */
    public static double floor(Config c, Tier tier) {
        return Economy.wageFloor(c, tier);
    }

    /** An Ore Mine's wage range for its product, in marks per worker per day. */
    public static Range mineRange(Config c, Tier tier, Product product, int grade) {
        return Economy.mineWageRange(c, tier, product, clampGrade(grade));
    }

    /** A School's wage range, in marks per Teacher per day. */
    public static Range schoolRange(Config c, Tier tier, int grade) {
        return Economy.schoolWageRange(c, tier, clampGrade(grade));
    }

    /**
     * The wage range with no product and no Tier named: a School at the Tier
     * where owner-paid work unlocks. Kept because most callers mean exactly that.
     */
    public static Range range(Config c, int grade) {
        return schoolRange(c, Economy.mineUnlockTier(c), grade);
    }

    private static int clampGrade(int grade) {
        return Math.max(1, Math.min(5, grade));
    }

    /** Workers a mine of this Grade employs (13, "Inspection and Grade"). */
    public static int mineCapacity(Config c, int grade) {
        return c.i("mines.capacity.g" + Math.max(1, Math.min(5, grade)));
    }

    /** Workers a Workplace of this Grade employs (03, "Grade and capacity"). */
    public static int workplaceCapacity(Config c, int grade) {
        return c.i("structures.workplace.capacity.g" + Math.max(1, Math.min(5, grade)));
    }

    /**
     * The base Grade a mine earns from its lit tunnel blocks, before the rail
     * bonus and before taking the lower of building and tunnel grade (13).
     */
    public static int tunnelGrade(Config c, int litTunnelBlocks) {
        int grade = 0;
        for (int g = 1; g <= 5; g++) {
            if (litTunnelBlocks >= c.i("mines.tunnelBlocks.g" + g)) {
                grade = g;
            }
        }
        return grade;
    }

    /** The mine's Grade: tunnels, the rail bonus, capped at 5, then the building. */
    public static int mineGrade(Config c, int litTunnelBlocks, boolean railsOnHalfCorridor,
                                int buildingGrade) {
        int tunnels = tunnelGrade(c, litTunnelBlocks);
        if (tunnels == 0) {
            return 0;
        }
        if (railsOnHalfCorridor) {
            tunnels = Math.min(5, tunnels + c.i("mines.railBonusGrade"));
        }
        return Math.min(tunnels, buildingGrade);
    }
}
