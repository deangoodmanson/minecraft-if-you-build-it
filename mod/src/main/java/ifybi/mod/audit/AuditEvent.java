package ifybi.mod.audit;

/**
 * One line of the audit trail (docs/07-testing.md, "Audit trail"): a fixed,
 * grep-able {@code tag} — one of {@code inspect}, {@code agent}, {@code
 * review}, {@code rating}, {@code arrive}, {@code leave}, {@code promote},
 * {@code notice} — and the already-formatted rest of the line.
 *
 * <p>Collected on the worker, inside {@code ifybi.mod.dawn.TownDawn}, for
 * whatever a dawn observed that only the worker can see (an Appeal's
 * before/after, the Agent's outcome kind, whether an inspection was
 * requested or a spot check); written to {@code dawns.md} by {@code
 * ifybi.mod.audit.Audit}, on the server thread, once the dawn's {@code
 * Result} has been applied. A plain {@code (tag, text)} pair rather than a
 * typed hierarchy: {@code TownDawn} only ever needs to format one line and
 * append it, and {@code Audit} only ever needs to prefix it with the tag and
 * write it — nothing downstream branches on which kind of event this is.
 */
public record AuditEvent(String tag, String text) {

	/** {@code "- [tag] text"}, the exact bullet line written to {@code dawns.md}. */
	public String line() {
		return "- [" + tag + "] " + text;
	}
}
