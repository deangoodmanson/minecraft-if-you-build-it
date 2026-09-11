package ifybi.mod.puppet;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * Puppet control, the M0 spike ({@code docs/m0/puppet-control.md}).
 *
 * <p>A Puppet is a vanilla villager carrying the persistent scoreboard tag
 * {@link #TAG} and a {@link PuppetBinding} attachment naming its bed, its
 * workstation and its profession
 * ({@code docs/mechanics/06-residents-and-jobs.md}, the Puppets section).
 * Everything the player sees it do is vanilla AI: this class only writes the
 * two brain memories vanilla's own behaviours read, takes the POI tickets that
 * stop another villager taking the same bed or workstation, and re-checks both
 * at each dawn.
 *
 * <p>Two vanilla behaviours cannot be handled from here and need a mixin each;
 * see {@code ifybi.mod.mixin.VillagerProfessionMixin} and
 * {@code ifybi.mod.mixin.VillagerBreedingMixin}. Everything else on this page
 * is Fabric API only (ADR-0002: prefer the API, use mixins sparingly).
 */
public final class Puppets {
	/** Vanilla scoreboard tag, saved in the entity's {@code Tags} list. */
	public static final String TAG = "ifybi_puppet";
	/** A Puppet that is a Household's child: a baby villager, pinned. */
	public static final String CHILD_TAG = "ifybi_puppet_child";

	/**
	 * What a child's age is pinned to at each dawn. Vanilla's own baby age is
	 * -24000, exactly one day, which would let a child grow up on the very tick
	 * a missed dawn re-pin was due. Two days of slack means a Puppet child
	 * survives a dawn the server slept through.
	 */
	public static final int CHILD_AGE = -48000;

	private static final Logger LOGGER = LoggerFactory.getLogger("ifybi/puppet");

	/**
	 * The mod's record of where the Puppet belongs, persisted on the entity so
	 * the spike can prove the link survives a save and a load. In the shipped
	 * mod this is the Resident record, held in world saved data.
	 */
	public static final AttachmentType<PuppetBinding> BINDING = AttachmentRegistry.createPersistent(
			ResourceLocation.fromNamespaceAndPath("ifybi", "puppet_binding"), PuppetBinding.CODEC);

	/**
	 * How many times the dawn re-check had to put a memory or a POI ticket back.
	 * The spike asserts this stays at zero: if vanilla never fights the binding,
	 * the re-check is belt and braces and nothing more.
	 */
	private static final AtomicInteger REPAIRS = new AtomicInteger();

	private Puppets() {
	}

	public static boolean isPuppet(Entity entity) {
		return entity.getTags().contains(TAG);
	}

	public static int repairs() {
		return REPAIRS.get();
	}

	public static void resetRepairs() {
		REPAIRS.set(0);
	}

	// ---------------------------------------------------------------- binding

	/** Spawns a villager at {@code pos} and binds it. */
	public static Villager spawn(ServerLevel level, BlockPos pos, PuppetBinding binding, String name) {
		Villager villager = EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
		Objects.requireNonNull(villager, "villager");
		villager.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0.0F, 0.0F);
		level.addFreshEntity(villager);
		bind(level, villager, binding, name);
		return villager;
	}

	/**
	 * Tags a villager as a Puppet and points it at its bed and its workstation.
	 *
	 * <p>Order matters: the profession is set first, because
	 * {@link Villager#refreshBrain} rebuilds the brain around it and the job
	 * site's validation predicate is baked in from the profession that was
	 * current at the time. {@code refreshBrain} keeps memories, so the memories
	 * are written after.
	 */
	public static void bind(ServerLevel level, Villager villager, PuppetBinding binding, String name) {
		villager.addTag(TAG);
		villager.setAttached(BINDING, binding);
		// A Puppet is never lost to despawning; losing one is the mod's decision.
		villager.setPersistenceRequired();
		villager.setCustomName(Component.literal(name));
		villager.setCustomNameVisible(true);

		if (binding.child()) {
			villager.addTag(CHILD_TAG);
			villager.setAge(CHILD_AGE);
		}

		binding.profession().ifPresent(id -> setProfession(level, villager, id));
		apply(level, villager, binding, false);
	}

	private static void setProfession(ServerLevel level, Villager villager, ResourceLocation id) {
		ResourceKey<VillagerProfession> key = ResourceKey.create(Registries.VILLAGER_PROFESSION, id);
		villager.setVillagerData(villager.getVillagerData().withProfession(level.registryAccess(), key));
		villager.refreshBrain(level);
	}

	/** Writes the two memories and takes the two POI tickets. */
	private static void apply(ServerLevel level, Villager villager, PuppetBinding binding, boolean repairing) {
		binding.bed().ifPresent(bed ->
				pin(level, villager, MemoryModuleType.HOME, bed, holder -> holder.is(PoiTypes.HOME), repairing));
		binding.workstation().ifPresent(work ->
				pin(level, villager, MemoryModuleType.JOB_SITE, work,
						villager.getVillagerData().profession().value().heldJobSite(), repairing));
	}

	/**
	 * Points one memory at one POI and takes its ticket.
	 *
	 * <p>The ticket is what makes the binding stick without a mixin. Beds and
	 * every workstation have exactly one ticket, and vanilla's {@code AcquirePoi}
	 * and {@code VillagerMakeLove} only ever look at points of interest with a
	 * free one, so a Puppet holding its bed's ticket cannot have that bed taken
	 * by any other villager. The one thing the ticket does not cover is a bed
	 * whose block state is left saying {@code occupied}; see
	 * {@link #clearStaleOccupied}.
	 */
	private static void pin(ServerLevel level, Villager villager, MemoryModuleType<GlobalPos> memory,
			BlockPos pos, Predicate<Holder<PoiType>> type, boolean repairing) {
		PoiManager poi = level.getPoiManager();

		if (memory == MemoryModuleType.HOME && clearStaleOccupied(level, pos) && repairing) {
			REPAIRS.incrementAndGet();
			LOGGER.warn("Puppet {}: the bed at {} was still flagged occupied with nobody in it; cleared",
					villager.getUUID(), pos);
		}

		if (!poi.exists(pos, type)) {
			LOGGER.warn("Puppet {}: no {} point of interest at {}; leaving the memory alone",
					villager.getUUID(), memory.toString(), pos);
			return;
		}

		GlobalPos target = GlobalPos.of(level.dimension(), pos);
		Optional<GlobalPos> current = villager.getBrain().getMemory(memory);
		if (!current.equals(Optional.of(target))) {
			villager.getBrain().setMemory(memory, target);
			if (repairing) {
				REPAIRS.incrementAndGet();
				LOGGER.warn("Puppet {}: {} had drifted from {} to {}; put back",
						villager.getUUID(), memory, pos, current.orElse(null));
			}
		}

		// take() only ever succeeds on a POI with a free ticket, so calling it
		// when we already hold the ticket is a no-op.
		if (poi.take(type, (holder, at) -> at.equals(pos), pos, 1).isPresent() && repairing) {
			REPAIRS.incrementAndGet();
			LOGGER.warn("Puppet {}: the ticket on {} had been released; taken again", villager.getUUID(), pos);
		}
	}

	/**
	 * Clears an {@code occupied=true} left on a bound bed with nobody in it.
	 *
	 * <p>This is the one vanilla behaviour the POI ticket does not stop.
	 * {@code ValidateNearbyPoi}, priority 3 in the REST package, erases HOME and
	 * releases the ticket whenever the remembered bed's block state says
	 * occupied and the villager itself is not the sleeper. A server that dies
	 * while a Puppet is in bed leaves exactly that: the block keeps
	 * {@code occupied=true}, the villager comes back awake, and the first night
	 * after the restart evicts it from its own bed, permanently, because the
	 * check runs again every night. Measured by hand; see
	 * {@code docs/m0/puppet-control-log.md}.
	 *
	 * @return true if a stale flag was found and cleared
	 */
	private static boolean clearStaleOccupied(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);

		if (!state.is(BlockTags.BEDS) || !state.getValue(BedBlock.OCCUPIED)) {
			return false;
		}

		if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(pos), LivingEntity::isSleeping).isEmpty()) {
			// Somebody really is asleep in it, very probably the Puppet itself.
			return false;
		}

		level.setBlock(pos, state.setValue(BedBlock.OCCUPIED, Boolean.FALSE), Block.UPDATE_ALL);
		return true;
	}

	/**
	 * Gives the bed and the workstation back. Vanilla does this in
	 * {@link Villager#die}; it does <em>not</em> do it when a villager is
	 * converted into a zombie villager, which is why the conversion handler
	 * below calls this.
	 */
	public static void releasePois(Villager villager) {
		villager.releasePoi(MemoryModuleType.HOME);
		villager.releasePoi(MemoryModuleType.JOB_SITE);
	}

	// ------------------------------------------------------------------- dawn

	/**
	 * The dawn pass: re-pin every child's age and re-check every binding.
	 *
	 * <p>[06] says a child's age is re-pinned at each dawn. The binding re-check
	 * costs nothing and turns any vanilla behaviour we have not found into a
	 * one-day glitch rather than a lost Resident.
	 */
	public static int dawn(ServerLevel level) {
		int seen = 0;
		for (Villager villager : puppets(level)) {
			PuppetBinding binding = villager.getAttached(BINDING);
			if (binding == null) {
				continue;
			}
			seen++;
			if (binding.child()) {
				villager.setAge(CHILD_AGE);
			}
			binding.profession().ifPresent(id -> {
				if (!villager.getVillagerData().profession().is(
						ResourceKey.create(Registries.VILLAGER_PROFESSION, id))) {
					REPAIRS.incrementAndGet();
					LOGGER.warn("Puppet {}: profession had changed; put back to {}", villager.getUUID(), id);
					setProfession(level, villager, id);
				}
			});
			apply(level, villager, binding, true);
		}
		return seen;
	}

	public static List<Villager> puppets(ServerLevel level) {
		List<Villager> found = new ArrayList<>();
		for (Entity entity : level.getAllEntities()) {
			if (entity instanceof Villager villager && isPuppet(villager)) {
				found.add(villager);
			}
		}
		return found;
	}

	// ------------------------------------------------------------ suppression

	/**
	 * Registers everything the binding needs that the Fabric API can do without
	 * a mixin. Called once from the mod's entrypoint.
	 */
	public static void register() {
		// Trading off (06, puppets.vanillaTrades). Vanilla opens the trade screen
		// from Villager#mobInteract; UseEntityCallback runs at the head of the
		// server's interact-entity packet handler, before that, so no mixin is
		// needed. Setting the offers empty instead does not work: getOffers()
		// lazily refills them from the profession whenever the field is null,
		// including after every load.
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (entity instanceof Villager villager && isPuppet(villager)) {
				return InteractionResult.FAIL;
			}
			return InteractionResult.PASS;
		});

		// Zombification. Vanilla's Zombie#convertVillagerToZombieVillager calls
		// Mob#convertTo, which discards the villager without calling
		// Villager#die, so releaseAllPois never runs and the bed and workstation
		// tickets would stay taken forever. ConversionType#convertCommon also
		// copies the scoreboard tags onto the zombie villager, so the zombie
		// would answer to isPuppet(). [06] says a mob kill takes the Household
		// with it, so a conversion is a kill: give the points of interest back
		// and take the tag off the zombie.
		ServerLivingEntityEvents.MOB_CONVERSION.register((previous, converted, params) -> {
			if (!(previous instanceof Villager villager) || !isPuppet(villager)) {
				return;
			}
			releasePois(villager);
			converted.removeTag(TAG);
			converted.removeTag(CHILD_TAG);
			LOGGER.info("Puppet {} was converted to {}: bed and workstation released, tag stripped",
					villager.getUUID(), converted.getType().toShortString());
		});

		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Villager villager && isPuppet(villager)) {
				LOGGER.info("Puppet {} died ({}); vanilla released its bed and workstation",
						villager.getUUID(), source.getMsgId());
			}
		});

		// Chunk reload evidence for the manual run: log what a Puppet's memories
		// look like the moment it is loaded from disk.
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Villager villager && isPuppet(villager)) {
				LOGGER.info("Puppet {} loaded: {}", villager.getUUID(), describe(villager));
			}
		});

		// The dawn pass is not scheduled here any more. M0 ran it off the world
		// clock because the spike had no Towns; M1a has exactly one dawn, and
		// ifybi.mod.dawn.DawnLoop runs this pass as part of it, for the Town
		// whose day actually advanced (docs/mechanics/12: no member online, no
		// day). Two schedulers would re-pin the Puppets of a town that did not
		// have that day.
	}

	// -------------------------------------------------------------- reporting

	/** One line per Puppet, for {@code /ifybi spike puppet status} and the log. */
	public static String describe(Villager villager) {
		PuppetBinding binding = villager.getAttached(BINDING);
		GlobalPos home = villager.getBrain().getMemory(MemoryModuleType.HOME).orElse(null);
		GlobalPos job = villager.getBrain().getMemory(MemoryModuleType.JOB_SITE).orElse(null);
		String professionId = villager.getVillagerData().profession().unwrapKey()
				.map(key -> key.location().toString()).orElse("?");
		return String.format(
				"%s profession=%s baby=%s age=%d home=%s (bound %s) jobSite=%s (bound %s) sleeping=%s pos=%s",
				villager.getName().getString(),
				professionId,
				villager.isBaby(),
				villager.getAge(),
				home == null ? "-" : home.pos(),
				binding == null ? "-" : binding.bed().map(Object::toString).orElse("-"),
				job == null ? "-" : job.pos(),
				binding == null ? "-" : binding.workstation().map(Object::toString).orElse("-"),
				villager.getSleepingPos().map(Object::toString).orElse("-"),
				villager.blockPosition());
	}
}
