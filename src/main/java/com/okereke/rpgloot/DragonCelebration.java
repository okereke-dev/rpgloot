package com.okereke.rpgloot;

import io.papermc.paper.event.block.DragonEggFormEvent;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ComplexEntityPart;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class DragonCelebration implements Listener {
    static final String EVENT = "dragons-wake";
    private static final String CONFIG = "events." + EVENT + ".celebration";
    private static final Key ICON_FONT = Key.key("friendlyoaks:funciones");
    private final RPGLootPlugin plugin;
    private final Path file;
    private final YamlConfiguration state;
    private final NamespacedKey fireworkKey;
    private final NamespacedKey eggKey;
    private final Map<UUID, Fight> fights = new HashMap<>();

    private record Fighter(UUID id, String name) {}
    private record Score(Fighter fighter, double damage, long reachedAt) {}

    private static final class Fight {
        private final UUID dragon;
        private final Map<UUID, Score> scores = new HashMap<>();
        private long hits;
        private boolean lethal;
        private Fighter finalHit;

        Fight(UUID dragon) {
            this.dragon = dragon;
        }

        void hit(Fighter fighter, double damage, boolean lethal) {
            if (fighter != null) {
                Score previous = scores.get(fighter.id());
                scores.put(fighter.id(), new Score(fighter,
                        damage + (previous == null ? 0 : previous.damage()), ++hits));
            }
            this.lethal = lethal;
            this.finalHit = lethal ? fighter : null;
        }

        Score winner() {
            return scores.values().stream().min(java.util.Comparator.comparingDouble(Score::damage)
                    .reversed().thenComparingLong(Score::reachedAt)).orElse(null);
        }
    }

    DragonCelebration(RPGLootPlugin plugin) {
        this.plugin = plugin;
        file = plugin.getDataFolder().toPath().resolve("dragon-celebration.yml");
        state = YamlConfiguration.loadConfiguration(file.toFile());
        fireworkKey = new NamespacedKey(plugin, "dragon_celebration_firework");
        eggKey = new NamespacedKey(plugin, "dragon_event_egg");
        Bukkit.getScheduler().runTaskTimer(plugin, this::deliverPending, 20L, 100L);
    }

    /** The Dragon Egg of the running week was already awarded. */
    boolean completed() {
        if (!state.contains("award.winner")) return false;
        String occurrence = occurrence();
        // Old awards have no occurrence: they belong to the fixed window, key "dragons-wake".
        return occurrence != null && occurrence.equals(state.getString("award.occurrence", EVENT));
    }

    /** Key of the running week (dragons-wake@2026-12-27), or null when the window is closed. */
    private String occurrence() {
        EventWindows.Window w = EventWindows.current(plugin.getConfig().getConfigurationSection("events." + EVENT),
                EVENT, plugin.getLogger());
        return w == null ? null : w.key();
    }

    String status() {
        String occurrence = occurrence();
        String label = occurrence == null || !occurrence.contains("@") ? "" : " (" + occurrence + ")";
        return (completed() ? "COMPLETED" : windowOpen() ? "ACTIVE" : "INACTIVE") + label;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        Entity target = event.getEntity();
        if (target instanceof ComplexEntityPart part) target = part.getParent();
        if (!(target instanceof EnderDragon dragon) || completed() || !windowOpen()) return;
        var battle = dragon.getDragonBattle();
        if (battle == null || battle.getEnderDragon() == null
                || !dragon.getUniqueId().equals(battle.getEnderDragon().getUniqueId())) return;
        double health = dragon.getHealth();
        double damage = Math.min(health, event.getFinalDamage());
        if (!(damage > 0) || !Double.isFinite(damage)) return;

        Entity source = event.getDamageSource().getCausingEntity();
        if (source == null && event instanceof EntityDamageByEntityEvent byEntity) source = byEntity.getDamager();
        if (source instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter) source = shooter;
        Fighter fighter = source instanceof Player player ? new Fighter(player.getUniqueId(), player.getName()) : null;
        UUID world = dragon.getWorld().getUID();
        UUID id = dragon.getUniqueId();
        Fight fight = fights.get(world);
        if (fight == null || !fight.dragon.equals(id)) {
            fight = new Fight(id);
            fights.put(world, fight);
        }
        fight.hit(fighter, damage, damage >= health);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEgg(DragonEggFormEvent event) {
        World world = event.getBlock().getWorld();
        EnderDragon dragon = event.getDragonBattle().getEnderDragon();
        if (dragon != null && dragon.getUniqueId().toString().equals(state.getString("award.dragon"))) {
            event.setCancelled(true); // the egg of an awarded dragon was already given
            return;
        }
        if (completed() || !windowOpen()) return;
        Fight fight = fights.get(world.getUID());
        if (fight == null || !fight.lethal) return;
        if (dragon != null && !fight.dragon.equals(dragon.getUniqueId())) return;
        Score score = fight.winner();
        if (score == null) return;

        // Reserve the award before suppressing the vanilla egg or emitting any effects.
        Fighter winner = score.fighter();
        archivePreviousAward();
        state.set("award.occurrence", occurrence());
        state.set("award.delivered", null);
        state.set("award.dragon", fight.dragon.toString());
        state.set("award.winner", winner.id().toString());
        state.set("award.name", winner.name());
        state.set("award.damage", score.damage());
        state.set("award.final-hit", fight.finalHit == null ? null : fight.finalHit.name());
        state.set("award.completed-at", Instant.now().toString());
        if (!save()) {
            state.set("award", null);
            return;
        }
        fights.clear();
        event.setCancelled(true);
        deliverPending();

        announce("<icon> <#C9A2FF>The Dragon’s Wake is complete! <#8FD16A><player></#8FD16A> <#E8E2D0>dealt the most damage and earned the Dragon Egg.",
                '\uf389', winner.name());
        if (fight.finalHit != null) {
            boolean bonus = plugin.getConfig().getBoolean(CONFIG + ".final-hit-bonus");
            if (bonus) plugin.getBossRaffle().awardFinalHitGear(fight.finalHit.id());
            String message = "<icon> <#F3C93F>Final blow: <#8FD16A><player></#8FD16A>";
            if (bonus) message += " <#E8E2D0>earned an extra Hero or Legendary gear piece.";
            announce(message, '\uf38f', fight.finalHit.name());
        }
        var location = event.getBlock().getLocation().add(0.5, 2, 0.5);
        world.spawn(location, Firework.class, firework -> {
            firework.getPersistentDataContainer().set(fireworkKey, PersistentDataType.BYTE, (byte) 1);
            var meta = firework.getFireworkMeta();
            meta.setPower(0);
            meta.addEffect(FireworkEffect.builder().with(FireworkEffect.Type.STAR)
                    .withColor(Color.fromRGB(0xC9A2FF), Color.fromRGB(0xF3C93F))
                    .withFade(Color.fromRGB(0x8FD16A)).withTrail().build());
            firework.setFireworkMeta(meta);
        });
        plugin.getLogger().info("Dragon’s Wake completed: egg=" + winner.name() + ", final blow="
                + (fight.finalHit == null ? "unattributed" : fight.finalHit.name()));
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void preventFireworkDamage(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Firework firework
                && firework.getPersistentDataContainer().has(fireworkKey, PersistentDataType.BYTE)) {
            event.setCancelled(true);
        }
    }

    private boolean windowOpen() {
        var cfg = plugin.getConfig();
        if (!cfg.getBoolean(CONFIG + ".enabled") || !cfg.getBoolean("events." + EVENT + ".enabled", true)) return false;
        return occurrence() != null;
    }

    /** Keeps last week's award under history.<occurrence> before a new week's award replaces it. */
    private void archivePreviousAward() {
        var previous = state.getConfigurationSection("award");
        if (previous == null) return;
        String key = previous.getString("occurrence", EVENT).replace('.', '_');
        if (!previous.getBoolean("delivered")) {
            plugin.getLogger().warning("Dragon’s Wake: the egg of " + key + " for " + previous.getString("name")
                    + " was never delivered; kept in history." + key);
        }
        state.set("history." + key, previous.getValues(true));
        state.set("award", null);
    }

    private void announce(String template, char icon, String name) {
        Bukkit.broadcast(MiniMessage.miniMessage().deserialize(template,
                Placeholder.component("icon", Component.text(icon).font(ICON_FONT)),
                Placeholder.unparsed("player", name)));
    }

    private void deliverPending() {
        if (!completed() || state.getBoolean("award.delivered")) return;
        Player player = Bukkit.getPlayer(UUID.fromString(state.getString("award.winner")));
        if (player == null || player.isDead()) return;

        String token = state.getString("award.completed-at");
        var inventory = player.getInventory();
        boolean alreadyPresent = java.util.Arrays.stream(inventory.getStorageContents())
                .filter(item -> item != null && item.getType() == Material.DRAGON_EGG)
                .anyMatch(item -> token.equals(item.getItemMeta().getPersistentDataContainer()
                        .get(eggKey, PersistentDataType.STRING)));
        if (!alreadyPresent) {
            if (inventory.firstEmpty() == -1) return;
            ItemStack egg = new ItemStack(Material.DRAGON_EGG);
            egg.editMeta(meta -> meta.getPersistentDataContainer().set(eggKey, PersistentDataType.STRING, token));
            if (!inventory.addItem(egg).isEmpty()) return;
        }
        player.saveData();
        state.set("award.delivered", true);
        if (!save()) state.set("award.delivered", false);
    }

    private boolean save() {
        try {
            Path temporary = Files.createTempFile(file.getParent(), "dragon-celebration-", ".tmp");
            try {
                state.save(temporary.toFile());
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temporary);
            }
            return true;
        } catch (IOException e) {
            plugin.getLogger().severe("Could not persist Dragon’s Wake: " + e.getMessage());
            return false;
        }
    }
}
