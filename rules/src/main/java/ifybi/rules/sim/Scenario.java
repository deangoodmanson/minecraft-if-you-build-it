package ifybi.rules.sim;

import ifybi.rules.Config;

/** One simulator scenario. Runs the rules and returns a Markdown section body. */
public interface Scenario {

    /** Short id, used in the report's table of contents. */
    String id();

    /** The section heading. */
    String title();

    /** Run and return Markdown, without the heading. */
    String run(Config cfg, long seed);
}
