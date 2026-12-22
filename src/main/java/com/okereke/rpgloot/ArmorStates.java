package com.okereke.rpgloot;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

/**
 * Armor states from StatusEffects: Regeneration (heal every 5 s), Guard (a shield refilled every
 * 20 s) and Shadowstep (vanish when a mob drops you below 30% health, once every 90 s). Values
 * add up across worn pieces, with caps so a full set stays fair.
 */
public final class ArmorStates implements Listener {

    static final double MAX_REGEN = 3.0;
    static final double MAX_GUARD = 8.0;
    static final long SHADOWSTEP_COOLDOWN_MS = 90_000L;
    static final double SHADOWSTEP_THRESHOLD = 0.30;

    private final RPGLootPlugin plugin;
    private final ItemRarityService rarityService;
    private final Map<UUID, Long> shadowReady = new HashMap<>();

    public ArmorStates(RPGLootPlugin plugin, ItemRarityService rarityService) {
        this.plugin = plugin;
        this.rarityService = rarityService;
        Bukkit.getScheduler().runTaskTimer(plugin, this::regenTick, 100L, 100L);
        Bukkit.getScheduler().runTaskTimer(plugin, this::guardTick, 60L, 400L);
    }

    private void regenTick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            double amount = Math.min(MAX_REGEN, total(p, BonusStat.REGENERATION));
            if (amount > 0) StatusEffects.get().regen(p, amount);
        }
    }

    private void guardTick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            double amount = Math.min(MAX_GUARD, total(p, BonusStat.GUARD));
            if (amount > 0) StatusEffects.get().shield(p, amount);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHurt(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player p)) return;
        if (StatusEffects.isTicking(p) || fromPlayer(event)) return; // never in PvP or duels
        AttributeInstance max = p.getAttribute(Attribute.MAX_HEALTH);
        if (max == null) return;
        double after = p.getHealth() - event.getFinalDamage();
        if (after <= 0 || after >= max.getValue() * SHADOWSTEP_THRESHOLD) return;
        double seconds = best(p, BonusStat.SHADOWSTEP);
        if (seconds <= 0) return;
        long now = System.currentTimeMillis();
        if (shadowReady.getOrDefault(p.getUniqueId(), 0L) > now) return;
        shadowReady.put(p.getUniqueId(), now + SHADOWSTEP_COOLDOWN_MS);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline() && !p.isDead()) StatusEffects.get().shadowstep(p, (int) Math.ceil(seconds));
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        shadowReady.remove(event.getPlayer().getUniqueId());
    }

    private static boolean fromPlayer(EntityDamageEvent event) {
        if (!(event instanceof EntityDamageByEntityEvent byEntity)) return false;
        Entity damager = byEntity.getDamager();
        if (damager instanceof Player) return true;
        return damager instanceof Projectile proj && proj.getShooter() instanceof Player;
    }

    private double total(Player p, BonusStat stat) {
        double sum = 0;
        for (ItemStack piece : p.getInventory().getArmorContents()) {
            if (piece == null) continue;
            for (RolledStat rolled : rarityService.getBonusStats(piece)) {
                if (rolled.stat() == stat) sum += rolled.value();
            }
        }
        return sum;
    }

    private double best(Player p, BonusStat stat) {
        double best = 0;
        for (ItemStack piece : p.getInventory().getArmorContents()) {
            if (piece == null) continue;
            for (RolledStat rolled : rarityService.getBonusStats(piece)) {
                if (rolled.stat() == stat) best = Math.max(best, rolled.value());
            }
        }
        return best;
    }
}
