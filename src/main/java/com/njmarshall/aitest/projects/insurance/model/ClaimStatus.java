package com.njmarshall.aitest.projects.insurance.model;

/** Insurance claim adjudication lifecycle. PAID, DENIED, and REJECTED are terminal. */
public enum ClaimStatus {

    SUBMITTED(false),
    ACCEPTED(false),
    IN_ADJUDICATION(false),
    PAID(true),
    DENIED(true),
    REJECTED(true);

    private final boolean terminal;

    ClaimStatus(boolean terminal) {
        this.terminal = terminal;
    }

    public boolean isTerminal() {
        return terminal;
    }

    /**
     * True when the given state name maps to a terminal status. Unknown names and null are
     * non-terminal. Null is checked first because {@code valueOf(null)} throws a
     * NullPointerException, not the IllegalArgumentException caught below.
     */
    public static boolean isTerminalState(String state) {
        if (state == null) {
            return false;
        }
        try {
            return valueOf(state).isTerminal();
        } catch (IllegalArgumentException unknown) {
            return false;
        }
    }
}
