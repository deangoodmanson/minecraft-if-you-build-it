package ifybi.rules.support;

import ifybi.rules.agent.AgentRules;
import ifybi.rules.Config;
import ifybi.rules.domain.Certification;
import ifybi.rules.domain.Claim;
import ifybi.rules.domain.Household;
import ifybi.rules.domain.HouseholdShape;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Lease;
import ifybi.rules.domain.Link;
import ifybi.rules.domain.Needs;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Resident;
import ifybi.rules.domain.RoadQuality;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import ifybi.rules.inspector.RentRules;
import ifybi.rules.residents.HouseholdRules;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Small builders so a rule test is one call, not twenty lines of setup. */
public final class Towns {

    private Towns() {
    }

    public static Town hamlet(Config cfg) {
        return town(cfg, Tier.HAMLET);
    }

    public static Town town(Config cfg, Tier tier) {
        return Town.founded(UUID.randomUUID(), "Testing", 1,
                        Claim.sealed(tier.claimArea(cfg), 1),
                        Link.connected(400, 0.9, 1),
                        new RoadQuality(1, 1, 1, 1),
                        Needs.of(90, 1000, 100), 50)
                .withTier(tier);
    }

    /** A certified, appraised, priced House. */
    public static Plot house(Config cfg, Tier tier, int grade, int capacity, double price,
                             int appeal, int day) {
        int g = RentRules.certifiableGrade(cfg, tier, grade);
        Plot p = Plot.house(UUID.randomUUID(),
                Certification.house(g, capacity, RentRules.baseRange(cfg, tier, g), day),
                AgentRules.appraise(cfg, AgentRules.bookOnCertification(cfg, day), appeal,
                        day, ""));
        return p.withLease(Lease.priced(
                RentRules.effectiveRange(cfg, tier, g, appeal).clamp(price), day));
    }

    public static Plot workplace(Config cfg, JobKind job, int grade, int capacity, int day) {
        return Plot.workplace(UUID.randomUUID(), job,
                Certification.workplace(grade, capacity, day));
    }

    /** Move a Household into a House and give its worker a Job. */
    public static Town occupy(Config cfg, Town t, Plot house, HouseholdShape shape,
                              Plot workplace, int day) {
        UUID hid = UUID.randomUUID();
        List<UUID> ids = new java.util.ArrayList<>();
        for (int i = 0; i < shape.members(); i++) {
            ids.add(UUID.randomUUID());
        }
        HouseholdRules.Made made = HouseholdRules.make(shape, hid, ids, house.id(), day, "T");

        Map<UUID, Household> hs = new LinkedHashMap<>(t.households());
        hs.put(hid, made.household());
        Map<UUID, Resident> rs = new LinkedHashMap<>(t.residents());
        for (Resident r : made.residents()) {
            rs.put(r.id(), r.isWorker() && workplace != null
                    ? r.withJob(workplace.id(), workplace.job(), day) : r);
        }
        return t.withPlot(house.withLease(house.lease().signedBy(hid,
                        day + cfg.i("leases.termDays"))))
                .withHouseholds(hs)
                .withResidents(rs);
    }
}
