package com.voidbound.api;

/**
 * Immutable snapshot of a single XP log entry.
 *
 * <p>XP log is append-only and tracks all XP changes for audit purposes.
 */
public final class XPLogEntry {

    private final long id;
    private final String profileId;
    private final String timestamp;  // ISO-8601 format
    private final int amount;        // Positive for gains, negative for deductions
    private final String source;     // ADD, TRPUR, TRSWP, TRAIN, PLREV, STEV, etc.
    private final String reason;     // Human-readable reason
    private final String performedBy; // Staff name, or null for system/player actions

    public XPLogEntry(long id, String profileId, String timestamp, int amount,
                      String source, String reason, String performedBy) {
        this.id = id;
        this.profileId = profileId;
        this.timestamp = timestamp;
        this.amount = amount;
        this.source = source;
        this.reason = reason;
        this.performedBy = performedBy;
    }

    public long getId() { return id; }
    public String getProfileId() { return profileId; }
    public String getTimestamp() { return timestamp; }
    public int getAmount() { return amount; }
    public String getSource() { return source; }
    public String getReason() { return reason; }
    public String getPerformedBy() { return performedBy; }

    @Override
    public String toString() {
        return "XPLogEntry{id=" + id + ", profile=" + profileId +
               ", time=" + timestamp + ", amount=" + amount +
               ", source=" + source + ", reason=" + reason +
               ", by=" + performedBy + "}";
    }
}
