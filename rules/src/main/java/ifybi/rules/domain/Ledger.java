package ifybi.rules.domain;

/**
 * A Town's running balance in marks (docs/mechanics/12-economy.md). Rent is
 * credited here and whole currency items are moved to the Treasury from it.
 *
 * @param marks         may go negative only transiently, during payroll
 * @param lostMarks     rent lost to a full Treasury, cumulative
 * @param treasuryUnits whole currency items sitting in the Treasury chest
 * @param lastSettledOn the day of the last settlement
 */
public record Ledger(double marks, double lostMarks, long treasuryUnits, int lastSettledOn) {

    public static Ledger empty() {
        return new Ledger(0, 0, 0, 0);
    }

    public Ledger credit(double m) {
        return new Ledger(marks + m, lostMarks, treasuryUnits, lastSettledOn);
    }

    public Ledger debit(double m) {
        return new Ledger(marks - m, lostMarks, treasuryUnits, lastSettledOn);
    }

    public Ledger withMarks(double m) {
        return new Ledger(m, lostMarks, treasuryUnits, lastSettledOn);
    }

    public Ledger withLost(double lost) {
        return new Ledger(marks, lost, treasuryUnits, lastSettledOn);
    }

    public Ledger withTreasury(long units) {
        return new Ledger(marks, lostMarks, units, lastSettledOn);
    }

    public Ledger settledOn(int day) {
        return new Ledger(marks, lostMarks, treasuryUnits, day);
    }

    /** Everything the town can spend right now, in marks, chest and ledger together. */
    public double spendableMarks(double marksPerUnit) {
        return marks + treasuryUnits * marksPerUnit;
    }
}
