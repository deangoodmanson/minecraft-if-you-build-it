package ifybi.rules.sim;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Counters the report is written from. Not a game rule. */
public final class Stats {

    public int arrivals;
    public int arrivalsTurnedAway;
    public int departures;
    public int renewalsStay;
    public int renewalsMove;
    public int renewalsLeave;
    public int renewalsWithBetterOffer;
    public int renewalsBlockedByDesirability;
    public long unitsDelivered;
    public double rentMarks;
    public double goodsMarks;
    public double wagesPaid;
    public double wagesUnpaid;
    public double foodPoints;
    public long mineBlocksDelivered;
    public double mineMarks;
    /** Effects the rules asked the reader to apply (ADR-0005). */
    public long effects;
    public final Map<String, Integer> departuresByReason = new LinkedHashMap<>();
    public final Map<String, Double> rentByTier = new LinkedHashMap<>();
    public final Map<UUID, Integer> arrivalsByTown = new LinkedHashMap<>();
    public final Map<UUID, Double> rentByTown = new LinkedHashMap<>();
    public final Map<UUID, Integer> movesIntoTown = new LinkedHashMap<>();
    public final Map<UUID, Integer> movesOutOfTown = new LinkedHashMap<>();
    public final Map<String, Integer> promotedOn = new LinkedHashMap<>();

    public void departure(String reason, int members) {
        departures += members;
        departuresByReason.merge(reason, members, Integer::sum);
    }

    public int renewals() {
        return renewalsStay + renewalsMove + renewalsLeave;
    }

    /** Share of renewals that moved: the relocation rate. */
    public double relocationRate() {
        int total = renewals();
        return total == 0 ? 0 : (double) renewalsMove / total;
    }

    /** Share of renewals that signed again: the renewal rate. */
    public double renewalRate() {
        int total = renewals();
        return total == 0 ? 0 : (double) renewalsStay / total;
    }
}
