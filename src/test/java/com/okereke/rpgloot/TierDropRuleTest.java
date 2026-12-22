package com.okereke.rpgloot;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TierDropRuleTest {

    @Test
    void everyTierCanDropCommonAndUncommon() {
        for (int tier = 1; tier <= 4; tier++) {
            TierDropRule rule = TierDropRule.defaults(tier);
            assertEquals(Rarity.COMMON, rule.min());
            org.junit.jupiter.api.Assertions.assertTrue(tier == 1 || rule.share(Rarity.COMMON) > 0);
            org.junit.jupiter.api.Assertions.assertTrue(tier == 1 || rule.share(Rarity.UNCOMMON) > 0);
        }
        assertEquals(1.0, TierDropRule.defaults(3).chance());
        assertEquals(Rarity.LEGENDARY, TierDropRule.defaults(4).max());
        assertEquals(2, TierDropRule.defaults(4).items());
        assertEquals(0.05, TierDropRule.defaults(2).share(Rarity.HERO), 1e-9);
        assertEquals(0.15, TierDropRule.defaults(4).share(Rarity.LEGENDARY), 1e-9);
    }

    @Test
    void rollsStayInRangeAndFollowWeights() {
        TierDropRule rule = TierDropRule.defaults(2);
        java.util.Random random = new java.util.Random(7);
        int hero = 0;
        for (int i = 0; i < 20000; i++) {
            Rarity r = rule.roll(random);
            org.junit.jupiter.api.Assertions.assertNotEquals(Rarity.LEGENDARY, r);
            if (r == Rarity.HERO) hero++;
        }
        assertEquals(0.05, hero / 20000.0, 0.01);
    }

    @Test
    void configWeightsReplaceTheDefaults() throws Exception {
        YamlConfiguration c = new YamlConfiguration();
        c.loadFromString("mythic-tiers:\n  '3':\n    rarity-weights: {common: 0, uncommon: 0, rare: 1, hero: 1}\n");
        TierDropRule rule = TierDropRule.from(c.getConfigurationSection("mythic-tiers"), 3);
        assertEquals(0.0, rule.share(Rarity.COMMON));
        assertEquals(0.5, rule.share(Rarity.HERO), 1e-9);
    }

    @Test
    void tiersOutsideTheRangeClamp() {
        assertEquals(TierDropRule.defaults(1), TierDropRule.defaults(0));
        assertEquals(TierDropRule.defaults(4), TierDropRule.defaults(9));
    }

    @Test
    void configOverridesAndRepairs() throws Exception {
        YamlConfiguration c = new YamlConfiguration();
        c.loadFromString("""
                mythic-tiers:
                  '2':
                    chance: 3
                    min-rarity: hero
                    max-rarity: rare
                    gear-tier: 9
                  '3':
                    min-rarity: nonsense
                """);
        TierDropRule two = TierDropRule.from(c.getConfigurationSection("mythic-tiers"), 2);
        assertEquals(1.0, two.chance());
        assertEquals(Rarity.HERO, two.min());
        assertEquals(Rarity.HERO, two.max());
        assertEquals(3, two.gearTier());
        assertEquals(Rarity.COMMON, TierDropRule.from(c.getConfigurationSection("mythic-tiers"), 3).min());
        assertEquals(TierDropRule.defaults(1), TierDropRule.from(null, 1));
        assertEquals(TierDropRule.defaults(4), TierDropRule.defaults(9));
    }

    @Test
    void directorLevelGrowsWithGearAndCompany() {
        assertEquals(3, EncounterDirector.levelFrom(0, 0, 30));
        assertEquals(8, EncounterDirector.levelFrom(10, 0, 30));
        assertEquals(12, EncounterDirector.levelFrom(10, 2, 30));
        assertEquals(30, EncounterDirector.levelFrom(100, 9, 30));
    }
}
