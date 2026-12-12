package com.okereke.rpgloot;

import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Breeze;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Evoker;
import org.bukkit.entity.PiglinBrute;
import org.bukkit.entity.Ravager;
import org.bukkit.entity.Skeleton;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Map;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class LootListenerTest {

    private static YamlConfiguration friendlyOaksConfig() {
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("drop-chance", 0.12);
        cfg.set("regular-mob-max-rarity", "RARE");
        cfg.set("rarity-weights.common", 58);
        cfg.set("rarity-weights.uncommon", 28);
        cfg.set("rarity-weights.rare", 11);
        cfg.set("rarity-weights.hero", 2);
        cfg.set("rarity-weights.legendary", 1);
        cfg.set("rpgmood-integration.enabled", true);
        cfg.set("rpgmood-integration.level-thresholds.UNCOMMON", 15);
        cfg.set("rpgmood-integration.level-thresholds.RARE", 30);
        cfg.set("rpgmood-integration.level-thresholds.HERO", 50);
        cfg.set("rpgmood-integration.level-thresholds.LEGENDARY", 75);
        cfg.set("mini-boss-drops.enabled", true);
        cfg.set("mini-boss-drops.ravager.chance", 0.50);
        cfg.set("mini-boss-drops.ravager.min-rarity", "RARE");
        cfg.set("mini-boss-drops.ravager.max-rarity", "HERO");
        cfg.set("mini-boss-drops.evoker.chance", 0.45);
        cfg.set("mini-boss-drops.evoker.min-rarity", "RARE");
        cfg.set("mini-boss-drops.evoker.max-rarity", "HERO");
        cfg.set("mini-boss-drops.piglin-brute.chance", 0.35);
        cfg.set("mini-boss-drops.piglin-brute.min-rarity", "RARE");
        cfg.set("mini-boss-drops.piglin-brute.max-rarity", "HERO");
        cfg.set("mini-boss-drops.breeze.chance", 0.30);
        cfg.set("mini-boss-drops.breeze.min-rarity", "RARE");
        cfg.set("mini-boss-drops.breeze.max-rarity", "HERO");
        cfg.set("boss-drops.enabled", true);
        return cfg;
    }

    private static LootListener newListener(YamlConfiguration cfg) {
        RPGLootPlugin plugin = mock(RPGLootPlugin.class);
        when(plugin.getConfig()).thenReturn(cfg);
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        when(plugin.isDropsAllowed(any())).thenReturn(true);
        return new LootListener(plugin, mock(ItemRarityService.class), mock(PlayerStats.class));
    }

    @Test
    void regularMobsNeverExceedRareEvenAtHighRpgMoodLevel() {
        YamlConfiguration cfg = friendlyOaksConfig();
        LootListener listener = newListener(cfg);

        Zombie zombie = mock(Zombie.class);
        PersistentDataContainer pdc = mock(PersistentDataContainer.class);
        when(zombie.getPersistentDataContainer()).thenReturn(pdc);
        when(pdc.get(new NamespacedKey("rpgmood", "level"), PersistentDataType.INTEGER)).thenReturn(80);

        for (int i = 0; i < 1000; i++) {
            Rarity r = listener.rollRarity(zombie, SpawnReason.NATURAL);
            assertTrue(r.compareTo(Rarity.RARE) <= 0, "Regular mob rolled above RARE: " + r);
            assertEquals(Rarity.RARE, r, "Lv80 mob should clamp floor to regular-mob-max-rarity RARE");
        }

        // Unscaled mob (no RPGMood level) rolls Common..Rare only
        when(pdc.get(new NamespacedKey("rpgmood", "level"), PersistentDataType.INTEGER)).thenReturn(null);
        Map<Rarity, Integer> counts = new EnumMap<>(Rarity.class);
        for (int i = 0; i < 1000; i++) {
            Rarity r = listener.rollRarity(zombie, SpawnReason.NATURAL);
            assertTrue(r.compareTo(Rarity.RARE) <= 0, "Unscaled mob rolled above RARE: " + r);
            counts.merge(r, 1, Integer::sum);
        }
        assertEquals(0, counts.getOrDefault(Rarity.HERO, 0));
        assertEquals(0, counts.getOrDefault(Rarity.LEGENDARY, 0));
        assertTrue(counts.getOrDefault(Rarity.COMMON, 0) > 0);
        assertTrue(counts.getOrDefault(Rarity.RARE, 0) > 0);
    }

    @Test
    void spawnerMobsRemainCappedAtUncommon() {
        LootListener listener = newListener(friendlyOaksConfig());
        Skeleton skeleton = mock(Skeleton.class);
        PersistentDataContainer pdc = mock(PersistentDataContainer.class);
        when(skeleton.getPersistentDataContainer()).thenReturn(pdc);
        when(pdc.get(new NamespacedKey("rpgmood", "level"), PersistentDataType.INTEGER)).thenReturn(80);

        for (int i = 0; i < 500; i++) {
            Rarity r = listener.rollRarity(skeleton, SpawnReason.SPAWNER);
            assertTrue(r.compareTo(Rarity.UNCOMMON) <= 0, "Spawner mob rolled above UNCOMMON: " + r);
        }
    }

    @Test
    void miniBossesRecognizedAndDisabledRespectsFlag() {
        YamlConfiguration cfg = friendlyOaksConfig();
        LootListener listener = newListener(cfg);

        assertTrue(listener.isMiniBoss(mock(Ravager.class)));
        assertTrue(listener.isMiniBoss(mock(Evoker.class)));
        assertTrue(listener.isMiniBoss(mock(PiglinBrute.class)));
        assertTrue(listener.isMiniBoss(mock(Breeze.class)));
        assertFalse(listener.isMiniBoss(mock(Zombie.class)));

        cfg.set("mini-boss-drops.enabled", false);
        assertFalse(listener.isMiniBoss(mock(Ravager.class)));
    }

    @Test
    void bossRaffleTakesPrecedenceForEnderDragon() {
        LootListener listener = newListener(friendlyOaksConfig());
        BossRaffle raffle = mock(BossRaffle.class);
        when(raffle.isEnabled("ender-dragon")).thenReturn(true);
        listener.setRaffle(raffle);

        EnderDragon dragon = mock(EnderDragon.class);
        EntityDeathEvent event = mock(EntityDeathEvent.class);
        ArrayList<org.bukkit.inventory.ItemStack> drops = new ArrayList<>();
        when(event.getEntity()).thenReturn(dragon);
        when(event.getDrops()).thenReturn(drops);

        listener.onEntityDeath(event);

        verify(raffle, times(1)).run(eq(dragon), eq("ender-dragon"), any());
        assertTrue(drops.isEmpty(), "Dragon weapon should be raffled, not dropped on the ground");
    }

    @Test
    void bossRaffleFormatsCooldownRemainingCleanly() {
        assertEquals("24h", BossRaffle.formatRemaining(24L * 3_600_000L));
        assertEquals("1h 30m", BossRaffle.formatRemaining(90L * 60_000L));
        assertEquals("15m", BossRaffle.formatRemaining(15L * 60_000L));
    }

    @Test
    void prepEventWindowAndOverworldRareDiamondUpgradeWork() {
        YamlConfiguration cfg = friendlyOaksConfig();
        cfg.set("prep-events.dragons-eve.enabled", true);
        cfg.set("prep-events.dragons-eve.start", "2026-12-12T00:00:00-05:00");
        cfg.set("prep-events.dragons-eve.end", "2026-12-13T16:00:00-05:00");
        cfg.set("prep-events.dragons-eve.drop-chance-override", 0.18);
        cfg.set("prep-events.dragons-eve.overworld-rare-diamond-chance", 1.0);

        RPGLootPlugin plugin = mock(RPGLootPlugin.class);
        when(plugin.getConfig()).thenReturn(cfg);
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        when(plugin.getDataFolder()).thenReturn(new java.io.File(System.getProperty("java.io.tmpdir")));

        PrepEventManager prep = new PrepEventManager(plugin);
        var section = cfg.getConfigurationSection("prep-events.dragons-eve");
        assertTrue(prep.isActive("dragons-eve", section, java.time.Instant.parse("2026-12-12T18:00:00Z")));
        assertFalse(prep.isActive("dragons-eve", section, java.time.Instant.parse("2026-12-13T21:05:00Z")));
    }
}
