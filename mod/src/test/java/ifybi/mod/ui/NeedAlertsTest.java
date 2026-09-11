package ifybi.mod.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ifybi.mod.ui.TownAccess.Need;
import ifybi.mod.ui.TownAccess.NeedPenalty;
import ifybi.rules.Config;
import ifybi.rules.domain.Claim;
import ifybi.rules.domain.Link;
import ifybi.rules.domain.NeedLevel;
import ifybi.rules.domain.Needs;
import ifybi.rules.domain.RoadQuality;
import ifybi.rules.domain.Town;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * The one piece of the M1b surfaces that is arithmetic rather than a packet:
 * which Need is at which level, and what the action bar says when one crosses
 * ([07 Basic Needs], "Monitoring"; [11 Interface], "Live status").
 *
 * <p>Every threshold comes from the shipped {@code config/ifybi.toml}, not from
 * a copy (docs/07-testing.md, "Test data lives with the docs").
 */
class NeedAlertsTest {

	private final Config config = Config.defaults();

	private Town town(double safety, double granaryPoints, double shelter) {
		return Town.founded(UUID.randomUUID(), "Rivermouth", 1,
				Claim.sealed(400, 1),
				Link.connected(400, 0.9, 1),
				new RoadQuality(1, 1, 1, 1),
				Needs.of(safety, granaryPoints, shelter), 50);
	}

	@Test
	void a_need_is_green_yellow_or_red_by_07s_thresholds() {
		// 07: Safety green at 70+, yellow 40-69, red under 40.
		assertEquals(NeedLevel.GREEN, NeedAlerts.levels(config, town(74, 0, 100)).get(Need.SAFETY));
		assertEquals(NeedLevel.YELLOW, NeedAlerts.levels(config, town(62, 0, 100)).get(Need.SAFETY));
		assertEquals(NeedLevel.RED, NeedAlerts.levels(config, town(12, 0, 100)).get(Need.SAFETY));

		// Shelter is green only at 100, yellow 90-99, red under 90.
		assertEquals(NeedLevel.GREEN, NeedAlerts.levels(config, town(100, 0, 100)).get(Need.SHELTER));
		assertEquals(NeedLevel.YELLOW, NeedAlerts.levels(config, town(100, 0, 95)).get(Need.SHELTER));
		assertEquals(NeedLevel.RED, NeedAlerts.levels(config, town(100, 0, 80)).get(Need.SHELTER));
	}

	@Test
	void provisions_is_days_of_reserve_and_an_empty_town_eats_nothing() {
		// No Residents, so nothing is eaten and the reserve is green by
		// definition: NeedsRules returns the green threshold rather than
		// dividing by zero.
		assertEquals(NeedLevel.GREEN,
				NeedAlerts.levels(config, town(100, 0, 100)).get(Need.PROVISIONS));
	}

	@Test
	void the_line_carries_the_level_word_and_the_largest_penalty() {
		// 07, "Monitoring": "Safety 62: spawnable ground north of the mill."
		String line = NeedAlerts.line(Need.SAFETY, NeedLevel.YELLOW,
				List.of(new NeedPenalty(Need.SAFETY, "spawnable ground north of the mill")));

		assertTrue(line.contains("Safety"), line);
		// The word, not only the colour: Bedrock renders these in one colour.
		assertTrue(line.contains("yellow"), line);
		assertTrue(line.contains("spawnable ground north of the mill"), line);
	}

	@Test
	void a_need_with_no_penalty_still_names_itself_and_its_level() {
		String line = NeedAlerts.line(Need.PROVISIONS, NeedLevel.RED, List.of());

		assertTrue(line.contains("Provisions"), line);
		assertTrue(line.contains("red"), line);
		assertTrue(!line.contains("%s"), "an unfilled placeholder reached a player: " + line);
	}

	@Test
	void a_penalty_for_another_need_is_not_borrowed() {
		String line = NeedAlerts.line(Need.SHELTER, NeedLevel.YELLOW,
				List.of(new NeedPenalty(Need.SAFETY, "spawnable ground north of the mill")));

		assertTrue(!line.contains("spawnable"), line);
	}
}
