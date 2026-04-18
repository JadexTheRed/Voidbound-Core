package com.voidbound.api.trait;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * Immutable computed PRIME attribute values for a profile.
 *
 * Values include:
 *   - Standard trait contributions (capped at 5 per attribute)
 *   - Overflow points assigned by the player (combined standard+overflow capped at 5)
 *   - Origin trait contributions (uncapped, added on top of the cap)
 *
 * The overflowPending flag is true when a profile has more trait points in an attribute
 * than the cap of 5, generating overflow points that have not yet been fully assigned.
 *
 * Returned by PrimeCalculator and cached in TraitManagerImpl.
 */
public final class PrimeAttributes {

    private final Map<PrimeAttribute, Integer> values;
    private final boolean overflowPending;

    /**
     * Constructs a PrimeAttributes snapshot.
     *
     * @param values          map of attribute → computed total value; missing keys default to 0
     * @param overflowPending true if there are unassigned overflow points
     */
    public PrimeAttributes(Map<PrimeAttribute, Integer> values, boolean overflowPending) {
        EnumMap<PrimeAttribute, Integer> copy = new EnumMap<>(PrimeAttribute.class);
        copy.putAll(values);
        this.values = Collections.unmodifiableMap(copy);
        this.overflowPending = overflowPending;
    }

    /**
     * Returns the computed value for the given attribute.
     * Returns 0 if the attribute was not computed (e.g. no traits equipped in that category).
     *
     * @param attribute the PRIME attribute to look up
     * @return the computed value, minimum 0
     */
    public int get(PrimeAttribute attribute) {
        return values.getOrDefault(attribute, 0);
    }

    /**
     * Returns an unmodifiable view of all attribute values.
     */
    public Map<PrimeAttribute, Integer> getValues() {
        return values;
    }

    /**
     * Returns true if there are overflow points that have not yet been assigned
     * by the player via {@code /prime overflow}.
     */
    public boolean isOverflowPending() {
        return overflowPending;
    }

    /**
     * Alias for {@link #isOverflowPending()}.
     * Used by placeholders and command handlers.
     */
    public boolean hasOverflow() {
        return overflowPending;
    }

    @Override
    public String toString() {
        return "PrimeAttributes{" +
                "power=" + get(PrimeAttribute.POWER) +
                ", reflex=" + get(PrimeAttribute.REFLEX) +
                ", intuition=" + get(PrimeAttribute.INTUITION) +
                ", mechanics=" + get(PrimeAttribute.MECHANICS) +
                ", endurance=" + get(PrimeAttribute.ENDURANCE) +
                ", overflowPending=" + overflowPending +
                '}';
    }
}
