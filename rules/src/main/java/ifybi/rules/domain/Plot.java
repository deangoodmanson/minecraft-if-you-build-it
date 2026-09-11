package ifybi.rules.domain;

import java.util.UUID;

/**
 * A player-marked region inside the Claim (docs/02-domain-model.md). Geometry
 * lives in the reader; the rules see the Plot's kind, its Certification, and
 * whichever of Lease, Appraisal, or OreMine its kind carries.
 *
 * @param wage      the owner's Wage for a School, in marks per worker per day.
 *                  A mine carries its Wage on its {@link OreMine}, as the domain
 *                  model has it; {@code null} for world-paid Workplaces
 * @param connected road-connected to the Town Hall; the reader supplies it, a
 *                  scenario states it
 */
public record Plot(
        UUID id,
        PlotKind kind,
        JobKind job,
        Product product,
        Certification certification,
        Appraisal appraisal,
        Lease lease,
        OreMine mine,
        Double wage,
        Notice notice,
        boolean connected) {

    public static Plot house(UUID id, Certification cert, Appraisal appraisal) {
        return new Plot(id, PlotKind.HOUSE, null, null, cert, appraisal, null, null, null, null,
                true);
    }

    public static Plot workplace(UUID id, JobKind job, Certification cert) {
        return new Plot(id, PlotKind.WORKPLACE, job, null, cert, null, null, null, null, null,
                true);
    }

    /** A School: a Workplace with job {@code teacher} and an owner-set Wage. */
    public static Plot school(UUID id, Certification cert, double wage) {
        return new Plot(id, PlotKind.WORKPLACE, JobKind.TEACHER, null, cert, null, null, null,
                wage, null, true);
    }

    public static Plot mine(UUID id, Product product, Certification cert, OreMine mine) {
        return new Plot(id, PlotKind.MINE, JobKind.MINE_WORKER, product, cert, null, null, mine,
                null, null, true);
    }

    public boolean certified() {
        return certification != null;
    }

    /** Certified and not under an unexpired spot-check notice. */
    public boolean operating(int today) {
        return certified() && (notice == null || !notice.active(today));
    }

    public int grade() {
        return certification == null ? 0 : certification.grade();
    }

    public int capacity() {
        return certification == null ? 0 : certification.capacity();
    }

    public boolean isHouse() {
        return kind == PlotKind.HOUSE;
    }

    public boolean isSchool() {
        return job == JobKind.TEACHER;
    }

    public boolean employs() {
        return kind == PlotKind.WORKPLACE || kind == PlotKind.MINE;
    }

    /** The owner-set Wage for an owner-paid Workplace; 0 for a world-paid one. */
    public double effectiveWage() {
        if (mine != null) {
            return mine.wage();
        }
        return wage == null ? 0 : wage;
    }

    public Plot withCertification(Certification c) {
        return new Plot(id, kind, job, product, c, appraisal, lease, mine, wage, notice, connected);
    }

    public Plot withAppraisal(Appraisal a) {
        return new Plot(id, kind, job, product, certification, a, lease, mine, wage, notice,
                connected);
    }

    public Plot withLease(Lease l) {
        return new Plot(id, kind, job, product, certification, appraisal, l, mine, wage, notice,
                connected);
    }

    public Plot withMine(OreMine m) {
        return new Plot(id, kind, job, product, certification, appraisal, lease, m, wage, notice,
                connected);
    }

    public Plot withWage(Double w) {
        return new Plot(id, kind, job, product, certification, appraisal, lease, mine, w, notice,
                connected);
    }

    public Plot withNotice(Notice n) {
        return new Plot(id, kind, job, product, certification, appraisal, lease, mine, wage, n,
                connected);
    }

    public Plot withConnected(boolean c) {
        return new Plot(id, kind, job, product, certification, appraisal, lease, mine, wage,
                notice, c);
    }
}
