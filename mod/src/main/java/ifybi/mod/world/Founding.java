package ifybi.mod.world;

import ifybi.mod.reader.SnapshotReader;
import ifybi.mod.reader.Workers;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;
import ifybi.rules.Config;
import ifybi.rules.claim.BorderCheck;
import ifybi.rules.claim.BorderRules;
import ifybi.rules.domain.Claim;
import ifybi.rules.domain.Link;
import ifybi.rules.domain.Needs;
import ifybi.rules.domain.RoadQuality;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import ifybi.rules.inspector.InspectionRules;
import ifybi.rules.world.Column;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The survey, the refusal, and the moment a Town exists
 * (docs/mechanics/02-towns-and-plots.md, "Founding").
 *
 * <p>The survey is the rules' own Border fill, run on the worker over a
 * snapshot, never on the server thread (ADR-0005). The answer comes back on a
 * later tick, which is why placing a Charter is a two-step affair: the click is
 * taken, the block is not placed yet, and either the Town Hall appears a tick
 * later or the player is told in one line why it did not — in the rules' words,
 * not the reader's.
 */
public final class Founding {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/world");

	private Founding() {
	}

	/** Run the survey on the worker; {@code then} runs on the server thread. */
	public static void survey(ServerLevel level, BlockPos hall, Tier tier,
			Consumer<BorderCheck> then) {
		Config cfg = ModConfig.get();
		int side = tier.searchBox(cfg);
		SnapshotReader.Copy copy = SnapshotReader.copy(level, hall.getX(), hall.getZ(), side);
		Column column = new Column(hall.getX(), hall.getZ());
		Workers.runThen(() -> {
			BorderCheck border = BorderRules.check(cfg, copy.decode(), column, tier);
			LOG.debug("survey at {}: {}, {} columns, {} chunk(s) missing", column,
					border.sealed() ? "sealed" : "open at " + border.leak(), border.area(),
					copy.missingChunks());
			return border;
		}, then);
	}

	/**
	 * The same survey, on the server thread and finished before this returns.
	 * Only {@code /ifybi debug stamp} uses it: it has just written the Border
	 * itself, a tick has not passed, and the command's reply has to say whether
	 * the town it stamped exists. Nothing on a player's path runs the fill on
	 * the server thread (ADR-0005).
	 */
	public static BorderCheck surveyNow(ServerLevel level, BlockPos hall, Tier tier) {
		Config cfg = ModConfig.get();
		SnapshotReader.Copy copy = SnapshotReader.copy(level, hall.getX(), hall.getZ(),
				tier.searchBox(cfg));
		return BorderRules.check(cfg, copy.decode(), new Column(hall.getX(), hall.getZ()), tier);
	}

	/** The survey's one line: "Sealed: 4,180 columns" or "Open at 120, -35". */
	public static String surveyLine(BorderCheck border) {
		return InspectionRules.survey(border);
	}

	/**
	 * Why this Charter may not be placed here, in the words of
	 * docs/mechanics/02, or null when it may.
	 */
	public static String refusal(ServerLevel level, UUID player, BlockPos hall,
			BorderCheck border) {
		Config cfg = ModConfig.get();
		// "Open at 120, -35" and "Too large: 24,000 columns, Hamlet allows 6,400"
		// are the rules' own sentences; the reader never rewords a refusal.
		String geometry = border.surveyText();
		if (!geometry.isEmpty()) {
			return geometry;
		}
		TownState other = Towns.at(level, hall);
		if (other != null && !inGrace(other, player, hall)) {
			return "Inside " + other.town.name() + "'s claim";
		}
		if (ClaimMods.claimedByAnotherMod(level, hall)) {
			return "Inside another mod's claim";
		}
		if (Towns.foundedBy(player) >= cfg.i("towns.foundedPerPlayer")) {
			return "You already founded a town";
		}
		if (Towns.townsOf(player).size() >= cfg.i("towns.rolesPerPlayer")) {
			return "You already hold a role in " + cfg.i("towns.rolesPerPlayer") + " towns";
		}
		return null;
	}

	/**
	 * A Town Hall broken by its Founder leaves the Town standing for
	 * {@code towns.dissolveGraceDays}, during which the Charter can be re-placed
	 * inside the old claim (docs/mechanics/02).
	 */
	public static boolean inGrace(TownState town, UUID player, BlockPos at) {
		return town.dissolveOn != null && town.isFounder(player) && town.claims(at);
	}

	/**
	 * Put the Town Hall back inside a dissolving town's old claim: the grace
	 * ends and nothing was lost.
	 */
	public static void rePlace(TownState town, BlockPos hall) {
		town.hall = hall;
		town.dissolveOn = null;
		Towns.markDirty(town);
		LOG.info("{}: the Town Hall was re-placed at {} inside the grace period",
				town.town.name(), hall);
	}

	/** The Town exists from here. The caller has already placed the hall block. */
	public static TownState create(ServerLevel level, UUID founder, BlockPos hall, String name,
			String emblem, BorderCheck border) {
		Config cfg = ModConfig.get();
		int day = 1;
		UUID id = UUID.randomUUID();

		Claim claim = InspectionRules.claim(border, day);
		// A placeholder link — "far = 1, lit = 1" is what a connected link of
		// no length and a fully lit route reads as, which is honest until the
		// first dawn's own search replaces it. checkedOn is 0 (unset), not
		// today: the road link phase's own "due" test is checkedOn() == 0
		// (docs/m2/world-notes.md, "The dawn order", 3.5), which is what
		// makes the first dawn search for a real link at all — passing today
		// here left a fresh Village's road link permanently a day short of
		// ever being checked, since roads.linkRecheckDays (7) then counted
		// from founding instead of from "never".
		Link link = Link.connected(0, 1.0, 0);
		Needs needs = Needs.of(100, 0, 100);
		Town town = Town.founded(id, name, day, claim, link, RoadQuality.NONE, needs,
				cfg.d("score.beauty.initial"));

		TownState state = new TownState(id);
		state.town = town;
		state.founder = founder;
		state.founderLastSeen = System.currentTimeMillis();
		state.dimension = level.dimension().location().toString();
		state.hall = hall;
		state.emblem = emblem;
		state.lastWorldDay = worldDay(level);

		// M1a gave every new Town an invisible placeholder Workplace so that a
		// worker had an income and rent could flow. M1b has real ones: a town
		// with no certified Workplace draws no Households at all, because "a
		// Household arrives only if its worker can find a Job" (06, "Arrivals").
		Towns.add(state);
		LOG.info("{} founded at {} with {} columns", name, hall, border.area());
		return state;
	}

	public static long worldDay(ServerLevel level) {
		return Math.floorDiv(level.getDayTime(), 24000L);
	}
}
