package ifybi.mod.world;

import ifybi.rules.Config;
import ifybi.rules.domain.JobKind;
import ifybi.rules.structures.Doors;
import ifybi.rules.structures.Faults;
import ifybi.rules.structures.WorkplaceCheck;
import ifybi.rules.structures.WorkplaceRules;
import ifybi.rules.structures.WorkplaceSpec;
import ifybi.rules.world.Pos;
import ifybi.rules.world.Snapshot;
import java.util.List;

/**
 * The world half's one call into the Workplace checklist
 * (docs/mechanics/03-structures.md, "Workplace"). The checklist itself — the
 * building on the House rows with the Job's anchor in the bed's place, the yard
 * or the radius or the building as the work area, the two Grades and the lower
 * of them — is {@link WorkplaceRules}, in the rules module, where a rule
 * belongs (ADR-0005).
 *
 * <p>M1b's world half carried a 700-line implementation of all of that behind
 * this name while the geometry contract was being written; the contract landed
 * and it is gone (docs/m1b/integration-notes.md). What is left here is what is
 * genuinely the mod's: a door that may not be a door, and a Job that has no
 * checklist to run.
 */
public final class Workplaces {

	private Workplaces() {
	}

	/**
	 * The whole Workplace checklist, entered at the building's entry door — the
	 * door the Plot's {@code [Work]} or {@code [School]} sign stands beside,
	 * which the world half already knows and the rules would otherwise look up
	 * again through the sign.
	 */
	public static WorkplaceCheck check(Config cfg, Snapshot snap, Pos door, JobKind job) {
		if (door == null || !snap.block(door).doorLike()) {
			return WorkplaceCheck.failed(List.of(Faults.NO_SIGNED_DOOR));
		}
		if (WorkplaceSpec.of(job) == null) {
			// An Ore Mine has its own checklist, in docs/mechanics/13-mines.md,
			// and it is M3 (docs/m1b/geometry-notes.md, note 16). A [Work] sign
			// naming one is refused where it is written (PlotSigns), so this is
			// only the guard for a Town record that already holds one.
			return WorkplaceCheck.failed(List.of("No Workplace checklist for " + job.key()
					+ " yet; an Ore Mine is marked with [Mine]"));
		}
		return WorkplaceRules.checkFromDoor(cfg, snap, Doors.canonical(snap, door), job);
	}
}
