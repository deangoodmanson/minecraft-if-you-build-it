package ifybi.mod.ui;

import ifybi.mod.command.IfybiCommand;
import ifybi.mod.command.TownCommand;
import ifybi.mod.integration.WorldTownAccess;
import ifybi.rules.domain.Town;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Wires the screens and surfaces into the server: the two command trees, the
 * in-world interactions that open a screen, the Claim-entry titles, the
 * sidebar's refresh, the Need alerts and the Notice Board's sign, and the boss
 * bar's tick.
 *
 * <p>One call from the mod entrypoint, {@code Ui.register()}, and nothing here
 * knows anything about the world half beyond {@link TownAccess}.
 */
public final class Ui {

	private static final Logger LOGGER = LoggerFactory.getLogger("ifybi/ui");

	private static int ticks;

	private Ui() {
	}

	public static void register() {
		// The world integration behind every screen. Installed here, once, and
		// before any command can run: TownAccess.get() throws until it is, and a
		// screen drawn against no world is a screen that lies.
		TownAccess.install(new WorldTownAccess());

		CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
			TownCommand.register(dispatcher);
			IfybiCommand.register(dispatcher);
		});

		// [11], Screens: "Every screen is reachable two ways: a command, and an
		// in-world interaction." Bedrock players on touch controls should rarely
		// need to type.
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide() || hand != InteractionHand.MAIN_HAND
					|| !(player instanceof ServerPlayer serverPlayer)) {
				return InteractionResult.PASS;
			}

			return interact(serverPlayer, serverPlayer.level(), hit.getBlockPos());
		});

		ServerTickEvents.END_SERVER_TICK.register(Ui::tick);

		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			Sidebar.forget(handler.getPlayer().getUUID());
			ClaimTitles.forget(handler.getPlayer().getUUID());
			NeedAlerts.forget(handler.getPlayer().getUUID());
			ReviewAlerts.forget(handler.getPlayer().getUUID());
			Surfaces.forgetReviewer(handler.getPlayer().getUUID());
		});

		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			ClaimTitles.register(TownAccess.get());
			LOGGER.info("screens ready: {} strings, over {}",
					Lang.size(), TownAccess.get().getClass().getSimpleName());
		});

		ServerLifecycleEvents.SERVER_STOPPING.register(server -> Surfaces.clear());
	}

	/** A sign opens its Plot; the Town Hall opens the Town screen ([11]). */
	private static InteractionResult interact(ServerPlayer player, ServerLevel level,
			net.minecraft.core.BlockPos pos) {
		TownAccess access = TownAccess.get();

		if (access.isTownHall(level, pos)) {
			return access.townAt(level, pos)
					.<InteractionResult>map(town -> {
						Dialogs.open(player, Screens.town(player, town, access));
						return InteractionResult.SUCCESS;
					})
					.orElse(InteractionResult.PASS);
		}

		if (!(level.getBlockEntity(pos) instanceof SignBlockEntity)) {
			return InteractionResult.PASS;
		}

		Optional<Town> town = access.townOf(player);

		if (town.isEmpty()) {
			return InteractionResult.PASS;
		}

		return access.plotAtSign(level, pos)
				.<InteractionResult>map(ref -> {
					// [11], Screens: a [Mine] sign opens the Mine screen, its own
					// shape; every other Plot sign opens the generic Plot screen.
					Dialogs.open(player, ref.plot().kind() == ifybi.rules.domain.PlotKind.MINE
							? Screens.mine(player, town.get(), ref, access)
							: Screens.plot(player, town.get(), ref, access));
					return InteractionResult.SUCCESS;
				})
				.orElse(InteractionResult.PASS);
	}

	private static void tick(net.minecraft.server.MinecraftServer server) {
		Surfaces.tick(server);

		if (++ticks % Sidebar.REFRESH_TICKS != 0) {
			return;
		}

		TownAccess access = TownAccess.get();
		boolean signs = ticks % NoticeSign.REFRESH_TICKS == 0;
		Set<UUID> seen = signs ? new HashSet<>() : null;

		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Town town = access.townAt(player.level(), player.blockPosition()).orElse(null);
			Sidebar.refresh(player, town, access);
			// [11], Surfaces: a Need crossing into yellow or red is an action-bar
			// line, once, on the crossing.
			NeedAlerts.refresh(player, town, access);
			// [11], Surfaces: "The Reviewer left a Review" and "Promoted to
			// Village" on the crossing, and the boss bar counting down to the
			// next Visit while one is scheduled.
			ReviewAlerts.refresh(player, town, access);
			Surfaces.reviewerCountdown(player,
					town == null ? null : access.nextVisitDay(town),
					town == null ? 0 : access.today(town));

			// The Notice Board is written for the towns somebody is standing in:
			// a sign nobody can see does not need updating, and a town with no
			// player in it is not running dawns anyway ([12], "Exploits").
			if (signs && town != null && seen.add(town.id())) {
				NoticeSign.refresh(town, access);
			}
		}
	}
}
