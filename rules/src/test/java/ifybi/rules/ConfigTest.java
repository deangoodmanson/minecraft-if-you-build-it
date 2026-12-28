package ifybi.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * The shipped config is loadable with no Minecraft on the classpath, and the
 * defaults are the ones the mechanics docs state. Tests read tuning values from
 * this file rather than duplicating them (docs/07-testing.md).
 */
class ConfigTest {
	private static final Config SHIPPED = Config.load(Path.of(System.getProperty("ifybi.config")));

	@Test
	void loadsTheShippedDefaults() {
		assertEquals(7, SHIPPED.getInt("agent.arrivalDays"));
		assertEquals(4, SHIPPED.getInt("claims.searchBoxGrowth"));
		assertEquals(640, SHIPPED.getInt("claims.searchBoxMax"));
		assertEquals(30, SHIPPED.getInt("agent.reappraisalDays"));
		assertEquals(60, SHIPPED.getInt("leases.termDays"));
		assertEquals(30, SHIPPED.getInt("review.intervalDays"));
		assertEquals(64, SHIPPED.getInt("rating.sectionSize"));
		assertEquals(4, SHIPPED.getInt("rating.skirt"));
		assertEquals(5, SHIPPED.getInt("rating.leadDays"));
		assertEquals("anthropic/claude-haiku-4.5", SHIPPED.getString("rating.describerModel"));
		assertEquals("anthropic/claude-sonnet-5", SHIPPED.getString("rating.judgeModel"));
		assertEquals(20, SHIPPED.getInt("rating.pollTimeoutSeconds"));
		assertTrue(SHIPPED.getBoolean("audit.enabled"));
		assertEquals(2000000, SHIPPED.getInt("audit.maxFileBytes"));
		assertEquals(14, SHIPPED.getInt("ledger.holdDays"));
		assertEquals(0, SHIPPED.getInt("claims.minGap"));
		assertEquals(5, SHIPPED.getInt("school.classSize"));
		assertEquals(48, SHIPPED.getInt("roads.hubRadius"));
		assertEquals(8000, SHIPPED.getInt("roads.linkMaxLength"));
		assertEquals(1000, SHIPPED.getInt("mines.digRate.town"));
		assertEquals(0.1, SHIPPED.getDouble("mines.recovery.stone"), 1e-9);
		assertEquals(1.0, SHIPPED.getDouble("mines.recovery.granite"), 1e-9);
		assertEquals(8, SHIPPED.getDouble("economy.baseIncome"), 1e-9);
		assertEquals(0.5, SHIPPED.getDouble("leases.affordabilityShare"), 1e-9);
		assertEquals(12, SHIPPED.getInt("tiers.feeDays"));
		assertEquals(40, SHIPPED.getInt("currency.marksPerUnit"));
		assertEquals("minecraft:diamond", SHIPPED.getString("currency.item"));
		assertTrue(SHIPPED.getBoolean("protection.land"));
		assertFalse(SHIPPED.getBoolean("puppets.vanillaTrades"));
		assertFalse(SHIPPED.getBoolean("debug.enabled"));
		assertTrue(SHIPPED.getList("roads.hubs").isEmpty());
	}

	@Test
	void loadsTheWorkplaceNumbersOfDocThree() {
		// docs/mechanics/03-structures.md, "The work area" and "Grade and capacity".
		assertEquals(2048, SHIPPED.getInt("structures.yard.maxColumns"));
		assertEquals(24, SHIPPED.getInt("structures.workplace.radius.lumberjack"));
		assertEquals(12, SHIPPED.getInt("structures.workplace.radius.fisher"));
		assertEquals(12, SHIPPED.getInt("structures.workplace.radius.quarrier"));
		assertEquals(3, SHIPPED.getInt("structures.house.gradeFurnishings"));
		assertEquals(32, SHIPPED.getInt("structures.workplace.count.farmer.g1"));
		assertEquals(96, SHIPPED.getInt("structures.workplace.count.farmer.g3"));
		assertEquals(192, SHIPPED.getInt("structures.workplace.count.farmer.g5"));
		assertEquals(6, SHIPPED.getInt("structures.workplace.count.butcher.g1"));
		assertEquals(32, SHIPPED.getInt("structures.workplace.count.shepherd.g5"));
		assertEquals(24, SHIPPED.getInt("structures.workplace.count.lumberjack.g1"));
		assertEquals(240, SHIPPED.getInt("structures.workplace.count.fisher.g5"));
		assertEquals(1200, SHIPPED.getInt("structures.workplace.count.quarrier.g5"));
		assertEquals(3, SHIPPED.getInt("structures.workplace.count.smith.g1"));
		assertEquals(12, SHIPPED.getInt("structures.workplace.count.teacher.g5"));
		assertEquals(16, SHIPPED.getInt("structures.workplace.count.scholar.g5"));
		assertEquals(4, SHIPPED.getInt("structures.workplace.capacity.g5"));
	}

	@Test
	void householdMixSumsToOne() {
		double sum = SHIPPED.getDouble("households.mix.single")
				+ SHIPPED.getDouble("households.mix.couple")
				+ SHIPPED.getDouble("households.mix.familyOneChild")
				+ SHIPPED.getDouble("households.mix.familyTwoChildren");
		assertEquals(1.0, sum, 1e-9);
	}

	@Test
	void parsesTheSubsetItClaimsTo() {
		Config c = Config.parse("""
				# a comment
				top = 1

				[a.b]
				s = "x # not a comment"
				f = -1.5
				t = true
				list = ["one", "two"]
				""");

		assertEquals(1, c.getInt("top"));
		assertEquals("x # not a comment", c.getString("a.b.s"));
		assertEquals(-1.5, c.getDouble("a.b.f"), 1e-9);
		assertTrue(c.getBoolean("a.b.t"));
		assertEquals(java.util.List.of("one", "two"), c.getList("a.b.list"));
	}
}
