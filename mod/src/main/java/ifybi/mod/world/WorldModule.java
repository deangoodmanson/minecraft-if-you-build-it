package ifybi.mod.world;

import ifybi.mod.dawn.DawnLoop;
import ifybi.mod.puppet.PuppetService;
import ifybi.mod.reader.BlockCatalog;
import ifybi.mod.reader.Workers;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;
import ifybi.rules.domain.Tier;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Everything the world half of M1a registers, in one call the entrypoint makes
 * once.
 *
 * <p>Kept to a single class on purpose: the mod entrypoint is shared with the
 * screens and the commands, and touching it should be one line.
 */
public final class WorldModule {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/world");

	private WorldModule() {
	}

	public static void register() {
		CharterRecipe.register();
		Towns.register();
		Workers.register();
		Protection.register();
		ClaimEntryEvents.register();
		BorderScan.register();
		Succession.register();
		PuppetService.register();
		Incidents.register();
		ifybi.mod.state.SwapApplier.register();
		DawnLoop.register();
		ifybi.mod.dawn.SafetyClock.register();
		Reviewer.register();
		ifybi.mod.integration.DevServer.register();

		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			ModConfig.get();
			BlockCatalog.get();
			ClaimMods.anyPresent();
			LOG.info("world reader ready: {} block states catalogued, land protection {}",
					BlockCatalog.get().size(),
					Protection.landLocked(server.overworld()) ? "on" : "off");
		});

		// Right click in hand: the survey (docs/mechanics/02, "Founding").
		UseItemCallback.EVENT.register(WorldModule::onUseItem);
		// Right click on a block: place a Charter, or ask for an inspection.
		UseBlockCallback.EVENT.register(WorldModule::onUseBlock);
	}

	private static InteractionResult onUseItem(net.minecraft.world.entity.player.Player player,
			net.minecraft.world.level.Level world, InteractionHand hand) {
		if (!(world instanceof ServerLevel level) || !(player instanceof ServerPlayer sp)) {
			return InteractionResult.PASS;
		}
		ItemStack stack = player.getItemInHand(hand);
		if (!Charter.isCharter(stack)) {
			return InteractionResult.PASS;
		}
		BlockPos where = sp.blockPosition();
		sp.sendSystemMessage(Component.literal("Surveying..."));
		String emblem = Charter.emblem(stack).orElse(null);
		Founding.survey(level, where, Tier.HAMLET, emblem, border ->
				sp.sendSystemMessage(Component.literal(Founding.surveyLine(border))));
		return InteractionResult.SUCCESS;
	}

	private static InteractionResult onUseBlock(net.minecraft.world.entity.player.Player player,
			net.minecraft.world.level.Level world, InteractionHand hand,
			net.minecraft.world.phys.BlockHitResult hit) {
		if (!(world instanceof ServerLevel level) || !(player instanceof ServerPlayer sp)) {
			return InteractionResult.PASS;
		}
		BlockState clicked = level.getBlockState(hit.getBlockPos());
		if (clicked.is(BlockTags.ALL_SIGNS)
				&& PlotSigns.requestInspection(level, hit.getBlockPos(), sp)) {
			return InteractionResult.SUCCESS;
		}
		ItemStack stack = player.getItemInHand(hand);
		if (!Charter.isCharter(stack)) {
			return InteractionResult.PASS;
		}
		// The Charter is placed where the block item would go, and that block
		// becomes the Town Hall.
		BlockPos hall = hit.getBlockPos().relative(hit.getDirection());
		place(level, sp, hand, hall);
		return InteractionResult.SUCCESS;
	}

	/**
	 * The two-step placement. The survey runs on the worker, so the click is
	 * taken now and either the Town Hall appears a tick later or the player is
	 * told, in one line, exactly why it did not.
	 */
	public static void place(ServerLevel level, ServerPlayer player, InteractionHand hand,
			BlockPos hall) {
		ItemStack stack = player.getItemInHand(hand);
		String name = Charter.townName(stack).orElse("");
		String emblem = Charter.emblem(stack).orElse("minecraft:white_banner");
		if (!level.getBlockState(hall).canBeReplaced()) {
			player.sendSystemMessage(Component.literal("There is no room for the Town Hall here"));
			return;
		}
		Founding.survey(level, hall, Tier.HAMLET, emblem, border -> {
			String refusal = Founding.refusal(level, player.getUUID(), hall, border);
			if (refusal != null) {
				player.sendSystemMessage(Component.literal(refusal));
				return;
			}
			if (!level.getBlockState(hall).canBeReplaced()) {
				player.sendSystemMessage(Component.literal("Something was built there"));
				return;
			}
			level.setBlockAndUpdate(hall, Blocks.LECTERN.defaultBlockState()
					.setValue(LecternBlock.FACING, player.getDirection().getOpposite()));

			TownState existing = Towns.at(level, hall);
			if (existing != null && Founding.inGrace(existing, player.getUUID(), hall)) {
				Founding.rePlace(existing, hall);
			} else {
				TownState town = Founding.create(level, player.getUUID(), hall, name, emblem,
						border);
				player.sendSystemMessage(Component.literal(town.town.name()
						+ " is founded: " + border.area() + " columns, Hamlet."));
			}
			if (!player.isCreative()) {
				player.getItemInHand(hand).shrink(1);
			}
		});
	}

	/** A Charter for a command or a GameTest. */
	public static ItemStack charter(String townName) {
		return Charter.of(townName, "minecraft:white_banner");
	}
}
