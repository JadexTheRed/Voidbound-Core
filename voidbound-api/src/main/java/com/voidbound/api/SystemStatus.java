package com.voidbound.api;

import java.util.Set;

/**
 * Represents the operational status of a VoidboundCore plugin module.
 *
 * Used by /vbadmin status to report per-system health.
 */
public class SystemStatus {

    public enum State {
        /** All required services are available — system is fully operational. */
        ONLINE,
        /** System is loaded but one or more soft-dependencies are missing. Commands load but
         *  cross-system operations return degraded-mode error messages. */
        DEGRADED,
        /** System is not loaded (plugin jar absent or failed to enable). */
        OFFLINE
    }

    private final String systemName;
    private final State state;
    private final Set<String> missingDeps;

    public SystemStatus(String systemName, State state, Set<String> missingDeps) {
        this.systemName = systemName;
        this.state = state;
        this.missingDeps = missingDeps;
    }

    /** Display name of the system (e.g. "Traits", "XP"). */
    public String getSystemName() { return systemName; }

    /** Current operational state. */
    public State getState() { return state; }

    /**
     * Names of soft-dependencies that are currently missing.
     * Empty set when state is ONLINE.
     */
    public Set<String> getMissingDeps() { return missingDeps; }

    /** Returns a human-readable status line for /vbadmin status output. */
    public String format() {
        return switch (state) {
            case ONLINE   -> "§a" + systemName + ": ONLINE";
            case DEGRADED -> "§b" + systemName + ": DEGRADED (missing: " + String.join(", ", missingDeps) + ")";
            case OFFLINE  -> "§c" + systemName + ": OFFLINE";
        };
    }
}
