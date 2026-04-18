package com.voidbound.api;

/**
 * Enum of editable profile fields.
 * Used by VoidboundProvider.getProfileField() and setProfileField().
 * Field names match the SQLite column names in the profiles table.
 */
public enum ProfileField {
    CHARNAME("charname"),
    ORIGIN("origin"),
    AGE("age"),
    GENDER("gender"),
    TITLE("title"),
    FACTION("faction");

    private final String key;

    ProfileField(String key) {
        this.key = key;
    }

    /** Returns the lowercase key used in SQLite column names. */
    public String getKey() {
        return key;
    }

    /**
     * Looks up a ProfileField by its string key (case-insensitive).
     * Accepts "name" as an alias for CHARNAME (key = "charname").
     * Returns null if not found.
     */
    public static ProfileField fromKey(String key) {
        if (key == null) return null;
        // Accept "name" as alias for CHARNAME (more intuitive for users)
        if ("name".equalsIgnoreCase(key)) return CHARNAME;
        for (ProfileField f : values()) {
            if (f.key.equalsIgnoreCase(key)) return f;
        }
        return null;
    }
}
