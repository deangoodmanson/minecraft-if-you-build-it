package ifybi.mod.world;

import ifybi.mod.state.TownState;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;

/**
 * The Granary's actual contents, in hunger points
 * (docs/mechanics/07-basic-needs.md, "Provisions").
 *
 * <p>"Any edible item counts at its vanilla nutrition value. Raw or cooked,
 * farmed or foraged, from any mod: if the item has a food component, the Granary
 * accepts it, and the number is the one the item's tooltip implies." So there is
 * no list here and there is no configuration: the number comes off the item's
 * own {@code minecraft:food} component, which is what makes a modded stew count
 * without anyone being asked. Items whose effects are harmful still count at
 * their nutrition value, because nobody actually eats; saturation is ignored.
 *
 * <p>Residents eat "lowest-value items first", so a town's steaks survive its
 * rotten flesh, which is the order a quartermaster would use and the order that
 * keeps a larder's <em>reserve</em> — the Provisions score — as high as it can
 * be for as long as it can be.
 */
public final class Granary {

	private Granary() {
	}

	/** Hunger points in the Granary right now, or zero when there is no Granary. */
	public static double points(ServerLevel level, TownState state) {
		Container chest = state.granary == null ? null : Containers.at(level, state.granary);
		if (chest == null) {
			return 0;
		}
		double total = 0;
		for (int slot = 0; slot < chest.getContainerSize(); slot++) {
			ItemStack stack = chest.getItem(slot);
			total += nutrition(stack) * stack.getCount();
		}
		return total;
	}

	/** One item's vanilla nutrition, or zero when it is not food. */
	public static int nutrition(ItemStack stack) {
		if (stack.isEmpty()) {
			return 0;
		}
		FoodProperties food = stack.get(DataComponents.FOOD);
		return food == null ? 0 : Math.max(0, food.nutrition());
	}

	/**
	 * Eat {@code points} hunger points out of the Granary, lowest-value items
	 * first, and return what could not be found. The rules decided how much was
	 * eaten ({@code NeedsRules.feed}); this is the one place it leaves the chest.
	 */
	public static double consume(ServerLevel level, TownState state, double points) {
		if (points <= 0) {
			return 0;
		}
		Container chest = state.granary == null ? null : Containers.at(level, state.granary);
		if (chest == null) {
			return points;
		}
		List<Integer> slots = new ArrayList<>();
		for (int slot = 0; slot < chest.getContainerSize(); slot++) {
			if (nutrition(chest.getItem(slot)) > 0) {
				slots.add(slot);
			}
		}
		slots.sort((a, b) -> Integer.compare(nutrition(chest.getItem(a)),
				nutrition(chest.getItem(b))));

		double left = points;
		for (int slot : slots) {
			ItemStack stack = chest.getItem(slot);
			int each = nutrition(stack);
			if (each <= 0 || left <= 0) {
				continue;
			}
			int want = (int) Math.min(stack.getCount(), Math.ceil(left / each));
			stack.shrink(want);
			chest.setItem(slot, stack.isEmpty() ? ItemStack.EMPTY : stack);
			left -= (double) want * each;
		}
		chest.setChanged();
		return Math.max(0, left);
	}
}
