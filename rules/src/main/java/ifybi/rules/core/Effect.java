package ifybi.rules.core;

import ifybi.rules.domain.NoticeKind;
import ifybi.rules.world.Pos;
import java.util.List;
import java.util.UUID;

/**
 * What a rule asks the world to do. Rules never touch the world (ADR-0005);
 * they return Effects and the reader applies them on the next server tick. The
 * simulator ignores most of them and counts the rest.
 */
public sealed interface Effect {

    /** Whole currency items into the Treasury chest. */
    record DeliverCurrency(UUID town, int units) implements Effect {}

    /** Goods from the Job's list, at mark-table prices, in goods or split mode (12). */
    record DeliverGoods(UUID town, double marks) implements Effect {}

    /** Items into the Granary; Farmers deliver food there in every mode (12). */
    record DeliverFood(UUID town, double hungerPoints) implements Effect {}

    /** Product blocks into an Ore Mine's Output chest (13). */
    record DeliverProduct(UUID town, UUID mine, String product, int blocks) implements Effect {}

    /** A notice on the Notice Board and in chat to online members. */
    record PostNotice(UUID town, NoticeKind kind, String text) implements Effect {}

    /** A villager for a Resident that just arrived. */
    record SpawnPuppet(UUID town, UUID resident) implements Effect {}

    /** The Puppet of a Resident that left. */
    record RemovePuppet(UUID town, UUID resident) implements Effect {}

    /** A written book: the Inspector's report, an Appraisal, or a Review. */
    record SendReport(UUID town, String title, String body) implements Effect {}

    /** Charter fee materials taken from the Treasury on a pass verdict (09). */
    record TakeMaterials(UUID town, String materials) implements Effect {}

    /**
     * Whole currency items broken out of the Treasury chest to pay wages (13,
     * "Payroll"). The chest is the source of truth: the reader syncs the
     * ledger's count from the live chest before every dawn, so what payroll
     * spends is what is really there, and this is how it is spent.
     */
    record TakeCurrency(UUID town, int units) implements Effect {}

    /**
     * Found product ore swapped for plain rock: deepslate ore to
     * {@code minecraft:deepslate}, every other ore to {@code minecraft:stone},
     * the next time each position's chunk loads (13, "The field": "swept
     * product ore is replaced by plain stone the next time its chunk loads, so
     * nobody mines the same iron twice").
     */
    record SwapBlocks(UUID town, List<Pos> positions, String toBlockId) implements Effect {}
}
