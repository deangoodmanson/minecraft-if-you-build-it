package ifybi.mod.world;

import ifybi.mod.state.Incident;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;
import ifybi.mod.visitor.Visitors;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Safety incidents of docs/mechanics/07-basic-needs.md that arrive as
 * <em>events</em>: an explosion inside the Claim, and a hostile mob within 8
 * blocks of a Puppet. A Puppet killed by a hostile mob is the third, and it is
 * noted where the kill already is, in
 * {@link ifybi.mod.puppet.PuppetService}.
 *
 * <p><b>The explosion hook.</b> There is no explosion event in the Fabric API at
 * 0.136.1 and ADR-0002 says to use a mixin only where the API is not enough — so
 * an explosion is noticed by the damage it does: {@code ALLOW_DAMAGE} with a
 * source in {@code minecraft:is_explosion}, inside a Claim. That catches every
 * explosion that hurt something a town cares about and misses one that went off
 * in an empty field, which cost the town nothing but blocks. If the Fabric API
 * ever ships an explosion event this becomes one line; see
 * docs/m1b/world-notes.md.
 */
public final class Incidents {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/world");

	private Incidents() {
	}

	public static void register() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			// A Visitor's misfortune is not the Town's (docs/specs/ballfield-tourism.md).
			if (source.is(DamageTypeTags.IS_EXPLOSION) && !Visitors.isVisitor(entity)) {
				note(entity, Incident.EXPLOSION);
			}
			return true;
		});
	}

	/** Note an incident against whichever Town's Claim the position is in. */
	public static void note(Entity entity, String kind) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return;
		}
		TownState town = Towns.at(level, entity.blockPosition());
		if (town == null || town.town == null) {
			return;
		}
		note(town, kind);
	}

	public static void note(TownState town, String kind) {
		Safety.note(ModConfig.get(), town, kind, town.town.lastDawn());
		Towns.markDirty(town);
		LOG.debug("{}: Safety incident '{}'", town.town.name(), kind);
	}
}
