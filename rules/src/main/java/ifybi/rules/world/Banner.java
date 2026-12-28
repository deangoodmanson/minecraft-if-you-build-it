package ifybi.rules.world;

/**
 * A banner standing or hanging inside a snapshot, with its emblem: the banner
 * item's id and its pattern layers in one string, as the mod's reader spells
 * it (base colour, then each layer's pattern and colour), so two banners
 * match exactly when a player could not tell them apart. A town's flags are
 * the banners whose emblem is the town's own (docs/mechanics/02, "Flags").
 *
 * @param pos    the banner block's position: its column is where it stands or,
 *               for a wall banner, the air block it hangs in
 * @param emblem the item id and pattern layers, {@code "minecraft:white_banner"}
 *               for a plain banner; a reader's own canonical form
 */
public record Banner(Pos pos, String emblem) {
}
