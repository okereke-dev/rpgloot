package com.okereke.rpgloot;

import org.bukkit.configuration.ConfigurationSection;

import java.util.Locale;

/**
 * Loot rule for a custom mob tier ({@code mythic-tiers.<tier>} in config.yml).
 *
 * <p>Defaults follow the MythicMobs plan: tier 1 like a strong vanilla mob, tier 2 from Uncommon,
 * tier 3 (mini-boss) from Rare and always drops, tier 4 (event boss) Hero or Legendary, two items.
 */
public record TierDropRule(double chance, Rarity min, Rarity max, int gearTier, int items) {

    static TierDropRule defaults(int tier) {
        return switch (MobTiers.clampTier(tier)) {
            case 1 -> new TierDropRule(0.15, Rarity.COMMON, Rarity.RARE, 1, 1);
            case 2 -> new TierDropRule(0.30, Rarity.UNCOMMON, Rarity.HERO, 2, 1);
            case 3 -> new TierDropRule(1.00, Rarity.RARE, Rarity.HERO, 3, 1);
            default -> new TierDropRule(1.00, Rarity.HERO, Rarity.LEGENDARY, 3, 2);
        };
    }

    /** Reads {@code mythic-tiers.<tier>}; anything missing or invalid keeps the default. */
    static TierDropRule from(ConfigurationSection tiers, int tier) {
        TierDropRule d = defaults(tier);
        ConfigurationSection s = tiers == null ? null : tiers.getConfigurationSection(String.valueOf(MobTiers.clampTier(tier)));
        if (s == null) return d;
        Rarity min = rarity(s.getString("min-rarity"), d.min());
        Rarity max = rarity(s.getString("max-rarity"), d.max());
        if (min.compareTo(max) > 0) max = min;
        double chance = Math.max(0.0, Math.min(1.0, s.getDouble("chance", d.chance())));
        int gear = Math.max(1, Math.min(3, s.getInt("gear-tier", d.gearTier())));
        int items = Math.max(1, Math.min(5, s.getInt("items", d.items())));
        return new TierDropRule(chance, min, max, gear, items);
    }

    private static Rarity rarity(String raw, Rarity fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return Rarity.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
