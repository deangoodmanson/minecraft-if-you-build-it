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
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.behavior.LookAtTargetSink;
import net.minecraft.world.entity.ai.behavior.MoveToTargetSink;
import net.minecraft.world.entity.ai.behavior.Swim;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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

	/** Morning to late afternoon, then time to walk off; monsters start to spawn near 13,000. */
	private static final int ARRIVE = 1000;
	private static final int LEAVE = 11500;
	private static final int GONE = 12500;

	private static final int CHECK_TICKS = 20;
	/** How far past its own patch a Visitor may be before it is called back. */
	private static final int SLACK = 3;
	/** Checks spent out of place before it is put back: a walk home that failed. */
	private static final int LOST_CHECKS = 15;
	/** The same for the walk in from the cane, which on the largest field is some 75 blocks. */
	private static final int LONG_WALK_CHECKS = 60;
	private static final float SPEED = 0.5F;
	private static final float JOG = 0.7F;
	/** Checks from one swing to the next. */
	private static final int PITCH_CHECKS = 10;
	/** Every swing of this many is a hit, and the batter runs the bases. */
	private static final int HIT_EVERY = 3;
	/** How far from a base or the plate counts as there. */
	private static final double THERE = 1.2;

	/**
	 * A place to be, from the field's north-west corner, and how far to stray from it.
	 *
	 * @param roam 0 for someone who holds that very block: pitcher, catcher and batter
	 * @param from where in the crops a player comes from; null for someone who comes to watch
	 */
	public record Spot(BlockPos at, int roam, BlockPos from) {

		boolean player() {
			return from != null;
		}
	}

	private static final BlockPos HOME_PLATE = new BlockPos(10, 1, 40);
	private static final BlockPos MOUND = new BlockPos(16, 1, 34);
	/** To the batter's left and behind: where a swing ends up facing. */
	private static final BlockPos FOLLOW_THROUGH = new BlockPos(3, 1, 37);
	/** Between the stand and the bleachers, and straight back from there. */
	private static final BlockPos GATE = new BlockPos(11, 1, 47);
	private static final BlockPos BEHIND_GATE = new BlockPos(11, 1, 60);
	private static final int GATE_RANGE = 14;

	/** Positions in the template; see the map in the spec. */
	public static final List<Spot> SPOTS = List.of(
			new Spot(MOUND, 0, new BlockPos(37, 1, 13)),
			new Spot(new BlockPos(9, 1, 41), 0, new BlockPos(39, 1, 16)),    // catcher
			new Spot(new BlockPos(22, 1, 37), 2, new BlockPos(43, 1, 21)),   // first base
			new Spot(new BlockPos(16, 1, 24), 3, new BlockPos(27, 1, 6)),    // shortstop
			new Spot(new BlockPos(29, 1, 21), 5, new BlockPos(34, 1, 11)),   // centre field
			new Spot(new BlockPos(16, 3, 45), 1, null),                      // bleachers
			new Spot(new BlockPos(21, 3, 45), 1, null),
			new Spot(new BlockPos(4, 1, 43), 1, null),                       // snack stand counter
			new Spot(new BlockPos(9, 1, 39), 0, new BlockPos(41, 1, 18)));   // batter

	/** The batter's place in {@link #SPOTS}. */
	public static final int BATTER = 8;

	/** One Visitor's day. A null villager has not arrived yet or was unloaded. */
	private static final class Guest {
		final Spot spot;
		Villager villager;
		/** Where it comes in and goes out, once that has been worked out for the day. */
		BlockPos entrance;
		boolean came;
		/** Still walking in from the entrance. */
		boolean onWay;
		int lost;
		boolean gone;

		Guest(Spot spot) {
			this.spot = spot;
		}
	}

	private static final class Field {
		final ServerLevel level;
		final Diamond diamond;
		/** Whose Attraction this is, or null for a stamped field no sign has marked. */
		final UUID town;
		final List<Guest> guests = SPOTS.stream().map(Guest::new).toList();
		/** Checks since the first Visitor was due today: they come one at a time. */
		int checks;
		boolean leaving;
		int pitch;
		int swings;
		/** The base the batter is running to, 1 to 4 with 4 for home; 0 when batting. */
		int running;
		/** True for the one check in which the batter swings, and everyone shifts after it. */
		boolean swing;

		Field(ServerLevel level, Diamond diamond, UUID town) {
			this.level = level;
			this.diamond = diamond;
			this.town = town;
		}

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
				if (Entrances.standable(level, at)) {
					return at;
				}
			}
			return null;
		}

		Guest batter() {
			return guests.get(BATTER);
		}

		/** The base the batter is running to, or null while batting. */
		BlockPos goal() {
			return running == 0 ? null : block(diamond.bases().get(running % 4));
		}

		/** Players come out of the crops, everyone else from the town's side. */
		BlockPos entrance(Guest guest, BlockPos spot) {
			Predicate<BlockPos> inClaim = at -> town == null || Towns.at(level, at) == Towns.get(town);
			if (guest.spot.player()) {
				return Entrances.inTheCane(level, spot, place(guest.spot.from()), inClaim);
			}
			BlockPos gate = place(GATE);
			BlockPos start = Entrances.standable(level, gate) ? gate : spot;
			BlockPos aim = place(BEHIND_GATE);
			TownState owner = town == null ? null : Towns.get(town);
			if (owner != null && owner.hall != null) {
				// Toward the Town Hall, unless that is out across the field.
				BlockPos back = aim.subtract(gate);
				BlockPos hall = owner.hall.subtract(gate);
				if (back.getX() * hall.getX() + back.getZ() * hall.getZ() > 0) {
					aim = owner.hall;
				}
			}
			return Entrances.toward(level, start, aim, GATE_RANGE, inClaim);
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
		FIELDS.add(new Field(level, diamond, town));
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
					} else if (FIELDS.stream().noneMatch(field -> field.level == level
							&& town.id.equals(field.town) && field.diamond.equals(marked.diamond()))) {
						open(level, marked.diamond(), town.id);
					}
				}
			}
		}
		close(field -> {
			if (field.town == null) {
				return false;
			}
			TownState town = Towns.get(field.town);
			return town == null || town.attractions.stream()
					.noneMatch(marked -> marked.diamond().equals(field.diamond));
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
				.flatMap(field -> field.guests.stream())
				.map(guest -> guest.villager)
				.filter(villager -> villager != null && villager.isAlive())
				.toList();
	}

	// ------------------------------------------------------------- the day

	/** One check of one field; false when the field is no longer there. */
	private static boolean tick(Field field) {
		ServerLevel level = field.level;
		BlockPos plate = block(field.diamond.home());
		if (!level.isPositionEntityTicking(plate)) {
			return true;
		}
		if (field.town == null && !level.getBlockState(plate).is(Blocks.WHITE_CARPET)) {
			sendHome(field);
			return false;
		}
		long time = level.getDayTime() % 24000;
		boolean leaving = time >= LEAVE;
		if (time < ARRIVE || time >= GONE || problem(level, field.diamond, field.town) != null
				|| field.leaving && !leaving) {
			sendHome(field);
			return true;
		}
		field.leaving = leaving;
		if (leaving) {
			field.guests.forEach(guest -> leave(field, guest));
			return true;
		}
		field.checks++;
		play(field);
		for (int i = 0; i < field.guests.size(); i++) {
			if (i < field.checks) {
				tick(field, field.guests.get(i));
			}
		}
		return true;
	}

	/**
	 * The first base that is not down, or is outside the town's Claim, or null
	 * when all four are right. A marked field that fails this only empties: put
	 * the base back and they return.
	 */
	private static Report problem(ServerLevel level, Diamond diamond, UUID town) {
		List<Pos> bases = diamond.bases();
		for (int i = 0; i < bases.size(); i++) {
			BlockPos at = block(bases.get(i));
			if (level.isLoaded(at) && !level.getBlockState(at).is(Blocks.WHITE_CARPET)) {
				return new Report(State.BASE_MISSING, 0, i, at);
			}
			if (town != null && Towns.at(level, at) != Towns.get(town)) {
				return new Report(State.BASE_OUTSIDE, 0, i, at);
			}
		}
		return null;
	}

	/** What a marked field is doing now, for the Town screen. */
	public enum State { OPEN, LEAVING, NIGHT, BASE_MISSING, BASE_OUTSIDE, UNSEEN }

	/**
	 * @param count Visitors there now
	 * @param base  0 to 3 for home, first, second, third; only when a base is the problem
	 * @param where that base
	 */
	public record Report(State state, int count, int base, BlockPos where) {

		public boolean broken() {
			return state == State.BASE_MISSING || state == State.BASE_OUTSIDE;
		}
	}

	public static Report report(ServerLevel level, UUID town, Diamond diamond) {
		Report problem = problem(level, diamond, town);
		if (problem != null) {
			return problem;
		}
		BlockPos home = block(diamond.home());
		int count = on(level, home).size();
		long time = level.getDayTime() % 24000;
		State state = time < ARRIVE || time >= GONE ? State.NIGHT
				: !level.isPositionEntityTicking(home) ? State.UNSEEN
				: time >= LEAVE ? State.LEAVING : State.OPEN;
		return new Report(state, count, 0, home);
	}

	private static BlockPos block(Pos at) {
		return new BlockPos(at.x(), at.y(), at.z());
	}

	/**
	 * The look of a game, and no more: nobody throws or scores. Now and then the
	 * batter swings, and after some swings runs the bases.
	 */
	private static void play(Field field) {
		Guest batter = field.batter();
		Villager villager = batter.villager;
		field.swing = false;
		if (villager == null || !villager.isAlive() || batter.onWay) {
			field.running = 0;
			field.pitch = 0;
			return;
		}
		if (field.running > 0) {
			if (away(villager, field.goal()) <= THERE) {
				field.running = (field.running + 1) % 5;
				batter.lost = 0;
				arrest(villager);
			}
			if (field.running > 0 && !Entrances.standable(field.level, field.goal())) {
				field.running = 0;
			}
			return;
		}
		if (!villager.blockPosition().equals(field.place(batter.spot.at())) || ++field.pitch < PITCH_CHECKS) {
			return;
		}
		field.pitch = 0;
		field.swing = true;
		field.level.playSound(null, villager.blockPosition(), SoundEvents.WOOD_HIT,
				SoundSource.NEUTRAL, 0.8F, 1.3F);
		if (++field.swings % HIT_EVERY == 0) {
			field.running = 1;
		}
	}

	/** True when this guest is dead, and its place stays empty until tomorrow. */
	private static boolean lost(Guest guest) {
		if (guest.villager != null && guest.villager.isDeadOrDying()) {
			LIVE.remove(guest.villager);
			guest.villager = null;
			guest.gone = true;
		}
		return guest.gone;
	}

	private static void tick(Field field, Guest guest) {
		ServerLevel level = field.level;
		BlockPos nominal = field.place(guest.spot.at());
		if (lost(guest) || !level.isPositionEntityTicking(nominal)) {
			return;
		}
		BlockPos room = field.spot(guest);
		Villager villager = guest.villager;
		if (villager == null || villager.isRemoved()) {
			LIVE.remove(villager);
			guest.villager = null;
			guest.lost = 0;
			if (room == null) {
				return;
			}
			if (guest.entrance == null) {
				guest.entrance = field.entrance(guest, room);
			}
			// Only the first time today: one whose chunk unloaded is where it was.
			guest.onWay = !guest.came;
			guest.villager = arrive(level, guest.came ? room : guest.entrance);
			guest.came |= guest.villager != null;
			if (guest == field.batter() && guest.villager != null) {
				// A villager's arms are folded, so what it holds is all that says "batter".
				guest.villager.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.STICK));
				guest.villager.setDropChance(EquipmentSlot.MAINHAND, 0F);
			}
			return;
		}

		boolean batter = guest == field.batter();
		boolean running = batter && field.running > 0;
		BlockPos spot = running ? field.goal() : room == null ? nominal : room;
		RandomSource random = villager.getRandom();
		int roam = guest.spot.roam();
		boolean astray = roam == 0 ? !villager.blockPosition().equals(spot)
				: away(villager, spot) > (guest.onWay ? roam + 1 : roam + SLACK);
		if (running || astray) {
			if (++guest.lost > (guest.onWay ? LONG_WALK_CHECKS : LOST_CHECKS)) {
				putBack(guest, running ? spot : room);
			} else {
				keepWalking(villager, spot, running ? JOG : SPEED);
			}
			return;
		}
		guest.onWay = false;
		guest.lost = 0;
		if (roam > 0 && (guest.spot.player() ? field.swing : random.nextInt(6) == 0)) {
			BlockPos next = spot.offset(random.nextInt(2 * roam + 1) - roam, 0,
					random.nextInt(2 * roam + 1) - roam);
			if (Entrances.standable(level, next)) {
				walk(villager, next, SPEED);
			}
		} else if (villager.getNavigation().isDone()) {
			villager.getBrain().setMemory(MemoryModuleType.LOOK_TARGET,
					new BlockPosTracker(watch(field, batter).above()));
		}
	}

	/** Everyone watches the batter, and the batter the pitcher. */
	private static BlockPos watch(Field field, boolean batter) {
		if (batter) {
			return field.place(field.swing ? FOLLOW_THROUGH : MOUND);
		}
		Villager watched = field.batter().villager;
		return watched == null || field.batter().onWay ? field.place(HOME_PLATE) : watched.blockPosition();
	}

	/** The end of the day: back the way it came, and out of sight. */
	private static void leave(Field field, Guest guest) {
		Villager villager = guest.villager;
		if (lost(guest) || villager == null || villager.isRemoved()) {
			return;
		}
		if (villager.isPassenger()) {
			villager.stopRiding();
		}
		if (!guest.onWay) {
			// Whatever it was walking to, it is not any more.
			arrest(villager);
			guest.onWay = true;
		}
		if (guest.entrance == null || away(villager, guest.entrance) <= THERE) {
			LIVE.remove(villager);
			villager.discard();
			guest.villager = null;
			guest.gone = true;
			return;
		}
		keepWalking(villager, guest.entrance, SPEED);
	}

	/** Out of a boat, a pit or a locked room, and onto its spot if there is room there. */
	private static void putBack(Guest guest, BlockPos spot) {
		Villager villager = guest.villager;
		guest.lost = 0;
		guest.onWay = false;
		if (spot == null) {
			// Built over. It comes back once the spot is clear again.
			LIVE.remove(villager);
			villager.discard();
			guest.villager = null;
			return;
		}
		villager.stopRiding();
		arrest(villager);
		villager.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, villager.getYRot(), 0F);
	}

	private static void sendHome(Field field) {
		for (Guest guest : field.guests) {
			if (guest.villager != null) {
				LIVE.remove(guest.villager);
				guest.villager.discard();
			}
			guest.villager = null;
			guest.entrance = null;
			guest.came = false;
			guest.onWay = false;
			guest.lost = 0;
			guest.gone = false;
		}
		field.checks = 0;
		field.leaving = false;
		field.pitch = 0;
		field.running = 0;
		field.swing = false;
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

	private static void walk(Villager villager, BlockPos to, float speed) {
		villager.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(to, speed, 0));
		villager.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new BlockPosTracker(to.above()));
	}

	/** As {@link #walk}, but lets a walk already under way run on instead of planning it again. */
	private static void keepWalking(Villager villager, BlockPos to, float speed) {
		boolean already = villager.getBrain().getMemory(MemoryModuleType.WALK_TARGET)
				.filter(target -> target.getTarget().currentBlockPosition().equals(to)).isPresent();
		if (!already || villager.getNavigation().isDone()) {
			walk(villager, to, speed);
		}
	}

	private static void arrest(Villager villager) {
		villager.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		villager.getNavigation().stop();
	}

	private static double away(Villager villager, BlockPos spot) {
		return Math.max(Math.abs(villager.getY() - spot.getY()),
				Math.max(Math.abs(villager.getX() - spot.getX() - 0.5),
						Math.abs(villager.getZ() - spot.getZ() - 0.5)));
	}
}
