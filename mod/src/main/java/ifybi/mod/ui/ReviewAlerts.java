package ifybi.mod.ui;

import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

/**
 * The two action-bar lines of [11 Interface]'s Surfaces table that mark the
 * Reviewer's own moments: "The Reviewer left a Review" and "Promoted to
 * Village" — raised the moment {@link TownAccess#latestReview} or
 * {@link ifybi.rules.domain.Town#tier()} changes between two ticks for an
 * online member standing in their Claim, the same way {@link NeedAlerts}
 * catches a Need crossing.
 *
 * <p>Per player, per Town, exactly as {@link NeedAlerts}: two members in two
 * towns see two different moments, and a member who walks out of a Claim and
 * back in is not told again about something that has not moved since.
 */
public final class ReviewAlerts {

	/** Last seen (Tier, latest Review day) per player, and the Town it was seen in. */
	private static final Map<UUID, Seen> SEEN = new HashMap<>();

	private ReviewAlerts() {
	}

	/**
	 * @param town the Town whose Claim the player is standing in, or null
	 */
	public static void refresh(ServerPlayer player, Town town, TownAccess access) {
		if (town == null || access.roleOf(town, player.getUUID()).isEmpty()) {
			SEEN.remove(player.getUUID());
			return;
		}

		int reviewDay = access.latestReview(town).map(r -> r.on()).orElse(-1);
		Seen now = new Seen(town.id(), town.tier(), reviewDay);
		Seen last = SEEN.put(player.getUUID(), now);

		if (last == null || !last.town().equals(town.id())) {
			// First look at this town this session: nothing has changed while
			// this player was watching, so nothing is announced.
			return;
		}

		if (now.reviewDay() != last.reviewDay() && now.reviewDay() >= 0) {
			Surfaces.actionBarLoud(player, Lang.raw("ifybi.alert.review"));
		}

		if (now.tier() != last.tier()) {
			Surfaces.actionBarLoud(player,
					Lang.raw("ifybi.alert.promoted", Screens.tierName(now.tier())));
		}
	}

	/** Forgets a player entirely; called on disconnect. */
	public static void forget(UUID player) {
		SEEN.remove(player);
	}

	private record Seen(UUID town, Tier tier, int reviewDay) {
	}
}
