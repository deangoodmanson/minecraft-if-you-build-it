package ifybi.mod.ui;

import ifybi.mod.state.ModConfig;
import ifybi.rules.domain.Town;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;

/**
 * [11 Interface], "Entering a Claim": crossing into a Claim shows a title with
 * the town's name and a subtitle with its Tier, in the base colour of the
 * town's banner; leaving shows "Leaving Rivermouth" on the action bar, which is
 * quieter.
 *
 * <p>The crossing itself is the world half's to detect — it owns the Claim's
 * bounding box and its column bitset, and the check runs only when a player's
 * block column changes. This class subscribes to
 * {@link TownAccess#onClaimChange} and owns everything after the event: the
 * 10-second repeat guard, the player's {@code /town titles off}, and the
 * server's {@code titles.enabled} (PRD US-10.5).
 */
public final class ClaimTitles {

	/** "A title is not repeated for the same town within 10 seconds" ([11]). */
	public static final long REPEAT_GUARD_MS = 10_000L;

	private static final Map<UUID, Shown> LAST = new HashMap<>();

	private ClaimTitles() {
	}

	/** Subscribes to the world half's Claim-crossing event. Called once. */
	public static void register(TownAccess access) {
		access.onClaimChange(ClaimTitles::crossed);
	}

	/** Package-visible so a test or the fake can drive a crossing directly. */
	static void crossed(ServerPlayer player, Town left, Town entered) {
		if (entered != null) {
			enter(player, entered);
			return;
		}

		if (left != null) {
			leave(player, left);
		}
	}

	private static void enter(ServerPlayer player, Town town) {
		if (!enabled(player)) {
			return;
		}

		if (!allow(player.getUUID(), town.id())) {
			return;
		}

		TownAccess access = TownAccess.get();
		Style style = Style.EMPTY.withColor(colourOf(access.bannerColour(town)));

		Surfaces.title(
				player,
				Component.literal(town.name()).withStyle(style),
				Component.literal(Screens.tierName(town.tier())).withStyle(ChatFormatting.GRAY));
	}

	private static void leave(ServerPlayer player, Town town) {
		if (!enabled(player)) {
			return;
		}

		Surfaces.actionBar(player, Lang.raw("ifybi.title.leaving", town.name()));
	}

	/** Both gates: the server's {@code titles.enabled} and the player's toggle. */
	static boolean enabled(ServerPlayer player) {
		return serverEnabled() && Prefs.titles(player.getUUID());
	}

	/** {@code titles.enabled} in config/ifybi.toml; on by default. */
	public static boolean serverEnabled() {
		return ModConfig.get().bool("titles.enabled", true);
	}

	/**
	 * The repeat guard. Walking along a border does not flicker, and stepping
	 * straight from one Claim into a neighbour's shows the new name, because the
	 * guard is per town and not per player.
	 */
	static synchronized boolean allow(UUID player, UUID town) {
		long now = System.currentTimeMillis();
		Shown last = LAST.get(player);

		if (last != null && last.town.equals(town) && now - last.at < REPEAT_GUARD_MS) {
			return false;
		}

		LAST.put(player, new Shown(town, now));
		return true;
	}

	/** Forgets a player; called on disconnect. */
	public static synchronized void forget(UUID player) {
		LAST.remove(player);
	}

	/** The banner's base colour as text; Geyser maps it to the nearest legacy code. */
	static TextColor colourOf(DyeColor dye) {
		return TextColor.fromRgb(dye == null ? 0xFFFFFF : dye.getTextColor());
	}

	private record Shown(UUID town, long at) {
	}
}
