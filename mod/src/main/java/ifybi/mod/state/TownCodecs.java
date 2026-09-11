package ifybi.mod.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import ifybi.rules.domain.Appraisal;
import ifybi.rules.domain.Certification;
import ifybi.rules.domain.Claim;
import ifybi.rules.domain.Household;
import ifybi.rules.domain.HouseholdRole;
import ifybi.rules.domain.HouseholdShape;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Lease;
import ifybi.rules.domain.Ledger;
import ifybi.rules.domain.Link;
import ifybi.rules.domain.Needs;
import ifybi.rules.domain.Notice;
import ifybi.rules.domain.NoticeKind;
import ifybi.rules.domain.OreMine;
import ifybi.rules.domain.Plot;
import ifybi.rules.domain.PlotKind;
import ifybi.rules.domain.Product;
import ifybi.rules.domain.Range;
import ifybi.rules.domain.Resident;
import ifybi.rules.domain.RoadQuality;
import ifybi.rules.domain.Score;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import ifybi.rules.world.Box;
import ifybi.rules.world.Column;
import java.util.Arrays;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;

/**
 * Codecs for the rules' domain records (docs/02-domain-model.md), so a Town can
 * be written as world saved data without the rules module ever hearing about
 * Minecraft (ADR-0005).
 *
 * <p>Everything here is mechanical. The two decisions worth knowing are that
 * maps of entities are written as lists of their values, because each value
 * already carries its own id and a list keeps a deterministic order, and that
 * every enum is written by its Java name rather than its doc key, so a rename
 * in the docs cannot silently re-point a saved field.
 */
public final class TownCodecs {

	private TownCodecs() {
	}

	private static <T> T orNull(Optional<T> o) {
		return o.orElse(null);
	}

	private static <E extends Enum<E>> Codec<E> enumCodec(Class<E> type) {
		return Codec.STRING.xmap(name -> Enum.valueOf(type, name), Enum::name);
	}

	public static final Codec<Tier> TIER = enumCodec(Tier.class);
	public static final Codec<PlotKind> PLOT_KIND = enumCodec(PlotKind.class);
	public static final Codec<JobKind> JOB_KIND = enumCodec(JobKind.class);
	public static final Codec<Product> PRODUCT = enumCodec(Product.class);
	public static final Codec<NoticeKind> NOTICE_KIND = enumCodec(NoticeKind.class);
	public static final Codec<HouseholdShape> SHAPE = enumCodec(HouseholdShape.class);
	public static final Codec<HouseholdRole> ROLE = enumCodec(HouseholdRole.class);
	public static final Codec<OreMine.HaltReason> HALT = enumCodec(OreMine.HaltReason.class);

	public static final Codec<Range> RANGE = RecordCodecBuilder.create(i -> i.group(
			Codec.DOUBLE.fieldOf("min").forGetter(Range::min),
			Codec.DOUBLE.fieldOf("max").forGetter(Range::max))
			.apply(i, Range::new));

	/** The Claim's column bitset, packed as one {@code LongArrayTag} (docs/m0/saved-data.md). */
	private static final Codec<BitSet> BIT_SET = Codec.LONG_STREAM.xmap(
			stream -> BitSet.valueOf(stream.toArray()),
			bits -> Arrays.stream(bits.toLongArray()));

	public static final Codec<Box> BOX = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("minX").forGetter(Box::minX),
			Codec.INT.fieldOf("minY").forGetter(Box::minY),
			Codec.INT.fieldOf("minZ").forGetter(Box::minZ),
			Codec.INT.fieldOf("maxX").forGetter(Box::maxX),
			Codec.INT.fieldOf("maxY").forGetter(Box::maxY),
			Codec.INT.fieldOf("maxZ").forGetter(Box::maxZ))
			.apply(i, Box::new));

	public static final Codec<Column> COLUMN = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("x").forGetter(Column::x),
			Codec.INT.fieldOf("z").forGetter(Column::z))
			.apply(i, Column::new));

	/**
	 * The Claim, geometry included. The bitset is the only large thing a Town
	 * holds — a City's is 92,000 bits, 1,438 longs — and it ships as a single
	 * {@code long[]}, which is what keeps a write in the tens of microseconds
	 * (docs/m0/saved-data.md).
	 */
	public static final Codec<Claim> CLAIM = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("area").forGetter(Claim::area),
			Codec.BOOL.fieldOf("sealed").forGetter(Claim::sealed),
			Codec.INT.optionalFieldOf("breachSince").forGetter(c -> Optional.ofNullable(c.breachSince())),
			Codec.INT.fieldOf("lastSealedOn").forGetter(Claim::lastSealedOn),
			BOX.optionalFieldOf("box").forGetter(c -> Optional.ofNullable(c.box())),
			BIT_SET.fieldOf("columns").forGetter(Claim::columns),
			COLUMN.optionalFieldOf("leak").forGetter(c -> Optional.ofNullable(c.leak())))
			.apply(i, (area, sealed, breach, last, box, columns, leak) ->
					new Claim(area, sealed, orNull(breach), last, orNull(box), columns,
							orNull(leak))));

	public static final Codec<ifybi.rules.world.Pos> POS = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("x").forGetter(ifybi.rules.world.Pos::x),
			Codec.INT.fieldOf("y").forGetter(ifybi.rules.world.Pos::y),
			Codec.INT.fieldOf("z").forGetter(ifybi.rules.world.Pos::z))
			.apply(i, ifybi.rules.world.Pos::new));

	/**
	 * The route geometry a Link now carries (docs/m2/rules-notes.md): {@code
	 * via}, {@code endsAt} and {@code route} folded into one sub-record so the
	 * outer LINK codec's group stays under {@code RecordCodecBuilder}'s
	 * 16-field cap.
	 */
	private record LinkGeometry(Optional<String> via, Optional<ifybi.rules.world.Pos> endsAt,
			List<ifybi.rules.world.Pos> route) {
	}

	private static final Codec<LinkGeometry> LINK_GEOMETRY = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.optionalFieldOf("via").forGetter(LinkGeometry::via),
			POS.optionalFieldOf("endsAt").forGetter(LinkGeometry::endsAt),
			POS.listOf().optionalFieldOf("route", List.of()).forGetter(LinkGeometry::route))
			.apply(i, LinkGeometry::new));

	public static final Codec<Link> LINK = RecordCodecBuilder.create(i -> i.group(
			Codec.BOOL.fieldOf("connected").forGetter(Link::connected),
			Codec.INT.optionalFieldOf("length").forGetter(l -> Optional.ofNullable(l.length())),
			Codec.DOUBLE.optionalFieldOf("litShare").forGetter(l -> Optional.ofNullable(l.litShare())),
			Codec.INT.fieldOf("straightDistance").forGetter(Link::straightDistance),
			Codec.INT.fieldOf("checkedOn").forGetter(Link::checkedOn),
			LINK_GEOMETRY.fieldOf("geometry").forGetter(l ->
					new LinkGeometry(Optional.ofNullable(l.via()), Optional.ofNullable(l.endsAt()),
							l.route())))
			.apply(i, (c, len, lit, straight, day, geometry) ->
					new Link(c, geometry.via().orElse(null), orNull(len), orNull(lit),
							geometry.endsAt().orElse(null), geometry.route(), straight, day)));

	public static final Codec<Ledger> LEDGER = RecordCodecBuilder.create(i -> i.group(
			Codec.DOUBLE.fieldOf("marks").forGetter(Ledger::marks),
			Codec.DOUBLE.fieldOf("lostMarks").forGetter(Ledger::lostMarks),
			Codec.LONG.fieldOf("treasuryUnits").forGetter(Ledger::treasuryUnits),
			Codec.INT.fieldOf("lastSettledOn").forGetter(Ledger::lastSettledOn))
			.apply(i, Ledger::new));

	public static final Codec<Needs> NEEDS = RecordCodecBuilder.create(i -> i.group(
			Codec.DOUBLE.fieldOf("safety").forGetter(Needs::safety),
			Codec.DOUBLE.fieldOf("granary").forGetter(Needs::granaryHungerPoints),
			Codec.DOUBLE.fieldOf("shelter").forGetter(Needs::shelter),
			Codec.DOUBLE.listOf().fieldOf("safetyHistory").forGetter(Needs::safetyHistory))
			.apply(i, Needs::new));

	public static final Codec<Score> SCORE = RecordCodecBuilder.create(i -> i.group(
			Codec.DOUBLE.fieldOf("safety").forGetter(Score::safety),
			Codec.DOUBLE.fieldOf("roads").forGetter(Score::roads),
			Codec.DOUBLE.fieldOf("housing").forGetter(Score::housing),
			Codec.DOUBLE.fieldOf("work").forGetter(Score::work),
			Codec.DOUBLE.fieldOf("beauty").forGetter(Score::beauty),
			Codec.DOUBLE.fieldOf("total").forGetter(Score::total),
			Codec.STRING.listOf().fieldOf("lowest").forGetter(Score::lowest))
			.apply(i, Score::new));

	public static final Codec<RoadQuality> ROADS = RecordCodecBuilder.create(i -> i.group(
			Codec.DOUBLE.fieldOf("connectivity").forGetter(RoadQuality::connectivity),
			Codec.DOUBLE.fieldOf("lit").forGetter(RoadQuality::lit),
			Codec.DOUBLE.fieldOf("width").forGetter(RoadQuality::width),
			Codec.DOUBLE.fieldOf("continuity").forGetter(RoadQuality::continuity))
			.apply(i, RoadQuality::new));

	// The two Grades a Workplace is stamped with are optional fields: a House has
	// neither, and a Town saved before M1b decodes with both absent, which is what
	// the six-argument Certification means (docs/m1b/geometry-notes.md, note 18).
	public static final Codec<Certification> CERTIFICATION = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("grade").forGetter(Certification::grade),
			Codec.INT.fieldOf("capacity").forGetter(Certification::capacity),
			Codec.INT.optionalFieldOf("buildingGrade")
					.forGetter(c -> Optional.ofNullable(c.buildingGrade())),
			Codec.INT.optionalFieldOf("areaGrade")
					.forGetter(c -> Optional.ofNullable(c.areaGrade())),
			RANGE.optionalFieldOf("rentRange").forGetter(c -> Optional.ofNullable(c.rentRange())),
			RANGE.optionalFieldOf("wageRange").forGetter(c -> Optional.ofNullable(c.wageRange())),
			Codec.STRING.listOf().fieldOf("faults").forGetter(Certification::faults),
			Codec.INT.fieldOf("checkedOn").forGetter(Certification::checkedOn))
			.apply(i, (g, cap, building, area, rent, wage, faults, day) ->
					new Certification(g, cap, orNull(building), orNull(area), orNull(rent),
							orNull(wage), faults, day)));

	public static final Codec<Appraisal> APPRAISAL = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("appeal").forGetter(a -> Optional.ofNullable(a.appeal())),
			Codec.INT.optionalFieldOf("appraisedOn").forGetter(a -> Optional.ofNullable(a.appraisedOn())),
			Codec.INT.optionalFieldOf("bookedFor").forGetter(a -> Optional.ofNullable(a.bookedFor())),
			Codec.STRING.fieldOf("advice").forGetter(Appraisal::advice))
			.apply(i, (appeal, on, booked, advice) ->
					new Appraisal(orNull(appeal), orNull(on), orNull(booked), advice)));

	public static final Codec<Lease> LEASE = RecordCodecBuilder.create(i -> i.group(
			Codec.DOUBLE.fieldOf("price").forGetter(Lease::price),
			Codec.DOUBLE.optionalFieldOf("queuedPrice").forGetter(l -> Optional.ofNullable(l.queuedPrice())),
			UUIDUtil.CODEC.optionalFieldOf("household").forGetter(l -> Optional.ofNullable(l.household())),
			Codec.INT.fieldOf("openedOn").forGetter(Lease::openedOn),
			Codec.INT.optionalFieldOf("termEndsOn").forGetter(l -> Optional.ofNullable(l.termEndsOn())))
			.apply(i, (price, queued, household, opened, term) ->
					new Lease(price, orNull(queued), orNull(household), opened, orNull(term))));

	public static final Codec<OreMine> ORE_MINE = RecordCodecBuilder.create(i -> i.group(
			Codec.DOUBLE.fieldOf("wage").forGetter(OreMine::wage),
			Codec.INT.fieldOf("depthLine").forGetter(OreMine::depthLine),
			Codec.DOUBLE.fieldOf("surveyDensity").forGetter(OreMine::surveyDensity),
			Codec.LONG.fieldOf("fieldColumns").forGetter(OreMine::fieldColumns),
			Codec.LONG.fieldOf("rockBlocks").forGetter(OreMine::rockBlocks),
			Codec.LONG.fieldOf("sweptBlocks").forGetter(OreMine::sweptBlocks),
			HALT.optionalFieldOf("halted").forGetter(m -> Optional.ofNullable(m.halted())),
			// M3: the real-block field (docs/mechanics/13-mines.md, "The field").
			Codec.INT.optionalFieldOf("bandDepth").forGetter(m -> Optional.of(m.bandDepth())),
			Codec.LONG.listOf().optionalFieldOf("swept", List.of()).forGetter(OreMine::swept),
			Codec.DOUBLE.optionalFieldOf("carry", 0.0).forGetter(OreMine::carry))
			.apply(i, (w, d, dens, cols, rock, swept, halt, band, sweptCols, carry) ->
					new OreMine(w, d, dens, cols, rock, swept, orNull(halt),
							band.orElse(d), sweptCols, carry)));

	public static final Codec<Notice> NOTICE = RecordCodecBuilder.create(i -> i.group(
			NOTICE_KIND.fieldOf("kind").forGetter(Notice::kind),
			UUIDUtil.CODEC.optionalFieldOf("plot").forGetter(n -> Optional.ofNullable(n.plot())),
			Codec.STRING.fieldOf("text").forGetter(Notice::text),
			Codec.INT.fieldOf("issuedOn").forGetter(Notice::issuedOn),
			Codec.INT.fieldOf("expiresOn").forGetter(Notice::expiresOn),
			POS.optionalFieldOf("at").forGetter(n -> Optional.ofNullable(n.at())))
			.apply(i, (kind, plot, text, issued, expires, at) ->
					new Notice(kind, orNull(plot), text, issued, expires, orNull(at))));

	public static final Codec<Plot> PLOT = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("id").forGetter(Plot::id),
			PLOT_KIND.fieldOf("kind").forGetter(Plot::kind),
			JOB_KIND.optionalFieldOf("job").forGetter(p -> Optional.ofNullable(p.job())),
			PRODUCT.optionalFieldOf("product").forGetter(p -> Optional.ofNullable(p.product())),
			CERTIFICATION.optionalFieldOf("certification").forGetter(p -> Optional.ofNullable(p.certification())),
			APPRAISAL.optionalFieldOf("appraisal").forGetter(p -> Optional.ofNullable(p.appraisal())),
			LEASE.optionalFieldOf("lease").forGetter(p -> Optional.ofNullable(p.lease())),
			ORE_MINE.optionalFieldOf("mine").forGetter(p -> Optional.ofNullable(p.mine())),
			Codec.DOUBLE.optionalFieldOf("wage").forGetter(p -> Optional.ofNullable(p.wage())),
			NOTICE.optionalFieldOf("notice").forGetter(p -> Optional.ofNullable(p.notice())),
			Codec.BOOL.fieldOf("connected").forGetter(Plot::connected))
			.apply(i, (id, kind, job, product, cert, appraisal, lease, mine, wage, notice, connected) ->
					new Plot(id, kind, orNull(job), orNull(product), orNull(cert), orNull(appraisal),
							orNull(lease), orNull(mine), orNull(wage), orNull(notice), connected)));

	public static final Codec<Household> HOUSEHOLD = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("id").forGetter(Household::id),
			SHAPE.fieldOf("shape").forGetter(Household::shape),
			UUIDUtil.CODEC.fieldOf("lease").forGetter(Household::lease),
			UUIDUtil.CODEC.listOf().fieldOf("members").forGetter(Household::members),
			Codec.INT.fieldOf("arrivedOn").forGetter(Household::arrivedOn),
			Codec.INT.fieldOf("unschooledDays").forGetter(Household::unschooledDays))
			.apply(i, Household::new));

	public static final Codec<Resident> RESIDENT = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("id").forGetter(Resident::id),
			Codec.STRING.fieldOf("name").forGetter(Resident::name),
			UUIDUtil.CODEC.fieldOf("household").forGetter(Resident::household),
			ROLE.fieldOf("role").forGetter(Resident::role),
			UUIDUtil.CODEC.fieldOf("lease").forGetter(Resident::lease),
			UUIDUtil.CODEC.optionalFieldOf("workplace").forGetter(r -> Optional.ofNullable(r.workplace())),
			JOB_KIND.optionalFieldOf("job").forGetter(r -> Optional.ofNullable(r.job())),
			Codec.INT.fieldOf("arrivedOn").forGetter(Resident::arrivedOn),
			Codec.INT.fieldOf("unemployedDays").forGetter(Resident::unemployedDays),
			Codec.INT.fieldOf("hungryDays").forGetter(Resident::hungryDays),
			Codec.INT.fieldOf("unpaidDays").forGetter(Resident::unpaidDays),
			Codec.INT.fieldOf("moveCooldownUntil").forGetter(Resident::moveCooldownUntil),
			Codec.INT.fieldOf("jobSince").forGetter(Resident::jobSince))
			.apply(i, (id, name, household, role, lease, workplace, job, arrived, unemployed,
					hungry, unpaid, cooldown, jobSince) ->
					new Resident(id, name, household, role, lease, orNull(workplace), orNull(job),
							arrived, unemployed, hungry, unpaid, cooldown, jobSince)));

	public static final Codec<ifybi.rules.domain.Review.Verdict> VERDICT =
			RecordCodecBuilder.create(i -> i.group(
					Codec.BOOL.fieldOf("pass").forGetter(ifybi.rules.domain.Review.Verdict::pass),
					Codec.STRING.listOf().fieldOf("unmet")
							.forGetter(ifybi.rules.domain.Review.Verdict::unmet))
					.apply(i, ifybi.rules.domain.Review.Verdict::new));

	public static final Codec<ifybi.rules.domain.Review.SectionNote> SECTION_NOTE =
			RecordCodecBuilder.create(i -> i.group(
					Codec.INT.fieldOf("x").forGetter(ifybi.rules.domain.Review.SectionNote::x),
					Codec.INT.fieldOf("z").forGetter(ifybi.rules.domain.Review.SectionNote::z),
					Codec.LONG.fieldOf("hash").forGetter(ifybi.rules.domain.Review.SectionNote::hash),
					Codec.STRING.fieldOf("text").forGetter(ifybi.rules.domain.Review.SectionNote::text))
					.apply(i, ifybi.rules.domain.Review.SectionNote::new));

	public static final Codec<ifybi.rules.domain.Review> REVIEW = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("on").forGetter(ifybi.rules.domain.Review::on),
			SCORE.fieldOf("score").forGetter(ifybi.rules.domain.Review::score),
			Codec.DOUBLE.optionalFieldOf("beautyRaw")
					.forGetter(r -> Optional.ofNullable(r.beautyRaw())),
			Codec.STRING.optionalFieldOf("beautyText")
					.forGetter(r -> Optional.ofNullable(r.beautyText())),
			SECTION_NOTE.listOf().optionalFieldOf("notes", List.of())
					.forGetter(ifybi.rules.domain.Review::notes),
			Codec.BOOL.fieldOf("partial").forGetter(ifybi.rules.domain.Review::partial),
			VERDICT.optionalFieldOf("verdict").forGetter(r -> Optional.ofNullable(r.verdict())),
			Codec.LONG.fieldOf("changeHash").forGetter(ifybi.rules.domain.Review::changeHash))
			.apply(i, (on, score, beautyRaw, beautyText, notes, partial, verdict, hash) ->
					new ifybi.rules.domain.Review(on, score, orNull(beautyRaw), orNull(beautyText),
							notes, partial, orNull(verdict), hash)));

	/**
	 * The half of a Town that is its people and its Plots. Split out because
	 * {@code RecordCodecBuilder} groups at most sixteen fields and a Town has
	 * twenty.
	 */
	private record Content(
			List<Plot> plots,
			List<Household> households,
			List<Resident> residents,
			List<Notice> notices,
			int greenDays,
			int redDays,
			Optional<Integer> distressSince,
			Map<String, Integer> departures) {
	}

	private static final Codec<Content> CONTENT = RecordCodecBuilder.create(i -> i.group(
			PLOT.listOf().fieldOf("plots").forGetter(Content::plots),
			HOUSEHOLD.listOf().fieldOf("households").forGetter(Content::households),
			RESIDENT.listOf().fieldOf("residents").forGetter(Content::residents),
			NOTICE.listOf().fieldOf("notices").forGetter(Content::notices),
			Codec.INT.fieldOf("greenDays").forGetter(Content::greenDays),
			Codec.INT.fieldOf("redDays").forGetter(Content::redDays),
			Codec.INT.optionalFieldOf("distressSince").forGetter(Content::distressSince),
			Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("departures")
					.forGetter(Content::departures))
			.apply(i, Content::new));

	/**
	 * M2's four additions to Town — the change hash and the Reviewer's Visit
	 * bookkeeping (docs/m2/rules-notes.md) — folded into one field for the
	 * same 16-field-cap reason as {@link Content}.
	 */
	private record Visits(long changeHash, Optional<Integer> nextVisitOn,
			Optional<ifybi.rules.domain.Review> review, long lastVisitHash) {
	}

	private static final Codec<Visits> VISITS = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("changeHash").forGetter(Visits::changeHash),
			Codec.INT.optionalFieldOf("nextVisitOn").forGetter(Visits::nextVisitOn),
			REVIEW.optionalFieldOf("review").forGetter(Visits::review),
			Codec.LONG.fieldOf("lastVisitHash").forGetter(Visits::lastVisitHash))
			.apply(i, Visits::new));

	public static final Codec<Town> TOWN = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("id").forGetter(Town::id),
			Codec.STRING.fieldOf("name").forGetter(Town::name),
			TIER.fieldOf("tier").forGetter(Town::tier),
			Codec.INT.fieldOf("foundedOn").forGetter(Town::foundedOn),
			Codec.INT.fieldOf("lastDawn").forGetter(Town::lastDawn),
			CLAIM.fieldOf("claim").forGetter(Town::claim),
			LINK.fieldOf("link").forGetter(Town::link),
			LEDGER.fieldOf("ledger").forGetter(Town::ledger),
			NEEDS.fieldOf("needs").forGetter(Town::needs),
			SCORE.fieldOf("score").forGetter(Town::score),
			Codec.DOUBLE.fieldOf("beauty").forGetter(Town::beauty),
			ROADS.fieldOf("roads").forGetter(Town::roads),
			CONTENT.fieldOf("content").forGetter(t -> new Content(
					List.copyOf(t.plots().values()),
					List.copyOf(t.households().values()),
					List.copyOf(t.residents().values()),
					t.notices(),
					t.greenDays(),
					t.redDays(),
					Optional.ofNullable(t.distressSince()),
					t.departures())),
			VISITS.fieldOf("visits").forGetter(t -> new Visits(t.changeHash(),
					Optional.ofNullable(t.nextVisitOn()), Optional.ofNullable(t.review()),
					t.lastVisitHash())))
			.apply(i, (id, name, tier, founded, lastDawn, claim, link, ledger, needs, score,
					beauty, roads, content, visits) -> new Town(id, name, tier, founded, lastDawn,
							claim, link, ledger, needs, score, beauty, roads,
							byId(content.plots(), Plot::id),
							byId(content.households(), Household::id),
							byId(content.residents(), Resident::id),
							content.notices(), content.greenDays(), content.redDays(),
							orNull(content.distressSince()), content.departures(),
							visits.changeHash(), orNull(visits.nextVisitOn()),
							orNull(visits.review()), visits.lastVisitHash())));

	private static <T> Map<UUID, T> byId(List<T> items, java.util.function.Function<T, UUID> id) {
		Map<UUID, T> out = new LinkedHashMap<>();
		for (T item : items) {
			out.put(id.apply(item), item);
		}
		return out;
	}
}
