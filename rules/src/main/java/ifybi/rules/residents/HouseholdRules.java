package ifybi.rules.residents;

import ifybi.rules.Config;
import ifybi.rules.core.Dice;
import ifybi.rules.domain.Household;
import ifybi.rules.domain.HouseholdRole;
import ifybi.rules.domain.HouseholdShape;
import ifybi.rules.domain.Resident;
import ifybi.rules.domain.Town;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Household shapes drawn from {@code households.mix}, School places, and the
 * unschooled clock (docs/mechanics/06-residents-and-jobs.md).
 */
public final class HouseholdRules {

    private HouseholdRules() {
    }

    /** The configured mix, by shape. Shares are used as weights, so they need not sum to 1. */
    public static Map<HouseholdShape, Double> mix(Config c) {
        Map<HouseholdShape, Double> m = new EnumMap<>(HouseholdShape.class);
        for (HouseholdShape s : HouseholdShape.values()) {
            m.put(s, c.d("households.mix." + s.key()));
        }
        return m;
    }

    /**
     * Draw one shape from the mix, restricted to the shapes the town can house
     * today: a town with no free School place draws only singles and couples, so
     * a Hamlet never rolls a family it cannot house.
     */
    public static HouseholdShape draw(Config c, Dice dice, List<HouseholdShape> allowed) {
        if (allowed.isEmpty()) {
            return null;
        }
        Map<HouseholdShape, Double> mix = mix(c);
        List<Double> weights = new ArrayList<>(allowed.size());
        for (HouseholdShape s : allowed) {
            weights.add(mix.getOrDefault(s, 0.0));
        }
        int i = dice.weighted(weights);
        return i < 0 ? null : allowed.get(i);
    }

    /**
     * The shapes a town could take today: every shape whose members fit some open
     * Lease, and, for shapes with children, only where a School place is free.
     */
    public static List<HouseholdShape> shapesHousable(int largestOpenCapacity,
                                                      int freeSchoolPlaces) {
        List<HouseholdShape> out = new ArrayList<>();
        for (HouseholdShape s : HouseholdShape.values()) {
            if (s.members() > largestOpenCapacity) {
                continue;
            }
            if (s.children() > freeSchoolPlaces) {
                continue;
            }
            out.add(s);
        }
        return out;
    }

    /** School places a town offers: Teachers on staff times {@code school.classSize}. */
    public static int schoolPlaces(Config c, Town town) {
        int teachers = 0;
        for (Resident r : town.residents().values()) {
            if (r.job() == ifybi.rules.domain.JobKind.TEACHER && r.workplace() != null) {
                teachers++;
            }
        }
        return teachers * c.i("school.classSize");
    }

    /** Places not already held by a child. */
    public static int freeSchoolPlaces(Config c, Town town) {
        int taken = 0;
        for (Resident r : town.residents().values()) {
            if (r.isChild() && r.workplace() != null) {
                taken++;
            }
        }
        return Math.max(0, schoolPlaces(c, town) - taken);
    }

    /** A Household leaves at {@code households.unschooledLeaveDays} without places. */
    public static int unschooledLeaveDays(Config c) {
        return c.i("households.unschooledLeaveDays");
    }

    /** Build a Household and its Residents. Ids come from the caller so runs reproduce. */
    public static Made make(HouseholdShape shape, UUID householdId, List<UUID> residentIds,
                            UUID leasePlot, int day, String namePrefix) {
        List<HouseholdRole> roles = shape.roles();
        if (residentIds.size() != roles.size()) {
            throw new IllegalArgumentException("need " + roles.size() + " resident ids");
        }
        List<Resident> people = new ArrayList<>(roles.size());
        for (int i = 0; i < roles.size(); i++) {
            people.add(Resident.of(residentIds.get(i), namePrefix + "-" + i, householdId,
                    roles.get(i), leasePlot, day));
        }
        Household h = new Household(householdId, shape, leasePlot, List.copyOf(residentIds), day, 0);
        return new Made(h, List.copyOf(people));
    }

    /** A Household and the Residents that belong to it. */
    public record Made(Household household, List<Resident> residents) {
    }
}
