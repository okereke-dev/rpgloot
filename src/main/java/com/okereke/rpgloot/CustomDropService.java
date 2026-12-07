package com.okereke.rpgloot;

import org.bukkit.Bukkit;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

final class CustomDropService {

    private static final Set<EntityType> BOSSES = Set.of(
            EntityType.ELDER_GUARDIAN, EntityType.WARDEN, EntityType.WITHER, EntityType.ENDER_DRAGON);

    private final RPGLootPlugin plugin;
    private final CustomDropConfigLoader loader;
    private final Random random = new Random();
    private final CustomItemProviderRegistry providers = new CustomItemProviderRegistry();
    private final Set<String> warned = new HashSet<>();
    private CustomDropRegistry registry = new CustomDropRegistry(List.of());

    CustomDropService(RPGLootPlugin plugin) {
        this.plugin = plugin;
        this.loader = new CustomDropConfigLoader(plugin);
    }

    boolean reload() {
        try {
            CustomDropRegistry candidate = loader.load();
            refreshProviders();
            List<CustomDropDefinition> validated = new ArrayList<>();
            for (CustomDropDefinition definition : candidate.definitions()) {
                if (!definition.enabled()) {
                    validated.add(definition);
                    continue;
                }
                CustomItemProvider provider = providers.get(definition.provider());
                if (provider == null) {
                    if (definition.provider().equals("craftengine")) {
                        boolean installed = Bukkit.getPluginManager().isPluginEnabled("CraftEngine");
                        warnOnce("provider:craftengine", "CraftEngine custom drops are inactive because CraftEngine "
                                + (installed ? "could not load its provider." : "is not installed."));
                        validated.add(definition);
                    } else {
                        plugin.getLogger().warning("Custom drop '" + definition.id() + "' disabled: unknown provider '" + definition.provider() + "'.");
                    }
                    continue;
                }
                if (!providerAvailable(provider)) {
                    warnOnce("provider:" + provider.id(), "Custom drops for provider '" + provider.id() + "' are inactive because it is unavailable.");
                    validated.add(definition);
                    continue;
                }
                try {
                    if (!provider.hasItem(definition.itemId())) {
                        plugin.getLogger().warning("Custom drop '" + definition.id() + "' disabled: missing item '" + definition.itemId() + "'.");
                        continue;
                    }
                } catch (RuntimeException | LinkageError e) {
                    warnOnce("provider:" + provider.id(), "Custom drops for provider '" + provider.id() + "' are inactive because it failed validation.");
                    validated.add(definition);
                    continue;
                }
                validated.add(definition);
            }
            registry = new CustomDropRegistry(validated);
            warned.clear();
            return true;
        } catch (IOException | org.bukkit.configuration.InvalidConfigurationException e) {
            plugin.getLogger().warning("Could not reload custom-drops.yml; keeping the previous definitions: " + e.getMessage());
            return false;
        }
    }

    private void refreshProviders() {
        if (Bukkit.getPluginManager().isPluginEnabled("CraftEngine")) {
            try {
                Class<?> providerClass = Class.forName("com.okereke.rpgloot.CraftEngineItemProvider");
                CustomItemProvider provider = (CustomItemProvider) providerClass.getDeclaredConstructor().newInstance();
                providers.register(provider);
            } catch (ReflectiveOperationException | LinkageError e) {
                warnOnce("provider:craftengine", "CraftEngine was detected but its RPGLoot item provider could not be loaded.");
            }
        } else {
            providers.remove("craftengine");
        }
    }

    void process(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();
        List<CustomDropDefinition> definitions = registry.forEntity(entity.getType());
        if (definitions.isEmpty() || !plugin.isDropsAllowed(entity.getLocation())) return;

        Player killer = entity.getKiller();
        CreatureSpawnEvent.SpawnReason entitySpawnReason = entity.getEntitySpawnReason();
        String spawnReason = entitySpawnReason == null ? "UNKNOWN" : entitySpawnReason.name();
        for (CustomDropDefinition definition : definitions) {
            if (!eligible(definition, entity, killer, spawnReason)) continue;
            CustomItemProvider provider = providers.get(definition.provider());
            if (provider == null || !providerAvailable(provider)) continue;

            double chance = definition.chance();
            if (definition.lootingBonusPerLevel() > 0 && killer != null) {
                ItemStack weapon = killer.getInventory().getItemInMainHand();
                chance = Math.min(100.0, chance + weapon.getEnchantmentLevel(Enchantment.LOOTING)
                        * definition.lootingBonusPerLevel());
            }
            if (!roll(chance, random.nextDouble() * 100.0)) continue;

            try {
                ItemStack item = provider.createItem(definition.itemId());
                if (item == null || item.getType().isAir()) {
                    warnOnce(definition.id(), "Custom drop '" + definition.id() + "' could not create item '"
                            + definition.itemId() + "'; no fallback item was generated.");
                    continue;
                }
                int quantity = definition.minQuantity()
                        + random.nextInt(definition.maxQuantity() - definition.minQuantity() + 1);
                int maxStackSize = Math.max(1, item.getMaxStackSize());
                while (quantity > maxStackSize) {
                    ItemStack stack = item.clone();
                    stack.setAmount(maxStackSize);
                    event.getDrops().add(stack);
                    quantity -= maxStackSize;
                }
                item.setAmount(quantity);
                event.getDrops().add(item);
                if (plugin.getConfig().getBoolean("custom-drops-debug", false)) {
                    plugin.getLogger().info("Custom drop '" + definition.id() + "' generated for " + entity.getType());
                }
            } catch (RuntimeException | LinkageError e) {
                warnOnce(definition.id(), "Custom drop '" + definition.id() + "' failed to generate item '"
                        + definition.itemId() + "'.");
            }
        }
    }

    private boolean eligible(CustomDropDefinition definition, LivingEntity entity, Player killer, String spawnReason) {
        if (!definition.worlds().isEmpty() && !definition.worlds().contains(entity.getWorld().getName())) return false;
        if (!definition.spawnReasons().isEmpty() && !definition.spawnReasons().contains(spawnReason)) return false;
        if (spawnReason.equals("UNKNOWN") || CustomDropConfigLoader.isFarmingSpawnReason(spawnReason)) return false;
        if (!definition.allowBosses() && BOSSES.contains(entity.getType())) return false;
        if ((spawnReason.equals("CUSTOM") || spawnReason.equals("DEFAULT"))
                && !BOSSES.contains(entity.getType())) return false;
        if (definition.requirePlayerKill() && killer == null) return false;
        if (definition.requireCombatParticipation() && killer == null) return false;
        if (killer != null) {
            String permission = BOSSES.contains(entity.getType()) ? "rpgloot.boss.drops" : "rpgloot.drops";
            if (!killer.hasPermission(permission)) return false;
        }
        return true;
    }

    static boolean roll(double chancePercent, double rollPercent) {
        if (!Double.isFinite(chancePercent) || chancePercent <= 0) return false;
        if (chancePercent >= 100) return true;
        return rollPercent < chancePercent;
    }

    List<CustomDropDefinition> definitions() {
        return registry.definitions();
    }

    List<CustomDropDefinition> forEntity(EntityType type) {
        return registry.forEntity(type);
    }

    Map<String, Boolean> providerStatuses() {
        refreshProviders();
        Map<String, Boolean> result = new java.util.TreeMap<>();
        for (CustomItemProvider provider : providers.all()) {
            result.put(provider.id(), providerAvailable(provider));
        }
        result.putIfAbsent("craftengine", false);
        return result;
    }

    void registerProvider(CustomItemProvider provider) {
        providers.register(provider);
    }

    private boolean providerAvailable(CustomItemProvider provider) {
        try {
            return provider.isAvailable();
        } catch (RuntimeException | LinkageError e) {
            warnOnce("provider:" + provider.id(), "Custom drops for provider '" + provider.id() + "' are inactive because it failed.");
            return false;
        }
    }

    boolean simulate(String id) {
        CustomDropDefinition definition = registry.definitions().stream()
                .filter(candidate -> candidate.id().equals(id) && candidate.enabled())
                .findFirst().orElse(null);
        return definition != null && roll(definition.chance(), random.nextDouble() * 100.0);
    }

    double chanceFor(String id) {
        return registry.definitions().stream()
                .filter(candidate -> candidate.id().equals(id) && candidate.enabled())
                .mapToDouble(CustomDropDefinition::chance).findFirst().orElse(-1);
    }

    private void warnOnce(String key, String message) {
        if (warned.add(key)) plugin.getLogger().warning(message);
    }
}
