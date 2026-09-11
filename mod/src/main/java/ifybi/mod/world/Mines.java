package ifybi.mod.world;

import ifybi.rules.Config;
import ifybi.rules.domain.OreMine;
import ifybi.rules.domain.Product;
import ifybi.rules.mines.SurveyRules;
import ifybi.rules.structures.MineCheck;
import ifybi.rules.structures.ShaftRules;
import ifybi.rules.world.Block;
import ifybi.rules.world.FieldReader;
import ifybi.rules.world.Pos;
import ifybi.rules.world.Sign;
import ifybi.rules.world.Snapshot;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * The world half's one call into the Ore Mine checklist
 * (docs/mechanics/13-mines.md), and the small pieces of book-keeping around it
 * that are genuinely the mod's: matching a {@code [Mine]} sign's own recorded
 * position back to the raw {@link Sign} a dawn's snapshot carries, the product
 * to vanilla item table, sorting a sweep's swap positions by which of a
 * product's two block ids each one actually is, and advancing an {@link
 * OreMine} with a fresh survey.
 *
 * <p>The checklist itself — the building, the shaft, the two Grades, the
 * rail bonus — is {@link ShaftRules}, in the rules module, where it belongs
 * (ADR-0005). {@link Workplaces} is this class's twin for every other Job.
 */
public final class Mines {

	private Mines() {
	}

	/**
	 * The whole Ore Mine checklist, entered at the Plot's own {@code [Mine]}
	 * sign — its anchor, unlike a House or a Workplace, whose anchor is the
	 * entry door beside their sign (docs/mechanics/02, "Plots and signs"). The
	 * door the shaft starts from is found fresh from the sign every dawn
	 * ({@link Sign#door()}, computed by the reader for every sign in the
	 * snapshot, not only {@code [House]}/{@code [Work]} ones), which is what
	 * lets a shaft's entrance survive the door itself being rebuilt.
	 */
	public static MineCheck check(Config cfg, Snapshot snap, Pos signPos) {
		Sign sign = signAt(snap, signPos);
		if (sign == null) {
			return MineCheck.failed(List.of(ifybi.rules.structures.Faults.NO_SIGNED_DOOR));
		}
		return ShaftRules.check(cfg, snap, sign);
	}

	private static Sign signAt(Snapshot snap, Pos at) {
		for (Sign s : snap.signs()) {
			if (s.pos().equals(at) && s.is(Sign.MINE)) {
				return s;
			}
		}
		return null;
	}

	/**
	 * The product's own item: "raw ore items per Product; cobblestone for
	 * stone; cobbled deepslate for deepslate; the others as themselves" — the
	 * mine's own delivery table, since 13's mark table and item-per-block
	 * numbers are about the <em>item</em>, never the block a Quarrier would
	 * otherwise hand over.
	 */
	public static Item item(Product product) {
		return switch (product) {
			case COAL -> Items.COAL;
			case COPPER -> Items.RAW_COPPER;
			case IRON -> Items.RAW_IRON;
			case GOLD -> Items.RAW_GOLD;
			case REDSTONE -> Items.REDSTONE;
			case LAPIS -> Items.LAPIS_LAZULI;
			case STONE -> Items.COBBLESTONE;
			case DEEPSLATE -> Items.COBBLED_DEEPSLATE;
			case ANDESITE -> Items.ANDESITE;
			case DIORITE -> Items.DIORITE;
			case GRANITE -> Items.GRANITE;
			case TUFF -> Items.TUFF;
		};
	}

	/**
	 * {@code FieldRules.sweep}'s {@code swaps} positions, sorted by which of
	 * the product's two block ids each one actually is: a single sweep can
	 * find both a product's regular ore, above the transition, and its
	 * deepslate variant, below it, in the same day
	 * (docs/mechanics/13-mines.md, "The field"; {@code Effect.SwapBlocks}'s
	 * own javadoc: "deepslate ore to {@code minecraft:deepslate}, every other
	 * ore to {@code minecraft:stone}"). The positions were just read by this
	 * same sweep, on this same worker, so re-reading them here costs nothing
	 * the field's own {@link FieldReader} has not already paid.
	 */
	public static Grouped groupSwaps(FieldReader reader, List<Pos> positions) {
		List<Pos> toStone = new ArrayList<>();
		List<Pos> toDeepslate = new ArrayList<>();
		for (Pos p : positions) {
			Block b = reader.block(p);
			(isDeepslate(b) ? toDeepslate : toStone).add(p);
		}
		return new Grouped(toStone, toDeepslate);
	}

	private static boolean isDeepslate(Block b) {
		return b.id().startsWith("minecraft:deepslate_");
	}

	/** The two groups a sweep's swap positions split into. */
	public record Grouped(List<Pos> toStone, List<Pos> toDeepslate) {
	}

	/**
	 * The mine after a fresh certification: a brand-new {@link OreMine} on the
	 * first pass, a fresh band when the depth line changed (the shaft was
	 * extended — {@link OreMine#deepened} clears {@code swept} and {@code
	 * halted}), or, at the same depth line, the survey's refreshed numbers
	 * with the field's own progress untouched — a spot check re-surveys but
	 * does not undo a dawn's sweeping (13, "The survey": "Spot checks
	 * re-survey").
	 */
	public static OreMine certify(OreMine existing, double wage, int depthLine,
			SurveyRules.Survey survey) {
		if (existing == null) {
			return OreMine.of(wage, depthLine, survey.rockDensity(), survey.fieldColumns(),
					survey.rockBlocks());
		}
		if (existing.depthLine() != depthLine) {
			return existing.withWage(wage).deepened(depthLine, survey.rockDensity(),
					survey.fieldColumns(), survey.rockBlocks());
		}
		return new OreMine(wage, depthLine, survey.rockDensity(), survey.fieldColumns(),
				survey.rockBlocks(), existing.sweptBlocks(), existing.halted(),
				existing.bandDepth(), existing.swept(), existing.carry());
	}
}
