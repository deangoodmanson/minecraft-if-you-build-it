package ifybi.rules.tiers;

import ifybi.rules.Config;
import ifybi.rules.domain.Certification;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Ledger;
import ifybi.rules.domain.Link;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Score;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import ifybi.rules.structures.RoadReport;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The progression curve: what a Tier asks for and what it costs
 * (docs/mechanics/09-charter-tiers.md).
 *
 * <p>The road link is a boolean here plus a length and a lit share the Town's
 * {@link ifybi.rules.domain.Link} carries; the geometry search is the reader's
 * (ADR-0005), so nothing in this class walks a road.
 */
public final class TierRules {

    private TierRules() {
    }

    /** Every requirement for the next Tier, each met or unmet, in words. */
    public static Check check(Config c, Town town) {
        Tier next = town.tier().next();
        if (next == null) {
            return new Check(null, List.of("Already a City"), 0, "");
        }
        String k = "promote." + next.key() + ".";
        List<String> unmet = new ArrayList<>();

        int residents = town.residentCount();
        int needResidents = c.i(k + "residents");
        if (residents < needResidents) {
            unmet.add("Residents: " + residents + " of " + needResidents);
        }

        int greenDays = c.i(k + "basicsGreenDays");
        if (town.greenDays() < greenDays) {
            unmet.add("Basics green for " + town.greenDays() + " of " + greenDays + " days");
        }

        List<Plot> places = new ArrayList<>();
        places.addAll(town.workplacePlots().stream().filter(Plot::certified).toList());
        places.addAll(town.minePlots().stream().filter(Plot::certified).toList());
        int needPlaces = c.i(k + "workplaces");
        if (places.size() < needPlaces) {
            unmet.add("Workplaces: " + places.size() + " certified of " + needPlaces);
        }
        Set<JobKind> jobs = EnumSet.noneOf(JobKind.class);
        for (Plot p : places) {
            if (p.job() != null) {
                jobs.add(p.job());
            }
        }
        int needJobs = c.i(k + "jobTypes");
        if (jobs.size() < needJobs) {
            unmet.add("Job types: " + jobs.size() + " of " + needJobs);
        }

        double needConnectivity = c.d(k + "roadConnectivity");
        if (town.roads().connectivity() < needConnectivity - 1e-9) {
            unmet.add(String.format("Roads connected: %.0f%% of %.0f%%",
                    town.roads().connectivity() * 100, needConnectivity * 100));
        }
        double needLit = c.d(k + "roadLit");
        if (town.roads().lit() < needLit - 1e-9) {
            unmet.add(String.format("Roads lit: %.0f%% of %.0f%%",
                    town.roads().lit() * 100, needLit * 100));
        }
        double needWidth = c.d(k + "roadWidth");
        if (town.roads().width() < needWidth - 1e-9) {
            unmet.add(String.format("Road width: %.0f%% of %.0f%%",
                    town.roads().width() * 100, needWidth * 100));
        }

        if (c.bool(k + "linkRequired") && !town.link().connected()) {
            unmet.add("No road link; road ends at " + town.link().straightDistance() + " blocks");
        }

        double needGrade = c.d(k + "meanHouseGrade");
        if (needGrade > 0) {
            double mean = meanHouseGrade(town);
            if (mean < needGrade - 1e-9) {
                unmet.add(String.format("Mean House Grade %.2f of %.2f", mean, needGrade));
            }
        }

        double needScore = c.d(k + "score");
        if (town.score().total() < needScore - 1e-9) {
            unmet.add(String.format("Score %.0f of %.0f", town.score().total(), needScore));
        }

        return new Check(next, List.copyOf(unmet), feeMarks(c, next), c.str(k + "feeMaterials"));
    }

    public static double meanHouseGrade(Town town) {
        List<Plot> houses = town.housePlots().stream().filter(Plot::certified).toList();
        if (houses.isEmpty()) {
            return 0;
        }
        double sum = 0;
        for (Plot h : houses) {
            sum += h.grade();
        }
        return sum / houses.size();
    }

    /**
     * Every unmet promotion requirement for the next Tier, in words (09, the
     * ladder and the promotion requirements table), each requirement its own
     * line except Workplaces and Job types, which are one line because the
     * table states them as one cell. Unlike {@link #check}, which reads every
     * input off the Town itself, this takes the road measure, the live Score,
     * and the certified Houses' stamps explicitly — what a caller already holds
     * after a dawn, without asking this class to know where a RoadReport or a
     * Score comes from.
     */
    public static List<String> unmet(Config cfg, Town town, RoadReport roads, Score score,
                                      List<Certification> houses, Link link) {
        Tier next = town.tier().next();
        if (next == null) {
            return List.of("Already a City");
        }
        String k = "promote." + next.key() + ".";
        List<String> out = new ArrayList<>();

        int residents = town.residentCount();
        int needResidents = cfg.i(k + "residents");
        if (residents < needResidents) {
            out.add("Residents: " + residents + " of " + needResidents);
        }

        int greenDays = cfg.i(k + "basicsGreenDays");
        if (town.greenDays() < greenDays) {
            out.add("Basics green for " + town.greenDays() + " of " + greenDays + " days");
        }

        List<Plot> places = new ArrayList<>();
        places.addAll(town.workplacePlots().stream().filter(Plot::certified).toList());
        places.addAll(town.minePlots().stream().filter(Plot::certified).toList());
        int needPlaces = cfg.i(k + "workplaces");
        Set<JobKind> jobs = EnumSet.noneOf(JobKind.class);
        for (Plot p : places) {
            if (p.job() != null) {
                jobs.add(p.job());
            }
        }
        int needJobs = cfg.i(k + "jobTypes");
        if (places.size() < needPlaces || jobs.size() < needJobs) {
            out.add(String.format("Workplaces: %d certified of %d, %d Job type%s of %d",
                    places.size(), needPlaces, jobs.size(), jobs.size() == 1 ? "" : "s",
                    needJobs));
        }

        double needConnectivity = cfg.d(k + "roadConnectivity");
        if (roads.quality().connectivity() < needConnectivity - 1e-9) {
            out.add(String.format("Roads: %.0f%% connected of %.0f%%",
                    roads.quality().connectivity() * 100, needConnectivity * 100));
        }
        double needLit = cfg.d(k + "roadLit");
        if (needLit > 0 && roads.quality().lit() < needLit - 1e-9) {
            out.add(String.format("Roads: %.0f%% lit of %.0f%%",
                    roads.quality().lit() * 100, needLit * 100));
        }
        double needWidth = cfg.d(k + "roadWidth");
        if (needWidth > 0 && roads.quality().width() < needWidth - 1e-9) {
            out.add(String.format("Roads: %.0f%% wide of %.0f%%",
                    roads.quality().width() * 100, needWidth * 100));
        }

        if (cfg.bool(k + "linkRequired") && !link.connected()) {
            String where = link.endsAt() == null ? "nowhere yet found" : link.endsAt().text();
            out.add("Road link: none; the road ends at " + where);
        }

        double needGrade = cfg.d(k + "meanHouseGrade");
        if (needGrade > 0) {
            double mean = houses.isEmpty() ? 0
                    : houses.stream().mapToInt(Certification::grade).average().orElse(0);
            if (mean < needGrade - 1e-9) {
                out.add(String.format("Housing: mean Grade %.1f of %.1f", mean, needGrade));
            }
        }

        double needScore = cfg.d(k + "score");
        if (score.total() < needScore - 1e-9) {
            out.add(String.format("Score: %.0f of %.0f", score.total(), needScore));
        }

        return List.copyOf(out);
    }

    /**
     * The charter fee in marks, derived: {@code tiers.feeDays} of the current
     * Tier's ceiling, rounded to whole currency items (09, 12).
     */
    public static double feeMarks(Config c, Tier reaching) {
        return ifybi.rules.economy.Economy.charterFeeMarks(c, reaching);
    }

    /** The same fee in whole currency items, which is how 09 states it. */
    public static long feeUnits(Config c, Tier reaching) {
        return ifybi.rules.economy.Economy.charterFeeUnits(c, reaching);
    }

    /** True when the town can pay the fee from the chest and the ledger together. */
    public static boolean canPayFee(Config c, Town town, Tier reaching) {
        return town.ledger().spendableMarks(c.d("currency.marksPerUnit"))
                >= feeMarks(c, reaching) - 1e-9;
    }

    /**
     * Promote: deduct the fee from the ledger and the chest together, raise the
     * Tier, and grow the Claim to the new cap. Tiers never decrease, so this is
     * the only mover of {@code Town.tier}.
     */
    public static Town promote(Config c, Town town, Tier reaching) {
        double fee = feeMarks(c, reaching);
        double peg = c.d("currency.marksPerUnit");
        Ledger led = town.ledger();
        double owed = fee - led.marks();
        long unitsTaken = 0;
        double marks = led.marks();
        if (owed > 0) {
            unitsTaken = (long) Math.ceil(owed / peg);
            unitsTaken = Math.min(unitsTaken, led.treasuryUnits());
            marks = led.marks() + unitsTaken * peg - fee;
        } else {
            marks = led.marks() - fee;
        }
        Ledger after = led.withMarks(marks).withTreasury(led.treasuryUnits() - unitsTaken);
        return town.withLedger(after)
                .withTier(reaching)
                .withClaim(town.claim().withArea(
                        Math.min(town.claim().area(), reaching.claimArea(c))));
    }

    /**
     * The charter fee to leave {@code current} for the next Tier: the currency
     * part in marks, derived from the anchors ({@link #feeMarks}), and the
     * literal build materials from {@code promote.<next>.feeMaterials} (09,
     * "The charter fee is derived").
     */
    public static Fee fee(Config cfg, Tier current) {
        Tier next = current.next();
        if (next == null) {
            return new Fee(0, "");
        }
        return new Fee(feeMarks(cfg, next), cfg.str("promote." + next.key() + ".feeMaterials"));
    }

    /**
     * Promote to the next Tier at {@code today}: deduct the fee, raise the
     * Tier, and grow the Claim, exactly as {@link #promote(Config, Town, Tier)}
     * does. The search box, rent column, and Building cap are config lookups by
     * Tier ({@link Tier#searchBox}, {@link Tier#buildingCap}, [04]'s rent
     * table), so nothing on the Town record changes for them; the only other
     * change is that a promotion Visit resets the review interval (08, "a
     * promotion Visit... resets the interval"), so the next Visit is freshly
     * scheduled from {@code today} rather than wherever it was due before.
     */
    public static Town promote(Config cfg, Town town, int today) {
        Tier next = town.tier().next();
        if (next == null) {
            return town;
        }
        return promote(cfg, town, next).withNextVisitOn(null);
    }

    /** The charter fee: marks from the anchors, and the literal build materials. */
    public record Fee(double marks, String materials) {
    }

    /** The requirements for the next Tier and what it costs. */
    public record Check(Tier next, List<String> unmet, double feeMarks, String feeMaterials) {

        public Check {
            unmet = List.copyOf(unmet);
        }

        public boolean passes() {
            return next != null && unmet.isEmpty();
        }
    }
}
