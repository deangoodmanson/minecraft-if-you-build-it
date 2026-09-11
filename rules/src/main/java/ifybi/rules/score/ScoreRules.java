package ifybi.rules.score;

import ifybi.rules.Config;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Resident;
import ifybi.rules.domain.RoadQuality;
import ifybi.rules.domain.Score;
import ifybi.rules.domain.Town;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The live Score: four dimensions recomputed each dawn from simple inputs, and
 * beauty from the last Visit (docs/mechanics/08-reviewer-and-scoring.md).
 *
 * <p>The Roads inputs are the four shares the reader measures and a simulator
 * scenario states; everything else is read off the Town's own records.
 */
public final class ScoreRules {

    private ScoreRules() {
    }

    /** Mean Safety over the samples held, the last {@code needs.history.days} dawns. */
    public static double safetyDimension(Town town) {
        return clamp100(town.needs().meanSafety());
    }

    /** Connectivity 40%, lit 30%, width 15%, continuity 15%. */
    public static double roadsDimension(Config c, RoadQuality r) {
        return clamp100(100 * (c.d("score.roads.connectivity") * r.connectivity()
                + c.d("score.roads.lit") * r.lit()
                + c.d("score.roads.width") * r.width()
                + c.d("score.roads.continuity") * r.continuity()));
    }

    /**
     * Mean House Grade against the Tier max 60%, Houses <em>let</em> 40%.
     *
     * <p>Not beds filled: a Household takes a whole House whatever its size, so
     * counting beds punished a town for building family-sized Houses and capped
     * the dimension near 73 (docs/sim/findings.md F10).
     */
    public static double housingDimension(Config c, Town town) {
        List<Plot> houses = town.housePlots().stream().filter(Plot::certified).toList();
        if (houses.isEmpty()) {
            return 0;
        }
        double gradeSum = 0;
        int let = 0;
        for (Plot h : houses) {
            gradeSum += h.grade();
            if (h.lease() != null && h.lease().held()) {
                let++;
            }
        }
        double meanGrade = gradeSum / houses.size();
        double gradeShare = clamp01(meanGrade / town.tier().maxHouseGrade(c));
        double letShare = clamp01((double) let / houses.size());
        return clamp100(100 * (c.d("score.housing.meanGrade") * gradeShare
                + c.d("score.housing.housesLet") * letShare));
    }

    /** Mean Workplace Grade 40%, workers employed 40%, job diversity 20%. */
    public static double workDimension(Config c, Town town) {
        List<Plot> places = new ArrayList<>();
        places.addAll(town.workplacePlots().stream().filter(Plot::certified).toList());
        places.addAll(town.minePlots().stream().filter(Plot::certified).toList());
        if (places.isEmpty()) {
            return 0;
        }
        double gradeSum = 0;
        Set<JobKind> jobs = EnumSet.noneOf(JobKind.class);
        for (Plot p : places) {
            gradeSum += p.grade();
            if (p.job() != null) {
                jobs.add(p.job());
            }
        }
        double gradeShare = clamp01(gradeSum / places.size() / 5.0);

        List<Resident> workers = town.workers();
        double employed = workers.isEmpty()
                ? 0
                : clamp01((double) workers.stream().filter(Resident::employed).count()
                        / workers.size());
        double diversity = clamp01((double) jobs.size() / c.d("score.work.diversityTarget"));
        return clamp100(100 * (c.d("score.work.meanGrade") * gradeShare
                + c.d("score.work.employed") * employed
                + c.d("score.work.diversity") * diversity));
    }

    /**
     * Free Job places in the town: certified, connected, unlocked Workplaces and
     * mines with capacity nobody is filling. <b>Jobs, not beds, cap a town</b>: a
     * Household arrives only if its worker can find work, so a town short of Jobs
     * sees its open Leases go untaken (06, "Arrivals"; docs/sim/findings.md F15).
     */
    public static int freeJobs(Config c, Town town, int today) {
        Map<UUID, Integer> taken = new LinkedHashMap<>();
        for (Resident r : town.residents().values()) {
            if (r.isWorker() && r.workplace() != null) {
                taken.merge(r.workplace(), 1, Integer::sum);
            }
        }
        int free = 0;
        for (Plot p : town.plots().values()) {
            if (!p.employs() || !p.operating(today) || !p.connected() || p.job() == null) {
                continue;
            }
            if (!town.tier().atLeast(p.job().unlocksAt(c))) {
                continue;
            }
            free += Math.max(0, p.capacity() - taken.getOrDefault(p.id(), 0));
        }
        return free;
    }

    /** Leases standing open and lettable: certified, appraised, nobody in them. */
    public static int openLeases(Town town, int today) {
        int open = 0;
        for (Plot p : town.housePlots()) {
            if (!p.operating(today) || p.lease() == null || p.lease().held()) {
                continue;
            }
            if (p.appraisal() == null || p.appraisal().appraisedOn() == null) {
                continue;
            }
            open++;
        }
        return open;
    }

    /** The whole live Score. Beauty is whatever the last Visit found. */
    public static Score compute(Config c, Town town) {
        double safety = safetyDimension(town);
        double roads = roadsDimension(c, town.roads());
        double housing = housingDimension(c, town);
        double work = workDimension(c, town);
        double beauty = clamp100(town.beauty());

        double ws = c.d("score.weight.safety");
        double wr = c.d("score.weight.roads");
        double wh = c.d("score.weight.housing");
        double ww = c.d("score.weight.work");
        double wb = c.d("score.weight.beauty");
        double total = (safety * ws + roads * wr + housing * wh + work * ww + beauty * wb)
                / (ws + wr + wh + ww + wb);

        return new Score(safety, roads, housing, work, beauty, clamp100(total),
                lowestThree(c, town, safety, roads, housing, work, beauty));
    }

    /**
     * The beauty dimension takes each Visit at half weight against the standing
     * value; the first Visit is taken whole.
     */
    public static double blendBeauty(Config c, double standing, double judged,
                                     boolean firstVisit) {
        if (firstVisit) {
            return clamp100(judged);
        }
        double blend = c.d("score.beauty.blend");
        return clamp100(standing * (1 - blend) + clamp100(judged) * blend);
    }

    /** {@code review.intervalDays}, never below the floor of 14. */
    public static int reviewIntervalDays(Config c) {
        return Math.max(c.i("review.intervalDays"), c.i("review.intervalDaysFloor"));
    }

    /**
     * The three lowest measurable items, in words (08, "The written Review").
     * Where a dimension has a measurable behind it, the words name the measure
     * rather than the number: a town whose open Leases outnumber its free Jobs
     * reads "Work: 6 Houses open, 0 Jobs free", because that town is short of
     * Workplaces and not of Houses (docs/sim/findings.md F15).
     */
    private static List<String> lowestThree(Config c, Town town, double safety, double roads,
                                            double housing, double work, double beauty) {
        record Dim(String name, double value) {
        }
        List<Dim> dims = new ArrayList<>(List.of(
                new Dim("Safety", safety), new Dim("Roads", roads), new Dim("Housing", housing),
                new Dim("Work", work), new Dim("Beauty", beauty)));
        dims.sort((a, b) -> Double.compare(a.value(), b.value()));
        int today = town.lastDawn();
        int free = freeJobs(c, town, today);
        int open = openLeases(town, today);
        List<String> out = new ArrayList<>(3);
        for (int i = 0; i < 3 && i < dims.size(); i++) {
            Dim d = dims.get(i);
            if (d.name().equals("Work") && open > free) {
                out.add(String.format("Work: %d Houses open, %d Jobs free", open, free));
            } else {
                out.add(String.format("%s %.0f", d.name(), d.value()));
            }
        }
        return out;
    }

    private static double clamp01(double v) {
        return Math.min(1, Math.max(0, v));
    }

    private static double clamp100(double v) {
        return Math.min(100, Math.max(0, v));
    }
}
