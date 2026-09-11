package ifybi.rules.domain;

/**
 * The Agent's report on a House (docs/mechanics/14-agent.md).
 *
 * @param appeal      0 to 100, neutral at 50 until the first Appraisal
 * @param appraisedOn day of the last Appraisal, or null while unappraised
 * @param bookedFor   the booked dawn, or null when no visit is pending
 * @param advice      one sentence; empty without the rating service
 */
public record Appraisal(Integer appeal, Integer appraisedOn, Integer bookedFor, String advice) {

    public Appraisal {
        if (appeal != null && (appeal < 0 || appeal > 100)) {
            throw new IllegalArgumentException("appeal out of 0..100: " + appeal);
        }
        advice = advice == null ? "" : advice;
    }

    /** Neutral and unvisited; what a House carries from certification. */
    public static Appraisal unappraised(int neutralAppeal, int bookedFor) {
        return new Appraisal(neutralAppeal, null, bookedFor, "");
    }

    /** The standing Appeal, neutral until the first visit. */
    public int appealOrNeutral(int neutral) {
        return appeal == null ? neutral : appeal;
    }

    /** True once the Agent has been; the Lease may not hold a Household before this. */
    public boolean appraised() {
        return appraisedOn != null;
    }

    public AppraisalState state(int today, int reappraisalDays, boolean blocksChanged) {
        if (appraisedOn == null) {
            return bookedFor != null ? AppraisalState.BOOKED : AppraisalState.UNAPPRAISED;
        }
        if (bookedFor != null) {
            return AppraisalState.BOOKED;
        }
        boolean intervalPassed = today - appraisedOn >= reappraisalDays;
        return intervalPassed && blocksChanged ? AppraisalState.STALE : AppraisalState.CURRENT;
    }

    public Appraisal booked(int day) {
        return new Appraisal(appeal, appraisedOn, day, advice);
    }

    public Appraisal appraised(int appeal, int day, String advice) {
        return new Appraisal(appeal, day, null, advice);
    }

    /** Derived, per docs/02-domain-model.md. */
    public enum AppraisalState {
        UNAPPRAISED,
        BOOKED,
        CURRENT,
        STALE
    }
}
