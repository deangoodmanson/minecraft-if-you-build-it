package ifybi.mod.world;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BannerPatternLayers;

/**
 * A town's emblem, spelled as one string: the banner item's registry key
 * alone for a plain banner, or that key, a pipe, and every pattern layer's
 * own id and colour for a banner a loom decorated
 * (docs/mechanics/02-towns-and-plots.md, "Flags") — two banners key the same
 * exactly when a player could not tell them apart.
 *
 * <p>Held as a plain string everywhere the mod remembers a town's emblem
 * ({@code TownState.emblem}, the Charter's own {@code custom_data}), so it
 * survives a codec round trip without carrying a live {@link RegistryAccess}
 * along, and matches {@link ifybi.rules.world.Banner#emblem()} exactly: the
 * reader ({@code SnapshotReader.collectBanners}) spells a banner standing in
 * the world with this same key, so a flag's emblem and the town's own
 * {@code TownState.emblem} compare as plain strings.
 */
public final class Emblem {

	private Emblem() {
	}

	/**
	 * The key for a banner item, patterns and all, as it sits in a player's
	 * hand or the Charter recipe's own grid ({@link CharterRecipe}).
	 */
	public static String key(ItemStack bannerItem) {
		ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(bannerItem.getItem());
		BannerPatternLayers patterns =
				bannerItem.getOrDefault(DataComponents.BANNER_PATTERNS, BannerPatternLayers.EMPTY);
		return key(itemId, patterns);
	}

	/**
	 * The key for a banner standing or hanging in the world: its base colour
	 * as an item id, and every pattern layer a loom added.
	 */
	public static String key(BannerBlockEntity be) {
		Item baseItem = BannerBlock.byColor(be.getBaseColor()).asItem();
		return key(BuiltInRegistries.ITEM.getKey(baseItem), be.getPatterns());
	}

	private static String key(ResourceLocation itemId, BannerPatternLayers patterns) {
		List<BannerPatternLayers.Layer> layers = patterns.layers();
		if (layers.isEmpty()) {
			return itemId.toString();
		}
		StringBuilder text = new StringBuilder(itemId.toString()).append('|');
		for (int i = 0; i < layers.size(); i++) {
			if (i > 0) {
				text.append(',');
			}
			BannerPatternLayers.Layer layer = layers.get(i);
			// A pattern outside any registered key (should not happen for a
			// vanilla or data-pack pattern) still keys as something, rather
			// than throwing the whole emblem away.
			String patternId = layer.pattern().unwrapKey()
					.map(key -> key.location().toString())
					.orElse("unknown");
			text.append(patternId).append(':').append(layer.color().getSerializedName());
		}
		return text.toString();
	}

	/**
	 * The banner a key describes, freshly stacked: what {@code /town banner}
	 * hands a player (docs/mechanics/02, "Flags"). A key this class did not
	 * itself write — a save from before a data pack removed a pattern — builds
	 * as far as it can and drops the layer it cannot find, rather than
	 * refusing the whole banner.
	 */
	public static ItemStack stack(String key, RegistryAccess registries) {
		if (key == null || key.isBlank()) {
			return new ItemStack(Items.WHITE_BANNER);
		}
		int bar = key.indexOf('|');
		String itemId = bar < 0 ? key : key.substring(0, bar);
		Item item = BuiltInRegistries.ITEM.getValue(ResourceLocation.parse(itemId));
		ItemStack stack = new ItemStack(item);
		String layerText = bar < 0 ? "" : key.substring(bar + 1);
		if (layerText.isBlank()) {
			return stack;
		}
		var patternRegistry = registries.lookupOrThrow(Registries.BANNER_PATTERN);
		List<BannerPatternLayers.Layer> layers = new ArrayList<>();
		for (String entry : layerText.split(",")) {
			int colon = entry.lastIndexOf(':');
			if (colon < 0) {
				continue;
			}
			DyeColor color = DyeColor.byName(entry.substring(colon + 1), DyeColor.WHITE);
			patternRegistry.get(ResourceLocation.parse(entry.substring(0, colon)))
					.ifPresent(holder -> layers.add(new BannerPatternLayers.Layer(holder, color)));
		}
		if (!layers.isEmpty()) {
			stack.set(DataComponents.BANNER_PATTERNS, new BannerPatternLayers(layers));
		}
		return stack;
	}
}
