package ifybi.rules.sim;

import ifybi.rules.Config;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import ifybi.rules.economy.EconomyRules;
import ifybi.rules.inspector.WageRules;
import java.util.UUID;

/**
 * Scenario (c): Teacher wages against the growth a School enables.
 *
 * <p>A Village prices its Houses mid-range and staffs a School at a wage swept
 * across the Grade 3 range. Without a School no family can move in, so the town
 * grows on singles and couples; with one it takes families, which fill beds
 * faster but pay the same rent per House.
 */
public final class TeacherWageScenario implements Scenario {

    private final int dawns;

    public TeacherWageScenario(int dawns) {
        this.dawns = dawns;
    }

    @Override
    public String id() {
        return "teachers";
    }

    @Override
    public String title() {
        return "(c) Teacher wages against the growth a School enables";
    }

    @Override
    public String run(Config cfg, long seed) {
        StringBuilder sb = new StringBuilder();
        var range = WageRules.range(cfg, 3);
        sb.append(String.format(
                "A Village with eight Houses and four Workplaces over %d dawns. The Grade 3%n"
                        + "wage range is %.0f to %.0f marks a day (%s diamonds a week at the peg).%n%n",
                dawns, range.min(), range.max(), range.perWeek(cfg.d("currency.marksPerUnit"))));

        Md table = new Md("School", "Teacher wage", "Residents", "Children", "Beds filled",
                "Rent, marks/day", "Payroll, marks/day", "Net, marks/day");
        table.row(row(cfg, seed, -1));
        for (double wage : new double[] {10, 14, 18, 22}) {
            table.row(row(cfg, seed, wage));
        }
        sb.append(table).append('\n');
        return sb.toString();
    }

    private Object[] row(Config cfg, long seed, double wage) {
        World world = new World(cfg, seed);
        UUID id = Setup.goodTown(world, "Schoolton", 60, 60);
        world.put(world.town(id).withTier(Tier.VILLAGE));

        for (int i = 0; i < 8; i++) {
            world.addHouse(id, 3, 4, 0.5);
        }
        world.addWorkplace(id, JobKind.QUARRIER, 3, 2);
        world.addWorkplace(id, JobKind.FARMER, 3, 2);
        world.addWorkplace(id, JobKind.LUMBERJACK, 3, 2);
        world.addWorkplace(id, JobKind.BUTCHER, 3, 2);
        if (wage > 0) {
            world.addSchool(id, 3, 2, wage);
        }

        world.dawns(dawns);

        Town t = world.town(id);
        int beds = 0;
        int filled = 0;
        for (var p : t.housePlots()) {
            beds += p.capacity();
            if (p.lease() != null && p.lease().held()) {
                var h = t.households().get(p.lease().household());
                filled += h == null ? 0 : h.size();
            }
        }
        double rent = world.stats().rentMarks / dawns;
        double payroll = EconomyRules.payrollDue(t);
        return new Object[] {
                wage > 0 ? "yes" : "no",
                wage > 0 ? Md.n1(wage) : "-",
                t.residentCount(),
                t.children().size(),
                filled + "/" + beds,
                Md.n(rent),
                Md.n(payroll),
                Md.n(rent - payroll)};
    }
}
