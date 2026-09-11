package ifybi.mod.ui;

import ifybi.mod.state.ModConfig;
import ifybi.mod.ui.TownAccess.Report;
import ifybi.rules.Config;
import ifybi.rules.domain.Review;
import ifybi.rules.domain.Score;
import ifybi.rules.domain.Town;
import ifybi.rules.rating.SectionRules;
import ifybi.rules.world.Box;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;

/**
 * The durable copy of a report ([11 Interface], Surfaces: "Written book —
 * durable copy of every report", "Yes, read-only" on Bedrock). The Inspector
 * delivers one to whoever requested the inspection ([04 Inspector], step 3).
 *
 * <p>The book carries the same words as the Report screen, in the same order,
 * so a player who closed the dialog has not lost anything. Faults keep their
 * block positions (PRD N3).
 */
public final class ReportBook {

	/** Vanilla's page limit is generous; this keeps a page readable. */
	private static final int PAGE_CHARS = 600;

	/**
	 * Vanilla refuses to serialise a written book whose title is longer than
	 * this, and the failure is silent until the player's inventory is written:
	 * "String ... is too long: 33, expected range [0-32]" in the server log and
	 * the book quietly gone. A Plot's name comes from a player's sign, or from
	 * "House at x, z" where they wrote none, so it can be any length.
	 */
	private static final int TITLE_MAX = 32;

	private ReportBook() {
	}

	/** Hands the book to a player, dropping it at their feet if their pack is full. */
	public static void give(ServerPlayer player, Report report) {
		ItemStack book = of(report);

		if (!player.getInventory().add(book)) {
			player.drop(book, false);
		}
	}

	/** The book itself, for a test or for a chest. */
	public static ItemStack of(Report report) {
		Config config = ModConfig.get();
		List<String> lines = new ArrayList<>();

		lines.add(Lang.raw("ifybi.report.book.heading", report.plotName(), report.townName()));
		lines.add("");
		lines.add(report.passed()
				? Lang.raw("ifybi.report.pass", report.day(),
						Lang.raw("ifybi.plotkind.house"), report.grade(), report.capacity())
				: Lang.raw("ifybi.report.fail", report.day()));

		if (report.rentRange() != null) {
			lines.add(Lang.raw("ifybi.report.range", Money.rangeText(config, report.rentRange())));
		}

		if (report.wageRange() != null) {
			lines.add(Lang.raw("ifybi.report.wagerange",
					Money.rangeText(config, report.wageRange())));
		}

		lines.add("");

		if (report.faults().isEmpty()) {
			lines.add(Lang.raw("ifybi.report.faults.none"));
		} else {
			lines.add(Lang.raw("ifybi.report.faults.header"));
			report.faults().forEach(fault -> lines.add(Lang.raw("ifybi.report.fault", fault)));
		}

		ItemStack stack = new ItemStack(Items.WRITTEN_BOOK);
		stack.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(
				Filterable.passThrough(
						title(Lang.raw("ifybi.report.book.title", report.plotName()))),
				Lang.raw("ifybi.report.book.author"),
				0,
				pages(lines),
				true));

		return stack;
	}

	/** The book's title, cut to what vanilla will store; the heading is whole. */
	private static String title(String full) {
		return full.length() <= TITLE_MAX
				? full
				: full.substring(0, TITLE_MAX - 1).stripTrailing() + "\u2026";
	}

	// =====================================================================
	// The Review book ([08], "The written Review"; [11], Surfaces)
	// =====================================================================

	/** Vanilla's book GUI shows about this many characters comfortably on a line. */
	private static final int REVIEW_LINE_CHARS = 19;

	/** And about this many lines on a page. */
	private static final int REVIEW_LINES_PER_PAGE = 14;

	/** Hands the Review book to a player, dropping it at their feet if their pack is full. */
	public static void giveReview(ServerPlayer player, Town town, Review review) {
		ItemStack book = ofReview(town, review);

		if (!player.getInventory().add(book)) {
			player.drop(book, false);
		}
	}

	/**
	 * The Review as a written book: the same words the Review screen shows, in
	 * the same order, wrapped to vanilla's own page shape — about 19 characters
	 * a line, 14 lines a page — rather than the Report book's one-line-per-string
	 * paging, since a dimension table and a beauty paragraph run long lines the
	 * Report's faults never do.
	 */
	public static ItemStack ofReview(Town town, Review review) {
		List<String> lines = new ArrayList<>();
		Score score = review.score();

		lines.add(Lang.raw("ifybi.review.book.heading", town.name(), review.on()));
		lines.add("");
		lines.add(Lang.raw("ifybi.review.dim.safety", Math.round(score.safety())));
		lines.add(Lang.raw("ifybi.review.dim.roads", Math.round(score.roads())));
		lines.add(Lang.raw("ifybi.review.dim.housing", Math.round(score.housing())));
		lines.add(Lang.raw("ifybi.review.dim.work", Math.round(score.work())));
		lines.add(review.partial()
				? Lang.raw("ifybi.review.beauty.partial", Math.round(score.beauty()))
				: Lang.raw("ifybi.review.dim.beauty", Math.round(score.beauty())));
		lines.add("");

		for (String item : score.lowest()) {
			lines.add(item);
		}

		if (!review.partial() && review.beautyText() != null && !review.beautyText().isBlank()) {
			lines.add("");
			lines.add(review.beautyText());
		}

		if (!review.partial() && !review.notes().isEmpty()) {
			lines.add("");
			for (Review.SectionNote note : review.notes()) {
				lines.add(notebookLine(note));
			}
		}

		if (review.verdict() != null) {
			lines.add("");
			lines.add(review.verdict().pass()
					? Lang.raw("ifybi.review.verdict.pass")
					: Lang.raw("ifybi.review.verdict.fail"));

			for (String unmet : review.verdict().unmet()) {
				lines.add("- " + unmet);
			}
		}

		ItemStack stack = new ItemStack(Items.WRITTEN_BOOK);
		stack.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(
				Filterable.passThrough(title(Lang.raw("ifybi.review.book.title", town.name()))),
				Lang.raw("ifybi.report.book.author"),
				0,
				wrappedPages(lines),
				true));

		return stack;
	}

	/**
	 * "North-east: a row of six identical cobblestone boxes with flat roofs,
	 * unlit path" (08, "The Notebook"): the Section's compass direction from
	 * the Town Hall, capitalised, then its one line from the judge.
	 */
	public static String notebookLine(Review.SectionNote note) {
		SectionRules.Section section = new SectionRules.Section(note.x(), note.z(),
				new Box(0, 0, 0, 0, 0, 0), note.hash());
		String compass = SectionRules.compass(section);
		String capitalised = Character.toUpperCase(compass.charAt(0)) + compass.substring(1);
		return Lang.raw("ifybi.review.notebook", capitalised, note.text());
	}

	/** 14 lines of ~19 characters a page, wrapped on word boundaries. */
	private static List<Filterable<Component>> wrappedPages(List<String> rawLines) {
		List<String> wrapped = new ArrayList<>();

		for (String line : rawLines) {
			wrapped.addAll(wrap(line, REVIEW_LINE_CHARS));
		}

		List<Filterable<Component>> out = new ArrayList<>();
		StringBuilder page = new StringBuilder();
		int lines = 0;

		for (String line : wrapped) {
			if (lines >= REVIEW_LINES_PER_PAGE) {
				out.add(Filterable.passThrough(Component.literal(page.toString())));
				page.setLength(0);
				lines = 0;
			}

			page.append(line).append('\n');
			lines++;
		}

		if (page.length() > 0) {
			out.add(Filterable.passThrough(Component.literal(page.toString())));
		}

		return out;
	}

	/** Breaks {@code text} into lines of at most {@code width} characters, on word boundaries. */
	private static List<String> wrap(String text, int width) {
		if (text.isEmpty()) {
			return List.of("");
		}

		List<String> out = new ArrayList<>();
		StringBuilder current = new StringBuilder();

		for (String word : text.split(" ")) {
			if (current.length() > 0 && current.length() + 1 + word.length() > width) {
				out.add(current.toString());
				current.setLength(0);
			}

			if (current.length() > 0) {
				current.append(' ');
			}

			current.append(word);

			while (current.length() > width) {
				out.add(current.substring(0, width));
				current.delete(0, width);
			}
		}

		if (current.length() > 0 || out.isEmpty()) {
			out.add(current.toString());
		}

		return out;
	}

	/** Packs the lines into pages, breaking on a line and never mid-word. */
	private static List<Filterable<Component>> pages(List<String> lines) {
		List<Filterable<Component>> out = new ArrayList<>();
		StringBuilder page = new StringBuilder();

		for (String line : lines) {
			if (page.length() + line.length() + 1 > PAGE_CHARS && page.length() > 0) {
				out.add(Filterable.passThrough(Component.literal(page.toString())));
				page.setLength(0);
			}

			page.append(line).append('\n');
		}

		if (page.length() > 0) {
			out.add(Filterable.passThrough(Component.literal(page.toString())));
		}

		return out;
	}
}
