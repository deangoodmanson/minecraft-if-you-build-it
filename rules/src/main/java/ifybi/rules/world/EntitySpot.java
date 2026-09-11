package ifybi.rules.world;

/**
 * One entity the reader copied into the {@link Snapshot}, as a kind and a block
 * position. Entities matter to two checks and to nothing else, so the copy is
 * deliberately this small (ADR-0005: the reader hands over plain data):
 *
 * <ul>
 * <li><b>Furnishings.</b> Paintings, item frames and glow item frames are
 *     entities, not blocks, and count toward the House's "three distinct
 *     furnishing blocks" and toward the per-Job lists once the reader copies them
 *     (docs/mechanics/03-structures.md, "Grade"; M1b). An armour stand is the
 *     "and similar" of that list.
 * <li><b>Yards.</b> A Butcher counts cows, pigs, chickens and rabbits inside its
 *     yard and a Shepherd counts sheep (03, "The work area"). Nothing else about
 *     an animal is read: not its age, its health, or its name.
 * </ul>
 *
 * <p><b>What the reader must guarantee.</b> {@code kind} is one of the constants
 * below, so the rules never see a Minecraft entity type; an entity of any other
 * kind is simply not copied. {@code pos} is the <b>block</b> position the entity
 * stands in, the floor of its coordinates, because every check here is a
 * containment test against a column or an enclosure and nothing needs the
 * fraction. Order is stable, and two snapshots of the same world give the same
 * list.
 *
 * @param kind one of the constants on this record
 * @param pos  the block position the entity stands in
 */
public record EntitySpot(String kind, Pos pos) {

    // Furnishings (03, "Grade").
    public static final String PAINTING = "painting";
    public static final String ITEM_FRAME = "itemFrame";
    public static final String GLOW_ITEM_FRAME = "glowItemFrame";
    public static final String ARMOR_STAND = "armorStand";

    // What a yard counts (03, "The work area").
    public static final String COW = "cow";
    public static final String PIG = "pig";
    public static final String CHICKEN = "chicken";
    public static final String RABBIT = "rabbit";
    public static final String SHEEP = "sheep";

    public EntitySpot {
        if (kind == null || kind.isBlank()) {
            throw new IllegalArgumentException("an EntitySpot needs a kind");
        }
        if (pos == null) {
            throw new IllegalArgumentException("an EntitySpot needs a position");
        }
    }

    public static EntitySpot of(String kind, int x, int y, int z) {
        return new EntitySpot(kind, new Pos(x, y, z));
    }

    public boolean is(String other) {
        return kind.equals(other);
    }

    /**
     * The furnishing category this entity counts as, or null when it is not a
     * furnishing. Paintings, item frames and glow item frames are one kind,
     * {@link Block#PAINTING}: three item frames in a row are decoration, not
     * three of the five things a Grade asks for.
     */
    public String furnishing() {
        return switch (kind) {
            case PAINTING, ITEM_FRAME, GLOW_ITEM_FRAME -> Block.PAINTING;
            case ARMOR_STAND -> Block.ARMOR_STAND;
            default -> null;
        };
    }

    /** A cow, a pig, a chicken, a rabbit, or a sheep: what a yard counts (03). */
    public boolean animal() {
        return switch (kind) {
            case COW, PIG, CHICKEN, RABBIT, SHEEP -> true;
            default -> false;
        };
    }

    /** The Butcher's animals: "Cows, pigs, chickens, or rabbits inside it" (03). */
    public boolean meatAnimal() {
        return switch (kind) {
            case COW, PIG, CHICKEN, RABBIT -> true;
            default -> false;
        };
    }

    public Column column() {
        return pos.column();
    }
}
