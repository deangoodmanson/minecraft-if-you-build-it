package ifybi.rules.economy;

import ifybi.rules.Config;
import ifybi.rules.core.Effect;
import ifybi.rules.domain.NoticeKind;
import ifybi.rules.domain.Household;
import ifybi.rules.domain.Ledger;
import ifybi.rules.domain.Lease;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Resident;
import ifybi.rules.domain.Town;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Marks into the ledger and out to the Treasury, with the admin knobs
 * (docs/mechanics/12-economy.md), and the payroll that follows
 * (docs/mechanics/13-mines.md).
 *
 * <p>Order at dawn is the docs' order: rent is credited, then payroll is charged.
 * The ledger may go negative only transiently inside {@link #payroll}, which
 * never leaves it below zero.
 */
public final class EconomyRules {

    private EconomyRules() {
    }

    public static double peg(Config c) {
        return c.d("currency.marksPerUnit");
    }

    /**
     * Diminishing returns above {@code payout.dailyCap.&lt;tier&gt;}: the share
     * {@code payout.aboveCap} of income above the cap is kept.
     */
    public static double applyDailyCap(Config c, Town town, double marks) {
        double cap = town.tier().dailyCap(c);
        if (marks <= cap) {
            return marks;
        }
        return cap + (marks - cap) * c.d("payout.aboveCap");
    }

    /**
     * The share of rent that arrives as the currency item, from the settlement
     * mode: all of it in {@code currency}, none in {@code goods},
     * {@code currency.splitCurrencyShare} in {@code split} (12).
     */
    public static double currencyShare(Config c) {
        return switch (c.str("currency.mode")) {
            case "goods" -> 0.0;
            case "split" -> Math.min(1, Math.max(0, c.d("currency.splitCurrencyShare")));
            default -> 1.0;
        };
    }

    /** {@code payout.levy}: the share of rent that vanishes before the ledger. */
    public static double applyLevy(Config c, double marks) {
        return marks * (1 - c.d("payout.levy"));
    }

    /**
     * Settle every held Lease. Farmers deliver their rent to the Granary as food
     * in every settlement mode; everything else runs through the ledger and out
     * to the Treasury as whole currency items.
     *
     * @param treasuryCapacityUnits room in the Treasury chest, in currency items
     */
    public static Settlement settleRent(Config c, Town town, int today,
                                        long treasuryCapacityUnits) {
        double rentMarks = 0;
        double foodMarks = 0;
        for (Plot p : town.housePlots()) {
            Lease lease = p.lease();
            if (lease == null || !lease.held()) {
                continue;
            }
            Household h = town.households().get(lease.household());
            if (h == null) {
                continue;
            }
            Resident worker = town.residents().get(h.worker());
            boolean toGranary = worker != null && worker.job() != null
                    && worker.job().feedsGranary();
            if (toGranary) {
                foodMarks += lease.price();
            } else {
                rentMarks += lease.price();
            }
        }

        double gross = rentMarks + foodMarks;
        double capped = applyDailyCap(c, town, gross);
        double capLost = gross - capped;
        double scale = gross <= 0 ? 0 : capped / gross;
        rentMarks *= scale;
        foodMarks *= scale;

        double levied = rentMarks * c.d("payout.levy");
        rentMarks = applyLevy(c, rentMarks);
        double foodPoints = foodMarks * c.d("economy.foodHungerPointsPerMark");

        // Settlement mode (12). Farmers already went to the Granary; what is left
        // is split between the currency ledger and goods at mark-table prices.
        double currencyShare = currencyShare(c);
        double goodsMarks = rentMarks * (1 - currencyShare);
        rentMarks *= currencyShare;

        Ledger led = town.ledger().credit(rentMarks);
        double peg = peg(c);
        long room = Math.max(0, treasuryCapacityUnits - led.treasuryUnits());
        long units = (long) Math.floor(led.marks() / peg);
        long delivered = Math.min(units, room);
        led = led.withMarks(led.marks() - delivered * peg)
                .withTreasury(led.treasuryUnits() + delivered);

        double lostNow = 0;
        double holdCeiling = c.d("ledger.holdDays") * Math.max(gross, 1e-9);
        if (delivered < units && led.marks() > holdCeiling) {
            lostNow = led.marks() - holdCeiling;
            led = led.withMarks(holdCeiling).withLost(led.lostMarks() + lostNow);
        }
        led = led.settledOn(today);

        Town after = town.withLedger(led)
                .withNeeds(town.needs().withGranary(
                        town.needs().granaryHungerPoints() + foodPoints));

        List<Effect> effects = new ArrayList<>();
        if (delivered > 0) {
            effects.add(new Effect.DeliverCurrency(town.id(), (int) delivered));
        }
        if (goodsMarks > 0) {
            effects.add(new Effect.DeliverGoods(town.id(), goodsMarks));
        }
        if (foodPoints > 0) {
            effects.add(new Effect.DeliverFood(town.id(), foodPoints));
        }
        if (lostNow > 0) {
            effects.add(new Effect.PostNotice(town.id(), NoticeKind.TREASURY_FULL,
                    "Treasury full; rent is being lost"));
        }
        return new Settlement(after, rentMarks, goodsMarks, foodPoints, levied, capLost,
                delivered, lostNow, List.copyOf(effects));
    }

    /**
     * Charge the town's wages, Mine workers and Teachers alike, from the ledger
     * and the Treasury together. Workers are paid most senior first; each unpaid
     * worker's clock counts up and it quits at {@code mines.unpaidQuitDays}.
     *
     * <p>{@code ledger.treasuryUnits} is the Treasury chest's live count of
     * currency items: the reader syncs it from the chest before the dawn, so
     * currency a player dropped in funds wages and currency taken out does not
     * (13, "Payroll"). Items broken out here leave the chest through an
     * {@link Effect.TakeCurrency}.
     */
    public static Payroll payroll(Config c, Town town, int today) {
        List<Resident> earners = new ArrayList<>();
        for (Resident r : town.residents().values()) {
            if (r.job() != null && !r.job().worldPaid() && r.workplace() != null) {
                earners.add(r);
            }
        }
        earners.sort((a, b) -> {
            int cmp = Integer.compare(a.arrivedOn(), b.arrivedOn());
            return cmp != 0 ? cmp : a.id().compareTo(b.id());
        });

        double peg = peg(c);
        Ledger led = town.ledger();
        double marks = led.marks();
        long treasury = led.treasuryUnits();
        double due = 0;
        double paid = 0;
        List<UUID> unpaid = new ArrayList<>();
        List<UUID> quit = new ArrayList<>();
        Map<UUID, Resident> updated = new LinkedHashMap<>(town.residents());
        int quitAt = c.i("mines.unpaidQuitDays");

        for (Resident r : earners) {
            double wage = wageOf(town, r);
            due += wage;
            if (marks + treasury * peg >= wage - 1e-9) {
                if (marks < wage) {
                    // Break whole currency items out of the chest, as the docs have
                    // the ledger and the Treasury paying together.
                    long need = (long) Math.ceil((wage - marks) / peg);
                    need = Math.min(need, treasury);
                    treasury -= need;
                    marks += need * peg;
                }
                marks = Math.max(0, marks - wage);
                paid += wage;
                updated.put(r.id(), r.withUnpaidDays(0));
            } else {
                Resident out = r.withUnpaidDays(r.unpaidDays() + 1);
                unpaid.add(r.id());
                if (out.unpaidDays() >= quitAt) {
                    out = out.unemployed().withUnpaidDays(0);
                    quit.add(r.id());
                }
                updated.put(r.id(), out);
            }
        }

        Ledger after = led.withMarks(marks).withTreasury(treasury).settledOn(today);
        List<Effect> effects = new ArrayList<>();
        long broken = led.treasuryUnits() - treasury;
        if (broken > 0) {
            effects.add(new Effect.TakeCurrency(town.id(), (int) broken));
        }
        if (!unpaid.isEmpty()) {
            effects.add(new Effect.PostNotice(town.id(), NoticeKind.PAYROLL_UNPAID,
                    unpaid.size() + " worker(s) went unpaid"));
        }
        for (UUID id : quit) {
            effects.add(new Effect.PostNotice(town.id(), NoticeKind.RESIDENT_LEFT,
                    "A worker quit after three unpaid dawns"));
        }
        return new Payroll(town.withLedger(after).withResidents(updated), due, paid,
                List.copyOf(unpaid), List.copyOf(quit), List.copyOf(effects));
    }

    /** The wage a Resident is owed: its mine's, or its School's. */
    public static double wageOf(Town town, Resident r) {
        Plot place = town.plots().get(r.workplace());
        if (place == null || !place.certified()) {
            return 0;
        }
        return place.effectiveWage();
    }

    /** What the town owes in wages each dawn, for the Town screen. */
    public static double payrollDue(Town town) {
        double due = 0;
        for (Resident r : town.residents().values()) {
            if (r.job() != null && !r.job().worldPaid() && r.workplace() != null) {
                due += wageOf(town, r);
            }
        }
        return due;
    }

    /** Marks shown as currency items per week, to two decimals (12). */
    public static String perWeek(Config c, double marksPerDay) {
        return String.format("%.2f", marksPerDay * 7 / peg(c));
    }

    /** The result of one dawn's rent settlement, and what the reader must apply. */
    public record Settlement(
            Town town,
            double rentMarks,
            double goodsMarks,
            double foodPoints,
            double leviedMarks,
            double capLostMarks,
            long unitsDelivered,
            double lostMarks,
            List<Effect> effects) {

        public Settlement {
            effects = List.copyOf(effects);
        }
    }

    /** The result of one dawn's payroll, and what the reader must apply. */
    public record Payroll(
            Town town,
            double wagesDue,
            double wagesPaid,
            List<UUID> unpaidWorkers,
            List<UUID> quitWorkers,
            List<Effect> effects) {

        public Payroll {
            unpaidWorkers = List.copyOf(unpaidWorkers);
            quitWorkers = List.copyOf(quitWorkers);
            effects = List.copyOf(effects);
        }
    }
}
