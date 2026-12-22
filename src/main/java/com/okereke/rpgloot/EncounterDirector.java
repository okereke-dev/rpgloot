package com.okereke.rpgloot;

import io.lumine.mythic.bukkit.MythicBukkit;
import io.lumine.mythic.core.mobs.ActiveMob;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/**
 * Wandering mini-bosses (MythicMobs tier 3) near active players, never in the same place.
 *
 * <p>Every {@code director.interval-seconds} it looks at each player. An eligible player is not
 * AFK, has played actively for a while this session, is in an allowed world, stands outside
 * Lands claims, has no mini-boss nearby and is past their personal cooldown. Then it rolls the
 * chance (higher at night), finds ground 20–40 blocks away out of the player's view, warns them
 * and spawns a mob from the world's pool at a level based on their gear and the players nearby.
 * A mini-boss nobody fights, or whose player leaves, fades away. Registered only with MythicMobs.
 */
public final class EncounterDirector implements Listener {

    private final RPGLootPlugin plugin;
    private final ItemRarityService rarities;
    private final Predicate<Location> unclaimed;

    private final Map<UUID, Long> lastActive = new HashMap<>();
    private final Map<UUID, Long> activeSeconds = new HashMap<>();
    private final Map<UUID, Long> cooldownUntil = new HashMap<>();
    private final Map<UUID, Encounter> encounters = new HashMap<>();
    private final List<BukkitTask> tasks = new ArrayList<>();

    private record Encounter(UUID mob, UUID player, long spawnedAt, long[] lastHurt) {}

    /** Outcome of one look at a player, for /rpgloot director status and tests. */
    enum Check { OK, DISABLED, AFK, TOO_NEW, WORLD, CLAIMED, BOSS_NEARBY, COOLDOWN, CAP }

    public EncounterDirector(RPGLootPlugin plugin, ItemRarityService rarities, Predicate<Location> unclaimed) {
        this.plugin = plugin;
        this.rarities = rarities;
        this.unclaimed = unclaimed;
    }

    public void start() {
        long now = System.currentTimeMillis();
        for (Player p : plugin.getServer().getOnlinePlayers()) lastActive.put(p.getUniqueId(), now);
        tasks.add(plugin.getServer().getScheduler().runTaskTimer(plugin, this::countActivity, 20L * 60, 20L * 60));
        tasks.add(plugin.getServer().getScheduler().runTaskTimer(plugin, this::cleanup, 200L, 200L));
        long interval = Math.max(30, cfg().getLong("interval-seconds", 300)) * 20L;
        tasks.add(plugin.getServer().getScheduler().runTaskTimer(plugin, () -> tick(false), interval, interval));
    }

    public void stop() {
        tasks.forEach(BukkitTask::cancel);
        tasks.clear();
        for (Encounter e : encounters.values()) {
            Entity mob = plugin.getServer().getEntity(e.mob());
            if (mob != null) mob.remove();
        }
        encounters.clear();
    }

    private ConfigurationSection cfg() {
        ConfigurationSection s = plugin.getConfig().getConfigurationSection("director");
        return s != null ? s : plugin.getConfig().createSection("director");
    }

    // ── Activity (our own AFK check: no dependency on Core) ─────────────────

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        lastActive.put(e.getPlayer().getUniqueId(), System.currentTimeMillis());
        activeSeconds.put(e.getPlayer().getUniqueId(), 0L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        lastActive.remove(id);
        activeSeconds.remove(id);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (e.getTo() != null && (e.getFrom().getBlockX() != e.getTo().getBlockX()
                || e.getFrom().getBlockZ() != e.getTo().getBlockZ())) {
            lastActive.put(e.getPlayer().getUniqueId(), System.currentTimeMillis());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent e) {
        lastActive.put(e.getPlayer().getUniqueId(), System.currentTimeMillis());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    @SuppressWarnings("deprecation")
    public void onChat(AsyncPlayerChatEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        plugin.getServer().getScheduler().runTask(plugin, () -> lastActive.put(id, System.currentTimeMillis()));
    }

    private void countActivity() {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            if (!isAfk(p)) activeSeconds.merge(p.getUniqueId(), 60L, Long::sum);
        }
    }

    boolean isAfk(Player p) {
        long last = lastActive.getOrDefault(p.getUniqueId(), 0L);
        return System.currentTimeMillis() - last > cfg().getLong("afk-seconds", 180) * 1000L;
    }

    // ── Combat tracking ──────────────────────────────────────────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHurt(EntityDamageByEntityEvent e) {
        Encounter enc = encounters.get(e.getEntity().getUniqueId());
        if (enc == null) return;
        Entity damager = e.getDamager();
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Entity shooter) damager = shooter;
        if (damager instanceof Player) enc.lastHurt()[0] = System.currentTimeMillis();
    }

    /** Director mobs left over from before a restart are not tracked: remove them when they load. */
    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent e) {
        for (Entity entity : e.getEntities()) {
            if (entity.getPersistentDataContainer().has(MobTiers.DIRECTOR, PersistentDataType.STRING)
                    && !encounters.containsKey(entity.getUniqueId())) {
                entity.remove();
            }
        }
    }

    private void cleanup() {
        long now = System.currentTimeMillis();
        long idle = cfg().getLong("idle-despawn-minutes", 5) * 60_000L;
        double leash = cfg().getDouble("leash-distance", 80);
        encounters.values().removeIf(enc -> {
            Entity mob = plugin.getServer().getEntity(enc.mob());
            if (mob == null || mob.isDead() || !mob.isValid()) return true;
            // An offline player (relog, crash) does not count as far: only the idle timer applies.
            Player p = plugin.getServer().getPlayer(enc.player());
            boolean far = p != null && (!p.getWorld().equals(mob.getWorld())
                    || p.getLocation().distanceSquared(mob.getLocation()) > leash * leash);
            boolean ignored = now - Math.max(enc.spawnedAt(), enc.lastHurt()[0]) > idle;
            if (far || ignored) {
                mob.getWorld().spawnParticle(Particle.LARGE_SMOKE, mob.getLocation().add(0, 1, 0), 30, 0.5, 1, 0.5, 0.02);
                mob.remove();
                return true;
            }
            return false;
        });
    }

    // ── The decision ─────────────────────────────────────────────────────

    /** One pass over every player. {@code force} skips the chance roll (admin test). */
    public int tick(boolean force) {
        int spawned = 0;
        for (Player p : new ArrayList<>(plugin.getServer().getOnlinePlayers())) {
            if (check(p) != Check.OK) continue;
            double chance = cfg().getDouble("chance", 0.15);
            if (isNight(p.getWorld())) chance *= cfg().getDouble("night-multiplier", 1.6);
            chance *= eventMultiplier();
            if (!force && ThreadLocalRandom.current().nextDouble() > chance) continue;
            if (begin(p, null)) spawned++;
        }
        return spawned;
    }

    Check check(Player p) {
        ConfigurationSection c = cfg();
        if (!c.getBoolean("enabled", false)) return Check.DISABLED;
        if (encounters.size() >= c.getInt("max-active", 3)) return Check.CAP;
        if (isAfk(p) || p.getGameMode() == org.bukkit.GameMode.SPECTATOR
                || p.getGameMode() == org.bukkit.GameMode.CREATIVE) return Check.AFK;
        if (activeSeconds.getOrDefault(p.getUniqueId(), 0L) < c.getLong("min-active-minutes", 10) * 60L) return Check.TOO_NEW;
        if (pool(p.getWorld()).isEmpty()) return Check.WORLD;
        if (!unclaimed.test(p.getLocation())) return Check.CLAIMED;
        if (bossNear(p.getLocation(), c.getDouble("spacing", 96))) return Check.BOSS_NEARBY;
        if (System.currentTimeMillis() < cooldownUntil.getOrDefault(p.getUniqueId(), 0L)) return Check.COOLDOWN;
        return Check.OK;
    }

    private boolean bossNear(Location at, double radius) {
        for (Encounter e : encounters.values()) {
            Entity mob = plugin.getServer().getEntity(e.mob());
            if (mob != null && mob.getWorld().equals(at.getWorld())
                    && mob.getLocation().distanceSquared(at) < radius * radius) return true;
        }
        return false;
    }

    private List<String> pool(World world) {
        return cfg().getStringList("mobs." + world.getName());
    }

    /**
     * Highest multiplier among the running entries of director.event-multipliers. An entry is
     * running when its RPGLoot prep event of the same id is on, or its window (calendar: a Core
     * events.yml id, or start/end) contains now. E.g. blood-moon: {multiplier: 2.0, calendar: blood-moon}.
     */
    double eventMultiplier() {
        ConfigurationSection events = cfg().getConfigurationSection("event-multipliers");
        if (events == null) return 1.0;
        double best = 1.0;
        for (String id : events.getKeys(false)) {
            ConfigurationSection ev = events.getConfigurationSection(id);
            if (ev == null) continue;
            boolean prep = plugin.getPrepEvents() != null && plugin.getPrepEvents().isActive(id);
            boolean window = (ev.contains("calendar") || ev.contains("start"))
                    && EventWindows.current(ev, id, plugin.getLogger()) != null;
            if (prep || window) best = Math.max(best, ev.getDouble("multiplier", 1.0));
        }
        return best;
    }

    static boolean isNight(World world) {
        long t = world.getTime() % 24000L;
        return world.getEnvironment() == World.Environment.NORMAL && t >= 13000 && t <= 23000;
    }

    /** Warns the player, then spawns 3 s later. {@code mobName} null picks from the world's pool. */
    public boolean begin(Player p, String mobName) {
        List<String> pool = pool(p.getWorld());
        String type = mobName != null ? mobName : pool.isEmpty() ? null : pool.get(ThreadLocalRandom.current().nextInt(pool.size()));
        if (type == null || MythicBukkit.inst().getMobManager().getMythicMob(type).isEmpty()) return false;
        Location at = findSpot(p, cfg().getDouble("min-distance", 12), cfg().getDouble("max-distance", 24));
        if (at == null) return false;

        long cd = ThreadLocalRandom.current().nextLong(cfg().getLong("cooldown-minutes-min", 30), cfg().getLong("cooldown-minutes-max", 60) + 1);
        cooldownUntil.put(p.getUniqueId(), System.currentTimeMillis() + cd * 60_000L);

        String warning = cfg().getString("warning", "<#9A8FB5>You feel something watching you…</#9A8FB5>");
        if (warning != null && !warning.isBlank()) p.sendMessage(MiniMessage.miniMessage().deserialize(warning));
        p.playSound(p.getLocation(), Sound.AMBIENT_CAVE, 1f, 0.6f);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> spawn(p, type, at), 60L);
        return true;
    }

    private void spawn(Player p, String type, Location at) {
        if (!p.isOnline()) return;
        int level = levelFor(p);
        ActiveMob am = MythicBukkit.inst().getMobManager().spawnMob(type, at, level);
        if (am == null || !(am.getEntity().getBukkitEntity() instanceof LivingEntity mob)) return;
        mob.getPersistentDataContainer().set(MobTiers.DIRECTOR, PersistentDataType.STRING, p.getUniqueId().toString());
        encounters.put(mob.getUniqueId(), new Encounter(mob.getUniqueId(), p.getUniqueId(), System.currentTimeMillis(), new long[] {0L}));
        at.getWorld().playSound(at, Sound.ENTITY_WARDEN_EMERGE, 1f, 1.2f);
        plugin.getLogger().info("Director: " + type + " Lv " + level + " near " + p.getName());
    }

    /** Level from the player's RPGLoot gear and the players around them. */
    int levelFor(Player p) {
        int score = 0;
        for (ItemStack item : p.getInventory().getArmorContents()) score += rarityPoints(item);
        score += rarityPoints(p.getInventory().getItemInMainHand());
        int nearby = 0;
        for (Player other : p.getWorld().getPlayers()) {
            if (other != p && other.getLocation().distanceSquared(p.getLocation()) < 48 * 48) nearby++;
        }
        return levelFrom(score, nearby, cfg().getInt("max-level", 30));
    }

    static int levelFrom(int gearPoints, int otherPlayers, int maxLevel) {
        return Math.max(1, Math.min(maxLevel, 3 + gearPoints / 2 + 2 * otherPlayers));
    }

    private int rarityPoints(ItemStack item) {
        if (item == null || item.getType() == Material.AIR) return 0;
        Rarity r = rarities.getRarity(item);
        return r == null ? 0 : r.ordinal() + 1;
    }

    /** Ground min–max blocks away (12–24 by default), behind or beside the player, outside claims. */
    Location findSpot(Player p, double min, double max) {
        Location base = p.getLocation();
        Vector look = base.getDirection().setY(0);
        if (look.lengthSquared() < 1e-6) look = new Vector(0, 0, 1);
        look.normalize();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int attempt = 0; attempt < 24; attempt++) {
            double angle = r.nextDouble(Math.PI * 2);
            Vector dir = new Vector(Math.cos(angle), 0, Math.sin(angle));
            if (dir.dot(look) > -0.2) continue; // out of view: roughly behind
            double dist = r.nextDouble(min, max);
            int x = base.getBlockX() + (int) Math.round(dir.getX() * dist);
            int z = base.getBlockZ() + (int) Math.round(dir.getZ() * dist);
            Location spot = standable(base.getWorld(), x, base.getBlockY(), z);
            if (spot != null && unclaimed.test(spot)) return spot;
        }
        return null;
    }

    private static Location standable(World world, int x, int y, int z) {
        if (!world.isChunkLoaded(x >> 4, z >> 4)) return null;
        for (int dy = 6; dy >= -8; dy--) {
            Block feet = world.getBlockAt(x, y + dy, z);
            Block ground = feet.getRelative(0, -1, 0);
            if (ground.getType().isSolid() && feet.isPassable() && !feet.isLiquid()
                    && feet.getRelative(0, 1, 0).isPassable() && !feet.getRelative(0, 1, 0).isLiquid()) {
                return feet.getLocation().add(0.5, 0, 0.5);
            }
        }
        return null;
    }

    // ── Admin ────────────────────────────────────────────────────────────

    public List<Component> status() {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.text("Director: " + (cfg().getBoolean("enabled", false) ? "on" : "off")
                + " · active " + encounters.size() + "/" + cfg().getInt("max-active", 3)
                + " · event ×" + eventMultiplier()));
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            long cd = Math.max(0, cooldownUntil.getOrDefault(p.getUniqueId(), 0L) - System.currentTimeMillis()) / 60_000L;
            lines.add(Component.text(" " + p.getName() + ": " + check(p) + " · active "
                    + activeSeconds.getOrDefault(p.getUniqueId(), 0L) / 60 + " min · cooldown " + cd + " min · level " + levelFor(p)));
        }
        return lines;
    }

    /** Admin: skip activity and cooldown, warn and spawn now. */
    public boolean force(Player p, String mob) {
        cooldownUntil.remove(p.getUniqueId());
        return begin(p, mob);
    }

    /** Admin: spawn the event boss next to the player (no director tracking, it never fades). */
    public boolean spawnBoss(Player p, String type) {
        String name = type != null ? type : cfg().getString("event-boss", "RotwoodKing");
        if (MythicBukkit.inst().getMobManager().getMythicMob(name).isEmpty()) return false;
        Location at = findSpot(p, 8, 14);
        if (at == null) at = p.getLocation();
        int level = Math.max(levelFor(p), cfg().getInt("event-boss-min-level", 5));
        return MythicBukkit.inst().getMobManager().spawnMob(name, at, level) != null;
    }
}
