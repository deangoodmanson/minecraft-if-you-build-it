package ifybi.mod.world;

import ifybi.mod.state.ModConfig;
import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * "If the Founder has not been online for 30 real days, the longest-standing
 * Owner becomes Founder and every member is notified. A town never freezes
 * because one person left the server."
 * (docs/mechanics/02-towns-and-plots.md, "Members").
 *
 * <p>Real days, not Town days, which is the one place in the mod where wall
 * time decides anything: the rule exists to unstick a town whose Founder has
 * left the server, and a town with nobody online has no Town days to count
 * (docs/mechanics/12-economy.md, "Exploits").
 * {@code founderLastSeen} is stamped whenever the Founder is on the server, and
 * read here, once a dawn.
 *
 * <p>A town with no Owner has nobody to succeed to, so it waits. That is
 * deliberate: promoting a Member would hand the town to whoever the Founder let
 * build a shed.
 */
public final class Succession {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/world");

	private static final long MILLIS_PER_DAY = 86_400_000L;

	private Succession() {
	}

	public static void register() {
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
				touch(handler.getPlayer().getUUID()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
				touch(handler.getPlayer().getUUID()));
	}

	/** The Founder is here: the clock goes back to zero. */
	public static void touch(UUID player) {
		for (TownState town : Towns.all()) {
			if (town.isFounder(player)) {
				town.founderLastSeen = System.currentTimeMillis();
				Towns.markDirty(town);
			}
		}
	}

	/**
	 * Called once a dawn, on the server thread, before the dawn runs.
	 *
	 * @return true when the role moved
	 */
	public static boolean check(MinecraftServer server, TownState town) {
		if (town.founder == null || town.owners.isEmpty()) {
			return false;
		}
		if (server.getPlayerList().getPlayer(town.founder) != null) {
			town.founderLastSeen = System.currentTimeMillis();
			Towns.markDirty(town);
			return false;
		}
		long days = ModConfig.get().i("towns.successionDays");
		if (town.founderLastSeen <= 0
				|| System.currentTimeMillis() - town.founderLastSeen < days * MILLIS_PER_DAY) {
			return false;
		}

		// "The longest-standing Owner": the list is appended to as Owners are
		// made, so the first entry is the oldest.
		UUID heir = town.owners.get(0);
		UUID was = town.founder;
		town.owners.remove(heir);
		town.founder = heir;
		town.founderLastSeen = System.currentTimeMillis();
		if (!town.owners.contains(was)) {
			town.owners.add(was);
		}
		Towns.reindex(town);
		Towns.markDirty(town);

		LOG.info("{}: the Founder had been away {} days; the role passed to {}",
				town.town.name(), days, heir);
		announce(server, town, heir);
		return true;
	}

	private static void announce(MinecraftServer server, TownState town, UUID heir) {
		String name = server.getProfileCache().get(heir).map(p -> p.getName())
				.orElse(heir.toString());
		Component line = ifybi.mod.ui.Lang.text("ifybi.succession.notice", name,
				town.town.name());
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (town.isMember(player.getUUID())) {
				player.sendSystemMessage(line);
			}
		}
	}
}
