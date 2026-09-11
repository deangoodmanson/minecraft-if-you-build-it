package ifybi.rules.needs;

import ifybi.rules.Config;
import ifybi.rules.domain.NeedLevel;
import ifybi.rules.domain.Needs;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Resident;
import ifybi.rules.domain.Town;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Safety, Provisions, and Shelter as living scores, and the distress clock
 * (docs/mechanics/07-basic-needs.md).
 *
 * <p>Food is hunger points only here: any edible item counts at its vanilla
 * nutrition value, and the rules never see items. The Granary is a number of
 * hunger points that a scenario tops up.
 */
public final class NeedsRules {

    private NeedsRules() {
    }

    /** Hunger points the town eats each dawn: adults full, children half. */
    public static double dailyConsumption(Config c, Town town) {
        double adult = c.d("needs.food.adultPerDay");
        double child = c.d("needs.food.childPerDay");
        double total = 0;
        for (Resident r : town.residents().values()) {
            total += r.isChild() ? child : adult;
        }
        return total;
    }

    /** Days of reserve: hunger points in stock over daily consumption. */
    public static double provisionsDays(Config c, Town town) {
        double use = dailyConsumption(c, town);
        if (use <= 0) {
            return c.d("needs.provisions.greenDays");
        }
        return town.needs().granaryHungerPoints() / use;
    }

    /**
     * Provisions as a 0-to-100 score, for Desirability, which mixes it with
     * Safety. Days of reserve over the green threshold, capped at 100.
     *
     * <p>The doc writes {@code needs = min(safety, provisions) / 100} with Safety
     * on 0..100 and Provisions in days; this is the normalisation that makes the
     * two comparable. See docs/sim/findings.md.
     */
    public static double provisionsScore(Config c, Town town) {
        double green = c.d("needs.provisions.greenDays");
        return Math.min(100, provisionsDays(c, town) / green * 100);
    }

    public static NeedLevel safetyLevel(Config c, double safety) {
        if (safety >= c.d("needs.safety.greenScore")) {
            return NeedLevel.GREEN;
        }
        return safety >= c.d("needs.safety.yellowScore") ? NeedLevel.YELLOW : NeedLevel.RED;
    }

    public static NeedLevel provisionsLevel(Config c, double days) {
        if (days >= c.d("needs.provisions.greenDays")) {
            return NeedLevel.GREEN;
        }
        return days >= c.d("needs.provisions.yellowDays") ? NeedLevel.YELLOW : NeedLevel.RED;
    }

    public static NeedLevel shelterLevel(Config c, double shelter) {
        if (shelter >= c.d("needs.shelter.greenScore")) {
            return NeedLevel.GREEN;
        }
        return shelter >= c.d("needs.shelter.yellowScore") ? NeedLevel.YELLOW : NeedLevel.RED;
    }

    /** The worst of the three; the gate on arrivals. */
    public static NeedLevel worstLevel(Config c, Town town) {
        NeedLevel worst = safetyLevel(c, town.needs().safety());
        NeedLevel p = provisionsLevel(c, provisionsDays(c, town));
        NeedLevel s = shelterLevel(c, town.needs().shelter());
        for (NeedLevel l : List.of(p, s)) {
            if (l.ordinal() > worst.ordinal()) {
                worst = l;
            }
        }
        return worst;
    }

    /**
     * Shelter: the share of Residents whose Lease is certified and not under
     * notice, as a 0-to-100 score.
     */
    public static double shelter(Town town, int today) {
        if (town.residents().isEmpty()) {
            return 100;
        }
        int sheltered = 0;
        for (Resident r : town.residents().values()) {
            Plot p = town.plots().get(r.lease());
            if (p != null && p.operating(today)) {
                sheltered++;
            }
        }
        return 100.0 * sheltered / town.residents().size();
    }

    /**
     * Safety from the world measures and the standing incident penalties (07,
     * "Safety"). The reader supplies the shares; a scenario states them.
     */
    public static double safety(Config c, double spawnableShare, double darkRoadShare,
                                int hostileMobs, boolean breached, double incidentPenalty) {
        double s = 100;
        s -= c.d("needs.safety.spawnableWeight") * clamp01(spawnableShare);
        s -= c.d("needs.safety.darkRoadWeight") * clamp01(darkRoadShare);
        s -= c.d("needs.safety.mobsWeight")
                * Math.min(1.0, hostileMobs / c.d("needs.safety.mobsPerFullPenalty"));
        if (breached) {
            s -= c.d("needs.safety.breachPenalty");
        }
        s -= incidentPenalty;
        return Math.min(100, Math.max(0, s));
    }

    /**
     * Eat at dawn. Households are fed in order of arrival, so an underfed town
     * loses its newest people first; a Resident the Granary cannot feed has its
     * hungry clock advanced and its Household leaves at
     * {@code needs.hungryLeaveDays}.
     */
    public static Feeding feed(Config c, Town town) {
        double adult = c.d("needs.food.adultPerDay");
        double child = c.d("needs.food.childPerDay");
        double stock = town.needs().granaryHungerPoints();

        List<Resident> byArrival = new ArrayList<>(town.residents().values());
        byArrival.sort((a, b) -> {
            int cmp = Integer.compare(a.arrivedOn(), b.arrivedOn());
            return cmp != 0 ? cmp : a.id().compareTo(b.id());
        });

        Map<UUID, Resident> updated = new LinkedHashMap<>(town.residents());
        // One entry per Household, however many of its members went hungry: any
        // reason a Resident leaves takes its whole Household with it (06).
        Set<UUID> starving = new LinkedHashSet<>();
        int leaveAt = c.i("needs.hungryLeaveDays");
        for (Resident r : byArrival) {
            double want = r.isChild() ? child : adult;
            Resident out;
            if (stock >= want) {
                stock -= want;
                out = r.withHungryDays(0);
            } else {
                out = r.withHungryDays(r.hungryDays() + 1);
                if (out.hungryDays() >= leaveAt) {
                    starving.add(out.household());
                }
            }
            updated.put(out.id(), out);
        }
        Needs needs = town.needs().withGranary(stock);
        return new Feeding(town.withResidents(updated).withNeeds(needs),
                List.copyOf(starving));
    }

    /**
     * Advance the distress clocks. A town in distress prices from the Hamlet
     * column and its Tier benefits are suspended until every need is back to at
     * least yellow; Tiers are never lost.
     */
    public static Town advanceDistress(Config c, Town town, int today) {
        NeedLevel worst = worstLevel(c, town);
        int green = worst == NeedLevel.GREEN ? town.greenDays() + 1 : 0;
        int red = worst == NeedLevel.RED ? town.redDays() + 1 : 0;
        Integer distressSince = town.distressSince();
        if (red >= c.i("needs.distressDays")) {
            if (distressSince == null) {
                distressSince = today;
            }
        } else if (worst.atLeastYellow()) {
            distressSince = null;
        }
        return town.withClocks(green, red, distressSince);
    }

    /** Under red Safety, this share of Residents leave each dawn. */
    public static double redSafetyExodusShare(Config c) {
        return c.d("needs.safety.redExodusShare");
    }

    private static double clamp01(double v) {
        return Math.min(1, Math.max(0, v));
    }

    /** The town after feeding, and the Households the Granary starved out. */
    public record Feeding(Town town, List<UUID> starvedHouseholds) {
    }
}
