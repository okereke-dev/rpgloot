package com.okereke.rpgloot;

import org.bukkit.World;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Handles all item drops from mobs and bosses.
 *
 * Material tier (ceiling model — mobs drop up to, never above, their tier):
 *   T1 — Overworld basic       → up to Iron
 *   T2 — Overworld structures  → up to Golden
 *   T3 — Nether + End          → up to Diamond
 *   Bosses only                → up to Netherite
 *
 * Drop category weights (config {@code drop-weights}, default 70/15/15):
 *   weapon / armor / tool — tools use the full rarity roller (Legendary possible).
 *
 * Weapon type selection within the weapon category (weighted):
 *   70% — mob's signature weapon type (thematic)
 *   30% — any weapon from the tier pool (variety)
 */
public final class LootListener implements Listener {

    private static final Set<String> DEFAULT_EXCLUDED_MOBS = Set.of("SILVERFISH", "ENDERMITE");
    private static final Set<String> DEFAULT_EXCLUDED_SPAWN_REASONS = Set.of(
            "POTION_EFFECT", "SILVERFISH_BLOCK", "SLIME_SPLIT", "SPAWNER_EGG", "BREEDING");

    private final RPGLootPlugin plugin;
    private final ItemRarityService rarityService;
    private final RarityRoller roller;
    private final DropAnnouncer announcer;
    private final PlayerStats playerStats;
    private final Random random = new Random();
    private Set<String> excludedMobs;
    private Set<String> excludedSpawnReasons;
    private BossRaffle raffle;
    private PrepEventManager prepEvents;

    public LootListener(RPGLootPlugin plugin, ItemRarityService rarityService, PlayerStats playerStats) {
        this.plugin = plugin;
        this.rarityService = rarityService;
        this.roller = new RarityRoller(plugin.getConfig(), plugin.getLogger());
        this.announcer = new DropAnnouncer(plugin);
        this.playerStats = playerStats;
        loadExclusions();
    }

    /** Set once at startup; when a boss has boss-raffle enabled, its weapon is raffled instead of dropped. */
    public void setRaffle(BossRaffle raffle) {
        this.raffle = raffle;
    }

    /** Set once at startup; drives timed/manual preparation events such as The Dragon's Eve. */
    public void setPrepEvents(PrepEventManager prepEvents) {
        this.prepEvents = prepEvents;
    }

    public void reload() {
        roller.reload(plugin.getConfig());
        loadExclusions();
    }

    private void loadExclusions() {
        excludedMobs = loadUpperSet("excluded-mobs", DEFAULT_EXCLUDED_MOBS);
        excludedSpawnReasons = loadUpperSet("excluded-spawn-reasons", DEFAULT_EXCLUDED_SPAWN_REASONS);
    }

    private Set<String> loadUpperSet(String path, Set<String> defaults) {
        if (!plugin.getConfig().contains(path)) return defaults;
        return plugin.getConfig().getStringList(path).stream()
                .filter(s -> s != null && !s.isBlank())
                .map(s -> s.trim().toUpperCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    boolean isLootBlocked(EntityType type, SpawnReason reason) {
        return isLootBlocked(type, reason, excludedMobs, excludedSpawnReasons);
    }

    static boolean isLootBlocked(EntityType type, SpawnReason reason,
                                 Set<String> blockedMobs, Set<String> blockedReasons) {
        if (type != null && blockedMobs.contains(type.name())) return true;
        return reason != null && blockedReasons.contains(reason.name());
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        LivingEntity entity = event.getEntity();

        Integer customTier = MobTiers.tier(entity);
        if (customTier != null) {
            handleTieredDrop(event, entity, customTier);
            return;
        }

        if (isBoss(entity)) {
            handleBossDrop(event, entity);
            return;
        }

        if (isMiniBoss(entity)) {
            handleMiniBossDrop(event, entity);
            return;
        }

        if (!(entity instanceof Monster)) return;
        if (isLootBlocked(entity.getType(), entity.getEntitySpawnReason())) return;
        if (!(entity.getKiller() instanceof Player killer)) return;
        if (!killer.hasPermission("rpgloot.drops")) return;
        if (!plugin.isDropsAllowed(entity.getLocation())) return;

        double dropChance = plugin.getConfig().getDouble("drop-chance", 0.08);
        if (prepEvents != null) {
            double override = prepEvents.activeDropChanceOverride();
            if (override > 0.0) dropChance = override;
            prepEvents.handleSupplyDrop(killer, entity, false, event.getDrops());
        }
        if (random.nextDouble() > dropChance) return;

        int tier = getMobTier(entity);
        Rarity rarity = rollRarity(entity, entity.getEntitySpawnReason());
        if (tier < 3 && prepEvents != null && prepEvents.shouldUpgradeOverworldRareToDiamond(entity, rarity)) {
            tier = 3;
        }
        ItemStack item = rollDropItem(entity, tier, rarity);
        event.getDrops().add(item);
        announcer.announce(killer, item, rarity);
        if (rarity == Rarity.LEGENDARY) playerStats.incrementLegendariesFound(killer);
    }

    /**
     * Picks weapon / armor / tool by {@code drop-weights} and applies rarity.
     * Package-private: reused by {@link MobEquipListener}.
     */
    ItemStack rollDropItem(LivingEntity entity, int tier, Rarity rarity) {
        int wWeapon = Math.max(0, plugin.getConfig().getInt("drop-weights.weapon", 70));
        int wArmor = Math.max(0, plugin.getConfig().getInt("drop-weights.armor", 15));
        int wTool = Math.max(0, plugin.getConfig().getInt("drop-weights.tool", 15));
        int total = wWeapon + wArmor + wTool;
        if (total <= 0) {
            wWeapon = 70;
            wArmor = 15;
            wTool = 15;
            total = 100;
        }

        int roll = random.nextInt(total);
        ItemStack item;
        if (roll < wWeapon) {
            List<org.bukkit.Material> pool = getWeaponPool(entity, tier);
            item = new ItemStack(pool.get(random.nextInt(pool.size())));
            rarityService.applyRarity(item, rarity);
        } else if (roll < wWeapon + wArmor) {
            List<org.bukkit.Material> pool = getArmorPool(tier);
            item = new ItemStack(pool.get(random.nextInt(pool.size())));
            rarityService.applyRarity(item, rarity);
        } else {
            List<org.bukkit.Material> pool = getToolPool(tier);
            org.bukkit.Material mat = pool.get(random.nextInt(pool.size()));
            item = new ItemStack(mat);
            WeaponType type = ToolCrafting.resolveToolType(mat);
            if (type != null) {
                rarityService.applyRarity(item, rarity, type);
            } else {
                rarityService.applyRarity(item, rarity);
            }
        }
        return item;
    }

    /** Shared by death drops and spawn equipment. Regular mob and spawner ceilings take precedence over RPGMood floors. */
    Rarity rollRarity(LivingEntity entity, SpawnReason spawnReason) {
        boolean fromSpawner = spawnReason == SpawnReason.SPAWNER || spawnReason == SpawnReason.TRIAL_SPAWNER;
        Rarity regularCap = parseConfigRarity("regular-mob-max-rarity", Rarity.LEGENDARY);
        Rarity max = fromSpawner && Rarity.UNCOMMON.compareTo(regularCap) < 0 ? Rarity.UNCOMMON : regularCap;
        if (!plugin.getConfig().getBoolean("rpgmood-integration.enabled", true)) {
            return roller.rollWithMax(max);
        }

        Integer mobLevel = RPGMoodIntegration.getMobLevel(entity);
        if (mobLevel == null || mobLevel <= 0) {
            return roller.rollWithMax(max);
        }

        Rarity floor = RPGMoodIntegration.getRarityFloor(mobLevel, plugin.getConfig().getConfigurationSection("rpgmood-integration.level-thresholds"));
        if (floor == null) return roller.rollWithMax(max);
        return floor.compareTo(max) >= 0 ? max : roller.rollWithRange(floor, max);
    }

    // ── Tier detection ────────────────────────────────────────────────────

    int getMobTier(LivingEntity entity) {
        World.Environment env = entity.getWorld().getEnvironment();
        // Nether and End both cap at Diamond — Netherite is boss-exclusive
        if (env == World.Environment.NETHER || env == World.Environment.THE_END) return 3;
        if (isStructureMob(entity)) return 2;
        return 1;
    }

    private boolean isStructureMob(LivingEntity entity) {
        return entity instanceof Pillager
                || entity instanceof Vindicator
                || entity instanceof Evoker
                || entity instanceof Witch
                || entity instanceof Ravager
                || entity instanceof Illusioner;
    }

    // ── Pool selection ────────────────────────────────────────────────────

    List<org.bukkit.Material> getWeaponPool(LivingEntity entity, int tier) {
        List<org.bukkit.Material> genericPool = getGenericWeaponPool(tier);
        List<org.bukkit.Material> specificPool = getMobSpecificPool(entity, tier);

        if (specificPool == null) return genericPool;

        // 70% signature weapon type, 30% generic tier pool for variety
        return random.nextDouble() < 0.70 ? specificPool : genericPool;
    }

    private List<org.bukkit.Material> getMobSpecificPool(LivingEntity entity, int tier) {
        if (entity instanceof Skeleton || entity instanceof Stray) return ItemPools.RANGED;
        if (entity instanceof Drowned)   return ItemPools.TRIDENTS;
        if (entity instanceof Pillager)  return ItemPools.CROSSBOWS;
        // Piglins are thematically gold-locked — no variety roll for them
        if (entity instanceof Piglin || entity instanceof PiglinBrute
                || entity instanceof PigZombie)                    return ItemPools.PIGLIN;
        if (entity instanceof WitherSkeleton) return ItemPools.SWORDS_T3; // Nether → diamond ceiling
        if (entity instanceof Vindicator)     return ItemPools.AXES_T2;   // Structure → golden ceiling
        return null; // generic mobs use tier pool only
    }

    private List<org.bukkit.Material> getGenericWeaponPool(int tier) {
        return switch (tier) {
            case 3  -> ItemPools.WEAPONS_T3;
            case 2  -> ItemPools.WEAPONS_T2;
            default -> ItemPools.WEAPONS_T1;
        };
    }

    List<org.bukkit.Material> getArmorPool(int tier) {
        return switch (tier) {
            case 3  -> ItemPools.ARMOR_T3;
            case 2  -> ItemPools.ARMOR_T2;
            default -> ItemPools.ARMOR_T1;
        };
    }

    List<org.bukkit.Material> getToolPool(int tier) {
        return switch (tier) {
            case 3  -> ItemPools.TOOLS_T3;
            case 2  -> ItemPools.TOOLS_T2;
            default -> ItemPools.TOOLS_T1;
        };
    }

    // ── Friendly Oaks custom mobs (MythicMobs, tiers 1–4) ────────────────

    /** Custom mobs follow mythic-tiers.<tier>; the vanilla rules never apply to them. */
    private void handleTieredDrop(EntityDeathEvent event, LivingEntity entity, int tier) {
        // Event boss with a raffle: one random fighter wins the prize, whoever landed the last hit.
        if (tier >= MobTiers.MAX_TIER && raffle != null) {
            String key = eventBossRaffleKey(entity);
            if (key != null && plugin.isDropsAllowed(entity.getLocation())) {
                bossKilled(entity.getKiller() != null ? entity.getKiller().getName() : null, entity);
                raffle.run(entity, key, rarity -> buildEventBossPrize(entity, rarity, key));
                return;
            }
        }
        if (!(entity.getKiller() instanceof Player killer)) return;
        if (tier >= 4) bossKilled(killer.getName(), entity);
        if (!killer.hasPermission("rpgloot.drops")) return;
        if (!plugin.isDropsAllowed(entity.getLocation())) return;

        TierDropRule rule = TierDropRule.from(plugin.getConfig().getConfigurationSection("mythic-tiers"), tier);
        if (random.nextDouble() > rule.chance()) return;
        int gear = Math.max(rule.gearTier(), getMobTier(entity));
        for (int i = 0; i < rule.items(); i++) {
            Rarity rarity = rule.hasWeights() ? rule.roll(random) : roller.rollWithRange(rule.min(), rule.max());
            ItemStack item = rollDropItem(entity, gear, rarity);
            event.getDrops().add(item);
            announcer.announce(killer, item, rarity);
            if (rarity == Rarity.LEGENDARY) playerStats.incrementLegendariesFound(killer);
        }
    }

    /** Event boss down: in-game broadcast and the configured console commands (Discord alert). */
    private void bossKilled(String killerName, LivingEntity boss) {
        if (killerName == null) killerName = "The server";
        String name = boss.getCustomName() == null ? boss.getType().name() : boss.getCustomName();
        String plain = org.bukkit.ChatColor.stripColor(name).replaceAll("\\s*Lv\\s*\\d+$", "").trim();
        String message = plugin.getConfig().getString("event-boss.broadcast",
                "<#F3C93F>⚔</#F3C93F> <#8FD16A>{player}</#8FD16A> <#E8E2D0>defeated</#E8E2D0> <#E05A4F>{boss}</#E05A4F><#E8E2D0>!</#E8E2D0>");
        if (message != null && !message.isBlank()) {
            plugin.getServer().broadcast(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage()
                    .deserialize(message.replace("{player}", killerName).replace("{boss}", plain)));
        }
        for (String command : plugin.getConfig().getStringList("event-boss.on-kill-commands")) {
            if (command == null || command.isBlank()) continue;
            plugin.getServer().dispatchCommand(plugin.getServer().getConsoleSender(),
                    command.replace("{player}", killerName).replace("{boss}", plain));
        }
    }

    /**
     * Raffle config for an event boss: boss-raffle.mm-&lt;mob&gt; (e.g. mm-rotwoodking) if it exists,
     * else boss-raffle.mythic-boss. Null when neither is enabled (the killer gets the drops).
     */
    String eventBossRaffleKey(LivingEntity boss) {
        String type = MobTiers.type(boss);
        if (type != null) {
            String own = "mm-" + type.toLowerCase(java.util.Locale.ROOT);
            if (plugin.getConfig().isConfigurationSection("boss-raffle." + own)) return raffle.isEnabled(own) ? own : null;
        }
        return raffle.isEnabled("mythic-boss") ? "mythic-boss" : null;
    }

    /** Prize of an event boss raffle: Hero+ may become one of the configured artifacts. */
    BossRaffle.Prize buildEventBossPrize(LivingEntity boss, Rarity rarity, String key) {
        org.bukkit.configuration.ConfigurationSection cfg = plugin.getConfig().getConfigurationSection("boss-raffle." + key);
        if (cfg != null && rarity.ordinal() >= Rarity.HERO.ordinal()
                && plugin.getConfig().getBoolean("artifact-drops.enabled", true)
                && random.nextDouble() < cfg.getDouble("artifact-chance", 0.0)) {
            List<Artifact> pool = new java.util.ArrayList<>();
            for (String name : cfg.getStringList("artifacts")) {
                Artifact a = Artifact.fromName(name);
                if (a != null) pool.add(a);
            }
            if (!pool.isEmpty()) {
                Artifact artifact = pool.get(random.nextInt(pool.size()));
                ItemStack item = new ItemStack(artifact.getMaterial());
                rarityService.applyArtifact(item, artifact);
                return new BossRaffle.Prize(item, Rarity.LEGENDARY, artifact);
            }
        }
        ItemStack item = rollDropItem(boss, 3, rarity);
        return new BossRaffle.Prize(item, rarity, null);
    }

    // ── Mini-boss handling ───────────────────────────────────────────────

    boolean isMiniBoss(LivingEntity entity) {
        if (!plugin.getConfig().getBoolean("mini-boss-drops.enabled", false)) return false;
        String key = miniBossConfigKey(entity);
        return key != null && plugin.getConfig().isConfigurationSection("mini-boss-drops." + key);
    }

    private void handleMiniBossDrop(EntityDeathEvent event, LivingEntity entity) {
        if (isLootBlocked(entity.getType(), entity.getEntitySpawnReason())) return;
        if (!(entity.getKiller() instanceof Player killer)) return;
        if (!killer.hasPermission("rpgloot.drops")) return;
        if (!plugin.isDropsAllowed(entity.getLocation())) return;

        String key = miniBossConfigKey(entity);
        if (key == null) return;

        if (prepEvents != null) {
            prepEvents.handleSupplyDrop(killer, entity, true, event.getDrops());
        }

        double chance = plugin.getConfig().getDouble("mini-boss-drops." + key + ".chance", 0.35);
        if (chance <= 0.0 || random.nextDouble() > chance) return;

        Rarity minRarity = parseConfigRarity("mini-boss-drops." + key + ".min-rarity", Rarity.RARE);
        Rarity maxRarity = parseConfigRarity("mini-boss-drops." + key + ".max-rarity", Rarity.HERO);
        if (minRarity.compareTo(maxRarity) > 0) {
            maxRarity = minRarity;
        }
        Rarity rarity = roller.rollWithRange(minRarity, maxRarity);

        int tier = Math.max(2, getMobTier(entity));
        ItemStack item = rollDropItem(entity, tier, rarity);
        event.getDrops().add(item);
        announcer.announce(killer, item, rarity);
        if (rarity == Rarity.LEGENDARY) playerStats.incrementLegendariesFound(killer);
    }

    private String miniBossConfigKey(LivingEntity entity) {
        if (entity instanceof Ravager)     return "ravager";
        if (entity instanceof Evoker)      return "evoker";
        if (entity instanceof PiglinBrute) return "piglin-brute";
        if (entity instanceof Breeze)      return "breeze";
        if (entity instanceof Shulker)     return "shulker";
        return null;
    }

    private Rarity parseConfigRarity(String path, Rarity fallback) {
        String raw = plugin.getConfig().getString(path);
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return Rarity.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("Invalid rarity '" + raw + "' at " + path + " — defaulting to " + fallback);
            return fallback;
        }
    }

    // ── Boss handling ─────────────────────────────────────────────────────

    boolean isBoss(LivingEntity entity) {
        return entity instanceof ElderGuardian
                || entity instanceof Wither
                || entity instanceof Warden
                || entity instanceof EnderDragon;
    }

    private void handleBossDrop(EntityDeathEvent event, LivingEntity entity) {
        if (!plugin.getConfig().getBoolean("boss-drops.enabled", true)) return;
        if (!plugin.isDropsAllowed(entity.getLocation())) return;

        String key = bossConfigKey(entity);
        if (key == null) return;

        // Raffle mode: the weapon goes to one random participant instead of the ground,
        // whoever (or whatever) landed the last hit. Rarity comes from the raffle/event config.
        if (raffle != null && raffle.isEnabled(key)) {
            raffle.run(entity, key, rarity -> buildBossPrize(entity, rarity));
            return;
        }

        // Only drop for the killing player if they have permission
        if (entity.getKiller() instanceof Player killer && !killer.hasPermission("rpgloot.boss.drops")) return;

        double chance = plugin.getConfig().getDouble("boss-drops." + key + ".chance", 1.0);
        if (random.nextDouble() > chance) return;

        Rarity minRarity = parseRarity(key, "min-rarity", Rarity.RARE);
        Rarity maxRarity = parseRarity(key, "max-rarity", Rarity.LEGENDARY);
        Rarity rarity = roller.rollWithRange(minRarity, maxRarity);

        BossRaffle.Prize prize = buildBossPrize(entity, rarity);
        event.getDrops().add(prize.item());

        if (entity.getKiller() instanceof Player killer) {
            announcer.announce(killer, prize.item(), prize.rarity());
            if (prize.rarity() == Rarity.LEGENDARY) playerStats.incrementLegendariesFound(killer);
            if (prize.artifact() != null) playerStats.recordArtifactFound(killer, prize.artifact());
        }
    }

    /** Builds a boss weapon of the given rarity (Hero+ may become the boss's Artifact). */
    BossRaffle.Prize buildBossPrize(LivingEntity entity, Rarity rarity) {
        // Artifacts are gated on the boss's own top roll (Hero+), not strictly Legendary — some
        // bosses (e.g. Elder Guardian) intentionally cap below Legendary in their normal pool,
        // but their unique Artifact is still a rare, deliberate exception to that ceiling.
        Artifact artifact = rarity.ordinal() >= Rarity.HERO.ordinal() ? rollArtifactFor(entity) : null;
        if (artifact != null) {
            ItemStack item = new ItemStack(artifact.getMaterial());
            rarityService.applyArtifact(item, artifact);
            return new BossRaffle.Prize(item, Rarity.LEGENDARY, artifact); // artifacts are always Legendary-tier internally
        }
        // Bosses are the only source of Netherite — use full pool including netherite
        List<org.bukkit.Material> pool = getBossWeaponPool(entity);
        org.bukkit.Material mat = pool.get(random.nextInt(pool.size()));
        ItemStack item = new ItemStack(mat);
        rarityService.applyRarity(item, rarity);
        return new BossRaffle.Prize(item, rarity, null);
    }

    BossRaffle.Prize buildEventGear(Rarity rarity) {
        List<org.bukkit.Material> pool = random.nextBoolean() ? ItemPools.ARMOR : ItemPools.WEAPONS;
        ItemStack item = new ItemStack(pool.get(random.nextInt(pool.size())));
        rarityService.applyRarity(item, rarity);
        return new BossRaffle.Prize(item, rarity, null);
    }

    private List<org.bukkit.Material> getBossWeaponPool(LivingEntity entity) {
        // Elder Guardian is mid-game — cap at diamond
        if (entity instanceof ElderGuardian) return ItemPools.WEAPONS_T3;
        // Warden, Wither, Ender Dragon → full pool including Netherite
        return ItemPools.WEAPONS;
    }

    /** Rolls whether this boss's Legendary drop is replaced by its associated Artifact. */
    private Artifact rollArtifactFor(LivingEntity entity) {
        if (!plugin.getConfig().getBoolean("artifact-drops.enabled", true)) return null;
        for (Artifact artifact : Artifact.values()) {
            if (artifact.getBossType() == entity.getType() && random.nextDouble() < artifact.getDropChance()) {
                return artifact;
            }
        }
        return null;
    }

    private String bossConfigKey(LivingEntity entity) {
        if (entity instanceof Warden)        return "warden";
        if (entity instanceof Wither)        return "wither";
        if (entity instanceof ElderGuardian) return "elder-guardian";
        if (entity instanceof EnderDragon)   return "ender-dragon";
        return null;
    }

    private Rarity parseRarity(String bossKey, String field, Rarity fallback) {
        String raw = plugin.getConfig().getString("boss-drops." + bossKey + "." + field);
        if (raw == null) return fallback;
        try {
            return Rarity.valueOf(raw.toUpperCase());
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("Invalid rarity '" + raw + "' in boss-drops." + bossKey + "." + field);
            return fallback;
        }
    }
}
