package ifybi.mod.world;

import ifybi.mod.puppet.PuppetService;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;
import ifybi.rules.Config;
import ifybi.rules.domain.Household;
import ifybi.rules.domain.Lease;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Resident;
import ifybi.rules.market.MarketRules;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Pricing a certified House (docs/mechanics/05-leases-and-market.md, "Opening a
 * Lease").
 *
 * <p>The Inspector sets the range, the Agent scales its top, and <b>the player
 * sets the number</b>. This is the one entry point for that: the rent screen
 * and {@code /town rent} both come through here, and so does the GameTest, so
 * there is exactly one place where a price is clamped to the effective range.
 */
public final class Leases {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/world");

	private Leases() {
	}

	/** The range the player may price inside: the base, with the Agent's top. */
	public static Range effectiveRange(TownState state, Plot plot) {
		Config cfg = ModConfig.get();
		int neutral = cfg.i("agent.appeal.neutral");
		int appeal = plot.appraisal() == null ? neutral
				: plot.appraisal().appealOrNeutral(neutral);
		return ifybi.rules.inspector.RentRules.effectiveRange(cfg, state.town.rentTier(),
				plot.grade(), appeal);
	}

	/**
	 * Set or queue a price, in marks per day. Null on success; otherwise the
	 * refusal in one line.
	 *
	 * <p>On an open Lease it takes effect at the next dawn; on a held one it is
	 * queued and takes effect at renewal, which is the rule that makes a Term
	 * mean something.
	 */
	public static String setPrice(TownState state, UUID plotId, double marksPerDay) {
		Plot plot = state.town.plots().get(plotId);
		if (plot == null || !plot.isHouse()) {
			return "That is not a House Plot";
		}
		if (!plot.certified()) {
			return "That House is not certified yet";
		}
		Range range = effectiveRange(state, plot);
		Config cfg = ModConfig.get();
		Lease lease = plot.lease();
		Lease priced = lease == null
				? Lease.priced(range.clamp(marksPerDay), state.town.lastDawn())
				: MarketRules.setPrice(cfg, lease, marksPerDay, range);
		state.town = state.town.withPlot(plot.withLease(priced));
		Towns.markDirty(state);
		return null;
	}

	/**
	 * Evicting a Household (docs/mechanics/05, "Terms": a Term ends early only
	 * when the Household leaves for reasons outside the market, one of which is
	 * {@code /town evict}).
	 *
	 * <p>The consequences are the ones any departure has
	 * (docs/mechanics/06, "Puppets"): the whole Household goes, not one
	 * Resident; its Puppets are despawned; the Lease is vacated and open again
	 * at its current price the next dawn; and the departure is recorded on the
	 * Town, so a town that evicts its way to an empty street can see it did.
	 *
	 * @return null on success, otherwise the refusal in one line
	 */
	public static String evict(ServerLevel level, TownState state, UUID plotId) {
		Plot plot = state.town.plots().get(plotId);
		if (plot == null || !plot.isHouse()) {
			return "That is not a House Plot";
		}
		Lease lease = plot.lease();
		if (lease == null || !lease.held()) {
			return "Nobody lives there";
		}
		Household household = state.town.households().get(lease.household());
		if (household == null) {
			// The Lease says held and the Household is gone: repair it rather
			// than refuse, because the player asked for exactly this state.
			state.town = state.town.withPlot(plot.withLease(lease.vacated(state.town.lastDawn())));
			Towns.markDirty(state);
			return null;
		}

		int today = state.town.lastDawn();
		int size = household.size();
		Map<UUID, Household> households = new LinkedHashMap<>(state.town.households());
		households.remove(household.id());
		Map<UUID, Resident> residents = new LinkedHashMap<>(state.town.residents());
		for (UUID member : household.members()) {
			residents.remove(member);
			PuppetService.despawn(level, state, member);
		}

		state.town = state.town
				.withHouseholds(households)
				.withResidents(residents)
				.withPlot(plot.withLease(lease.vacated(today)))
				.withDeparture("evicted", size);
		Towns.markDirty(state);
		LOG.info("{}: {} resident(s) were evicted from a House", state.town.name(), size);
		return null;
	}

	/** The price a player would read, in currency items per week. */
	public static String perWeek(double marksPerDay) {
		return ifybi.rules.economy.EconomyRules.perWeek(ModConfig.get(), marksPerDay);
	}
}
