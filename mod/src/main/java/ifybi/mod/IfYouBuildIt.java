package ifybi.mod;

import ifybi.mod.puppet.Puppets;
import ifybi.rules.Version;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The mod's only entrypoint.
 *
 * <p>ADR-0002: If You Build It is server-side only, so this implements
 * {@link DedicatedServerModInitializer} rather than {@code ModInitializer}.
 * Nothing here may touch a client class; the build enforces that with Loom's
 * {@code serverOnlyMinecraftJar()}.
 *
 * <p>ADR-0005: this half of the mod is the reader. Game rules live in
 * {@code ifybi.rules}, which has no Minecraft on its classpath and is not
 * allowed to import anything from this package.
 *
 * <p>Four registrations, and no more. The M0 spikes that used to hang here —
 * the chunk-read and saved-data commands and the puppet spike command — were
 * deleted with M1a's integration; what they proved is in docs/m0/results.md and
 * what survived of their code is in {@code ifybi.mod.reader}.
 */
public final class IfYouBuildIt implements DedicatedServerModInitializer {
	public static final String MOD_ID = "ifybi";
	private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitializeServer() {
		// M1a, the world half: the reader, saved data, the Charter, Plot signs,
		// protection, and the dawn loop. One call; everything it needs is
		// registered from ifybi.mod.world.WorldModule.
		ifybi.mod.world.WorldModule.register();
		// Puppets: the binding the M0 spike proved (docs/m0/puppet-control.md),
		// now driven by the dawn loop rather than its own scheduler.
		Puppets.register();
		// Prototype: the villagers on a stamped ballfield
		// (docs/specs/ballfield-tourism.md, Phase 1b).
		ifybi.mod.visitor.Visitors.register();
		// M1a: the screens, the surfaces, /town and /ifybi, and the world
		// integration behind them (docs/mechanics/11-interface.md,
		// docs/m1/integration-notes.md).
		ifybi.mod.ui.Ui.register();

		ServerLifecycleEvents.SERVER_STARTED.register(server -> LOGGER.info(
				"If You Build It is running: rules {} on {}",
				Version.version(),
				server.getServerVersion()));
	}
}
