package ifybi.mod.world;

import ifybi.mod.state.TownState;
import ifybi.rules.Config;
import ifybi.rules.domain.JobKind;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Goods and split settlement (docs/mechanics/12-economy.md, "Settlement modes";
 * docs/mechanics/06-residents-and-jobs.md, "The mark table").
 *
 * <p>M1a logged the {@code DeliverGoods} Effect and did nothing with it. This is
 * what it does: the rent that did not arrive as currency arrives as items from
 * the paying Job's own list, at mark-table prices, until their value meets the
 * rent. Farmers are not here — they deliver food to the Granary in <em>every</em>
 * mode and never appear in the goods share (12).
 *
 * <p>"The list is weighted toward common goods; rare goods appear at their
 * rarity, not on demand": the list is walked cheapest first, so a Quarrier's
 * rent is cobblestone long before it is anything else, and the dear end of a
 * list is only reached by a Job that earns enough to get there.
 */
public final class Goods {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/world");

	private Goods() {
	}

	/**
	 * A Job's goods, as the mark table prices them. The item ids are 06's lists;
	 * the mark keys are {@code marks.item.*} in {@code config/ifybi.toml}.
	 *
	 * <p>06 names a few goods the mark table does not price — raw beef, mutton,
	 * beetroot, paper, books, glass bottles, ink sacs. A Job settles in the goods
	 * of its own list that the table <em>does</em> price; see
	 * docs/m1b/world-notes.md.
	 */
	private static Map<String, String> list(JobKind job) {
		Map<String, String> out = new LinkedHashMap<>();
		switch (job) {
			case BUTCHER -> out.put("minecraft:leather", "leather");
			case SHEPHERD -> out.put("minecraft:white_wool", "wool");
			case LUMBERJACK -> out.put("minecraft:oak_log", "log");
			case FISHER -> {
				out.put("minecraft:cod", "rawCod");
				out.put("minecraft:salmon", "rawSalmon");
			}
			case QUARRIER -> {
				out.put("minecraft:cobblestone", "cobblestone");
				out.put("minecraft:stone", "stone");
				out.put("minecraft:andesite", "andesite");
				out.put("minecraft:diorite", "diorite");
				out.put("minecraft:granite", "granite");
				out.put("minecraft:deepslate", "deepslate");
			}
			case SMITH -> {
				out.put("minecraft:copper_ingot", "copperIngot");
				out.put("minecraft:iron_ingot", "ironIngot");
				out.put("minecraft:gold_ingot", "goldIngot");
			}
			case SCHOLAR -> out.put("minecraft:lapis_lazuli", "lapis");
			default -> {
				// Farmer feeds the Granary; Teacher and Mine worker are owner-paid.
			}
		}
		return out;
	}

	/**
	 * Deliver the goods share of a dawn's rent into the Treasury.
	 *
	 * @param owed  what the rules said was owed in goods, in marks
	 * @param byJob the marks each Job's tenants owed, from the dawn
	 */
	public static void deliver(ServerLevel level, TownState state, Config cfg, double owed,
			Map<JobKind, Double> byJob) {
		if (owed <= 0) {
			return;
		}
		Container chest = state.treasury == null ? null : Containers.at(level, state.treasury);
		if (chest == null) {
			LOG.warn("{}: {} marks of goods were owed but the Treasury is gone",
					state.town.name(), Math.round(owed));
			return;
		}
		double total = 0;
		for (double marks : byJob.values()) {
			total += marks;
		}
		List<ItemStack> stacks = new ArrayList<>();
		for (Map.Entry<JobKind, Double> entry : byJob.entrySet()) {
			double share = total <= 0 ? 0 : owed * entry.getValue() / total;
			stacks.addAll(itemsFor(cfg, entry.getKey(), share));
		}
		int lost = 0;
		for (ItemStack stack : stacks) {
			lost += Containers.insert(chest, stack);
		}
		if (lost > 0) {
			LOG.info("{}: the Treasury had no room for {} item(s) of goods", state.town.name(),
					lost);
		}
	}

	/** The items one Job's share of the rent buys, cheapest good first. */
	static List<ItemStack> itemsFor(Config cfg, JobKind job, double marks) {
		List<ItemStack> out = new ArrayList<>();
		Map<String, String> list = list(job);
		if (list.isEmpty() || marks <= 0) {
			return out;
		}
		List<Map.Entry<String, String>> entries = new ArrayList<>(list.entrySet());
		entries.sort((a, b) -> Double.compare(price(cfg, a.getValue()), price(cfg, b.getValue())));
		double left = marks;
		for (Map.Entry<String, String> entry : entries) {
			double price = price(cfg, entry.getValue());
			if (price <= 0) {
				continue;
			}
			int count = (int) Math.floor(left / price);
			if (count <= 0) {
				continue;
			}
			Item item = BuiltInRegistries.ITEM.getValue(ResourceLocation.parse(entry.getKey()));
			if (item == null) {
				continue;
			}
			out.add(new ItemStack(item, count));
			left -= count * price;
		}
		return out;
	}

	private static double price(Config cfg, String markKey) {
		return cfg.d("marks.item." + markKey, 0.0);
	}
}
