package com.okereke.rpgloot;

import io.lumine.mythic.api.adapters.AbstractEntity;
import io.lumine.mythic.api.adapters.AbstractLocation;
import io.lumine.mythic.api.config.MythicLineConfig;
import io.lumine.mythic.api.skills.ITargetedEntitySkill;
import io.lumine.mythic.api.skills.SkillMetadata;
import io.lumine.mythic.api.skills.SkillResult;
import io.lumine.mythic.api.skills.ThreadSafetyLevel;
import io.lumine.mythic.api.skills.conditions.IEntityCondition;
import io.lumine.mythic.api.skills.conditions.ILocationCondition;
import io.lumine.mythic.bukkit.BukkitAdapter;
import io.lumine.mythic.bukkit.events.MythicConditionLoadEvent;
import io.lumine.mythic.bukkit.events.MythicMechanicLoadEvent;
import io.lumine.mythic.bukkit.events.MythicMobSpawnEvent;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import org.bukkit.Location;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

/**
 * MythicMobs bridge, registered only when MythicMobs is enabled.
 *
 * <p>Mechanic {@code fostate}: custom mobs apply RPGLoot's states, the same code as the items.
 * Damage and amounts grow 10% per mob level above 1; durations do not.
 * <pre>
 * - fostate{type=bleeding;damage=1;duration=3;chance=0.35} @target ~onAttack
 * - fostate{type=poison;damage=0.8;duration=4} @target ~onAttack
 * - fostate{type=frost;duration=2;amplifier=0} @target ~onAttack
 * - fostate{type=regen;amount=1} @self ~onTimer:100
 * - fostate{type=shield;amount=4} @self ~onSpawn
 * - fostate{type=shadowstep;duration=2} @self ~onDamaged 0.2
 * - fostate{type=volatile;damage=4;radius=3;delay=20} @self ~onDeath
 * </pre>
 *
 * <p>Condition {@code fo_unclaimed}: true outside Lands claims (always true without Lands).
 *
 * <p>Condition {@code fo_hostile}: true for hostile mobs. In a {@code REPLACE} random spawn it is
 * checked against the mob being replaced, so animals, bats and squid are never swapped.
 *
 * <p>On spawn, the mob's {@code FOTier} (1–4, default 1) and level are stored with {@link MobTiers}.
 */
public final class MythicStates implements Listener {

    private final Predicate<Location> unclaimed;

    public MythicStates(Predicate<Location> unclaimed) {
        this.unclaimed = unclaimed;
    }

    @EventHandler
    public void onMechanicLoad(MythicMechanicLoadEvent event) {
        if (event.getMechanicName().equalsIgnoreCase("fostate")) {
            event.register(new StateMechanic(event.getConfig()));
        }
    }

    @EventHandler
    public void onConditionLoad(MythicConditionLoadEvent event) {
        if (event.getConditionName().equalsIgnoreCase("fo_unclaimed")) {
            event.register((ILocationCondition) loc -> unclaimed.test(BukkitAdapter.adapt(loc)));
        } else if (event.getConditionName().equalsIgnoreCase("fo_hostile")) {
            event.register((IEntityCondition) entity -> BukkitAdapter.adapt(entity) instanceof Enemy);
        }
    }

    @EventHandler
    public void onMythicSpawn(MythicMobSpawnEvent event) {
        if (!(event.getEntity() instanceof LivingEntity living)) return;
        int tier = event.getMobType().getConfig().getInteger("FOTier", 1);
        MobTiers.mark(living, tier, (int) Math.round(event.getMobLevel()));
        MobTiers.markType(living, event.getMobType().getInternalName());
    }

    /** Level scaling shared by every amount: +10% per level above 1. */
    static double scaled(double base, double level) {
        return base * (1.0 + 0.10 * (Math.max(1.0, level) - 1.0));
    }

    static final class StateMechanic implements ITargetedEntitySkill {
        private final StatusEffects.State state;
        private final double damage;
        private final double amount;
        private final int duration;
        private final int amplifier;
        private final double radius;
        private final int delay;
        private final double chance;

        StateMechanic(MythicLineConfig config) {
            this.state = StatusEffects.State.parse(config.getString(new String[] {"type", "t"}, "bleeding"));
            this.damage = config.getDouble(new String[] {"damage", "d"}, 1.0);
            this.amount = config.getDouble(new String[] {"amount", "a"}, 1.0);
            this.duration = config.getInteger(new String[] {"duration", "dur"}, 3);
            this.amplifier = config.getInteger(new String[] {"amplifier", "lvl"}, 0);
            this.radius = config.getDouble(new String[] {"radius", "r"}, 3.0);
            this.delay = config.getInteger(new String[] {"delay"}, 20);
            this.chance = config.getDouble(new String[] {"chance", "c"}, 1.0);
        }

        @Override
        public ThreadSafetyLevel getThreadSafetyLevel() {
            return ThreadSafetyLevel.SYNC_ONLY;
        }

        @Override
        public SkillResult castAtEntity(SkillMetadata data, AbstractEntity target) {
            if (state == null) return SkillResult.INVALID_CONFIG;
            if (!(target.getBukkitEntity() instanceof LivingEntity living)) return SkillResult.INVALID_TARGET;
            if (chance < 1.0 && ThreadLocalRandom.current().nextDouble() >= chance) return SkillResult.CONDITION_FAILED;
            StatusEffects engine = StatusEffects.get();
            if (engine == null) return SkillResult.ERROR;
            Entity caster = data.getCaster().getEntity().getBukkitEntity();
            LivingEntity source = caster instanceof LivingEntity l ? l : null;
            double level = data.getCaster().getLevel();
            switch (state) {
                case BLEEDING -> engine.bleed(living, source, scaled(damage, level), duration);
                case POISON -> engine.poison(living, source, scaled(damage, level), duration);
                case FROST -> engine.frost(living, duration, amplifier);
                case REGEN -> engine.regen(living, scaled(amount, level));
                case SHIELD -> engine.shield(living, scaled(amount, level));
                case SHADOWSTEP -> engine.shadowstep(living, duration);
                case VOLATILE -> engine.burst(living.getLocation(), source, radius, scaled(damage, level), delay, true);
            }
            return SkillResult.SUCCESS;
        }
    }
}
