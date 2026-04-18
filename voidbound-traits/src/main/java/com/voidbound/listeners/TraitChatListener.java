package com.voidbound.listeners;

import com.voidbound.api.StorageService;
import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.plugin.Plugin;

import java.util.logging.Logger;

/**
 * Intercepts player chat messages and replaces inline trait tags with
 * Adventure Components that have hover-text trait descriptions.
 *
 * ChatControlRed integration (soft-depend):
 *   When ChatControlRed is present, hooks into its ChatChannelEvent.
 *   Because ChatChannelEvent.setMessage() is String-only (no Adventure Component API),
 *   the event is cancelled and the message is re-sent manually to each recipient
 *   as a Component using player.sendMessage(Component).
 *
 * Fallback (no ChatControlRed):
 *   Listens to AsyncPlayerChatEvent at HIGHEST priority and applies the same
 *   component-based re-send strategy (cancel + manual deliver).
 *
 * Chat format preservation:
 *   When manually re-sending, the LuckPerms prefix is prepended via PlaceholderAPI
 *   (%luckperms_prefix%). Falls back to player display name if PAPI is unavailable.
 */
public class TraitChatListener implements Listener {

    private final Plugin          plugin;
    private final StorageService  storageService;
    private final Logger          logger;
    private final boolean         papiAvailable;

    // ChatControlRed hook (registered separately if CCR is present)
    private boolean ccrHookRegistered = false;

    public TraitChatListener(Plugin plugin, StorageService storageService, Logger logger) {
        this.plugin         = plugin;
        this.storageService = storageService;
        this.logger         = logger;
        this.papiAvailable  = Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null;
    }

    /**
     * Attempts to register the ChatControlRed hook.
     * Called from VoidboundCore.onEnable() only if CCR is loaded.
     */
    public void registerChatControlRedHook() {
        try {
            Class<?> ccrEventClass = Class.forName("com.rezzedup.discordsrv.bukkit.channel.ChatChannelEvent");
            // Register listener via Bukkit reflection — the event class is now loaded
            Bukkit.getPluginManager().registerEvents(new CcrHook(), plugin);
            ccrHookRegistered = true;
            logger.info("[TraitChatListener] ChatControlRed hook registered.");
        } catch (ClassNotFoundException e) {
            // CCR event class not present on this version
            logger.info("[TraitChatListener] ChatControlRed ChatChannelEvent not found, skipping hook.");
        }
    }

    /**
     * Returns true if the ChatControlRed hook was successfully registered.
     */
    public boolean isCcrHookRegistered() {
        return ccrHookRegistered;
    }

    // ============================================================
    // Fallback: AsyncPlayerChatEvent (used when CCR is absent)
    // ============================================================

    /**
     * Fallback handler — only active if CCR hook is NOT registered.
     * Runs at HIGHEST priority so we process after format plugins.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerChat(AsyncPlayerChatEvent event) {
        if (ccrHookRegistered) return; // CCR hook handles it instead

        String message = event.getMessage();
        if (!TraitTagParser.containsTag(message)) return;

        Component parsed = TraitTagParser.parse(message, storageService);
        if (parsed == null) return;

        Player sender = event.getPlayer();
        Component prefix = buildPrefix(sender);

        Component fullMessage = Component.empty()
                .append(prefix)
                .append(Component.text(" "))
                .append(parsed);

        event.setCancelled(true);

        // Deliver to all recipients on main thread
        // AsyncPlayerChatEvent recipients may change — capture snapshot
        final java.util.Set<Player> recipients = new java.util.HashSet<>(event.getRecipients());
        final Component msg = fullMessage;
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Player recipient : recipients) {
                recipient.sendMessage(msg);
            }
        });
    }

    // ============================================================
    // Inner class — CCR hook (loaded only if CCR is present)
    // ============================================================

    /**
     * Registered as a separate listener class so the outer class can load without CCR on classpath.
     * Uses reflection to access ChatChannelEvent to avoid hard compile-time dependency.
     */
    private class CcrHook implements Listener {

        @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
        public void onChatChannel(org.bukkit.event.Event event) {
            // Soft-depend: only handle ChatChannelEvent by reflection
            if (!event.getClass().getSimpleName().equals("ChatChannelEvent")) return;

            try {
                // ChatChannelEvent methods accessed via reflection
                java.lang.reflect.Method getMsg = event.getClass().getMethod("getMessage");
                java.lang.reflect.Method getSender = event.getClass().getMethod("getSender");
                java.lang.reflect.Method getRecipients = event.getClass().getMethod("getRecipients");
                java.lang.reflect.Method setCancelled = null;
                try { setCancelled = event.getClass().getMethod("setCancelled", boolean.class); }
                catch (NoSuchMethodException ignored) {}

                Object rawMessage = getMsg.invoke(event);
                if (!(rawMessage instanceof String message)) return;
                if (!TraitTagParser.containsTag(message)) return;

                Object rawSender = getSender.invoke(event);
                if (!(rawSender instanceof Player sender)) return;

                Component parsed = TraitTagParser.parse(message, storageService);
                if (parsed == null) return;

                Component prefix = buildPrefix(sender);
                Component fullMessage = Component.empty()
                        .append(prefix)
                        .append(Component.text(" "))
                        .append(parsed);

                // Cancel the original event
                if (setCancelled != null) setCancelled.invoke(event, true);

                // Get recipients
                Object rawRecipients = getRecipients.invoke(event);
                if (!(rawRecipients instanceof Iterable<?> recipientIterable)) return;

                final Component msg = fullMessage;
                Bukkit.getScheduler().runTask(plugin, () -> {
                    for (Object r : recipientIterable) {
                        if (r instanceof Player p) p.sendMessage(msg);
                    }
                });

            } catch (Exception e) {
                logger.warning("[TraitChatListener] CCR hook error: " + e.getMessage());
            }
        }
    }

    // ============================================================
    // Helpers
    // ============================================================

    /**
     * Builds the prefix component for a player.
     * Uses PlaceholderAPI to resolve %luckperms_prefix% if available.
     * Falls back to the player's display name.
     */
    private Component buildPrefix(Player player) {
        if (papiAvailable) {
            try {
                String prefix = PlaceholderAPI.setPlaceholders(player, "%luckperms_prefix%");
                String displayName = PlaceholderAPI.setPlaceholders(player, "%player_displayname%");
                // Build legacy-formatted component (CCR/server uses § codes)
                String raw = prefix + displayName;
                return net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer
                        .legacySection().deserialize(raw);
            } catch (Exception e) {
                // PAPI call failed — fall through to display name
            }
        }
        // Fallback: display name as plain text
        return Component.text(player.getDisplayName(), NamedTextColor.WHITE);
    }
}
