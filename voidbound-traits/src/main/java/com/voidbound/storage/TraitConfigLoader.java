package com.voidbound.storage;

import com.voidbound.api.trait.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.*;
import java.util.*;
import java.util.logging.Logger;

/**
 * Loads trait/origin definitions from YAML resource files and seeds them into TraitStorage.
 *
 * Reads two files from the plugin's data folder (copying defaults from resources if missing):
 *   traits.yml   — 120 purchasable traits (15 classed trees × 6 + 5 unclassed × 6)
 *   origins.yml  — origin traits (origin-bound + pool)
 *
 * NOTE: Origins are now loaded by VoidboundCore and queried via VoidboundAPI.
 *
 * After loading, seeds StorageService via loadDefinitions() so it has the trait definitions.
 */
public class TraitConfigLoader {

    private final Plugin plugin;
    private final com.voidbound.api.StorageService storageService;
    private final Logger logger;

    public TraitConfigLoader(Plugin plugin, com.voidbound.api.StorageService storageService, Logger logger) {
        this.plugin       = plugin;
        this.storageService = storageService;
        this.logger       = logger;
    }

    // ============================================================
    // Public API
    // ============================================================

    /**
     * Loads all definitions from YAML files, seeds the database, and returns the in-memory maps.
     * Safe to call on reload — uses INSERT OR REPLACE so existing rows are updated.
     *
     * NOTE: Character origin definitions are queryable from VoidboundCore, not loaded here.
     *
     * @throws IOException  if a resource file cannot be extracted
     * @throws Exception    if a database error occurs during seeding
     */
    public LoadResult load() throws Exception {
        saveDefault("traits.yml");
        saveDefault("origins.yml");

        YamlConfiguration traitsCfg   = load("traits.yml");
        YamlConfiguration originsCfg  = load("origins.yml");

        Map<String, TraitDefinition>       traits      = loadTraits(traitsCfg);
        Map<String, OriginTraitDefinition> originTraits = loadOriginTraits(originsCfg);

        // Load definitions into StorageService (in-memory cache)
        storageService.loadDefinitions(traits, originTraits);

        logger.info("[TraitConfigLoader] Loaded " + traits.size() + " traits, " + originTraits.size() + " origin traits.");
        return new LoadResult(traits, originTraits);
    }

    // ============================================================
    // Internal loading
    // ============================================================

    /**
     * Loads traits from the flat format used in traits.yml:
     *
     *   traits:
     *     power_unclassed:1:
     *       tree: "power_unclassed"
     *       position: 1
     *       name: "Unarmed Expertise"
     *       ...
     *
     * Each key under "traits" is "tree:position" and the entry contains all fields directly.
     */
    private Map<String, TraitDefinition> loadTraits(YamlConfiguration cfg) {
        Map<String, TraitDefinition> map = new LinkedHashMap<>();

        ConfigurationSection traitsSection = cfg.getConfigurationSection("traits");
        if (traitsSection == null) {
            logger.warning("[TraitConfigLoader] traits.yml missing 'traits' section.");
            return map;
        }

        for (String key : traitsSection.getKeys(false)) {
            ConfigurationSection t = traitsSection.getConfigurationSection(key);
            if (t == null) continue;

            String tree     = t.getString("tree",     "");
            int    position = t.getInt("position",    0);

            if (tree.isEmpty() || position <= 0) {
                logger.warning("[TraitConfigLoader] Trait entry '" + key + "' missing tree/position, skipping.");
                continue;
            }

            // Trait ID is "tree:position" matching the YAML key
            String traitId      = tree + ":" + position;
            String name         = t.getString("name",        traitId);
            String description  = t.getString("description", "");
            String attrKey      = t.getString("prime_attribute", "power");
            boolean isClassBonus = t.getBoolean("is_class_bonus", false);
            boolean isUnclassed  = t.getBoolean("is_unclassed",   false);
            int hpBonus         = t.getInt("hp_bonus",    0);
            int speedBonus      = t.getInt("speed_bonus", 0);

            PrimeAttribute attr;
            try {
                attr = PrimeAttribute.fromKey(attrKey);
            } catch (IllegalArgumentException e) {
                logger.warning("[TraitConfigLoader] Unknown prime_attribute '" + attrKey
                        + "' for trait '" + traitId + "', defaulting to POWER.");
                attr = PrimeAttribute.POWER;
            }

            TraitDefinition def = new TraitDefinition(
                    traitId, tree, position, name, description,
                    attr, isClassBonus, isUnclassed, hpBonus, speedBonus
            );
            map.put(traitId, def);
        }

        logger.info("[TraitConfigLoader] Loaded " + map.size() + " trait definitions.");
        return map;
    }

    private Map<String, OriginTraitDefinition> loadOriginTraits(YamlConfiguration cfg) {
        Map<String, OriginTraitDefinition> map = new LinkedHashMap<>();

        ConfigurationSection originsSection = cfg.getConfigurationSection("origins");
        if (originsSection == null) {
            logger.warning("[TraitConfigLoader] origins.yml missing 'origins' section.");
            return map;
        }

        for (String id : originsSection.getKeys(false)) {
            ConfigurationSection o = originsSection.getConfigurationSection(id);
            if (o == null) continue;

            String originKey    = o.getString("origin_key",     null);
            String name         = o.getString("name",           id);
            String description  = o.getString("description",    "");
            String attrKey      = o.getString("prime_attribute", null);
            boolean isPoolTrait = o.getBoolean("is_pool_trait", false);
            int    hpBonus      = o.getInt("hp_bonus",    0);
            int    speedBonus   = o.getInt("speed_bonus", 0);

            PrimeAttribute attr = null;
            if (attrKey != null && !attrKey.isEmpty()) {
                attr = PrimeAttribute.fromKey(attrKey);
                if (attr == null) {
                    logger.warning("[TraitConfigLoader] Unknown prime_attribute '" + attrKey
                            + "' for origin trait '" + id + "'.");
                }
            }

            map.put(id, new OriginTraitDefinition(id, originKey, name, description, attr, isPoolTrait, hpBonus, speedBonus));
        }
        return map;
    }

    // Helpers
    // ============================================================

    private void saveDefault(String resourceName) {
        File file = new File(plugin.getDataFolder(), resourceName);
        if (!file.exists()) {
            plugin.saveResource(resourceName, false);
        }
    }

    private YamlConfiguration load(String fileName) throws IOException {
        File file = new File(plugin.getDataFolder(), fileName);
        if (!file.exists()) {
            throw new IOException("Config file not found: " + file.getAbsolutePath());
        }
        return YamlConfiguration.loadConfiguration(file);
    }

    // ============================================================
    // LoadResult
    // ============================================================

    /**
     * Immutable result of a successful load() call.
     * Both maps use their natural key (traitId / originId).
     * Character origin definitions are queried from VoidboundCore, not included here.
     */
    public record LoadResult(
            Map<String, TraitDefinition>       traits,
            Map<String, OriginTraitDefinition> originTraits
    ) {}
}
