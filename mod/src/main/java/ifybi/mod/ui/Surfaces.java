package ifybi.mod.ui;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;

/**
 * The passive surfaces of [11 Interface]'s table: the title and subtitle on
 * entering a Claim, the quieter action-bar line, and the boss bar that counts
 * down to an official's arrival. All three are vanilla packets that Geyser
 * carries to Bedrock unchanged, which the M0 spike measured
 * ([docs/m0/dialogs-log.md], "Passive surfaces").
 *
 * <p>The scoreboard sidebar is the fourth, and is big enough to live in
 * {@link Sidebar}.
 */
public final class Surfaces {

	/** Vanilla's default title timings, in ticks. */
	private static final int FADE_IN = 5;
	private static final int STAY = 40;
	private static final int FADE_OUT = 10;

	private static final List<Countdown> COUNTDOWNS = new ArrayList<>();

	/**
	 * The Reviewer's boss bar, one per player who has it, keyed on the player
	 * rather than added to {@link #COUNTDOWNS}: a promotion Visit is days away
	 * and the number only moves at dawn, not once a second like the Inspector's
	 * and the Agent's short theatrical walk ({@link #arrival}), so this is
	 * refreshed on the same cadence as {@link Sidebar} instead of ticked down.
	 */
	private static final Map<UUID, ServerBossEvent> REVIEWER_BARS = new HashMap<>();

	private Surfaces() {
	}

	/** The Claim-entry title: the town's name over its Tier ([11]). */
	public static void title(ServerPlayer player, Component title, Component subtitle) {
		player.connection.send(new ClientboundSetTitlesAnimationPacket(FADE_IN, STAY, FADE_OUT));
		player.connection.send(new ClientboundSetTitleTextPacket(title));
		player.connection.send(new ClientboundSetSubtitleTextPacket(subtitle));
	}

	/** A one-line notice: "Leaving Rivermouth", "Rent delivered: 2 diamonds". */
	public static void actionBar(ServerPlayer player, String text) {
		player.connection.send(new ClientboundSetActionBarTextPacket(
				Component.literal(text).withStyle(ChatFormatting.GRAY)));
	}

	/** A louder action-bar line, for something the player just did. */
	public static void actionBarLoud(ServerPlayer player, String text) {
		player.connection.send(new ClientboundSetActionBarTextPacket(
				Component.literal(text).withStyle(ChatFormatting.YELLOW)));
	}

	/**
	 * A countdown to an Inspector's or an Agent's arrival ([11], Surfaces).
	 * The label is re-rendered once a second with the seconds remaining, so the
	 * caller passes a lang key that takes one {@code %s}.
	 *
	 * @param labelKey a key such as {@code ifybi.bossbar.inspector}
	 * @param seconds  how long the walk takes; the bar retires itself at zero
	 */
	public static void arrival(Collection<ServerPlayer> players, String labelKey, int seconds) {
		if (players.isEmpty() || seconds <= 0) {
			return;
		}

		ServerBossEvent bar = new ServerBossEvent(
				Lang.text(labelKey, seconds + "s"),
				BossEvent.BossBarColor.GREEN,
				BossEvent.BossBarOverlay.NOTCHED_10);
		bar.setDarkenScreen(false);
		bar.setPlayBossMusic(false);
		bar.setCreateWorldFog(false);
		players.forEach(bar::addPlayer);

		synchronized (COUNTDOWNS) {
			COUNTDOWNS.add(new Countdown(bar, labelKey, seconds * 20, seconds * 20));
		}
	}

	/** Advances every live countdown; wired to the end-of-tick event. */
	public static void tick(MinecraftServer server) {
		synchronized (COUNTDOWNS) {
			if (COUNTDOWNS.isEmpty()) {
				return;
			}

			COUNTDOWNS.removeIf(countdown -> {
				countdown.left--;

				if (countdown.left <= 0) {
					countdown.bar.setName(Lang.text(countdown.labelKey + ".now"));
					countdown.bar.setProgress(0.0F);
					countdown.bar.removeAllPlayers();
					return true;
				}

				countdown.bar.setProgress((float) countdown.left / countdown.total);

				if (countdown.left % 20 == 0) {
					countdown.bar.setName(
							Lang.text(countdown.labelKey, (countdown.left / 20) + "s"));
				}

				return false;
			});
		}
	}

	/**
	 * [11], Surfaces: boss bar "Reviewer arrives in N days" while a Visit is
	 * scheduled ({@code nextVisitDay != null}), using the same
	 * {@link ServerBossEvent} machinery the Inspector's and the Agent's
	 * countdowns use, but held and refreshed by day rather than counted down by
	 * the tick — one call per player per {@link Sidebar#REFRESH_TICKS}, from
	 * {@code Ui.tick()}, is enough for a number that only moves at dawn.
	 *
	 * @param nextVisitDay the day the Visit is due, or null to remove the bar
	 * @param today        the town's current day, for "N days" left
	 */
	public static void reviewerCountdown(ServerPlayer player, Integer nextVisitDay, int today) {
		UUID id = player.getUUID();

		if (nextVisitDay == null) {
			ServerBossEvent bar = REVIEWER_BARS.remove(id);

			if (bar != null) {
				bar.removeAllPlayers();
			}

			return;
		}

		int daysLeft = Math.max(0, nextVisitDay - today);
		ServerBossEvent bar = REVIEWER_BARS.get(id);

		if (bar == null) {
			bar = new ServerBossEvent(Lang.text("ifybi.bossbar.reviewer", daysLeft),
					BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.NOTCHED_10);
			bar.setDarkenScreen(false);
			bar.setPlayBossMusic(false);
			bar.setCreateWorldFog(false);
			bar.addPlayer(player);
			REVIEWER_BARS.put(id, bar);
		}

		bar.setName(daysLeft <= 0
				? Lang.text("ifybi.bossbar.reviewer.now")
				: Lang.text("ifybi.bossbar.reviewer", daysLeft));
		bar.setProgress((float) Math.min(1.0, Math.max(0.0, daysLeft / 30.0)));
	}

	/** Takes a player's Reviewer bar away: leaving the Claim, logout. */
	public static void forgetReviewer(UUID player) {
		ServerBossEvent bar = REVIEWER_BARS.remove(player);

		if (bar != null) {
			bar.removeAllPlayers();
		}
	}

	/** Drops every bar; called when the server stops so nothing leaks a player. */
	public static void clear() {
		synchronized (COUNTDOWNS) {
			COUNTDOWNS.forEach(countdown -> countdown.bar.removeAllPlayers());
			COUNTDOWNS.clear();
		}

		REVIEWER_BARS.values().forEach(ServerBossEvent::removeAllPlayers);
		REVIEWER_BARS.clear();
	}

	private static final class Countdown {
		private final ServerBossEvent bar;
		private final String labelKey;
		private final int total;
		private int left;

		private Countdown(ServerBossEvent bar, String labelKey, int total, int left) {
			this.bar = bar;
			this.labelKey = labelKey;
			this.total = total;
			this.left = left;
		}
	}
}
