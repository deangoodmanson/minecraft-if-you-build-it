package ifybi.mod.integration;

import ifybi.mod.state.PlotReport;
import ifybi.mod.state.PlotWorld;
import ifybi.mod.state.TownState;
import ifybi.mod.ui.Lang;
import ifybi.mod.ui.ReportBook;
import ifybi.mod.ui.TownAccess;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Inspector's report as the player receives it
 * (docs/mechanics/04-inspector.md, step 3: "delivered as a written book to the
 * requester"; docs/mechanics/11-interface.md, Surfaces).
 *
 * <p>The world half writes a {@link PlotReport} at dawn; the screens want a
 * {@link TownAccess.Report}. This is the one place the two meet, so the book the
 * Inspector hands over at dawn and the book the Report screen hands over on
 * demand are printed from the same record by the same code.
 */
public final class Reports {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/dawn");

	private Reports() {
	}

	/** The screens' record for a stored report. */
	public static TownAccess.Report toUi(TownState state, PlotWorld plot, PlotReport report) {
		return new TownAccess.Report(
				report.plotId(),
				plot == null ? Lang.raw("ifybi.plotkind.house") : plot.name(),
				state.town.name(),
				report.passed(),
				report.grade(),
				report.capacity(),
				report.rentRange(),
				report.wageRange(),
				report.faults(),
				report.day());
	}

	/**
	 * Hand the written book to whoever asked for the inspection. An offline
	 * requester gets nothing but the log line: the report is not queued, because
	 * a fresh inspection is one right click away and the Report screen keeps the
	 * old one anyway.
	 */
	public static void deliver(ServerLevel level, TownState state, PlotWorld plot,
			PlotReport report) {
		if (plot == null || report == null) {
			return;
		}
		UUID requester = plot.requester();
		if (requester == null) {
			return;
		}
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(requester);
		if (player == null) {
			LOG.info("{}: the report on {} is ready but {} is offline", state.town.name(),
					plot.name(), requester);
			return;
		}
		TownAccess.Report ui = toUi(state, plot, report);
		ReportBook.give(player, ui);
		player.sendSystemMessage(Component.literal(ui.passed()
				? Lang.raw("ifybi.report.pass", ui.day(), Lang.raw("ifybi.plotkind.house"),
						ui.grade(), ui.capacity())
				: Lang.raw("ifybi.report.fail", ui.day())));
		player.sendSystemMessage(Lang.text("ifybi.report.book.delivered", plot.name()));
	}
}
