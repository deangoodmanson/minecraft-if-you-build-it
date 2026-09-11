package ifybi.mod.world;

import ifybi.mod.dawn.EffectApplier;
import ifybi.mod.state.TownState;
import ifybi.rules.Config;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;

/**
 * The Treasury chest as the source of truth for the town's currency
 * (docs/mechanics/13-mines.md, "Payroll"; docs/mechanics/12-economy.md). The
 * ledger's {@code treasuryUnits} is a count the rules keep; this reads the
 * real count off the live chest on the server thread before each dawn, so
 * currency a player dropped in pays wages and currency taken out does not.
 */
public final class Treasury {

	private Treasury() {
	}

	/** Server thread: set the ledger's Treasury count to what the chest holds now. */
	public static void sync(ServerLevel level, TownState state, Config cfg) {
		Container chest = state.treasury == null ? null : Containers.at(level, state.treasury);
		if (chest == null) {
			return;
		}
		long live = Containers.count(chest, EffectApplier.currencyItem(cfg));
		if (live != state.town.ledger().treasuryUnits()) {
			state.town = state.town.withLedger(state.town.ledger().withTreasury(live));
		}
	}
}
