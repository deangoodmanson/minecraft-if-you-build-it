package ifybi.mod.integration;

import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;
import ifybi.mod.ui.Lang;
import ifybi.mod.ui.Templates;
import ifybi.mod.ui.TownAccess.Outcome;
import ifybi.mod.visitor.Visitors;
import ifybi.mod.world.Founding;
import ifybi.mod.world.PlotSigns;
import ifybi.rules.claim.BorderCheck;
import ifybi.rules.domain.Tier;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@code /ifybi debug stamp <template> [tier]}: "places a whole prebuilt town
 * from a template at the player's position, with its Charter, Plots, signs, and
 * containers" (docs/07-testing.md, "Debug commands").
 *
 * <p>{@link Templates} puts the blocks in the world; this turns them into a
 * Town. The order matters and is the same order a player would go in: the
 * blocks first, then the survey over what they seal, then the Town Hall the
 * template's lectern already is, then every {@code [House]}, {@code [Treasury]},
 * {@code [Granary]} and {@code [Notice]} sign inside the stamped box.
 *
 * <p>Template signs never fire a sign-edit event — they arrive with their text
 * already written — so they are adopted explicitly through
 * {@link PlotSigns#adopt}, which runs the same validation a player's sign gets.
 */
public final class Stamping {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/admin");

	private Stamping() {
	}

	public static Outcome stamp(ServerPlayer by, String template, Tier tier) {
		ServerLevel level = by.level();
		// The ballfield brings its own grass, which takes the place of the ground
		// the player stands on, so the field is level with the land around it.
		BlockPos origin = template.equals("ballfield")
				? by.blockPosition().below() : by.blockPosition();

		StructureTemplate loaded = Templates.load(level, template).orElse(null);
		if (loaded == null) {
			return Outcome.fail(Lang.text("ifybi.cmd.debug.notemplate", template));
		}
		if (!Templates.place(level, origin, loaded)) {
			return Outcome.fail(Lang.text("ifybi.cmd.debug.notemplate", template));
		}

		BlockPos size = new BlockPos(loaded.getSize().getX(), loaded.getSize().getY(),
				loaded.getSize().getZ());
		BlockPos hall = find(level, origin, size);

		if (hall == null) {
			if (template.equals("ballfield")) {
				Visitors.open(level, origin);
			}
			return Outcome.ok(Lang.text("ifybi.cmd.debug.stamped.blocksonly",
					template, origin.getX(), origin.getY(), origin.getZ()));
		}
		if (Towns.at(level, hall) != null) {
			return Outcome.fail(Lang.text("ifybi.cmd.debug.stamped.inclaim",
					Towns.at(level, hall).town.name()));
		}

		// A stamped town's emblem is always the plain white banner (02,
		// "Flags"): a stamped scene has no Charter of its own to read one
		// from, and any flag its template plants beside a gate is a plain
		// white banner too.
		String emblem = "minecraft:white_banner";
		BorderCheck border = Founding.surveyNow(level, hall, tier, emblem);
		if (!border.surveyText().isEmpty()) {
			return Outcome.fail(Lang.text("ifybi.cmd.debug.stamped.open", border.surveyText()));
		}

		TownState state = Founding.create(level, by.getUUID(), hall, name(template),
				emblem, border);
		state.town = state.town.withTier(tier);

		List<String> adopted = adoptSigns(level, state, by, origin, size);
		Towns.markDirty(state);
		Towns.flush();

		// A stamped town is for testing by hand, so it comes with the test kit
		// beside its Town Hall: everything a tester needs to build and mark.
		BlockPos kit = TestKit.placeNear(level, hall);
		if (kit == null) {
			LOG.warn("{}: no room for the test kit near the Town Hall at {}", state.town.name(), hall);
		}

		LOG.info("{} stamped '{}' as a {} at {}: {} column(s), {} sign(s) adopted",
				by.getGameProfile().getName(), template, tier.key(), hall, border.area(),
				adopted.size());

		return Outcome.ok(Lang.text("ifybi.cmd.debug.stamped.town",
				template, state.town.name(), tierName(tier), border.area(),
				hall.getX(), hall.getY(), hall.getZ(), String.join(", ", adopted)));
	}

	private static String tierName(Tier tier) {
		return Lang.raw("ifybi.tier." + tier.key());
	}

	/** The template's lectern is its Charter, and the block it stands on is the Hall. */
	private static BlockPos find(ServerLevel level, BlockPos origin, BlockPos size) {
		for (BlockPos pos : BlockPos.betweenClosed(origin, origin.offset(size).offset(-1, -1, -1))) {
			if (level.getBlockState(pos).is(Blocks.LECTERN)) {
				return pos.immutable();
			}
		}
		return null;
	}

	private static List<String> adoptSigns(ServerLevel level, TownState state, ServerPlayer by,
			BlockPos origin, BlockPos size) {
		List<String> out = new ArrayList<>();
		BlockPos far = origin.offset(size).offset(-1, -1, -1);
		for (BlockPos pos : BlockPos.betweenClosed(origin, far)) {
			if (!(level.getBlockEntity(pos) instanceof SignBlockEntity sign)) {
				continue;
			}
			String header = PlotSigns.header(sign);
			if (header.isEmpty() || !header.startsWith("[")) {
				continue;
			}
			String refusal = PlotSigns.adopt(level, pos.immutable(), state, by.getUUID());
			if (refusal == null) {
				out.add(header);
			} else {
				LOG.warn("{}: the template's {} sign at {} was refused: {}", state.town.name(),
						header, pos, refusal);
			}
		}
		return out;
	}

	/**
	 * A stamped town is named after its template, with a number when that name
	 * is already taken, so two stamps on one server do not collide.
	 */
	private static String name(String template) {
		String base = Character.toUpperCase(template.charAt(0))
				+ template.substring(1).toLowerCase(Locale.ROOT);
		String candidate = base;
		int n = 1;
		while (taken(candidate)) {
			candidate = base + " " + (++n);
		}
		return candidate;
	}

	private static boolean taken(String name) {
		for (TownState town : Towns.all()) {
			if (town.town.name().equalsIgnoreCase(name)) {
				return true;
			}
		}
		return false;
	}
}
