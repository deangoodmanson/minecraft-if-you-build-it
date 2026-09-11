package ifybi.mod.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import ifybi.mod.ui.Lang;
import ifybi.mod.state.ModConfig;
import ifybi.mod.ui.TownAccess;
import ifybi.mod.ui.TownAccess.Outcome;
import ifybi.mod.ui.TownAccess.PlotRef;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import java.nio.file.Path;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@code /ifybi …}: administration (PRD F11) and the four debug commands
 * ([docs/07-testing.md], "Debug commands").
 *
 * <pre>
 *   /ifybi reload
 *   /ifybi town &lt;name&gt; info|dissolve|setfounder &lt;player&gt;|settier &lt;tier&gt;
 *   /ifybi debug stamp &lt;template&gt; [tier]
 *   /ifybi debug dawn [n]
 *   /ifybi debug appeal &lt;plot&gt; &lt;n&gt;
 *   /ifybi debug arrive [n]
 * </pre>
 *
 * <p>Everything here is operator-only, and the debug branch additionally
 * refuses to run unless {@code debug.enabled} is set in the config. The gate
 * goes on each branch and never on the {@code ifybi} root: Brigadier applies a
 * parent node's {@code requires} to every child, and other parts of the mod
 * hang permission-0 children off the same root.
 *
 * <p>The debug commands do no world work themselves. They resolve their
 * arguments, check the gate, and call {@link TownAccess}, which is where the
 * world half puts the Charter, the Plots and the dawn.
 */
public final class IfybiCommand {

	private static final Logger LOGGER = LoggerFactory.getLogger("ifybi/admin");

	/** Operator level for administration and debugging. */
	private static final int OPERATOR = 2;

	private IfybiCommand() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("ifybi")
				.then(Commands.literal("reload")
						.requires(IfybiCommand::operator)
						.executes(IfybiCommand::reload))
				.then(town())
				.then(debug()));
	}

	private static boolean operator(CommandSourceStack source) {
		return source.hasPermission(OPERATOR);
	}

	// =====================================================================
	// /ifybi reload — US-11.1
	// =====================================================================

	private static int reload(CommandContext<CommandSourceStack> context) {
		Path path = ModConfig.reload();
		Lang.reload();
		context.getSource().sendSuccess(
				() -> Lang.text("ifybi.cmd.reload", path, Lang.size()), true);
		LOGGER.info("reloaded {} and {} strings", path, Lang.size());
		return 1;
	}

	// =====================================================================
	// /ifybi town <name> … — US-11.2
	// =====================================================================

	private static LiteralArgumentBuilder<CommandSourceStack> town() {
		return Commands.literal("town")
				.requires(IfybiCommand::operator)
				.then(Commands.argument("name", StringArgumentType.string())
						.suggests((context, builder) -> SharedSuggestionProvider.suggest(
								TownAccess.get().towns().stream().map(Town::name).toList(), builder))
						.then(Commands.literal("info").executes(IfybiCommand::info))
						.then(Commands.literal("dissolve").executes(IfybiCommand::dissolve))
						.then(Commands.literal("setfounder")
								.then(Commands.argument("player", StringArgumentType.word())
										.suggests((context, builder) -> SharedSuggestionProvider.suggest(
												context.getSource().getOnlinePlayerNames(), builder))
										.executes(IfybiCommand::setFounder)))
						.then(Commands.literal("settier")
								.then(Commands.argument("tier", StringArgumentType.word())
										.suggests((context, builder) -> SharedSuggestionProvider.suggest(
												java.util.Arrays.stream(Tier.values())
														.map(Tier::key).toList(), builder))
										.executes(IfybiCommand::setTier))));
	}

	private static int info(CommandContext<CommandSourceStack> context) {
		Town town = named(context);

		if (town == null) {
			return 0;
		}

		context.getSource().sendSuccess(
				() -> Component.literal(town.name()), false);

		for (Component line : TownAccess.get().info(town)) {
			context.getSource().sendSuccess(() -> line, false);
		}

		return 1;
	}

	private static int dissolve(CommandContext<CommandSourceStack> context) {
		Town town = named(context);

		if (town == null) {
			return 0;
		}

		LOGGER.info("{} dissolved {}", context.getSource().getTextName(), town.name());
		return report(context, TownAccess.get().forceDissolve(
				context.getSource().getPlayer(), town));
	}

	private static int setFounder(CommandContext<CommandSourceStack> context) {
		Town town = named(context);

		if (town == null) {
			return 0;
		}

		String player = StringArgumentType.getString(context, "player");
		LOGGER.info("{} set the Founder of {} to {}",
				context.getSource().getTextName(), town.name(), player);

		return report(context, TownAccess.get().setFounder(
				context.getSource().getPlayer(), town, player));
	}

	/** "with tier changes logged" (US-11.2). */
	private static int setTier(CommandContext<CommandSourceStack> context) {
		Town town = named(context);

		if (town == null) {
			return 0;
		}

		Tier tier;

		try {
			tier = Tier.of(StringArgumentType.getString(context, "tier"));
		} catch (IllegalArgumentException e) {
			context.getSource().sendFailure(Lang.text("ifybi.cmd.notier",
					StringArgumentType.getString(context, "tier")));
			return 0;
		}

		LOGGER.info("{} set {} from {} to {}",
				context.getSource().getTextName(), town.name(), town.tier().key(), tier.key());

		return report(context, TownAccess.get().setTier(
				context.getSource().getPlayer(), town, tier));
	}

	// =====================================================================
	// /ifybi debug … — US-11.4, off unless debug.enabled
	// =====================================================================
	// stamp, dawn, appeal, arrive.

	private static LiteralArgumentBuilder<CommandSourceStack> debug() {
		return Commands.literal("debug")
				.requires(IfybiCommand::operator)
				.then(Commands.literal("stamp")
						.then(Commands.argument("template", StringArgumentType.word())
								.suggests((context, builder) -> SharedSuggestionProvider.suggest(
										TownAccess.get().templates(), builder))
								.executes(context -> stamp(context, Tier.HAMLET))
								.then(Commands.argument("tier", StringArgumentType.word())
										.suggests((context, builder) -> SharedSuggestionProvider.suggest(
												java.util.Arrays.stream(Tier.values())
														.map(Tier::key).toList(), builder))
										.executes(context -> stamp(context, null)))))
				.then(Commands.literal("dawn")
						.executes(context -> dawn(context, 1))
						.then(Commands.argument("n", IntegerArgumentType.integer(1, 400))
								.executes(context -> dawn(context,
										IntegerArgumentType.getInteger(context, "n")))))
				.then(Commands.literal("appeal")
						.then(Commands.argument("plot", StringArgumentType.string())
								.then(Commands.argument("n", IntegerArgumentType.integer(0, 100))
										.executes(IfybiCommand::appeal))))
				.then(Commands.literal("arrive")
						.executes(context -> arrive(context, 1))
						.then(Commands.argument("n", IntegerArgumentType.integer(1, 50))
								.executes(context -> arrive(context,
										IntegerArgumentType.getInteger(context, "n")))))
				.then(Commands.literal("kit")
						.executes(IfybiCommand::kit));
	}

	/**
	 * {@code /ifybi debug kit}: the test chests at the player's feet. Not one of
	 * the three documented debug commands; a convenience for Layer 4 testing
	 * (docs/07-testing.md), and the only debug command that touches the world
	 * directly, because a chest of items is not a mechanic.
	 */
	private static int kit(CommandContext<CommandSourceStack> context)
			throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();
		if (!debugOn(source)) {
			return 0;
		}
		ServerPlayer player = source.getPlayerOrException();
		net.minecraft.core.BlockPos at = player.blockPosition().relative(
				player.getDirection(), 2);
		if (!ifybi.mod.integration.TestKit.place(player.level(), at, player.getDirection().getOpposite())) {
			source.sendFailure(Lang.text("ifybi.cmd.debug.kit.noroom"));
			return 0;
		}
		source.sendSuccess(() -> Lang.text("ifybi.cmd.debug.kit", at.getX(), at.getY(), at.getZ()), true);
		return 1;
	}

	/** {@code debug.enabled} in config/ifybi.toml, false by default. */
	private static boolean debugOn(CommandSourceStack source) {
		if (ModConfig.get().bool("debug.enabled", false)) {
			return true;
		}

		source.sendFailure(Lang.text("ifybi.cmd.debug.disabled"));
		return false;
	}

	private static int stamp(CommandContext<CommandSourceStack> context, Tier fallback)
			throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();

		if (!debugOn(source)) {
			return 0;
		}

		ServerPlayer player = source.getPlayerOrException();
		String template = StringArgumentType.getString(context, "template");
		Tier tier = fallback;

		if (tier == null) {
			try {
				tier = Tier.of(StringArgumentType.getString(context, "tier"));
			} catch (IllegalArgumentException e) {
				source.sendFailure(Lang.text("ifybi.cmd.notier",
						StringArgumentType.getString(context, "tier")));
				return 0;
			}
		}

		LOGGER.info("{} stamped '{}' at {} as a {}",
				source.getTextName(), template, player.blockPosition(), tier.key());

		return report(context, TownAccess.get().stamp(player, template, tier));
	}

	private static int dawn(CommandContext<CommandSourceStack> context, int dawns)
			throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();

		if (!debugOn(source)) {
			return 0;
		}

		ServerPlayer player = source.getPlayerOrException();
		TownAccess access = TownAccess.get();
		Town town = access.townAt(player.level(), player.blockPosition()).orElse(null);

		if (town == null) {
			source.sendFailure(Lang.text("ifybi.cmd.notstandinginatown"));
			return 0;
		}

		return report(context, access.runDawns(player, town, dawns));
	}

	private static int appeal(CommandContext<CommandSourceStack> context)
			throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();

		if (!debugOn(source)) {
			return 0;
		}

		ServerPlayer player = source.getPlayerOrException();
		TownAccess access = TownAccess.get();
		Town town = access.townOf(player).orElse(null);

		if (town == null) {
			source.sendFailure(Lang.text("ifybi.cmd.notinatown"));
			return 0;
		}

		String name = StringArgumentType.getString(context, "plot");
		PlotRef ref = access.plot(town, name).orElse(null);

		if (ref == null) {
			source.sendFailure(Lang.text("ifybi.cmd.noplot", name, town.name()));
			return 0;
		}

		return report(context, access.setAppeal(player, town, ref,
				IntegerArgumentType.getInteger(context, "n")));
	}

	/**
	 * {@code /ifybi debug arrive [n]}: {@code n} Households arrive now in the
	 * town the player stands in, through the real arrival path — the same
	 * code a dawn runs for arrivals, with only the expectation overridden to
	 * {@code n} ([docs/07-testing.md], "Debug commands").
	 */
	private static int arrive(CommandContext<CommandSourceStack> context, int n)
			throws CommandSyntaxException {
		CommandSourceStack source = context.getSource();

		if (!debugOn(source)) {
			return 0;
		}

		ServerPlayer player = source.getPlayerOrException();
		TownAccess access = TownAccess.get();
		Town town = access.townAt(player.level(), player.blockPosition()).orElse(null);

		if (town == null) {
			source.sendFailure(Lang.text("ifybi.cmd.notstandinginatown"));
			return 0;
		}

		return report(context, access.debugArrive(player, town, n));
	}

	// =====================================================================
	// Plumbing
	// =====================================================================

	private static Town named(CommandContext<CommandSourceStack> context) {
		String name = StringArgumentType.getString(context, "name");
		Town town = TownAccess.get().townNamed(name).orElse(null);

		if (town == null) {
			context.getSource().sendFailure(Lang.text("ifybi.cmd.notown", name));
		}

		return town;
	}

	private static int report(CommandContext<CommandSourceStack> context, Outcome outcome) {
		if (outcome.ok()) {
			context.getSource().sendSuccess(outcome::message, true);
			return 1;
		}

		context.getSource().sendFailure(outcome.message());
		return 0;
	}
}
