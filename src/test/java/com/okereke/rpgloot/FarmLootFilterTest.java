package com.okereke.rpgloot;

import org.bukkit.entity.EntityType;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FarmLootFilterTest {

    private static final Set<String> MOBS = Set.of("SILVERFISH", "ENDERMITE");
    private static final Set<String> REASONS = Set.of(
            "POTION_EFFECT", "SILVERFISH_BLOCK", "SLIME_SPLIT", "SPAWNER_EGG", "BREEDING");

    @Test
    void blocksSilverfishAndEndermiteRegardlessOfSpawnReason() {
        assertTrue(LootListener.isLootBlocked(EntityType.SILVERFISH, SpawnReason.NATURAL, MOBS, REASONS));
        assertTrue(LootListener.isLootBlocked(EntityType.SILVERFISH, SpawnReason.POTION_EFFECT, MOBS, REASONS));
        assertTrue(LootListener.isLootBlocked(EntityType.ENDERMITE, SpawnReason.NATURAL, MOBS, REASONS));
    }

    @Test
    void blocksInfestationAndOtherFarmSpawnReasons() {
        assertTrue(LootListener.isLootBlocked(EntityType.SLIME, SpawnReason.POTION_EFFECT, MOBS, REASONS));
        assertTrue(LootListener.isLootBlocked(EntityType.SLIME, SpawnReason.SLIME_SPLIT, MOBS, REASONS));
        assertTrue(LootListener.isLootBlocked(EntityType.ZOMBIE, SpawnReason.SPAWNER_EGG, MOBS, REASONS));
    }

    @Test
    void allowsNormalNaturalAndSpawnerMobs() {
        assertFalse(LootListener.isLootBlocked(EntityType.ZOMBIE, SpawnReason.NATURAL, MOBS, REASONS));
        assertFalse(LootListener.isLootBlocked(EntityType.SKELETON, SpawnReason.SPAWNER, MOBS, REASONS));
        assertFalse(LootListener.isLootBlocked(EntityType.CREEPER, SpawnReason.NATURAL, MOBS, REASONS));
    }
}
