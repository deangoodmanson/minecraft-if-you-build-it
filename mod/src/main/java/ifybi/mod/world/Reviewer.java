package ifybi.mod.world;

import ifybi.mod.state.TownState;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Reviewer's presence at a Visit (docs/mechanics/08-reviewer-and-scoring.md:
 * "The Reviewer appears at the Town Hall, walks the roads for a minute, and
 * posts the Review"). The judgment itself is made on the dawn's snapshot in
 * {@code ifybi.mod.dawn.TownDawn}; everything here is theater on the server
 * thread, run after that Result lands, and never blocks a Review from being
 * posted if it fails.
 *
 * <p>A cartographer villager for a distinct outfit, tagged and named, walking
 * the up-to-60-road-block path {@code ifybi.mod.dawn.TownDawn} carries out of
 * the worker in its {@code Result} (docs/m2/world-notes.md, decision 5): one
 * {@link net.minecraft.world.entity.ai.navigation.PathNavigation#moveTo}
 * target after the last, in the breadth-first order the dawn found them,
 * moving on once the villager arrives or after 40 ticks, whichever is first,
 * so one blocked step never strands the whole walk.
 */
public final class Reviewer {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/dawn");

	/** Vanilla scoreboard tag; never a Puppet, never persisted, never protected. */
	public static final String TAG = "ifybi_reviewer";

	/** "About a minute" backstop (08) — however far the walk itself has gotten. */
	private static final int LIFETIME_TICKS = 1200;

	/** Move to the next road position after this many ticks on the current one. */
	private static final int LEG_TICKS = 40;

	private record Expiry(UUID entity, ServerLevel level, long removeAtTick) {
	}

	/** One Reviewer's own walk: the path, which leg it is on, and when that leg started. */
	private static final class Walk {
		final UUID entity;
		final ServerLevel level;
		final List<BlockPos> path;
		int leg;
		long legStartedAtTick;

		Walk(UUID entity, ServerLevel level, List<BlockPos> path, long now) {
			this.entity = entity;
			this.level = level;
			this.path = path;
			this.leg = 0;
			this.legStartedAtTick = now;
		}
	}

	private static final List<Expiry> DUE = new ArrayList<>();
	private static final List<Walk> WALKING = new ArrayList<>();

	private Reviewer() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			long now = server.getTickCount();
			tickWalks(now);
			tickDespawns(now);
		});
	}

	private static void tickDespawns(long now) {
		if (DUE.isEmpty()) {
			return;
		}
		Iterator<Expiry> it = DUE.iterator();
		while (it.hasNext()) {
			Expiry e = it.next();
			if (now < e.removeAtTick()) {
				continue;
			}
			Entity entity = e.level().getEntity(e.entity());
			if (entity != null) {
				entity.discard();
			}
			it.remove();
		}
	}

	/**
	 * One target after the previous is reached or after {@link #LEG_TICKS}
	 * ticks, in sequence; the walk stops advancing (but the villager itself is
	 * left to the usual despawn timer) once the path runs out.
	 */
	private static void tickWalks(long now) {
		if (WALKING.isEmpty()) {
			return;
		}
		Iterator<Walk> it = WALKING.iterator();
		while (it.hasNext()) {
			Walk w = it.next();
			Entity entity = w.level.getEntity(w.entity);
			if (!(entity instanceof Villager villager) || !villager.isAlive()) {
				it.remove();
				continue;
			}
			boolean arrived = villager.getNavigation().isDone();
			boolean timedOut = now - w.legStartedAtTick >= LEG_TICKS;
			if (!arrived && !timedOut) {
				continue;
			}
			w.leg++;
			if (w.leg >= w.path.size()) {
				it.remove();
				continue;
			}
			w.legStartedAtTick = now;
			moveTo(villager, w.path.get(w.leg));
		}
	}

	private static void moveTo(Villager villager, BlockPos target) {
		try {
			villager.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5,
					0.5);
		} catch (RuntimeException e) {
			// "If navigation fails, still post the Review" (08) is true a
			// fortiori of one leg of the walk failing: the next tick just
			// tries the leg after it once LEG_TICKS is up.
			LOG.debug("Reviewer: a leg of the walk failed, the Review still posts: {}",
					e.toString());
		}
	}

	/**
	 * Spawn the Reviewer at the Town Hall and walk it the given road path, up
	 * to about a minute, then despawn it. Never throws: a Visit's Review is
	 * already posted by the time this runs, and "if navigation fails, still
	 * post the Review" (08) is true a fortiori of the whole presentation
	 * failing.
	 *
	 * @param path up to 60 road positions out from the Hall, in breadth-first
	 *             order ({@code ifybi.mod.dawn.TownDawn.Result#roadWalk}); an
	 *             empty path (no road found at all) leaves the Reviewer
	 *             standing at the Hall, which is still "appears... and posts
	 *             the Review" — a walk with nowhere to go is not a failure to
	 *             post one.
	 */
	public static void visit(ServerLevel level, TownState state, List<BlockPos> path) {
		try {
			BlockPos hall = state.hall;
			Villager villager = EntityType.VILLAGER.create(level, EntitySpawnReason.COMMAND);
			if (villager == null) {
				return;
			}
			villager.snapTo(hall.getX() + 0.5, hall.getY(), hall.getZ() + 0.5, 0F, 0F);
			villager.setCustomName(Component.literal("Reviewer"));
			villager.setCustomNameVisible(true);
			villager.setPersistenceRequired();
			villager.addTag(TAG);
			try {
				ResourceKey<VillagerProfession> cartographer = ResourceKey.create(
						Registries.VILLAGER_PROFESSION,
						ResourceLocation.withDefaultNamespace("cartographer"));
				villager.setVillagerData(
						villager.getVillagerData().withProfession(level.registryAccess(), cartographer));
			} catch (RuntimeException e) {
				LOG.debug("Reviewer: could not set the cartographer outfit: {}", e.toString());
			}
			level.addFreshEntity(villager);
			long now = level.getServer().getTickCount();
			if (!path.isEmpty()) {
				moveTo(villager, path.get(0));
				WALKING.add(new Walk(villager.getUUID(), level, path, now));
			}
			DUE.add(new Expiry(villager.getUUID(), level, now + LIFETIME_TICKS));
		} catch (RuntimeException e) {
			LOG.warn("{}: the Reviewer could not appear: {}", state.town.name(), e.toString());
		}
	}
}
