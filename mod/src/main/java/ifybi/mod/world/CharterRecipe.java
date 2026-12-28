package ifybi.mod.world;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

/**
 * The Charter recipe of docs/mechanics/02-towns-and-plots.md: a lectern, a
 * written book whose title is the town's name, and a banner, which becomes the
 * town's emblem.
 *
 * <p>The town name comes out of the book at craft time, so the recipe cannot be
 * a shapeless JSON: it is a {@code CustomRecipe}, the same shape vanilla uses
 * for map cloning and firework crafting, declared by one line of data pack in
 * {@code data/ifybi/recipe/charter.json}. Since 1.21.2 the server sends the
 * recipe book <em>displays</em> rather than the recipes themselves, and a
 * special recipe has no display, so a vanilla client never hears about the
 * serializer and ADR-0002 holds.
 */
public final class CharterRecipe extends CustomRecipe {

	public static final ResourceLocation ID =
			ResourceLocation.fromNamespaceAndPath("ifybi", "charter");

	public static RecipeSerializer<CharterRecipe> serializer;

	public CharterRecipe(CraftingBookCategory category) {
		super(category);
	}

	/** Called once from the entrypoint, before the data packs load. */
	public static void register() {
		serializer = Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, ID,
				new CustomRecipe.Serializer<>(CharterRecipe::new));
	}

	@Override
	public boolean matches(CraftingInput input, Level level) {
		return parts(input) != null;
	}

	@Override
	public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
		Parts parts = parts(input);
		if (parts == null) {
			return ItemStack.EMPTY;
		}
		return Charter.of(parts.name(), parts.emblem());
	}

	@Override
	public RecipeSerializer<CharterRecipe> getSerializer() {
		return serializer;
	}

	private record Parts(String name, String emblem) {
	}

	/**
	 * Exactly one lectern, one titled written book, one banner, and nothing
	 * else. A blank or over-long title is not a town name
	 * (docs/02-domain-model.md: 3 to 24 characters), so the recipe simply does
	 * not match and the player sees no result rather than a bad Charter.
	 */
	private static Parts parts(CraftingInput input) {
		int lecterns = 0;
		String name = null;
		String emblem = null;
		int books = 0;
		int banners = 0;
		for (ItemStack stack : input.items()) {
			if (stack.isEmpty()) {
				continue;
			}
			if (stack.is(Items.LECTERN) && !Charter.isCharter(stack)) {
				lecterns++;
			} else if (stack.is(Items.WRITTEN_BOOK)) {
				books++;
				WrittenBookContent content = stack.get(DataComponents.WRITTEN_BOOK_CONTENT);
				name = content == null ? null : content.title().get(false);
			} else if (stack.is(ItemTags.BANNERS)) {
				banners++;
				// The full emblem key, patterns and all (02, "Flags"): a banner a
				// loom already decorated becomes a Charter whose flags must match
				// on every layer, not just its base colour.
				emblem = Emblem.key(stack);
			} else {
				return null;
			}
		}
		if (lecterns != 1 || books != 1 || banners != 1 || emblem == null
				|| !Charter.validName(name)) {
			return null;
		}
		return new Parts(name.strip(), emblem);
	}
}
