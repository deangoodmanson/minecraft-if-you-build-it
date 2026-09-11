package ifybi.mod.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The Members screen's gates, straight from
 * [02 Towns and Plots], "Members": three roles, each including the ones below
 * it. Every button on a screen and every {@code /town} branch asks one of these,
 * so this is where the table is checked.
 */
class MemberRoleTest {

	@Test
	void roles_include_the_ones_below_them() {
		assertTrue(MemberRole.FOUNDER.atLeast(MemberRole.OWNER));
		assertTrue(MemberRole.FOUNDER.atLeast(MemberRole.MEMBER));
		assertTrue(MemberRole.OWNER.atLeast(MemberRole.MEMBER));
		assertFalse(MemberRole.MEMBER.atLeast(MemberRole.OWNER));
		assertFalse(MemberRole.OWNER.atLeast(MemberRole.FOUNDER));
	}

	@Test
	void a_member_may_build_and_request_an_inspection_and_nothing_else() {
		assertTrue(MemberRole.MEMBER.canRequestInspection());
		assertFalse(MemberRole.MEMBER.canSetPrice());
		assertFalse(MemberRole.MEMBER.canEvict());
		assertFalse(MemberRole.MEMBER.canInvite());
		assertFalse(MemberRole.MEMBER.canOpenMembers());
		assertFalse(MemberRole.MEMBER.canSetRole());
		assertFalse(MemberRole.MEMBER.canDissolve());
	}

	@Test
	void an_owner_prices_evicts_and_invites() {
		assertTrue(MemberRole.OWNER.canSetPrice());
		assertTrue(MemberRole.OWNER.canRequestAppraisal());
		assertTrue(MemberRole.OWNER.canEvict());
		assertTrue(MemberRole.OWNER.canInvite());
		assertTrue(MemberRole.OWNER.canOpenMembers());
	}

	@Test
	void only_the_founder_changes_roles_hands_the_town_on_or_dissolves_it() {
		assertFalse(MemberRole.OWNER.canSetRole());
		assertFalse(MemberRole.OWNER.canTransferFounder());
		assertFalse(MemberRole.OWNER.canDissolve());

		assertTrue(MemberRole.FOUNDER.canSetRole());
		assertTrue(MemberRole.FOUNDER.canTransferFounder());
		assertTrue(MemberRole.FOUNDER.canDissolve());
	}

	@Test
	void an_owner_removes_a_member_but_only_the_founder_removes_an_owner() {
		assertTrue(MemberRole.OWNER.canRemove(MemberRole.MEMBER));
		assertFalse(MemberRole.OWNER.canRemove(MemberRole.OWNER));
		assertTrue(MemberRole.FOUNDER.canRemove(MemberRole.OWNER));
		assertTrue(MemberRole.FOUNDER.canRemove(MemberRole.MEMBER));
	}

	@Test
	void nobody_removes_the_founder() {
		for (MemberRole role : MemberRole.values()) {
			assertFalse(role.canRemove(MemberRole.FOUNDER),
					role + " must not be able to remove the Founder");
		}
	}

	@Test
	void a_member_cannot_remove_anybody() {
		for (MemberRole target : MemberRole.values()) {
			assertFalse(MemberRole.MEMBER.canRemove(target));
		}
	}

	@Test
	void roles_round_trip_through_their_config_and_lang_key() {
		for (MemberRole role : MemberRole.values()) {
			assertEquals(role, MemberRole.of(role.key()));
			assertEquals(role, MemberRole.of(role.key().toUpperCase(java.util.Locale.ROOT)));
		}

		assertThrows(IllegalArgumentException.class, () -> MemberRole.of("mayor"));
	}
}
