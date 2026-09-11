package ifybi.mod.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.rules.domain.Certification;
import ifybi.rules.domain.OreMine;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.Product;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The Mine screen's pure logic — everything {@link Screens#mine} composes
 * without touching a live server ([11 Interface], Screens, Mine; [13 Ore
 * Mines]). {@code Screens.mine} itself needs a {@code ServerPlayer}, so it is
 * exercised live by {@code tools/bots/screens-scenario.js} instead
 * (docs/m3/ui-notes.md); this is the half of it Layer 2 can actually reach:
 * the Plot list's mine row, and every halt reason resolving to real words
 * rather than a raw, unfilled key reaching a player.
 */
class ScreensMineTest {

	private OreMine mine(double density, long fieldColumns, long rockBlocks,
			OreMine.HaltReason halted) {
		OreMine base = OreMine.of(1.0, 14, density, fieldColumns, rockBlocks);
		return halted == null ? base : base.withHalted(halted);
	}

	private Plot mine(OreMine oreMine, int buildingGrade, int tunnelGrade) {
		Certification cert = Certification.workplace(buildingGrade, tunnelGrade, 3, 1);
		return Plot.mine(UUID.randomUUID(), Product.IRON, cert, oreMine);
	}

	@Test
	void the_plot_list_names_the_product_and_the_grade() {
		Plot plot = mine(mine(0.01, 1000, 100, null), 3, 4);

		String status = Screens.plotStatus(plot);

		assertTrue(status.contains("Iron"), status);
		assertTrue(status.contains("3"), status);
		assertFalse(status.contains("%s"), "an unfilled placeholder reached a player: " + status);
	}

	@Test
	void a_halted_mine_names_the_row_and_why() {
		Plot plot = mine(mine(0.01, 1000, 100, OreMine.HaltReason.EXHAUSTED), 3, 4);

		String status = Screens.plotStatus(plot);

		assertTrue(status.contains("halted"), status);
		assertTrue(status.contains("extend the shaft"), status);
	}

	@Test
	void an_uncertified_mine_reads_the_same_as_any_other_uncertified_plot() {
		Plot plot = new Plot(UUID.randomUUID(), ifybi.rules.domain.PlotKind.MINE, null,
				Product.IRON, null, null, null, mine(0.01, 1000, 100, null), null, null, true);

		assertEquals(Screens.plotStatus(plot), "not certified");
	}

	@Test
	void every_halt_reason_resolves_to_real_words() {
		for (OreMine.HaltReason reason : OreMine.HaltReason.values()) {
			String text = Screens.haltedText(reason);

			assertFalse(text.isBlank(), reason + " has no words");
			assertFalse(text.startsWith("ifybi.mine.halted."),
					reason + " fell through to the raw key: " + text);
		}
	}

	@Test
	void every_product_has_a_display_name_and_an_item_name() {
		for (Product product : Product.values()) {
			String name = Screens.productName(product.key());
			String item = Screens.productItemName(product.key());

			assertFalse(name.startsWith("ifybi."), product + "'s display name is unset: " + name);
			assertFalse(item.startsWith("ifybi."), product + "'s item name is unset: " + item);
		}
	}

	@Test
	void ore_items_are_named_raw_and_stone_products_are_not() {
		assertEquals("raw iron", Screens.productItemName("iron"));
		assertEquals("raw copper", Screens.productItemName("copper"));
		assertEquals("stone", Screens.productItemName("stone"));
		assertEquals("lapis lazuli", Screens.productItemName("lapis"));
	}

	@Test
	void the_survey_says_so_when_the_sample_holds_none_of_the_product() {
		// MineRules.oneIn(0) is 0; the Mine screen's own body composes around
		// whatever TownAccess.mine(Plot) hands it, but the two Lang keys behind
		// that split (ifybi.mine.survey.onein / .none) must both resolve.
		assertTrue(Lang.has("ifybi.mine.survey.onein"));
		assertTrue(Lang.has("ifybi.mine.survey.none"));
		assertFalse(Lang.raw("ifybi.mine.survey.none", "iron").contains("%s"));
	}

	@Test
	void the_title_and_every_body_line_key_are_shipped() {
		for (String key : List.of(
				"ifybi.mine.title",
				"ifybi.mine.external",
				"ifybi.mine.uncertified",
				"ifybi.mine.line.depth",
				"ifybi.mine.line.survey",
				"ifybi.mine.line.expected",
				"ifybi.mine.line.remaining",
				"ifybi.mine.line.grade",
				"ifybi.mine.line.storage",
				"ifybi.mine.line.wage",
				"ifybi.mine.line.halted",
				"ifybi.mine.button.wage",
				"ifybi.mine.button.inspect")) {
			assertTrue(Lang.has(key), "missing " + key);
		}
	}
}
