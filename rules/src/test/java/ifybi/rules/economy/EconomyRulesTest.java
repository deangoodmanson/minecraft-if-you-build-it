package ifybi.rules.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.core.Effect;
import ifybi.rules.domain.Certification;
import ifybi.rules.domain.HouseholdShape;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Ledger;
import ifybi.rules.domain.OreMine;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Product;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Resident;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import ifybi.rules.support.Towns;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Marks, the ledger, the admin knobs and the payroll (docs/mechanics/12 and 13). */
class EconomyRulesTest {

    private final Config cfg = Config.defaults();

    private Town townWithRent(double price, JobKind job) {
        Town t = Towns.town(cfg, Tier.TOWN);
        Plot house = Towns.house(cfg, Tier.TOWN, 5, 4, price, 50, 1);
        Plot work = Towns.workplace(cfg, job, 3, 4, 1);
        t = t.withPlot(house).withPlot(work);
        return Towns.occupy(cfg, t, house, HouseholdShape.SINGLE, work, 1);
    }

    @Test
    void thePegIsFortyMarksPerDiamond() {
        assertEquals(40, EconomyRules.peg(cfg), 1e-9);
        assertEquals("minecraft:diamond", cfg.str("currency.item"));
    }

    @Test
    void rentAccruesInTheLedgerAndLeavesAsWholeCurrencyItems() {
        Town t = townWithRent(13, JobKind.QUARRIER);
        EconomyRules.Settlement s = EconomyRules.settleRent(cfg, t, 2, 1000);
        assertEquals(13, s.rentMarks(), 1e-9);
        assertEquals(0, s.unitsDelivered(), "13 marks is not a diamond yet");
        assertEquals(13, s.town().ledger().marks(), 1e-9);

        Town after = s.town();
        for (int day = 3; day <= 4; day++) {
            after = EconomyRules.settleRent(cfg, after, day, 1000).town();
        }
        assertEquals(0, after.ledger().treasuryUnits(), "39 marks is still not a diamond");
        after = EconomyRules.settleRent(cfg, after, 5, 1000).town();
        assertEquals(1, after.ledger().treasuryUnits(), "52 marks pays out one");
        assertEquals(12, after.ledger().marks(), 1e-9);
    }

    @Test
    void aFarmersRentGoesToTheGranaryAsFoodInEveryMode() {
        Town t = townWithRent(6, JobKind.FARMER);
        double before = t.needs().granaryHungerPoints();
        EconomyRules.Settlement s = EconomyRules.settleRent(cfg, t, 2, 1000);
        assertEquals(0, s.rentMarks(), 1e-9, "nothing reached the ledger");
        assertEquals(30, s.foodPoints(), 1e-9, "6 marks of bread is 30 hunger points");
        assertEquals(before + 30, s.town().needs().granaryHungerPoints(), 1e-9);
    }

    @Test
    void oneGradeThreeFarmerPayingHalfFeedsAboutSevenResidents() {
        // The design target in 07.
        double half = ifybi.rules.residents.JobRules.income(cfg, JobKind.FARMER, 3)
                * cfg.d("leases.affordabilityShare");
        double points = half * cfg.d("economy.foodHungerPointsPerMark");
        double adults = points / cfg.d("needs.food.adultPerDay");
        assertTrue(adults >= 7 && adults <= 8, "fed " + adults + " adults");
    }

    @Test
    void theLevyVanishesBeforeTheLedger() {
        Config levied = cfg.with("payout.levy", 0.25);
        Town t = townWithRent(12, JobKind.QUARRIER);
        EconomyRules.Settlement s = EconomyRules.settleRent(levied, t, 2, 1000);
        assertEquals(9, s.rentMarks(), 1e-9);
        assertEquals(3, s.leviedMarks(), 1e-9);
    }

    @Test
    void incomeAboveTheDailyCapIsHalved() {
        Town hamlet = Towns.hamlet(cfg);
        // The cap is payout.dailyCapFactor times the Tier's derived ceiling.
        double cap = Tier.HAMLET.dailyCap(cfg);
        assertEquals(Tier.HAMLET.ceilingMarks(cfg) * cfg.d("payout.dailyCapFactor"), cap, 1e-9);
        assertEquals(cap, EconomyRules.applyDailyCap(cfg, hamlet, cap), 1e-9);
        assertEquals(cap + 5, EconomyRules.applyDailyCap(cfg, hamlet, cap + 10), 1e-9);
        assertEquals(0.5, cfg.d("payout.aboveCap"), 1e-9);
    }

    @Test
    void aFullTreasuryHoldsInTheLedgerAndThenLosesRent() {
        Town t = townWithRent(13, JobKind.QUARRIER).withLedger(new Ledger(0, 0, 5, 1));
        Town after = t;
        double lost = 0;
        for (int day = 2; day < 40; day++) {
            EconomyRules.Settlement s = EconomyRules.settleRent(cfg, after, day, 5);
            after = s.town();
            lost += s.lostMarks();
        }
        assertEquals(5, after.ledger().treasuryUnits(), "the chest never took another");
        assertTrue(lost > 0, "past the hold, rent is lost");
        assertEquals(14 * 13, after.ledger().marks(), 1e-6,
                "the ledger holds 14 days of income and no more");
        assertTrue(after.ledger().lostMarks() > 0);
    }

    @Test
    void payrollIsChargedToTheLedgerAndTheChestTogether() {
        Town t = mineTown(20, 400, 0);
        EconomyRules.Payroll p = EconomyRules.payroll(cfg, t, 2);
        assertEquals(20, p.wagesDue(), 1e-9);
        assertEquals(20, p.wagesPaid(), 1e-9);
        assertEquals(380, p.town().ledger().spendableMarks(40), 1e-9);
        assertTrue(p.town().ledger().marks() >= 0, "never negative after payroll");
    }

    @Test
    void currencyBrokenOutOfTheChestLeavesItAsAnEffect() {
        // 40 marks to the diamond: a 20-mark wage against an empty ledger breaks
        // one diamond out of a chest of five and leaves the change in the ledger.
        Town t = mineTown(20, 0, 5);
        EconomyRules.Payroll p = EconomyRules.payroll(cfg, t, 2);
        assertEquals(20, p.wagesPaid(), 1e-9);
        assertEquals(4, p.town().ledger().treasuryUnits());
        assertEquals(20, p.town().ledger().marks(), 1e-9);
        assertEquals(1, p.effects().stream()
                .filter(e -> e instanceof Effect.TakeCurrency c && c.units() == 1).count());

        // Marks alone cover the wage: nothing leaves the chest.
        EconomyRules.Payroll q = EconomyRules.payroll(cfg, mineTown(20, 400, 5), 2);
        assertTrue(q.effects().stream().noneMatch(e -> e instanceof Effect.TakeCurrency));
    }

    @Test
    void anUnpaidWorkerQuitsAtThreeDays() {
        Town t = mineTown(20, 0, 0);
        assertEquals(3, cfg.i("mines.unpaidQuitDays"));
        for (int day = 2; day <= 3; day++) {
            EconomyRules.Payroll p = EconomyRules.payroll(cfg, t, day);
            t = p.town();
            assertEquals(1, p.unpaidWorkers().size(), "day " + day);
            assertTrue(p.quitWorkers().isEmpty());
        }
        EconomyRules.Payroll third = EconomyRules.payroll(cfg, t, 4);
        assertEquals(1, third.quitWorkers().size());
        Resident quitter = third.town().residents().get(third.quitWorkers().get(0));
        assertFalse(quitter.employed(), "it becomes unemployed and looks for another job");
    }

    @Test
    void workersArePaidMostSeniorFirst() {
        Town t = mineTown(20, 25, 0);
        // Add a second, later worker to the same mine.
        Plot mine = t.minePlots().get(0);
        Resident junior = Resident.of(UUID.randomUUID(), "Junior", UUID.randomUUID(),
                        ifybi.rules.domain.HouseholdRole.WORKER, mine.id(), 10)
                .withJob(mine.id(), JobKind.MINE_WORKER, 10);
        Map<UUID, Resident> rs = new LinkedHashMap<>(t.residents());
        rs.put(junior.id(), junior);
        t = t.withResidents(rs);

        EconomyRules.Payroll p = EconomyRules.payroll(cfg, t, 11);
        assertEquals(40, p.wagesDue(), 1e-9);
        assertEquals(20, p.wagesPaid(), 1e-9);
        assertEquals(1, p.unpaidWorkers().size());
        assertEquals(junior.id(), p.unpaidWorkers().get(0), "the newest goes unpaid");
    }

    @Test
    void aSchoolIsOnTheSamePayrollAsAMine() {
        Town t = Towns.town(cfg, Tier.VILLAGE);
        Plot school = Plot.school(UUID.randomUUID(),
                Certification.wageEarner(3, 2, new Range(10, 22), 1), 14);
        Resident teacher = Resident.of(UUID.randomUUID(), "Teacher", UUID.randomUUID(),
                        ifybi.rules.domain.HouseholdRole.WORKER, school.id(), 1)
                .withJob(school.id(), JobKind.TEACHER, 1);
        t = t.withPlot(school).withResident(teacher).withLedger(new Ledger(100, 0, 0, 1));
        assertEquals(14, EconomyRules.payrollDue(t), 1e-9);
        assertEquals(14, EconomyRules.payroll(cfg, t, 2).wagesPaid(), 1e-9);
    }

    @Test
    void weeklyPricesAreShownToTwoDecimals() {
        assertEquals("1.05", EconomyRules.perWeek(cfg, 6));
        assertEquals("0.35", EconomyRules.perWeek(cfg, 2));
    }

    /** A Village with one mine, one Mine worker, and a stated ledger and chest. */
    private Town mineTown(double wage, double ledgerMarks, long treasuryUnits) {
        Town t = Towns.town(cfg, Tier.VILLAGE)
                .withLedger(new Ledger(ledgerMarks, 0, treasuryUnits, 1));
        Plot mine = Plot.mine(UUID.randomUUID(), Product.IRON,
                Certification.wageEarner(3, 3, new Range(10, 22), 1),
                OreMine.of(wage, 16, 0.01, 20000, 340000));
        Resident worker = Resident.of(UUID.randomUUID(), "Senior", UUID.randomUUID(),
                        ifybi.rules.domain.HouseholdRole.WORKER, mine.id(), 1)
                .withJob(mine.id(), JobKind.MINE_WORKER, 1);
        return t.withPlot(mine).withResident(worker);
    }
}
