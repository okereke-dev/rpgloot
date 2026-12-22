package com.okereke.rpgloot;

import io.lumine.mythic.api.adapters.AbstractEntity;
import io.lumine.mythic.api.config.MythicLineConfig;
import io.lumine.mythic.api.skills.ITargetedEntitySkill;
import io.lumine.mythic.api.skills.SkillMetadata;
import io.lumine.mythic.api.skills.SkillResult;
import io.lumine.mythic.api.skills.ThreadSafetyLevel;
import io.lumine.mythic.bukkit.events.MythicMechanicLoadEvent;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

/**
 * MythicMobs bridge, registered only when MythicMobs is enabled. Adds the {@code fostate}
 * mechanic so custom mobs apply RPGLoot's states:
 * {@code - fostate{type=bleeding;damage=1.5;duration=3;chance=0.35} @target ~onAttack}
 */
public final class MythicStates implements Listener {

    @EventHandler
    public void onMechanicLoad(MythicMechanicLoadEvent event) {
        if (event.getMechanicName().equalsIgnoreCase("fostate")) {
            event.register(new StateMechanic(event.getConfig()));
        }
    }

    static final class StateMechanic implements ITargetedEntitySkill {
        private final StatusEffects.State state;
        private final double damage;
        private final int duration;
        private final double chance;

        StateMechanic(MythicLineConfig config) {
            this.state = StatusEffects.State.parse(config.getString(new String[] {"type", "t"}, "bleeding"));
            this.damage = config.getDouble(new String[] {"damage", "d"}, 1.0);
            this.duration = config.getInteger(new String[] {"duration", "dur"}, 3);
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
            // Damage grows with the mob's MythicMobs level: +10% per level above 1.
            double level = Math.max(1.0, data.getCaster().getLevel());
            double scaled = damage * (1.0 + 0.10 * (level - 1.0));
            switch (state) {
                case BLEEDING -> engine.bleed(living, source, scaled, duration);
            }
            return SkillResult.SUCCESS;
        }
    }
}
