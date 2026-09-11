package ifybi.rules.core;

import java.util.List;
import java.util.Random;

/**
 * The injected, seeded source of randomness (ADR-0005). Spot-check rolls,
 * arrival fractions, household shapes and weighted lease choice all draw from
 * this, so a test or a simulator run reproduces exactly.
 */
public final class Dice {

    private final Random random;

    public Dice(long seed) {
        this.random = new Random(seed);
    }

    public Dice(Random random) {
        this.random = random;
    }

    /** Uniform in [0, 1). */
    public double next() {
        return random.nextDouble();
    }

    /** True with probability {@code p}; p <= 0 never, p >= 1 always. */
    public boolean chance(double p) {
        if (p <= 0) {
            return false;
        }
        if (p >= 1) {
            return true;
        }
        return random.nextDouble() < p;
    }

    /** Uniform integer in [0, boundExclusive). */
    public int nextInt(int boundExclusive) {
        return random.nextInt(Math.max(1, boundExclusive));
    }

    /**
     * The integer part of {@code expected}, plus one more with the probability of
     * its fractional part. This is how arrivals turn a fractional expectation into
     * whole Households (docs/mechanics/06-residents-and-jobs.md).
     */
    public int wholeOrFraction(double expected) {
        if (expected <= 0) {
            return 0;
        }
        int whole = (int) Math.floor(expected);
        return whole + (chance(expected - whole) ? 1 : 0);
    }

    /**
     * Pick one item with probability proportional to its weight. Returns -1 when
     * every weight is zero or the list is empty. Proportional, not
     * winner-take-all: docs/mechanics/05-leases-and-market.md.
     */
    public int weighted(List<Double> weights) {
        double total = 0;
        for (double w : weights) {
            if (w > 0) {
                total += w;
            }
        }
        if (total <= 0) {
            return -1;
        }
        double roll = random.nextDouble() * total;
        for (int i = 0; i < weights.size(); i++) {
            double w = weights.get(i);
            if (w <= 0) {
                continue;
            }
            roll -= w;
            if (roll < 0) {
                return i;
            }
        }
        for (int i = weights.size() - 1; i >= 0; i--) {
            if (weights.get(i) > 0) {
                return i;
            }
        }
        return -1;
    }
}
