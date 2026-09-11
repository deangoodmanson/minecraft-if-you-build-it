package ifybi.mod.ui;

import ifybi.mod.state.ModConfig;
import ifybi.rules.Config;
import ifybi.rules.domain.NeedLevel;
import ifybi.rules.domain.Town;
import ifybi.rules.needs.NeedsRules;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.BlankFormat;
import net.minecraft.network.protocol.game.ClientboundResetScorePacket;
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;

/**
 * The scoreboard sidebar of [11 Interface], "Live status": four lines — Safety,
 * Provisions, Shelter, Residents — shown to members inside their Claim, hidden
 * outside it, and turned off per player with {@code /town hud off}.
 *
 * <p>It is sent as <strong>packets to one player</strong>, never as a real
 * server-side objective. A {@code Scoreboard} is global, and two players in two
 * towns need two different sidebars; a per-player packet sidebar also leaves any
 * other mod's real scoreboard alone until this one is shown.
 *
 * <p>Each line's text is carried twice: as the score's <em>owner</em> string, in
 * plain words, and as its display override, coloured. Modern clients render the
 * override; anything that ignores it still reads the line.
 */
public final class Sidebar {

	/** Short enough for every client's objective-name limit. */
	private static final String OBJECTIVE = "ifybi_hud";

	/** How many ticks between refreshes: a HUD does not need 20 Hz. */
	public static final int REFRESH_TICKS = 20;

	private static final Map<UUID, List<String>> SHOWN = new HashMap<>();

	private Sidebar() {
	}

	/**
	 * Brings one player's sidebar up to date.
	 *
	 * @param town the Town whose Claim the player is standing in, or null
	 */
	public static void refresh(ServerPlayer player, Town town, TownAccess access) {
		boolean wanted = town != null
				&& Prefs.hud(player.getUUID())
				&& access.roleOf(town, player.getUUID()).isPresent();

		if (!wanted) {
			hide(player);
			return;
		}

		List<String> lines = lines(ModConfig.get(), town);
		List<String> previous = SHOWN.get(player.getUUID());

		if (lines.equals(previous)) {
			return;
		}

		Objective objective = objective(town.name());

		if (previous == null) {
			player.connection.send(new ClientboundSetObjectivePacket(
					objective, ClientboundSetObjectivePacket.METHOD_ADD));
			player.connection.send(
					new ClientboundSetDisplayObjectivePacket(DisplaySlot.SIDEBAR, objective));
		} else {
			player.connection.send(new ClientboundSetObjectivePacket(
					objective, ClientboundSetObjectivePacket.METHOD_CHANGE));

			for (String gone : previous) {
				if (!lines.contains(gone)) {
					player.connection.send(new ClientboundResetScorePacket(gone, OBJECTIVE));
				}
			}
		}

		for (int i = 0; i < lines.size(); i++) {
			player.connection.send(new ClientboundSetScorePacket(
					lines.get(i),
					OBJECTIVE,
					lines.size() - i,
					Optional.of(colour(lines.get(i))),
					Optional.of(BlankFormat.INSTANCE)));
		}

		SHOWN.put(player.getUUID(), lines);
	}

	/** Takes the sidebar away: leaving the Claim, {@code /town hud off}, logout. */
	public static void hide(ServerPlayer player) {
		if (SHOWN.remove(player.getUUID()) == null) {
			return;
		}

		player.connection.send(new ClientboundSetObjectivePacket(
				objective(""), ClientboundSetObjectivePacket.METHOD_REMOVE));
	}

	/** Forgets a player entirely; called on disconnect. */
	public static void forget(UUID player) {
		SHOWN.remove(player);
	}

	/** The four lines, as [11] names them, in order. */
	static List<String> lines(Config config, Town town) {
		List<String> out = new ArrayList<>();

		double safety = town.needs().safety();
		double days = NeedsRules.provisionsDays(config, town);
		double shelter = town.needs().shelter();

		out.add(Lang.raw("ifybi.sidebar.safety",
				Math.round(safety), levelName(NeedsRules.safetyLevel(config, safety))));
		out.add(Lang.raw("ifybi.sidebar.provisions",
				Math.round(days), levelName(NeedsRules.provisionsLevel(config, days))));
		out.add(Lang.raw("ifybi.sidebar.shelter",
				Math.round(shelter), levelName(NeedsRules.shelterLevel(config, shelter))));
		out.add(Lang.raw("ifybi.sidebar.residents",
				town.residentCount(), town.tier().residentCap(config)));

		return List.copyOf(out);
	}

	private static String levelName(NeedLevel level) {
		return Lang.raw("ifybi.need." + level.name().toLowerCase(java.util.Locale.ROOT));
	}

	/**
	 * Colours follow the thresholds in [07 Basic needs], which is why the level
	 * word is already in the line: a Bedrock client that renders the sidebar in
	 * one colour still tells the player which need is red.
	 */
	private static Component colour(String line) {
		if (line.endsWith(Lang.raw("ifybi.need.red"))) {
			return Component.literal(line).withStyle(ChatFormatting.RED);
		}

		if (line.endsWith(Lang.raw("ifybi.need.yellow"))) {
			return Component.literal(line).withStyle(ChatFormatting.YELLOW);
		}

		if (line.endsWith(Lang.raw("ifybi.need.green"))) {
			return Component.literal(line).withStyle(ChatFormatting.GREEN);
		}

		return Component.literal(line).withStyle(ChatFormatting.WHITE);
	}

	/**
	 * A detached objective: it exists only to be serialised into the packet, so
	 * it is never added to the server's real scoreboard.
	 */
	private static Objective objective(String townName) {
		return new Objective(
				new Scoreboard(),
				OBJECTIVE,
				ObjectiveCriteria.DUMMY,
				Component.literal(townName).withStyle(ChatFormatting.AQUA),
				ObjectiveCriteria.RenderType.INTEGER,
				false,
				BlankFormat.INSTANCE);
	}
}
