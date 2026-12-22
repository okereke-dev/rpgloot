package com.okereke.rpgloot;

import org.bukkit.configuration.ConfigurationSection;

import java.util.Arrays;
import java.util.Locale;
import java.util.random.RandomGenerator;

/**
 * Loot rule for a custom mob tier ({@code mythic-tiers.<tier>} in config.yml).
 *
 * <p>Every tier can drop Common and Uncommon (decided by the owner): a stronger mob drops more
 * often and leans towards the higher rarities through its own {@code rarity-weights}, it does not
 * cut the low ones. Without weights a tier uses the global {@code rarity-weights}.
 */
public record TierDropRule(double chance, Rarity min, Rarity max, int gearTier, int items, int[] weights) {

    /** Defaults, in Rarity order: common, uncommon, rare, hero, legendary. */
    static TierDropRule defaults(int tier) {
        return switch (MobTiers.clampTier(tier)) {
            case 1 -> new TierDropRule(0.15, Rarity.COMMON, Rarity.RARE, 1, 1, null);
            case 2 -> new TierDropRule(0.30, Rarity.COMMON, Rarity.HERO, 2, 1, new int[] {50, 30, 15, 5, 0});
            case 3 -> new TierDropRule(1.00, Rarity.COMMON, Rarity.HERO, 3, 1, new int[] {32, 31, 24, 13, 0});
            default -> new TierDropRule(1.00, Rarity.COMMON, Rarity.LEGENDARY, 3, 2, new int[] {15, 20, 25, 25, 15});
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
        int[] weights = d.weights();
        ConfigurationSection w = s.getConfigurationSection("rarity-weights");
        if (w != null) {
            weights = new int[Rarity.values().length];
            for (Rarity r : Rarity.values()) {
                weights[r.ordinal()] = Math.max(0, w.getInt(r.name().toLowerCase(Locale.ROOT), 0));
            }
        }
        return new TierDropRule(chance, min, max, gear, items, weights);
    }

    boolean hasWeights() {
        return weights != null && Arrays.stream(weights).sum() > 0;
    }

    /** Weighted pick between min and max with this tier's weights; min if they add up to 0 there. */
    Rarity roll(RandomGenerator random) {
        int total = 0;
        for (Rarity r : Rarity.values()) if (inRange(r)) total += weight(r);
        if (total <= 0) return min;
        int roll = random.nextInt(total);
        for (Rarity r : Rarity.values()) {
            if (!inRange(r)) continue;
            roll -= weight(r);
            if (roll < 0) return r;
        }
        return min;
    }

    /** Share of drops at this rarity, 0–1 (for docs and tests). */
    double share(Rarity rarity) {
        int total = 0;
        for (Rarity r : Rarity.values()) if (inRange(r)) total += weight(r);
        return total <= 0 || !inRange(rarity) ? 0 : (double) weight(rarity) / total;
    }

    private boolean inRange(Rarity r) {
        return r.compareTo(min) >= 0 && r.compareTo(max) <= 0;
    }

    private int weight(Rarity r) {
        return weights == null || r.ordinal() >= weights.length ? 0 : weights[r.ordinal()];
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof TierDropRule t && t.chance == chance && t.min == min && t.max == max
                && t.gearTier == gearTier && t.items == items && Arrays.equals(t.weights, weights);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(weights) * 31 + java.util.Objects.hash(chance, min, max, gearTier, items);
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
