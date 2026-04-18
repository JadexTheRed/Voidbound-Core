package com.voidbound.api.trait;

/**
 * Immutable per-profile state snapshot for a single trait.
 *
 * Note: profileId is NOT included — it is the query key used to fetch snapshots,
 * not part of the snapshot data itself.
 *
 * equipSlot is null when the trait is purchased but not currently equipped
 * (e.g. after an admin remove that left it unequipped, or pending equip).
 * In normal gameplay, traits are always equipped on purchase — slot is only null
 * in admin-created edge cases.
 */
public final class TraitSnapshot {

    private final String traitId;
    private final String name;
    private final boolean equipped;
    private final Integer equipSlot;  // 1-13, or null if not equipped

    public TraitSnapshot(String traitId, String name, boolean equipped, Integer equipSlot) {
        this.traitId   = traitId;
        this.name      = name;
        this.equipped  = equipped;
        this.equipSlot = equipSlot;
    }

    public String getTraitId()    { return traitId; }
    public String getName()       { return name; }
    public boolean isEquipped()   { return equipped; }
    /** Returns the equip slot (1-13), or null if the trait is purchased but not equipped. */
    public Integer getEquipSlot() { return equipSlot; }

    @Override
    public String toString() {
        return "TraitSnapshot{id=" + traitId + ", name=" + name +
               ", equipped=" + equipped + ", slot=" + equipSlot + "}";
    }
}
