package ifybi.mod.world;

import ifybi.mod.state.Incident;
import ifybi.mod.state.TownState;
import ifybi.rules.Config;
import ifybi.rules.needs.NeedsRules;
import ifybi.rules.structures.RoadReport;
import ifybi.rules.structures.RoadRules;
import ifybi.rules.world.Block;
import ifybi.rules.world.Box;
import ifybi.rules.world.Column;
import ifybi.rules.world.Pos;
import ifybi.rules.world.Snapshot;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.phys.AABB;

/**
 * Safety, measured (docs/mechanics/07-basic-needs.md, "Safety").
 *
 * <pre>
 * safety = 100
 *        − 30 × (share of surface blocks within 16 of a Structure spawnable at night)
 *        − 20 × (share of road blocks with light under 8)
 *        − 10 × (hostile mobs inside the Claim, capped at 1.0 per 10 mobs)
 *        − 15 while the Border is breached
 *        − incidents
 * </pre>
 *
 * <p>The arithmetic is {@link NeedsRules#safety}; this is where its four shares
 * come from. Three of them are read off a {@link Snapshot} on the worker; the
 * mob count is the one thing that cannot be, because a mob is an entity and
 * entities are the server thread's ({@link #hostilesIn}).
 *
 * <p>M1a held Safety at 100 and said so in its notes. This is what replaces it.
 */
public final class Safety {

	/** "surface blocks within 16 of a Structure" (07). */
	public static final int NEAR_STRUCTURE = 16;

	private Safety() {
	}

	/**
	 * The four measures, and the largest of them in words for the Notice Board
	 * and the Town screen.
	 *
	 * @param worst the single largest term of the sum, in words, <b>already
	 *              naming where it is</b> — "spawnable ground near 9000 -60 8995"
	 *              (07, "Monitoring"). Empty when nothing is worth reporting
	 */
	public record Measure(double score, double spawnableShare, double darkRoadShare,
			int hostiles, boolean breached, double incidentPenalty, String worst) {
	}

	/** The spawnable share, and the block that stands for it. */
	public record Spawnable(double share, Pos at) {
	}

	/**
	 * @param structures the entry-door column of every certified Structure
	 * @param roads      the road column each Structure's door path reaches, in
	 *                   the same order; a null means that door found no road
	 * @param leak       the Border's open column when it is breached, else null
	 */
	public static Measure measure(Config cfg, Snapshot snap, Column hall, List<Column> structures,
			List<Column> roads, int hostiles, boolean breached, Column leak,
			double incidentPenalty) {
		Spawnable spawnable = spawnable(cfg, snap, structures);
		RoadReport report = RoadRules.measure(cfg, snap, hall, roads);
		double dark = report.countedBlocks() == 0 ? 0 : 1 - report.quality().lit();
		double score = NeedsRules.safety(cfg, spawnable.share(), dark, hostiles, breached,
				incidentPenalty);
		return new Measure(score, spawnable.share(), dark, hostiles, breached, incidentPenalty,
				worst(cfg, spawnable.share(), spawnable.at(), dark, report.unlitAt(), hostiles,
						breached, leak, incidentPenalty));
	}

	/**
	 * The share of surface blocks near a Structure that a hostile mob could spawn
	 * on at night: solid ground, two blocks of air above it, and block light
	 * under {@code needs.safety.minLight}. Sky light is not in the snapshot by
	 * design, so this is the night the town has to survive, whatever time it is
	 * when the check runs.
	 *
	 * <p>The block it hands back with the share is the spawnable one <b>closest
	 * to a Structure</b>, ties broken by scan order, because "spawnable ground
	 * north of the mill" (07) is a direction to walk in and the nearest dark
	 * block is the one worth naming.
	 */
	public static Spawnable spawnable(Config cfg, Snapshot snap, List<Column> structures) {
		if (structures.isEmpty()) {
			return new Spawnable(0, null);
		}
		int minLight = cfg.i("structures.house.minLight");
		Box box = snap.bounds();
		int considered = 0;
		int spawnable = 0;
		Pos worstAt = null;
		int worstDistance = Integer.MAX_VALUE;
		for (int z = box.minZ(); z <= box.maxZ(); z++) {
			for (int x = box.minX(); x <= box.maxX(); x++) {
				int distance = distanceToStructure(structures, x, z);
				if (distance > NEAR_STRUCTURE) {
					continue;
				}
				int y = snap.surfaceY(x, z);
				if (y == Snapshot.NO_SURFACE) {
					continue;
				}
				Block ground = snap.block(x, y, z);
				if (!ground.solid() || ground.fluid().present()) {
					continue;
				}
				Block above = snap.block(x, y + 1, z);
				Block above2 = snap.block(x, y + 2, z);
				if (!above.passable() || !above2.passable()) {
					continue;
				}
				considered++;
				if (snap.blockLight(x, y + 1, z) < minLight) {
					spawnable++;
					if (distance < worstDistance) {
						worstDistance = distance;
						worstAt = new Pos(x, y, z);
					}
				}
			}
		}
		return new Spawnable(considered == 0 ? 0 : (double) spawnable / considered, worstAt);
	}

	/** Chebyshev distance to the nearest Structure column; the box's own metric. */
	private static int distanceToStructure(List<Column> structures, int x, int z) {
		int best = Integer.MAX_VALUE;
		for (Column c : structures) {
			int d = Math.max(Math.abs(c.x() - x), Math.abs(c.z() - z));
			if (d < best) {
				best = d;
			}
		}
		return best;
	}

	/**
	 * "the single largest penalty on each, in words: 'Safety 62: spawnable ground
	 * north of the mill'" (07, "Monitoring"). The mill is the Reviewer's job — a
	 * town has no landmarks until M4 — so the words name the block instead, which
	 * is what every other position in the interface does (PRD N3).
	 *
	 * <p>Public because the hourly {@link ifybi.mod.dawn.SafetyClock} recomputes
	 * the score without re-walking the road graph and wants the same sentence.
	 */
	public static String worst(Config cfg, double spawnable, Pos spawnableAt, double dark,
			Pos darkAt, int hostiles, boolean breached, Column leak, double incidents) {
		double a = cfg.d("needs.safety.spawnableWeight") * clamp01(spawnable);
		double b = cfg.d("needs.safety.darkRoadWeight") * clamp01(dark);
		double c = cfg.d("needs.safety.mobsWeight")
				* Math.min(1.0, hostiles / cfg.d("needs.safety.mobsPerFullPenalty"));
		double d = breached ? cfg.d("needs.safety.breachPenalty") : 0;
		double best = Math.max(Math.max(a, b), Math.max(Math.max(c, d), incidents));
		if (best <= 0.5) {
			return "";
		}
		if (best == a) {
			return spawnableAt == null
					? "spawnable ground beside the buildings"
					: "spawnable ground near " + at(spawnableAt);
		}
		if (best == b) {
			return darkAt == null ? "unlit roads" : "unlit road at " + at(darkAt);
		}
		if (best == c) {
			return hostiles + " hostile mob(s) inside the Claim";
		}
		if (best == d) {
			return leak == null
					? "the Border is breached"
					: "the Border is open at " + leak.x() + " " + leak.z();
		}
		return "recent incidents";
	}

	/** A block position in the interface's own shape: "x y z" (PRD N3). */
	private static String at(Pos pos) {
		return pos.x() + " " + pos.y() + " " + pos.z();
	}

	private static double clamp01(double v) {
		return Math.min(1, Math.max(0, v));
	}

	// ---- the server thread's half ----------------------------------------

	/**
	 * Hostile mobs inside the Claim, counted on the server thread because an
	 * entity list is not safe off it. "Hostile mobs still spawn where the rules
	 * of vanilla allow. Safety is the player's job, not the claim's" (02).
	 */
	public static int hostilesIn(ServerLevel level, TownState state) {
		if (state.town == null || !state.town.claim().measured()) {
			return 0;
		}
		var box = state.town.claim().box();
		AABB aabb = new AABB(box.minX(), level.getMinY(), box.minZ(),
				box.maxX() + 1.0, level.getMaxY(), box.maxZ() + 1.0);
		int n = 0;
		for (Entity entity : level.getEntities((Entity) null, aabb,
				e -> e.getType().getCategory() == MobCategory.MONSTER)) {
			if (state.claims(entity.blockPosition())) {
				n++;
			}
		}
		return n;
	}

	/** Record one incident, dropping the ones that have decayed away (07). */
	public static void note(Config cfg, TownState state, String kind, int today) {
		state.incidents.removeIf(i -> i.spent(cfg, today));
		state.incidents.add(new Incident(kind, today));
	}

	/** The standing incident penalty today, after decay. */
	public static double incidentPenalty(Config cfg, TownState state, int today) {
		double total = 0;
		for (Incident incident : state.incidents) {
			total += incident.penalty(cfg, today);
		}
		return total;
	}

	/** True when a hostile mob stands within 8 blocks of any of the town's Puppets. */
	public static boolean mobNearAPuppet(ServerLevel level, TownState state) {
		for (java.util.UUID entityId : state.puppets.values()) {
			Entity puppet = level.getEntity(entityId);
			if (puppet == null) {
				continue;
			}
			BlockPos at = puppet.blockPosition();
			AABB near = new AABB(at).inflate(8);
			if (!level.getEntities((Entity) null, near,
					e -> e.getType().getCategory() == MobCategory.MONSTER).isEmpty()) {
				return true;
			}
		}
		return false;
	}
}
