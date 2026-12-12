package com.okereke.rpgloot;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Timed or manually toggleable preparation events (e.g. "The Dragon's Eve") that
 * boost war supplies, drop chance, and Overworld rare diamond upgrades ahead of a boss event.
 */
public final class PrepEventManager implements Listener {

    private final RPGLootPlugin plugin;
    private final Random random = new Random();
    private final File stateFile;
    private final YamlConfiguration state;

    public PrepEventManager(RPGLootPlugin plugin) {
        this.plugin = plugin;
        this.stateFile = new File(plugin.getDataFolder(), "prep-events.yml");
        this.state = YamlConfiguration.loadConfiguration(stateFile);
    }

    /** Returns the first currently active prep-event id, or null if none is active. */
    public String activeEventId() {
        ConfigurationSection events = plugin.getConfig().getConfigurationSection("prep-events");
        if (events == null) return null;
        Instant now = Instant.now();
        for (String id : events.getKeys(false)) {
            if (isActive(id, events.getConfigurationSection(id), now)) {
                return id;
            }
        }
        return null;
    }

    public boolean isActive(String id) {
        ConfigurationSection ev = plugin.getConfig().getConfigurationSection("prep-events." + id);
        return isActive(id, ev, Instant.now());
    }

    boolean isActive(String id, ConfigurationSection ev, Instant now) {
        if (ev == null) return false;
        String override = state.getString("manual." + id, "");
        if ("on".equalsIgnoreCase(override)) return true;
        if ("off".equalsIgnoreCase(override)) return false;

        if (!ev.getBoolean("enabled", false)) return false;
        String rawStart = ev.getString("start", "");
        String rawEnd = ev.getString("end", "");
        if (rawStart.isBlank() && rawEnd.isBlank()) return true;
        Instant start = parseTime(rawStart, id);
        Instant end = parseTime(rawEnd, id);
        if (start != null && now.isBefore(start)) return false;
        if (end != null && !now.isBefore(end)) return false;
        return true;
    }

    public Set<String> configuredEventIds() {
        ConfigurationSection events = plugin.getConfig().getConfigurationSection("prep-events");
        return events == null ? Set.of() : events.getKeys(false);
    }

    /** Manually turns a prep event on or off and broadcasts public server + Discord messages. */
    public boolean setManualState(String id, boolean enable) {
        ConfigurationSection ev = plugin.getConfig().getConfigurationSection("prep-events." + id);
        if (ev == null) return false;
        state.set("manual." + id, enable ? "on" : "off");
        saveState();

        String displayName = ev.getString("display-name", id);
        Map<String, String> vars = Map.of("event", displayName, "id", id);
        String msg = ev.getString(enable ? "start-message" : "end-message", "");
        if (!msg.isBlank()) {
            Bukkit.broadcast(render(msg, vars));
        }
        for (String cmd : ev.getStringList(enable ? "start-commands" : "end-commands")) {
            dispatch(cmd, vars);
        }
        return true;
    }

    /** Effective mob drop-chance override while a prep event is active, or negative if none. */
    public double activeDropChanceOverride() {
        String id = activeEventId();
        if (id == null) return -1.0;
        return plugin.getConfig().getDouble("prep-events." + id + ".drop-chance-override", -1.0);
    }

    /** Chance for an Overworld RARE drop to upgrade its material pool to Tier 3 (Diamond). */
    public boolean shouldUpgradeOverworldRareToDiamond(LivingEntity entity, Rarity rarity) {
        if (rarity != Rarity.RARE) return false;
        if (entity.getWorld().getEnvironment() != World.Environment.NORMAL) return false;
        String id = activeEventId();
        if (id == null) return false;
        double chance = plugin.getConfig().getDouble("prep-events." + id + ".overworld-rare-diamond-chance", 0.0);
        return chance > 0.0 && random.nextDouble() < chance;
    }

    /**
     * Rolls bonus war supplies for a killed mob during an active prep event.
     * Farm spawns and spawner mobs are blocked (Trial Spawner allowed only for mini-bosses).
     */
    public void handleSupplyDrop(Player killer, LivingEntity entity, boolean isMiniBoss, List<ItemStack> drops) {
        String id = activeEventId();
        if (id == null) return;
        SpawnReason reason = entity.getEntitySpawnReason();
        if (reason == SpawnReason.SPAWNER) return;
        if (reason == SpawnReason.TRIAL_SPAWNER && !isMiniBoss) return;

        ConfigurationSection ev = plugin.getConfig().getConfigurationSection("prep-events." + id);
        if (ev == null) return;
        ConfigurationSection supplies = ev.getConfigurationSection("mob-supplies");
        if (supplies == null) return;

        ConfigurationSection bucket = null;
        if (isMiniBoss && supplies.isConfigurationSection("MINI_BOSS")) {
            bucket = supplies.getConfigurationSection("MINI_BOSS");
        } else if (supplies.isConfigurationSection(entity.getType().name())) {
            bucket = supplies.getConfigurationSection(entity.getType().name());
        } else if (supplies.isConfigurationSection("DEFAULT")) {
            bucket = supplies.getConfigurationSection("DEFAULT");
        }
        if (bucket == null) return;

        double chance = bucket.getDouble("chance", 0.0);
        if (chance <= 0.0 || random.nextDouble() > chance) return;

        List<Map<?, ?>> table = bucket.getMapList("items");
        if (table.isEmpty()) return;

        Map<?, ?> picked = pickWeighted(table);
        if (picked == null) return;

        int min = toInt(picked.get("min"), 1);
        int max = Math.max(min, toInt(picked.get("max"), min));
        int amount = min == max ? min : (min + random.nextInt(max - min + 1));
        String label = picked.get("label") != null ? String.valueOf(picked.get("label")) : String.valueOf(picked.get("item"));
        boolean announce = Boolean.TRUE.equals(picked.get("announce"));
        String spec = String.valueOf(picked.get("item"));

        boolean delivered = deliverSupply(killer, spec, amount, drops);
        if (!delivered) return;

        entity.getWorld().spawnParticle(Particle.PORTAL, entity.getLocation().add(0, 1.0, 0), 16, 0.35, 0.35, 0.35, 0.1);
        String eventName = ev.getString("display-name", id);
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("player", killer.getName());
        vars.put("event", eventName);
        vars.put("item", label);
        vars.put("amount", String.valueOf(amount));

        String actionbar = ev.getString("supply-actionbar",
                "<#C9A2FF>✦ <event> supply: <#F3C93F><amount>x <item>");
        if (!actionbar.isBlank()) {
            killer.sendActionBar(render(actionbar, vars));
        }

        if (announce) {
            String publicMsg = ev.getString("announce-message",
                    "<image:friendlyoaks:botin> <#8FD16A><player> <#E8E2D0>looted a <#C9A2FF><event> <#E8E2D0>supply: <#F3C93F><amount>x <item>");
            if (!publicMsg.isBlank()) {
                Bukkit.broadcast(render(publicMsg, vars));
            }
            for (String cmd : ev.getStringList("announce-commands")) {
                dispatch(cmd, vars);
            }
            killer.playSound(killer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.25f);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        String id = activeEventId();
        if (id == null) return;
        ConfigurationSection ev = plugin.getConfig().getConfigurationSection("prep-events." + id);
        if (ev == null) return;
        String joinMsg = ev.getString("join-message", "");
        if (joinMsg.isBlank()) return;
        Player p = event.getPlayer();
        Map<String, String> vars = Map.of("event", ev.getString("display-name", id), "player", p.getName());
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) p.sendMessage(render(joinMsg, vars));
        }, 40L);
    }

    private boolean deliverSupply(Player killer, String spec, int amount, List<ItemStack> drops) {
        if (spec == null || spec.isBlank()) return false;
        if (spec.startsWith("CMD:")) {
            String cmd = spec.substring(4).trim()
                    .replace("{player}", killer.getName())
                    .replace("{amount}", String.valueOf(amount));
            dispatchRaw(cmd);
            return true;
        }
        if (spec.startsWith("POTION:")) {
            String potionName = spec.substring(7).trim().toUpperCase(Locale.ROOT);
            try {
                PotionType type = PotionType.valueOf(potionName);
                ItemStack potion = new ItemStack(Material.POTION, amount);
                if (potion.getItemMeta() instanceof PotionMeta meta) {
                    meta.setBasePotionType(type);
                    potion.setItemMeta(meta);
                }
                drops.add(potion);
                return true;
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Invalid potion type in prep-events: " + potionName);
                return false;
            }
        }
        Material mat = Material.matchMaterial(spec.trim());
        if (mat == null) {
            plugin.getLogger().warning("Invalid material in prep-events: " + spec);
            return false;
        }
        drops.add(new ItemStack(mat, amount));
        return true;
    }

    private Map<?, ?> pickWeighted(List<Map<?, ?>> table) {
        double total = 0;
        for (Map<?, ?> row : table) total += toDouble(row.get("weight"), 1.0);
        if (total <= 0) return null;
        double roll = random.nextDouble() * total;
        for (Map<?, ?> row : table) {
            roll -= toDouble(row.get("weight"), 1.0);
            if (roll < 0) return row;
        }
        return table.get(table.size() - 1);
    }

    private static int toInt(Object o, int def) {
        if (o instanceof Number n) return n.intValue();
        try { return o == null ? def : Integer.parseInt(String.valueOf(o)); } catch (Exception e) { return def; }
    }

    private static double toDouble(Object o, double def) {
        if (o instanceof Number n) return n.doubleValue();
        try { return o == null ? def : Double.parseDouble(String.valueOf(o)); } catch (Exception e) { return def; }
    }

    private Instant parseTime(String raw, String eventId) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return OffsetDateTime.parse(raw.trim()).toInstant();
        } catch (DateTimeParseException e) {
            plugin.getLogger().warning("Invalid time '" + raw + "' in prep-events." + eventId);
            return null;
        }
    }

    private Component render(String template, Map<String, String> vars) {
        TagResolver.Builder tags = TagResolver.builder();
        for (Map.Entry<String, String> e : vars.entrySet()) {
            tags.resolver(Placeholder.unparsed(e.getKey(), e.getValue()));
        }
        return MiniMessage.miniMessage().deserialize(template, tags.build());
    }

    private void dispatch(String command, Map<String, String> vars) {
        String c = command;
        for (Map.Entry<String, String> e : vars.entrySet()) c = c.replace("{" + e.getKey() + "}", e.getValue());
        dispatchRaw(c);
    }

    private void dispatchRaw(String command) {
        String c = command.startsWith("/") ? command.substring(1) : command;
        try {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), c);
        } catch (Exception e) {
            plugin.getLogger().warning("Prep event command failed '" + c + "': " + e.getMessage());
        }
    }

    private void saveState() {
        try {
            state.save(stateFile);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save prep-events.yml: " + e.getMessage());
        }
    }
}
