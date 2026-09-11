package ifybi.rules.sim;

/**
 * The synthetic world around one simulated town: everything the reader would
 * measure off real blocks and the rules take as an input (ADR-0005).
 *
 * @param baseSafety           the Safety the world measures each hour, before incidents
 * @param granaryTopUpDays     days of reserve the owner keeps the Granary
 *                             stocked to by hand; 0 means the town feeds itself
 * @param ownerEmptiesTreasury whether the owner keeps the Treasury chest clear
 * @param outputRoomBlocks     room in an Ore Mine's Output chest, in blocks
 * @param spotCheckFailChance  probability a spot check finds a fault
 * @param houseAppeal          the Appeal the rating service returns for this town's Houses
 * @param mineRockShare        share of a mine's field band that is solid rock.
 *                             1.0 is the deep default, everything below about
 *                             y 48; a scenario lowers it to model a shallow band
 *                             that runs through sky, sea or cave — a plains coal
 *                             mine at y 88 works about a tenth as much rock, so
 *                             it is a short mine, not a poor one
 *                             (docs/mechanics/15-mine-yields.md, "Terrain")
 */
public record TownEnv(
        double baseSafety,
        double granaryTopUpDays,
        boolean ownerEmptiesTreasury,
        long outputRoomBlocks,
        double spotCheckFailChance,
        int houseAppeal,
        double mineRockShare) {

    /** The deep default: a field cut entirely out of rock. */
    public TownEnv(double baseSafety, double granaryTopUpDays, boolean ownerEmptiesTreasury,
                   long outputRoomBlocks, double spotCheckFailChance, int houseAppeal) {
        this(baseSafety, granaryTopUpDays, ownerEmptiesTreasury, outputRoomBlocks,
                spotCheckFailChance, houseAppeal, 1.0);
    }

    public static TownEnv comfortable(int houseAppeal) {
        return new TownEnv(85, 10, false, 1_000_000, 0.0, houseAppeal);
    }

    public TownEnv withTopUpDays(double days) {
        return new TownEnv(baseSafety, days, ownerEmptiesTreasury, outputRoomBlocks,
                spotCheckFailChance, houseAppeal, mineRockShare);
    }

    public TownEnv withSafety(double s) {
        return new TownEnv(s, granaryTopUpDays, ownerEmptiesTreasury, outputRoomBlocks,
                spotCheckFailChance, houseAppeal, mineRockShare);
    }

    public TownEnv withAppeal(int appeal) {
        return new TownEnv(baseSafety, granaryTopUpDays, ownerEmptiesTreasury,
                outputRoomBlocks, spotCheckFailChance, appeal, mineRockShare);
    }

    /** How much of a mine's band is rock here: 1.0 deep, a fraction up a mountain. */
    public TownEnv withMineRockShare(double share) {
        return new TownEnv(baseSafety, granaryTopUpDays, ownerEmptiesTreasury,
                outputRoomBlocks, spotCheckFailChance, houseAppeal, share);
    }
}
