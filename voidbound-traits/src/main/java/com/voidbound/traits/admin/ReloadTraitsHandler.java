package com.voidbound.traits.admin;

import com.voidbound.api.Colors;
import com.voidbound.api.VBAdminHandler;
import com.voidbound.storage.TraitConfigLoader;
import org.bukkit.command.CommandSender;

import java.util.Collections;
import java.util.List;
import java.util.logging.Logger;

/**
 * /vbadmin reloadtraits
 *
 * Reloads trait/origin definitions from YAML into SQLite and refreshes
 * the in-memory caches in TraitManagerImpl. Does not affect live player HP or
 * equipped trait state — definitions only.
 */
public class ReloadTraitsHandler implements VBAdminHandler {

    private final TraitConfigLoader configLoader;
    private final Logger            logger;

    public ReloadTraitsHandler(TraitConfigLoader configLoader, Logger logger) {
        this.configLoader = configLoader;
        this.logger       = logger;
    }

    @Override
    public boolean execute(CommandSender sender, String[] args) {
        sender.sendMessage(Colors.DIM + "[ReloadTraits] Reloading trait definitions...");
        try {
            configLoader.load();
            sender.sendMessage(Colors.OK + "[ReloadTraits] Trait definitions reloaded successfully.");
            logger.info("[ReloadTraits] Trait definitions reloaded by " + sender.getName());
        } catch (Exception e) {
            sender.sendMessage(Colors.ERR + "[ReloadTraits] Failed to reload: " + e.getMessage());
            logger.warning("[ReloadTraits] Reload failed: " + e.getMessage());
        }
        return true;
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String[] args) {
        return Collections.emptyList();
    }
}
