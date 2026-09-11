package ifybi.mod.dawn;

import ifybi.mod.puppet.PuppetService;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.PendingSwaps;
import ifybi.mod.state.PlotWorld;
import ifybi.mod.state.SwapApplier;
import ifybi.mod.state.TownState;
import ifybi.mod.world.Containers;
import ifybi.mod.world.Goods;
import ifybi.mod.world.Mines;
import ifybi.rules.Config;
import ifybi.rules.core.Effect;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.NoticeKind;
import ifybi.rules.domain.Notice;
import ifybi.rules.domain.Product;
import ifybi.rules.domain.Resident;
import ifybi.rules.world.Pos;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The one place a rule's decision becomes a change to the world (ADR-0005).
 *
 * <p>Rules return {@link Effect}s and never touch a block; this applies them on
 * the server thread, a tick after they were decided. That gap is real, so every
 * effect is <b>validated against the live world before it is applied</b> and
 * dropped with a log line when it no longer holds — a Treasury that was broken
 * between the snapshot and this tick loses its delivery rather than crashing
 * the dawn. The M0 swap spike found the same rule earned its keep there.
 */
public final class EffectApplier {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/dawn");

	private EffectApplier() {
	}

	public static void apply(ServerLevel level, TownState state, List<Effect> effects) {
		apply(level, state, effects, Map.of());
	}

	/**
	 * @param goodsByJob the marks each Job's tenants paid, from the dawn: goods
	 *                   settlement draws from the paying Job's own list (12)
	 */
	public static void apply(ServerLevel level, TownState state, List<Effect> effects,
			Map<JobKind, Double> goodsByJob) {
		for (Effect effect : effects) {
			try {
				applyOne(level, state, effect, goodsByJob);
			} catch (RuntimeException e) {
				LOG.error("{}: could not apply {}: {}", state.town.name(), effect, e.toString());
			}
		}
	}

	private static void applyOne(ServerLevel level, TownState state, Effect effect,
			Map<JobKind, Double> goodsByJob) {
		Config cfg = ModConfig.get();
		switch (effect) {
			case Effect.DeliverCurrency d -> deliverCurrency(level, state, cfg, d.units());
			case Effect.DeliverFood d -> deliverFood(level, state, cfg, d.hungerPoints());
			case Effect.DeliverGoods d -> Goods.deliver(level, state, cfg, d.marks(), goodsByJob);
			case Effect.DeliverProduct d -> deliverProduct(level, state, d);
			case Effect.PostNotice n -> postNotice(level, state, n);
			case Effect.SpawnPuppet s -> spawnPuppet(level, state, s.resident());
			case Effect.RemovePuppet r -> PuppetService.despawn(level, state, r.resident());
			case Effect.SendReport r -> sendReport(level, state, r);
			case Effect.SwapBlocks s -> applySwaps(level, state, s);
			case Effect.TakeCurrency t -> takeCurrency(level, state, cfg, t.units());
			case Effect.TakeMaterials m -> LOG.info("{}: the charter fee wants {}; promotion "
					+ "arrives in M2", state.town.name(), m.materials());
		}
	}

	// ---- currency and food ----------------------------------------------

	/**
	 * docs/mechanics/12: whole currency items out of the ledger into the
	 * Treasury chest, diamonds by default.
	 */
	private static void deliverCurrency(ServerLevel level, TownState state, Config cfg,
			int units) {
		Container chest = state.treasury == null ? null : Containers.at(level, state.treasury);
		if (chest == null) {
			LOG.warn("{}: {} currency item(s) were owed but the Treasury is gone",
					state.town.name(), units);
			return;
		}
		ItemStack stack = new ItemStack(currencyItem(cfg), units);
		int left = Containers.insert(chest, stack);
		if (left > 0) {
			LOG.info("{}: the Treasury took {} of {} currency item(s); the ledger holds the rest",
					state.town.name(), units - left, units);
		}
	}

	/**
	 * docs/mechanics/13, "Payroll": whole currency items broken out of the
	 * Treasury chest for wages. The rules counted what {@link Treasury#sync}
	 * read at dawn; a shortfall here means someone emptied the chest since.
	 */
	private static void takeCurrency(ServerLevel level, TownState state, Config cfg,
			int units) {
		Container chest = state.treasury == null ? null : Containers.at(level, state.treasury);
		int taken = Containers.take(chest, currencyItem(cfg), units);
		if (taken < units) {
			LOG.warn("{}: payroll broke {} currency item(s) out of the Treasury but only {} "
					+ "were there", state.town.name(), units, taken);
		}
	}

	/** Farmers deliver to the Granary in every settlement mode (12). */
	private static void deliverFood(ServerLevel level, TownState state, Config cfg,
			double hungerPoints) {
		Container granary = state.granary == null ? null : Containers.at(level, state.granary);
		if (granary == null) {
			LOG.warn("{}: {} hunger points were owed but the Granary is gone", state.town.name(),
					hungerPoints);
			return;
		}
		// "Farmer | Bread, carrots, potatoes, beetroot, delivered to the
		// Granary" (06, the goods table). Bread first, then carrots for what is
		// left over, each counted at its own vanilla nutrition — the same number
		// the Granary will read back out of the chest.
		double left = hungerPoints;
		for (Item food : List.of(Items.BREAD, Items.CARROT)) {
			int each = ifybi.mod.world.Granary.nutrition(new ItemStack(food));
			if (each <= 0) {
				continue;
			}
			int count = (int) Math.floor(left / each);
			if (count <= 0) {
				continue;
			}
			Containers.insert(granary, new ItemStack(food, count));
			left -= (double) count * each;
		}
	}

	/**
	 * A mine's day of product, into its Output chest (docs/mechanics/13,
	 * "The field"). If the chest is full the day's delivery is lost and a
	 * positioned notice is posted; "nothing but the product ever reaches the
	 * chest."
	 */
	private static void deliverProduct(ServerLevel level, TownState state, Effect.DeliverProduct d) {
		PlotWorld plot = state.plotWorlds.get(d.mine());
		if (plot == null || plot.outputChest() == null) {
			LOG.warn("{}: {} {} were owed but the mine has no Output chest yet",
					state.town.name(), d.blocks(), d.product());
			return;
		}
		Container chest = Containers.at(level, plot.outputChest());
		if (chest == null) {
			LOG.warn("{}: {} {} were owed but the Output chest is gone", state.town.name(),
					d.blocks(), d.product());
			return;
		}
		Product product = Product.of(d.product());
		ItemStack stack = new ItemStack(Mines.item(product), d.blocks());
		int left = Containers.insert(chest, stack);
		if (left > 0) {
			BlockPos at = plot.outputChest();
			String text = "Output chest full at " + at.getX() + ", " + at.getY() + ", "
					+ at.getZ() + "; " + left + " " + product.key() + " lost";
			postNotice(level, state,
					new Effect.PostNotice(state.id, NoticeKind.OUTPUT_FULL, text));
		}
	}

	/**
	 * Found product ore swapped for plain rock (docs/mechanics/13, "The
	 * field"): applied right away when the position's chunk is loaded right
	 * now, queued through {@link PendingSwaps} for {@link SwapApplier}
	 * otherwise — "applying immediately for chunks already loaded" is the
	 * only difference between the two paths; the one-position rule
	 * ({@link SwapApplier#applyOne}) is identical either way.
	 */
	private static void applySwaps(ServerLevel level, TownState state, Effect.SwapBlocks s) {
		if (s.positions().isEmpty()) {
			return;
		}
		PendingSwaps swaps = level.getDataStorage().computeIfAbsent(PendingSwaps.TYPE);
		int immediate = 0;
		int queued = 0;
		for (Pos p : s.positions()) {
			BlockPos pos = new BlockPos(p.x(), p.y(), p.z());
			if (SwapApplier.chunkLoaded(level, pos)) {
				SwapApplier.applyOne(level, pos, s.toBlockId(), swaps);
				immediate++;
			} else {
				swaps.add(new PendingSwaps.Swap(pos.asLong(), s.toBlockId()));
				queued++;
			}
		}
		if (immediate > 0 || queued > 0) {
			swaps.setDirty();
		}
		LOG.info("{}: {} swept block(s) to become {} — {} applied now, {} queued for load",
				state.town.name(), s.positions().size(), s.toBlockId(), immediate, queued);
	}

	public static Item currencyItem(Config cfg) {
		ResourceLocation id = ResourceLocation.parse(cfg.str("currency.item"));
		Item item = BuiltInRegistries.ITEM.getValue(id);
		return item == null ? Items.DIAMOND : item;
	}

	// ---- notices and reports --------------------------------------------

	/**
	 * The Notice Board and {@code /town status} show the same thing (02). Online
	 * members get the line in chat and, if a Need crossed, on the action bar
	 * ({@code NeedAlerts}); the log always keeps a copy.
	 *
	 * <p>The {@code [Notice]} sign is <b>not</b> written here. The dawn used to
	 * put the newest notice on it and {@code ifybi.mod.ui.NoticeSign} used to
	 * put the summary back five seconds later, so two writers took turns on one
	 * sign (docs/m1b/ui-notes.md, Surfaces). The UI owns it now: the summary is
	 * the standing text, line four counts the notices waiting, and the notice
	 * itself reaches the player in chat and on the action bar, where it cannot
	 * be overwritten by the next refresh.
	 */
	private static void postNotice(ServerLevel level, TownState state, Effect.PostNotice notice) {
		Component line = Component.literal("[" + state.town.name() + "] " + notice.text());
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			if (state.isMember(player.getUUID())) {
				player.sendSystemMessage(line);
			}
		}
		LOG.info("{}: {}", state.town.name(), notice.text());
	}

	/**
	 * "A written book: the Inspector's report, an Appraisal, or a Review"
	 * (Effect.SendReport's own javadoc). Any online member gets a durable copy
	 * — the same "written book" surface docs/mechanics/11-interface.md asks
	 * for — and the log always keeps one too, for an offline town or a test.
	 */
	private static void sendReport(ServerLevel level, TownState state, Effect.SendReport report) {
		LOG.info("{}: {} — {}", state.town.name(), report.title(), report.body());
		ServerPlayer player = null;
		for (ServerPlayer candidate : level.getServer().getPlayerList().getPlayers()) {
			if (state.isMember(candidate.getUUID())) {
				player = candidate;
				break;
			}
		}
		if (player == null) {
			return;
		}
		ItemStack book = book(report.title(), report.body());
		if (!player.getInventory().add(book)) {
			player.drop(book, false);
		}
		player.sendSystemMessage(Component.literal(report.title()));
	}

	/** Vanilla's page limit is generous; this keeps a page readable. */
	private static final int PAGE_CHARS = 600;
	/** Vanilla's book-title limit; a title longer than this fails to save silently. */
	private static final int TITLE_MAX = 32;

	private static ItemStack book(String title, String body) {
		String safeTitle = title.length() <= TITLE_MAX
				? title
				: title.substring(0, TITLE_MAX - 1).stripTrailing() + "…";
		ItemStack stack = new ItemStack(Items.WRITTEN_BOOK);
		stack.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(
				Filterable.passThrough(safeTitle), "If You Build It", 0, pages(body), true));
		return stack;
	}

	/** Packs the body into pages, breaking on a line and never mid-word. */
	private static List<Filterable<Component>> pages(String body) {
		List<Filterable<Component>> out = new ArrayList<>();
		StringBuilder page = new StringBuilder();
		for (String line : body.split("\n", -1)) {
			if (page.length() + line.length() + 1 > PAGE_CHARS && page.length() > 0) {
				out.add(Filterable.passThrough(Component.literal(page.toString())));
				page.setLength(0);
			}
			page.append(line).append('\n');
		}
		if (page.length() > 0) {
			out.add(Filterable.passThrough(Component.literal(page.toString())));
		}
		if (out.isEmpty()) {
			out.add(Filterable.passThrough(Component.literal("")));
		}
		return out;
	}

	// ---- puppets ---------------------------------------------------------

	private static void spawnPuppet(ServerLevel level, TownState state, java.util.UUID id) {
		Resident resident = state.town.residents().get(id);
		if (resident == null) {
			LOG.warn("{}: a Puppet was asked for a Resident that is already gone",
					state.town.name());
			return;
		}
		PuppetService.spawn(level, state, resident);
	}

	/** Notices the rules put on the Town, for the screens to list. */
	public static List<Notice> notices(TownState state) {
		return state.town.notices();
	}
}
