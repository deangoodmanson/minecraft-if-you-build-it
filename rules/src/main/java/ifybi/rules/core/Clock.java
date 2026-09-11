package ifybi.rules.core;

/**
 * The Town's own dawn counter, injected per ADR-0005: nothing in the rules reads
 * a world clock. A test advances a day by advancing the clock and calling the
 * dawn rule again.
 */
public interface Clock {

    /** The current day, the Town's dawn counter (docs/02-domain-model.md, "Time"). */
    int today();

    /** A clock fixed at one day. */
    static Clock fixed(int day) {
        return () -> day;
    }

    /** A clock the caller advances. */
    final class Mutable implements Clock {
        private int day;

        public Mutable(int startDay) {
            this.day = startDay;
        }

        @Override
        public int today() {
            return day;
        }

        /** Advance one dawn and return the new day. */
        public int advance() {
            return ++day;
        }

        public void set(int day) {
            this.day = day;
        }
    }
}
