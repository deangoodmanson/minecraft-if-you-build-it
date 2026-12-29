package ifybi.mod.world;

import ifybi.mod.reader.SnapshotReader;
import ifybi.mod.reader.WorldSnapshot;
import ifybi.mod.state.Attraction;
import ifybi.mod.state.PlotWorld;
import ifybi.mod.state.TownState;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.Towns;
import ifybi.rules.Config;
import ifybi.rules.attraction.Diamond;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.PlotKind;
import ifybi.rules.domain.Product;
import ifybi.rules.domain.Tier;
import ifybi.rules.mines.MineRules;
import ifybi.rules.residents.JobRules;
import ifybi.rules.structures.BuildingRules;
import ifybi.rules.world.Pos;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The signs of docs/mechanics/02-towns-and-plots.md, validated the moment the
 * player finishes writing one.
 *
 * <p>"Sign text is validated on placement." There is no Fabric event for a sign
 * edit, so this is called from {@code ifybi.mod.mixin.SignTextMixin}, the mod's
 * third and last mixin; its reason is in {@code ifybi.mixins.json}.
 *
 * <p>A rejected sign is not silently ignored: the text is cleared and the
 * player is told why, in one line, because a sign that looks marked and is not
 * is worse than no sign.
 */
public final class PlotSigns {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/world");

	public static final String HOUSE = "[house]";
	public static final String TREASURY = "[treasury]";
	public static final String GRANARY = "[granary]";
	public static final String NOTICE = "[notice]";
	public static final String WORK = "[work]";
	public static final String SCHOOL = "[school]";
	public static final String MINE = "[mine]";
	public static final String ATTRACTION = "[attraction]";

	private PlotSigns() {
	}

	/** Called from the sign mixin, on the server thread, after the text is set. */
	public static void onSignEdited(ServerLevel level, BlockPos pos, SignBlockEntity sign,
			Player player) {
		String header = header(sign);
		if (header.isEmpty() || !header.startsWith("[")) {
			return;
		}
		String reason = validate(level, pos, sign, header, player);
		if (reason == null) {
			if (header.equals(ATTRACTION) && player instanceof ServerPlayer sp) {
				sp.sendSystemMessage(Component.literal(
						"The ballfield is open. Visitors come each morning and leave before dark"));
			}
			return;
		}
		clear(level, pos, sign);
		if (player instanceof ServerPlayer sp) {
			sp.sendSystemMessage(Component.literal(reason));
		}
	}

	/** Null when the sign is good, otherwise the refusal in one line. */
	private static String validate(ServerLevel level, BlockPos pos, SignBlockEntity sign,
			String header, Player player) {
		switch (header) {
			case MINE, HOUSE, TREASURY, GRANARY, NOTICE, WORK, SCHOOL, ATTRACTION:
				break;
			default:
				return null; // not one of ours; an ordinary sign
		}

		TownState town = Towns.at(level, pos);
		if (town == null) {
			return "Not inside a town's claim";
		}
		if (!town.isMember(player.getUUID())) {
			return "Only members of " + town.town.name() + " can mark Plots";
		}

		return switch (header) {
			case HOUSE -> house(level, pos, sign, town, player.getUUID());
			case WORK -> work(level, pos, sign, town);
			case SCHOOL -> workplace(level, pos, sign, town, JobKind.TEACHER);
			case MINE -> mine(level, pos, sign, town, player.getUUID());
			case TREASURY -> container(level, pos, town, true);
			case GRANARY -> container(level, pos, town, false);
			case NOTICE -> notice(town, pos);
			case ATTRACTION -> attraction(level, pos, sign, town);
			default -> null;
		};
	}

	/**
	 * Adopt a sign the mod itself placed: {@code /ifybi debug stamp} stamps a
	 * whole town out of a template, and the signs in it arrive with their text
	 * already written, so no edit event ever fires for them. Same validation as
	 * a player's sign, without the membership check — the stamper is the
	 * Founder by construction.
	 *
	 * @return null when the sign was adopted, the refusal otherwise
	 */
	public static String adopt(ServerLevel level, BlockPos pos, TownState town, UUID by) {
		if (!(level.getBlockEntity(pos) instanceof SignBlockEntity sign)) {
			return "No sign there";
		}
		String header = header(sign);
		return switch (header) {
			case HOUSE -> house(level, pos, sign, town, by);
			case WORK -> work(level, pos, sign, town);
			case SCHOOL -> workplace(level, pos, sign, town, JobKind.TEACHER);
			case MINE -> mine(level, pos, sign, town, by);
			case TREASURY -> container(level, pos, town, true);
			case GRANARY -> container(level, pos, town, false);
			case NOTICE -> notice(town, pos);
			case ATTRACTION -> attraction(level, pos, sign, town);
			default -> "Not a Plot sign: " + header;
		};
	}

	// ---- [House] --------------------------------------------------------

	private static String house(ServerLevel level, BlockPos pos, SignBlockEntity sign,
			TownState town, UUID by) {
		BlockPos door = SnapshotReader.adjacentDoor(level, pos);
		if (door == null) {
			return "No door beside this sign; a [House] sign marks a dwelling's entry door";
		}
		String name = nameOn(sign, door, "House");
		for (PlotWorld existing : town.plotWorlds.values()) {
			if (existing.signs().contains(pos)) {
				// Already ours; the player re-typed the sign, which is how a
				// House is renamed.
				town.plotWorlds.put(existing.plotId(), existing.withName(name));
				Towns.markDirty(town);
				return null;
			}
			if (door.equals(existing.anchor())) {
				// A second sign on the same entry door joins that Plot (02).
				return join(town, existing, pos);
			}
		}
		// "A second [House] sign on another door of the same enclosure joins
		// that Plot" (02) — the apartment rule M1a left. A unit off a hallway
		// keeps its own Plot, because its hallway door's far side is a bounded,
		// bedless enclosure and not this one.
		PlotWorld shared = Apartments.joins(level, town, door);
		if (shared != null) {
			if (!shared.isHouse()) {
				return "That door is already part of a Workplace";
			}
			return join(town, shared, pos);
		}
		String capRefusal = buildingCapRefusal(level, town, door);
		if (capRefusal != null) {
			return capRefusal;
		}
		UUID plotId = UUID.randomUUID();
		Plot plot = new Plot(plotId, PlotKind.HOUSE, null, null, null, null, null, null, null,
				null, true);
		town.town = town.town.withPlot(plot);
		town.plotWorlds.put(plotId, PlotWorld.house(plotId, name, pos, door));
		Towns.markDirty(town);
		LOG.info("{}: a House Plot named '{}' was marked at {}", town.town.name(), name, door);
		return null;
	}

	private static String join(TownState town, PlotWorld existing, BlockPos sign) {
		List<BlockPos> signs = new ArrayList<>(existing.signs());
		signs.add(sign);
		town.plotWorlds.put(existing.plotId(), existing.withSigns(signs));
		Towns.markDirty(town);
		LOG.info("{}: a second sign joined the Plot '{}'", town.town.name(), existing.name());
		return null;
	}

	// ---- [Work] and [School] --------------------------------------------

	/**
	 * "{@code [Work]} and a job name ... beside the entry door of the
	 * workplace's building" (02). The name is one of the {@code JobKind}s of
	 * docs/02-domain-model.md, and the Job must be one this Tier has unlocked
	 * (09).
	 */
	private static String work(ServerLevel level, BlockPos pos, SignBlockEntity sign,
			TownState town) {
		String wanted = jobLine(sign);
		if (wanted.isEmpty()) {
			return "Write the job on the line under [Work]: " + jobNames();
		}
		JobKind job;
		try {
			job = JobKind.of(wanted.replace(" ", ""));
		} catch (IllegalArgumentException e) {
			return "No such job '" + wanted + "'. One of: " + jobNames();
		}
		if (job == JobKind.MINE_WORKER) {
			return "Not yet: an Ore Mine is marked with [Mine] and arrives in a later milestone";
		}
		return workplace(level, pos, sign, town, job);
	}

	private static String workplace(ServerLevel level, BlockPos pos, SignBlockEntity sign,
			TownState town, JobKind job) {
		Config cfg = ModConfig.get();
		if (!JobRules.unlocked(cfg, job, town.town.tier())) {
			return tierName(town) + " has not unlocked the "
					+ label(job) + "; it needs " + tierName(job.unlocksAt(cfg));
		}
		// "A gated Job needs something else in the town before anyone can work
		// it: the Smith wants a certified iron Ore Mine" (docs/mechanics/06,
		// "Jobs" — JobKind.gated's own javadoc). Ore Mines are M3
		// (docs/05-roadmap.md), so today this refuses every Smith sign — the
		// honest state of a town that cannot yet build the thing that gates it.
		if (job.gated(cfg) && town.town.minePlots().stream()
				.noneMatch(p -> p.certified() && p.product() == ifybi.rules.domain.Product.IRON)) {
			return label(job) + " needs a certified iron Ore Mine in the town";
		}
		BlockPos door = SnapshotReader.adjacentDoor(level, pos);
		if (door == null) {
			return "No door beside this sign; a " + (job == JobKind.TEACHER ? "[School]" : "[Work]")
					+ " sign marks the building's entry door";
		}
		String name = nameOn(sign, door, label(job), job == JobKind.TEACHER ? 1 : 2);
		for (PlotWorld existing : town.plotWorlds.values()) {
			if (existing.signs().contains(pos)) {
				town.plotWorlds.put(existing.plotId(), existing.withName(name));
				Towns.markDirty(town);
				return null;
			}
			if (door.equals(existing.anchor())) {
				if (!existing.isWorkplace() || existing.job() != job) {
					return "That door already belongs to another Plot";
				}
				return join(town, existing, pos);
			}
		}
		String capRefusal = buildingCapRefusal(level, town, door);
		if (capRefusal != null) {
			return capRefusal;
		}
		UUID plotId = UUID.randomUUID();
		Plot plot = new Plot(plotId, PlotKind.WORKPLACE, job, null, null, null, null, null, null,
				null, true);
		town.town = town.town.withPlot(plot);
		town.plotWorlds.put(plotId, PlotWorld.workplace(plotId, job, name, pos, door));
		Towns.markDirty(town);
		LOG.info("{}: a {} Workplace named '{}' was marked at {}", town.town.name(), job.key(),
				name, door);
		return null;
	}

	/** The job name under a {@code [Work]} header, however the player cased it. */
	private static String jobLine(SignBlockEntity sign) {
		Component[] lines = sign.getFrontText().getMessages(false);
		boolean pastHeader = false;
		for (Component line : lines) {
			String text = line(line);
			if (text.isEmpty()) {
				continue;
			}
			if (!pastHeader) {
				pastHeader = true;
				continue;
			}
			return text.toLowerCase(Locale.ROOT);
		}
		return "";
	}

	private static String jobNames() {
		StringBuilder out = new StringBuilder();
		for (JobKind job : JobKind.values()) {
			if (job == JobKind.MINE_WORKER) {
				continue;
			}
			out.append(out.isEmpty() ? "" : ", ").append(job.key());
		}
		return out.toString();
	}

	private static String label(JobKind job) {
		String key = job.key();
		return Character.toUpperCase(key.charAt(0)) + key.substring(1);
	}

	private static String tierName(TownState town) {
		return tierName(town.town.tier());
	}

	private static String tierName(ifybi.rules.domain.Tier tier) {
		String key = tier.key();
		return Character.toUpperCase(key.charAt(0)) + key.substring(1);
	}

	/**
	 * The Plot's player-facing name: whatever the player wrote under
	 * {@code [House]} on the sign, which is where a street address naturally
	 * goes, and "House at x, z" when they wrote nothing. The rules do not model
	 * a name (ADR-0005); the screens need one for every button they draw.
	 */
	private static String nameOn(SignBlockEntity sign, BlockPos door, String kind) {
		return nameOn(sign, door, kind, 1);
	}

	/**
	 * The same, skipping the job name a {@code [Work]} sign carries on its
	 * second line: the Plot's name is what the player wrote <em>after</em> the
	 * two lines the mod reads.
	 */
	private static String nameOn(SignBlockEntity sign, BlockPos door, String kind, int from) {
		StringBuilder out = new StringBuilder();
		Component[] lines = sign.getFrontText().getMessages(false);
		for (int i = from; i < lines.length; i++) {
			String text = line(lines[i]);
			if (text.isEmpty()) {
				continue;
			}
			out.append(out.isEmpty() ? "" : " ").append(text);
		}
		return out.isEmpty() ? kind + " at " + door.getX() + ", " + door.getZ() : out.toString();
	}

	/**
	 * The per-Tier Building cap (09, the ladder; 02, "Plots and signs" —
	 * "Plots that connect under cover... form one building"). A brand-new
	 * Plot's door either joins a building the town already counts — another
	 * unit off a hallway a different Plot already occupies — or it starts a
	 * new one; {@link BuildingRules#group} decides which, over a small copy
	 * around the door taken here on the server thread, the same way {@link
	 * Apartments} does for the narrower same-room join test.
	 *
	 * @return null when the sign fits under the cap, the refusal otherwise
	 */
	private static String buildingCapRefusal(ServerLevel level, TownState town, BlockPos newDoor) {
		Config cfg = ModConfig.get();
		List<Pos> anchors = new ArrayList<>();
		for (PlotWorld p : town.plotWorlds.values()) {
			if (p.anchor() != null) {
				anchors.add(SnapshotReader.pos(p.anchor()));
			}
		}
		if (anchors.isEmpty()) {
			return null; // the town's first Plot always fits
		}
		WorldSnapshot snap =
				SnapshotReader.copy(level, newDoor.getX(), newDoor.getZ(), Apartments.BOX).decode();
		List<List<Pos>> withoutCandidate = new ArrayList<>();
		for (Pos a : anchors) {
			withoutCandidate.add(List.of(a));
		}
		BuildingRules.Buildings before = BuildingRules.group(cfg, snap, withoutCandidate);

		List<List<Pos>> withCandidate = new ArrayList<>(withoutCandidate);
		withCandidate.add(List.of(SnapshotReader.pos(newDoor)));
		BuildingRules.Buildings after = BuildingRules.group(cfg, snap, withCandidate);
		int candidateIndex = withCandidate.size() - 1;
		boolean joinsExisting = false;
		for (int i = 0; i < candidateIndex; i++) {
			if (after.same(candidateIndex, i)) {
				joinsExisting = true;
				break;
			}
		}
		BuildingRules.CapCheck check = BuildingRules.capCheck(cfg, town.town.tier(), before,
				joinsExisting);
		if (check.allowed()) {
			return null;
		}
		return "Building cap: this would be building " + check.count() + " of " + check.cap()
				+ " at " + tierName(town);
	}

	// ---- [Mine] -----------------------------------------------------------

	/**
	 * "{@code [Mine]} and a product name ... at a shaft mouth" (02, "Plots and
	 * signs"; 13, "Marking a mine"). Unlike a House or a Workplace, whose
	 * anchor is the entry door beside their sign, a Mine's anchor is the
	 * {@code [Mine]} sign's own block — the shaft's own door is found fresh
	 * from the sign every dawn ({@code ifybi.rules.world.Sign#door()}), not
	 * fixed here (see {@link ifybi.mod.world.Mines}).
	 */
	private static String mine(ServerLevel level, BlockPos pos, SignBlockEntity sign,
			TownState town, UUID by) {
		Config cfg = ModConfig.get();
		Tier unlockTier = Tier.of(cfg.str("mines.unlockTier"));
		if (!town.town.tier().atLeast(unlockTier)) {
			return tierName(town) + " has not unlocked the Mine; it needs " + tierName(unlockTier);
		}
		if (!town.isOwner(by)) {
			return "Only an Owner of " + town.town.name() + " can sponsor a Mine";
		}
		String wanted = jobLine(sign);
		if (wanted.isEmpty()) {
			return "Write the product on the line under [Mine]: " + productNames(cfg);
		}
		Product product;
		try {
			product = Product.of(wanted.replace(" ", ""));
		} catch (IllegalArgumentException e) {
			return "No such product '" + wanted + "'. One of: " + productNames(cfg);
		}
		String productRefusal = product.refusal(cfg);
		if (productRefusal != null) {
			return productRefusal;
		}
		BlockPos door = SnapshotReader.adjacentDoor(level, pos);
		if (door == null) {
			return "No door beside this sign; a [Mine] sign marks the shaft mouth beside the "
					+ "entrance door";
		}
		for (PlotWorld existing : town.plotWorlds.values()) {
			if (existing.signs().contains(pos)) {
				// Re-typed: "one product for the life of the mine" (13), so the
				// sign's own text is left as first written.
				return null;
			}
			if (pos.equals(existing.anchor()) || door.equals(existing.anchor())) {
				return "That door already belongs to another Plot";
			}
		}
		int sponsorMines = sponsorMines(by);
		int townMines = town.town.minePlots().size();
		MineRules.CapCheck cap = MineRules.capCheck(cfg, town.town.tier(), sponsorMines, townMines);
		if (!cap.allowed()) {
			return cap.sponsorMines() >= cap.sponsorLimit()
					? "Mine cap: this sponsor already has " + cap.sponsorLimit()
					: "Mine cap: " + tierName(town) + " allows " + cap.townLimit();
		}
		String capRefusal = buildingCapRefusal(level, town, pos);
		if (capRefusal != null) {
			return capRefusal;
		}
		UUID plotId = UUID.randomUUID();
		Plot plot = new Plot(plotId, PlotKind.MINE, JobKind.MINE_WORKER, product, null, null,
				null, null, null, null, true);
		town.town = town.town.withPlot(plot);
		town.plotWorlds.put(plotId,
				PlotWorld.mine(plotId, "Mine at " + pos.getX() + ", " + pos.getZ(), pos, by));
		Towns.markDirty(town);
		LOG.info("{}: a {} Mine was sponsored at {} by {}", town.town.name(), product.key(), pos,
				by);
		return null;
	}

	private static String productNames(Config cfg) {
		return String.join(", ", cfg.list("mines.products"));
	}

	/** This player's mines across every town on the server (13, "Cap"). */
	private static int sponsorMines(UUID player) {
		int n = 0;
		for (TownState t : Towns.all()) {
			for (PlotWorld p : t.plotWorlds.values()) {
				if (p.isMine() && player.equals(p.sponsor())) {
					n++;
				}
			}
		}
		return n;
	}

	// ---- [Treasury] and [Granary] ---------------------------------------

	private static String container(ServerLevel level, BlockPos pos, TownState town,
			boolean treasury) {
		BlockPos on = containerBeside(level, pos);
		if (on == null) {
			return treasury
					? "Put a [Treasury] sign on a chest, barrel, or shulker box"
					: "Put a [Granary] sign on a chest or barrel";
		}
		if (treasury) {
			if (town.treasury != null && !town.treasury.equals(on)) {
				return town.town.name() + " already has a Treasury at " + town.treasury.getX()
						+ ", " + town.treasury.getZ();
			}
			town.treasury = on;
		} else {
			if (town.granary != null && !town.granary.equals(on)) {
				return town.town.name() + " already has a Granary at " + town.granary.getX()
						+ ", " + town.granary.getZ();
			}
			town.granary = on;
		}
		Towns.markDirty(town);
		return null;
	}

	/**
	 * The container a container sign marks: the block it is attached to, else
	 * one beside it.
	 *
	 * <p>02 says the sign goes "on a chest, barrel, or shulker", and in vanilla
	 * a sign cannot be *on* a chest at all — a chest is not a solid support, so
	 * neither a standing sign above it nor a wall sign against it survives. The
	 * only container a sign can literally sit on is a barrel or a shulker box.
	 * So the sign attached to the wall beside the chest, or standing on the
	 * ground next to it, counts too, which is what a player who read 02 will
	 * build. Found by the M1a integration; see docs/m1/integration-notes.md.
	 */
	private static BlockPos containerBeside(ServerLevel level, BlockPos signPos) {
		BlockPos attached = SnapshotReader.attachedTo(level, signPos);
		if (Containers.at(level, attached) != null) {
			return attached;
		}
		for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
			BlockPos at = signPos.relative(d);
			if (!at.equals(attached) && Containers.at(level, at) != null) {
				return at;
			}
		}
		return null;
	}

	private static String notice(TownState town, BlockPos pos) {
		town.noticeBoard = pos;
		Towns.markDirty(town);
		return null;
	}

	// ---- [Attraction] ---------------------------------------------------

	/**
	 * "{@code [Attraction]} and a sport ... near home plate"
	 * (docs/specs/ballfield-tourism.md, "The sign"). The bases say where the
	 * field is and which way it faces, and are read once, here; writing the
	 * sign again reads them again.
	 */
	private static String attraction(ServerLevel level, BlockPos pos, SignBlockEntity sign,
			TownState town) {
		String sport = jobLine(sign);
		if (!sport.isEmpty() && !sport.equals(Attraction.BASEBALL)) {
			return "No such sport '" + sport + "'. Write baseball under [Attraction], or nothing";
		}
		for (Attraction existing : town.attractions) {
			if (!existing.sign().equals(pos)) {
				return town.town.name() + " already has a ballfield; its sign is at "
						+ existing.sign().getX() + ", " + existing.sign().getZ();
			}
		}
		Diamond diamond = Diamond.find(carpets(level, pos), SnapshotReader.pos(pos));
		if (diamond == null) {
			// A rewritten sign that no longer finds a field is cleared, so it
			// must not go on marking the old one.
			forgetAttraction(town, pos);
			return "No diamond here. Stand the sign within " + Diamond.SIGN_REACH
					+ " blocks of home plate; the bases are four white carpets in a level square, "
					+ Diamond.MIN_SIDE + " to " + Diamond.MAX_SIDE + " blocks apart";
		}
		for (Pos base : diamond.bases()) {
			if (Towns.at(level, base.x(), base.z()) != town) {
				forgetAttraction(town, pos);
				return "The base at " + base.text() + " is outside " + town.town.name()
						+ "'s claim";
			}
		}
		town.attractions.removeIf(existing -> existing.sign().equals(pos));
		town.attractions.add(new Attraction(pos, Attraction.BASEBALL, diamond));
		Towns.markDirty(town);
		LOG.info("{}: a ballfield with home plate at {} was marked", town.town.name(),
				diamond.home());
		return null;
	}

	/** Every white carpet that could be a base of the field this sign marks. */
	private static Set<Pos> carpets(ServerLevel level, BlockPos sign) {
		int reach = Diamond.SIGN_REACH + Diamond.MAX_SIDE;
		Set<Pos> found = new HashSet<>();
		for (BlockPos at : BlockPos.betweenClosed(sign.offset(-reach, -2, -reach),
				sign.offset(reach, 2, reach))) {
			if (level.isLoaded(at) && level.getBlockState(at).is(Blocks.WHITE_CARPET)) {
				found.add(SnapshotReader.pos(at));
			}
		}
		return found;
	}

	/** The sign is gone, however it went; the Visitors leave with it. */
	public static void forgetAttraction(TownState town, BlockPos sign) {
		if (town.attractions.removeIf(existing -> existing.sign().equals(sign))) {
			Towns.markDirty(town);
			LOG.info("{}: the ballfield's sign is gone; so is the Attraction", town.town.name());
		}
	}

	// ---- removal --------------------------------------------------------

	/**
	 * "Removing a Plot's last sign removes the Plot; if it was certified and
	 * leased, the Lease ends at the next dawn and the Household leaves."
	 */
	public static void onSignBroken(ServerLevel level, BlockPos pos) {
		TownState town = Towns.at(level, pos);
		if (town == null) {
			return;
		}
		if (pos.equals(town.noticeBoard)) {
			town.noticeBoard = null;
			Towns.markDirty(town);
		}
		forgetAttraction(town, pos);
		for (PlotWorld plot : List.copyOf(town.plotWorlds.values())) {
			if (!plot.signs().contains(pos)) {
				continue;
			}
			List<BlockPos> left = new ArrayList<>(plot.signs());
			left.remove(pos);
			if (left.isEmpty()) {
				town.plotWorlds.remove(plot.plotId());
				town.town = town.town.withPlots(without(town, plot.plotId()));
				LOG.info("{}: the last sign of a Plot was removed; the Plot is gone",
						town.town.name());
			} else {
				town.plotWorlds.put(plot.plotId(), plot.withSigns(left));
			}
			Towns.markDirty(town);
		}
	}

	private static java.util.Map<UUID, Plot> without(TownState town, UUID plotId) {
		java.util.Map<UUID, Plot> plots = new java.util.LinkedHashMap<>(town.town.plots());
		plots.remove(plotId);
		return plots;
	}

	// ---- inspection requests --------------------------------------------

	/**
	 * A right click on a Plot sign queues an inspection for the next dawn
	 * (docs/mechanics/02, "Requesting an inspection").
	 */
	public static boolean requestInspection(ServerLevel level, BlockPos signPos, ServerPlayer by) {
		TownState town = Towns.at(level, signPos);
		if (town == null || !town.isMember(by.getUUID())) {
			return false;
		}
		for (PlotWorld plot : town.plotWorlds.values()) {
			if (!plot.signs().contains(signPos)) {
				continue;
			}
			// The same cooldown the command path uses, and for the same
			// reason: one *request* per Plot per day (04), not one look
			// (WorldTownAccess.requestInspection).
			if (plot.inspectionRequested()) {
				by.sendSystemMessage(Component.literal(
						"That Plot was inspected today; one request per Plot per day"));
				return true;
			}
			town.plotWorlds.put(plot.plotId(), plot.requested(by.getUUID()));
			Towns.markDirty(town);
			by.sendSystemMessage(Component.literal("The Inspector will call at dawn"));
			return true;
		}
		return false;
	}

	/** Is this block a sign that marks a Plot, a container, a field, or the Notice Board? */
	public static boolean isModSign(ServerLevel level, BlockPos pos) {
		TownState town = Towns.at(level, pos);
		if (town == null) {
			return false;
		}
		if (pos.equals(town.noticeBoard)
				|| town.attractions.stream().anyMatch(a -> a.sign().equals(pos))) {
			return true;
		}
		for (PlotWorld plot : town.plotWorlds.values()) {
			if (plot.signs().contains(pos)) {
				return true;
			}
		}
		BlockPos on = SnapshotReader.attachedTo(level, pos);
		return on.equals(town.treasury) || on.equals(town.granary);
	}

	// ---- text -----------------------------------------------------------

	public static String header(SignBlockEntity sign) {
		for (Component line : sign.getFrontText().getMessages(false)) {
			String text = line(line).toLowerCase(Locale.ROOT);
			if (!text.isEmpty()) {
				return text;
			}
		}
		return "";
	}

	/**
	 * One line of a sign as the player sees it.
	 *
	 * <p>The stripped quotes are not paranoia. A sign written by a player holds
	 * a parsed component; a sign placed by a {@link
	 * net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate}
	 * — which is how {@code /ifybi debug stamp} builds a town — arrives with the
	 * stored NBT's JSON quoting still around it, so the same sign reads
	 * {@code [House]} one way and {@code "[House]"} the other. Found by the M1a
	 * integration; see docs/m1/integration-notes.md.
	 */
	static String line(Component component) {
		String text = component == null ? "" : component.getString().trim();
		if (text.length() >= 2 && text.startsWith("\"") && text.endsWith("\"")) {
			text = text.substring(1, text.length() - 1).trim();
		}
		return text;
	}

	private static void clear(ServerLevel level, BlockPos pos, SignBlockEntity sign) {
		sign.updateText(text -> {
			var out = text;
			for (int i = 0; i < 4; i++) {
				out = out.setMessage(i, Component.empty());
			}
			return out;
		}, true);
		BlockState state = level.getBlockState(pos);
		level.sendBlockUpdated(pos, state, state, net.minecraft.world.level.block.Block.UPDATE_ALL);
	}
}
