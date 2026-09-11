package ifybi.mod.dawn;

import ifybi.rules.core.Clock;
import ifybi.rules.core.Dice;
import ifybi.rules.domain.Town;
import net.minecraft.server.level.ServerLevel;

/**
 * Time and chance, injected (ADR-0005).
 *
 * <p>The rules never read a world clock: they are handed the Town's own dawn
 * counter, which advances only on a dawn a member witnessed
 * (docs/mechanics/12-economy.md, "Exploits"). Two Towns' counters are therefore
 * not comparable, and an unattended town's counter simply does not move.
 *
 * <p>Chance is seeded from the world seed and the day, so a dawn is
 * reproducible: replaying a day rolls the same spot checks and the same
 * arrivals, which is what makes a bug report about "the dawn of day 41" worth
 * anything.
 */
public final class WorldClock {

	private WorldClock() {
	}

	/** The Town's dawn counter as a rules {@link Clock}. */
	public static Clock of(Town town) {
		return Clock.fixed(town.lastDawn());
	}

	/** The in-game day of the overworld; a dawn is a change in this number. */
	public static long worldDay(ServerLevel level) {
		return Math.floorDiv(level.getDayTime(), 24000L);
	}

	/** Seeded from the world and the Town's day, so a dawn replays identically. */
	public static Dice dice(ServerLevel level, java.util.UUID townId, int day) {
		long seed = level.getSeed();
		seed = seed * 0x9e3779b97f4a7c15L + townId.getMostSignificantBits();
		seed = seed * 0x9e3779b97f4a7c15L + townId.getLeastSignificantBits();
		seed = seed * 0x9e3779b97f4a7c15L + day;
		return new Dice(seed);
	}
}
