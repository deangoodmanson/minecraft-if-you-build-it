package ifybi.mod.puppet;

import ifybi.mod.state.PlotWorld;
import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;

import ifybi.rules.domain.Resident;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A Puppet for every Resident (docs/mechanics/06-residents-and-jobs.md,
 * "Puppets"), on top of the binding the M0 spike proved.
 *
 * <p>{@link Puppets} is the spike's machinery, promoted unchanged: it writes
 * the two brain memories, takes the point-of-interest tickets that are what
 * actually hold a Puppet to its bed and its workstation, runs the dawn
 * re-check, re-pins children's ages, and stops breeding and trading. This class
 * is the half that knows about Residents: which villager stands for which
 * record, where it sleeps, and what a kill costs.
 *
 * <p>"Residents are records; the world is the view" (docs/mechanics/01). So a
 * Puppet that is lost — despawned, voided, in a chunk that never came back — is
 * respawned at its bed at the next dawn and nothing else happens; but a Puppet
 * that is <em>killed</em>, by a mob, a player, or by being turned into a zombie
 * villager, takes its whole Household with it.
 */
public final class PuppetService {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/puppet");

	/** Residents whose Puppet was killed since the last dawn; their Households leave. */
	private static final Set<UUID> KILLED = ConcurrentHashMap.newKeySet();

	private PuppetService() {
	}

	public static void register() {
		// A kill is a kill however it arrives. Vanilla's conversion path never
		// calls Villager#die, so Puppets#register does the point-of-interest
		// release and the tag strip; this is the record half of the same event.
		ServerLivingEntityEvents.MOB_CONVERSION.register((previous, converted, params) ->
				noteKill(previous));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> noteKill(entity));
	}

	private static void noteKill(Entity entity) {
		if (!Puppets.isPuppet(entity)) {
			return;
		}
		for (TownState town : Towns.all()) {
			for (Map.Entry<UUID, UUID> e : town.puppets.entrySet()) {
				if (entity.getUUID().equals(e.getValue())) {
					KILLED.add(e.getKey());
					// "Puppet killed by a hostile mob: 15, decaying over 3 days"
					// (07, "Incidents"). A killed Puppet also removes its whole
					// Household, which the dawn does from KILLED.
					ifybi.mod.world.Incidents.note(town, ifybi.mod.state.Incident.PUPPET_KILLED);
					LOG.info("{}: the Puppet of resident {} was killed", town.town.name(),
							e.getKey());
					return;
				}
			}
		}
	}

	/** Residents killed since the last dawn, and clears the list. */
	public static Set<UUID> takeKilled() {
		Set<UUID> out = new LinkedHashSet<>(KILLED);
		KILLED.clear();
		return out;
	}

	/** The Town that owns this Puppet, or null; ADR-0006's damage rule needs it. */
	public static TownState ownerOf(Entity entity) {
		for (TownState town : Towns.all()) {
			if (town.puppets.containsValue(entity.getUUID())) {
				return town;
			}
		}
		return null;
	}

	// ---- spawning -------------------------------------------------------

	/**
	 * A villager for a Resident that just arrived, in one of its House's beds.
	 * The bed is the first free one the last inspection found; the ticket the
	 * binding takes is what stops another villager from taking it.
	 */
	public static Villager spawn(ServerLevel level, TownState town, Resident resident) {
		BlockPos bed = freeBed(town, resident);
		if (bed == null) {
			LOG.warn("{}: no free bed for {}; the Puppet was not spawned", town.town.name(),
					resident.name());
			return null;
		}
		PuppetBinding binding = new PuppetBinding(
				Optional.of(bed),
				Optional.ofNullable(workstation(town, resident)),
				Optional.ofNullable(profession(resident)),
				resident.isChild());
		Villager villager = Puppets.spawn(level, bed.above(), binding, resident.name());
		town.puppets.put(resident.id(), villager.getUUID());
		Towns.markDirty(town);
		return villager;
	}

	/**
	 * The dawn pass, on top of {@link Puppets#dawn}: spawn what is missing,
	 * remove what no longer has a Resident. A Puppet lost any other way is
	 * respawned at its bed, and the record is untouched (06).
	 */
	public static void dawn(ServerLevel level, TownState town) {
		Set<UUID> residents = new HashSet<>(town.town.residents().keySet());

		for (UUID residentId : List.copyOf(town.puppets.keySet())) {
			if (!residents.contains(residentId)) {
				despawn(level, town, residentId);
			}
		}
		for (Resident resident : town.town.residents().values()) {
			UUID entityId = town.puppets.get(resident.id());
			Entity entity = entityId == null ? null : level.getEntity(entityId);
			if (entity != null && entity.isAlive()) {
				rebind(level, town, resident, entity);
				continue;
			}
			if (entityId != null) {
				LOG.info("{}: the Puppet of {} was lost; respawning it at its bed",
						town.town.name(), resident.name());
			}
			spawn(level, town, resident);
		}
	}

	/**
	 * A Puppet whose Resident took, changed or lost a Job: the mod re-binds it to
	 * the new profession and workstation.
	 *
	 * <p>"The profession is the mod's, not the workstation's" (06): a Puppet
	 * keeps its coat because the mod says so, so a change of Job has to be told
	 * to the villager rather than waited for. Nothing happens when the binding
	 * already matches, which is every dawn on a healthy town.
	 */
	private static void rebind(ServerLevel level, TownState town, Resident resident,
			Entity entity) {
		if (!(entity instanceof Villager villager)) {
			return;
		}
		PuppetBinding wanted = new PuppetBinding(
				Optional.ofNullable(bedOf(town, resident)),
				Optional.ofNullable(workstation(town, resident)),
				Optional.ofNullable(profession(resident)),
				resident.isChild());
		PuppetBinding held = villager.getAttached(Puppets.BINDING);
		if (held != null && held.workstation().equals(wanted.workstation())
				&& held.profession().equals(wanted.profession())) {
			return;
		}
		Puppets.releasePois(villager);
		Puppets.bind(level, villager, wanted, resident.name());
		LOG.info("{}: {} is now {}", town.town.name(), resident.name(),
				resident.job() == null ? "unemployed" : resident.job().key());
	}

	/** The bed a Puppet already holds, or a free one. */
	private static BlockPos bedOf(TownState town, Resident resident) {
		return freeBed(town, resident);
	}

	public static void despawn(ServerLevel level, TownState town, UUID residentId) {
		UUID entityId = town.puppets.remove(residentId);
		if (entityId == null) {
			return;
		}
		Entity entity = level.getEntity(entityId);
		if (entity instanceof Villager villager) {
			Puppets.releasePois(villager);
			villager.discard();
		}
		Towns.markDirty(town);
	}

	public static void removeAll(ServerLevel level, TownState town) {
		for (UUID residentId : List.copyOf(town.puppets.keySet())) {
			despawn(level, town, residentId);
		}
	}

	// ---- where a Puppet belongs -----------------------------------------

	/** A bed of the Resident's House that no other Puppet of the Town holds. */
	private static BlockPos freeBed(TownState town, Resident resident) {
		PlotWorld plot = town.plotWorlds.get(resident.lease());
		if (plot == null || plot.beds().isEmpty()) {
			return null;
		}
		List<BlockPos> taken = new ArrayList<>();
		for (UUID otherId : town.puppets.keySet()) {
			Resident other = town.town.residents().get(otherId);
			if (other != null && other.lease().equals(resident.lease())) {
				// One bed per Puppet: the beds are handed out in order.
				taken.add(plot.beds().get(Math.min(taken.size(), plot.beds().size() - 1)));
			}
		}
		for (BlockPos bed : plot.beds()) {
			if (!taken.contains(bed)) {
				return bed;
			}
		}
		return plot.beds().get(0);
	}

	/**
	 * The vanilla workstation the Puppet takes the point-of-interest ticket on:
	 * its Workplace's <b>anchor</b>, which the Inspector found inside the
	 * building (docs/mechanics/03, "The building"; 06, "Puppets"). A child's
	 * workplace is its School and it does not work it, so it has none.
	 */
	private static BlockPos workstation(TownState town, Resident resident) {
		if (resident.workplace() == null || resident.isChild() || !resident.isWorker()) {
			return null;
		}
		PlotWorld plot = town.plotWorlds.get(resident.workplace());
		if (plot == null) {
			return null;
		}
		return plot.workstation() != null ? plot.workstation() : plot.anchor();
	}

	/**
	 * Each Job maps to a vanilla profession, so the Puppet wears its outfit and
	 * works its workstation with vanilla animations (06). Partners have none and
	 * children never take one.
	 */
	private static ResourceLocation profession(Resident resident) {
		if (resident.isChild() || !resident.isWorker() || resident.job() == null) {
			return null;
		}
		String name = switch (resident.job()) {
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
		return ResourceLocation.withDefaultNamespace(name);
	}

	/** Beds the last House check found; the arrival binding reads them. */
	public static void rememberBeds(TownState town, UUID plotId, List<BlockPos> beds) {
		PlotWorld plot = town.plotWorlds.get(plotId);
		if (plot == null) {
			return;
		}
		town.plotWorlds.put(plotId, plot.withBeds(beds));
		Towns.markDirty(town);
	}
}
