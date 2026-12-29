package ifybi.mod.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import ifybi.rules.domain.Town;
import ifybi.rules.world.Column;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;

/**
 * One Town as the mod holds it: the rules' {@link Town} record plus everything
 * that is about the world rather than about the game — who the members are,
 * where the Town Hall stands, which columns the Claim covers, and where the
 * marked chests and Plot signs are.
 *
 * <p>The split follows ADR-0005. The rules module's {@code Town} has no
 * {@code founder} field and no {@code BlockPos}, so the roles of
 * docs/02-domain-model.md and the Claim's column bitset live here, in the
 * reader, where they can be persisted with Minecraft's codecs without putting
 * a world type on the rules' classpath.
 *
 * <p>Mutable on purpose: the server thread owns it, the dawn loop swaps the
 * immutable {@link Town} inside it, and {@link TownStore} encodes it.
 */
public final class TownState {

	public final UUID id;
	/** The rules' record; replaced wholesale, never edited. */
	public Town town;

	public UUID founder;
	public final List<UUID> owners = new ArrayList<>();
	public final List<UUID> members = new ArrayList<>();
	/** Real time, for the 30-day succession of docs/mechanics/02. */
	public long founderLastSeen;

	/** The level the Claim is in, as a dimension id. */
	public String dimension;
	/** The Charter block (docs/02-domain-model.md, {@code hall}). */
	public BlockPos hall;
	/** The banner from the Charter recipe; the town's emblem. */
	public String emblem = "minecraft:white_banner";

	/**
	 * Rolled from the blocks inside the Claim at the last snapshot
	 * (docs/02-domain-model.md, {@code changeHash}). What tells the Inspector
	 * and the Reviewer that something is worth another look.
	 */
	public long changeHash;

	public BlockPos treasury;
	public BlockPos granary;
	public BlockPos noticeBoard;
	/** Fields marked with an {@code [Attraction]} sign. */
	public final List<Attraction> attractions = new ArrayList<>();

	public final Map<UUID, PlotWorld> plotWorlds = new LinkedHashMap<>();
	/** The Inspector's last report per Plot, for the Report screen and the book. */
	public final Map<UUID, PlotReport> reports = new LinkedHashMap<>();
	/** Resident id to the entity uuid of its Puppet. */
	public final Map<UUID, UUID> puppets = new LinkedHashMap<>();

	/** The Town day the seven-day dissolution grace ends, or null. */
	public Integer dissolveOn;
	/**
	 * The side of the search box this town's Border needs, or 0 for its Tier's
	 * own. Doubles when the town's walker reaches the box's edge, up to
	 * {@code claims.searchBoxGrowth} times the Tier's side (02, "Sealing").
	 */
	public int searchBox;
	/**
	 * Set by {@code ifybi.mod.world.Promotion#request} (the owner's
	 * {@code /town promote}) and cleared once the promotion Visit it asked for
	 * has run, pass or fail (docs/mechanics/09-charter-tiers.md, "The
	 * process").
	 */
	public boolean promotionRequested;
	/** The overworld day count of the last dawn this Town ran; dawns never repeat. */
	public long lastWorldDay = Long.MIN_VALUE;

	/**
	 * The in-game hour Safety was last recomputed at, so the hourly recompute of
	 * docs/mechanics/07 happens once an hour and not once a tick.
	 */
	public long lastSafetyHour = Long.MIN_VALUE;
	/** The standing Safety incidents and their decay (07, "Incidents"). */
	public final List<Incident> incidents = new ArrayList<>();
	/**
	 * The single largest term of the Safety sum at the last measurement, in
	 * words and already naming where it is — "spawnable ground near 9000 -60
	 * 8995" (07, "Monitoring"). Written by the dawn and by the hourly
	 * {@link ifybi.mod.dawn.SafetyClock}; read by the Town screen, the action
	 * bar and {@code /town status}, which are asked for it between dawns and
	 * cannot walk a snapshot of their own. Empty when no term is worth
	 * reporting.
	 */
	public String safetyPenalty = "";
	/**
	 * How many distinct Buildings the town's Plots make up, as of the last
	 * dawn ({@code ifybi.mod.dawn.TownDawn.Result#buildingCount}, the same
	 * grouping the per-Tier Building cap counts). Not persisted — geometry,
	 * not domain state (ADR-0005) — and recomputed every dawn; {@code -1}
	 * before the town's first one, when the Town screen falls back to one
	 * building per Plot.
	 */
	public int buildingCount = -1;
	/**
	 * The level each Need was at when it was last looked at, so a <b>crossing</b>
	 * into red can ring the bell and post a notice, and a need that is merely
	 * still red does not (07, "Monitoring").
	 */
	public final Map<String, ifybi.rules.domain.NeedLevel> lastNeedLevel = new LinkedHashMap<>();

	/**
	 * The town's own rating-service Review job, if one is in flight
	 * (docs/06-rating-service.md, "Contract"). Persisted, since a job outlives
	 * more than one dawn while the mod polls for it.
	 */
	public RatingJob ratingJob;

	/**
	 * A poll's answer lands here, on the server thread, and is consumed by the
	 * next dawn ({@code ifybi.mod.dawn.DawnLoop}, "Results that arrive land in
	 * a server-thread inbox"). Never persisted: a result not yet folded into a
	 * Review by the time the server stops is polled for again on the next
	 * start, the same as any other still-pending job.
	 */
	public ifybi.rules.rating.RatingResult pendingRating;
	/** As {@link #pendingRating}, one slot per House Plot id. */
	public final Map<UUID, ifybi.rules.rating.AppraisalResult> pendingAppraisals =
			new LinkedHashMap<>();
	/**
	 * The overhead and street renders a {@code done} Review result carried,
	 * kept only until {@link ifybi.mod.rating.Maps} turns them into map items
	 * and item frames at the next dawn (11, "Images").
	 */
	public byte[] pendingOverheadPng;
	public byte[] pendingStreetPng;
	/**
	 * True when the last poll of {@link #ratingJob} came back {@code failed}
	 * with {@code missingSections}: the next dawn emits a fresh
	 * {@code RatingPlan} even outside the ordinary lead-time window (06,
	 * "Contract": "resubmit including those Sections").
	 */
	public boolean ratingResubmitNeeded;
	/**
	 * True from the moment a Review submission is handed to {@code
	 * RatingClient} until its {@code SubmitCallback} lands (success or
	 * failure), on the server thread, one dawn or a fraction of one later.
	 * {@link #ratingJob} alone cannot stand in for "a submission is already
	 * in flight" — it is only set once the {@code 202}'s jobId comes back —
	 * so without this flag a dawn loop fast enough to outrun one HTTP
	 * round trip submits the same due Review more than once. Never persisted:
	 * a submission still in flight when the server stops is simply retried
	 * next start, the same as any other pending job.
	 */
	public boolean ratingSubmitInFlight;
	/** As {@link #ratingSubmitInFlight}, one entry per House Plot id with an Appraisal in flight. */
	public final java.util.Set<UUID> appraisalSubmitInFlight = new java.util.LinkedHashSet<>();

	public TownState(UUID id) {
		this.id = id;
	}

	// ---- membership (docs/mechanics/02, "Members") ----------------------

	public boolean isFounder(UUID player) {
		return founder != null && founder.equals(player);
	}

	/** Founders and Owners are both "owners" wherever the mechanics say owner. */
	public boolean isOwner(UUID player) {
		return isFounder(player) || owners.contains(player);
	}

	public boolean isMember(UUID player) {
		return isOwner(player) || members.contains(player);
	}

	public List<UUID> everyMember() {
		List<UUID> all = new ArrayList<>();
		if (founder != null) {
			all.add(founder);
		}
		all.addAll(owners);
		all.addAll(members);
		return all;
	}

	// ---- the Claim ------------------------------------------------------

	/**
	 * Membership is a pure function of the Claim's box and bitset
	 * (docs/02-domain-model.md), and the rules' own {@code Claim} carries both
	 * since the Border fill landed, so the reader keeps no second copy.
	 */
	public boolean claims(int x, int z) {
		return town != null && town.claim().contains(x, z);
	}

	public boolean claims(BlockPos pos) {
		return claims(pos.getX(), pos.getZ());
	}

	public Column hallColumn() {
		return new Column(hall.getX(), hall.getZ());
	}

	// ---- codec ----------------------------------------------------------

	private record Membership(UUID founder, List<UUID> owners, List<UUID> members, long lastSeen) {
	}

	private record Containers(Optional<BlockPos> treasury, Optional<BlockPos> granary,
			Optional<BlockPos> notice, List<Attraction> attractions) {
	}

	/**
	 * The town's rating-service Review job (docs/06, "Contract"): the job id,
	 * the change hash it was submitted for, the day it was submitted, and every
	 * Section hash sent with it. The last is kept for the record even though
	 * nothing currently reads it back to skip a resend — {@link
	 * ifybi.mod.rating.RatingPlan}'s own note explains why a resend always
	 * sends the whole grid.
	 */
	public record RatingJob(String jobId, long changeHash, int submittedOn, List<Long> sentSections) {

		public RatingJob {
			sentSections = List.copyOf(sentSections);
		}
	}

	/**
	 * Lifecycle flags and the rating job, folded into one field so the codec's
	 * group stays under {@code RecordCodecBuilder}'s 16-field cap
	 * (docs/m1b/world-notes.md already split Town's own codec the same way,
	 * for the same reason).
	 */
	private record Flags(Optional<Integer> dissolveOn, boolean promotionRequested,
			Optional<RatingJob> ratingJob, int searchBox) {
	}

	private static final Codec<RatingJob> RATING_JOB = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("jobId").forGetter(RatingJob::jobId),
			Codec.LONG.fieldOf("changeHash").forGetter(RatingJob::changeHash),
			Codec.INT.fieldOf("submittedOn").forGetter(RatingJob::submittedOn),
			Codec.LONG.listOf().fieldOf("sentSections").forGetter(RatingJob::sentSections))
			.apply(i, RatingJob::new));

	private static final Codec<Membership> MEMBERSHIP = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("founder").forGetter(Membership::founder),
			UUIDUtil.CODEC.listOf().fieldOf("owners").forGetter(Membership::owners),
			UUIDUtil.CODEC.listOf().fieldOf("members").forGetter(Membership::members),
			Codec.LONG.fieldOf("founderLastSeen").forGetter(Membership::lastSeen))
			.apply(i, Membership::new));

	private static final Codec<Containers> CONTAINERS = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.optionalFieldOf("treasury").forGetter(Containers::treasury),
			BlockPos.CODEC.optionalFieldOf("granary").forGetter(Containers::granary),
			BlockPos.CODEC.optionalFieldOf("notice").forGetter(Containers::notice),
			// Folded in here because the Town's own group is at the 16-field cap.
			Attraction.CODEC.listOf().optionalFieldOf("attractions", List.of())
					.forGetter(Containers::attractions))
			.apply(i, Containers::new));

	private static final Codec<Flags> FLAGS = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("dissolveOn").forGetter(Flags::dissolveOn),
			Codec.BOOL.optionalFieldOf("promotionRequested", false)
					.forGetter(Flags::promotionRequested),
			RATING_JOB.optionalFieldOf("ratingJob").forGetter(Flags::ratingJob),
			Codec.INT.optionalFieldOf("searchBox", 0).forGetter(Flags::searchBox))
			.apply(i, Flags::new));

	public static final Codec<TownState> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("id").forGetter(t -> t.id),
			TownCodecs.TOWN.fieldOf("town").forGetter(t -> t.town),
			MEMBERSHIP.fieldOf("membership").forGetter(t ->
					new Membership(t.founder, t.owners, t.members, t.founderLastSeen)),
			Codec.STRING.fieldOf("dimension").forGetter(t -> t.dimension),
			BlockPos.CODEC.fieldOf("hall").forGetter(t -> t.hall),
			Codec.STRING.fieldOf("emblem").forGetter(t -> t.emblem),
			Codec.LONG.fieldOf("changeHash").forGetter(t -> t.changeHash),
			CONTAINERS.fieldOf("containers").forGetter(t -> new Containers(
					Optional.ofNullable(t.treasury), Optional.ofNullable(t.granary),
					Optional.ofNullable(t.noticeBoard), List.copyOf(t.attractions))),
			PlotWorld.CODEC.listOf().fieldOf("plotWorlds")
					.forGetter(t -> List.copyOf(t.plotWorlds.values())),
			PlotReport.CODEC.listOf().optionalFieldOf("reports", List.of())
					.forGetter(t -> List.copyOf(t.reports.values())),
			Codec.unboundedMap(UUIDUtil.STRING_CODEC, UUIDUtil.CODEC).fieldOf("puppets")
					.forGetter(t -> t.puppets),
			FLAGS.fieldOf("flags").forGetter(t ->
					new Flags(Optional.ofNullable(t.dissolveOn), t.promotionRequested,
							Optional.ofNullable(t.ratingJob), t.searchBox)),
			Codec.LONG.fieldOf("lastWorldDay").forGetter(t -> t.lastWorldDay),
			Incident.CODEC.listOf().optionalFieldOf("incidents", List.of())
					.forGetter(t -> List.copyOf(t.incidents)),
			// Persisted so the Town screen can say why Safety is yellow the
			// moment the server comes back, rather than after the next dawn.
			Codec.STRING.optionalFieldOf("safetyPenalty", "")
					.forGetter(t -> t.safetyPenalty),
			// Written by M1a only. A record that still carries it is a Town whose
			// worker held the placeholder Job; the Plot goes when the record is
			// read, and real Workplaces employ from the next dawn
			// (docs/m1b/world-notes.md).
			UUIDUtil.CODEC.optionalFieldOf("placeholderJob").forGetter(t -> Optional.<UUID>empty()))
			.apply(i, (id, town, membership, dimension, hall, emblem, changeHash, containers,
					plotWorlds, reports, puppets, flags, lastWorldDay, incidents,
					safetyPenalty, placeholderJob) -> {
				TownState state = new TownState(id);
				state.town = town;
				state.founder = membership.founder();
				state.owners.addAll(membership.owners());
				state.members.addAll(membership.members());
				state.founderLastSeen = membership.lastSeen();
				state.dimension = dimension;
				state.hall = hall;
				state.emblem = emblem;
				state.changeHash = changeHash;
				state.treasury = containers.treasury().orElse(null);
				state.granary = containers.granary().orElse(null);
				state.noticeBoard = containers.notice().orElse(null);
				state.attractions.addAll(containers.attractions());
				for (PlotWorld plot : plotWorlds) {
					state.plotWorlds.put(plot.plotId(), plot);
				}
				for (PlotReport report : reports) {
					state.reports.put(report.plotId(), report);
				}
				state.puppets.putAll(puppets);
				state.dissolveOn = flags.dissolveOn().orElse(null);
				state.promotionRequested = flags.promotionRequested();
				state.ratingJob = flags.ratingJob().orElse(null);
				state.searchBox = flags.searchBox();
				state.lastWorldDay = lastWorldDay;
				state.incidents.addAll(incidents);
				state.safetyPenalty = safetyPenalty;
				placeholderJob.ifPresent(plot -> {
					Map<UUID, ifybi.rules.domain.Plot> plots =
							new LinkedHashMap<>(state.town.plots());
					if (plots.remove(plot) != null) {
						state.town = state.town.withPlots(plots);
					}
				});
				return state;
			}));
}
