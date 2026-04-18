package com.voidbound.api.trait;

/**
 * Immutable definition of a playable origin loaded from origins.yml.
 *
 * Defines the base HP and speed used when creating or resetting a character.
 * traitSelection describes how origin traits are chosen during character creation
 * (stored for reference; the char_creation rewrite will read this field).
 *
 * 8 playable origins: slip, vheral, dreadspawn, izan, tekkorin, tellurian, automata, splice
 */
public final class OriginDefinition {

    private final String originKey;
    private final String displayName;
    private final int baseHp;
    private final int baseSpeed;
    private final String traitSelection;  // "standard", "pick2", "pick1", etc.

    public OriginDefinition(
            String originKey,
            String displayName,
            int baseHp,
            int baseSpeed,
            String traitSelection
    ) {
        this.originKey      = originKey;
        this.displayName    = displayName;
        this.baseHp         = baseHp;
        this.baseSpeed      = baseSpeed;
        this.traitSelection = traitSelection;
    }

    public String getOriginKey()     { return originKey; }
    public String getDisplayName()   { return displayName; }
    public int getBaseHp()           { return baseHp; }
    public int getBaseSpeed()        { return baseSpeed; }
    public String getTraitSelection() { return traitSelection; }

    @Override
    public String toString() {
        return "OriginDefinition{key=" + originKey + ", displayName=" + displayName + "}";
    }
}
