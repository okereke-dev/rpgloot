package com.okereke.rpgloot;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ComplexEntityPart;
import org.bukkit.entity.EnderCrystal;
import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Boss raffle: instead of dropping the boss weapon on the ground for whoever grabs it first,
 * one participant wins it at random (every participant has the same 1-in-N chance).
 *
 * Two modes, both configured in config.yml:
 *  - boss-raffle.&lt;boss&gt;: the everyday raffle (rarity picked from rarity-weights).
 *  - events.&lt;id&gt;: while an event window is active for that boss, the raffle uses the event's
 *    fixed rarity and every participant also gets the event reward commands (once per event).
 *
 * Participants: players in the boss's world (optionally within a radius) who are not spectators,
 * have rpgloot.boss.drops, are not AFK and, if require-damage is on, hit the boss or its crystals.
 * Players who are dead (waiting to respawn) still count; their item and commands are delivered when
 * they respawn or next join. Every draw is logged to raffles.yml.
 */
public final class BossRaffle implements Listener {

    /** What the loot listener builds for the winner: the item plus the rarity to announce. */
    public record Prize(ItemStack item, Rarity rarity, Artifact artifact) {}

    private final RPGLootPlugin plugin;
    private final PlayerStats playerStats;
    private final SecureRandom random = new SecureRandom();
    private final Map<UUID, Long> lastActive = new ConcurrentHashMap<>();
    /** Boss UUID → players who hit it (or one of its crystals, for the dragon). */
    private final Map<UUID, Set<UUID>> helpers = new HashMap<>();
    /** Boss UUID → name of the last player who damaged it (fallback when getKiller() is null). */
    private final Map<UUID, String> lastHitters = new HashMap<>();
    private final Set<UUID> fightHelpers = new HashSet<>();
    private final File file;
    private final YamlConfiguration data;

    public BossRaffle(RPGLootPlugin plugin, PlayerStats playerStats) {
        this.plugin = plugin;
        this.playerStats = playerStats;
        this.file = new File(plugin.getDataFolder(), "raffles.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) lastActive.put(p.getUniqueId(), now);
    }

    public boolean isEnabled(String bossKey) {
        return bossKey != null && plugin.getConfig().getBoolean("boss-raffle." + bossKey + ".enabled", false);
    }

    // ── The draw ─────────────────────────────────────────────────────────

    /**
     * Runs the raffle for a dead boss. prizeFor builds the item for the rolled rarity.
     * Returns true if the raffle handled the boss (so no item must be dropped on the ground).
     */
    public boolean run(LivingEntity boss, String bossKey, Function<Rarity, Prize> prizeFor) {
        String base = "boss-raffle." + bossKey;
        ConfigurationSection cfg = plugin.getConfig().getConfigurationSection(base);
        if (cfg == null) return false;

        Set<UUID> hitters = new HashSet<>(helpers.getOrDefault(boss.getUniqueId(), Set.of()));
        String trackedKiller = lastHitters.remove(boss.getUniqueId());
        if (boss instanceof EnderDragon && cfg.getBoolean("crystal-hits-count", false)) hitters.addAll(fightHelpers);
        helpers.remove(boss.getUniqueId());
        if (boss instanceof EnderDragon) fightHelpers.clear();

        String killerName = boss.getKiller() != null
                ? boss.getKiller().getName()
                : (trackedKiller != null ? trackedKiller : "Unknown");

        List<Player> participants = participants(boss, cfg, hitters);
        String eventId = activeEvent(bossKey);
        ConfigurationSection ev = eventId == null ? null : plugin.getConfig().getConfigurationSection("events." + eventId);
        // Data key of this occurrence: dragons-wake@2026-12-27 with the Core calendar, else the config id.
        String eventKey = eventId == null ? null : occurrenceKey(eventId);

        if (participants.isEmpty()) {
            plugin.getLogger().info("Boss raffle (" + bossKey + "): nobody eligible, no prize.");
            log(bossKey, eventId, killerName, List.of(), null, null);
            return true;
        }

        // Global cooldown on non-event boss raffles (e.g. 24h on Ender Dragon to prevent crystal farming)
        double cooldownHours = cfg.getDouble("cooldown-hours", 0.0);
        if (ev == null && cooldownHours > 0.0) {
            long lastDraw = data.getLong("cooldowns." + bossKey, 0L);
            long cooldownMs = (long) (cooldownHours * 3_600_000L);
            long remainingMs = (lastDraw + cooldownMs) - System.currentTimeMillis();
            if (lastDraw > 0L && remainingMs > 0L) {
                String rem = formatRemaining(remainingMs);
                Map<String, String> cdVars = Map.of(
                        "remaining", rem,
                        "killer", killerName,
                        "boss", bossKey
                );
                String cdMsg = cfg.getString("cooldown-message",
                        "<gray>The Dragon's spoils are still recharging. Next raffle in <white><remaining></white> <dark_gray>(Final blow: <white><killer></white>)</dark_gray></gray>");
                if (!cdMsg.isBlank()) {
                    Component rendered = renderPlain(cdMsg, cdVars);
                    for (Player p : participants) p.sendMessage(rendered);
                }
                plugin.getLogger().info("Boss raffle (" + bossKey + ") skipped due to cooldown (" + rem + " remaining; final blow: " + killerName + ").");
                return true;
            }
        }

        if (ev != null && ev.getBoolean("random-gear-per-fighter")) {
            data.set("events-raffles." + eventKey, data.getInt("events-raffles." + eventKey, 0) + 1);
            data.set("cooldowns." + bossKey, System.currentTimeMillis());
            giveEventRewards(eventKey, ev, participants);
            for (Player fighter : participants) {
                Prize gear = rollEventGear();
                deliverItem(fighter, gear.item());
                if (gear.rarity() == Rarity.LEGENDARY) playerStats.incrementLegendariesFound(fighter);
            }
            log(bossKey, eventId, killerName, participants, null, null);
            return true;
        }

        Rarity rarity = ev != null ? parseRarity(ev.getString("rarity", "LEGENDARY"), Rarity.LEGENDARY)
                                   : pickWeighted(cfg.getConfigurationSection("rarity-weights"));
        Prize prize = prizeFor.apply(rarity);
        Player winner = participants.get(random.nextInt(participants.size()));

        // Event rewards first (everyone, once per event), then the prize, then the announcement.
        if (ev != null) {
            data.set("events-raffles." + eventKey, data.getInt("events-raffles." + eventKey, 0) + 1);
            giveEventRewards(eventKey, ev, participants);
        }
        data.set("cooldowns." + bossKey, System.currentTimeMillis());
        deliverItem(winner, prize.item());
        if (prize.rarity() == Rarity.LEGENDARY) playerStats.incrementLegendariesFound(winner);
        if (prize.artifact() != null) playerStats.recordArtifactFound(winner, prize.artifact());

        String itemName = plainName(prize.item());
        String names = String.join(", ", participants.stream().map(Player::getName).toList());
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("winner", winner.getName());
        vars.put("killer", killerName);
        vars.put("count", String.valueOf(participants.size()));
        vars.put("item", itemName);
        vars.put("rarity", prize.rarity().getDisplayName());
        vars.put("participants", names);
        vars.put("event", eventId == null ? "" : eventId);

        ConfigurationSection texts = ev != null ? ev : cfg;
        String msg = texts.getString("message", "");
        if (!msg.isBlank()) Bukkit.broadcast(render(msg, vars, prize));
        for (String c : texts.getStringList("commands")) dispatch(c, vars);
        for (Player online : Bukkit.getOnlinePlayers()) {
            online.playSound(online.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f, 1.0f);
        }

        plugin.getLogger().info("Boss raffle (" + bossKey + (eventId != null ? ", event " + eventId : "")
                + "): " + winner.getName() + " won " + prize.rarity().name() + " " + itemName
                + " (final blow: " + killerName + ", 1 of " + participants.size() + ": " + names + ")");
        log(bossKey, eventId, killerName, participants, winner, prize);
        return true;
    }

    private List<Player> participants(LivingEntity boss, ConfigurationSection cfg, Set<UUID> hitters) {
        double radius = cfg.getDouble("radius", 0);
        boolean requireDamage = cfg.getBoolean("require-damage", false);
        long afkMillis = (long) (cfg.getDouble("afk-minutes", 5) * 60_000);
        long now = System.currentTimeMillis();
        List<Player> out = new ArrayList<>();
        for (Player p : boss.getWorld().getPlayers()) {
            if (p.getGameMode() == GameMode.SPECTATOR) continue;
            if (!p.hasPermission("rpgloot.boss.drops")) continue;
            if (radius > 0 && p.getLocation().distanceSquared(boss.getLocation()) > radius * radius) continue;
            if (requireDamage && !hitters.contains(p.getUniqueId())) continue;
            if (afkMillis > 0 && !hitters.contains(p.getUniqueId())
                    && now - lastActive.getOrDefault(p.getUniqueId(), now) > afkMillis) continue;
            out.add(p);
        }
        return out;
    }

    /** First enabled event for this boss whose [start, end) window contains now, or null. */
    public String activeEvent(String bossKey) {
        ConfigurationSection events = plugin.getConfig().getConfigurationSection("events");
        if (events == null) return null;
        Instant now = Instant.now();
        for (String id : events.getKeys(false)) {
            if (id.equals(DragonCelebration.EVENT) && plugin.getDragonCelebration() != null
                    && plugin.getDragonCelebration().completed()) continue;
            ConfigurationSection ev = events.getConfigurationSection(id);
            if (ev == null || !ev.getBoolean("enabled", true)) continue;
            if (!bossKey.equals(ev.getString("boss", "ender-dragon"))) continue;
            EventWindows.Window window = EventWindows.current(ev, id, plugin.getLogger());
            if (window == null) continue;
            int max = ev.getInt("max-raffles", 1);
            if (max > 0 && data.getInt("events-raffles." + window.key(), 0) >= max) continue; // this week already won
            return id;
        }
        return null;
    }

    /** The data key of the running occurrence of events.<id>; the id itself without a Core calendar. */
    String occurrenceKey(String eventId) {
        EventWindows.Window w = EventWindows.current(
                plugin.getConfig().getConfigurationSection("events." + eventId), eventId, plugin.getLogger());
        return w == null ? eventId : w.key();
    }

    private void giveEventRewards(String eventId, ConfigurationSection ev, List<Player> participants) {
        List<String> rewarded = new ArrayList<>(data.getStringList("events-rewarded." + eventId));
        int bonusMin = ev.getInt("bonus-min-players", 0);
        boolean bonus = bonusMin > 0 && participants.size() >= bonusMin;
        List<String> cmds = new ArrayList<>(ev.getStringList("reward-commands"));
        if (bonus) cmds.addAll(ev.getStringList("bonus-commands"));
        for (Player p : participants) {
            String id = p.getUniqueId().toString();
            if (rewarded.contains(id)) continue;
            List<String> filled = cmds.stream().map(c -> c.replace("{player}", p.getName())).toList();
            if (p.isDead()) queueCommands(p.getUniqueId(), filled);
            else filled.forEach(this::dispatchRaw);
            rewarded.add(id);
        }
        data.set("events-rewarded." + eventId, rewarded);
        save();
    }

    // ── Delivery (dead players get it on respawn/join) ───────────────────

    private Prize rollEventGear() {
        Rarity rarity = random.nextBoolean() ? Rarity.HERO : Rarity.LEGENDARY;
        return plugin.getLootListener().buildEventGear(rarity);
    }

    void awardFinalHitGear(UUID winner) {
        Prize gear = rollEventGear();
        Player player = Bukkit.getPlayer(winner);
        if (player == null) {
            queueItem(winner, gear.item());
        } else {
            deliverItem(player, gear.item());
            if (gear.rarity() == Rarity.LEGENDARY) playerStats.incrementLegendariesFound(player);
        }
    }

    private void deliverItem(Player winner, ItemStack item) {
        if (winner.isDead() || !winner.isOnline()) {
            queueItem(winner.getUniqueId(), item);
            return;
        }
        giveNow(winner, List.of(item));
    }

    private void queueItem(UUID winner, ItemStack item) {
        String path = "pending." + winner + ".items";
        List<ItemStack> items = new ArrayList<>();
        for (Object o : data.getList(path, List.of())) if (o instanceof ItemStack s) items.add(s);
        items.add(item);
        data.set(path, items);
        save();
    }

    private void giveNow(Player p, List<ItemStack> items) {
        for (ItemStack left : p.getInventory().addItem(items.toArray(new ItemStack[0])).values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), left);
        }
    }

    private void queueCommands(UUID uuid, List<String> cmds) {
        String path = "pending." + uuid + ".commands";
        List<String> all = new ArrayList<>(data.getStringList(path));
        all.addAll(cmds);
        data.set(path, all);
        save();
    }

    private void deliverPending(Player p) {
        String base = "pending." + p.getUniqueId();
        if (!data.contains(base)) return;
        List<ItemStack> items = new ArrayList<>();
        for (Object o : data.getList(base + ".items", List.of())) if (o instanceof ItemStack s) items.add(s);
        List<String> cmds = data.getStringList(base + ".commands");
        data.set(base, null);
        save();
        if (!items.isEmpty()) giveNow(p, items);
        cmds.forEach(this::dispatchRaw);
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player p = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline() && !p.isDead()) deliverPending(p); }, 2L);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        lastActive.put(p.getUniqueId(), System.currentTimeMillis());
        Bukkit.getScheduler().runTaskLater(plugin, () -> { if (p.isOnline() && !p.isDead()) deliverPending(p); }, 40L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastActive.remove(event.getPlayer().getUniqueId());
    }

    // ── Activity and damage tracking ─────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (event.hasChangedOrientation() || event.hasChangedBlock()) {
            lastActive.put(event.getPlayer().getUniqueId(), System.currentTimeMillis());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent event) {
        lastActive.put(event.getPlayer().getUniqueId(), System.currentTimeMillis());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        Player attacker = attacker(event.getDamager());
        if (attacker == null) return;
        lastActive.put(attacker.getUniqueId(), System.currentTimeMillis());
        Entity target = event.getEntity();
        if (target instanceof ComplexEntityPart part) target = part.getParent();
        if (target instanceof EnderCrystal) {
            if (target.getWorld().getEnvironment() == org.bukkit.World.Environment.THE_END) fightHelpers.add(attacker.getUniqueId());
            return;
        }
        if (target instanceof LivingEntity living
                && (plugin.getLootListener().isBoss(living) || MobTiers.isEventBoss(living))) {
            helpers.computeIfAbsent(target.getUniqueId(), k -> new HashSet<>()).add(attacker.getUniqueId());
            lastHitters.put(target.getUniqueId(), attacker.getName());
        }
    }

    private Player attacker(Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile proj && proj.getShooter() instanceof Player p) return p;
        return null;
    }

    // ── History ──────────────────────────────────────────────────────────

    private void log(String bossKey, String eventId, String killerName, List<Player> participants, Player winner, Prize prize) {
        List<Map<?, ?>> history = new ArrayList<>(data.getMapList("history"));
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("time", Instant.now().toString());
        entry.put("boss", bossKey);
        if (eventId != null) entry.put("event", eventId);
        if (killerName != null && !killerName.isBlank()) entry.put("killer", killerName);
        entry.put("participants", participants.stream().map(Player::getName).toList());
        if (winner != null) {
            entry.put("winner", winner.getName());
            entry.put("winner-uuid", winner.getUniqueId().toString());
            entry.put("rarity", prize.rarity().name());
            entry.put("item", plainName(prize.item()));
        }
        history.add(entry);
        data.set("history", history);
        save();
    }

    /** Most recent draws first. */
    public List<Map<?, ?>> history(int limit) {
        List<Map<?, ?>> all = new ArrayList<>(data.getMapList("history"));
        List<Map<?, ?>> out = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0 && out.size() < limit; i--) out.add(all.get(i));
        return out;
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Could not save raffles.yml: " + e.getMessage());
        }
    }

    // ── Helpers ──────────────────────────────────────────────────────────

    private Rarity pickWeighted(ConfigurationSection weights) {
        if (weights == null) return Rarity.HERO;
        Map<Rarity, Double> w = new LinkedHashMap<>();
        double total = 0;
        for (String key : weights.getKeys(false)) {
            Rarity r = parseRarity(key, null);
            double v = weights.getDouble(key, 0);
            if (r == null || v <= 0) continue;
            w.put(r, v);
            total += v;
        }
        if (total <= 0) return Rarity.HERO;
        double roll = random.nextDouble() * total;
        for (Map.Entry<Rarity, Double> e : w.entrySet()) {
            roll -= e.getValue();
            if (roll < 0) return e.getKey();
        }
        return w.keySet().iterator().next();
    }

    private Rarity parseRarity(String raw, Rarity fallback) {
        if (raw == null) return fallback;
        try {
            return Rarity.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("Invalid rarity '" + raw + "' in boss raffle config");
            return fallback;
        }
    }

    private static String plainName(ItemStack item) {
        Component name = item.getItemMeta() != null ? item.getItemMeta().displayName() : null;
        return name != null ? PlainTextComponentSerializer.plainText().serialize(name) : item.getType().name();
    }

    static String formatRemaining(long millis) {
        long totalMinutes = Math.max(1L, (millis + 59_999L) / 60_000L);
        long hours = totalMinutes / 60L;
        long minutes = totalMinutes % 60L;
        if (hours > 0 && minutes > 0) return hours + "h " + minutes + "m";
        if (hours > 0) return hours + "h";
        return minutes + "m";
    }

    private Component renderPlain(String template, Map<String, String> vars) {
        TagResolver.Builder tags = TagResolver.builder();
        for (Map.Entry<String, String> e : vars.entrySet()) {
            tags.resolver(Placeholder.unparsed(e.getKey(), e.getValue()));
        }
        return MiniMessage.miniMessage().deserialize(template, tags.build());
    }

    private Component render(String template, Map<String, String> vars, Prize prize) {
        Component itemName = prize.item().getItemMeta() != null ? prize.item().getItemMeta().displayName() : null;
        if (itemName == null) itemName = Component.text(prize.item().getType().name());
        TagResolver.Builder tags = TagResolver.builder();
        for (Map.Entry<String, String> e : vars.entrySet()) {
            if (!e.getKey().equals("item")) tags.resolver(Placeholder.unparsed(e.getKey(), e.getValue()));
        }
        tags.resolver(Placeholder.component("item", itemName.hoverEvent(prize.item().asHoverEvent())));
        tags.resolver(Placeholder.styling("rarity_color", prize.rarity().getColor()));
        Component rarityTag = prize.artifact() != null ? RarityTags.artifactBadge() : RarityTags.badge(prize.rarity());
        if (rarityTag == null) rarityTag = Component.text(prize.artifact() != null ? "Artifact" : prize.rarity().getDisplayName(),
                prize.artifact() != null ? RarityTags.artifactColor() : prize.rarity().getColor());
        tags.resolver(Placeholder.component("rarity_tag", rarityTag));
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
            plugin.getLogger().warning("Boss raffle command failed '" + c + "': " + e.getMessage());
        }
    }
}
