package ifybi.mod.integration;

import ifybi.mod.dawn.DawnLoop;
import ifybi.mod.dawn.TownDawn;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.PlotReport;
import ifybi.mod.state.PlotWorld;
import ifybi.mod.state.TownState;
import ifybi.mod.state.Towns;
import ifybi.mod.ui.Lang;
import ifybi.mod.ui.MemberRole;
import ifybi.mod.ui.Money;
import ifybi.mod.ui.Screens;
import ifybi.mod.ui.Surfaces;
import ifybi.mod.ui.Templates;
import ifybi.mod.ui.TownAccess;
import ifybi.mod.ui.TownAccess.AttractionLine;
import ifybi.mod.ui.TownAccess.BuildingCount;
import ifybi.mod.ui.TownAccess.Fee;
import ifybi.mod.ui.TownAccess.LinkInfo;
import ifybi.mod.ui.TownAccess.MineInfo;
import ifybi.mod.ui.TownAccess.Need;
import ifybi.mod.ui.TownAccess.NeedPenalty;
import ifybi.mod.ui.TownAccess.NoticeLine;
import ifybi.mod.ui.TownAccess.Requirement;
import ifybi.mod.ui.TownAccess.WorkplaceInfo;
import ifybi.mod.visitor.Visitors;
import ifybi.mod.world.ClaimEntryEvents;
import ifybi.mod.world.Containers;
import ifybi.mod.world.Leases;
import ifybi.mod.world.TownHall;
import ifybi.mod.world.Wages;
import ifybi.rules.Config;
import ifybi.rules.agent.AgentRules;
import ifybi.rules.domain.Appraisal;
import ifybi.rules.domain.Certification;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Lease;
import ifybi.rules.domain.Link;
import ifybi.rules.domain.NeedLevel;
import ifybi.rules.domain.Notice;
import ifybi.rules.domain.OreMine;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.PlotKind;
import ifybi.rules.domain.Product;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Resident;
import ifybi.rules.domain.Review;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import ifybi.rules.economy.Economy;
import ifybi.rules.inspector.RentRules;
import ifybi.rules.market.MarketRules;
import ifybi.rules.mines.MineRules;
import ifybi.rules.needs.NeedsRules;
import ifybi.rules.residents.ArrivalRules;
import ifybi.rules.residents.HouseholdRules;
import ifybi.rules.residents.JobRules;
import ifybi.rules.structures.WorkplaceSpec;
import ifybi.rules.tiers.TierRules;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link TownAccess} over the world half: the real one.
 *
 * <p>Every answer here comes from {@link Towns} and the rules' own code, and
 * every mutation goes through the class that owns that rule —
 * {@link Leases} prices and evicts, {@link TownHall} dissolves,
 * {@link DawnLoop} runs a dawn, {@link Stamping} stamps, {@link AgentRules}
 * books and posts an Appraisal. Nothing in this class decides a rule; it is the
 * seam docs/m1/ui-notes.md asked the world half to fill, and it replaced
 * {@code FakeTownAccess} at M1a's integration.
 *
 * <p>Prices are marks per day everywhere in the interface, exactly as the rules
 * hold them; {@link Money} converts at the edge and nothing else may.
 */
public final class WorldTownAccess implements TownAccess {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/world");

	/** How long the arrival boss bar runs, in seconds ([11], Surfaces). */
	private static final int ARRIVAL_SECONDS = 10;

	public WorldTownAccess() {
	}

	// =====================================================================
	// Finding a Town, a Plot, a Member
	// =====================================================================

	@Override
	public Optional<Town> townAt(ServerLevel level, BlockPos pos) {
		return Optional.ofNullable(Towns.at(level, pos)).map(t -> t.town);
	}

	/**
	 * The town a player means when they name none. <b>Deterministic, in this
	 * order</b> (docs/m1b/ui-notes.md, finding 1: with two towns on a server the
	 * old "the first one they are a member of" opened the wrong screen):
	 *
	 * <ol>
	 * <li>the Claim they are standing in — a member of two towns who walks into
	 *     one of them means that one, and someone standing in a town they are
	 *     not a member of gets its read-only screens, because every button is
	 *     gated on their {@link MemberRole} and they have none here;
	 * <li>else the Claim they most recently stood in, if they are still a member
	 *     of it. Session memory ({@link ClaimEntryEvents#lastStoodIn}): a player
	 *     who walks out of their town and opens {@code /town} means the town
	 *     they just left;
	 * <li>else the town they founded, oldest first;
	 * <li>else the town they joined, oldest first.
	 * </ol>
	 *
	 * <p>"Oldest" is the Town's own {@code foundedOn}, ties broken by id. The
	 * mod records no join day, so the oldest town is what "the first one they
	 * joined" can honestly mean, and unlike the Player index's order it does not
	 * move when a town is re-indexed.
	 */
	@Override
	public Optional<Town> townOf(ServerPlayer player) {
		TownState standing = player.level() instanceof ServerLevel level
				? Towns.at(level, player.blockPosition())
				: null;

		if (standing != null) {
			return Optional.of(standing.town);
		}

		TownState last = ClaimEntryEvents.lastStoodIn(player);

		if (last != null && last.isMember(player.getUUID())) {
			return Optional.of(last.town);
		}

		List<TownState> mine = new ArrayList<>();

		for (UUID id : Towns.townsOf(player.getUUID())) {
			TownState town = Towns.get(id);

			if (town != null && town.town != null) {
				mine.add(town);
			}
		}

		mine.sort(Comparator.comparingInt((TownState t) -> t.town.foundedOn())
				.thenComparing(t -> t.id));

		for (TownState town : mine) {
			if (town.isFounder(player.getUUID())) {
				return Optional.of(town.town);
			}
		}

		return mine.isEmpty() ? Optional.empty() : Optional.of(mine.get(0).town);
	}

	@Override
	public Optional<Town> townNamed(String name) {
		for (TownState town : Towns.all()) {
			if (town.town.name().equalsIgnoreCase(name)) {
				return Optional.of(town.town);
			}
		}

		return Optional.empty();
	}

	@Override
	public List<Town> towns() {
		return Towns.all().stream().map(t -> t.town).toList();
	}

	@Override
	public Optional<PlotRef> plotAtSign(ServerLevel level, BlockPos pos) {
		if (!(level.getBlockEntity(pos) instanceof SignBlockEntity)) {
			return Optional.empty();
		}

		TownState state = Towns.at(level, pos);

		if (state == null) {
			return Optional.empty();
		}

		for (PlotWorld plot : state.plotWorlds.values()) {
			if (plot.signs().contains(pos)) {
				return ref(state, plot);
			}
		}

		return Optional.empty();
	}

	@Override
	public boolean isTownHall(ServerLevel level, BlockPos pos) {
		return Towns.hallAt(level, pos) != null;
	}

	@Override
	public List<PlotRef> plots(Town town) {
		TownState state = state(town);
		List<PlotRef> out = new ArrayList<>();

		if (state == null) {
			return out;
		}

		// Driven by the PlotWorlds, which is what excludes M1a's placeholder
		// Workplace: it has no sign and no PlotWorld, so no screen ever shows it
		// (docs/m1/world-notes.md, resolution 9).
		for (PlotWorld plot : state.plotWorlds.values()) {
			ref(state, plot).ifPresent(out::add);
		}

		return out;
	}

	@Override
	public Optional<PlotRef> plot(Town town, String idOrName) {
		for (PlotRef ref : plots(town)) {
			if (ref.id().toString().equalsIgnoreCase(idOrName)
					|| ref.name().equalsIgnoreCase(idOrName)) {
				return Optional.of(ref);
			}
		}

		return Optional.empty();
	}

	@Override
	public DyeColor bannerColour(Town town) {
		TownState state = state(town);

		if (state == null || state.emblem == null) {
			return DyeColor.WHITE;
		}

		// "minecraft:light_blue_banner" -> light_blue; a decorated emblem
		// carries its pattern layers after a "|" (ifybi.mod.world.Emblem#key),
		// which the base-colour item id never has.
		String id = state.emblem.split("\\|", 2)[0];
		int colon = id.indexOf(':');
		String name = (colon < 0 ? id : id.substring(colon + 1)).toLowerCase(Locale.ROOT);

		if (name.endsWith("_banner")) {
			name = name.substring(0, name.length() - "_banner".length());
		}

		return DyeColor.byName(name, DyeColor.WHITE);
	}

	@Override
	public int today(Town town) {
		return town.lastDawn();
	}

	// =====================================================================
	// Members
	// =====================================================================

	@Override
	public List<Member> members(Town town) {
		TownState state = state(town);
		List<Member> out = new ArrayList<>();

		if (state == null) {
			return out;
		}

		if (state.founder != null) {
			out.add(member(state.founder, MemberRole.FOUNDER));
		}

		for (UUID owner : state.owners) {
			out.add(member(owner, MemberRole.OWNER));
		}

		for (UUID plain : state.members) {
			out.add(member(plain, MemberRole.MEMBER));
		}

		return out;
	}

	@Override
	public Optional<MemberRole> roleOf(Town town, UUID player) {
		TownState state = state(town);

		if (state == null) {
			return Optional.empty();
		}

		if (state.isFounder(player)) {
			return Optional.of(MemberRole.FOUNDER);
		}

		if (state.owners.contains(player)) {
			return Optional.of(MemberRole.OWNER);
		}

		return state.members.contains(player)
				? Optional.of(MemberRole.MEMBER)
				: Optional.empty();
	}

	private Member member(UUID id, MemberRole role) {
		MinecraftServer server = Towns.server();
		ServerPlayer online = server == null ? null : server.getPlayerList().getPlayer(id);

		if (online != null) {
			return new Member(id, online.getGameProfile().getName(), role, true);
		}

		String name = server == null
				? id.toString()
				: server.getProfileCache().get(id).map(p -> p.getName()).orElse(id.toString());

		return new Member(id, name, role, false);
	}

	// =====================================================================
	// What an owner does
	// =====================================================================

	@Override
	public Outcome setPrice(ServerPlayer by, Town town, PlotRef ref, double marksPerDay) {
		TownState state = state(town);

		if (state == null) {
			return gone();
		}

		Lease before = ref.plot().lease();
		boolean queued = before != null && before.held();
		String refusal = Leases.setPrice(state, ref.id(), marksPerDay);

		if (refusal != null) {
			return Outcome.fail(Component.literal(refusal));
		}

		Plot after = state.town.plots().get(ref.id());
		Lease lease = after.lease();
		double shown = queued && lease.queuedPrice() != null ? lease.queuedPrice() : lease.price();

		return Outcome.ok(Lang.text(
				queued ? "ifybi.cmd.rentqueued" : "ifybi.cmd.rentset",
				ref.name(),
				Money.perWeekText(ModConfig.get(), shown)));
	}

	@Override
	public Outcome requestInspection(ServerPlayer by, Town town, PlotRef ref) {
		TownState state = state(town);

		if (state == null) {
			return gone();
		}

		PlotWorld plot = state.plotWorlds.get(ref.id());

		if (plot == null) {
			return Outcome.fail(Lang.text("ifybi.cmd.noplot", ref.name(), town.name()));
		}

		// "There is a cooldown: one request per Plot per day" (04): one
		// *request*, not one inspection. This used to refuse whenever the Plot
		// had been looked at on the last dawn at all — which the routine dawn
		// does for every Plot in a town whose Claim changed since the dawn
		// before, and a town with a working mine changes every single dawn as
		// its own sweep turns ore to stone. In such a town nobody could ever
		// ask for a report again (found by the M3 screens walk against a live
		// mine town, docs/m3/integration-notes.md, "Close"). The request flag
		// is the cooldown: the dawn clears it when the Inspector calls, so a
		// standing request refuses a second one and the next dawn opens it
		// again.
		if (plot.inspectionRequested()) {
			return Outcome.fail(Lang.text("ifybi.cmd.inspect.today", ref.name()));
		}

		state.plotWorlds.put(plot.plotId(), plot.requested(by.getUUID()));
		Towns.markDirty(state);
		// [11], Surfaces: the boss bar counts the official in. The walk is
		// theater — the check happens at dawn — but it is the surface [11]
		// promises and the M0 spike proved reaches Bedrock.
		Surfaces.arrival(List.of(by), "ifybi.bossbar.inspector", ARRIVAL_SECONDS);

		return Outcome.ok(Lang.text("ifybi.cmd.inspect.queued", ref.name()));
	}

	@Override
	public Outcome requestAppraisal(ServerPlayer by, Town town, PlotRef ref) {
		TownState state = state(town);

		if (state == null) {
			return gone();
		}

		Config config = ModConfig.get();
		Plot plot = state.town.plots().get(ref.id());

		if (plot == null || !plot.isHouse()) {
			return Outcome.fail(Lang.text("ifybi.cmd.notahouse", ref.name()));
		}

		if (plot.appraisal() == null) {
			return Outcome.fail(Lang.text("ifybi.cmd.notcertified", ref.name()));
		}

		int today = state.town.lastDawn();
		// 14, "Later visits": the owner requests one once the interval has
		// passed, and the Agent is booked agent.arrivalDays out.
		Appraisal booked = AgentRules.bookIfDue(config, plot.appraisal(), today, false, true);

		if (booked == plot.appraisal() || booked.bookedFor() == null) {
			return Outcome.fail(Lang.text("ifybi.plot.appraisal.wait",
					Screens.appraisalDaysLeft(config, plot, today)));
		}

		state.town = state.town.withPlot(plot.withAppraisal(booked));
		Towns.markDirty(state);
		Surfaces.arrival(List.of(by), "ifybi.bossbar.agent", ARRIVAL_SECONDS);

		return Outcome.ok(Lang.text("ifybi.cmd.appraisal.booked",
				ref.name(), booked.bookedFor() - today));
	}

	@Override
	public Outcome evict(ServerPlayer by, Town town, PlotRef ref) {
		TownState state = state(town);

		if (state == null) {
			return gone();
		}

		Plot plot = state.town.plots().get(ref.id());

		if (plot == null || plot.lease() == null || !plot.lease().held()) {
			return Outcome.fail(Lang.text("ifybi.cmd.notheld", ref.name()));
		}

		ServerLevel level = DawnLoop.levelOf(by.getServer(), state);

		if (level == null) {
			return gone();
		}

		String refusal = Leases.evict(level, state, ref.id());

		return refusal == null
				? Outcome.ok(Lang.text("ifybi.cmd.evicted", ref.name()))
				: Outcome.fail(Component.literal(refusal));
	}

	@Override
	public Outcome dissolve(ServerPlayer by, Town town) {
		TownState state = state(town);

		if (state == null) {
			return gone();
		}

		int grace = TownHall.beginGrace(state);
		LOG.info("{}: {} started the dissolution grace; it ends on day {}",
				state.town.name(), by.getGameProfile().getName(), state.dissolveOn);

		return Outcome.ok(Lang.text("ifybi.cmd.dissolving", state.town.name(), grace));
	}

	@Override
	public Outcome invite(ServerPlayer by, Town town, String playerName) {
		TownState state = state(town);

		if (state == null) {
			return gone();
		}

		UUID id = resolve(by.getServer(), playerName);

		if (id == null) {
			return Outcome.fail(Lang.text("ifybi.cmd.noplayer", playerName));
		}

		if (state.isMember(id)) {
			return Outcome.fail(Lang.text("ifybi.cmd.alreadyamember", playerName,
					state.town.name()));
		}

		int cap = ModConfig.get().i("towns.rolesPerPlayer");

		if (Towns.townsOf(id).size() >= cap) {
			return Outcome.fail(Lang.text("ifybi.cmd.rolecap", playerName, cap));
		}

		state.members.add(id);
		Towns.reindex(state);
		Towns.markDirty(state);
		notify(by.getServer(), id,
				Lang.text("ifybi.cmd.invited.you", state.town.name()));

		return Outcome.ok(Lang.text("ifybi.cmd.invited", playerName, state.town.name()));
	}

	@Override
	public Outcome removeMember(ServerPlayer by, Town town, UUID memberId) {
		TownState state = state(town);

		if (state == null) {
			return gone();
		}

		if (state.isFounder(memberId)) {
			// 02, Members: nobody removes the Founder; the role is transferred.
			return Outcome.fail(Lang.text("ifybi.cmd.cannotremovefounder"));
		}

		String name = member(memberId, MemberRole.MEMBER).name();
		boolean removed = state.owners.remove(memberId) | state.members.remove(memberId);

		if (!removed) {
			return Outcome.fail(Lang.text("ifybi.cmd.nomember"));
		}

		Towns.reindex(state);
		Towns.markDirty(state);

		// "Removing an Owner or Member ends nothing they built; Plots and Leases
		// belong to the town" (02), so nothing else changes.
		return Outcome.ok(Lang.text("ifybi.cmd.removed", name, state.town.name()));
	}

	@Override
	public Outcome setRole(ServerPlayer by, Town town, UUID memberId, MemberRole role) {
		TownState state = state(town);

		if (state == null) {
			return gone();
		}

		if (state.isFounder(memberId)) {
			return Outcome.fail(Lang.text("ifybi.cmd.cannotdemotefounder"));
		}

		if (!state.owners.contains(memberId) && !state.members.contains(memberId)) {
			return Outcome.fail(Lang.text("ifybi.cmd.nomember"));
		}

		state.owners.remove(memberId);
		state.members.remove(memberId);

		if (role == MemberRole.OWNER || role == MemberRole.FOUNDER) {
			state.owners.add(memberId);
		} else {
			state.members.add(memberId);
		}

		Towns.markDirty(state);
		String name = member(memberId, role).name();

		return Outcome.ok(Lang.text("ifybi.cmd.roleset", name, Screens.roleName(role)));
	}

	@Override
	public Outcome transferFounder(ServerPlayer by, Town town, UUID memberId) {
		TownState state = state(town);

		if (state == null) {
			return gone();
		}

		if (!state.isMember(memberId) || state.isFounder(memberId)) {
			return Outcome.fail(Lang.text("ifybi.cmd.nomember"));
		}

		UUID wasFounder = state.founder;
		state.owners.remove(memberId);
		state.members.remove(memberId);
		state.founder = memberId;

		if (wasFounder != null && !state.owners.contains(wasFounder)) {
			state.owners.add(wasFounder);
		}

		state.founderLastSeen = System.currentTimeMillis();
		Towns.reindex(state);
		Towns.markDirty(state);

		String name = member(memberId, MemberRole.FOUNDER).name();
		LOG.info("{}: the Founder role passed to {}", state.town.name(), name);

		return Outcome.ok(Lang.text("ifybi.cmd.founderset", name, state.town.name()));
	}

	// =====================================================================
	// Reports and the market
	// =====================================================================

	@Override
	public Optional<Report> lastReport(Town town, PlotRef ref) {
		TownState state = state(town);

		if (state == null) {
			return Optional.empty();
		}

		PlotReport report = state.reports.get(ref.id());

		return report == null
				? Optional.empty()
				: Optional.of(Reports.toUi(state, state.plotWorlds.get(ref.id()), report));
	}

	@Override
	public List<MarketRow> openLeases() {
		Config config = ModConfig.get();
		List<MarketRow> rows = new ArrayList<>();

		for (TownState state : Towns.all()) {
			for (Plot plot : state.town.housePlots()) {
				Lease lease = plot.lease();

				if (lease == null || lease.held() || !plot.certified()
						|| !AgentRules.canTakeHousehold(plot)) {
					continue;
				}

				PlotWorld world = state.plotWorlds.get(plot.id());
				rows.add(new MarketRow(plot.id(),
						state.town.name(),
						world == null ? Lang.raw("ifybi.plotkind.house") : world.name(),
						state.town.tier(),
						plot.grade(),
						appeal(config, plot),
						plot.capacity(),
						lease.price(),
						// The town's own Desirability, so the screen can weigh a
						// row exactly as an arriving Household does (05).
						ArrivalRules.desirability(config, state.town)));
			}
		}

		return rows;
	}

	// =====================================================================
	// M1b: Needs, notices, Jobs, Workplaces and the Notice Board
	//
	// Every method in this block is on the seam docs/m1b/ui-notes.md describes.
	// All of them now read the world half: the Safety terms the dawn measured,
	// the Certification's two Grades and the count behind them, and the wage
	// the dawn's payroll charges. Nothing here is a placeholder any more
	// (docs/m1b/integration-notes.md, phase two).
	// =====================================================================

	/**
	 * "the single largest penalty on each, in words" ([07], "Monitoring").
	 *
	 * <p>Safety's is the world's alone: only the dawn — or the hourly
	 * {@link ifybi.mod.dawn.SafetyClock} — walks the snapshot that knows which
	 * of the five terms of the sum is biggest and which block produced it, so
	 * {@link ifybi.mod.world.Safety#worst} writes the sentence and the Town
	 * carries it ({@code TownState.safetyPenalty}). Provisions and Shelter are
	 * arithmetic over the Town the screens already hold, and are worked out
	 * here; both name a block, because a player told "Shelter is low" and not
	 * where cannot act on it (PRD N3).
	 */
	@Override
	public List<NeedPenalty> needPenalties(Town town) {
		Config config = ModConfig.get();
		TownState state = state(town);
		List<NeedPenalty> out = new ArrayList<>();

		if (NeedsRules.safetyLevel(config, town.needs().safety()) != NeedLevel.GREEN
				&& state != null && !state.safetyPenalty.isBlank()) {
			out.add(new NeedPenalty(Need.SAFETY, state.safetyPenalty));
		}

		double days = NeedsRules.provisionsDays(config, town);

		if (NeedsRules.provisionsLevel(config, days) != NeedLevel.GREEN) {
			BlockPos granary = state == null ? null : state.granary;
			out.add(new NeedPenalty(Need.PROVISIONS, granary == null
					? Lang.raw("ifybi.needpenalty.provisions", Math.round(days))
					: Lang.raw("ifybi.needpenalty.provisions.at", at(granary),
							Math.round(days))));
		}

		if (NeedsRules.shelterLevel(config, town.needs().shelter()) != NeedLevel.GREEN) {
			int unsheltered = 0;
			BlockPos first = null;

			// Shelter is "the share of Residents whose Lease is certified and
			// not under notice" (07), so a let House that is uncertified or
			// under notice is what pulled it down — and the first one, in the
			// Plot order the screens list, is the one to name.
			for (Plot plot : town.housePlots()) {
				Lease lease = plot.lease();

				if (lease == null || !lease.held()) {
					continue;
				}

				boolean noticed = plot.notice() != null && plot.notice().active(town.lastDawn());

				if (!plot.certified() || noticed) {
					unsheltered++;
					PlotWorld world = state == null ? null : state.plotWorlds.get(plot.id());

					if (first == null && world != null) {
						first = world.anchor();
					}
				}
			}

			out.add(new NeedPenalty(Need.SHELTER, first == null
					? Lang.raw("ifybi.needpenalty.shelter", unsheltered)
					: Lang.raw("ifybi.needpenalty.shelter.at", unsheltered, at(first))));
		}

		return out;
	}

	@Override
	public List<AttractionLine> attractions(Town town) {
		TownState state = state(town);
		ServerLevel level = state == null ? null : DawnLoop.levelOf(Towns.server(), state);
		if (level == null) {
			return List.of();
		}
		return state.attractions.stream().map(marked -> {
			Visitors.Report report = Visitors.report(level, state.id, marked.diamond());
			String text = switch (report.state()) {
				case OPEN -> report.count() == 0 ? Lang.raw("ifybi.town.field.empty")
						: Lang.raw("ifybi.town.field.open", report.count());
				case LEAVING -> Lang.raw("ifybi.town.field.leaving");
				case NIGHT -> Lang.raw("ifybi.town.field.night");
				case UNSEEN -> Lang.raw("ifybi.town.field.unseen");
				case BASE_MISSING -> Lang.raw("ifybi.town.field.missing",
						Lang.raw("ifybi.town.field.base." + report.base()), at(report.where()));
				case BASE_OUTSIDE -> Lang.raw("ifybi.town.field.outside",
						Lang.raw("ifybi.town.field.base." + report.base()), at(report.where()));
			};
			return new AttractionLine(report.broken(), text);
		}).toList();
	}

	@Override
	public List<NoticeLine> notices(Town town) {
		TownState state = state(town);
		List<NoticeLine> out = new ArrayList<>();

		for (Notice notice : town.notices()) {
			if (!notice.active(town.lastDawn())) {
				continue;
			}

			// The rules hold a Plot id and no geometry (ADR-0005); the position
			// a player needs is that Plot's sign, which is the reader's.
			PlotWorld plot = state == null || notice.plot() == null
					? null
					: state.plotWorlds.get(notice.plot());
			String position = plot == null || plot.anchor() == null ? "" : at(plot.anchor());
			out.add(new NoticeLine(notice.text(), position, notice.issuedOn()));
		}

		return out;
	}

	@Override
	public Employment employment(Town town) {
		Config config = ModConfig.get();
		int today = town.lastDawn();
		int total = 0;

		for (Plot plot : town.plots().values()) {
			if (!employable(config, town, plot, today)) {
				continue;
			}

			total += plot.capacity();
		}

		int taken = 0;

		for (Resident resident : town.workers()) {
			if (resident.workplace() == null) {
				continue;
			}

			Plot at = town.plots().get(resident.workplace());

			if (at != null && employable(config, town, at, today)) {
				taken++;
			}
		}

		return new Employment(
				Math.max(0, total - taken),
				total,
				HouseholdRules.freeSchoolPlaces(config, town),
				HouseholdRules.schoolPlaces(config, town),
				town.children().size());
	}

	/**
	 * A Workplace a Resident could actually be hired at today: certified, not
	 * under notice, road-connected, and its Job unlocked by the Tier (06,
	 * "Jobs").
	 *
	 * <p>M1a's invisible placeholder Workplace used to be excluded here by name.
	 * It is gone with {@code ifybi.mod.world.Placeholders}: every Workplace a
	 * town holds is now one a player marked with a {@code [Work]} or
	 * {@code [School]} sign, so there is nothing left to hide from the count.
	 */
	private static boolean employable(Config config, Town town, Plot plot, int today) {
		return plot.employs()
				&& plot.job() != null
				&& plot.operating(today)
				&& plot.connected()
				&& JobRules.unlocked(config, plot.job(), town.tier());
	}

	@Override
	public Optional<WorkplaceInfo> workplace(Town town, PlotRef ref) {
		Plot plot = ref.plot();

		if (!plot.employs() || plot.job() == null) {
			return Optional.empty();
		}

		Config config = ModConfig.get();
		TownState state = state(town);
		int today = town.lastDawn();
		int workers = 0;
		int children = 0;

		for (Resident resident : town.residents().values()) {
			if (!ref.id().equals(resident.workplace())) {
				continue;
			}

			if (resident.isChild()) {
				children++;
			} else {
				workers++;
			}
		}

		// [03], "Grade and capacity": a Workplace is graded on its building and
		// its work area separately and the Grade is the lower — "a Grade 5 field
		// behind a shack is a Grade 2 farm". Both halves ride on the
		// Certification the Inspector stamped (Certification.graded); a Plot
		// stamped before M1b, or by a scenario, has only the one number and says
		// so by repeating it.
		Certification cert = plot.certification();
		int buildingGrade = cert != null && cert.graded() ? cert.buildingGrade() : plot.grade();
		int areaGrade = cert != null && cert.graded() ? cert.areaGrade() : plot.grade();
		String area = areaText(config, state, plot);

		Range wageRange = Wages.range(state, plot);
		double best = 0;
		String bestName = "";

		for (Plot other : town.plots().values()) {
			if (other.id().equals(plot.id())
					|| !employable(config, town, other, today)
					|| workersAt(town, other.id()) >= other.capacity()) {
				continue;
			}

			double attraction = JobRules.attraction(config, other);

			if (attraction > best) {
				best = attraction;
				PlotWorld world = state == null ? null : state.plotWorlds.get(other.id());
				bestName = world == null
						? Screens.jobName(other.job())
						: world.name();
			}
		}

		return Optional.of(new WorkplaceInfo(
				plot.job(),
				buildingGrade,
				areaGrade,
				plot.grade(),
				plot.capacity(),
				workers,
				area,
				wageRange,
				plot.effectiveWage(),
				JobRules.attraction(config, plot),
				best,
				bestName,
				plot.isSchool() ? workers : 0,
				plot.isSchool() ? workers * config.i("school.classSize") : 0,
				children));
	}

	/**
	 * The work area in words: "101 hydrated farmland with a crop in the yard".
	 *
	 * <p>The screen cannot write this itself — [03] counts a different thing for
	 * every Job and puts it in a different place — so the world composes the
	 * Job's own noun ({@link WorkplaceSpec#countedName}) with the number the last
	 * inspection counted ({@link PlotReport#areaCount}) and with where that Job's
	 * area is: a yard, a radius, or the building.
	 */
	private static String areaText(Config config, TownState state, Plot plot) {
		WorkplaceSpec spec = plot.job() == null ? null : WorkplaceSpec.of(plot.job());
		PlotReport report = state == null ? null : state.reports.get(plot.id());

		if (spec == null || report == null || report.areaCount() == null) {
			// No checklist for this Job yet (a mine, until M3), or no inspection
			// has counted anything on this Plot.
			return Lang.raw("ifybi.plot.work.area.uncounted");
		}

		return switch (spec.area()) {
			case YARD -> Lang.raw("ifybi.plot.work.area.yard",
					report.areaCount(), spec.countedName());
			case RADIUS -> Lang.raw("ifybi.plot.work.area.radius",
					report.areaCount(), spec.countedName(), spec.radius(config));
			case BUILDING -> Lang.raw("ifybi.plot.work.area.building",
					report.areaCount(), spec.countedName());
		};
	}

	private static int workersAt(Town town, UUID plot) {
		int out = 0;

		for (Resident resident : town.workers()) {
			if (plot.equals(resident.workplace())) {
				out++;
			}
		}

		return out;
	}

	/**
	 * The owner's Wage, through the one class that owns the rule
	 * ({@link Wages}), exactly as {@link #setPrice} goes through {@link Leases}.
	 *
	 * <p>What the number then does is the dawn's: {@code EconomyRules.payroll}
	 * charges it against the ledger and the Treasury together the dawn after it
	 * is set, and a worker it cannot pay quits on the third unpaid dawn (13,
	 * "Payroll"). The screens do not have to know that; they only have to say
	 * what was set.
	 */
	@Override
	public Outcome setWage(ServerPlayer by, Town town, PlotRef ref, double marksPerDay) {
		TownState state = state(town);

		if (state == null) {
			return gone();
		}

		Plot plot = state.town.plots().get(ref.id());

		if (plot == null || !plot.employs()) {
			return Outcome.fail(Lang.text("ifybi.cmd.notaworkplace", ref.name()));
		}

		if (plot.job() != null && plot.job().worldPaid()) {
			return Outcome.fail(Lang.text("ifybi.cmd.notownerpaid", ref.name()));
		}

		String refusal = Wages.setWage(state, ref.id(), marksPerDay);

		if (refusal != null) {
			return Outcome.fail(Component.literal(refusal));
		}

		return Outcome.ok(Lang.text("ifybi.cmd.wageset", ref.name(),
				Money.perWeekText(ModConfig.get(),
						state.town.plots().get(ref.id()).effectiveWage())));
	}

	// =====================================================================
	// The Mine screen (13, 15, 11).
	//
	// mine(Plot) and setMineWage(...) take a Plot directly — no Town, no
	// PlotRef — exactly as TownAccess declares them: a [Mine] sign hands the
	// screen a Plot, and every number the Mine screen shows either lives on
	// that Plot's own OreMine and Certification already, or is derived from
	// them by ifybi.rules.mines.MineRules and ifybi.rules.economy.Economy.
	//
	// The Tier and the worker count come from the live TownState when one can
	// be found for this Plot's id (stateForPlot) — real data, not guessed —
	// and fall back to Economy.mineUnlockTier(cfg) (Village, where mines
	// unlock) and 0 workers only when no Town holds this Plot yet, which is
	// every Plot built by a scenario or a unit test rather than a live dawn
	// loop. The Output/Supplies chests are read the same way: the positions
	// TownDawn.inspectMine's last check found, carried onto the Plot's own
	// PlotWorld by DawnLoop.finish (docs/m3/world-notes.md, "The dawn order",
	// step 4) — no Town, or no chest position recorded yet (never inspected,
	// or a chest missing), reads as 0 of 27, the same "plausible from what the
	// record holds" placeholder M2's own screens used before a real Town
	// existed to read.
	// =====================================================================

	@Override
	public Optional<MineInfo> mine(Plot plot) {
		if (plot == null || plot.kind() != PlotKind.MINE || plot.mine() == null
				|| plot.product() == null || !plot.certified()) {
			return Optional.empty();
		}

		Config config = ModConfig.get();
		Product product = plot.product();
		TownState state = stateForPlot(plot.id());
		Tier tier = state == null ? Economy.mineUnlockTier(config) : state.town.tier();
		Plot live = state == null ? plot : state.town.plots().getOrDefault(plot.id(), plot);
		OreMine mine = live.mine() == null ? plot.mine() : live.mine();
		int workers = state == null ? 0 : workersAt(state.town, plot.id());

		PlotWorld plotWorld = state == null ? null : state.plotWorlds.get(plot.id());
		ServerLevel level = state == null ? null : DawnLoop.levelOf(Towns.server(), state);
		int[] output = chestFill(level, plotWorld == null ? null : plotWorld.outputChest());
		int[] supplies = chestFill(level, plotWorld == null ? null : plotWorld.suppliesChest());

		Certification cert = live.certification();
		int grade = Math.max(1, live.grade());
		int buildingGrade = cert != null && cert.graded() ? cert.buildingGrade() : grade;
		int tunnelGrade = cert != null && cert.graded() ? cert.areaGrade() : grade;

		long oneInN = MineRules.oneIn(mine.surveyDensity());
		String oneIn = oneInN <= 0
				? Lang.raw("ifybi.mine.survey.none", product.key())
				: Lang.raw("ifybi.mine.survey.onein", oneInN);

		Range wageRange = cert != null && cert.wageRange() != null
				? cert.wageRange()
				: Economy.mineWageRange(config, tier, product, grade);

		return Optional.of(new MineInfo(
				product.key(),
				mine.depthLine(),
				product.bestDepth(config),
				mine.surveyDensity(),
				oneIn,
				mine.rockBlocks(),
				MineRules.workerDaysRemaining(config, tier, grade, mine),
				MineRules.surveyPerDay(config, tier, product, mine, grade, workers),
				mine.remainingShare(),
				grade,
				buildingGrade,
				tunnelGrade,
				workers,
				live.capacity(),
				output[0], output[1],
				supplies[0], supplies[1],
				mine.wage(),
				wageRange.min(),
				wageRange.max(),
				mine.halted() == null ? null : Screens.haltedText(mine.halted())));
	}

	/**
	 * {@code {stacks held, the chest's own stacks}} for the Mine screen's
	 * Output/Supplies row (11): 0 of 27 when there is no level to read (no
	 * live Town), no recorded chest position (never inspected, or the
	 * checklist found the chest missing), or the block there is no longer a
	 * container (broken since the last inspection).
	 */
	private static int[] chestFill(ServerLevel level, BlockPos chestPos) {
		if (level == null || chestPos == null) {
			return new int[] {0, 27};
		}
		Container container = Containers.at(level, chestPos);
		return container == null
				? new int[] {0, 27}
				: new int[] {Containers.filledSlots(container), container.getContainerSize()};
	}

	@Override
	public Outcome setMineWage(ServerPlayer by, Plot plot, double marksPerDay) {
		if (plot == null || plot.mine() == null) {
			return Outcome.fail(Lang.text("ifybi.cmd.notaworkplace", plotDisplayName(null, plot)));
		}

		TownState state = stateForPlot(plot.id());

		if (state == null) {
			return gone();
		}

		Plot current = state.town.plots().get(plot.id());

		if (current == null || current.mine() == null) {
			return Outcome.fail(Lang.text("ifybi.cmd.notaworkplace", plotDisplayName(state, plot)));
		}

		if (!current.certified()) {
			return Outcome.fail(Lang.text("ifybi.cmd.mine.notcertified", plotDisplayName(state, current)));
		}

		Range range = Wages.range(state, current);

		if (range == null) {
			return Outcome.fail(Lang.text("ifybi.cmd.notaworkplace", plotDisplayName(state, current)));
		}

		double wage = range.clamp(marksPerDay);
		state.town = state.town.withPlot(current.withMine(current.mine().withWage(wage)));
		Towns.markDirty(state);

		return Outcome.ok(Lang.text("ifybi.cmd.wageset", plotDisplayName(state, current),
				Money.perWeekText(ModConfig.get(), wage)));
	}

	/** The Town that holds this Plot id, or null when none does (a fresh scenario Plot). */
	private static TownState stateForPlot(UUID plotId) {
		for (TownState candidate : Towns.all()) {
			if (candidate.town.plots().containsKey(plotId)) {
				return candidate;
			}
		}

		return null;
	}

	private static String plotDisplayName(TownState state, Plot plot) {
		PlotWorld world = state == null ? null : state.plotWorlds.get(plot.id());
		return world == null ? plot.id().toString() : world.name();
	}

	// =====================================================================
	// M2: Promotion, the Reviewer's Score, the Review and the road link
	//
	// Every body below reads Town's own fields (score(), link(), review(),
	// tier(), roads(), greenDays()…), which the dawn loop keeps current every
	// dawn exactly as it already keeps needs() and claim() current — the road
	// link phase (3.5) and the Reviewer's Visit phase (6.5) of TownDawn
	// (docs/m2/world-notes.md). The mutating half — promote(), promotionPending()
	// — goes through ifybi.mod.world.Promotion and TownState.promotionRequested,
	// the same way setPrice() goes through Leases and evict() through Leases:
	// this class is the seam, not the rule. The one thing still kept here
	// rather than in the domain is the per-Visit Score delta the Review screen
	// shows (Screens.LAST_SEEN_SCORE) — a screens-side cache, not a fact about
	// a Town, since Review only ever carries the current Visit's Score
	// (docs/m2/ui-notes.md, "Placeholders").
	// =====================================================================

	@Override
	public List<Requirement> promotionRequirements(Town town) {
		Config cfg = ModConfig.get();
		Tier next = town.tier().next();
		List<Requirement> out = new ArrayList<>();

		if (next == null) {
			out.add(new Requirement(Lang.raw("ifybi.promotion.attop"), true));
			return out;
		}

		String k = "promote." + next.key() + ".";

		int residents = town.residentCount();
		int needResidents = cfg.i(k + "residents");
		out.add(new Requirement(
				Lang.raw("ifybi.promotion.req.residents", residents, needResidents),
				residents >= needResidents));

		int greenDays = cfg.i(k + "basicsGreenDays");
		out.add(new Requirement(
				Lang.raw("ifybi.promotion.req.green", town.greenDays(), greenDays),
				town.greenDays() >= greenDays));

		List<Plot> places = new ArrayList<>();
		places.addAll(town.workplacePlots().stream().filter(Plot::certified).toList());
		places.addAll(town.minePlots().stream().filter(Plot::certified).toList());
		int needPlaces = cfg.i(k + "workplaces");
		Set<JobKind> jobs = EnumSet.noneOf(JobKind.class);

		for (Plot p : places) {
			if (p.job() != null) {
				jobs.add(p.job());
			}
		}

		int needJobs = cfg.i(k + "jobTypes");
		out.add(new Requirement(
				Lang.raw("ifybi.promotion.req.workplaces",
						places.size(), needPlaces, jobs.size(), needJobs),
				places.size() >= needPlaces && jobs.size() >= needJobs));

		double needConnectivity = cfg.d(k + "roadConnectivity");
		out.add(new Requirement(
				Lang.raw("ifybi.promotion.req.roads",
						Math.round(town.roads().connectivity() * 100),
						Math.round(needConnectivity * 100)),
				town.roads().connectivity() >= needConnectivity - 1e-9));

		double needLit = cfg.d(k + "roadLit");

		if (needLit > 0) {
			out.add(new Requirement(
					Lang.raw("ifybi.promotion.req.roadslit",
							Math.round(town.roads().lit() * 100), Math.round(needLit * 100)),
					town.roads().lit() >= needLit - 1e-9));
		}

		double needWidth = cfg.d(k + "roadWidth");

		if (needWidth > 0) {
			out.add(new Requirement(
					Lang.raw("ifybi.promotion.req.roadswidth",
							Math.round(town.roads().width() * 100), Math.round(needWidth * 100)),
					town.roads().width() >= needWidth - 1e-9));
		}

		if (cfg.bool(k + "linkRequired")) {
			out.add(new Requirement(
					Lang.raw("ifybi.promotion.req.link", linkText(town.link())),
					town.link().connected()));
		}

		double needGrade = cfg.d(k + "meanHouseGrade");

		if (needGrade > 0) {
			double mean = TierRules.meanHouseGrade(town);
			out.add(new Requirement(
					Lang.raw("ifybi.promotion.req.housing", mean, needGrade),
					mean >= needGrade - 1e-9));
		}

		double needScore = cfg.d(k + "score");
		out.add(new Requirement(
				Lang.raw("ifybi.promotion.req.score",
						Math.round(town.score().total()), Math.round(needScore)),
				town.score().total() >= needScore - 1e-9));

		return out;
	}

	@Override
	public Fee promotionFee(Town town) {
		Config cfg = ModConfig.get();
		Tier next = town.tier().next();

		if (next == null) {
			return new Fee(Lang.raw("ifybi.promotion.fee.none"), List.of(), true);
		}

		String materials = TierRules.fee(cfg, town.tier()).materials();
		List<String> materialLines = materials == null || materials.isBlank()
				? List.of()
				: List.of(materials.split(",\\s*"));

		// "in the Treasury"/"missing" means what it says: the currency part
		// against the ledger and the Treasury together (TierRules.canPayFee,
		// EconomyRules' own habit), and the literal materials against the
		// Treasury chest's real contents (ifybi.mod.world.Promotion, the same
		// live count Promotion.grant itself spends from) — not the currency
		// flag alone, which is all a Snapshot-less class could answer before
		// this seam existed (docs/m2/ui-notes.md, "Placeholders").
		boolean currencyOk = TierRules.canPayFee(cfg, town, next);
		boolean materialsOk = materialsInTreasury(town, materials);

		return new Fee(
				Money.itemsText(cfg, TierRules.feeUnits(cfg, next)),
				materialLines,
				currencyOk && materialsOk);
	}

	private boolean materialsInTreasury(Town town, String materials) {
		TownState state = state(town);
		MinecraftServer server = Towns.server();
		ServerLevel level = state == null || server == null
				? null
				: DawnLoop.levelOf(server, state);

		if (level == null) {
			// The dimension is not loaded (or the town is gone): honest is "we
			// cannot see the chest", not "it is empty" — a currency-only pass
			// still lets the Apply button offer what it can.
			return true;
		}

		return ifybi.mod.world.Promotion.materialsInTreasury(level, state, materials);
	}

	/**
	 * [09], "The process": the deterministic gate is checked immediately and
	 * refused with the unmet list; a pass requests the promotion Visit, which
	 * the dawn loop answers within a day with {@code ReviewRules.visit(
	 * promotionRequested = true, …)} and {@code TierRules.promote} on a pass
	 * (docs/m2/rules-notes.md). The substantive work — the immediate check and
	 * marking the town pending — is {@code ifybi.mod.world.Promotion#request},
	 * the world half's own class for it; this method is only the seam's usual
	 * "not ready" gate (already pending) and the {@link Outcome} translation,
	 * exactly as {@link #evict} goes through {@link Leases}.
	 */
	@Override
	public Outcome promote(ServerPlayer by, Town town) {
		TownState state = state(town);

		if (state == null) {
			return gone();
		}

		Tier next = state.town.tier().next();

		if (next == null) {
			return Outcome.fail(Lang.text("ifybi.promotion.attop"));
		}

		if (state.promotionRequested) {
			return Outcome.fail(Lang.text("ifybi.cmd.promote.pending"));
		}

		ifybi.mod.world.Promotion.Outcome result = ifybi.mod.world.Promotion.request(state, by);

		if (!result.success()) {
			return Outcome.fail(Lang.text("ifybi.cmd.promote.unmet",
					String.join("; ", result.unmet())));
		}

		Towns.markDirty(state);
		LOG.info("{}: {} applied for promotion to {}; the Reviewer visits on day {}",
				state.town.name(), by.getGameProfile().getName(), Screens.tierName(next),
				state.town.nextVisitOn());

		return Outcome.ok(Lang.text("ifybi.cmd.promote.applied", Screens.tierName(next)));
	}

	/**
	 * {@code TownState.promotionRequested}, set by {@code Promotion.request}
	 * and cleared by {@code Promotion.grant}/{@code refuse} once the Visit it
	 * asked for has actually run, pass or fail — real bookkeeping on the Town
	 * the dawn loop itself owns, not the in-memory stopgap this class used to
	 * keep before the world half had somewhere durable to put it.
	 */
	@Override
	public boolean promotionPending(Town town) {
		TownState state = state(town);
		return state != null && state.promotionRequested;
	}

	@Override
	public Optional<Review> latestReview(Town town) {
		return Optional.ofNullable(town.review());
	}

	@Override
	public Integer nextVisitDay(Town town) {
		return town.nextVisitOn();
	}

	@Override
	public LinkInfo link(Town town) {
		Config cfg = ModConfig.get();
		Link link = town.link();
		double travel = ArrivalRules.travel(cfg, link);
		return new LinkInfo(link.connected(), linkText(link), travel);
	}

	/**
	 * "reaches spawn, 1,240 blocks, 62% lit" or "none; the road ends at
	 * 812, 64, -240" ([03], "Road link"; [09]'s worked examples) — the
	 * Promotion screen prefixes this with "Road link: " and the Town screen
	 * does the same beside Travel.
	 */
	private static String linkText(Link link) {
		if (link.connected()) {
			String via = "town".equals(link.via())
					? Lang.raw("ifybi.promotion.link.town")
					: Lang.raw("ifybi.promotion.link.spawn");
			int lit = (int) Math.round((link.litShare() == null ? 0 : link.litShare()) * 100);
			return Lang.raw("ifybi.promotion.link.yes",
					via, link.length() == null ? 0 : link.length(), lit);
		}

		String where = link.endsAt() == null
				? Lang.raw("ifybi.promotion.link.nowhere")
				: link.endsAt().text();

		return Lang.raw("ifybi.promotion.link.no", where);
	}

	/**
	 * {@code BuildingRules.group}'s own count, walked fresh every dawn over the
	 * snapshot the dawn already copies ({@code TownDawn.Result#buildingCount},
	 * kept on {@code TownState} — not persisted, geometry rather than domain
	 * state, ADR-0005) — not one Plot per building, which overcounts a
	 * multi-unit building against the per-Tier cap ([03], "Buildings"). Before
	 * the town's first dawn there is nothing to have grouped yet, and one Plot
	 * per building is what {@code PlotSigns.buildingCapRefusal} itself falls
	 * back to for the very first sign in a town.
	 */
	@Override
	public BuildingCount buildings(Town town) {
		Config cfg = ModConfig.get();
		TownState state = state(town);
		int count = state == null
				? town.plots().size()
				: state.buildingCount >= 0 ? state.buildingCount : state.plotWorlds.size();
		return new BuildingCount(count, town.tier().buildingCap(cfg));
	}

	@Override
	public Optional<BlockPos> noticeBoard(Town town) {
		TownState state = state(town);
		return Optional.ofNullable(state == null ? null : state.noticeBoard);
	}

	@Override
	public void setNoticeSign(Town town, List<String> lines) {
		TownState state = state(town);
		MinecraftServer server = Towns.server();

		if (state == null || state.noticeBoard == null || server == null) {
			return;
		}

		ServerLevel level = DawnLoop.levelOf(server, state);

		if (level == null) {
			return;
		}

		if (!(level.getBlockEntity(state.noticeBoard) instanceof SignBlockEntity sign)) {
			// The board was broken; forget it rather than write into the air.
			state.noticeBoard = null;
			Towns.markDirty(state);
			return;
		}

		Component[] now = sign.getFrontText().getMessages(false);
		boolean same = true;

		for (int i = 0; i < now.length; i++) {
			String wanted = i < lines.size() ? lines.get(i) : "";

			if (!now[i].getString().equals(wanted)) {
				same = false;
				break;
			}
		}

		if (same) {
			return;
		}

		sign.updateText(front -> {
			var out = front;

			for (int i = 0; i < 4; i++) {
				out = out.setMessage(i,
						Component.literal(i < lines.size() ? lines.get(i) : ""));
			}

			return out;
		}, true);
		level.sendBlockUpdated(state.noticeBoard, level.getBlockState(state.noticeBoard),
				level.getBlockState(state.noticeBoard), Block.UPDATE_ALL);
	}

	// =====================================================================
	// Administration (PRD F11)
	// =====================================================================

	@Override
	public List<Component> info(Town town) {
		TownState state = state(town);
		List<Component> out = new ArrayList<>();

		if (state == null) {
			return out;
		}

		out.add(Lang.text("ifybi.admin.info.id", town.id()));
		out.add(Lang.text("ifybi.admin.info.tier", Screens.tierName(town.tier())));
		out.add(Lang.text("ifybi.admin.info.founded", town.foundedOn(), town.lastDawn()));
		out.add(Lang.text("ifybi.admin.info.claim", town.claim().area()));
		out.add(Lang.text("ifybi.admin.info.people",
				town.households().size(), town.residentCount()));
		out.add(Lang.text("ifybi.admin.info.plots", state.plotWorlds.size()));
		out.add(Lang.text("ifybi.admin.info.members", members(town).size()));
		out.add(Lang.text("ifybi.admin.info.hall", state.dimension, at(state.hall)));
		out.add(Lang.text("ifybi.admin.info.treasury", at(state.treasury)));
		out.add(Lang.text("ifybi.admin.info.granary", at(state.granary)));
		out.add(Lang.text("ifybi.admin.info.ledger",
				Math.round(town.ledger().marks()), town.ledger().treasuryUnits()));

		if (state.dissolveOn != null) {
			out.add(Lang.text("ifybi.admin.info.dissolving", state.dissolveOn));
		}

		for (PlotWorld plot : state.plotWorlds.values()) {
			Plot rules = town.plots().get(plot.plotId());
			out.add(Lang.text("ifybi.admin.info.plot",
					plot.name(),
					rules == null ? "?" : Screens.plotStatus(rules),
					at(plot.anchor()),
					plot.beds().isEmpty() ? "-" : at(plot.beds().get(0)),
					plot.plotId(),
					// docs/mechanics/03, "Road link": the road graph reader's own
					// verdict per Plot, so a scenario short of the 100% Roads
					// connectivity a Village promotion asks for can name exactly
					// which Plot the graph does not reach, rather than guessing
					// from the aggregate Roads score alone (tools/bots/exit-m2.js).
					rules == null ? "?" : (rules.connected() ? "connected" : "not connected")));
		}

		return out;
	}

	private static String at(BlockPos pos) {
		return pos == null ? "-" : pos.getX() + " " + pos.getY() + " " + pos.getZ();
	}

	@Override
	public Outcome setFounder(ServerPlayer by, Town town, String playerName) {
		TownState state = state(town);

		if (state == null) {
			return gone();
		}

		UUID id = resolve(by == null ? Towns.server() : by.getServer(), playerName);

		if (id == null) {
			return Outcome.fail(Lang.text("ifybi.cmd.noplayer", playerName));
		}

		if (!state.isMember(id)) {
			// An operator setting a Founder may be rescuing a town whose members
			// are all gone, so the new Founder is added rather than refused.
			state.members.add(id);
			Towns.reindex(state);
		}

		return transferFounder(by, town, id);
	}

	@Override
	public Outcome setTier(ServerPlayer by, Town town, Tier tier) {
		TownState state = state(town);

		if (state == null) {
			return gone();
		}

		state.town = state.town.withTier(tier);
		Towns.markDirty(state);

		return Outcome.ok(Lang.text("ifybi.cmd.tierset", state.town.name(),
				Screens.tierName(tier)));
	}

	@Override
	public Outcome forceDissolve(ServerPlayer by, Town town) {
		TownState state = state(town);

		if (state == null) {
			return gone();
		}

		MinecraftServer server = by == null ? Towns.server() : by.getServer();
		ServerLevel level = server == null ? null : DawnLoop.levelOf(server, state);
		String name = state.town.name();

		if (level == null) {
			Towns.remove(state.id);
		} else {
			TownHall.dissolve(level, state);
		}

		return Outcome.ok(Lang.text("ifybi.cmd.dissolved", name));
	}

	// =====================================================================
	// The four debug commands (docs/07-testing.md)
	// =====================================================================

	@Override
	public Outcome stamp(ServerPlayer by, String template, Tier tier) {
		return Stamping.stamp(by, template, tier);
	}

	@Override
	public Outcome runDawns(ServerPlayer by, Town town, int dawns) {
		TownState state = state(town);

		if (state == null) {
			return gone();
		}

		MinecraftServer server = by.getServer();
		int ran = 0;

		for (int i = 0; i < dawns; i++) {
			TownState current = Towns.get(state.id);

			if (current == null) {
				// It dissolved partway: that is a dawn too, and the rest have
				// nowhere to happen.
				return Outcome.ok(Lang.text("ifybi.cmd.debug.dawn.dissolved", ran + 1));
			}

			if (!DawnLoop.runNowBlocking(server, current)) {
				break;
			}

			ran++;
		}

		TownState after = Towns.get(state.id);

		return Outcome.ok(Lang.text("ifybi.cmd.debug.dawn", ran,
				after == null ? "-" : after.town.lastDawn()));
	}

	@Override
	public Outcome setAppeal(ServerPlayer by, Town town, PlotRef ref, int appeal) {
		TownState state = state(town);

		if (state == null) {
			return gone();
		}

		Config config = ModConfig.get();
		Plot plot = state.town.plots().get(ref.id());

		if (plot == null || !plot.isHouse()) {
			return Outcome.fail(Lang.text("ifybi.cmd.notahouse", ref.name()));
		}

		if (!plot.certified()) {
			return Outcome.fail(Lang.text("ifybi.cmd.notcertified", ref.name()));
		}

		int today = state.town.lastDawn();
		// The world's own Agent path: the same AgentRules.appraise the dawn
		// calls, so the blend of 14 applies to a debug Appraisal too, and the
		// Lease is re-clamped exactly as it would be at dawn.
		Appraisal appraised = AgentRules.appraise(config, plot.appraisal(), appeal, today, "");
		Plot out = plot.withAppraisal(appraised);
		Range range = RentRules.effectiveRange(config, state.town.rentTier(), out.grade(),
				appraised.appealOrNeutral(AgentRules.neutralAppeal(config)));

		if (out.lease() != null) {
			out = out.withLease(MarketRules.clampToRange(out.lease(), range));
		}

		state.town = state.town.withPlot(out);
		Towns.markDirty(state);

		return Outcome.ok(Lang.text("ifybi.cmd.debug.appeal", ref.name(),
				appraised.appealOrNeutral(AgentRules.neutralAppeal(config)),
				Money.perWeekText(config, range.max())));
	}

	@Override
	public Outcome debugArrive(ServerPlayer by, Town town, int n) {
		TownState state = state(town);

		if (state == null) {
			return gone();
		}

		// DawnLoop.arriveNowBlocking reuses TownDawn's own arrival step
		// (docs/07-testing.md): the same code a dawn runs, with n standing in
		// for ArrivalRules.expectedArrivals's own desirability x travel / 7.
		TownDawn.ArriveResult result = DawnLoop.arriveNowBlocking(by.getServer(), state, n);

		if (result == null) {
			return Outcome.fail(Lang.text("ifybi.cmd.debug.arrive.busy"));
		}

		if (result.arrived() >= n) {
			return Outcome.ok(Lang.text("ifybi.cmd.debug.arrive", result.arrived()));
		}

		String why = Lang.raw(result.stop() == TownDawn.ArriveStop.NO_JOB
				? "ifybi.cmd.debug.arrive.nojob"
				: "ifybi.cmd.debug.arrive.nolease");

		return Outcome.ok(Lang.text("ifybi.cmd.debug.arrive.short", result.arrived(), n, why));
	}

	@Override
	public List<String> templates() {
		return Templates.NAMES;
	}

	// =====================================================================
	// The Claim-entry event (11, "Entering a Claim")
	// =====================================================================

	@Override
	public void onClaimChange(ClaimListener listener) {
		ClaimEntryEvents.ENTERED.register((player, town) ->
				listener.crossed(player, null, town.town));
		ClaimEntryEvents.LEFT.register((player, town) ->
				listener.crossed(player, town.town, null));
	}

	// =====================================================================
	// Plumbing
	// =====================================================================

	private static TownState state(Town town) {
		return town == null ? null : Towns.get(town.id());
	}

	private Optional<PlotRef> ref(TownState state, PlotWorld plot) {
		Plot rules = state.town.plots().get(plot.plotId());

		return rules == null
				? Optional.empty()
				: Optional.of(new PlotRef(plot.plotId(), plot.name(), rules));
	}

	private static int appeal(Config config, Plot plot) {
		int neutral = AgentRules.neutralAppeal(config);

		return plot.appraisal() == null ? neutral : plot.appraisal().appealOrNeutral(neutral);
	}

	/** The Town went away between the screen being drawn and the button pressed. */
	private static Outcome gone() {
		return Outcome.fail(Lang.text("ifybi.cmd.towngone"));
	}

	/**
	 * A player name to a uuid: online first, then the profile cache, then the
	 * offline uuid on a server that does not authenticate — which is what a
	 * Bedrock-through-Geyser dev server is.
	 */
	private static UUID resolve(MinecraftServer server, String name) {
		if (server == null) {
			return null;
		}

		ServerPlayer online = server.getPlayerList().getPlayerByName(name);

		if (online != null) {
			return online.getUUID();
		}

		Optional<UUID> cached = server.getProfileCache().get(name).map(p -> p.getId());

		if (cached.isPresent()) {
			return cached.get();
		}

		return server.usesAuthentication() ? null : UUIDUtil.createOfflinePlayerUUID(name);
	}

	private static void notify(MinecraftServer server, UUID player, Component line) {
		if (server == null) {
			return;
		}

		ServerPlayer online = server.getPlayerList().getPlayer(player);

		if (online != null) {
			online.sendSystemMessage(line);
		}
	}
}
