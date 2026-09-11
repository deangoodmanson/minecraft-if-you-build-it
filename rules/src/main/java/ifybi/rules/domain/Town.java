package ifybi.rules.domain;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A claim, its structures, its residents, and its records
 * (docs/02-domain-model.md). Immutable: every rule takes a Town and returns a
 * new one, so a dawn is a fold and a test is a single call.
 *
 * @param greenDays        consecutive dawns with every basic need green; a
 *                         promotion requirement
 * @param redDays          consecutive dawns with any need red; distress at
 *                         {@code needs.distressDays}
 * @param distressSince    the day distress began, or null
 * @param departures       counter per reason, for the Review
 * @param changeHash       rolled from block changes inside the Claim; what tells
 *                         the Reviewer a Visit is worth another look ({@link
 *                         ifybi.rules.review.ReviewRules#nextVisit})
 * @param nextVisitOn      set when the change hash moves after a Visit; null
 *                         while the town is unchanged since its last one
 * @param review           the latest Visit, or null before the first
 * @param lastVisitHash    the change hash the last Visit judged
 */
public record Town(
        UUID id,
        String name,
        Tier tier,
        int foundedOn,
        int lastDawn,
        Claim claim,
        Link link,
        Ledger ledger,
        Needs needs,
        Score score,
        double beauty,
        RoadQuality roads,
        Map<UUID, Plot> plots,
        Map<UUID, Household> households,
        Map<UUID, Resident> residents,
        List<Notice> notices,
        int greenDays,
        int redDays,
        Integer distressSince,
        Map<String, Integer> departures,
        long changeHash,
        Integer nextVisitOn,
        Review review,
        long lastVisitHash) {

    public Town {
        // Insertion-ordered, immutable copies. Map.copyOf iterates in a
        // per-JVM salted order, which made a dawn replay differently across
        // processes, against ADR-0005's promise that a seeded dawn replays.
        plots = ordered(plots);
        households = ordered(households);
        residents = ordered(residents);
        notices = List.copyOf(notices);
        departures = ordered(departures);
    }

    /** The pre-M2 shape: no change hash, no Visit yet scheduled or recorded. */
    public Town(UUID id, String name, Tier tier, int foundedOn, int lastDawn, Claim claim,
               Link link, Ledger ledger, Needs needs, Score score, double beauty,
               RoadQuality roads, Map<UUID, Plot> plots, Map<UUID, Household> households,
               Map<UUID, Resident> residents, List<Notice> notices, int greenDays, int redDays,
               Integer distressSince, Map<String, Integer> departures) {
        this(id, name, tier, foundedOn, lastDawn, claim, link, ledger, needs, score, beauty,
                roads, plots, households, residents, notices, greenDays, redDays, distressSince,
                departures, 0L, null, null, 0L);
    }

    private static <K, V> Map<K, V> ordered(Map<K, V> map) {
        return java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(map));
    }

    public static Town founded(UUID id, String name, int day, Claim claim, Link link,
                               RoadQuality roads, Needs needs, double beauty) {
        return new Town(id, name, Tier.HAMLET, day, day, claim, link, Ledger.empty(), needs,
                Score.neutral(beauty), beauty, roads, Map.of(), Map.of(), Map.of(), List.of(),
                0, 0, null, Map.of());
    }

    // ---- derived views -------------------------------------------------

    public List<Plot> housePlots() {
        return plots.values().stream().filter(Plot::isHouse).toList();
    }

    public List<Plot> workplacePlots() {
        return plots.values().stream().filter(p -> p.kind() == PlotKind.WORKPLACE).toList();
    }

    public List<Plot> minePlots() {
        return plots.values().stream().filter(p -> p.kind() == PlotKind.MINE).toList();
    }

    /** Every member of every Household, children included; what the Tier cap counts. */
    public int residentCount() {
        return residents.size();
    }

    public boolean inDistress() {
        return distressSince != null;
    }

    /** The Tier's rent column falls to Hamlet while a town is in distress (07, 09). */
    public Tier rentTier() {
        return inDistress() ? Tier.HAMLET : tier;
    }

    public List<Resident> workers() {
        return residents.values().stream().filter(Resident::isWorker).toList();
    }

    public List<Resident> children() {
        return residents.values().stream().filter(Resident::isChild).toList();
    }

    // ---- withers -------------------------------------------------------

    public Town withTier(Tier t) {
        return new Town(id, name, t, foundedOn, lastDawn, claim, link, ledger, needs, score,
                beauty, roads, plots, households, residents, notices, greenDays, redDays,
                distressSince, departures, changeHash, nextVisitOn, review, lastVisitHash);
    }

    public Town withDay(int day) {
        return new Town(id, name, tier, foundedOn, day, claim, link, ledger, needs, score,
                beauty, roads, plots, households, residents, notices, greenDays, redDays,
                distressSince, departures, changeHash, nextVisitOn, review, lastVisitHash);
    }

    public Town withClaim(Claim c) {
        return new Town(id, name, tier, foundedOn, lastDawn, c, link, ledger, needs, score,
                beauty, roads, plots, households, residents, notices, greenDays, redDays,
                distressSince, departures, changeHash, nextVisitOn, review, lastVisitHash);
    }

    public Town withLink(Link l) {
        return new Town(id, name, tier, foundedOn, lastDawn, claim, l, ledger, needs, score,
                beauty, roads, plots, households, residents, notices, greenDays, redDays,
                distressSince, departures, changeHash, nextVisitOn, review, lastVisitHash);
    }

    public Town withLedger(Ledger l) {
        return new Town(id, name, tier, foundedOn, lastDawn, claim, link, l, needs, score,
                beauty, roads, plots, households, residents, notices, greenDays, redDays,
                distressSince, departures, changeHash, nextVisitOn, review, lastVisitHash);
    }

    public Town withNeeds(Needs n) {
        return new Town(id, name, tier, foundedOn, lastDawn, claim, link, ledger, n, score,
                beauty, roads, plots, households, residents, notices, greenDays, redDays,
                distressSince, departures, changeHash, nextVisitOn, review, lastVisitHash);
    }

    public Town withScore(Score s) {
        return new Town(id, name, tier, foundedOn, lastDawn, claim, link, ledger, needs, s,
                beauty, roads, plots, households, residents, notices, greenDays, redDays,
                distressSince, departures, changeHash, nextVisitOn, review, lastVisitHash);
    }

    public Town withBeauty(double b) {
        return new Town(id, name, tier, foundedOn, lastDawn, claim, link, ledger, needs, score,
                b, roads, plots, households, residents, notices, greenDays, redDays,
                distressSince, departures, changeHash, nextVisitOn, review, lastVisitHash);
    }

    public Town withRoads(RoadQuality r) {
        return new Town(id, name, tier, foundedOn, lastDawn, claim, link, ledger, needs, score,
                beauty, r, plots, households, residents, notices, greenDays, redDays,
                distressSince, departures, changeHash, nextVisitOn, review, lastVisitHash);
    }

    public Town withPlots(Map<UUID, Plot> p) {
        return new Town(id, name, tier, foundedOn, lastDawn, claim, link, ledger, needs, score,
                beauty, roads, p, households, residents, notices, greenDays, redDays,
                distressSince, departures, changeHash, nextVisitOn, review, lastVisitHash);
    }

    public Town withPlot(Plot p) {
        Map<UUID, Plot> m = new LinkedHashMap<>(plots);
        m.put(p.id(), p);
        return withPlots(m);
    }

    public Town withHouseholds(Map<UUID, Household> h) {
        return new Town(id, name, tier, foundedOn, lastDawn, claim, link, ledger, needs, score,
                beauty, roads, plots, h, residents, notices, greenDays, redDays,
                distressSince, departures, changeHash, nextVisitOn, review, lastVisitHash);
    }

    public Town withResidents(Map<UUID, Resident> r) {
        return new Town(id, name, tier, foundedOn, lastDawn, claim, link, ledger, needs, score,
                beauty, roads, plots, households, r, notices, greenDays, redDays,
                distressSince, departures, changeHash, nextVisitOn, review, lastVisitHash);
    }

    public Town withResident(Resident r) {
        Map<UUID, Resident> m = new LinkedHashMap<>(residents);
        m.put(r.id(), r);
        return withResidents(m);
    }

    public Town withNotices(List<Notice> n) {
        return new Town(id, name, tier, foundedOn, lastDawn, claim, link, ledger, needs, score,
                beauty, roads, plots, households, residents, n, greenDays, redDays,
                distressSince, departures, changeHash, nextVisitOn, review, lastVisitHash);
    }

    public Town withNotice(Notice n) {
        List<Notice> l = new ArrayList<>(notices);
        l.add(n);
        return withNotices(l);
    }

    public Town withClocks(int greenDays, int redDays, Integer distressSince) {
        return new Town(id, name, tier, foundedOn, lastDawn, claim, link, ledger, needs, score,
                beauty, roads, plots, households, residents, notices, greenDays, redDays,
                distressSince, departures, changeHash, nextVisitOn, review, lastVisitHash);
    }

    public Town withDeparture(String reason, int count) {
        Map<String, Integer> m = new LinkedHashMap<>(departures);
        m.merge(reason, count, Integer::sum);
        return new Town(id, name, tier, foundedOn, lastDawn, claim, link, ledger, needs, score,
                beauty, roads, plots, households, residents, notices, greenDays, redDays,
                distressSince, m, changeHash, nextVisitOn, review, lastVisitHash);
    }

    public Town withChangeHash(long h) {
        return new Town(id, name, tier, foundedOn, lastDawn, claim, link, ledger, needs, score,
                beauty, roads, plots, households, residents, notices, greenDays, redDays,
                distressSince, departures, h, nextVisitOn, review, lastVisitHash);
    }

    public Town withNextVisitOn(Integer day) {
        return new Town(id, name, tier, foundedOn, lastDawn, claim, link, ledger, needs, score,
                beauty, roads, plots, households, residents, notices, greenDays, redDays,
                distressSince, departures, changeHash, day, review, lastVisitHash);
    }

    public Town withReview(Review r) {
        return new Town(id, name, tier, foundedOn, lastDawn, claim, link, ledger, needs, score,
                beauty, roads, plots, households, residents, notices, greenDays, redDays,
                distressSince, departures, changeHash, nextVisitOn, r, lastVisitHash);
    }

    public Town withLastVisitHash(long h) {
        return new Town(id, name, tier, foundedOn, lastDawn, claim, link, ledger, needs, score,
                beauty, roads, plots, households, residents, notices, greenDays, redDays,
                distressSince, departures, changeHash, nextVisitOn, review, h);
    }
}
