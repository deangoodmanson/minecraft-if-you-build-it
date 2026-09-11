package ifybi.rules.domain;

import ifybi.rules.Config;
import java.util.List;

/**
 * What an Ore Mine is for (docs/mechanics/13-mines.md). The currency item's ore
 * is always excluded by rule, not by tuning.
 */
public enum Product {
    COAL("coal", List.of("minecraft:coal_ore", "minecraft:deepslate_coal_ore")),
    COPPER("copper", List.of("minecraft:copper_ore", "minecraft:deepslate_copper_ore")),
    IRON("iron", List.of("minecraft:iron_ore", "minecraft:deepslate_iron_ore")),
    GOLD("gold", List.of("minecraft:gold_ore", "minecraft:deepslate_gold_ore")),
    REDSTONE("redstone", List.of("minecraft:redstone_ore", "minecraft:deepslate_redstone_ore")),
    LAPIS("lapis", List.of("minecraft:lapis_ore", "minecraft:deepslate_lapis_ore")),
    STONE("stone", List.of("minecraft:stone")),
    DEEPSLATE("deepslate", List.of("minecraft:deepslate")),
    ANDESITE("andesite", List.of("minecraft:andesite")),
    DIORITE("diorite", List.of("minecraft:diorite")),
    GRANITE("granite", List.of("minecraft:granite")),
    TUFF("tuff", List.of("minecraft:tuff"));

    private final String key;
    private final List<String> blockIds;

    Product(String key, List<String> blockIds) {
        this.key = key;
        this.blockIds = blockIds;
    }

    public String key() {
        return key;
    }

    /**
     * The block ids this product <em>is</em> underground: an ore's regular and
     * deepslate variants, or the one id a stone product is. What
     * {@link ifybi.rules.world.Block#product()} is built from, and what
     * {@link #refusal} and {@link #allowed} check against the excluded ids
     * (docs/mechanics/13-mines.md, "The field"; "Never").
     */
    public List<String> blockIds() {
        return blockIds;
    }

    /** The Product a block id names, ore variants and stone ids alike, or null. */
    public static Product byBlockId(String id) {
        for (Product p : values()) {
            if (p.blockIds.contains(id)) {
                return p;
            }
        }
        return null;
    }

    public static Product of(String key) {
        for (Product p : values()) {
            if (p.key.equalsIgnoreCase(key)) {
                return p;
            }
        }
        throw new IllegalArgumentException("no Product '" + key + "'");
    }

    private static final String ANCIENT_DEBRIS = "minecraft:ancient_debris";

    /**
     * Configured, and not the currency item's ore or ancient debris
     * (13, "Never"). A {@code [Mine]} sign naming a refused product is turned
     * away with {@link #refusal}.
     */
    public boolean allowed(Config c) {
        if (!c.list("mines.products").contains(key)) {
            return false;
        }
        if (blockIds.contains(ANCIENT_DEBRIS)) {
            return false;
        }
        for (String currencyOreId : currencyOreIds(c)) {
            if (blockIds.contains(currencyOreId)) {
                return false;
            }
        }
        return true;
    }

    /** The refusal text for a {@code [Mine]} sign naming this product, or null when it is allowed. */
    public String refusal(Config c) {
        if (allowed(c)) {
            return null;
        }
        if (!c.list("mines.products").contains(key)) {
            return "Not a mine product: " + key;
        }
        return "Never a mine product, the currency item or ancient debris: " + key;
    }

    /**
     * The currency item's ore block ids, regular and deepslate: vanilla names
     * every mineable item's ore {@code <item>_ore} / {@code deepslate_<item>_ore},
     * which is the convention every currency item this game supports follows
     * (diamond, emerald, iron, gold, copper, redstone, lapis, coal).
     */
    private static List<String> currencyOreIds(Config c) {
        String item = c.str("currency.item");
        String name = item.substring(item.indexOf(':') + 1);
        return List.of("minecraft:" + name + "_ore", "minecraft:deepslate_" + name + "_ore");
    }

    /**
     * Share of the <em>solid rock</em> of a 17-level field that is this product at
     * its best depth line, measured on real 1.21.8 chunks (docs/sim/densities.md).
     * A sweep only meets rock, so this is the number the payout and the survey
     * both use (docs/mechanics/15-mine-yields.md).
     */
    public double density(Config c) {
        return c.d("mines.density." + key);
    }

    /** The y whose 17-level field is the richest rock for this product. */
    public int bestDepth(Config c) {
        return c.i("mines.bestDepth." + key);
    }

    /** Mark value of one delivered ITEM, from the mark table in 06. */
    public double marks(Config c) {
        return c.d("mines.marks." + key);
    }

    /** What one block drops to a plain pickaxe; copper, redstone and lapis multi-drop. */
    public double itemsPerBlock(Config c) {
        return c.d("mines.itemsPerBlock." + key);
    }

    /**
     * Share of swept product blocks that comes up usable. Stone and deepslate are
     * most of the ground so a tenth is plenty; ores and the decorative stones are
     * kept whole (13, "The field").
     */
    public double recovery(Config c) {
        return c.d("mines.recovery." + key);
    }

    /** Stones are quarried, not mined; it changes only how the doc talks about them. */
    public boolean isStone(Config c) {
        return c.bool("mines.stoneProduct." + key);
    }
}
