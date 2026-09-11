package ifybi.mod.integration;

import ifybi.mod.state.ModConfig;
import ifybi.mod.ui.Lang;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Conveniences for the development server only ({@code ./gradlew :mod:runServer}):
 * every joining player is made an operator so the debug commands work without
 * editing ops.json, and is told what to type. Both are gated on Fabric's
 * development-environment flag and on {@code debug.enabled}, so a shipped jar
 * never does either.
 */
public final class DevServer {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/dev");

	private DevServer() {
	}

	public static void register() {
		if (!FabricLoader.getInstance().isDevelopmentEnvironment()) {
			return;
		}
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			if (!ModConfig.get().bool("debug.enabled", false)) {
				return;
			}
			var profile = handler.player.getGameProfile();
			if (!server.getPlayerList().isOp(profile)) {
				server.getPlayerList().op(profile);
				LOG.info("dev server: made {} an operator", profile.getName());
			}
			handler.player.sendSystemMessage(Lang.text("ifybi.dev.welcome"));
		});
	}
}
