package ifybi.mod.world;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.HopperBlockEntity;

/**
 * The marked chests of docs/mechanics/02, "Shared containers": what is in one,
 * how much room it has, and how to put whole currency items into it.
 */
public final class Containers {

	private Containers() {
	}

	/** The container at a position, chest halves resolved, or null. */
	public static Container at(ServerLevel level, BlockPos pos) {
		return HopperBlockEntity.getContainerAt(level, pos);
	}

	/**
	 * Room for this item, in items. docs/mechanics/12: the ledger holds rent
	 * back when the Treasury is full, so the number matters.
	 */
	public static long room(Container container, ItemStack sample) {
		if (container == null) {
			return 0;
		}
		long room = 0;
		int max = Math.min(container.getMaxStackSize(), sample.getMaxStackSize());
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			ItemStack in = container.getItem(slot);
			if (in.isEmpty()) {
				room += max;
			} else if (ItemStack.isSameItemSameComponents(in, sample)) {
				room += Math.max(0, max - in.getCount());
			}
		}
		return room;
	}

	/**
	 * Put items in and return how many did not fit. Whole stacks first into
	 * partly-filled slots, then into empty ones, which is what a player would do.
	 */
	public static int insert(Container container, ItemStack stack) {
		if (container == null || stack.isEmpty()) {
			return stack.getCount();
		}
		int left = stack.getCount();
		int max = Math.min(container.getMaxStackSize(), stack.getMaxStackSize());
		for (int slot = 0; slot < container.getContainerSize() && left > 0; slot++) {
			ItemStack in = container.getItem(slot);
			if (in.isEmpty() || !ItemStack.isSameItemSameComponents(in, stack)) {
				continue;
			}
			int fits = Math.min(left, max - in.getCount());
			if (fits > 0) {
				in.grow(fits);
				container.setItem(slot, in);
				left -= fits;
			}
		}
		for (int slot = 0; slot < container.getContainerSize() && left > 0; slot++) {
			if (!container.getItem(slot).isEmpty()) {
				continue;
			}
			int fits = Math.min(left, max);
			ItemStack put = stack.copy();
			put.setCount(fits);
			container.setItem(slot, put);
			left -= fits;
		}
		container.setChanged();
		return left;
	}

	/**
	 * How many of the container's own slots are not empty — "stacks held",
	 * the Mine screen's own Output/Supplies fill (11, the Mine row), read
	 * against {@link Container#getContainerSize()} for the total.
	 */
	public static int filledSlots(Container container) {
		if (container == null) {
			return 0;
		}
		int filled = 0;
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			if (!container.getItem(slot).isEmpty()) {
				filled++;
			}
		}
		return filled;
	}

	/**
	 * Total count of an item in a container, ignoring components: what
	 * {@link ifybi.mod.world.Promotion} counts a charter fee's materials
	 * against (09, "Charter fees are paid from the Treasury chest").
	 */
	public static int count(Container container, net.minecraft.world.item.Item item) {
		if (container == null) {
			return 0;
		}
		int total = 0;
		for (int slot = 0; slot < container.getContainerSize(); slot++) {
			ItemStack in = container.getItem(slot);
			if (in.is(item)) {
				total += in.getCount();
			}
		}
		return total;
	}

	/** Remove up to {@code count} of an item; returns how many were actually removed. */
	public static int take(Container container, net.minecraft.world.item.Item item, int count) {
		if (container == null || count <= 0) {
			return 0;
		}
		int removed = 0;
		for (int slot = 0; slot < container.getContainerSize() && removed < count; slot++) {
			ItemStack in = container.getItem(slot);
			if (in.isEmpty() || !in.is(item)) {
				continue;
			}
			int taken = Math.min(in.getCount(), count - removed);
			in.shrink(taken);
			container.setItem(slot, in);
			removed += taken;
		}
		container.setChanged();
		return removed;
	}
}
