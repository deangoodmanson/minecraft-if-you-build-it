package ifybi.mod.ui;

import ifybi.rules.Config;
import ifybi.rules.domain.Range;
import java.util.Locale;

/**
 * Marks in, the currency item per week out. The one place a price crosses from
 * the rules' internal unit into something a player reads.
 *
 * <p>PRD US-10.4: <em>no raw mark value is ever displayed.</em> The rules hold
 * every price in marks per day ([12 Economy]); every screen, every command, and
 * every notice show the currency item per week, diamonds by default
 * ([11 Interface], "The rent slider"). Nothing outside this class converts, so
 * there is exactly one place to check that the rule holds.
 *
 * <p>Plain Java, no Minecraft: the arithmetic is unit tested at Layer 1 speed.
 *
 * <h2>Why the slider counts hundredths</h2>
 *
 * <p>A vanilla {@code number_range} slider renders its value with
 * {@code (int) v == v ? Integer.toString(...) : Float.toString(...)}, and the
 * same string is what a {@code dynamic/run_command} template substitutes for
 * {@code $(rent)}. A fractional slider therefore shows, and sends,
 * {@code 0.87500006}. So the slider's own domain must be whole numbers — and
 * whole *marks* are exactly what US-10.4 forbids showing.
 *
 * <p>The resolution: the slider counts <strong>hundredths of a currency item
 * per week</strong>. At the shipped peg a Hamlet Grade 2 House prices between
 * 53 and 105 of them, the slider steps by one, every stop is a clean integer on
 * Java and on Bedrock's native slider, and the body text spells the same number
 * out as "0.53 diamonds a week". No mark ever reaches a screen.
 */
public final class Money {

	/** Days in the week a price is quoted over. */
	public static final int DAYS_PER_WEEK = 7;

	/** The slider's unit: one hundredth of a currency item per week. */
	public static final int HUNDREDTHS = 100;

	private Money() {
	}

	// ---- the peg ---------------------------------------------------------

	/** {@code currency.marksPerUnit}: marks in one currency item (12). */
	public static double peg(Config config) {
		return config.d("currency.marksPerUnit");
	}

	/** "diamond", from {@code currency.item}. */
	public static String currencyName(Config config) {
		String id = config.str("currency.item");
		int colon = id.indexOf(':');
		return colon < 0 ? id : id.substring(colon + 1);
	}

	/** "diamonds". Crude, and right for every vanilla item id that is a noun. */
	public static String currencyPlural(Config config) {
		String name = currencyName(config);
		return name.endsWith("s") ? name : name + "s";
	}

	// ---- marks per day to currency items per week ------------------------

	/** The player-facing number: currency items per week. */
	public static double perWeek(Config config, double marksPerDay) {
		return marksPerDay * DAYS_PER_WEEK / peg(config);
	}

	/** The inverse, for a price a player typed or a slider sent. */
	public static double marksPerDay(Config config, double perWeek) {
		return perWeek * peg(config) / DAYS_PER_WEEK;
	}

	/** Two decimals, always, so a column of prices lines up. "0.53" */
	public static String format(double perWeek) {
		return String.format(Locale.ROOT, "%.2f", perWeek);
	}

	/** "0.53 diamonds a week": the whole reading, unit and all. */
	public static String perWeekText(Config config, double marksPerDay) {
		return format(perWeek(config, marksPerDay)) + " " + currencyPlural(config) + " a week";
	}

	/** "0.53 to 1.05 diamonds a week", for a range in a body line. */
	public static String rangeText(Config config, Range range) {
		return format(perWeek(config, range.min()))
				+ " to " + format(perWeek(config, range.max()))
				+ " " + currencyPlural(config) + " a week";
	}

	// ---- the slider's integer domain -------------------------------------

	/** A price in marks per day as the slider's whole hundredths, rounded. */
	public static int hundredths(Config config, double marksPerDay) {
		return (int) Math.round(perWeek(config, marksPerDay) * HUNDREDTHS);
	}

	/** A slider value back to the rules' unit. */
	public static double fromHundredths(Config config, int hundredths) {
		return marksPerDay(config, (double) hundredths / HUNDREDTHS);
	}

	/** Hundredths as the body text reads them: "0.53". */
	public static String formatHundredths(int hundredths) {
		return format((double) hundredths / HUNDREDTHS);
	}

	/**
	 * The slider's bounds for a range. The minimum rounds <em>up</em> and the
	 * maximum <em>down</em>, so quantising can only tighten a range and never
	 * offer a price the Inspector would refuse — the same direction
	 * [04 Inspector] rounds its own range.
	 */
	public static int sliderMin(Config config, Range range) {
		return (int) Math.ceil(perWeek(config, range.min()) * HUNDREDTHS - 1e-9);
	}

	/** @see #sliderMin */
	public static int sliderMax(Config config, Range range) {
		int max = (int) Math.floor(perWeek(config, range.max()) * HUNDREDTHS + 1e-9);
		return Math.max(max, sliderMin(config, range));
	}

	/** The slider's preselected stop: the current price, clamped into the range. */
	public static int sliderInitial(Config config, Range range, double currentMarksPerDay) {
		int wanted = hundredths(config, currentMarksPerDay);
		return Math.min(sliderMax(config, range), Math.max(sliderMin(config, range), wanted));
	}

	// ---- whole currency items --------------------------------------------

	/** "4 diamonds", for a Treasury count or a fee. Never a fraction of an item. */
	public static String itemsText(Config config, long units) {
		return units + " " + (units == 1 ? currencyName(config) : currencyPlural(config));
	}

	/** A ledger balance in whole currency items, rounded down; never in marks. */
	public static long unitsOf(Config config, double marks) {
		return (long) Math.floor(marks / peg(config));
	}
}
