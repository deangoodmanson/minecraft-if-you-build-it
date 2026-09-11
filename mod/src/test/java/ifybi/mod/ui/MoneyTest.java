package ifybi.mod.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.Config;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Tier;
import ifybi.rules.economy.Economy;
import org.junit.jupiter.api.Test;

/**
 * The one conversion between the rules' marks per day and what a player reads
 * (PRD US-10.4, [11 Interface] "The rent slider", [12 Economy] "Marks and the
 * peg"). Every number here comes from the shipped {@code config/ifybi.toml}, not
 * from a copy (docs/07-testing.md, "Test data lives with the docs").
 */
class MoneyTest {

	private final Config config = Config.defaults();

	@Test
	void a_price_reads_in_currency_items_per_week_at_the_peg() {
		// 3 marks a day, seven days, forty marks to the diamond: 0.525, shown
		// to two places. This is the Hamlet Grade 2 minimum in 04's table.
		assertEquals("0.53", Money.format(Money.perWeek(config, 3)));
		assertEquals("1.05", Money.format(Money.perWeek(config, 6)));
		assertEquals("0.35", Money.format(Money.perWeek(config, 2)));
	}

	@Test
	void the_reading_names_the_currency_item_and_never_a_mark() {
		String text = Money.perWeekText(config, 3);
		assertEquals("0.53 diamonds a week", text);
		assertTrue(!text.contains("mark"), "US-10.4: no raw mark reaches a screen");
	}

	@Test
	void a_range_reads_as_both_ends_with_one_unit() {
		assertEquals("0.53 to 1.05 diamonds a week",
				Money.rangeText(config, new Range(3, 6)));
	}

	@Test
	void the_docs_generated_rent_table_is_what_a_player_would_see() {
		// docs/mechanics/04-inspector.md, "The same ranges as players see them,
		// in diamonds per week at the peg of 40 marks": Hamlet Grade 3 is
		// 0.70-1.40.
		Range hamletGrade3 = Economy.rentRange(config, Tier.HAMLET, 3);
		assertEquals("0.70 to 1.40 diamonds a week", Money.rangeText(config, hamletGrade3));

		// City Grade 5, the top of the table: 1.40-3.33.
		Range cityGrade5 = Economy.rentRange(config, Tier.CITY, 5);
		assertEquals("1.40 to 3.33 diamonds a week", Money.rangeText(config, cityGrade5));
	}

	@Test
	void the_slider_counts_hundredths_of_a_currency_item_a_week() {
		assertEquals(53, Money.hundredths(config, 3));
		assertEquals(105, Money.hundredths(config, 6));
	}

	@Test
	void a_slider_value_converts_back_to_the_rules_unit() {
		double marks = Money.fromHundredths(config, 53);
		assertEquals("0.53", Money.format(Money.perWeek(config, marks)));
		assertEquals(53, Money.hundredths(config, marks));
	}

	@Test
	void rounding_the_bounds_can_only_tighten_a_range() {
		// 04: "A maximum rounds down to a whole mark and a minimum rounds up, so
		// rounding can only tighten a range." The slider does the same, one
		// order of magnitude finer.
		Range range = new Range(3, 6);
		int min = Money.sliderMin(config, range);
		int max = Money.sliderMax(config, range);

		assertTrue(Money.fromHundredths(config, min) >= range.min() - 1e-9,
				"the slider's floor is inside the Inspector's range");
		assertTrue(Money.fromHundredths(config, max) <= range.max() + 1e-9,
				"the slider's ceiling is inside the Inspector's range");
		assertTrue(min <= max);
	}

	@Test
	void an_appeal_scaled_maximum_is_still_reachable_and_still_inside() {
		// 14: m = 0.75 + appeal/200, so Appeal 100 scales the top by 1.25.
		Range base = Economy.rentRange(config, Tier.HAMLET, 3);
		Range scaled = base.scaleMax(1.25);

		int max = Money.sliderMax(config, scaled);
		assertTrue(Money.fromHundredths(config, max) <= scaled.max() + 1e-9);
		assertTrue(max > Money.sliderMax(config, base),
				"a more appealing House can be priced higher");
	}

	@Test
	void the_preselected_stop_is_the_current_price_clamped_into_the_range() {
		Range range = new Range(3, 6);

		assertEquals(Money.hundredths(config, 4), Money.sliderInitial(config, range, 4));
		assertEquals(Money.sliderMin(config, range), Money.sliderInitial(config, range, 1));
		assertEquals(Money.sliderMax(config, range), Money.sliderInitial(config, range, 99));
	}

	@Test
	void a_range_that_quantises_to_nothing_still_has_one_stop() {
		Range hair = new Range(3.0, 3.001);
		assertEquals(Money.sliderMin(config, hair), Money.sliderMax(config, hair));
	}

	@Test
	void whole_currency_items_are_never_a_fraction() {
		assertEquals("1 diamond", Money.itemsText(config, 1));
		assertEquals("4 diamonds", Money.itemsText(config, 4));
		assertEquals(3L, Money.unitsOf(config, 3 * Money.peg(config) + 39));
	}
}
