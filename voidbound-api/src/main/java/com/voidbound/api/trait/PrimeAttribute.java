package com.voidbound.api.trait;

/**
 * The five PRIME attributes that govern the PRIME System.
 * Each equipped trait contributes +1 to its associated PRIME attribute.
 * Attribute values are auto-derived from equipped traits; they are never set manually.
 */
public enum PrimeAttribute {

    POWER,
    REFLEX,
    INTUITION,
    MECHANICS,
    ENDURANCE,

    /**
     * Special value for origin traits that allow the player to choose which PRIME attribute
     * the trait provides +1 to at character creation (e.g., Slip Dissolution, Slip Reclamation).
     */
    VARIABLE,

    /**
     * Special value for origin traits that count as having 1 trait of every PRIME attribute
     * (e.g., Automata Mechanized Adaptation).
     */
    ALL;

    /**
     * Returns the lowercase name of this attribute, matching the column/variable naming convention.
     * Example: POWER → "power"
     */
    public String getKey() {
        return name().toLowerCase();
    }

    /**
     * Parses a string key (e.g. "power", "reflex") to the corresponding PrimeAttribute.
     * Case-insensitive.
     *
     * @param key the attribute key string
     * @return the matching PrimeAttribute
     * @throws IllegalArgumentException if the key does not match any attribute
     */
    public static PrimeAttribute fromKey(String key) {
        return valueOf(key.toUpperCase());
    }
}
