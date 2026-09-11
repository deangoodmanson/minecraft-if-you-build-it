package ifybi.mod.world;

import ifybi.mod.state.TownState;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.AbstractBannerBlock;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatterns;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.DyeColor;

/**
 * "The Charter banner at the Town Hall gains a stripe" on a passed promotion
 * (docs/mechanics/09-charter-tiers.md, "The process"). Best-effort: the emblem
 * banner the Charter recipe made ({@link Charter}) is looked for at the Town
 * Hall or beside it, and a {@code stripe_bottom} layer is appended in its own
 * colour. See {@code ifybi.mod.world.Promotion#addBannerStripe}, which wraps
 * every call to this class so a banner nobody can find, or an API this class
 * guessed wrong, never blocks the promotion itself.
 */
final class BannerStripe {

	private BannerStripe() {
	}

	static void add(ServerLevel level, TownState state) {
		BlockPos hall = state.hall;
		List<BlockPos> candidates = new ArrayList<>();
		candidates.add(hall);
		candidates.add(hall.above());
		for (Direction d : Direction.Plane.HORIZONTAL) {
			candidates.add(hall.relative(d));
		}
		for (BlockPos pos : candidates) {
			BlockState blockState = level.getBlockState(pos);
			if (!(blockState.getBlock() instanceof AbstractBannerBlock banner)) {
				continue;
			}
			if (!(level.getBlockEntity(pos) instanceof BannerBlockEntity entity)) {
				continue;
			}
			DyeColor colour = banner.getColor();
			Holder<BannerPattern> stripe =
					level.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN)
							.getOrThrow(BannerPatterns.STRIPE_BOTTOM);
			List<BannerPatternLayers.Layer> layers = new ArrayList<>(entity.getPatterns().layers());
			layers.add(new BannerPatternLayers.Layer(stripe, colour));
			DataComponentMap patch = DataComponentMap.builder()
					.set(DataComponents.BANNER_PATTERNS, new BannerPatternLayers(layers))
					.build();
			entity.applyComponents(patch, DataComponentPatch.EMPTY);
			entity.setChanged();
			level.sendBlockUpdated(pos, blockState, blockState, 3);
			return;
		}
	}
}
