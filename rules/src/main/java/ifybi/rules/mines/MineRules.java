package ifybi.rules.mines;

import ifybi.rules.Config;
import ifybi.rules.core.Effect;
import ifybi.rules.domain.NoticeKind;
import ifybi.rules.domain.OreMine;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Product;
import ifybi.rules.domain.Tier;
import ifybi.rules.economy.Economy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Sweeping an abstract field (docs/mechanics/13-mines.md).
 *
 * <p>No chunks. The field is a number of columns times the band's levels, of
 * which some share is solid rock, with a product share of that rock the scenario
 * supplies. <b>Only rock counts:</b> air, water, lava and cave space cost a
 * worker nothing to pass, so the dig rate is rock swept and the field's life is
 * the rock it holds. Sweeping counts rock off it and delivers what the density
 * says was in it; when no rock is left the mine halts as exhausted.
 */
public final class MineRules {

    private MineRules() {
    }

    /** Levels in the band: {@code mines.bandBelow} + {@code mines.bandAbove} + the line itself. */
    public static int bandLevels(Config c) {
        return c.i("mines.bandBelow") + c.i("mines.bandAbove") + 1;
    }

    /**
     * Blocks of <em>rock</em> swept per day: the Tier's dig rate, scaled by the
     * mine's Grade because a better-laid-out mine digs faster, times the workers
     * on staff (13, "Dig rate"; docs/sim/findings.md F5, F6, F14).
     */
    public static long digPerDay(Config c, Tier tier, int grade, int workers) {
        return (long) Math.floor(Economy.digRate(c, tier, grade)) * Math.max(0, workers);
    }

    /** The same at Grade 3, for callers that do not know the mine's Grade. */
    public static long digPerDay(Config c, Tier tier, int workers) {
        return digPerDay(c, tier, 3, workers);
    }

    /**
     * The rock a field holds: the band's whole volume times the share of it that
     * is solid. This is the number the survey reports and the mine's whole life
     * (15, "The survey"). A band through sky or sea is a short mine.
     */
    public static long rockBlocks(Config c, long fieldColumns, double rockShare) {
        double share = Math.min(1, Math.max(0, rockShare));
        return Math.round(fieldColumns * (double) bandLevels(c) * share);
    }

    /**
     * One dawn's sweep. Delivers the product the swept rock held: ores whole,
     * stone and deepslate at {@code mines.recovery}, everything scaled by the
     * derived output boost and {@code mines.outputMultiplier}.
     *
     * @param outputRoomBlocks room in the Output chest; a full chest loses the
     *                         day's product and posts a notice
     */
    public static Sweep sweep(Config c, Tier tier, Product product, OreMine mine, int workers,
                              long outputRoomBlocks) {
        return sweep(c, tier, product, mine, 3, workers, outputRoomBlocks, null, null);
    }

    /** The same, at a stated mine Grade. */
    public static Sweep sweep(Config c, Tier tier, Product product, OreMine mine, int grade,
                              int workers, long outputRoomBlocks) {
        return sweep(c, tier, product, mine, grade, workers, outputRoomBlocks, null, null);
    }

    /** The same, naming the Town and the mine so the Effects can be addressed. */
    public static Sweep sweep(Config c, Tier tier, Product product, OreMine mine, int workers,
                              long outputRoomBlocks, UUID town, UUID minePlot) {
        return sweep(c, tier, product, mine, 3, workers, outputRoomBlocks, town, minePlot);
    }

    /** The same, at a stated mine Grade. */
    public static Sweep sweep(Config c, Tier tier, Product product, OreMine mine, int grade,
                              int workers, long outputRoomBlocks, UUID town, UUID minePlot) {
        long remaining = mine.remaining();
        if (remaining <= 0) {
            return new Sweep(mine.withHalted(OreMine.HaltReason.EXHAUSTED), 0, 0, 0, true, false,
                    List.of());
        }
        long want = digPerDay(c, tier, grade, workers);
        long swept = Math.min(want, remaining);
        if (swept <= 0) {
            return new Sweep(mine, 0, 0, 0, false, false, List.of());
        }

        double yield = swept * mine.surveyDensity() * product.recovery(c)
                * product.itemsPerBlock(c) * Economy.outputBoost(c, product)
                * c.d("mines.outputMultiplier");
        long delivered = (long) Math.floor(yield);
        long lost = 0;
        boolean outputFull = false;
        if (delivered > outputRoomBlocks) {
            lost = delivered - outputRoomBlocks;
            delivered = Math.max(0, outputRoomBlocks);
            outputFull = true;
        }

        OreMine after = mine.withSwept(mine.sweptBlocks() + swept);
        boolean exhausted = after.remaining() <= 0;
        if (exhausted) {
            after = after.withHalted(OreMine.HaltReason.EXHAUSTED);
        } else if (outputFull) {
            after = after.withHalted(OreMine.HaltReason.OUTPUT_FULL);
        }
        List<Effect> effects = new ArrayList<>();
        if (town != null && delivered > 0) {
            effects.add(new Effect.DeliverProduct(town, minePlot, product.key(),
                    (int) delivered));
        }
        if (town != null && outputFull) {
            effects.add(new Effect.PostNotice(town, NoticeKind.OUTPUT_FULL,
                    "Output chest full; " + lost + " " + product.key() + " lost"));
        }
        if (town != null && exhausted) {
            effects.add(new Effect.PostNotice(town, NoticeKind.GROWTH_HALTED,
                    "The field is swept out; extend the shaft"));
        }
        return new Sweep(after, swept, delivered, lost, exhausted, outputFull,
                List.copyOf(effects));
    }

    /**
     * Worker-days of rock left in the field: what the survey quotes beside the
     * density, so the owner can read "the field holds 41,000 blocks of rock, 51
     * worker-days" (15, "The survey").
     */
    public static double workerDaysRemaining(Config c, Tier tier, int grade, OreMine mine) {
        long perWorker = digPerDay(c, tier, grade, 1);
        if (perWorker <= 0) {
            return Double.POSITIVE_INFINITY;
        }
        return (double) mine.remaining() / perWorker;
    }

    /** Dawns a field lasts at this staffing, ignoring output limits. */
    public static double dawnsRemaining(Config c, Tier tier, int grade, OreMine mine,
                                        int workers) {
        long perDay = digPerDay(c, tier, grade, workers);
        if (perDay <= 0) {
            return Double.POSITIVE_INFINITY;
        }
        return (double) mine.remaining() / perDay;
    }

    /** The same at Grade 3. */
    public static double dawnsRemaining(Config c, Tier tier, OreMine mine, int workers) {
        return dawnsRemaining(c, tier, 3, mine, workers);
    }

    /**
     * The Inspector's survey: the expected delivery per day at the current
     * staffing, from the product's share of the field's rock. Blunt on purpose;
     * it samples, it does not count.
     */
    public static double surveyPerDay(Config c, Tier tier, Product product, OreMine mine,
                                      int grade, int workers) {
        return digPerDay(c, tier, grade, workers) * mine.surveyDensity() * product.recovery(c)
                * product.itemsPerBlock(c) * Economy.outputBoost(c, product)
                * c.d("mines.outputMultiplier");
    }

    /** The same at Grade 3. */
    public static double surveyPerDay(Config c, Tier tier, Product product, OreMine mine,
                                      int workers) {
        return surveyPerDay(c, tier, product, mine, 3, workers);
    }

    /**
     * The survey's first number, as the report words it: "about 1 in N blocks of
     * rock here". The density <em>is</em> the share of rock now, because a sweep
     * only ever meets rock (15, "The survey"; docs/sim/densities.md).
     */
    public static long oneIn(double rockDensity) {
        return rockDensity <= 0 ? 0 : Math.round(1 / rockDensity);
    }

    /** The mark value of a day's delivery, for the surplus against the wage bill. */
    public static double deliveryMarks(Config c, Product product, long items) {
        return items * product.marks(c);
    }

    /** The wage bill for a mine's staff, in marks per day. */
    public static double wageBill(Plot minePlot, int workers) {
        return minePlot.effectiveWage() * Math.max(0, workers);
    }

    /** Mines a Tier allows in one town; a Hamlet allows none. */
    public static int minesAllowed(Config c, Tier tier) {
        return tier.minesPerTown(c);
    }

    /** Mines one sponsor may hold across every town. */
    public static int minesPerSponsor(Config c) {
        return c.i("mines.perSponsor");
    }

    /**
     * Whether a new mine is allowed, against both caps at once: the sponsor's
     * own count across every town, and the town's own count at its Tier
     * (13, "Cap"). The numbers are here so a fault can be worded; the wording
     * itself is the world's, not the rules'.
     */
    public static CapCheck capCheck(Config c, Tier tier, int sponsorMines, int townMines) {
        int sponsorLimit = minesPerSponsor(c);
        int townLimit = minesAllowed(c, tier);
        boolean allowed = sponsorMines < sponsorLimit && townMines < townLimit;
        return new CapCheck(allowed, sponsorMines, sponsorLimit, townMines, townLimit);
    }

    /**
     * @param allowed      both caps have room
     * @param sponsorMines the sponsor's mines across every town, before this one
     * @param sponsorLimit {@code mines.perSponsor}
     * @param townMines    this town's mines, before this one
     * @param townLimit    {@code mines.perTown.<tier>}
     */
    public record CapCheck(boolean allowed, int sponsorMines, int sponsorLimit, int townMines,
                           int townLimit) {
    }

    /** One dawn's sweep: the mine after it, what came up, and what to apply. */
    public record Sweep(
            OreMine mine,
            long sweptBlocks,
            long deliveredBlocks,
            long lostBlocks,
            boolean exhausted,
            boolean outputFull,
            List<Effect> effects) {

        public Sweep {
            effects = List.copyOf(effects);
        }
    }
}
