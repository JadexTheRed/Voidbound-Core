package com.voidbound.api;

/**
 * Centralized color code constants used across all VoidboundCore modules.
 * Provides a single source of truth for the color scheme.
 */
public final class Colors {

    /** Error messages - red */
    public static final String ERR = "§c";

    /** Success/OK messages - green */
    public static final String OK = "§a";

    /** Highlighted values - cyan/aqua */
    public static final String HI = "§b";

    /** Dim labels - gray */
    public static final String DIM = "§7";

    /** Bright values - white */
    public static final String WHITE = "§f";

    /** Trait/special highlighting - gold */
    public static final String GOLD = "§6";

    /** Dark gray for prefixes/brackets */
    public static final String DARK = "§8";

    /** Reset formatting */
    public static final String RESET = "§r";

    // Prevent instantiation
    private Colors() {
        throw new UnsupportedOperationException("Utility class");
    }
}
