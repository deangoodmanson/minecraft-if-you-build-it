package ifybi.mod.ui;

import ifybi.mod.state.ModConfig;
import ifybi.mod.ui.TownAccess.NoticeLine;
import ifybi.rules.Config;
import ifybi.rules.domain.NeedLevel;
import ifybi.rules.domain.Town;
import ifybi.rules.needs.NeedsRules;
import java.util.ArrayList;
import java.util.List;

/**
 * The {@code [Notice]} sign itself ([11 Interface], Surfaces: "Sign — marking
 * Plots, Treasury, Granary, Notice Board", and [07], "Monitoring": "Notice
 * Board and {@code /town status} show all three scores with their thresholds").
 *
 * <p>{@code /town status} prints the Board's full text in chat; this is what a
 * player reads without typing anything, standing in front of the board. A sign
 * has four lines and about fifteen characters of comfortable width, so it
 * carries the town's name, Safety with its level word, Provisions and Shelter
 * together, and how many notices are waiting. The full sentence for each — the
 * thresholds and the largest penalty — is one {@code /town status} away, and
 * the item-frame maps beside the board are M4 ([11], "Images").
 *
 * <p>Refreshed on a timer rather than on a change, because a Need moves every
 * in-game hour and a dawn moves everything. Nothing is cached here on purpose:
 * {@link TownAccess#setNoticeSign} compares the lines with what is actually on
 * the sign and writes only when they differ, so the board comes back to the
 * summary by itself after the dawn's own notice has been written over it. A
 * cache here would remember writing something the dawn has since replaced, and
 * the stale notice would stay up for ever.
 */
public final class NoticeSign {

	/** How often the sign is recomputed: often enough to be current, rarely enough to be free. */
	public static final int REFRESH_TICKS = 100;

	private NoticeSign() {
	}

	/** Brings one Town's Notice Board up to date, if it has one. */
	public static void refresh(Town town, TownAccess access) {
		if (access.noticeBoard(town).isEmpty()) {
			return;
		}

		access.setNoticeSign(town, lines(ModConfig.get(), town, access));
	}

	/** The four lines, short enough to read on a sign. */
	static List<String> lines(Config config, Town town, TownAccess access) {
		double safety = town.needs().safety();
		double days = NeedsRules.provisionsDays(config, town);
		NeedLevel level = NeedsRules.safetyLevel(config, safety);
		List<NoticeLine> notices = access.notices(town);

		List<String> out = new ArrayList<>();
		out.add(town.name());
		out.add(Lang.raw("ifybi.sign.notice.safety", Math.round(safety),
				Lang.raw("ifybi.need." + level.name().toLowerCase(java.util.Locale.ROOT))));
		out.add(Lang.raw("ifybi.sign.notice.provisions",
				Math.round(days), Math.round(town.needs().shelter())));
		out.add(notices.isEmpty()
				? Lang.raw("ifybi.sign.notice.clear")
				: Lang.raw("ifybi.sign.notice.notices", notices.size()));
		return List.copyOf(out);
	}
}
