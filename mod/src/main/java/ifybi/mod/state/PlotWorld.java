package ifybi.mod.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.PlotKind;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;

/**
 * Where a Plot is, as opposed to what it is worth.
 *
 * <p>The rules' {@link ifybi.rules.domain.Plot} is deliberately free of
 * geometry (ADR-0005): it knows a Grade and a Lease and nothing about blocks.
 * This is the reader's half of the same Plot — the signs that mark it, the
 * entry door the fill starts from, the beds a Puppet is bound to, and, for a
 * Workplace, the vanilla workstation its Puppet takes the ticket on.
 *
 * @param kind                house or workplace; fixed at sign placement
 * @param job                 a Workplace's Job, from the {@code [Work]} sign
 * @param name                the Plot's player-facing name: whatever the player
 *                            wrote under {@code [House]} on the marking sign,
 *                            else "House at x, z". The rules deliberately do
 *                            not model it (ADR-0005), so it lives here
 * @param signs               the marking signs; removing the last one removes
 *                            the Plot (docs/mechanics/02)
 * @param anchor              the entry door, for a House and a Workplace alike
 * @param workstation         a Workplace's anchor block, found by the last
 *                            inspection: the Puppet's job site (03, 06)
 * @param beds                the head half of every bed the last check found
 * @param inspectionRequested queued by a right click on the sign, cleared at dawn
 * @param requester           who asked, so the report goes to them
 * @param lastInspectedOn     the Town day of the last check, or null
 * @param sponsor             a mine's sponsor: the Owner who placed its
 *                            {@code [Mine]} sign, per {@code mines.perSponsor}
 *                            (docs/mechanics/13-mines.md, "Marking a mine").
 *                            Null for a House or an ordinary Workplace
 * @param outputChest         a mine's Output chest, found by the last
 *                            inspection under the {@code [Output]} sign within
 *                            4 blocks of the anchor, or null
 * @param suppliesChest       as {@code outputChest}, for {@code [Supplies]}
 * @param appraisalJob        the House's rating-service Appraisal job, if one
 *                            is in flight (docs/06-rating-service.md,
 *                            "Contract"; docs/mechanics/14-agent.md)
 * @param houseBoxMin         a House's own Building bounding box, min corner,
 *                            as found by the last inspection that measured it
 *                            (there is nowhere in {@code rules} that keeps
 *                            one: {@code Certification} carries a Grade, not
 *                            geometry). Null before the first inspection
 * @param houseBoxMax         as {@code houseBoxMin}, the max corner
 * @param houseBlockHash      the hash of {@code [houseBoxMin, houseBoxMax]}'s
 *                            blocks as of the last inspection, compared
 *                            against a returned {@link
 *                            ifybi.rules.rating.AppraisalResult#blockHash()}
 *                            to tell a fresh result from a stale one
 */
public record PlotWorld(
		UUID plotId,
		PlotKind kind,
		JobKind job,
		String name,
		List<BlockPos> signs,
		BlockPos anchor,
		BlockPos workstation,
		List<BlockPos> beds,
		boolean inspectionRequested,
		UUID requester,
		Integer lastInspectedOn,
		UUID sponsor,
		BlockPos outputChest,
		BlockPos suppliesChest,
		AppraisalJob appraisalJob,
		BlockPos houseBoxMin,
		BlockPos houseBoxMax,
		Long houseBlockHash) {

	public PlotWorld {
		signs = List.copyOf(signs);
		beds = List.copyOf(beds);
	}

	/** The House's own rating-service Appraisal job (docs/06, "Contract"). */
	public record AppraisalJob(String jobId, long blockHash, int submittedOn) {
	}

	public static PlotWorld house(UUID plotId, String name, BlockPos sign, BlockPos entryDoor) {
		return new PlotWorld(plotId, PlotKind.HOUSE, null, name, List.of(sign), entryDoor, null,
				List.of(), false, null, null, null, null, null, null, null, null, null);
	}

	/** A `[Work]` or `[School]` Plot: an entry door and a Job (docs/mechanics/02). */
	public static PlotWorld workplace(UUID plotId, JobKind job, String name, BlockPos sign,
			BlockPos entryDoor) {
		return new PlotWorld(plotId, PlotKind.WORKPLACE, job, name, List.of(sign), entryDoor,
				null, List.of(), false, null, null, null, null, null, null, null, null, null);
	}

	/**
	 * An Ore Mine Plot: the {@code [Mine]} sign is its own anchor — "at the
	 * shaft mouth", not beside a door the way a House's or a Workplace's is
	 * (docs/mechanics/02, "Plots and signs"; 13, "Marking a mine"). The door
	 * the shaft starts from is found fresh from the sign every dawn
	 * ({@code ifybi.rules.world.Sign#door()}), not stored here.
	 */
	public static PlotWorld mine(UUID plotId, String name, BlockPos sign, UUID sponsor) {
		return new PlotWorld(plotId, PlotKind.MINE, JobKind.MINE_WORKER, name, List.of(sign),
				sign, null, List.of(), false, null, null, sponsor, null, null, null, null, null,
				null);
	}

	public boolean isHouse() {
		return kind == PlotKind.HOUSE;
	}

	public boolean isWorkplace() {
		return kind == PlotKind.WORKPLACE;
	}

	public boolean isMine() {
		return kind == PlotKind.MINE;
	}

	public PlotWorld withName(String newName) {
		return new PlotWorld(plotId, kind, job, newName, signs, anchor, workstation, beds,
				inspectionRequested, requester, lastInspectedOn, sponsor, outputChest,
				suppliesChest, appraisalJob, houseBoxMin, houseBoxMax, houseBlockHash);
	}

	public PlotWorld withSigns(List<BlockPos> newSigns) {
		return new PlotWorld(plotId, kind, job, name, newSigns, anchor, workstation, beds,
				inspectionRequested, requester, lastInspectedOn, sponsor, outputChest,
				suppliesChest, appraisalJob, houseBoxMin, houseBoxMax, houseBlockHash);
	}

	public PlotWorld withBeds(List<BlockPos> newBeds) {
		return new PlotWorld(plotId, kind, job, name, signs, anchor, workstation, newBeds,
				inspectionRequested, requester, lastInspectedOn, sponsor, outputChest,
				suppliesChest, appraisalJob, houseBoxMin, houseBoxMax, houseBlockHash);
	}

	/** The anchor the last Workplace inspection found; the Puppet's job site. */
	public PlotWorld withWorkstation(BlockPos at) {
		return new PlotWorld(plotId, kind, job, name, signs, anchor, at, beds,
				inspectionRequested, requester, lastInspectedOn, sponsor, outputChest,
				suppliesChest, appraisalJob, houseBoxMin, houseBoxMax, houseBlockHash);
	}

	/** The Output and Supplies chests the last mine inspection found, either possibly null. */
	public PlotWorld withChests(BlockPos newOutput, BlockPos newSupplies) {
		return new PlotWorld(plotId, kind, job, name, signs, anchor, workstation, beds,
				inspectionRequested, requester, lastInspectedOn, sponsor, newOutput, newSupplies,
				appraisalJob, houseBoxMin, houseBoxMax, houseBlockHash);
	}

	public PlotWorld requested(UUID by) {
		return new PlotWorld(plotId, kind, job, name, signs, anchor, workstation, beds, true, by,
				lastInspectedOn, sponsor, outputChest, suppliesChest, appraisalJob, houseBoxMin,
				houseBoxMax, houseBlockHash);
	}

	public PlotWorld checked(int day) {
		return new PlotWorld(plotId, kind, job, name, signs, anchor, workstation, beds, false,
				requester, day, sponsor, outputChest, suppliesChest, appraisalJob, houseBoxMin,
				houseBoxMax, houseBlockHash);
	}

	/** A House's Appraisal job, submitted or cleared (docs/06, "Contract"). */
	public PlotWorld withAppraisalJob(AppraisalJob job2) {
		return new PlotWorld(plotId, kind, job, name, signs, anchor, workstation, beds,
				inspectionRequested, requester, lastInspectedOn, sponsor, outputChest,
				suppliesChest, job2, houseBoxMin, houseBoxMax, houseBlockHash);
	}

	/** A House's own Building bounding box and its blocks' hash, from the last inspection. */
	public PlotWorld withHouseBox(BlockPos min, BlockPos max, long hash) {
		return new PlotWorld(plotId, kind, job, name, signs, anchor, workstation, beds,
				inspectionRequested, requester, lastInspectedOn, sponsor, outputChest,
				suppliesChest, appraisalJob, min, max, hash);
	}

	/** M3's three mine-only fields, folded into one field for the 16-field group cap. */
	private record MineFields(Optional<UUID> sponsor, Optional<BlockPos> outputChest,
			Optional<BlockPos> suppliesChest) {
	}

	private static final Codec<MineFields> MINE_FIELDS = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.optionalFieldOf("sponsor").forGetter(MineFields::sponsor),
			BlockPos.CODEC.optionalFieldOf("outputChest").forGetter(MineFields::outputChest),
			BlockPos.CODEC.optionalFieldOf("suppliesChest").forGetter(MineFields::suppliesChest))
			.apply(i, MineFields::new));

	/** M4's rating fields, folded into one field for the same 16-field group cap. */
	private record RatingFields(Optional<AppraisalJob> appraisalJob, Optional<BlockPos> houseBoxMin,
			Optional<BlockPos> houseBoxMax, Optional<Long> houseBlockHash) {
	}

	private static final Codec<AppraisalJob> APPRAISAL_JOB = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("jobId").forGetter(AppraisalJob::jobId),
			Codec.LONG.fieldOf("blockHash").forGetter(AppraisalJob::blockHash),
			Codec.INT.fieldOf("submittedOn").forGetter(AppraisalJob::submittedOn))
			.apply(i, AppraisalJob::new));

	private static final Codec<RatingFields> RATING_FIELDS = RecordCodecBuilder.create(i -> i.group(
			APPRAISAL_JOB.optionalFieldOf("appraisalJob").forGetter(RatingFields::appraisalJob),
			BlockPos.CODEC.optionalFieldOf("houseBoxMin").forGetter(RatingFields::houseBoxMin),
			BlockPos.CODEC.optionalFieldOf("houseBoxMax").forGetter(RatingFields::houseBoxMax),
			Codec.LONG.optionalFieldOf("houseBlockHash").forGetter(RatingFields::houseBlockHash))
			.apply(i, RatingFields::new));

	public static final Codec<PlotWorld> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("plot").forGetter(PlotWorld::plotId),
			// Written since M1b; a record from M1a holds Houses only.
			TownCodecs.PLOT_KIND.optionalFieldOf("kind", PlotKind.HOUSE).forGetter(PlotWorld::kind),
			TownCodecs.JOB_KIND.optionalFieldOf("job").forGetter(p -> Optional.ofNullable(p.job())),
			Codec.STRING.fieldOf("name").forGetter(PlotWorld::name),
			BlockPos.CODEC.listOf().fieldOf("signs").forGetter(PlotWorld::signs),
			BlockPos.CODEC.fieldOf("anchor").forGetter(PlotWorld::anchor),
			BlockPos.CODEC.optionalFieldOf("workstation")
					.forGetter(p -> Optional.ofNullable(p.workstation())),
			BlockPos.CODEC.listOf().fieldOf("beds").forGetter(PlotWorld::beds),
			Codec.BOOL.fieldOf("inspectionRequested").forGetter(PlotWorld::inspectionRequested),
			UUIDUtil.CODEC.optionalFieldOf("requester")
					.forGetter(p -> Optional.ofNullable(p.requester())),
			Codec.INT.optionalFieldOf("lastInspectedOn")
					.forGetter(p -> Optional.ofNullable(p.lastInspectedOn())),
			MINE_FIELDS.optionalFieldOf("mine", new MineFields(Optional.empty(), Optional.empty(),
					Optional.empty())).forGetter(p -> new MineFields(Optional.ofNullable(p.sponsor()),
					Optional.ofNullable(p.outputChest()), Optional.ofNullable(p.suppliesChest()))),
			RATING_FIELDS.optionalFieldOf("rating", new RatingFields(Optional.empty(),
					Optional.empty(), Optional.empty(), Optional.empty())).forGetter(p ->
					new RatingFields(Optional.ofNullable(p.appraisalJob()),
							Optional.ofNullable(p.houseBoxMin()), Optional.ofNullable(p.houseBoxMax()),
							Optional.ofNullable(p.houseBlockHash()))))
			.apply(i, (id, kind, job, name, signs, anchor, workstation, beds, requested,
					requester, last, mine, rating) ->
					new PlotWorld(id, kind, job.orElse(null), name, signs, anchor,
							workstation.orElse(null), beds, requested, requester.orElse(null),
							last.orElse(null), mine.sponsor().orElse(null),
							mine.outputChest().orElse(null), mine.suppliesChest().orElse(null),
							rating.appraisalJob().orElse(null), rating.houseBoxMin().orElse(null),
							rating.houseBoxMax().orElse(null), rating.houseBlockHash().orElse(null))));
}
