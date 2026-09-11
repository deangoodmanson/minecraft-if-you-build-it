package ifybi.mod.ui;

import java.util.Locale;

/**
 * A player's role in a Town: the three of
 * {@code docs/mechanics/02-towns-and-plots.md}, "Members", each including the
 * ones below it.
 *
 * <p>This is a UI-and-permission concept, not a game rule, so it lives here and
 * not in {@code ifybi.rules}: the rules never ask who is allowed to press a
 * button. Every gate the Members screen and the commands apply is one of the
 * predicates below, which is what makes them testable without a server.
 */
public enum MemberRole {
	/** Build, mark Plots, request inspections. */
	MEMBER("member"),
	/** Set prices and wages, apply for promotion, evict, invite and remove Members. */
	OWNER("owner"),
	/** Dissolve the town, add and remove Owners, transfer the Founder role. */
	FOUNDER("founder");

	private final String key;

	MemberRole(String key) {
		this.key = key;
	}

	/** The lang-file key segment: {@code ifybi.role.<key>}. */
	public String key() {
		return key;
	}

	public static MemberRole of(String key) {
		for (MemberRole role : values()) {
			if (role.key.equalsIgnoreCase(key)) {
				return role;
			}
		}

		throw new IllegalArgumentException("no MemberRole '" + key + "'");
	}

	public String lowerName() {
		return name().toLowerCase(Locale.ROOT);
	}

	/** Roles include the ones below them, so this is the whole gate. */
	public boolean atLeast(MemberRole other) {
		return ordinal() >= other.ordinal();
	}

	// ---- the gates, one per thing a screen or a command offers ----------

	/** Build, mark Plots, request an inspection: every member. */
	public boolean canRequestInspection() {
		return atLeast(MEMBER);
	}

	/** "Owners set prices and wages" (02). Founders are owners too. */
	public boolean canSetPrice() {
		return atLeast(OWNER);
	}

	/** An Appraisal is a price decision, so it sits with pricing (14). */
	public boolean canRequestAppraisal() {
		return atLeast(OWNER);
	}

	public boolean canEvict() {
		return atLeast(OWNER);
	}

	/** Apply for promotion: an economic decision, so it sits with pricing (09, 02). */
	public boolean canPromote() {
		return atLeast(OWNER);
	}

	/** Invite and remove *Members*; promoting to Owner is the Founder's (02). */
	public boolean canInvite() {
		return atLeast(OWNER);
	}

	/**
	 * An Owner may remove a Member; only the Founder may remove an Owner, since
	 * "add and remove Owners" is the Founder's line in 02.
	 */
	public boolean canRemove(MemberRole target) {
		if (target == FOUNDER) {
			return false;
		}

		return target == OWNER ? this == FOUNDER : atLeast(OWNER);
	}

	/** Promote to Owner or demote: Founder only (02, and 11's Members screen). */
	public boolean canSetRole() {
		return this == FOUNDER;
	}

	/** Transfer the Founder role: Founder only. */
	public boolean canTransferFounder() {
		return this == FOUNDER;
	}

	/** Dissolve the town: Founder only. */
	public boolean canDissolve() {
		return this == FOUNDER;
	}

	/** Owners and the Founder see the Members screen (11, Screens table). */
	public boolean canOpenMembers() {
		return atLeast(OWNER);
	}
}
