package ifybi.rules.sim;

import ifybi.rules.Config;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Tier;
import ifybi.rules.economy.EconomyRules;
import java.util.UUID;

/**
 * Scenario (f): what `split` settlement mode actually pays out
 * (docs/mechanics/12-economy.md, "Settlement modes").
 *
 * <p>One Village of eight Houses and four Workplaces, run for the standard
 * number of dawns at each candidate `currency.splitCurrencyShare`. The Treasury
 * gets the currency part through the ledger; the goods part arrives as items
 * from the Job's list at mark-table prices. Farmers feed the Granary in every
 * mode and are excluded from the split, which is why the food column does not
 * move.
 */
public final class SplitShareScenario implements Scenario {

    private final int dawns;

    public SplitShareScenario(int dawns) {
        this.dawns = dawns;
    }

    @Override
    public String id() {
        return "split";
    }

    @Override
    public String title() {
        return "(f) The split settlement share";
    }

    @Override
    public String run(Config cfg, long seed) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(
                "A Village with eight Houses and four Workplaces over %d dawns, at the peg of%n"
                        + "%.0f marks a diamond. \"Currency\" is what reached the Treasury through the%n"
                        + "ledger; \"goods\" is what arrived as items at mark-table prices; \"food\" is%n"
                        + "the Farmers' rent, which goes to the Granary in every mode. The town runs%n"
                        + "a Grade 3 School on a wage of 14 marks, so it has a payroll of 28 marks a%n"
                        + "day, and wages are paid from the currency Treasury: goods cannot pay a%n"
                        + "Teacher.%n%n",
                dawns, cfg.d("currency.marksPerUnit")));

        Md t = new Md("Mode", "Share", "Currency, marks", "Diamonds delivered",
                "Goods, marks", "Food, hunger points", "Wages paid", "Wages unpaid",
                "Residents", "Teachers on staff");
        t.row(row(cfg, seed, "currency", 1.0));
        for (double share : new double[] {0.25, 0.35, 0.5, 0.6, 0.75}) {
            t.row(row(cfg, seed, "split", share));
        }
        t.row(row(cfg, seed, "goods", 0.0));
        sb.append(t).append('\n');
        return sb.toString();
    }

    private Object[] row(Config cfg, long seed, String mode, double share) {
        Config c = cfg.with("currency.mode", "\"" + mode + "\"")
                .with("currency.splitCurrencyShare", share);
        World world = new World(c, seed);
        UUID id = Setup.goodTown(world, "Splitby", 60, 60);
        world.put(world.town(id).withTier(Tier.VILLAGE));
        for (int i = 0; i < 8; i++) {
            world.addHouse(id, 3, 4, 0.5);
        }
        world.addWorkplace(id, JobKind.QUARRIER, 3, 2);
        world.addWorkplace(id, JobKind.FARMER, 3, 2);
        world.addWorkplace(id, JobKind.LUMBERJACK, 3, 2);
        world.addWorkplace(id, JobKind.BUTCHER, 3, 2);
        // A School, so the town has a payroll: wages are paid out of the currency
        // Treasury, and goods cannot pay a Teacher (12, 13).
        // The wage has to beat the best world-paid Job's attraction or no Resident
        // takes the Job at all (docs/sim/findings.md F8).
        world.addSchool(id, 3, 2, 14);
        world.dawns(dawns);
        Stats s = world.stats();
        long teachers = world.town(id).residents().values().stream()
                .filter(r -> r.job() == JobKind.TEACHER).count();
        return new Object[] {
                mode,
                mode.equals("split") ? Md.n(EconomyRules.currencyShare(c)) : "-",
                Md.n(s.rentMarks),
                s.unitsDelivered,
                Md.n(s.goodsMarks),
                Md.n(s.foodPoints),
                Md.n(s.wagesPaid),
                Md.n(s.wagesUnpaid),
                world.town(id).residentCount(),
                teachers};
    }
}
