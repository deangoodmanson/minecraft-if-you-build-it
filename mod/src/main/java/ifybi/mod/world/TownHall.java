package ifybi.mod.world;

import ifybi.mod.puppet.PuppetService;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Breaking the Charter block, and the seven days that follow
 * (docs/mechanics/02-towns-and-plots.md, "Founding").
 *
 * <p>"Only the Founder can break the Town Hall. Breaking it dissolves the town
 * after a seven-day grace period during which it can be re-placed within the
 * old claim. Residents leave on dissolution." The refusal for everyone else is
 * in {@link Protection}, because it is the same rule as the marked chests: the
 * mod protects what it created, whatever the land setting says.
 */
public final class TownHall {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/world");

	private TownHall() {
	}

	/** The Founder broke it: the grace clock starts, the Town stands meanwhile. */
	public static void onHallBroken(ServerLevel level, Player player, BlockPos pos) {
		TownState town = Towns.hallAt(level, pos);
		if (town == null) {
			return;
		}
		int grace = beginGrace(town);
		LOG.info("{}: the Town Hall was broken; the town dissolves on day {}", town.town.name(),
				town.dissolveOn);
		if (player instanceof ServerPlayer sp) {
			sp.sendSystemMessage(Component.literal(town.town.name() + " dissolves in " + grace
					+ " days. Put the Charter back inside the claim to keep it."));
		}
	}

	/**
	 * Start the seven-day grace without breaking anything, which is what the
	 * Founder's Dissolve button does (docs/mechanics/02, "Founding"; [11],
	 * Screens, Confirm). The Town Hall block is left standing: re-placing the
	 * Charter is the documented way back, and the block that is already there is
	 * the one to re-place.
	 *
	 * @return the grace in days
	 */
	public static int beginGrace(TownState town) {
		int grace = ModConfig.get().i("towns.dissolveGraceDays");
		town.dissolveOn = town.town.lastDawn() + grace;
		Towns.markDirty(town);
		return grace;
	}

	/** Called at dawn: has the grace run out? */
	public static boolean dissolveDue(TownState town, int today) {
		return town.dissolveOn != null && today >= town.dissolveOn;
	}

	/** The Residents leave, the Puppets go, and the record is deleted. */
	public static void dissolve(ServerLevel level, TownState town) {
		LOG.info("{} dissolved: {} resident(s) left", town.town.name(),
				town.town.residentCount());
		PuppetService.removeAll(level, town);
		Towns.remove(town.id);
	}
}
