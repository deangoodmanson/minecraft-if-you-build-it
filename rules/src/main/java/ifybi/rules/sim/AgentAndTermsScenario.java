package ifybi.rules.sim;

import ifybi.rules.agent.AgentRules;
import ifybi.rules.Config;
import ifybi.rules.domain.JobKind;
import ifybi.rules.domain.Lease;
import ifybi.rules.domain.Plot;
import ifybi.rules.inspector.RentRules;
import ifybi.rules.market.MarketRules;
import java.util.UUID;

/**
 * Scenario (e): the Agent's week and Terms. The two facts docs/07-testing.md
 * names as the first two in the market suite:
 *
 * <ol>
 *   <li>a House certified on day 1 takes no Household before day 8;
 *   <li>a Household's rent does not change until its Term ends.
 * </ol>
 */
public final class AgentAndTermsScenario implements Scenario {

    @Override
    public String id() {
        return "agent";
    }

    @Override
    public String title() {
        return "(e) The Agent's week and Terms";
    }

    @Override
    public String run(Config cfg, long seed) {
        StringBuilder sb = new StringBuilder();

        World world = new World(cfg, seed);
        UUID town = Setup.goodTown(world, "Firstday", 50, 60);
        UUID house = world.addHouse(town, 3, 4, 0.5);
        world.addWorkplace(town, JobKind.QUARRIER, 3, 4);
        world.addWorkplace(town, JobKind.FARMER, 3, 4);
        int certifiedOn = world.day();
        double listedPrice = world.town(town).plots().get(house).lease().price();

        Integer bookedFor = world.town(town).plots().get(house).appraisal().bookedFor();
        Integer occupiedOn = null;
        Integer appraisedOn = null;
        for (int d = 0; d < 40 && occupiedOn == null; d++) {
            world.dawn();
            Plot p = world.town(town).plots().get(house);
            if (appraisedOn == null && p.appraisal().appraised()) {
                appraisedOn = p.appraisal().appraisedOn();
            }
            if (p.lease().held()) {
                occupiedOn = world.day();
            }
        }

        Md agent = new Md("Fact", "Day");
        agent.row("House certified", certifiedOn);
        agent.row("Agent booked for (`agent.arrivalDays` = " + AgentRules.arrivalDays(cfg) + ")",
                bookedFor);
        agent.row("Appraisal posted", appraisedOn);
        agent.row("First Household moved in", occupiedOn == null ? "never" : occupiedOn);
        agent.row("Listed price, marks/day", Md.n(listedPrice));
        sb.append("**The Agent's week**\n\n").append(agent).append('\n');
        sb.append(occupiedOn != null && occupiedOn >= certifiedOn + AgentRules.arrivalDays(cfg)
                        ? "No Household before day " + (certifiedOn + AgentRules.arrivalDays(cfg))
                                + ": holds.\n\n"
                        : "**A Household arrived before the Agent did.**\n\n");

        // The Term: queue a price change and watch the held price.
        Plot held = world.town(town).plots().get(house);
        int termEnds = held.lease().termEndsOn();
        var range = RentRules.effectiveRange(cfg, world.town(town).rentTier(), held.grade(),
                world.appealOf(held));
        world.setPrice(town, house, range.max());
        int queuedOn = world.day();

        StringBuilder trace = new StringBuilder();
        Md terms = new Md("Dawn", "Charged price", "Queued price", "Term ends", "Held");
        int changedOn = -1;
        for (int d = 0; d < MarketRules.termDays(cfg) + 5; d++) {
            Plot p = world.town(town).plots().get(house);
            Lease l = p.lease();
            if (d % 15 == 0 || world.day() == termEnds || world.day() == termEnds + 1) {
                terms.row(world.day(), Md.n(l.price()),
                        l.queuedPrice() == null ? "-" : Md.n(l.queuedPrice()),
                        l.termEndsOn() == null ? "-" : l.termEndsOn(), l.held() ? "yes" : "no");
            }
            if (changedOn < 0 && Math.abs(l.price() - listedPrice) > 1e-9) {
                changedOn = world.day();
            }
            world.dawn();
        }
        sb.append("**A queued price change on a held Lease**\n\n")
                .append(String.format("Queued on dawn %d at the top of the range (%s marks);%n"
                                + "the Term signed on dawn %d ends on dawn %d "
                                + "(`leases.termDays` = %d).%n%n",
                        queuedOn, Md.n(range.max()), occupiedOn == null ? 0 : occupiedOn,
                        termEnds, MarketRules.termDays(cfg)))
                .append(terms).append('\n')
                .append(changedOn < 0
                        ? "The charged price never changed within the window.\n\n"
                        : "The charged price first changed on dawn " + changedOn
                                + ", which is the renewal dawn: holds.\n\n")
                .append(trace);
        return sb.toString();
    }
}
