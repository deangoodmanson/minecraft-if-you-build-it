package ifybi.mod.puppet;

import ifybi.rules.domain.JobKind;
import net.minecraft.resources.ResourceLocation;

/**
 * Job to vanilla profession (docs/mechanics/03-structures.md, the Workplace
 * table; docs/mechanics/06-residents-and-jobs.md, "Puppets").
 *
 * <p>One table, in one place, because two things read it: the Puppet, which
 * wears the profession and works its workstation with vanilla animations, and
 * the reader, which learns what a Job's <b>anchor</b> is from the profession's
 * own point-of-interest type rather than from a list of block ids
 * ({@link ifybi.mod.reader.BlockCatalog}). The profession's name and its POI
 * type's name are the same string in vanilla, which is what makes that work.
 */
public final class Professions {

	private Professions() {
	}

	/** The vanilla profession's path, which is also its workstation POI type's. */
	public static String of(JobKind job) {
		return switch (job) {
			case FARMER -> "farmer";
			case BUTCHER -> "butcher";
			case SHEPHERD -> "shepherd";
			case LUMBERJACK -> "fletcher";
			case FISHER -> "fisherman";
			case QUARRIER -> "mason";
			case SMITH -> "armorer";
			case SCHOLAR -> "cleric";
			case TEACHER -> "librarian";
			case MINE_WORKER -> "toolsmith";
		};
	}

	public static ResourceLocation id(JobKind job) {
		return ResourceLocation.withDefaultNamespace(of(job));
	}
}
