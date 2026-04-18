package com.voidbound.api;

/**
 * Generic result for database operations that can succeed or fail.
 *
 * <p>Used for trait swaps, slot unlocks, origin assignments, admin operations, etc.
 */
public final class ActionResult {

    private final boolean success;
    private final String message;

    private ActionResult(boolean success, String message) {
        this.success = success;
        this.message = message;
    }

    /**
     * Creates a successful result with a default message.
     *
     * @return success result
     */
    public static ActionResult success() {
        return new ActionResult(true, "Operation completed successfully.");
    }

    /**
     * Creates a successful result with a custom message.
     *
     * @param message the success message
     * @return success result
     */
    public static ActionResult success(String message) {
        return new ActionResult(true, message);
    }

    /**
     * Creates a failed result.
     *
     * @param reason the failure reason
     * @return failure result
     */
    public static ActionResult failure(String reason) {
        return new ActionResult(false, reason);
    }

    public boolean isSuccess() { return success; }
    public String getMessage() { return message; }

    @Override
    public String toString() {
        return success
                ? "ActionResult{success: " + message + "}"
                : "ActionResult{failure: " + message + "}";
    }
}
