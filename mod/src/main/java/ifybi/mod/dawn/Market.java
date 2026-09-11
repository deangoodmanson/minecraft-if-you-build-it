package ifybi.mod.dawn;

import ifybi.mod.puppet.PuppetService;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;
import ifybi.rules.Config;
import ifybi.rules.agent.AgentRules;
import ifybi.rules.domain.Household;
import ifybi.rules.domain.HouseholdShape;
import ifybi.rules.domain.Lease;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Resident;
import ifybi.rules.domain.Town;
import ifybi.rules.market.Listing;
import ifybi.rules.market.MarketRules;
import ifybi.rules.residents.ArrivalRules;
import ifybi.rules.residents.HouseholdRules;
import ifybi.rules.residents.JobRules;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The server-wide market (docs/mechanics/05-leases-and-market.md, "How
 * Households choose").
 *
 * <p>"Each dawn, every arriving Household picks from the pool of <b>all open
 * Leases on the server</b>". A dawn is one Town's, so the pool has to be built
 * from the others and handed to it, and a Household that picks someone else's
 * Lease has to be moved in there — which is a change to a second Town, and so
 * the server thread's job. This class is both halves: {@link #openElsewhere}
 * before the dawn, {@link #enqueue} and {@link #applyPending} after it.
 *
 * <p>The pool a dawn shopped in is a tick old by the time it is applied, so
 * every move is re-checked against the live Lease before it is made and dropped
 * with a log line when the Lease has gone. Two towns whose dawns land in the
 * same tick therefore cannot both fill one house.
 *
 * <h2>Why the moves are queued rather than applied</h2>
 *
 * <p>A dawn is copied off the {@link TownState} at the start and written back
 * whole at the end ({@code DawnLoop.finish}: {@code state.town = result.town()}).
 * A cross-town write made while the target's own dawn is still on the worker is
 * therefore lost the moment that dawn lands — the arrival is in the
 * {@code TownState} the write touched and not in the {@code Town} the worker
 * copied, and the copy wins. Every town's dawn starts in the same tick, so two
 * real towns dawning together hit this every time; the M1b GameTests only
 * dodged it by putting the neighbour in an unloaded dimension
 * (docs/m1b/integration-notes.md).
 *
 * <p>So {@link #enqueue} takes the moves and {@link #applyPending} makes them,
 * and {@code DawnLoop} calls the second only when <b>no dawn is on the worker
 * any more</b>. Dawns run to completion, then cross-town writes apply — in the
 * order the dawns finished, each still re-checked against the live Lease.
 */
public final class Market {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/dawn");

	private Market() {
	}

	/** Every open Lease in every town but this one, as the market sees them. */
	public static List<Listing> openElsewhere(UUID exceptTown) {
		Config cfg = ModConfig.get();
		List<Listing> out = new ArrayList<>();
		for (TownState state : Towns.all()) {
			if (state.id.equals(exceptTown) || state.town == null) {
				continue;
			}
			out.addAll(listings(cfg, state.town));
		}
		return out;
	}

	/** The open Leases of one town, at its own day. */
	public static List<Listing> listings(Config cfg, Town town) {
		int today = town.lastDawn();
		List<Listing> out = new ArrayList<>();
		double desirability = ArrivalRules.desirability(cfg, town);
		Plot best = TownDawn.bestWorkplace(cfg, town, today, true);
		double income = best == null ? 0 : JobRules.incomeAt(cfg, best);
		boolean schoolPlace = HouseholdRules.freeSchoolPlaces(cfg, town) > 0;
		for (Plot p : town.housePlots()) {
			Lease lease = p.lease();
			if (lease == null || lease.held() || !p.operating(today)
					|| !AgentRules.canTakeHousehold(p)) {
				continue;
			}
			int appeal = p.appraisal() == null ? cfg.i("agent.appeal.neutral")
					: p.appraisal().appealOrNeutral(cfg.i("agent.appeal.neutral"));
			out.add(new Listing(town.id(), p.id(), town.tier(), p.grade(), appeal, lease.price(),
					p.capacity(), schoolPlace, desirability, income));
		}
		return out;
	}

	/** Members each town's Tier still allows, for the pool filter. */
	public static Map<UUID, Integer> headroom() {
		Config cfg = ModConfig.get();
		Map<UUID, Integer> out = new LinkedHashMap<>();
		for (TownState state : Towns.all()) {
			if (state.town != null) {
				out.put(state.id, ArrivalRules.residentHeadroom(cfg, state.town));
			}
		}
		return out;
	}

	/** One cross-town move, waiting for every dawn of this tick to be over. */
	private record Pending(String fromName, TownDawn.Arrival arrival,
			TownDawn.Relocation relocation) {
	}

	private static final List<Pending> PENDING = new ArrayList<>();

	/**
	 * Take the moves one dawn decided: the Households that chose another town's
	 * Lease, and the ones that moved town at renewal. Nothing is written yet —
	 * see the class note.
	 */
	public static void enqueue(TownState from, TownDawn.Result result) {
		enqueue(from, result.arrivalsElsewhere(), result.relocations());
	}

	/**
	 * As {@link #enqueue(TownState, TownDawn.Result)}, for a caller with no
	 * whole {@link TownDawn.Result} to hand it — {@code
	 * DawnLoop.arriveNowBlocking}, whose arrival step alone never builds one.
	 */
	public static void enqueue(TownState from, List<TownDawn.Arrival> arrivalsElsewhere,
			List<TownDawn.Relocation> relocations) {
		String name = from.town == null ? "a town" : from.town.name();
		for (TownDawn.Arrival arrival : arrivalsElsewhere) {
			PENDING.add(new Pending(name, arrival, null));
		}
		for (TownDawn.Relocation move : relocations) {
			PENDING.add(new Pending(name, null, move));
		}
	}

	/**
	 * Make every queued move, now that no dawn can overwrite it.
	 *
	 * <p>"A Household moving town moves its Puppets and record": the record is
	 * rewritten under the new town's id and the Puppets are despawned by the
	 * dawn that let them go and respawned in their new beds here, because a
	 * villager cannot walk two thousand blocks and a Resident is a record either
	 * way (06).
	 *
	 * <p>Server thread only, and only from {@code DawnLoop} when
	 * {@code DawnLoop.busy()} is false.
	 */
	public static void applyPending(MinecraftServer server) {
		if (PENDING.isEmpty()) {
			return;
		}
		List<Pending> moves = List.copyOf(PENDING);
		PENDING.clear();
		for (Pending move : moves) {
			if (move.arrival() != null) {
				moveIn(server, move.arrival());
			} else {
				relocate(server, move.fromName(), move.relocation());
			}
		}
	}

	/**
	 * Drop every queued move. For a GameTest, which clears the Town registry
	 * between scenes and must not carry one scene's arrival into the next.
	 */
	public static void forget() {
		PENDING.clear();
	}

	private static void moveIn(MinecraftServer server, TownDawn.Arrival arrival) {
		Config cfg = ModConfig.get();
		TownState to = Towns.get(arrival.toTown());
		if (to == null) {
			return;
		}
		Plot plot = to.town.plots().get(arrival.toPlot());
		if (plot == null || plot.lease() == null || plot.lease().held()
				|| !plot.operating(to.town.lastDawn())) {
			LOG.info("{}: an arriving Household found the Lease already taken", to.town.name());
			return;
		}
		int today = to.town.lastDawn();
		UUID householdId = UUID.randomUUID();
		List<UUID> ids = new ArrayList<>();
		for (int i = 0; i < arrival.shape().members(); i++) {
			ids.add(UUID.randomUUID());
		}
		HouseholdRules.Made made = HouseholdRules.make(arrival.shape(), householdId, ids,
				plot.id(), today, to.town.name());
		Map<UUID, Household> households = new LinkedHashMap<>(to.town.households());
		households.put(householdId, made.household());
		Map<UUID, Resident> residents = new LinkedHashMap<>(to.town.residents());
		for (Resident r : made.residents()) {
			residents.put(r.id(), r);
		}
		to.town = to.town.withHouseholds(households).withResidents(residents)
				.withPlot(plot.withLease(plot.lease().signedBy(householdId,
						MarketRules.termEnd(cfg, today))));
		ServerLevel level = DawnLoop.levelOf(server, to);
		if (level != null) {
			for (Resident r : made.residents()) {
				PuppetService.spawn(level, to, r);
			}
		}
		Towns.markDirty(to);
		LOG.info("{}: a Household arrived from the server-wide market", to.town.name());
	}

	/**
	 * A Household that moved town at renewal. The dawn has already vacated its
	 * old Lease and removed its record; this signs the new one.
	 */
	private static void relocate(MinecraftServer server, String from,
			TownDawn.Relocation move) {
		Config cfg = ModConfig.get();
		TownState to = Towns.get(move.toTown());
		if (to == null) {
			return;
		}
		Plot plot = to.town.plots().get(move.toPlot());
		if (plot == null || plot.lease() == null || plot.lease().held()) {
			LOG.info("{}: a relocating Household found the Lease already taken",
					to.town.name());
			return;
		}
		int today = to.town.lastDawn();
		// The Household's record left its old town with that town's dawn, so it
		// is rebuilt here under its own id, at its own shape, and keeping the day
		// it first arrived: a move is one Household in a new town, not a
		// departure and an arrival (05, "Terms"). Its Residents are new records
		// because a Resident belongs to exactly one Town
		// (docs/02-domain-model.md), and its Puppets are respawned in the new
		// beds because a villager does not walk between towns.
		HouseholdShape shape = move.shape();
		UUID householdId = move.household();
		List<UUID> ids = new ArrayList<>();
		for (int i = 0; i < shape.members(); i++) {
			ids.add(UUID.randomUUID());
		}
		HouseholdRules.Made made = HouseholdRules.make(shape, householdId, ids, plot.id(),
				move.arrivedOn(), to.town.name());
		Map<UUID, Household> households = new LinkedHashMap<>(to.town.households());
		households.put(householdId, made.household());
		Map<UUID, Resident> residents = new LinkedHashMap<>(to.town.residents());
		for (Resident r : made.residents()) {
			residents.put(r.id(), r);
		}
		to.town = to.town.withHouseholds(households).withResidents(residents)
				.withPlot(plot.withLease(plot.lease().signedBy(householdId,
						MarketRules.termEnd(cfg, today))));
		ServerLevel level = DawnLoop.levelOf(server, to);
		if (level != null) {
			for (Resident r : made.residents()) {
				PuppetService.spawn(level, to, r);
			}
		}
		Towns.markDirty(to);
		LOG.info("{}: a Household moved in from {}", to.town.name(), from);
	}
}
