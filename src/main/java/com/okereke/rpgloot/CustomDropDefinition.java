package com.okereke.rpgloot;

import org.bukkit.entity.EntityType;

import java.util.Set;

record CustomDropDefinition(
        String id,
        boolean enabled,
        String provider,
        String itemId,
        Rarity rarity,
        double chance,
        int minQuantity,
        int maxQuantity,
        Set<EntityType> entityTypes,
        Set<String> worlds,
        Set<String> spawnReasons,
        boolean requirePlayerKill,
        boolean requireCombatParticipation,
        double lootingBonusPerLevel,
        boolean allowBosses) {

    CustomDropDefinition {
        entityTypes = Set.copyOf(entityTypes);
        worlds = Set.copyOf(worlds);
        spawnReasons = Set.copyOf(spawnReasons);
    }
}
