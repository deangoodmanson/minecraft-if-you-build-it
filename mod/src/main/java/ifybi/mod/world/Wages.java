package ifybi.mod.world;

import ifybi.mod.state.ModConfig;
import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;
import ifybi.rules.Config;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Range;
import ifybi.rules.inspector.WageRules;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Pricing an owner-paid Job (docs/mechanics/13-mines.md, "Wage range" and
 * "Payroll"; docs/mechanics/04-inspector.md).
 *
 * <p>{@link Leases}' twin, and deliberately the same shape: the Inspector sets
 * the range at certification, <b>the owner sets the number</b>, and this is the
 * one entry point for that — the wage slider, {@code /town wage} and any test
 * all come through here, so a wage is clamped to the Inspector's range in
 * exactly one place.
 *
 * <p>What a wage then <em>does</em> is not here and never was. The dawn charges
 * it: {@code EconomyRules.payroll} pays the town's earners most senior first
 * out of the ledger and the Treasury together, counts an unpaid worker's
 * {@code unpaidDays} up, and at {@code mines.unpaidQuitDays} the worker quits
 * and becomes unemployed like anyone else (13, "Payroll"). An owner who raises
 * a wage the Treasury cannot meet loses the worker three dawns later, which is
 * the rule this class exists to feed.
 */
public final class Wages {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/world");

	private Wages() {
	}

	/**
	 * The range the owner may price inside, or null when this Plot has no wage
	 * to set: a world-paid Job's income is its Job's ([06]), and an uncertified
	 * Workplace has no range because the Inspector has not been.
	 *
	 * <p>The Certification's own range wins where it has one, because that is
	 * the range the Inspector actually wrote at the last check; the computed one
	 * is the fallback for a Plot certified before a Grade moved.
	 */
	public static Range range(TownState state, Plot plot) {
		if (plot == null || !plot.employs() || plot.job() == null || plot.job().worldPaid()
				|| !plot.certified()) {
			return null;
		}
		Range stamped = plot.certification().wageRange();
		if (stamped != null) {
			return stamped;
		}
		Config cfg = ModConfig.get();
		if (plot.mine() != null && plot.product() != null) {
			return WageRules.mineRange(cfg, state.town.tier(), plot.product(), plot.grade());
		}
		return WageRules.schoolRange(cfg, state.town.tier(), plot.grade());
	}

	/**
	 * Set the owner's Wage, in marks per day. Null on success; otherwise the
	 * refusal in one line, in the shape {@link Leases#setPrice} refuses a price.
	 *
	 * <p>The number is clamped to the range rather than rejected outright, for
	 * the same reason a price is: the range can move between the screen being
	 * drawn and the button being pressed, and the caller has already refused
	 * anything the player typed outside it ({@code /town wage}).
	 */
	public static String setWage(TownState state, UUID plotId, double marksPerDay) {
		Plot plot = state.town.plots().get(plotId);
		if (plot == null || !plot.employs()) {
			return "That is not a Workplace";
		}
		if (plot.job() != null && plot.job().worldPaid()) {
			return "That Workplace is world-paid; its income is its Job's";
		}
		if (!plot.certified()) {
			return "That Workplace is not certified yet";
		}
		Range range = range(state, plot);
		if (range == null) {
			return "That Workplace has no wage range";
		}
		double wage = range.clamp(marksPerDay);
		state.town = state.town.withPlot(plot.withWage(wage));
		Towns.markDirty(state);
		LOG.info("{}: a wage of {} marks a day was set on a {} Workplace", state.town.name(),
				String.format(java.util.Locale.ROOT, "%.2f", wage), plot.job().key());
		return null;
	}
}
