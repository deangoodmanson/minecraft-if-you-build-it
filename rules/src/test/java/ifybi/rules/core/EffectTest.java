package ifybi.rules.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.domain.Certification;
import ifybi.rules.domain.HouseholdRole;
import ifybi.rules.domain.HouseholdShape;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Ledger;
import ifybi.rules.domain.NoticeKind;
import ifybi.rules.domain.OreMine;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Product;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Resident;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import ifybi.rules.economy.EconomyRules;
import ifybi.rules.mines.MineRules;
import ifybi.rules.support.Towns;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Rules never touch the world; they return Effects the reader applies on the
 * next tick (ADR-0005).
 */
class EffectTest {

    private final Config cfg = Config.defaults();

    @Test
    void aWholeCurrencyItemLeavingTheLedgerIsAnEffect() {
        Town t = Towns.town(cfg, Tier.TOWN);
        Plot house = Towns.house(cfg, Tier.TOWN, 5, 4, 13, 50, 1);
        Plot work = Towns.workplace(cfg, JobKind.QUARRIER, 5, 4, 1);
        t = t.withPlot(house).withPlot(work);
        t = Towns.occupy(cfg, t, house, HouseholdShape.SINGLE, work, 1)
                .withLedger(new Ledger(30, 0, 0, 1));

        EconomyRules.Settlement s = EconomyRules.settleRent(cfg, t, 2, 1000);
        assertEquals(1, s.unitsDelivered());
        assertTrue(s.effects().stream().anyMatch(
                e -> e instanceof Effect.DeliverCurrency d && d.units() == 1));
    }

    @Test
    void aFarmersFoodIsAnEffectToo() {
        Town t = Towns.town(cfg, Tier.TOWN);
        Plot house = Towns.house(cfg, Tier.TOWN, 3, 4, 6, 50, 1);
        Plot farm = Towns.workplace(cfg, JobKind.FARMER, 3, 4, 1);
        t = t.withPlot(house).withPlot(farm);
        t = Towns.occupy(cfg, t, house, HouseholdShape.SINGLE, farm, 1);
        EconomyRules.Settlement s = EconomyRules.settleRent(cfg, t, 2, 1000);
        assertTrue(s.effects().stream().anyMatch(
                e -> e instanceof Effect.DeliverFood f && f.hungerPoints() == 30));
    }

    @Test
    void anUnpaidPayrollPostsANotice() {
        Town t = Towns.town(cfg, Tier.VILLAGE).withLedger(new Ledger(0, 0, 0, 1));
        Plot mine = Plot.mine(UUID.randomUUID(), Product.IRON,
                Certification.wageEarner(3, 3, new Range(10, 22), 1),
                OreMine.of(16, 16, 0.01, 20000, 340000));
        Resident worker = Resident.of(UUID.randomUUID(), "W", UUID.randomUUID(),
                        HouseholdRole.WORKER, mine.id(), 1)
                .withJob(mine.id(), JobKind.MINE_WORKER, 1);
        t = t.withPlot(mine).withResident(worker);

        EconomyRules.Payroll p = EconomyRules.payroll(cfg, t, 2);
        assertTrue(p.effects().stream().anyMatch(
                e -> e instanceof Effect.PostNotice n
                        && n.kind() == NoticeKind.PAYROLL_UNPAID));
    }

    @Test
    void aSweepDeliversItsProductAndNamesAFullChest() {
        UUID town = UUID.randomUUID();
        UUID plot = UUID.randomUUID();
        OreMine mine = OreMine.of(16, 16, 0.01, 20000, 340000);

        MineRules.Sweep ok = MineRules.sweep(cfg, Tier.VILLAGE, Product.IRON, mine, 3,
                Long.MAX_VALUE / 4, town, plot);
        assertTrue(ok.effects().stream().anyMatch(
                e -> e instanceof Effect.DeliverProduct d
                        && d.product().equals("iron") && d.blocks() == 26));

        MineRules.Sweep full = MineRules.sweep(cfg, Tier.VILLAGE, Product.IRON, mine, 3, 10,
                town, plot);
        assertTrue(full.effects().stream().anyMatch(
                e -> e instanceof Effect.PostNotice n && n.kind() == NoticeKind.OUTPUT_FULL));
    }

    @Test
    void aRuleWithNoTownNamedProducesNoEffects() {
        OreMine mine = OreMine.of(16, 16, 0.01, 20000, 340000);
        assertTrue(MineRules.sweep(cfg, Tier.VILLAGE, Product.IRON, mine, 3,
                Long.MAX_VALUE / 4).effects().isEmpty());
    }
}
