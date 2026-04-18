package com.voidbound.api;

/**
 * Result of a trait purchase operation.
 *
 * <p>Indicates success (trait was purchased and equipped) or failure (with reason).
 */
public final class PurchaseResult {

    private final boolean success;
    private final String message;
    private final Integer equipSlot;  // Slot where trait was equipped, or null if failed
    private final Integer xpCost;      // XP cost of the purchase, or null if failed

    private PurchaseResult(boolean success, String message, Integer equipSlot, Integer xpCost) {
        this.success = success;
        this.message = message;
        this.equipSlot = equipSlot;
        this.xpCost = xpCost;
    }

    /**
     * Creates a successful purchase result.
     *
     * @param equipSlot the slot where the trait was equipped (1-13)
     * @param xpCost the XP cost of the purchase
     * @return success result
     */
    public static PurchaseResult success(int equipSlot, int xpCost) {
        return new PurchaseResult(true, "Trait purchased successfully.", equipSlot, xpCost);
    }

    /**
     * Creates a failed purchase result.
     *
     * @param reason the failure reason
     * @return failure result
     */
    public static PurchaseResult failure(String reason) {
        return new PurchaseResult(false, reason, null, null);
    }

    public boolean isSuccess() { return success; }
    public String getMessage() { return message; }

    /**
     * Returns the slot where the trait was equipped, or null if purchase failed.
     *
     * @return equip slot (1-13), or null
     */
    public Integer getEquipSlot() { return equipSlot; }

    /**
     * Returns the XP cost of the purchase, or null if purchase failed.
     *
     * @return XP cost, or null
     */
    public Integer getXpCost() { return xpCost; }

    @Override
    public String toString() {
        return success
                ? "PurchaseResult{success, slot=" + equipSlot + "}"
                : "PurchaseResult{failure: " + message + "}";
    }
}
