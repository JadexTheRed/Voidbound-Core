package com.voidbound.core.loader;

import com.voidbound.api.trait.OriginDefinition;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Loads origin definitions from origins.yml.
 */
public class OriginLoader {

    private final JavaPlugin plugin;
    private final Logger logger;

    public OriginLoader(JavaPlugin plugin, Logger logger) {
        this.plugin = plugin;
        this.logger = logger;
    }

    /**
     * Loads origins from origins.yml in the plugin's data folder.
     *
     * @return Map of origin key → OriginDefinition
     */
    public Map<String, OriginDefinition> load() {
        File file = new File(plugin.getDataFolder(), "origins.yml");
        if (!file.exists()) {
            logger.warning("[OriginLoader] origins.yml not found!");
            return new LinkedHashMap<>();
        }

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        return loadOrigins(cfg);
    }

    private Map<String, OriginDefinition> loadOrigins(YamlConfiguration cfg) {
        Map<String, OriginDefinition> map = new LinkedHashMap<>();

        ConfigurationSection originsSection = cfg.getConfigurationSection("origins");
        if (originsSection == null) {
            logger.warning("[OriginLoader] origins.yml missing 'origins' section.");
            return map;
        }

        for (String key : originsSection.getKeys(false)) {
            ConfigurationSection s = originsSection.getConfigurationSection(key);
            if (s == null) continue;

            String displayName    = s.getString("display_name",    key);
            int    baseHp         = s.getInt("base_hp",            0);
            int    baseSpeed      = s.getInt("base_speed",         0);
            String traitSelection = s.getString("trait_selection", "standard");

            map.put(key, new OriginDefinition(key, displayName, baseHp, baseSpeed, traitSelection));
        }

        logger.info("[OriginLoader] Loaded " + map.size() + " origin definitions.");
        return map;
    }
}
