package ifybi.mod.world;

import ifybi.mod.puppet.PuppetService;
import ifybi.mod.puppet.Puppets;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;
import ifybi.mod.visitor.Visitors;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.state.BlockState;

/**
 * ADR-0006, in code: <b>we protect what we create; the server protects the
 * land</b>.
 *
 * <p>Two rules, and the difference between them is the whole decision.
 *
 * <ol>
 * <li><b>Mod-owned objects are always protected</b>, whatever else is
 *     installed and whatever {@code protection.land} says: Plot signs, the
 *     marked chests, Puppets, and the Charter block. These are the things the
 *     mechanics depend on; a griefer who empties a Treasury does not make a
 *     Safety incident, they delete a town's savings.</li>
 * <li><b>Land protection is a minimal built-in</b>, on by default, off with
 *     {@code protection.land = false}, and it steps aside on its own when a
 *     claim mod is installed. Non-members cannot place or break inside a Claim;
 *     they can walk and open doors. No flags, no trust levels.</li>
 * </ol>
 *
 * <p>Explosions, fire, fluids and mob griefing are deliberately <em>not</em>
 * touched: a creeper hole inside a Claim is a Safety problem the player fixes,
 * which is a mechanic and not a bug.
 */
public final class Protection {

	private Protection() {
	}

	public static void register() {
		PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, entity) -> {
			if (!(world instanceof ServerLevel level)) {
				return true;
			}
			String refusal = mayBreak(level, player, pos, state);
			if (refusal == null) {
				return true;
			}
			tell(player, refusal);
			return false;
		});

		PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, entity) -> {
			if (!(world instanceof ServerLevel level)) {
				return;
			}
			if (state.is(BlockTags.ALL_SIGNS)) {
				PlotSigns.onSignBroken(level, pos);
			}
			TownHall.onHallBroken(level, player, pos);
		});

		// Placing inside a Claim, and opening a marked chest.
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (!(world instanceof ServerLevel level)) {
				return InteractionResult.PASS;
			}
			BlockPos clicked = hit.getBlockPos();
			TownState town = Towns.at(level, clicked);
			if (town == null || town.isMember(player.getUUID())) {
				return InteractionResult.PASS;
			}
			if (isMarkedContainer(level, town, clicked)) {
				tell(player, "That chest belongs to " + town.town.name());
				return InteractionResult.FAIL;
			}
			if (landLocked(level) && player.getItemInHand(hand).getItem() instanceof BlockItem) {
				tell(player, "You cannot build in " + town.town.name());
				return InteractionResult.FAIL;
			}
			return InteractionResult.PASS;
		});

		// Puppets and Visitors take no damage from players who are not members.
		AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) ->
				safeFrom(player, entity) ? InteractionResult.FAIL : InteractionResult.PASS);

		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (!(source.getEntity() instanceof Player player)) {
				return true;
			}
			return !safeFrom(player, entity);
		});
	}

	/**
	 * Why this player may not break this block, or null.
	 *
	 * <p>Order matters: the mod's own objects are refused first, so turning
	 * {@code protection.land} off makes a town raidable without making its
	 * Treasury, its Plot signs, or its Charter breakable.
	 */
	public static String mayBreak(ServerLevel level, Player player, BlockPos pos,
			BlockState state) {
		TownState hall = Towns.hallAt(level, pos);
		if (hall != null) {
			return hall.isFounder(player.getUUID()) ? null
					: "Only " + hall.town.name() + "'s Founder can break the Town Hall";
		}
		TownState town = Towns.at(level, pos);
		if (town == null) {
			return null;
		}
		boolean member = town.isMember(player.getUUID());
		if (!member && (state.is(BlockTags.ALL_SIGNS) && PlotSigns.isModSign(level, pos))) {
			return "That sign belongs to " + town.town.name();
		}
		if (!member && isMarkedContainer(level, town, pos)) {
			return "That chest belongs to " + town.town.name();
		}
		if (!member && landLocked(level)) {
			return "You cannot break blocks in " + town.town.name();
		}
		return null;
	}

	/** The minimal built-in of ADR-0006, and the two ways it turns itself off. */
	public static boolean landLocked(ServerLevel level) {
		return ModConfig.get().bool("protection.land", true) && !ClaimMods.anyPresent();
	}

	private static boolean isMarkedContainer(ServerLevel level, TownState town, BlockPos pos) {
		return pos.equals(town.treasury) || pos.equals(town.granary);
	}

	/**
	 * A Puppet takes no damage from a player who is not a member of its Town.
	 * Members can still kill one, which is what {@code /town evict} is for, and
	 * hostile mobs can always kill one, which is a Safety mechanic. A Visitor
	 * follows the same rule for the Town it is standing in.
	 */
	private static boolean safeFrom(Player player, Entity entity) {
		if (!Puppets.isPuppet(entity) && !Visitors.isVisitor(entity)) {
			return false;
		}
		TownState owner = PuppetService.ownerOf(entity);
		if (owner == null && player.level() instanceof ServerLevel level) {
			owner = Towns.at(level, entity.blockPosition());
		}
		return owner == null || !owner.isMember(player.getUUID());
	}

	private static void tell(Player player, String message) {
		if (player instanceof ServerPlayer sp) {
			sp.sendSystemMessage(Component.literal(message));
		}
	}
}
