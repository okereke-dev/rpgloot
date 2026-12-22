package com.okereke.rpgloot;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

/**
 * Shared status engine: one implementation of each state, used by RPGLoot items (player → mob)
 * and by MythicMobs mobs through the {@code fostate} mechanic (mob → player), so a state looks
 * and behaves the same whoever applies it.
 */
public final class StatusEffects implements Listener {

    /** Every state the engine knows, with the names fostate accepts. */
    public enum State {
        BLEEDING("bleed"),
        POISON("poisonous"),
        FROST("chill", "chilling", "frostbite"),
        REGEN("regenerating", "regeneration"),
        SHIELD("shielded", "guard"),
        SHADOWSTEP("wraith", "shadow"),
        VOLATILE("burst", "explode");

        private final String[] aliases;

        State(String... aliases) {
            this.aliases = aliases;
        }

        public static State parse(String raw) {
            if (raw == null) return null;
            String key = raw.trim().toUpperCase(Locale.ROOT);
            for (State s : values()) {
                if (s.name().equals(key)) return s;
                for (String a : s.aliases) if (a.equalsIgnoreCase(key)) return s;
            }
            return null;
        }
    }

    private static final Set<UUID> TICKING = ConcurrentHashMap.newKeySet();
    /** Entities hit by a burst this tick: they never burst in turn (no chain reactions). */
    private static final Set<UUID> BURST_VICTIMS = ConcurrentHashMap.newKeySet();
    private static StatusEffects instance;

    private final RPGLootPlugin plugin;
    private final Map<UUID, BukkitRunnable> bleeds = new HashMap<>();
    private final Map<UUID, BukkitRunnable> poisons = new HashMap<>();
    private final Map<UUID, Double> shields = new HashMap<>();

    public StatusEffects(RPGLootPlugin plugin) {
        this.plugin = plugin;
        instance = this;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    public static StatusEffects get() {
        return instance;
    }

    /** True while a state tick is hurting this entity: on-hit bonuses must ignore that damage. */
    public static boolean isTicking(LivingEntity entity) {
        return TICKING.contains(entity.getUniqueId());
    }

    /** True when this entity was caught in a burst: its own death must not burst again. */
    public static boolean wasBurstVictim(Entity entity) {
        return BURST_VICTIMS.contains(entity.getUniqueId());
    }

    // ── Damage over time ─────────────────────────────────────────────────

    /** Bleeding: {@code tickDamage} every second for {@code seconds}, Slowness I and red drops. */
    public void bleed(LivingEntity target, LivingEntity source, double tickDamage, int seconds) {
        dot(bleeds, target, source, tickDamage, seconds, true, () -> {
            target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 25, 0, true, false, false));
            ParticleEffects.bleedTick(target);
        }, DamageNumbers.Type.BLEED);
    }

    /**
     * Poison: {@code tickDamage} every second for {@code seconds} with green motes. Never lethal,
     * like vanilla poison, but it also works on undead mobs.
     */
    public void poison(LivingEntity target, LivingEntity source, double tickDamage, int seconds) {
        dot(poisons, target, source, tickDamage, seconds, false,
                () -> ParticleEffects.poisonTick(target), DamageNumbers.Type.POISON);
    }

    private void dot(Map<UUID, BukkitRunnable> running, LivingEntity target, LivingEntity source,
                     double tickDamage, int seconds, boolean lethal, Runnable fx, DamageNumbers.Type number) {
        if (tickDamage <= 0 || seconds <= 0) return;
        BukkitRunnable existing = running.remove(target.getUniqueId());
        if (existing != null) existing.cancel();

        BukkitRunnable task = new BukkitRunnable() {
            int remaining = seconds;

            @Override
            public void run() {
                if (!target.isValid() || target.isDead() || remaining-- <= 0) {
                    if (running.get(target.getUniqueId()) == this) running.remove(target.getUniqueId());
                    cancel();
                    return;
                }
                double damage = lethal ? tickDamage : nonLethal(target.getHealth(), tickDamage);
                if (damage > 0) {
                    hurt(target, source, damage);
                    DamageNumbers.show(plugin, target.getLocation().add(0, target.getHeight() + 0.3, 0), damage, number);
                }
                fx.run();
            }
        };
        running.put(target.getUniqueId(), task);
        task.runTaskTimer(plugin, 20L, 20L);
    }

    /** Damage that leaves at least half a heart: poison never kills. */
    static double nonLethal(double health, double damage) {
        return Math.max(0.0, Math.min(damage, health - 1.0));
    }

    private void hurt(LivingEntity target, LivingEntity source, double damage) {
        // target.damage() applies knockback; state ticks must not push.
        Vector velocity = target.getVelocity().clone();
        TICKING.add(target.getUniqueId());
        try {
            if (source != null && source.isValid()) {
                target.damage(damage, source);
            } else {
                target.damage(damage);
            }
        } finally {
            TICKING.remove(target.getUniqueId());
        }
        target.setVelocity(velocity);
    }

    // ── Control ──────────────────────────────────────────────────────────

    /** Frost: Slowness (I, or II from amplifier 1) for {@code seconds}, frosted screen and snowflakes. */
    public void frost(LivingEntity target, int seconds, int amplifier) {
        if (seconds <= 0) return;
        int ticks = seconds * 20;
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, Math.max(0, amplifier), true, false, true));
        // Below 140 the freeze overlay shows but never hurts.
        target.setFreezeTicks(Math.max(target.getFreezeTicks(), Math.min(130, 60 + ticks)));
        ParticleEffects.frost(target);
        target.getWorld().playSound(target.getLocation(), Sound.BLOCK_POWDER_SNOW_STEP, 0.8f, 1.2f);
    }

    // ── Self states ──────────────────────────────────────────────────────

    /** Regeneration: heals {@code amount} at once (call it on a timer), with hearts. */
    public void regen(LivingEntity entity, double amount) {
        AttributeInstance max = entity.getAttribute(Attribute.MAX_HEALTH);
        if (amount <= 0 || max == null || entity.isDead()) return;
        double healed = Math.min(amount, max.getValue() - entity.getHealth());
        if (healed <= 0) return;
        entity.setHealth(entity.getHealth() + healed);
        ParticleEffects.regen(entity);
    }

    /** Shield: absorbs the next {@code amount} damage. A new shield only tops the old one up. */
    public void shield(LivingEntity entity, double amount) {
        if (amount <= 0) return;
        shields.merge(entity.getUniqueId(), amount, Math::max);
    }

    public double shieldLeft(LivingEntity entity) {
        return shields.getOrDefault(entity.getUniqueId(), 0.0);
    }

    /** Shadowstep: invisibility and Speed I for {@code seconds}; mobs chasing it lose the trail. */
    public void shadowstep(LivingEntity entity, int seconds) {
        if (seconds <= 0) return;
        int ticks = seconds * 20;
        entity.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, ticks, 0, true, false, true));
        entity.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, ticks, 0, true, false, true));
        ParticleEffects.shadow(entity);
        entity.getWorld().playSound(entity.getLocation(), Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 0.8f, 1.0f);
        for (Entity near : entity.getNearbyEntities(24, 12, 24)) {
            if (near instanceof Mob mob && entity.equals(mob.getTarget())) mob.setTarget(null);
        }
    }

    /**
     * Volatile burst at {@code at} after {@code delayTicks} (fuse smoke and hiss meanwhile).
     * Hits players when a mob bursts, hostile mobs when a player's kill bursts. Never breaks
     * blocks, never hurts tamed animals or villagers, never chains.
     */
    public void burst(Location at, LivingEntity source, double radius, double damage, int delayTicks, boolean hitPlayers) {
        if (damage <= 0 || radius <= 0 || at.getWorld() == null) return;
        Location center = at.clone();
        if (delayTicks > 0) {
            center.getWorld().playSound(center, Sound.ENTITY_CREEPER_PRIMED, 0.9f, 1.1f);
            new BukkitRunnable() {
                int left = delayTicks;

                @Override
                public void run() {
                    if (left <= 0) {
                        cancel();
                        explode(center, source, radius, damage, hitPlayers);
                        return;
                    }
                    ParticleEffects.fuse(center);
                    left -= 4;
                }
            }.runTaskTimer(plugin, 0L, 4L);
        } else {
            explode(center, source, radius, damage, hitPlayers);
        }
    }

    private void explode(Location center, LivingEntity source, double radius, double damage, boolean hitPlayers) {
        ParticleEffects.burst(center);
        center.getWorld().playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 0.7f, 1.3f);
        for (Entity e : center.getWorld().getNearbyEntities(center, radius, radius, radius)) {
            if (!(e instanceof LivingEntity victim) || victim.equals(source) || victim.isDead()) continue;
            if (victim instanceof Tameable t && t.isTamed()) continue;
            boolean isPlayer = victim instanceof Player;
            if (hitPlayers ? !isPlayer : !(victim instanceof Monster)) continue;
            if (isPlayer && ((Player) victim).getGameMode().name().matches("CREATIVE|SPECTATOR")) continue;
            BURST_VICTIMS.add(victim.getUniqueId());
            hurt(victim, source, damage);
        }
        plugin.getServer().getScheduler().runTaskLater(plugin, BURST_VICTIMS::clear, 2L);
    }

    /** Burst damage for a kill: a quarter of the victim's max health, between 2 and 10. */
    static double burstDamage(double victimMaxHealth) {
        return Math.max(2.0, Math.min(10.0, victimMaxHealth * 0.25));
    }

    // ── Listeners ────────────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof LivingEntity entity)) return;
        Double pool = shields.get(entity.getUniqueId());
        if (pool == null || pool <= 0) return;
        double absorbed = Math.min(pool, event.getDamage());
        event.setDamage(event.getDamage() - absorbed);
        double left = pool - absorbed;
        if (left <= 0.001) shields.remove(entity.getUniqueId());
        else shields.put(entity.getUniqueId(), left);
        ParticleEffects.shieldHit(entity);
        entity.getWorld().playSound(entity.getLocation(),
                left <= 0.001 ? Sound.ITEM_SHIELD_BREAK : Sound.ITEM_SHIELD_BLOCK, 0.7f, 1.2f);
        DamageNumbers.show(plugin, entity.getLocation().add(0, entity.getHeight() + 0.3, 0), absorbed, DamageNumbers.Type.SHIELD);
    }

    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        UUID id = event.getEntity().getUniqueId();
        shields.remove(id);
        BukkitRunnable b = bleeds.remove(id);
        if (b != null) b.cancel();
        BukkitRunnable p = poisons.remove(id);
        if (p != null) p.cancel();
    }

    public void shutdown() {
        bleeds.values().forEach(BukkitRunnable::cancel);
        poisons.values().forEach(BukkitRunnable::cancel);
        bleeds.clear();
        poisons.clear();
        shields.clear();
    }
}
