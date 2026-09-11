package ifybi.rules.sim;

import ifybi.rules.Config;
import ifybi.rules.domain.HouseholdShape;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import ifybi.rules.tiers.TierRules;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Scenario (b): the Tier ladder. Days to each promotion for a diligent player who
 * adds a certified House and Workplace every N dawns, for an idle one, and
 * whether families make the Resident thresholds trivial.
 */
public final class TierLadderScenario implements Scenario {

    private final int dawns;

    public TierLadderScenario(int dawns) {
        this.dawns = dawns;
    }

    @Override
    public String id() {
        return "tiers";
    }

    @Override
    public String title() {
        return "(b) The Tier ladder";
    }

    @Override
    public String run(Config cfg, long seed) {
        StringBuilder sb = new StringBuilder();
        sb.append("Both players start with two Houses and a Workplace, all built to the best\n")
                .append("Grade the Tier allows. The diligent owner certifies one more building\n")
                .append("every N dawns; the idle one stops. Both are close to a hub on a lit\n")
                .append("road, with Safety 90 and a stocked Granary, so only building work and\n")
                .append("the charter fee stand between them and a promotion.\n\n");

        Md ladder = new Md("Player", "Village", "Town", "City", "Residents at end",
                "Tier at end");
        for (int every : new int[] {3, 5, 10}) {
            Run r = run(cfg, seed, every);
            ladder.row("diligent, 1 building / " + every + " dawns",
                    day(r.promotions, Tier.VILLAGE), day(r.promotions, Tier.TOWN),
                    day(r.promotions, Tier.CITY), r.residents, r.tier.key());
        }
        Run idle = run(cfg, seed, 0);
        ladder.row("idle, 3 buildings then nothing", day(idle.promotions, Tier.VILLAGE),
                day(idle.promotions, Tier.TOWN), day(idle.promotions, Tier.CITY),
                idle.residents, idle.tier.key());
        sb.append(ladder).append('\n');

        sb.append("**Do families make the Resident thresholds trivial?**\n\n")
                .append("The same diligent run with the mix forced to one shape.\n\n");
        Md mixes = new Md("Mix", "Mean members per Household", "Village", "Town", "City",
                "Residents at end");
        for (HouseholdShape shape : HouseholdShape.values()) {
            Config forced = forceShape(cfg, shape);
            Run r = run(forced, seed, 5);
            mixes.row("all " + shape.key(), shape.members(), day(r.promotions, Tier.VILLAGE),
                    day(r.promotions, Tier.TOWN), day(r.promotions, Tier.CITY), r.residents);
        }
        Run mixed = run(cfg, seed, 5);
        mixes.row("configured mix", Md.n(meanMembers(cfg)), day(mixed.promotions, Tier.VILLAGE),
                day(mixed.promotions, Tier.TOWN), day(mixed.promotions, Tier.CITY),
                mixed.residents);
        sb.append(mixes).append('\n');
        return sb.toString();
    }

    private static double meanMembers(Config cfg) {
        double sum = 0;
        double weight = 0;
        for (HouseholdShape s : HouseholdShape.values()) {
            double w = cfg.d("households.mix." + s.key());
            sum += w * s.members();
            weight += w;
        }
        return weight == 0 ? 0 : sum / weight;
    }

    private static Config forceShape(Config cfg, HouseholdShape only) {
        Map<String, String> m = new LinkedHashMap<>();
        for (HouseholdShape s : HouseholdShape.values()) {
            m.put("households.mix." + s.key(), s == only ? "1.0" : "0.0");
        }
        return cfg.with(m);
    }

    private Run run(Config cfg, long seed, int buildEvery) {
        World world = new World(cfg, seed);
        world.autoPromote(true);
        UUID id = Setup.goodTown(world, "Ladder", 60, 60);

        // Two Houses and a Workplace: what both players start with, well inside
        // the Hamlet Building cap of " + cfg.i("tiers.hamlet.buildingCap") + ".
        world.addHouse(id, 5, 4, 0.5);
        world.addHouse(id, 5, 4, 0.5);
        world.addWorkplace(id, JobKind.QUARRIER, 5,
                ifybi.rules.inspector.WageRules.workplaceCapacity(cfg, 5));

        Map<Tier, Integer> promotions = new LinkedHashMap<>();
        Tier seen = Tier.HAMLET;
        boolean schoolBuilt = false;
        for (int d = 0; d < dawns; d++) {
            world.dawn();
            Town t = world.town(id);
            if (t.tier() != seen) {
                seen = t.tier();
                promotions.putIfAbsent(seen, world.day());
            }
            if (!schoolBuilt && t.tier().atLeast(Tier.VILLAGE)) {
                // Families need School places, and the Teacher is a Village Job.
                world.addSchool(id, 3, 2, 12);
                schoolBuilt = true;
            }
            if (buildEvery > 0 && world.day() % buildEvery == 0) {
                CompetitionScenario.develop(world, id, 5, 5, 0.5);
            }
        }
        Town end = world.town(id);
        return new Run(promotions, end.residentCount(), end.tier(),
                TierRules.check(cfg, end).unmet());
    }

    private static String day(Map<Tier, Integer> promotions, Tier tier) {
        Integer d = promotions.get(tier);
        return d == null ? "-" : String.valueOf(d);
    }

    private record Run(Map<Tier, Integer> promotions, int residents, Tier tier,
                       List<String> unmet) {
        Run {
            promotions = new LinkedHashMap<>(promotions);
            unmet = new ArrayList<>(unmet);
        }
    }
}
