package com.voidbound.api.trait;

/**
 * Immutable definition of a purchasable trait loaded from traits.yml.
 *
 * A trait's identity is its traitId, which is "{tree}:{position}" (e.g. "vagabond:1").
 * All 120 purchasable traits are stored in trait_definitions in SQLite and cached in memory.
 *
 * hp_bonus and speed_bonus are permanent stat modifiers applied while the trait is equipped.
 * is_class_bonus (position 6 in a classed tree) requires all 5 other traits in that tree
 * to be directly purchased before it can be bought.
 * is_unclassed is true for traits in the 5 unclassed trees (power_unclassed, etc.).
 */
public final class TraitDefinition {

    private final String traitId;
    private final String tree;
    private final int position;
    private final String name;
    private final String description;
    private final PrimeAttribute primeAttribute;
    private final boolean isClassBonus;
    private final boolean isUnclassed;
    private final int hpBonus;
    private final int speedBonus;

    public TraitDefinition(
            String traitId,
            String tree,
            int position,
            String name,
            String description,
            PrimeAttribute primeAttribute,
            boolean isClassBonus,
            boolean isUnclassed,
            int hpBonus,
            int speedBonus
    ) {
        this.traitId      = traitId;
        this.tree         = tree;
        this.position     = position;
        this.name         = name;
        this.description  = description;
        this.primeAttribute = primeAttribute;
        this.isClassBonus = isClassBonus;
        this.isUnclassed  = isUnclassed;
        this.hpBonus      = hpBonus;
        this.speedBonus   = speedBonus;
    }

    public String getTraitId()             { return traitId; }
    public String getTree()                { return tree; }
    public int getPosition()               { return position; }
    public String getName()                { return name; }
    public String getDescription()         { return description; }
    public PrimeAttribute getPrimeAttribute() { return primeAttribute; }
    public boolean isClassBonus()          { return isClassBonus; }
    public boolean isUnclassed()           { return isUnclassed; }
    public int getHpBonus()                { return hpBonus; }
    public int getSpeedBonus()             { return speedBonus; }

    @Override
    public String toString() {
        return "TraitDefinition{id=" + traitId + ", name=" + name + "}";
    }
}
