package com.voidbound.api.trait;

/**
 * Immutable definition of an origin trait loaded from origins.yml.
 *
 * Origin traits are always active for a profile — they are not slotted or purchased.
 * Each origin has 2 origin trait picks (stored in profile_origins).
 * Pool traits (is_pool_trait = true) have a null origin_key and are shared across origins.
 * Splice origin has sub-traits with their own HP/speed bonuses.
 *
 * Origin PRIME attribute contributions are uncapped — they are added AFTER the standard
 * trait + overflow cap of 5, and can push any attribute past 5 freely.
 * primeAttribute may be null for traits that contribute no PRIME value (e.g. Slip variable PRIME).
 */
public final class OriginTraitDefinition {

    private final String originId;
    private final String originKey;  // null for pool traits
    private final String name;
    private final String description;
    private final PrimeAttribute primeAttribute;  // null if no PRIME contribution
    private final boolean isPoolTrait;
    private final int hpBonus;
    private final int speedBonus;

    public OriginTraitDefinition(
            String originId,
            String originKey,
            String name,
            String description,
            PrimeAttribute primeAttribute,
            boolean isPoolTrait,
            int hpBonus,
            int speedBonus
    ) {
        this.originId      = originId;
        this.originKey     = originKey;
        this.name          = name;
        this.description   = description;
        this.primeAttribute = primeAttribute;
        this.isPoolTrait   = isPoolTrait;
        this.hpBonus       = hpBonus;
        this.speedBonus    = speedBonus;
    }

    public String getOriginId()               { return originId; }
    /** Returns the origin key this trait belongs to, or null if it is a pool trait. */
    public String getOriginKey()              { return originKey; }
    public String getName()                   { return name; }
    public String getDescription()            { return description; }
    /** Returns the PRIME attribute this origin contributes to, or null if none. */
    public PrimeAttribute getPrimeAttribute() { return primeAttribute; }
    public boolean isPoolTrait()              { return isPoolTrait; }
    public int getHpBonus()                   { return hpBonus; }
    public int getSpeedBonus()                { return speedBonus; }

    @Override
    public String toString() {
        return "OriginTraitDefinition{id=" + originId + ", name=" + name + "}";
    }
}
