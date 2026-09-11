package ifybi.rules.domain;

/** Closed set from docs/02-domain-model.md. */
public enum NoticeKind {
    SPOT_CHECK_FAILED,
    TREASURY_FULL,
    OUTPUT_FULL,
    PAYROLL_UNPAID,
    GRANARY_EMPTY,
    NEED_RED,
    GROWTH_HALTED,
    RESIDENT_LEFT,
    LINK_BROKEN
}
