package com.voidbound.api;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Central registry for /vbadmin subcommand handlers.
 *
 * VBAdminCommand in voidbound-profiles owns the /vbadmin command and dispatches
 * to handlers registered here. Each plugin module registers its own handlers on enable.
 *
 * This is a simple in-process registry (not a Bukkit service) because it is only
 * used between VoidboundCore modules that all share the same classloader.
 *
 * Registration order determines tab-completion order.
 *
 * Thread-safety: register() is called from onEnable() (main thread); dispatch()
 * is called from command handlers (also main thread). No concurrent access needed.
 */
public final class VBAdminRegistry {

    private static final VBAdminRegistry INSTANCE = new VBAdminRegistry();

    /** Ordered map: subcommand name (lowercase) → handler */
    private final Map<String, VBAdminHandler> handlers = new LinkedHashMap<>();

    private VBAdminRegistry() {}

    /** Returns the singleton registry instance. */
    public static VBAdminRegistry get() {
        return INSTANCE;
    }

    /**
     * Registers a handler for a subcommand name.
     * Names are stored and matched case-insensitively.
     * Re-registering the same name replaces the previous handler.
     *
     * @param subcommand the subcommand name (e.g. "removetrait", "reload")
     * @param handler    the handler to invoke
     */
    public void register(String subcommand, VBAdminHandler handler) {
        handlers.put(subcommand.toLowerCase(), handler);
    }

    /**
     * Dispatches a /vbadmin subcommand to the registered handler.
     *
     * @param subcommand the subcommand name (case-insensitive)
     * @param sender     the command sender
     * @param args       arguments after the subcommand name
     * @return true if a handler was found and executed, false if subcommand is unknown
     */
    public boolean dispatch(String subcommand, org.bukkit.command.CommandSender sender, String[] args) {
        VBAdminHandler handler = handlers.get(subcommand.toLowerCase());
        if (handler == null) return false;
        return handler.execute(sender, args);
    }

    /**
     * Returns tab-completion suggestions for the given subcommand.
     * Returns an empty list if the subcommand has no registered handler.
     */
    public java.util.List<String> tabComplete(String subcommand, org.bukkit.command.CommandSender sender, String[] args) {
        VBAdminHandler handler = handlers.get(subcommand.toLowerCase());
        if (handler == null) return Collections.emptyList();
        return handler.tabComplete(sender, args);
    }

    /**
     * Returns an unmodifiable set of all registered subcommand names (lowercase).
     * Used by VBAdminCommand for tab-completing the subcommand itself.
     */
    public Set<String> getSubcommands() {
        return Collections.unmodifiableSet(handlers.keySet());
    }
}
