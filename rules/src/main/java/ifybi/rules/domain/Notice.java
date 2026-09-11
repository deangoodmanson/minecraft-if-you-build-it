package ifybi.rules.domain;

import ifybi.rules.world.Pos;
import java.util.UUID;

/**
 * An active warning (docs/02-domain-model.md). Text is already in words.
 *
 * @param expiresOn grace end for a spot check
 * @param at        where, for a breach or a dark road; null when the notice
 *                  names no single place
 */
public record Notice(NoticeKind kind, UUID plot, String text, int issuedOn, int expiresOn,
                     Pos at) {

    /** The pre-M2 shape, for callers that name no place. */
    public Notice(NoticeKind kind, UUID plot, String text, int issuedOn, int expiresOn) {
        this(kind, plot, text, issuedOn, expiresOn, null);
    }

    public boolean active(int today) {
        return today <= expiresOn;
    }
}
