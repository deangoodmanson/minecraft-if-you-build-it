package ifybi.mod.visitor;

import com.google.common.collect.ImmutableList;
import ifybi.mod.reader.SnapshotReader;
import ifybi.mod.state.Attraction;
import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;
import ifybi.mod.world.PlotSigns;
import ifybi.rules.attraction.Diamond;
import ifybi.rules.world.Pos;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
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
import net.minecraft.world.level.block.entity.SignBlockEntity;

/**
 * The villagers on the ballfield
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
 * <p>The fields come from the towns: each one a town has marked with an
 * {@code [Attraction]} sign is saved with it, so nothing here is. The exception
 * is a field an operator stamps, which is open straight away, town or no town,
 * until the server stops or a sign marks it.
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

	/** @param town whose Attraction this is, or null for a stamped field no sign has marked */
	private record Field(ServerLevel level, Diamond diamond, UUID town, List<Guest> guests) {

		boolean at(ServerLevel where, Pos home) {
			return level == where && diamond.home().equals(home);
		}

		/** A template position on this field, whichever way it faces and whatever its size. */
		BlockPos place(BlockPos at) {
			Pos ground = diamond.place(at.getX() - HOME_PLATE.getX(), HOME_PLATE.getZ() - at.getZ());
			return new BlockPos(ground.x(), ground.y() + at.getY() - HOME_PLATE.getY(), ground.z());
		}

		/**
		 * Where a guest belongs: its spot, or the ground under it when nobody has
		 * built the bleachers there. Null when there is no room at any height.
		 */
		BlockPos spot(Guest guest) {
			BlockPos top = place(guest.spot.at());
			for (int y = top.getY(); y >= diamond.home().y(); y--) {
				BlockPos at = top.atY(y);
				if (standable(level, at)) {
					return at;
				}
			}
			return null;
		}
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
				follow(server);
				FIELDS.removeIf(field -> !tick(field));
			}
		});
		// Before the last save, so a clean stop leaves none in the world.
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> reset());
	}

	public static boolean isVisitor(Entity entity) {
		return entity.getTags().contains(TAG);
	}

	/** Starts sending Visitors to the stamped field whose north-west corner this is. */
	public static void open(ServerLevel level, BlockPos corner) {
		open(level, new Diamond(SnapshotReader.pos(corner.offset(HOME_PLATE)), 1, 0,
				Diamond.HALF_SCALE), null);
	}

	private static void open(ServerLevel level, Diamond diamond, UUID town) {
		close(field -> field.at(level, diamond.home()));
		FIELDS.add(new Field(level, diamond, town, SPOTS.stream().map(Guest::new).toList()));
	}

	private static void close(Predicate<Field> which) {
		FIELDS.removeIf(field -> {
			boolean closing = which.test(field);
			if (closing) {
				sendHome(field);
			}
			return closing;
		});
	}

	/** Opens and closes fields to match what the towns have marked. */
	private static void follow(MinecraftServer server) {
		for (ServerLevel level : server.getAllLevels()) {
			String dimension = level.dimension().location().toString();
			for (TownState town : Towns.all()) {
				if (!dimension.equals(town.dimension)) {
					continue;
				}
				for (Attraction marked : List.copyOf(town.attractions)) {
					if (level.isPositionEntityTicking(marked.sign()) && !signStands(level, marked)) {
						// Blown up, or fell with its wall: no player broke it, so nobody said.
						PlotSigns.forgetAttraction(town, marked.sign());
					} else if (FIELDS.stream().noneMatch(field -> field.level() == level
							&& town.id.equals(field.town()) && field.diamond().equals(marked.diamond()))) {
						open(level, marked.diamond(), town.id);
					}
				}
			}
		}
		close(field -> {
			if (field.town() == null) {
				return false;
			}
			TownState town = Towns.get(field.town());
			return town == null || town.attractions.stream()
					.noneMatch(marked -> marked.diamond().equals(field.diamond()));
		});
	}

	private static boolean signStands(ServerLevel level, Attraction marked) {
		return level.getBlockEntity(marked.sign()) instanceof SignBlockEntity sign
				&& PlotSigns.header(sign).equals(PlotSigns.ATTRACTION);
	}

	/** Sends everyone home and forgets every field. */
	public static void reset() {
		FIELDS.forEach(Visitors::sendHome);
		FIELDS.clear();
	}

	/** The Visitors on the stamped field at this corner, in {@link #SPOTS} order. */
	public static List<Villager> at(ServerLevel level, BlockPos corner) {
		return on(level, corner.offset(HOME_PLATE));
	}

	/** The Visitors on the field with this home plate, in {@link #SPOTS} order. */
	public static List<Villager> on(ServerLevel level, BlockPos home) {
		return FIELDS.stream()
				.filter(field -> field.at(level, SnapshotReader.pos(home)))
				.flatMap(field -> field.guests().stream())
				.map(guest -> guest.villager)
				.filter(villager -> villager != null && villager.isAlive())
				.toList();
	}

	// ------------------------------------------------------------- the day

	/** One check of one field; false when the field is no longer there. */
	private static boolean tick(Field field) {
		ServerLevel level = field.level();
		BlockPos plate = block(field.diamond().home());
		if (!level.isPositionEntityTicking(plate)) {
			return true;
		}
		if (field.town() == null && !level.getBlockState(plate).is(Blocks.WHITE_CARPET)) {
			sendHome(field);
			return false;
		}
		long time = level.getDayTime() % 24000;
		if (time < ARRIVE || time >= LEAVE || !playable(field)) {
			sendHome(field);
			return true;
		}
		for (Guest guest : field.guests()) {
			tick(field, guest);
		}
		return true;
	}

	/**
	 * All four bases are down, and a town's are still inside its Claim. A marked
	 * field that fails this only empties: put the base back and they return.
	 */
	private static boolean playable(Field field) {
		ServerLevel level = field.level();
		for (Pos base : field.diamond().bases()) {
			BlockPos at = block(base);
			if (level.isLoaded(at) && !level.getBlockState(at).is(Blocks.WHITE_CARPET)) {
				return false;
			}
			if (field.town() != null && Towns.at(level, at) != Towns.get(field.town())) {
				return false;
			}
		}
		return true;
	}

	private static BlockPos block(Pos at) {
		return new BlockPos(at.x(), at.y(), at.z());
	}

	private static void tick(Field field, Guest guest) {
		ServerLevel level = field.level();
		BlockPos nominal = field.place(guest.spot.at());
		if (guest.gone || !level.isPositionEntityTicking(nominal)) {
			return;
		}
		BlockPos room = field.spot(guest);
		BlockPos spot = room == null ? nominal : room;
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
			guest.villager = room == null ? null : arrive(level, room);
			guest.lost = 0;
			return;
		}

		RandomSource random = villager.getRandom();
		int roam = guest.spot.roam();
		if (away(villager, spot) > roam + SLACK) {
			if (++guest.lost > LOST_CHECKS) {
				putBack(guest, room);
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
			BlockPos watch = field.place(guest.spot.at().equals(MOUND) ? HOME_PLATE : MOUND);
			villager.getBrain().setMemory(MemoryModuleType.LOOK_TARGET,
					new BlockPosTracker(watch.above()));
		}
	}

	/** Out of a boat, a pit or a locked room, and onto its spot if there is room there. */
	private static void putBack(Guest guest, BlockPos spot) {
		Villager villager = guest.villager;
		guest.lost = 0;
		if (spot == null) {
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
