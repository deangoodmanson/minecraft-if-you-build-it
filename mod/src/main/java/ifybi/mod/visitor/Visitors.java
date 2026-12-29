package ifybi.mod.visitor;

import com.google.common.collect.ImmutableList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.behavior.LookAtTargetSink;
import net.minecraft.world.entity.ai.behavior.MoveToTargetSink;
import net.minecraft.world.entity.ai.behavior.Swim;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.level.block.Blocks;

/**
 * Prototype: the villagers on the ballfield
 * (docs/specs/ballfield-tourism.md, "Visitors on the field").
 *
 * <p>A Visitor is a vanilla villager with every vanilla behaviour taken out of
 * its brain. Looking for a bed, a workstation, a partner or a village are all
 * behaviours, so with those gone it can do none of them, and no mixin is needed
 * (ADR-0002). What is left is swimming, walking to a target, and looking at
 * one, and this class sets the targets.
 *
 * <p>Visitors are never meant to outlive the day. The live ones are held here,
 * by instance; a tagged villager that loads and is not one of them was saved by
 * a crash or an unloaded chunk, and is removed.
 *
 * <p><b>Prototype limits.</b> Fields are remembered only until the server
 * stops, and only a stamped field is known. The {@code [Attraction]} sign and
 * its saved Plot replace both (Phase 1b).
 */
public final class Visitors {

	/** Vanilla scoreboard tag; never a Puppet. */
	public static final String TAG = "ifybi_visitor";

	/** Morning to late afternoon; monsters start to spawn outdoors near 13,000. */
	private static final int ARRIVE = 1000;
	private static final int LEAVE = 11500;

	private static final int CHECK_TICKS = 20;
	/** How far past its own patch a Visitor may be before it is called back. */
	private static final int SLACK = 3;
	/** Checks spent out of place before it is put back: a walk home that failed. */
	private static final int LOST_CHECKS = 15;
	private static final float SPEED = 0.5F;

	/** A place to be, from the field's north-west corner, and how far to stray from it. */
	public record Spot(BlockPos at, int roam) {
	}

	private static final BlockPos HOME_PLATE = new BlockPos(10, 1, 40);
	private static final BlockPos MOUND = new BlockPos(16, 1, 34);

	/** Positions in the template; see the map in the spec. */
	public static final List<Spot> SPOTS = List.of(
			new Spot(MOUND, 1),
			new Spot(new BlockPos(9, 1, 41), 1),    // catcher
			new Spot(new BlockPos(22, 1, 37), 2),   // first base
			new Spot(new BlockPos(16, 1, 24), 3),   // shortstop
			new Spot(new BlockPos(29, 1, 21), 5),   // centre field
			new Spot(new BlockPos(16, 3, 45), 1),   // bleachers
			new Spot(new BlockPos(21, 3, 45), 1),
			new Spot(new BlockPos(4, 1, 43), 1));   // snack stand counter

	/** One Visitor's day. A null villager has not arrived yet or was unloaded. */
	private static final class Guest {
		final Spot spot;
		Villager villager;
		int lost;
		boolean gone;

		Guest(Spot spot) {
			this.spot = spot;
		}
	}

	private record Field(ServerLevel level, BlockPos corner, List<Guest> guests) {
	}

	private static final List<Field> FIELDS = new ArrayList<>();
	private static final Set<Villager> LIVE = Collections.newSetFromMap(new IdentityHashMap<>());
	private static final List<Entity> STALE = new ArrayList<>();

	private Visitors() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (isVisitor(entity) && !LIVE.contains(entity)) {
				// Not from inside the load itself.
				STALE.add(entity);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			STALE.forEach(Entity::discard);
			STALE.clear();
			if (server.getTickCount() % CHECK_TICKS == 0) {
				FIELDS.removeIf(field -> !tick(field));
			}
		});
		// Before the last save, so a clean stop leaves none in the world.
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> reset());
	}

	public static boolean isVisitor(Entity entity) {
		return entity.getTags().contains(TAG);
	}

	/** Starts sending Visitors to the field whose north-west corner this is. */
	public static void open(ServerLevel level, BlockPos corner) {
		FIELDS.removeIf(field -> {
			boolean same = field.level() == level && field.corner().equals(corner);
			if (same) {
				sendHome(field);
			}
			return same;
		});
		FIELDS.add(new Field(level, corner.immutable(), SPOTS.stream().map(Guest::new).toList()));
	}

	/** Sends everyone home and forgets every field. */
	public static void reset() {
		FIELDS.forEach(Visitors::sendHome);
		FIELDS.clear();
	}

	/** The Visitors on the field at this corner, in {@link #SPOTS} order. */
	public static List<Villager> at(ServerLevel level, BlockPos corner) {
		return FIELDS.stream()
				.filter(field -> field.level() == level && field.corner().equals(corner))
				.flatMap(field -> field.guests().stream())
				.map(guest -> guest.villager)
				.filter(villager -> villager != null && villager.isAlive())
				.toList();
	}

	// ------------------------------------------------------------- the day

	/** One check of one field; false when the field is no longer there. */
	private static boolean tick(Field field) {
		ServerLevel level = field.level();
		BlockPos plate = field.corner().offset(HOME_PLATE);
		if (!level.isPositionEntityTicking(plate)) {
			return true;
		}
		if (!level.getBlockState(plate).is(Blocks.WHITE_CARPET)) {
			sendHome(field);
			return false;
		}
		long time = level.getDayTime() % 24000;
		if (time < ARRIVE || time >= LEAVE) {
			sendHome(field);
			return true;
		}
		for (Guest guest : field.guests()) {
			tick(field, guest);
		}
		return true;
	}

	private static void tick(Field field, Guest guest) {
		ServerLevel level = field.level();
		BlockPos spot = field.corner().offset(guest.spot.at());
		if (guest.gone || !level.isPositionEntityTicking(spot)) {
			return;
		}
		Villager villager = guest.villager;
		if (villager != null && villager.isDeadOrDying()) {
			// Killed: the place stays empty until tomorrow.
			LIVE.remove(villager);
			guest.villager = null;
			guest.gone = true;
			return;
		}
		if (villager == null || villager.isRemoved()) {
			LIVE.remove(villager);
			guest.villager = standable(level, spot) ? arrive(level, spot) : null;
			guest.lost = 0;
			return;
		}

		RandomSource random = villager.getRandom();
		int roam = guest.spot.roam();
		if (away(villager, spot) > roam + SLACK) {
			if (++guest.lost > LOST_CHECKS) {
				putBack(level, guest, spot);
			} else {
				walk(villager, spot);
			}
			return;
		}
		guest.lost = 0;
		if (random.nextInt(6) == 0) {
			BlockPos next = spot.offset(random.nextInt(2 * roam + 1) - roam, 0,
					random.nextInt(2 * roam + 1) - roam);
			if (standable(level, next)) {
				walk(villager, next);
			}
		} else if (villager.getNavigation().isDone()) {
			// The pitcher watches the plate and everyone else the pitcher.
			BlockPos watch = field.corner().offset(guest.spot.at().equals(MOUND) ? HOME_PLATE : MOUND);
			villager.getBrain().setMemory(MemoryModuleType.LOOK_TARGET,
					new BlockPosTracker(watch.above()));
		}
	}

	/** Out of a boat, a pit or a locked room, and onto its spot if there is room there. */
	private static void putBack(ServerLevel level, Guest guest, BlockPos spot) {
		Villager villager = guest.villager;
		guest.lost = 0;
		if (!standable(level, spot)) {
			// Built over. It comes back once the spot is clear again.
			LIVE.remove(villager);
			villager.discard();
			guest.villager = null;
			return;
		}
		villager.stopRiding();
		villager.getNavigation().stop();
		villager.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, villager.getYRot(), 0F);
	}

	private static void sendHome(Field field) {
		for (Guest guest : field.guests()) {
			if (guest.villager != null) {
				LIVE.remove(guest.villager);
				guest.villager.discard();
			}
			guest.villager = null;
			guest.lost = 0;
			guest.gone = false;
		}
	}

	// --------------------------------------------------------- one villager

	private static Villager arrive(ServerLevel level, BlockPos spot) {
		Villager villager = EntityType.VILLAGER.create(level, EntitySpawnReason.COMMAND);
		if (villager == null) {
			return null;
		}
		villager.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0F, 0F);
		villager.addTag(TAG);
		villager.setPersistenceRequired();
		// No food, so no breeding, and no walking off with the town's crops.
		villager.setCanPickUpLoot(false);
		calm(villager.getBrain());
		LIVE.add(villager);
		if (!level.addFreshEntity(villager)) {
			LIVE.remove(villager);
			return null;
		}
		return villager;
	}

	/** Leaves only what {@link #walk} and the look target need. */
	private static void calm(Brain<Villager> brain) {
		brain.removeAllBehaviors();
		brain.addActivity(Activity.CORE, 0, ImmutableList.of(
				new Swim<>(0.8F), new LookAtTargetSink(45, 90), new MoveToTargetSink()));
		brain.setCoreActivities(Set.of(Activity.CORE));
		brain.setDefaultActivity(Activity.CORE);
		brain.useDefaultActivity();
	}

	private static void walk(Villager villager, BlockPos to) {
		villager.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(to, SPEED, 0));
		villager.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new BlockPosTracker(to.above()));
	}

	private static double away(Villager villager, BlockPos spot) {
		return Math.max(Math.abs(villager.getY() - spot.getY()),
				Math.max(Math.abs(villager.getX() - spot.getX() - 0.5),
						Math.abs(villager.getZ() - spot.getZ() - 0.5)));
	}

	/** Room for a villager, with something under it. */
	private static boolean standable(ServerLevel level, BlockPos at) {
		return level.noCollision(EntityType.VILLAGER.getSpawnAABB(
						at.getX() + 0.5, at.getY() + 0.1, at.getZ() + 0.5))
				&& !level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty();
	}
}
