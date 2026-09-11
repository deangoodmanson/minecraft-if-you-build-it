package ifybi.rules.residents;

import ifybi.rules.Config;
import ifybi.rules.core.Dice;
import ifybi.rules.domain.Link;
import ifybi.rules.domain.NeedLevel;
import ifybi.rules.needs.NeedsRules;
import ifybi.rules.domain.Town;

/**
 * Desirability, Travel, and how many Households show up at dawn
 * (docs/mechanics/06-residents-and-jobs.md).
 */
public final class ArrivalRules {

    private ArrivalRules() {
    }

    /**
     * Travel from the road link: {@code far x lit}, 0.125 to 1.0. An unconnected
     * town counts {@code travel.unconnectedDistanceFactor} times its
     * straight-line distance and gets the unlit share.
     */
    public static double travel(Config c, Link link) {
        double distance;
        double litShare;
        if (link.connected() && link.length() != null) {
            distance = link.length();
            litShare = link.litShare() == null ? 0 : link.litShare();
        } else {
            distance = link.straightDistance() * c.d("travel.unconnectedDistanceFactor");
            litShare = 0;
        }
        double free = c.d("travel.freeDistance");
        double falloff = c.d("travel.falloff");
        double farMin = c.d("travel.farMin");
        double far = Math.min(1.0, Math.max(farMin, 1 - (distance - free) / falloff));
        double lit = c.d("travel.litBase") + c.d("travel.litWeight") * clamp01(litShare);
        return far * lit;
    }

    /**
     * Desirability, 0.5 to 2.0:
     * {@code 0.5 + 1.5 x (0.6 x needs + 0.4 x score)}, where {@code needs} is the
     * lower of Safety and Provisions as a 0-to-1 share and {@code score} is the
     * live Score over 100.
     */
    public static double desirability(Config c, Town town) {
        double safety = clamp01(town.needs().safety() / 100.0);
        double provisions = clamp01(NeedsRules.provisionsScore(c, town) / 100.0);
        double needs = Math.min(safety, provisions);
        double score = clamp01(town.score().total() / 100.0);
        double min = c.d("desirability.min");
        double span = c.d("desirability.max") - min;
        return min + span * (c.d("desirability.needsWeight") * needs
                + c.d("desirability.scoreWeight") * score);
    }

    /**
     * Expected arrivals in Households before the market caps them:
     * {@code desirability x travel / time.daysPerWeek}, because 06 states the
     * expectation per week (docs/sim/findings.md F2). Zero if any basic need is
     * red or the Border is breached; halved below yellow on any need.
     */
    public static double expectedArrivals(Config c, Town town) {
        if (town.claim().breached()) {
            return 0;
        }
        NeedLevel worst = NeedsRules.worstLevel(c, town);
        if (worst == NeedLevel.RED) {
            return 0;
        }
        // 06 reads the expectation per WEEK: desirability x travel / 7 per dawn.
        double expected = desirability(c, town) * travel(c, town.link())
                * c.d("arrivals.rate") / c.d("time.daysPerWeek");
        if (worst == NeedLevel.YELLOW) {
            expected *= c.d("arrivals.yellowFactor");
        }
        return expected;
    }

    /**
     * The whole number of Households arriving this dawn: the integer part, plus
     * the fractional part with that probability.
     */
    public static int arrivals(Config c, Dice dice, Town town) {
        return dice.wholeOrFraction(expectedArrivals(c, town));
    }

    /** Members the Tier still allows; every member counts, children included. */
    public static int residentHeadroom(Config c, Town town) {
        return Math.max(0, town.tier().residentCap(c) - town.residentCount());
    }

    private static double clamp01(double v) {
        return Math.min(1, Math.max(0, v));
    }
}
