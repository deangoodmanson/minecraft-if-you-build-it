package ifybi.rules.domain;

import java.util.UUID;

/**
 * A certified House with a player-set price (docs/mechanics/05-leases-and-market.md).
 *
 * @param price       marks per day; locked while held
 * @param queuedPrice the owner's change, applied at renewal; null when none
 * @param household   who lives there; null means open or awaiting the Agent
 * @param openedOn    the day the Lease was first priced
 * @param termEndsOn  the renewal dawn; null unless held
 */
public record Lease(
        double price,
        Double queuedPrice,
        UUID household,
        int openedOn,
        Integer termEndsOn) {

    public static Lease priced(double price, int day) {
        return new Lease(price, null, null, day, null);
    }

    public LeaseState state(boolean appraised) {
        if (!appraised) {
            return LeaseState.AWAITING_AGENT;
        }
        return household == null ? LeaseState.OPEN : LeaseState.HELD;
    }

    public boolean held() {
        return household != null;
    }

    /** The price the owner will charge next: the queued one if any. */
    public double nextPrice() {
        return queuedPrice == null ? price : queuedPrice;
    }

    public Lease withPrice(double newPrice) {
        return new Lease(newPrice, queuedPrice, household, openedOn, termEndsOn);
    }

    public Lease withQueuedPrice(Double newQueued) {
        return new Lease(price, newQueued, household, openedOn, termEndsOn);
    }

    /** A Household signs a Term at the listed price. */
    public Lease signedBy(UUID household, int termEndsOn) {
        return new Lease(price, null, household, openedOn, termEndsOn);
    }

    /** The Term ends and the Lease is open again at the day's price. */
    public Lease vacated(int day) {
        return new Lease(price, queuedPrice, null, day, null);
    }
}
