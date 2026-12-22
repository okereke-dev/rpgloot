package com.okereke.rpgloot;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.entity.LivingEntity;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

/**
 * Shared status engine: one implementation of each state, used by RPGLoot items (player → mob)
 * and by MythicMobs mobs through the {@code fostate} mechanic (mob → player), so a state looks
 * and behaves the same whoever applies it.
 */
public final class StatusEffects {

    /** States the engine knows. Only BLEEDING is wired so far; the rest arrive with phase 1. */
    public enum State {
        BLEEDING;

        public static State parse(String raw) {
            if (raw == null) return null;
            try {
                return valueOf(raw.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }

    private static final Set<UUID> TICKING = ConcurrentHashMap.newKeySet();
    private static StatusEffects instance;

    private final RPGLootPlugin plugin;
    private final Map<UUID, BukkitRunnable> bleeds = new HashMap<>();

    public StatusEffects(RPGLootPlugin plugin) {
        this.plugin = plugin;
        instance = this;
    }

    public static StatusEffects get() {
        return instance;
    }

    /** True while a state tick is hurting this entity: on-hit bonuses must ignore that damage. */
    public static boolean isTicking(LivingEntity entity) {
        return TICKING.contains(entity.getUniqueId());
    }

    /**
     * Bleeding: {@code tickDamage} every second for {@code seconds}, Slowness I while it lasts and
     * red drops. A new bleed replaces the old one. {@code source} may be null.
     */
    public void bleed(LivingEntity target, LivingEntity source, double tickDamage, int seconds) {
        if (tickDamage <= 0 || seconds <= 0) return;
        BukkitRunnable existing = bleeds.remove(target.getUniqueId());
        if (existing != null) existing.cancel();

        BukkitRunnable bleed = new BukkitRunnable() {
            int remaining = seconds;

            @Override
            public void run() {
                if (!target.isValid() || target.isDead() || remaining-- <= 0) {
                    target.removePotionEffect(PotionEffectType.SLOWNESS);
                    bleeds.remove(target.getUniqueId());
                    cancel();
                    return;
                }
                // target.damage() applies knockback; bleed ticks must not push.
                Vector velocity = target.getVelocity().clone();
                TICKING.add(target.getUniqueId());
                try {
                    if (source != null && source.isValid()) {
                        target.damage(tickDamage, source);
                    } else {
                        target.damage(tickDamage);
                    }
                } finally {
                    TICKING.remove(target.getUniqueId());
                }
                target.setVelocity(velocity);
                target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 25, 0, true, false, false));
                ParticleEffects.bleedTick(target);
                DamageNumbers.show(plugin, target.getLocation().add(0, target.getHeight() + 0.3, 0),
                        tickDamage, DamageNumbers.Type.BLEED);
            }
        };
        bleeds.put(target.getUniqueId(), bleed);
        bleed.runTaskTimer(plugin, 20L, 20L);
    }

    public void shutdown() {
        bleeds.values().forEach(BukkitRunnable::cancel);
        bleeds.clear();
    }
}
