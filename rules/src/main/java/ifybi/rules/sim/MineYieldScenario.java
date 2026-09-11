package ifybi.rules.sim;

import ifybi.rules.Config;
import ifybi.rules.domain.OreMine;
import ifybi.rules.domain.Product;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Tier;
import ifybi.rules.economy.Economy;
import ifybi.rules.inspector.WageRules;
import ifybi.rules.mines.MineRules;

/**
 * Scenario (d): Ore Mine yield, wage range and field life per product, against
 * the densities measured on real region files (docs/sim/densities.md).
 *
 * <p>The field is abstract: 20,000 columns times the 17-level band around the
 * depth line, of which some share is solid rock, swept at the Tier's dig rate
 * times the mine's Grade factor times the workers on staff. <b>Only rock
 * counts</b> — air, water and cave space are free to pass — so the density is the
 * product's share of the rock and the field's life is the rock it holds.
 */
public final class MineYieldScenario implements Scenario {

    @Override
    public String id() {
        return "mines";
    }

    @Override
    public String title() {
        return "(d) Ore Mine yield, wages and field life";
    }

    @Override
    public String run(Config cfg, long seed) {
        StringBuilder sb = new StringBuilder();
        int band = MineRules.bandLevels(cfg);
        long columns = Tier.VILLAGE.claimArea(cfg);
        double reference = cfg.d("mines.referenceDigRate");
        Tier unlock = Economy.mineUnlockTier(cfg);
        double floor = Economy.wageFloor(cfg, unlock);

        double weakest = Economy.weakestDigRate(cfg);
        sb.append(String.format(
                "Band: %d levels (%d below to %d above the depth line). A Village Claim is%n"
                        + "%,d columns, so a full-Claim band is %,d blocks, of which only the ROCK%n"
                        + "is swept: air, water, lava and cave space cost a worker nothing to pass.%n"
                        + "Dig rates: %d, %d, %d blocks of rock per worker per day at Village, Town%n"
                        + "and City, times %.1f + %.1f x Grade. The living-wage floor at %s is%n"
                        + "%.0f marks a day and `mines.returnTarget` is %.1f, so the boost lifts any%n"
                        + "product that cannot pay %.0f marks a worker a day at the WEAKEST mine%n"
                        + "that can be built — a Grade 1 %s mine at %.0f blocks of rock a day, not%n"
                        + "the reference %.0f (docs/sim/findings.md F14).%n%n",
                band, cfg.i("mines.bandBelow"), cfg.i("mines.bandAbove"), columns,
                columns * band, Tier.VILLAGE.digRate(cfg), Tier.TOWN.digRate(cfg),
                Tier.CITY.digRate(cfg), cfg.d("mines.digRateGrade.base"),
                cfg.d("mines.digRateGrade.perGrade"), unlock.key(), floor,
                cfg.d("mines.returnTarget"), floor * cfg.d("mines.returnTarget"),
                unlock.key(), weakest, reference));

        sb.append("**What the ground holds, and what the boost does to it**\n\n");
        Md yield = new Md("Product", "Best depth", "Share of rock", "1 in", "Items/block",
                "Marks/item", "Recovery", "Marks/day at the weakest mine", "Boost",
                "Marks/day at the reference after the boost");
        for (Product p : Product.values()) {
            double atWeakest = Economy.unboostedMarksAt(cfg, p, weakest);
            double boost = Economy.outputBoost(cfg, p);
            yield.row(p.key(), p.bestDepth(cfg), Md.pct2(p.density(cfg)),
                    MineRules.oneIn(p.density(cfg)),
                    Md.n1(p.itemsPerBlock(cfg)), Md.n(p.marks(cfg)), Md.n(p.recovery(cfg)),
                    Md.n1(atWeakest), Md.n(boost),
                    Md.n1(Economy.unboostedMarksAt(cfg, p, reference) * boost));
        }
        sb.append(yield).append('\n');

        for (Tier tier : new Tier[] {Tier.VILLAGE, Tier.TOWN, Tier.CITY}) {
            sb.append(String.format(
                    "**Wage range by product at %s** (floor %.0f marks; return at the ceiling)%n%n",
                    tier.key(), Economy.wageFloor(cfg, tier)));
            Md wages = new Md("Product", "G1", "G2", "G3", "G4", "G5",
                    "Return at the G3 ceiling", "Return at the G3 floor");
            for (Product p : Product.values()) {
                Object[] row = new Object[8];
                row[0] = p.key();
                for (int g = 1; g <= 5; g++) {
                    Range r = WageRules.mineRange(cfg, tier, p, g);
                    row[g] = Md.n1(r.min()) + "-" + Md.n1(r.max());
                }
                double value = Economy.productMarksPerWorkerDay(cfg, p, tier, 3);
                Range r3 = WageRules.mineRange(cfg, tier, p, 3);
                row[6] = Md.n(value / r3.max());
                row[7] = Md.n(value / r3.min());
                wages.row(row);
            }
            sb.append(wages).append('\n');
        }

        sb.append("**Surplus by mine Grade, iron at Village, at the mid wage of its range**\n\n");
        Md byGrade = new Md("Grade", "Workers", "Wage, marks/day", "Payroll, marks/day",
                "Raw iron/day", "Product marks/day", "Surplus, marks/day", "Return on wage");
        for (int g = 1; g <= 5; g++) {
            Range range = WageRules.mineRange(cfg, Tier.VILLAGE, Product.IRON, g);
            int workers = WageRules.mineCapacity(cfg, g);
            double wage = range.mid();
            OreMine mine = OreMine.of(range.clamp(wage), Product.IRON.bestDepth(cfg),
                    Product.IRON.density(cfg), columns,
                    MineRules.rockBlocks(cfg, columns, 1.0));
            double items = MineRules.surveyPerDay(cfg, Tier.VILLAGE, Product.IRON, mine, g,
                    workers);
            double marks = items * Product.IRON.marks(cfg);
            double payroll = wage * workers;
            byGrade.row(g, workers, Md.n1(wage), Md.n1(payroll), Md.n1(items), Md.n1(marks),
                    Md.n1(marks - payroll), payroll == 0 ? "-" : Md.n(marks / payroll));
        }
        sb.append(byGrade).append('\n');

        sb.append("**How long a Village field of 20,000 columns lasts, and what terrain does "
                + "to it**\n\n");
        Md life = new Md("Mine Grade", "Workers", "Rock/day", "Dawns to exhaust",
                "In-game weeks");
        for (int g = 1; g <= 5; g++) {
            int workers = WageRules.mineCapacity(cfg, g);
            OreMine mine = OreMine.of(
                    WageRules.mineRange(cfg, Tier.VILLAGE, Product.IRON, g).min(),
                    Product.IRON.bestDepth(cfg), Product.IRON.density(cfg), columns,
                    MineRules.rockBlocks(cfg, columns, 1.0));
            long perDay = MineRules.digPerDay(cfg, Tier.VILLAGE, g, workers);
            double dawns = MineRules.dawnsRemaining(cfg, Tier.VILLAGE, g, mine, workers);
            life.row(g, workers, perDay, Md.n1(dawns), Md.n1(dawns / 7));
        }
        sb.append(life).append('\n');

        sb.append("**The same field through different ground** (Grade 3, three workers; the\n"
                + "survey's two numbers, and the life they imply)\n\n");
        Md terrain = new Md("Ground", "Rock share of the band", "Rock in the field",
                "Worker-days", "Dawns at 3 workers");
        double[][] grounds = {{1.0, 0}, {0.88, 0}, {0.48, 0}, {0.19, 0}};
        String[] names = {"Deep rock, below y 48", "y 14, the iron band",
                "y 67, a hillside", "y 91, a plains coal mine"};
        for (int i = 0; i < grounds.length; i++) {
            long rock = MineRules.rockBlocks(cfg, columns, grounds[i][0]);
            OreMine m = OreMine.of(4, 48, Product.COAL.density(cfg), columns, rock);
            terrain.row(names[i], Md.pct(grounds[i][0]), String.format("%,d", rock),
                    Md.n1(MineRules.workerDaysRemaining(cfg, Tier.VILLAGE, 3, m)),
                    Md.n1(MineRules.dawnsRemaining(cfg, Tier.VILLAGE, 3, m, 3)));
        }
        sb.append(terrain).append('\n');

        sb.append("**A Grade 3 iron mine at Village swept to exhaustion, dawn by dawn**\n\n");
        Range g3 = WageRules.mineRange(cfg, Tier.VILLAGE, Product.IRON, 3);
        OreMine mine = OreMine.of(g3.mid(), Product.IRON.bestDepth(cfg),
                Product.IRON.density(cfg), columns,
                MineRules.rockBlocks(cfg, columns, 1.0));
        long delivered = 0;
        int dawn = 0;
        int workers = WageRules.mineCapacity(cfg, 3);
        while (mine.remaining() > 0 && dawn < 5000) {
            MineRules.Sweep s = MineRules.sweep(cfg, Tier.VILLAGE, Product.IRON, mine, 3, workers,
                    Long.MAX_VALUE / 4);
            mine = s.mine();
            delivered += s.deliveredBlocks();
            dawn++;
        }
        double wageBill = g3.mid() * workers * dawn;
        double value = delivered * Product.IRON.marks(cfg);
        Md run = new Md("Measure", "Value");
        run.row("Dawns to exhaust", dawn);
        run.row("Raw iron delivered", delivered);
        run.row("Product value, marks", Md.n1(value));
        run.row("Wages paid, marks", Md.n1(wageBill));
        run.row("Surplus, marks", Md.n1(value - wageBill));
        run.row("Halt reason", mine.halted());
        sb.append(run).append('\n');
        return sb.toString();
    }
}
