package ifybi.mod.world;

import ifybi.mod.dawn.EffectApplier;
import ifybi.mod.state.ModConfig;
import ifybi.mod.state.TownState;
import ifybi.rules.Config;
import ifybi.rules.claim.BorderCheck;
import ifybi.rules.domain.Claim;
import ifybi.rules.domain.Ledger;
import ifybi.rules.domain.Tier;
import ifybi.rules.domain.Town;
import ifybi.rules.inspector.InspectionRules;
import ifybi.rules.tiers.TierRules;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Promotion (docs/mechanics/09-charter-tiers.md, "The process"): the request a
 * player makes with {@code /town promote}, and the grant a passed promotion
 * Visit hands out.
 */
public final class Promotion {

	private static final Logger LOG = LoggerFactory.getLogger("ifybi/world");

	private Promotion() {
	}

	/** What {@code /town promote} gets back. */
	public record Outcome(boolean success, String message, List<String> unmet) {

		public static Outcome success(String message) {
			return new Outcome(true, message, List.of());
		}

		public static Outcome failure(List<String> unmet) {
			return new Outcome(false, "Not ready to promote", unmet);
		}
	}

	/**
	 * "The mod checks the deterministic requirements immediately and refuses
	 * with the list of unmet ones" (09, "The process", step 1). Uses the
	 * cheap, already-stored-on-the-Town check ({@link TierRules#check}) rather
	 * than a fresh survey, so a player is answered the moment they type the
	 * command; the thorough check with a live road measure runs at the Visit
	 * itself ({@link TierRules#unmet}), inside the dawn.
	 */
	public static Outcome request(TownState state, ServerPlayer by) {
		Config cfg = ModConfig.get();
		TierRules.Check check = TierRules.check(cfg, state.town);
		if (check.next() == null) {
			return Outcome.failure(List.of("Already a City"));
		}
		if (!check.unmet().isEmpty()) {
			return Outcome.failure(check.unmet());
		}
		state.promotionRequested = true;
		int today = state.town.lastDawn();
		state.town = state.town.withNextVisitOn(today + cfg.i("review.promotionVisitDays"));
		return Outcome.success("The Reviewer will visit tomorrow");
	}

	/** The unmet requirements right now, for the Promotion screen. */
	public static List<String> unmetNow(TownState state) {
		return TierRules.check(ModConfig.get(), state.town).unmet();
	}

	/**
	 * Whether the fee's <b>materials</b> line is genuinely sitting in the
	 * Treasury chest right now — the same live count {@link #grant} itself
	 * spends from ({@link Containers#count}), not a tracked ledger field. Used
	 * by the Promotion screen so "in the Treasury"/"missing" means what it says
	 * (docs/m2/ui-notes.md, "Placeholders": this used to be answered with the
	 * currency-only flag alone because the screens half had no access to a real
	 * chest).
	 */
	public static boolean materialsInTreasury(ServerLevel level, TownState state, String materials) {
		if (materials == null || materials.isBlank()) {
			return true;
		}
		Container chest = state.treasury == null ? null : Containers.at(level, state.treasury);
		return chest != null && hasMaterials(chest, materials);
	}

	/** A promotion Visit's verdict failed: clear the request and say why. */
	public static void refuse(ServerLevel level, TownState state, List<String> unmet) {
		state.promotionRequested = false;
		announce(level, state, "Promotion refused: " + String.join("; ", unmet));
	}

	/**
	 * Called by the dawn once a promotion Visit's verdict passed: the fee, the
	 * grown Claim, and the banner stripe (09, "The process", step 3). Server
	 * thread only — this touches the Treasury chest and re-surveys the Border.
	 */
	public static void grant(ServerLevel level, TownState state, int today) {
		Config cfg = ModConfig.get();
		state.promotionRequested = false;
		Tier from = state.town.tier();
		Tier next = from.next();
		if (next == null) {
			return;
		}
		TierRules.Fee fee = TierRules.fee(cfg, from);
		Container chest = state.treasury == null ? null : Containers.at(level, state.treasury);

		if (chest == null || !hasMaterials(chest, fee.materials())) {
			announce(level, state, "Promotion needs " + fee.materials() + " in the Treasury");
			return;
		}

		// The currency part: the ledger first, the chest for the rest
		// (09: "Charter fees are paid from the Treasury chest and ledger").
		// The chest's real contents are counted here rather than trusted from
		// the ledger's own tracked count, which is the existing settlement
		// code's own habit (EconomyRules.settleRent validates against the live
		// world too) and is what lets a player who simply drops currency into
		// the Treasury pay a fee with it.
		double peg = cfg.d("currency.marksPerUnit");
		Ledger before = state.town.ledger();
		double owed = fee.marks() - before.marks();
		long unitsTaken = 0;
		double marksAfter;
		if (owed > 0) {
			long chestUnits = Containers.count(chest, EffectApplier.currencyItem(cfg));
			unitsTaken = Math.min((long) Math.ceil(owed / peg), chestUnits);
			marksAfter = before.marks() + unitsTaken * peg - fee.marks();
		} else {
			marksAfter = before.marks() - fee.marks();
		}
		if (unitsTaken > 0) {
			int taken = Containers.take(chest, EffectApplier.currencyItem(cfg), (int) unitsTaken);
			unitsTaken = taken;
		}
		takeMaterials(chest, fee.materials());

		Ledger ledger = before.withMarks(marksAfter)
				.withTreasury(Math.max(0, before.treasuryUnits() - unitsTaken));
		Town promoted = TierRules.promote(cfg, state.town.withLedger(ledger), today);

		// Re-run the Border survey at the new Tier's search box and store the
		// grown Claim (09: "the Claim grows"). The town's own flags stand at
		// the new Tier too, so the survey opens their lines exactly as the
		// dawn's own will (02, "Flags").
		BorderCheck border = Founding.surveyNow(level, state.hall, next, state.emblem);
		Claim claim = InspectionRules.claim(border, today);
		state.town = promoted.withClaim(claim);

		addBannerStripe(level, state);
		announce(level, state, "Promoted to " + capitalize(next.key()));
	}

	private static boolean hasMaterials(Container chest, String materials) {
		Parsed m = parse(materials);
		return m.item() != null && Containers.count(chest, m.item()) >= m.count();
	}

	private static void takeMaterials(Container chest, String materials) {
		Parsed m = parse(materials);
		if (m.item() != null) {
			Containers.take(chest, m.item(), m.count());
		}
	}

	private record Parsed(Item item, int count) {
	}

	/** {@code "16 lanterns"}, {@code "64 glass"}, {@code "1 beacon"} (09, "The ladder"). */
	private static Parsed parse(String materials) {
		String[] parts = materials.trim().split("\\s+", 2);
		if (parts.length != 2) {
			return new Parsed(null, 0);
		}
		int count;
		try {
			count = Integer.parseInt(parts[0]);
		} catch (NumberFormatException e) {
			return new Parsed(null, 0);
		}
		String word = parts[1].toLowerCase(Locale.ROOT).strip();
		String singular = word.endsWith("s") && !word.equals("glass") ? word.substring(0, word.length() - 1)
				: word;
		Item item = BuiltInRegistries.ITEM
				.getValue(ResourceLocation.withDefaultNamespace(singular.replace(' ', '_')));
		return new Parsed(item, count);
	}

	/**
	 * "The Charter banner at the Town Hall gains a stripe" (09, "The process").
	 * Best-effort: the banner block is looked for at, above, or beside the
	 * hall, and a {@code stripe_bottom} layer in the banner's own colour is
	 * appended. Never blocks the promotion itself if the block or the pattern
	 * cannot be found or applied.
	 */
	private static void addBannerStripe(ServerLevel level, TownState state) {
		try {
			BannerStripe.add(level, state);
		} catch (Throwable e) {
			LOG.warn("{}: could not add a Charter banner stripe: {}", state.town.name(), e.toString());
		}
	}

	private static void announce(ServerLevel level, TownState state, String text) {
		Component line = Component.literal("[" + state.town.name() + "] " + text);
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			if (state.isMember(player.getUUID())) {
				player.sendSystemMessage(line);
				player.displayClientMessage(line, true);
			}
		}
		LOG.info("{}: {}", state.town.name(), text);
	}

	private static String capitalize(String key) {
		return key.isEmpty() ? key : Character.toUpperCase(key.charAt(0)) + key.substring(1);
	}
}
