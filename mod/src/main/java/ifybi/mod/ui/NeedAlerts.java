package ifybi.mod.ui;

import ifybi.mod.state.ModConfig;
import ifybi.mod.ui.TownAccess.Need;
import ifybi.mod.ui.TownAccess.NeedPenalty;
import ifybi.rules.Config;
import ifybi.rules.domain.NeedLevel;
import ifybi.rules.domain.Town;
import ifybi.rules.needs.NeedsRules;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;

/**
 * The one-line notice of [11 Interface]'s Surfaces table — "Action bar, title:
 * one-line notices … 'Safety is red'" — raised the moment a Need <em>crosses</em>
 * into yellow or into red.
 *
 * <p>On the crossing, and only on the crossing. The sidebar already carries the
 * live number every second ({@link Sidebar}); an action bar that repeated it
 * would be noise, and the thing a player must not miss is the change. Crossing
 * back up is silent: a town that recovers does not need a fanfare, and the
 * sidebar's colour says it.
 *
 * <p>The line carries the level word as well as the colour, exactly as the
 * sidebar does and for the same reason: Bedrock renders both in one colour. It
 * also carries the single largest penalty on that Need, in words, from
 * {@link TownAccess#needPenalties}, so the player is told <em>why</em> Safety
 * just went yellow and not only that it did ([07], "Monitoring").
 *
 * <p>Per player, per Town: two members standing in two towns see two different
 * crossings, and a member who walks out of a Claim and back in is not told
 * again about a Need that has not moved.
 */
public final class NeedAlerts {

	/** Last seen level per Need, per player, and the Town it was seen in. */
	private static final Map<UUID, Seen> SEEN = new HashMap<>();

	private NeedAlerts() {
	}

	/**
	 * Compares this tick's levels with the last ones and posts a line for every
	 * Need that just crossed downward.
	 *
	 * @param town the Town whose Claim the player is standing in, or null
	 */
	public static void refresh(ServerPlayer player, Town town, TownAccess access) {
		if (town == null || access.roleOf(town, player.getUUID()).isEmpty()) {
			// Outside a Claim, or somebody else's town: the sidebar is not shown
			// there either, so neither is its alarm.
			SEEN.remove(player.getUUID());
			return;
		}

		Config config = ModConfig.get();
		Map<Need, NeedLevel> now = levels(config, town);
		Seen last = SEEN.get(player.getUUID());
		SEEN.put(player.getUUID(), new Seen(town.id(), now));

		if (last == null || !last.town().equals(town.id())) {
			// First look at this town. Its Needs have not crossed anything while
			// this player was watching, so nothing is announced.
			return;
		}

		List<NeedPenalty> penalties = null;

		for (Need need : Need.values()) {
			NeedLevel before = last.levels().get(need);
			NeedLevel after = now.get(need);

			if (before == null || after == null || after.ordinal() <= before.ordinal()
					|| after == NeedLevel.GREEN) {
				continue;
			}

			if (penalties == null) {
				penalties = access.needPenalties(town);
			}

			String line = line(need, after, penalties);

			if (after == NeedLevel.RED) {
				Surfaces.actionBarLoud(player, line);
			} else {
				Surfaces.actionBar(player, line);
			}
		}
	}

	/** Forgets a player entirely; called on disconnect. */
	public static void forget(UUID player) {
		SEEN.remove(player);
	}

	/** The line, with the largest penalty on that Need when the world has one. */
	static String line(Need need, NeedLevel level, List<NeedPenalty> penalties) {
		String name = Lang.raw("ifybi.need.name." + need.key());
		String word = Lang.raw("ifybi.need." + level.name().toLowerCase(java.util.Locale.ROOT));

		for (NeedPenalty penalty : penalties) {
			if (penalty.need() == need && !penalty.text().isBlank()) {
				return Lang.raw("ifybi.alert.need", name, word, penalty.text());
			}
		}

		return Lang.raw("ifybi.alert.need.plain", name, word);
	}

	static Map<Need, NeedLevel> levels(Config config, Town town) {
		Map<Need, NeedLevel> out = new EnumMap<>(Need.class);
		out.put(Need.SAFETY, NeedsRules.safetyLevel(config, town.needs().safety()));
		out.put(Need.PROVISIONS,
				NeedsRules.provisionsLevel(config, NeedsRules.provisionsDays(config, town)));
		out.put(Need.SHELTER, NeedsRules.shelterLevel(config, town.needs().shelter()));
		return out;
	}

	private record Seen(UUID town, Map<Need, NeedLevel> levels) {
	}
}
