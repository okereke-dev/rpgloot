package com.okereke.rpgloot;

import org.bukkit.entity.EntityType;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

final class CustomDropConfigLoader {

    private static final Pattern IDENTIFIER = Pattern.compile("[a-z0-9._-]+:[a-z0-9/._-]+");
    private static final Set<String> FARMING_SPAWN_REASONS = Set.of(
            "SPAWNER", "SPAWNER_EGG", "DISPENSE_EGG", "EGG", "TRIAL_SPAWNER",
            "OMINOUS_ITEM_SPAWNER", "COMMAND");

    private final JavaPlugin plugin;
    private final File file;

    CustomDropConfigLoader(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "custom-drops.yml");
    }

    CustomDropRegistry load() throws IOException, InvalidConfigurationException {
        if (!file.exists()) plugin.saveResource("custom-drops.yml", false);
        YamlConfiguration config = new YamlConfiguration();
        config.load(file);
        ConfigurationSection drops = config.getConfigurationSection("drops");
        if (drops == null) {
            throw new InvalidConfigurationException("Missing top-level 'drops' section");
        }

        List<CustomDropDefinition> definitions = new java.util.ArrayList<>();
        for (String id : drops.getKeys(false)) {
            ConfigurationSection section = drops.getConfigurationSection(id);
            if (section == null) {
                warn(id, "definition must be a configuration section");
                continue;
            }
            try {
                CustomDropDefinition definition = parse(id, section);
                if (definition != null) definitions.add(definition);
            } catch (IllegalArgumentException e) {
                warn(id, e.getMessage());
            }
        }
        return new CustomDropRegistry(definitions);
    }

    private CustomDropDefinition parse(String id, ConfigurationSection section) {
        if (!id.matches("[a-z0-9._-]+")) throw new IllegalArgumentException("invalid definition ID");
        boolean enabled = section.getBoolean("enabled", true);
        String provider = section.getString("provider", "").toLowerCase(Locale.ROOT);
        String itemId = section.getString("item", "");
        if (provider.isBlank()) throw new IllegalArgumentException("provider is required");
        if (!IDENTIFIER.matcher(itemId).matches()) throw new IllegalArgumentException("invalid namespaced item ID " + itemId);

        String rarityName = section.getString("rarity", "COMMON").toUpperCase(Locale.ROOT);
        Rarity rarity;
        try {
            rarity = Rarity.valueOf(rarityName);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("invalid rarity " + rarityName);
        }

        double chance = section.getDouble("chance", -1);
        if (!validChance(chance)) {
            throw new IllegalArgumentException("chance must be between 0 and 100");
        }
        int minQuantity = readQuantity(section, "min-quantity", 1);
        int maxQuantity = readQuantity(section, "max-quantity", 1);
        if (!validQuantityRange(minQuantity, maxQuantity)) {
            throw new IllegalArgumentException("quantity must satisfy 1 <= min-quantity <= max-quantity <= 64");
        }

        List<String> rawEntities = section.getStringList("entities");
        if (rawEntities.isEmpty()) throw new IllegalArgumentException("at least one entity type is required");
        Set<EntityType> entities = EnumSet.noneOf(EntityType.class);
        for (String raw : rawEntities) {
            try {
                entities.add(EntityType.valueOf(raw.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("unknown entity type " + raw);
            }
        }

        double lootingBonus = section.getDouble("looting-bonus-per-level", 0);
        if (!Double.isFinite(lootingBonus) || lootingBonus < 0) {
            throw new IllegalArgumentException("looting-bonus-per-level must be zero or greater");
        }

        Set<String> spawnReasons = new LinkedHashSet<>();
        for (String reason : section.getStringList("spawn-reasons")) {
            String normalized = reason.toUpperCase(Locale.ROOT);
            try {
                CreatureSpawnEvent.SpawnReason.valueOf(normalized);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("unknown spawn reason " + reason);
            }
            spawnReasons.add(normalized);
        }
        return new CustomDropDefinition(
                id,
                enabled,
                provider,
                itemId,
                rarity,
                chance,
                minQuantity,
                maxQuantity,
                entities,
                Set.copyOf(section.getStringList("worlds")),
                spawnReasons,
                section.getBoolean("require-player-kill", true),
                section.getBoolean("require-combat-participation", true),
                lootingBonus,
                section.getBoolean("allow-bosses", false));
    }

    static boolean validChance(double chance) {
        return Double.isFinite(chance) && chance >= 0 && chance <= 100;
    }

    static boolean validQuantityRange(int minimum, int maximum) {
        return minimum >= 1 && maximum >= minimum && maximum <= 64;
    }

    private int readQuantity(ConfigurationSection section, String key, int fallback) {
        Object raw = section.get(key);
        if (raw == null) return fallback;
        if (!(raw instanceof Number number)) {
            throw new IllegalArgumentException(key + " must be an integer");
        }
        double value = number.doubleValue();
        if (!Double.isFinite(value) || value < 1 || value > 64 || value != Math.rint(value)) {
            throw new IllegalArgumentException(key + " must be an integer between 1 and 64");
        }
        return (int) value;
    }

    static boolean isFarmingSpawnReason(String reason) {
        return FARMING_SPAWN_REASONS.contains(reason);
    }

    private void warn(String id, String message) {
        plugin.getLogger().warning("Custom drop '" + id + "' disabled: " + message);
    }
}
