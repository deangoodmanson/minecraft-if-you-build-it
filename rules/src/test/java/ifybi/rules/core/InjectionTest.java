package ifybi.rules.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Time and randomness are injected, per ADR-0005. */
class InjectionTest {

    @Test
    void aTestAdvancesADayByAdvancingTheClock() {
        Clock.Mutable clock = new Clock.Mutable(1);
        assertEquals(1, clock.today());
        assertEquals(2, clock.advance());
        assertEquals(2, clock.today());
        clock.set(40);
        assertEquals(40, clock.today());
        assertEquals(7, Clock.fixed(7).today());
    }

    @Test
    void theSameSeedGivesTheSameRun() {
        Dice a = new Dice(4242);
        Dice b = new Dice(4242);
        for (int i = 0; i < 1000; i++) {
            assertEquals(a.next(), b.next(), 0.0);
        }
    }

    @Test
    void chanceIsBoundedAtBothEnds() {
        Dice dice = new Dice(1);
        for (int i = 0; i < 100; i++) {
            assertFalse(dice.chance(0));
            assertFalse(dice.chance(-1));
            assertTrue(dice.chance(1));
            assertTrue(dice.chance(2));
        }
    }

    @Test
    void weightedPicksInProportionAndIgnoresZeroWeights() {
        Dice dice = new Dice(9);
        int[] counts = new int[3];
        for (int i = 0; i < 30000; i++) {
            counts[dice.weighted(List.of(1.0, 0.0, 3.0))]++;
        }
        assertEquals(0, counts[1], "a zero weight is never picked");
        assertEquals(0.25, counts[0] / 30000.0, 0.02);
        assertEquals(0.75, counts[2] / 30000.0, 0.02);
        assertEquals(-1, dice.weighted(List.of()), "nothing to pick");
        assertEquals(-1, dice.weighted(List.of(0.0, 0.0)), "every weight zero");
    }

    @Test
    void wholeOrFractionNeverReturnsANegative() {
        Dice dice = new Dice(3);
        assertEquals(0, dice.wholeOrFraction(-5));
        assertEquals(0, dice.wholeOrFraction(0));
        for (int i = 0; i < 1000; i++) {
            int n = dice.wholeOrFraction(2.5);
            assertTrue(n == 2 || n == 3, "got " + n);
        }
    }
}
