package ifybi.mod.dawn;

import ifybi.mod.reader.SnapshotReader;
import ifybi.mod.reader.Workers;
import ifybi.mod.state.Incident;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.PlotWorld;
import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;
import ifybi.mod.world.Incidents;
import ifybi.mod.world.Safety;
import ifybi.rules.Config;
import ifybi.rules.domain.Plot;
import ifybi.rules.world.Column;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * "Safety [is] recomputed every in-game hour from a copy of the Claim's chunk
 * sections" (docs/mechanics/07-basic-needs.md).
 *
 * <p>Every hour, and not every tick, because the measure is a whole-claim
 * snapshot and a snapshot costs about half a millisecond of server thread
 * (docs/m0/chunk-reads.md). The dawn takes its own measure from its own
 * snapshot; this is what keeps the number honest between two dawns, so a player
 * who lets the torches burn out sees Safety fall in the afternoon rather than at
 * the next sunrise.
 *
 * <p>Only for Towns with a member online: "time passes only while a member is
 * online" (12, "Exploits"), and a town nobody is in is not being made unsafe.
 * The same pass notices a hostile mob standing within 8 blocks of a Puppet,
 * which is one of the three incidents of 07 and the only one that is a
 * <em>state</em> rather than an event.
 */
public final class SafetyClock {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/dawn");

	/** Ticks in one in-game hour. */
	public static final long TICKS_PER_HOUR = 1000L;

	private static final Set<UUID> RUNNING = new HashSet<>();
	private static boolean enabled = true;

	private SafetyClock() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SafetyClock::tick);
	}

	/** GameTests drive Safety through the dawn instead; this keeps them quiet. */
	public static void enabled(boolean on) {
		enabled = on;
	}

	static void tick(MinecraftServer server) {
		if (!enabled) {
			return;
		}
		long hour = server.overworld().getDayTime() / TICKS_PER_HOUR;
		for (TownState state : Towns.all()) {
			if (state.lastSafetyHour == hour || RUNNING.contains(state.id)
					|| state.town == null) {
				continue;
			}
			if (!Towns.anyMemberOnline(server, state)) {
				continue;
			}
			state.lastSafetyHour = hour;
			recompute(server, state);
		}
	}

	private static void recompute(MinecraftServer server, TownState state) {
		ServerLevel level = DawnLoop.levelOf(server, state);
		if (level == null) {
			return;
		}
		Config cfg = ModConfig.get();
		int today = state.town.lastDawn();

		// "Hostile mob within 8 blocks of a Puppet": a state, checked here, and
		// noted at most once an hour so one bad night is not fifty incidents.
		if (Safety.mobNearAPuppet(level, state)) {
			Incidents.note(state, Incident.MOB_NEAR_PUPPET);
		}

		List<Column> structures = new ArrayList<>();
		for (PlotWorld plot : state.plotWorlds.values()) {
			Plot rules = state.town.plots().get(plot.plotId());
			if (rules != null && rules.certified() && plot.anchor() != null) {
				structures.add(new Column(plot.anchor().getX(), plot.anchor().getZ()));
			}
		}
		if (structures.isEmpty()) {
			return;
		}
		var copy = SnapshotReader.copy(level, state.hall.getX(), state.hall.getZ(),
				state.town.tier().searchBox(cfg));
		int hostiles = Safety.hostilesIn(level, state);
		double incidents = Safety.incidentPenalty(cfg, state, today);
		boolean breached = state.town.claim().breached();
		RUNNING.add(state.id);
		Column leak = state.town.claim().leak();
		Workers.runThen(() -> {
			Safety.Spawnable spawnable = new Safety.Spawnable(0, null);
			try {
				spawnable = Safety.spawnable(cfg, copy.decode(), structures);
			} catch (RuntimeException e) {
				LOG.warn("{}: the hourly Safety measure failed: {}", state.town.name(),
						e.toString());
			}
			return spawnable;
		}, measured -> {
			RUNNING.remove(state.id);
			if (Towns.get(state.id) == null) {
				return;
			}
			double spawnable = measured.share();
			// The road share is the one the dawn measured; walking every door
			// path again every hour would cost more than the number is worth.
			double dark = state.town.roads() == null ? 0 : 1 - state.town.roads().lit();
			double score = ifybi.rules.needs.NeedsRules.safety(cfg, spawnable, dark, hostiles,
					breached, incidents);
			// The same sentence the dawn writes, from the same terms. The unlit
			// road has no position here because the graph was not re-walked;
			// "unlit roads" is then the honest wording.
			state.safetyPenalty = Safety.worst(cfg, spawnable, measured.at(), dark, null,
					hostiles, breached, leak, incidents);
			// The 7-sample history of 07 is one sample per DAWN, so the hourly
			// measure moves the score and leaves the history alone.
			var needs = state.town.needs();
			state.town = state.town.withNeeds(new ifybi.rules.domain.Needs(score,
					needs.granaryHungerPoints(), needs.shelter(), needs.safetyHistory()));
			Towns.markDirty(state);
		});
	}
}
