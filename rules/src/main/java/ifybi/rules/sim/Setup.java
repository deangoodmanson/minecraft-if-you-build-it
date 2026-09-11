package ifybi.rules.sim;

import ifybi.rules.domain.Claim;
import ifybi.rules.domain.Link;
import ifybi.rules.domain.Needs;
import ifybi.rules.domain.RoadQuality;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import java.util.UUID;

/** Builders for synthetic towns. Convenience for scenarios; not a game rule. */
public final class Setup {

    private Setup() {
    }

    /**
     * Found a Hamlet with the given world measurements and register its
     * environment. Everything here is an input the reader would supply.
     */
    public static UUID found(World world, String name, TownEnv env, RoadQuality roads,
                             Link link, double beauty) {
        UUID id = world.newId();
        Town t = Town.founded(id, name, world.day(),
                Claim.sealed(Tier.HAMLET.claimArea(world.config()), world.day()),
                link, roads,
                Needs.of(env.baseSafety(), 100, 100),
                beauty);
        world.add(t, env);
        return id;
    }

    /** A town with everything green, well roaded and close to a hub. */
    public static UUID goodTown(World world, String name, int appeal, double beauty) {
        return found(world, name,
                new TownEnv(90, 10, false, 1_000_000, 0.0, appeal),
                new RoadQuality(1.0, 0.95, 0.7, 0.9),
                Link.connected(400, 0.9, world.day()),
                beauty);
    }

    /** A town that is further out, dimmer, and rougher. */
    public static UUID plainTown(World world, String name, int appeal, double beauty,
                                 int linkLength, double litShare) {
        return found(world, name,
                new TownEnv(75, 10, false, 1_000_000, 0.0, appeal),
                new RoadQuality(1.0, 0.6, 0.4, 0.6),
                Link.connected(linkLength, litShare, world.day()),
                beauty);
    }
}
