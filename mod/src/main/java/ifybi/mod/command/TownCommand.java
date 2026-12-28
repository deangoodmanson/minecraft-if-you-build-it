package ifybi.mod.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;
import ifybi.mod.ui.ClaimTitles;
import ifybi.mod.ui.Dialogs;
import ifybi.mod.ui.Lang;
import ifybi.mod.ui.MemberRole;
import ifybi.mod.ui.Money;
import ifybi.mod.ui.Prefs;
import ifybi.mod.ui.ReportBook;
import ifybi.mod.ui.Screens;
import ifybi.mod.ui.Sidebar;
import ifybi.mod.ui.TownAccess;
import ifybi.mod.world.BorderScan;
import ifybi.mod.world.Emblem;
import ifybi.mod.ui.TownAccess.Member;
import ifybi.mod.ui.TownAccess.Outcome;
import ifybi.mod.ui.TownAccess.PlotRef;
import ifybi.mod.ui.TownAccess.WorkplaceInfo;
import ifybi.rules.Config;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Town;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * {@code /town …}: every screen by command, and the two player toggles
 * ([11 Interface]; PRD US-10.1, US-10.5).
 *
 * <pre>
 *   /town                          the Town screen
 *   /town status                   the Notice Board's text, in chat
 *   /town rent &lt;plot&gt; &lt;price&gt;       a price in currency items per week
 *   /town wage &lt;plot&gt; &lt;wage&gt;        a wage in currency items per week
 *   /town inspect [plot]           queue a Plot for the next dawn
 *   /town members …                the Members screen, and its actions
 *   /town evict &lt;plot&gt;             the two-button confirmation
 *   /town promote [apply]          the Promotion screen, or apply for it
 *   /town review                   the Review report
 *   /town market                   the Market screen
 *   /town hud on|off               the scoreboard sidebar
 *   /town titles on|off            the Claim-entry title
 *   /town scan                     gold Claim / red leak preview for 30s
 * </pre>
 *
 * <p>{@code /town ui …} is the other half: the targets of every dialog button.
 * They are permission 0 on purpose. A dialog's {@code run_command} action
 * executes as the player who clicked, and a Bedrock player who is not an
 * operator still has to be able to submit a rent — so the gate on every one of
 * them is the player's {@link MemberRole}, checked here, and never a permission
 * level. (Brigadier applies a parent's {@code requires} to every child, so an
 * operator gate on {@code /town} would break every button.)
 */
public final class TownCommand {

	private TownCommand() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("town")
				.executes(context -> openTown(context.getSource()))
				.then(Commands.literal("status").executes(TownCommand::status))
				.then(Commands.literal("scan").executes(TownCommand::scan))
				.then(Commands.literal("banner").executes(TownCommand::banner))
				.then(Commands.literal("market")
						.executes(context -> openMarket(context.getSource(), 0))
						.then(Commands.argument("page", IntegerArgumentType.integer(0, 999))
								.executes(context -> openMarket(context.getSource(),
										IntegerArgumentType.getInteger(context, "page")))))
				.then(Commands.literal("rent")
						.then(plotArgument()
								.then(Commands.argument("price", DoubleArgumentType.doubleArg(0))
										.executes(TownCommand::rent))))
				.then(Commands.literal("wage")
						.then(plotArgument()
								.then(Commands.argument("wage", DoubleArgumentType.doubleArg(0))
										.executes(TownCommand::wage))))
				.then(Commands.literal("inspect")
						.executes(context -> openPlots(context.getSource()))
						.then(plotArgument().executes(TownCommand::inspect)))
				.then(Commands.literal("evict")
						.then(plotArgument().executes(TownCommand::evict)))
				.then(Commands.literal("promote")
						.executes(context -> openPromotion(context.getSource()))
						.then(Commands.literal("apply").executes(TownCommand::applyPromotion)))
				.then(Commands.literal("review")
						.executes(context -> openReview(context.getSource())))
				.then(Commands.literal("members")
						.executes(context -> openMembers(context.getSource()))
						.then(Commands.literal("invite")
								.then(Commands.argument("player", StringArgumentType.word())
										.executes(TownCommand::invite)))
						.then(memberAction("remove", TownCommand::doRemove))
						.then(memberAction("promote",
								(source, town, member) -> TownAccess.get().setRole(
										source.getPlayerOrException(), town, member.id(),
										MemberRole.OWNER)))
						.then(memberAction("demote",
								(source, town, member) -> TownAccess.get().setRole(
										source.getPlayerOrException(), town, member.id(),
										MemberRole.MEMBER)))
						.then(memberAction("transfer",
								(source, town, member) -> TownAccess.get().transferFounder(
										source.getPlayerOrException(), town, member.id()))))
				.then(toggle("hud", (player, on) -> {
					Prefs.setHud(player.getUUID(), on);

					if (!on) {
						Sidebar.hide(player);
					}

					return Lang.text(on ? "ifybi.cmd.hud.on" : "ifybi.cmd.hud.off");
				}))
				.then(toggle("titles", (player, on) -> {
					Prefs.setTitles(player.getUUID(), on);

					if (on && !ClaimTitles.serverEnabled()) {
						return Lang.text("ifybi.cmd.titles.disabled");
					}

					return Lang.text(on ? "ifybi.cmd.titles.on" : "ifybi.cmd.titles.off");
				}))
				.then(ui()));
	}

	// =====================================================================
	// The screens
	// =====================================================================

	private static int openTown(CommandSourceStack source) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		TownAccess access = TownAccess.get();
		Optional<Town> town = access.townOf(player);

		if (town.isEmpty()) {
			source.sendFailure(Lang.text("ifybi.cmd.notinatown"));
			return 0;
		}

		Dialogs.open(player, Screens.town(player, town.get(), access));
		return 1;
	}

	private static int openPlots(CommandSourceStack source) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		TownAccess access = TownAccess.get();
		Optional<Town> town = access.townOf(player);

		if (town.isEmpty()) {
			source.sendFailure(Lang.text("ifybi.cmd.notinatown"));
			return 0;
		}

		Dialogs.open(player, Screens.plots(town.get(), access.plots(town.get())));
		return 1;
	}

	/** {@code /town promote}, {@code /town ui promotion}: [11], Screens, Promotion. */
	private static int openPromotion(CommandSourceStack source) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		TownAccess access = TownAccess.get();
		Optional<Town> town = access.townOf(player);

		if (town.isEmpty()) {
			source.sendFailure(Lang.text("ifybi.cmd.notinatown"));
			return 0;
		}

		Dialogs.open(player, Screens.promotion(player, town.get(), access));
		return 1;
	}

	/**
	 * {@code /town review}, {@code /town ui review}: [11], Screens, Report (the
	 * Reviewer's). A written copy goes into the requester's pack the same way
	 * an Inspector's report does ([11], Surfaces).
	 */
	private static int openReview(CommandSourceStack source) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		TownAccess access = TownAccess.get();
		Optional<Town> town = access.townOf(player);

		if (town.isEmpty()) {
			source.sendFailure(Lang.text("ifybi.cmd.notinatown"));
			return 0;
		}

		Dialogs.open(player, Screens.review(player, town.get(), access));
		access.latestReview(town.get())
				.ifPresent(review -> ReportBook.giveReview(player, town.get(), review));
		return 1;
	}

	/**
	 * {@code /town promote apply}, and {@code /town ui promote-apply}: the
	 * Promotion and Review screens' Apply button ([09], "The process").
	 */
	private static int applyPromotion(CommandContext<CommandSourceStack> context)
			throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayerOrException();
		TownAccess access = TownAccess.get();
		Town town = access.townOf(player).orElse(null);

		if (town == null) {
			source.sendFailure(Lang.text("ifybi.cmd.notinatown"));
			return 0;
		}

		if (!allowed(source, town, MemberRole::canPromote, "ifybi.cmd.needowner")) {
			return 0;
		}

		return report(source, access.promote(player, town));
	}

	/**
	 * [11], Screens, Market: every open Lease on the <em>server</em>, so this
	 * one needs no town and refuses nobody. Paged, because a busy server's
	 * market is longer than a dialog reads well.
	 */
	private static int openMarket(CommandSourceStack source, int page)
			throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		Dialogs.open(player, Screens.market(TownAccess.get().openLeases(), page));
		return 1;
	}

	private static int openMembers(CommandSourceStack source) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		TownAccess access = TownAccess.get();
		Optional<Town> town = access.townOf(player);

		if (town.isEmpty()) {
			source.sendFailure(Lang.text("ifybi.cmd.notinatown"));
			return 0;
		}

		MemberRole role = access.roleOf(town.get(), player.getUUID()).orElse(null);

		if (role == null || !role.canOpenMembers()) {
			source.sendFailure(Lang.text("ifybi.cmd.needowner"));
			return 0;
		}

		Dialogs.open(player,
				Screens.members(player, town.get(), access.members(town.get()), role));
		return 1;
	}

	/** The Notice Board's text; item-frame maps are M4 ([11], "Images"). */
	private static int status(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		TownAccess access = TownAccess.get();
		Optional<Town> town = source.getPlayer() == null
				? Optional.empty()
				: access.townOf(source.getPlayer());

		if (town.isEmpty()) {
			source.sendFailure(Lang.text("ifybi.cmd.notinatown"));
			return 0;
		}

		for (String line : Screens.statusLines(town.get(), access)) {
			source.sendSuccess(() -> Component.literal(line), false);
		}

		return 1;
	}

	/**
	 * {@code /town scan}: paint the Claim gold and any leak red for 30 seconds,
	 * client-side only (fake block updates to the player who ran it).
	 */
	private static int scan(CommandContext<CommandSourceStack> context)
			throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayerOrException();
		TownAccess access = TownAccess.get();
		Town town = access.townOf(player).orElse(null);

		if (town == null) {
			source.sendFailure(Lang.text("ifybi.cmd.notinatown"));
			return 0;
		}

		if (!gate(source, access, town, player, role -> true, "ifybi.cmd.notamember")) {
			return 0;
		}

		BorderScan.start(player, town);
		return 1;
	}

	/**
	 * {@code /town banner}: a fresh copy of the town's own emblem banner, for
	 * planting beside a gate, a door, or a gap in the road (02, "Flags").
	 */
	private static int banner(CommandContext<CommandSourceStack> context)
			throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayerOrException();
		TownAccess access = TownAccess.get();
		Town town = access.townOf(player).orElse(null);

		if (town == null) {
			source.sendFailure(Lang.text("ifybi.cmd.notinatown"));
			return 0;
		}

		if (!gate(source, access, town, player, role -> true, "ifybi.cmd.notamember")) {
			return 0;
		}

		TownState state = Towns.get(town.id());

		if (state == null) {
			source.sendFailure(Lang.text("ifybi.cmd.towngone"));
			return 0;
		}

		ItemStack stack = Emblem.stack(state.emblem, player.level().registryAccess());

		if (!player.getInventory().add(stack)) {
			player.drop(stack, false);
		}

		source.sendSuccess(() -> Lang.text("ifybi.cmd.banner.given", town.name()), false);

		// A plain white banner is the Charter recipe's own default (WorldModule
		// #charter), so more than one town is likely to share this exact emblem;
		// worth telling the player, since a stranger's white banner closes their
		// gaps too.
		if (!state.emblem.contains("|")) {
			source.sendSuccess(() -> Lang.text("ifybi.cmd.banner.plain"), false);
		}

		return 1;
	}

	// =====================================================================
	// Actions
	// =====================================================================

	/** {@code /town rent <plot> <price>}: a price in currency items per week (05). */
	private static int rent(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayerOrException();
		TownAccess access = TownAccess.get();
		Town town = access.townOf(player).orElse(null);

		if (town == null) {
			source.sendFailure(Lang.text("ifybi.cmd.notinatown"));
			return 0;
		}

		if (!allowed(source, town, MemberRole::canSetPrice, "ifybi.cmd.needowner")) {
			return 0;
		}

		PlotRef ref = plot(context, access, town);

		if (ref == null) {
			return 0;
		}

		Config config = ModConfig.get();
		double perWeek = DoubleArgumentType.getDouble(context, "price");
		double marks = Money.marksPerDay(config, perWeek);

		if (!ref.plot().isHouse() || !ref.plot().certified()) {
			source.sendFailure(Lang.text("ifybi.cmd.notcertified", ref.name()));
			return 0;
		}

		Range range = Screens.effectiveRange(config, town, ref.plot());

		if (!range.contains(marks)) {
			source.sendFailure(Lang.text("ifybi.cmd.priceoutofrange",
					Money.format(perWeek), Money.rangeText(config, range)));
			return 0;
		}

		return report(source, access.setPrice(player, town, ref, marks));
	}

	/**
	 * {@code /town wage <plot> <wage>}: the wage slider's command twin, in
	 * currency items per week like every other price ([11], "The rent slider";
	 * [13], "Wage range"). Refused outside the Inspector's range, in the same
	 * words {@code /town rent} refuses a price outside its own.
	 */
	private static int wage(CommandContext<CommandSourceStack> context)
			throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayerOrException();
		TownAccess access = TownAccess.get();
		Town town = access.townOf(player).orElse(null);

		if (town == null) {
			source.sendFailure(Lang.text("ifybi.cmd.notinatown"));
			return 0;
		}

		if (!allowed(source, town, MemberRole::canSetPrice, "ifybi.cmd.needowner")) {
			return 0;
		}

		PlotRef ref = plot(context, access, town);

		if (ref == null) {
			return 0;
		}

		WorkplaceInfo work = payingWorkplace(source, access, town, ref);

		if (work == null) {
			return 0;
		}

		Config config = ModConfig.get();
		double perWeek = DoubleArgumentType.getDouble(context, "wage");
		double marks = Money.marksPerDay(config, perWeek);

		if (!work.wageRange().contains(marks)) {
			source.sendFailure(Lang.text("ifybi.cmd.wageoutofrange",
					Money.format(perWeek), Money.rangeText(config, work.wageRange())));
			return 0;
		}

		// [13], "Wage": a mine's Wage lives on its own OreMine, not the Plot's
		// generic wage field a School uses, so it goes through setMineWage
		// instead of setWage — the same distinction TownAccess draws.
		return report(source, ref.plot().mine() != null
				? access.setMineWage(player, ref.plot(), marks)
				: access.setWage(player, town, ref, marks));
	}

	/**
	 * The Workplace behind a wage command, or null with the refusal already
	 * sent: not a Workplace at all, not certified, or world-paid — a Farmer's
	 * income is its Job's and there is no wage to set ([06]).
	 */
	private static WorkplaceInfo payingWorkplace(CommandSourceStack source, TownAccess access,
			Town town, PlotRef ref) {
		if (!ref.plot().employs() || !ref.plot().certified()) {
			source.sendFailure(Lang.text("ifybi.cmd.notaworkplace", ref.name()));
			return null;
		}

		WorkplaceInfo work = access.workplace(town, ref).orElse(null);

		if (work == null) {
			source.sendFailure(Lang.text("ifybi.cmd.notaworkplace", ref.name()));
			return null;
		}

		if (!work.ownerPaid()) {
			source.sendFailure(Lang.text("ifybi.cmd.notownerpaid", ref.name()));
			return null;
		}

		return work;
	}

	private static int inspect(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayerOrException();
		TownAccess access = TownAccess.get();
		Town town = access.townOf(player).orElse(null);

		if (town == null) {
			source.sendFailure(Lang.text("ifybi.cmd.notinatown"));
			return 0;
		}

		if (!allowed(source, town, MemberRole::canRequestInspection, "ifybi.cmd.notamember")) {
			return 0;
		}

		PlotRef ref = plot(context, access, town);
		return ref == null ? 0 : report(source, access.requestInspection(player, town, ref));
	}

	private static int evict(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayerOrException();
		TownAccess access = TownAccess.get();
		Town town = access.townOf(player).orElse(null);

		if (town == null) {
			source.sendFailure(Lang.text("ifybi.cmd.notinatown"));
			return 0;
		}

		if (!allowed(source, town, MemberRole::canEvict, "ifybi.cmd.needowner")) {
			return 0;
		}

		PlotRef ref = plot(context, access, town);

		if (ref == null) {
			return 0;
		}

		// Destructive: the two-button dialog names the consequence ([11]).
		Dialogs.open(player, Screens.confirmEvict(town, ref, access.today(town)));
		return 1;
	}

	private static int invite(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayerOrException();
		TownAccess access = TownAccess.get();
		Town town = access.townOf(player).orElse(null);

		if (town == null) {
			source.sendFailure(Lang.text("ifybi.cmd.notinatown"));
			return 0;
		}

		if (!allowed(source, town, MemberRole::canInvite, "ifybi.cmd.needowner")) {
			return 0;
		}

		return report(source, access.invite(player, town,
				StringArgumentType.getString(context, "player")));
	}

	private static Outcome doRemove(CommandSourceStack source, Town town, Member member)
			throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		MemberRole role = TownAccess.get().roleOf(town, player.getUUID()).orElse(null);

		if (role == null || !role.canRemove(member.role())) {
			return Outcome.fail(Lang.text("ifybi.cmd.cannotremove",
					member.name(), Screens.roleName(member.role())));
		}

		return TownAccess.get().removeMember(player, town, member.id());
	}

	// =====================================================================
	// /town ui … — the targets of every dialog button
	// =====================================================================

	private static LiteralArgumentBuilder<CommandSourceStack> ui() {
		return Commands.literal("ui")
				.then(Commands.literal("town").executes(c -> openTown(c.getSource())))
				.then(Commands.literal("plots").executes(c -> openPlots(c.getSource())))
				.then(Commands.literal("market")
						.executes(c -> openMarket(c.getSource(), 0))
						.then(Commands.argument("page", IntegerArgumentType.integer(0, 999))
								.executes(c -> openMarket(c.getSource(),
										IntegerArgumentType.getInteger(c, "page")))))
				.then(Commands.literal("members").executes(c -> openMembers(c.getSource())))
				.then(Commands.literal("plot").then(idArgument().executes(TownCommand::uiPlot)))
				.then(Commands.literal("mine").then(idArgument().executes(TownCommand::uiMine)))
				.then(Commands.literal("report").then(idArgument().executes(TownCommand::uiReport)))
				.then(Commands.literal("rent").then(idArgument().executes(TownCommand::uiRent)))
				.then(Commands.literal("wage").then(idArgument().executes(TownCommand::uiWage)))
				.then(Commands.literal("wageset").then(idArgument()
						.then(Commands.argument("hundredths", IntegerArgumentType.integer(0, 100000))
								.executes(TownCommand::uiWageSet))))
				.then(Commands.literal("rentset").then(idArgument()
						.then(Commands.argument("hundredths", IntegerArgumentType.integer(0, 100000))
								.executes(TownCommand::uiRentSet))))
				.then(Commands.literal("inspect").then(idArgument().executes(TownCommand::uiInspect)))
				.then(Commands.literal("appraise")
						.then(idArgument().executes(TownCommand::uiAppraise)))
				.then(Commands.literal("evict").then(idArgument().executes(TownCommand::uiEvict)))
				.then(Commands.literal("evictnow")
						.then(idArgument().executes(TownCommand::uiEvictNow)))
				.then(Commands.literal("promotion").executes(c -> openPromotion(c.getSource())))
				.then(Commands.literal("review").executes(c -> openReview(c.getSource())))
				.then(Commands.literal("promote-apply").executes(TownCommand::applyPromotion))
				.then(Commands.literal("invite").executes(TownCommand::uiInvite))
				.then(Commands.literal("inviteset")
						.then(Commands.argument("player", StringArgumentType.word())
								.executes(TownCommand::invite)))
				.then(Commands.literal("member")
						.then(idArgument().executes(TownCommand::uiMember)))
				.then(Commands.literal("memberremove")
						.then(idArgument().executes(TownCommand::uiMemberRemove)))
				.then(Commands.literal("memberrole").then(idArgument()
						.then(Commands.argument("role", StringArgumentType.word())
								.executes(TownCommand::uiMemberRole))))
				.then(Commands.literal("membertransfer")
						.then(idArgument().executes(TownCommand::uiMemberTransfer)))
				.then(Commands.literal("dissolve").executes(TownCommand::uiDissolve))
				.then(Commands.literal("dissolvenow").executes(TownCommand::uiDissolveNow));
	}

	private static int uiPlot(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		return withPlot(context, (source, player, access, town, ref) -> {
			Dialogs.open(player, Screens.plot(player, town, ref, access));
			return 1;
		});
	}

	/** [11], Screens, Mine: the Mine screen's own command twin ({@code /town ui mine}). */
	private static int uiMine(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		return withPlot(context, (source, player, access, town, ref) -> {
			Dialogs.open(player, Screens.mine(player, town, ref, access));
			return 1;
		});
	}

	private static int uiReport(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		return withPlot(context, (source, player, access, town, ref) ->
				access.lastReport(town, ref)
						.map(report -> {
							Dialogs.open(player, Screens.report(town, ref, report));
							// [11], Surfaces: a written book is the durable copy.
							ReportBook.give(player, report);
							return 1;
						})
						.orElseGet(() -> {
							source.sendFailure(Lang.text("ifybi.plot.report.none"));
							return 0;
						}));
	}

	private static int uiRent(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		return withPlot(context, (source, player, access, town, ref) -> {
			if (!gate(source, access, town, player, MemberRole::canSetPrice, "ifybi.cmd.needowner")) {
				return 0;
			}

			// [11], Screens, Plot: the rent button is only on a certified House,
			// so the command behind it says the same thing rather than opening a
			// slider over a range that does not exist yet.
			if (!ref.plot().isHouse() || !ref.plot().certified()) {
				source.sendFailure(Lang.text("ifybi.cmd.notcertified", ref.name()));
				return 0;
			}

			Dialogs.open(player, Screens.rent(town, ref, access));
			return 1;
		});
	}

	/** The rent slider's Set button lands here, with the slider's hundredths. */
	private static int uiRentSet(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		int hundredths = IntegerArgumentType.getInteger(context, "hundredths");

		return withPlot(context, (source, player, access, town, ref) -> {
			if (!gate(source, access, town, player, MemberRole::canSetPrice, "ifybi.cmd.needowner")) {
				return 0;
			}

			double marks = Money.fromHundredths(ModConfig.get(), hundredths);
			Outcome outcome = access.setPrice(player, town, ref, marks);
			report(source, outcome);

			if (outcome.ok()) {
				ifybi.mod.ui.Surfaces.actionBarLoud(player, outcome.message().getString());
			}

			return outcome.ok() ? 1 : 0;
		});
	}

	/** The Plot screen's "Set the wage" button. */
	private static int uiWage(CommandContext<CommandSourceStack> context)
			throws CommandSyntaxException {
		return withPlot(context, (source, player, access, town, ref) -> {
			if (!gate(source, access, town, player, MemberRole::canSetPrice, "ifybi.cmd.needowner")) {
				return 0;
			}

			WorkplaceInfo work = payingWorkplace(source, access, town, ref);

			if (work == null) {
				return 0;
			}

			Dialogs.open(player, Screens.wage(town, ref, work));
			return 1;
		});
	}

	/** The wage slider's Set button lands here, with the slider's hundredths. */
	private static int uiWageSet(CommandContext<CommandSourceStack> context)
			throws CommandSyntaxException {
		int hundredths = IntegerArgumentType.getInteger(context, "hundredths");

		return withPlot(context, (source, player, access, town, ref) -> {
			if (!gate(source, access, town, player, MemberRole::canSetPrice, "ifybi.cmd.needowner")) {
				return 0;
			}

			if (payingWorkplace(source, access, town, ref) == null) {
				return 0;
			}

			double marks = Money.fromHundredths(ModConfig.get(), hundredths);
			Outcome outcome = ref.plot().mine() != null
					? access.setMineWage(player, ref.plot(), marks)
					: access.setWage(player, town, ref, marks);
			report(source, outcome);

			if (outcome.ok()) {
				ifybi.mod.ui.Surfaces.actionBarLoud(player, outcome.message().getString());
			}

			return outcome.ok() ? 1 : 0;
		});
	}

	private static int uiInspect(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		return withPlot(context, (source, player, access, town, ref) -> {
			if (!gate(source, access, town, player, MemberRole::canRequestInspection,
					"ifybi.cmd.notamember")) {
				return 0;
			}

			return report(source, access.requestInspection(player, town, ref));
		});
	}

	private static int uiAppraise(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		return withPlot(context, (source, player, access, town, ref) -> {
			if (!gate(source, access, town, player, MemberRole::canRequestAppraisal,
					"ifybi.cmd.needowner")) {
				return 0;
			}

			return report(source, access.requestAppraisal(player, town, ref));
		});
	}

	private static int uiEvict(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		return withPlot(context, (source, player, access, town, ref) -> {
			if (!gate(source, access, town, player, MemberRole::canEvict, "ifybi.cmd.needowner")) {
				return 0;
			}

			Dialogs.open(player, Screens.confirmEvict(town, ref, access.today(town)));
			return 1;
		});
	}

	private static int uiEvictNow(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		return withPlot(context, (source, player, access, town, ref) -> {
			if (!gate(source, access, town, player, MemberRole::canEvict, "ifybi.cmd.needowner")) {
				return 0;
			}

			return report(source, access.evict(player, town, ref));
		});
	}

	private static int uiInvite(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayerOrException();
		TownAccess access = TownAccess.get();
		Town town = access.townOf(player).orElse(null);

		if (town == null) {
			source.sendFailure(Lang.text("ifybi.cmd.notinatown"));
			return 0;
		}

		if (!gate(source, access, town, player, MemberRole::canInvite, "ifybi.cmd.needowner")) {
			return 0;
		}

		Dialogs.open(player, Screens.invite(town));
		return 1;
	}

	private static int uiMember(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		return withMember(context, (source, player, access, town, member, role) -> {
			Dialogs.open(player, Screens.member(town, member, role));
			return 1;
		});
	}

	private static int uiMemberRemove(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		return withMember(context, (source, player, access, town, member, role) ->
				report(source, doRemove(source, town, member)));
	}

	private static int uiMemberRole(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		String wanted = StringArgumentType.getString(context, "role");

		return withMember(context, (source, player, access, town, member, role) -> {
			if (!role.canSetRole()) {
				source.sendFailure(Lang.text("ifybi.cmd.needfounder"));
				return 0;
			}

			return report(source,
					access.setRole(player, town, member.id(), MemberRole.of(wanted)));
		});
	}

	private static int uiMemberTransfer(CommandContext<CommandSourceStack> context)
			throws CommandSyntaxException {
		return withMember(context, (source, player, access, town, member, role) -> {
			if (!role.canTransferFounder()) {
				source.sendFailure(Lang.text("ifybi.cmd.needfounder"));
				return 0;
			}

			return report(source, access.transferFounder(player, town, member.id()));
		});
	}

	private static int uiDissolve(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayerOrException();
		TownAccess access = TownAccess.get();
		Town town = access.townOf(player).orElse(null);

		if (town == null) {
			source.sendFailure(Lang.text("ifybi.cmd.notinatown"));
			return 0;
		}

		if (!gate(source, access, town, player, MemberRole::canDissolve, "ifybi.cmd.needfounder")) {
			return 0;
		}

		Dialogs.open(player, Screens.confirmDissolve(town));
		return 1;
	}

	private static int uiDissolveNow(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayerOrException();
		TownAccess access = TownAccess.get();
		Town town = access.townOf(player).orElse(null);

		if (town == null) {
			source.sendFailure(Lang.text("ifybi.cmd.notinatown"));
			return 0;
		}

		if (!gate(source, access, town, player, MemberRole::canDissolve, "ifybi.cmd.needfounder")) {
			return 0;
		}

		return report(source, access.dissolve(player, town));
	}

	// =====================================================================
	// Plumbing
	// =====================================================================

	private interface PlotAction {
		int run(CommandSourceStack source, ServerPlayer player, TownAccess access, Town town,
				PlotRef ref) throws CommandSyntaxException;
	}

	private interface MemberAction {
		int run(CommandSourceStack source, ServerPlayer player, TownAccess access, Town town,
				Member member, MemberRole viewerRole) throws CommandSyntaxException;
	}

	private interface MemberOutcome {
		Outcome run(CommandSourceStack source, Town town, Member member) throws CommandSyntaxException;
	}

	private static int withPlot(CommandContext<CommandSourceStack> context, PlotAction action)
			throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayerOrException();
		TownAccess access = TownAccess.get();
		Town town = access.townOf(player).orElse(null);

		if (town == null) {
			source.sendFailure(Lang.text("ifybi.cmd.notinatown"));
			return 0;
		}

		String id = StringArgumentType.getString(context, "plot");
		PlotRef ref = access.plot(town, id).orElse(null);

		if (ref == null) {
			source.sendFailure(Lang.text("ifybi.cmd.noplot", id, town.name()));
			return 0;
		}

		return action.run(source, player, access, town, ref);
	}

	private static int withMember(CommandContext<CommandSourceStack> context, MemberAction action)
			throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();
		ServerPlayer player = source.getPlayerOrException();
		TownAccess access = TownAccess.get();
		Town town = access.townOf(player).orElse(null);

		if (town == null) {
			source.sendFailure(Lang.text("ifybi.cmd.notinatown"));
			return 0;
		}

		MemberRole role = access.roleOf(town, player.getUUID()).orElse(null);

		if (role == null || !role.canOpenMembers()) {
			source.sendFailure(Lang.text("ifybi.cmd.needowner"));
			return 0;
		}

		String id = StringArgumentType.getString(context, "plot");
		Member member = find(access.members(town), id);

		if (member == null) {
			source.sendFailure(Lang.text("ifybi.cmd.nomember"));
			return 0;
		}

		return action.run(source, player, access, town, member, role);
	}

	private static Member find(List<Member> members, String idOrName) {
		for (Member member : members) {
			if (member.id().toString().equalsIgnoreCase(idOrName)
					|| member.name().equalsIgnoreCase(idOrName)) {
				return member;
			}
		}

		return null;
	}

	/** {@code /town members remove|promote|demote|transfer <player>}. */
	private static LiteralArgumentBuilder<CommandSourceStack> memberAction(
			String name, MemberOutcome action) {
		return Commands.literal(name)
				.then(Commands.argument("plot", StringArgumentType.word())
						.suggests((context, builder) -> {
							ServerPlayer player = context.getSource().getPlayer();

							if (player != null) {
								TownAccess access = TownAccess.get();
								access.townOf(player).ifPresent(town -> access.members(town)
										.forEach(m -> builder.suggest(m.name())));
							}

							return builder.buildFuture();
						})
						.executes(context -> withMember(context,
								(source, player, access, town, member, role) ->
										report(source, action.run(source, town, member)))));
	}

	private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String>
			plotArgument() {
		return Commands.argument("plot", StringArgumentType.string())
				.suggests((context, builder) -> {
					ServerPlayer player = context.getSource().getPlayer();

					if (player != null) {
						TownAccess access = TownAccess.get();
						access.townOf(player).ifPresent(town -> SharedSuggestionProvider.suggest(
								access.plots(town).stream().map(PlotRef::name).toList(), builder));
					}

					return builder.buildFuture();
				});
	}

	/** The button targets pass a UUID, which is a word and never needs quoting. */
	private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String>
			idArgument() {
		return Commands.argument("plot", StringArgumentType.word());
	}

	private interface Toggle {
		Component apply(ServerPlayer player, boolean on);
	}

	private static LiteralArgumentBuilder<CommandSourceStack> toggle(String name, Toggle toggle) {
		return Commands.literal(name)
				.then(Commands.literal("on").executes(context -> {
					ServerPlayer player = context.getSource().getPlayerOrException();
					Component reply = toggle.apply(player, true);
					context.getSource().sendSuccess(() -> reply, false);
					return 1;
				}))
				.then(Commands.literal("off").executes(context -> {
					ServerPlayer player = context.getSource().getPlayerOrException();
					Component reply = toggle.apply(player, false);
					context.getSource().sendSuccess(() -> reply, false);
					return 1;
				}));
	}

	/** The {@code plot} argument, resolved by name or by id, or null with a reply. */
	private static PlotRef plot(CommandContext<CommandSourceStack> context, TownAccess access,
			Town town) {
		String name = StringArgumentType.getString(context, "plot");
		PlotRef ref = access.plot(town, name).orElse(null);

		if (ref == null) {
			context.getSource().sendFailure(Lang.text("ifybi.cmd.noplot", name, town.name()));
		}

		return ref;
	}

	private static boolean allowed(CommandSourceStack source, Town town,
			Predicate<MemberRole> gate, String failure) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		return gate(source, TownAccess.get(), town, player, gate, failure);
	}

	private static boolean gate(CommandSourceStack source, TownAccess access, Town town,
			ServerPlayer player, Predicate<MemberRole> allowed, String failure) {
		MemberRole role = access.roleOf(town, player.getUUID()).orElse(null);

		if (role == null) {
			source.sendFailure(Lang.text("ifybi.cmd.notamember", town.name()));
			return false;
		}

		if (!allowed.test(role)) {
			source.sendFailure(Lang.text(failure));
			return false;
		}

		return true;
	}

	private static int report(CommandSourceStack source, Outcome outcome) {
		if (outcome.ok()) {
			source.sendSuccess(outcome::message, false);
			return 1;
		}

		source.sendFailure(outcome.message());
		return 0;
	}

	/** Unused today; kept so a UUID-shaped id parses the same way everywhere. */
	static UUID uuid(String text) {
		try {
			return UUID.fromString(text);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}
}
