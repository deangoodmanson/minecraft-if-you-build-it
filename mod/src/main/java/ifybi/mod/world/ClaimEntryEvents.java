package ifybi.mod.world;

import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerPlayer;

/**
 * "You are entering Wickford."
 *
 * <p>The hook the screens hang a title on (docs/mechanics/11-interface.md).
 * This half only decides <em>when</em>: a player's block column crossed into a
 * Claim it was not in, and this Claim has not announced itself to this player
 * in the last ten seconds, so walking back and forth over a Border does not
 * flash a title on every step. What the player sees is the UI agent's.
 */
public final class ClaimEntryEvents {

	/** Ten seconds, in ticks. */
	public static final int REPEAT_GUARD_TICKS = 200;

	@FunctionalInterface
	public interface Entered {
		void onEnter(ServerPlayer player, TownState town);
	}

	@FunctionalInterface
	public interface Left {
		void onLeave(ServerPlayer player, TownState town);
	}

	/** Fired on the server thread when a player's column crosses into a Claim. */
	public static final Event<Entered> ENTERED = EventFactory.createArrayBacked(Entered.class,
			listeners -> (player, town) -> {
				for (Entered listener : listeners) {
					listener.onEnter(player, town);
				}
			});

	/** The same for leaving one; no repeat guard, since leaving happens once. */
	public static final Event<Left> LEFT = EventFactory.createArrayBacked(Left.class,
			listeners -> (player, town) -> {
				for (Left listener : listeners) {
					listener.onLeave(player, town);
				}
			});

	/** Which Claim each player was in at the last check. */
	private static final Map<UUID, UUID> IN = new HashMap<>();
	/**
	 * The last Claim each player <em>was</em> in, kept after they walk out of
	 * it. What "the town you mean" falls back to for a member of several towns
	 * standing in none ({@code TownAccess.townOf}); session memory, because it
	 * is a convenience and not a fact about the Town.
	 */
	private static final Map<UUID, UUID> LAST = new HashMap<>();
	/** Player and Town to the tick that pair was last announced. */
	private static final Map<String, Long> ANNOUNCED = new HashMap<>();

	private ClaimEntryEvents() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			long tick = server.getTickCount();
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				TownState now = Towns.at(player.level() instanceof net.minecraft.server.level.ServerLevel level
						? level : server.overworld(), player.blockPosition());
				UUID was = IN.get(player.getUUID());
				UUID id = now == null ? null : now.id;
				if (java.util.Objects.equals(was, id)) {
					continue;
				}
				IN.put(player.getUUID(), id);
				if (id != null) {
					LAST.put(player.getUUID(), id);
				}
				if (was != null) {
					TownState left = Towns.get(was);
					if (left != null) {
						LEFT.invoker().onLeave(player, left);
					}
				}
				if (now == null) {
					continue;
				}
				String key = player.getUUID() + "/" + id;
				Long last = ANNOUNCED.get(key);
				if (last != null && tick - last < REPEAT_GUARD_TICKS) {
					continue;
				}
				ANNOUNCED.put(key, tick);
				ENTERED.invoker().onEnter(player, now);
			}
		});
	}

	/** The Claim a player is standing in, as the tracker last saw it. */
	public static TownState standingIn(ServerPlayer player) {
		UUID id = IN.get(player.getUUID());
		return id == null ? null : Towns.get(id);
	}

	/**
	 * The last Claim this player stood in since the server started, whether or
	 * not they are still in it, or null. Empty after a restart, which is why it
	 * is only the <em>second</em> thing {@code townOf} asks.
	 */
	public static TownState lastStoodIn(ServerPlayer player) {
		UUID id = LAST.get(player.getUUID());
		return id == null ? null : Towns.get(id);
	}
}
