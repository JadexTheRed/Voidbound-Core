package com.voidbound.api.trait;

import java.util.EnumMap;
import java.util.Map;

/**
 * Contains computed overflow information for a profile.
 * Used by /prime overflow command to display overflow status and handle assignments.
 */
public class OverflowInfo {
    private final EnumMap<PrimeAttribute, Integer> baseValues;
    private final Map<String, Integer> overflowAssigned; // target attribute → total overflow assigned to it
    private final EnumMap<PrimeAttribute, Integer> availableOverflow; // source attribute → available to assign
    private final int unassignedOverflow;

    public OverflowInfo(EnumMap<PrimeAttribute, Integer> baseValues,
                        Map<String, Integer> overflowAssigned,
                        EnumMap<PrimeAttribute, Integer> availableOverflow,
                        int unassignedOverflow) {
        this.baseValues = baseValues;
        this.overflowAssigned = overflowAssigned;
        this.availableOverflow = availableOverflow;
        this.unassignedOverflow = unassignedOverflow;
    }

    public EnumMap<PrimeAttribute, Integer> getBaseValues() {
        return baseValues;
    }

    public Map<String, Integer> getOverflowAssigned() {
        return overflowAssigned;
    }

    public EnumMap<PrimeAttribute, Integer> getAvailableOverflow() {
        return availableOverflow;
    }

    public int getUnassignedOverflow() {
        return unassignedOverflow;
    }
}
