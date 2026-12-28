package ifybi.mod.world;

import java.util.Optional;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

/**
 * The Charter: a lectern that carries a town's name and its emblem
 * (docs/mechanics/02-towns-and-plots.md, "Founding").
 *
 * <p>ADR-0002 makes the mod server-side only, so there is no custom item and no
 * custom model: the Charter <em>is</em> a lectern, with the town's name as the
 * stack's name and a {@code minecraft:custom_data} component holding the name
 * and the banner the recipe consumed. A vanilla client shows a lectern called
 * "Charter of Wickford" and places a lectern, which is exactly what the doc
 * describes — the placed block becomes the Town Hall.
 */
public final class Charter {

	/** The key inside {@code custom_data}. */
	public static final String TAG = "ifybi_charter";

	private static final String NAME = "town";
	private static final String EMBLEM = "emblem";

	private Charter() {
	}

	/** A Charter for a town of this name, with this {@link Emblem#key emblem key}. */
	public static ItemStack of(String townName, String emblemKey) {
		ItemStack stack = new ItemStack(Items.LECTERN);
		CompoundTag charter = new CompoundTag();
		charter.putString(NAME, townName);
		charter.putString(EMBLEM, emblemKey);
		CompoundTag data = new CompoundTag();
		data.put(TAG, charter);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
		stack.set(DataComponents.CUSTOM_NAME,
				Component.literal("Charter of " + townName));
		return stack;
	}

	public static boolean isCharter(ItemStack stack) {
		return townName(stack).isPresent();
	}

	public static Optional<String> townName(ItemStack stack) {
		return read(stack, NAME);
	}

	/** The emblem key ({@link Emblem#key}) this Charter carries. */
	public static Optional<String> emblem(ItemStack stack) {
		return read(stack, EMBLEM);
	}

	private static Optional<String> read(ItemStack stack, String key) {
		if (stack == null || stack.isEmpty() || !stack.is(Items.LECTERN)) {
			return Optional.empty();
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) {
			return Optional.empty();
		}
		return data.copyTag().getCompound(TAG).flatMap(charter -> charter.getString(key))
				.filter(value -> !value.isBlank());
	}

	/** The 3-to-24-character limit of docs/02-domain-model.md. */
	public static boolean validName(String name) {
		return name != null && name.strip().length() >= 3 && name.strip().length() <= 24;
	}
}
