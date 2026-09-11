package ifybi.mod.state;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import ifybi.rules.Config;

/**
 * One Safety incident and its decay (docs/mechanics/07-basic-needs.md,
 * "Incidents"). Incidents "are events, not states, and they decay":
 *
 * <table>
 * <tr><th>Event</th><th>Penalty</th><th>Decays over</th></tr>
 * <tr><td>Hostile mob within 8 blocks of a Puppet</td><td>3</td><td>1 day</td></tr>
 * <tr><td>Puppet killed by a hostile mob</td><td>15</td><td>3 days</td></tr>
 * <tr><td>Explosion inside the Claim</td><td>10</td><td>3 days</td></tr>
 * </table>
 *
 * <p>The penalties and the decay windows are config, not constants: the doc's
 * numbers are {@code needs.safety.incident.*} and
 * {@code needs.safety.incidentDecay.*} in {@code config/ifybi.toml}. The
 * standing penalty is the full penalty on the day it happened, falling linearly
 * to nothing at the end of its window, so a town that is attacked once recovers
 * on a schedule the player can watch.
 *
 * @param kind  {@link #MOB_NEAR_PUPPET}, {@link #PUPPET_KILLED} or {@link #EXPLOSION}
 * @param onDay the Town day it happened
 */
public record Incident(String kind, int onDay) {

	public static final String MOB_NEAR_PUPPET = "mobNearPuppet";
	public static final String PUPPET_KILLED = "puppetKilled";
	public static final String EXPLOSION = "explosion";

	public static final Codec<Incident> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("kind").forGetter(Incident::kind),
			Codec.INT.fieldOf("onDay").forGetter(Incident::onDay))
			.apply(i, Incident::new));

	/** Days the penalty takes to fall to nothing. */
	public int decayDays(Config cfg) {
		return Math.max(1, cfg.i("needs.safety.incidentDecay." + kind));
	}

	/** The penalty as it stands today, or zero once it has decayed away. */
	public double penalty(Config cfg, int today) {
		int over = decayDays(cfg);
		int age = today - onDay;
		if (age < 0 || age >= over) {
			return 0;
		}
		return cfg.d("needs.safety.incident." + kind) * (1.0 - (double) age / over);
	}

	public boolean spent(Config cfg, int today) {
		return today - onDay >= decayDays(cfg);
	}
}
