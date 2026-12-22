package com.okereke.rpgloot;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.LivingEntity;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

/**
 * Tier and level of a Friendly Oaks custom mob, stored on the entity itself.
 *
 * <p>RPGLoot writes them when MythicMobs spawns a mob ({@code FOTier} in the mob's file, and
 * its MythicMobs level). Plain cross-plugin keys, so RPGMood reads them without depending on
 * MythicMobs or RPGLoot: {@code friendlyoaks:tier} and {@code friendlyoaks:level}.
 *
 * <p>Tiers: 1 regional variant, 2 elite, 3 wandering mini-boss, 4 event boss.
 */
public final class MobTiers {

    public static final NamespacedKey TIER = new NamespacedKey("friendlyoaks", "tier");
    public static final NamespacedKey LEVEL = new NamespacedKey("friendlyoaks", "level");
    /** Set on mini-bosses the director placed, so it can track and clean them up. */
    public static final NamespacedKey DIRECTOR = new NamespacedKey("friendlyoaks", "director");

    public static final int MAX_TIER = 4;

    private MobTiers() {}

    public static void mark(LivingEntity entity, int tier, int level) {
        PersistentDataContainer pdc = entity.getPersistentDataContainer();
        pdc.set(TIER, PersistentDataType.INTEGER, clampTier(tier));
        pdc.set(LEVEL, PersistentDataType.INTEGER, Math.max(1, level));
    }

    /** The mob's tier, or null for vanilla mobs. */
    public static Integer tier(LivingEntity entity) {
        PersistentDataContainer pdc = entity.getPersistentDataContainer();
        return pdc == null ? null : pdc.get(TIER, PersistentDataType.INTEGER);
    }

    public static int level(LivingEntity entity) {
        return entity.getPersistentDataContainer().getOrDefault(LEVEL, PersistentDataType.INTEGER, 1);
    }

    static int clampTier(int tier) {
        return Math.max(1, Math.min(MAX_TIER, tier));
    }
}
