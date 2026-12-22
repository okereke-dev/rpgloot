package com.okereke.rpgloot;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TierDropRuleTest {

    @Test
    void defaultsFollowThePlan() {
        assertEquals(Rarity.UNCOMMON, TierDropRule.defaults(2).min());
        assertEquals(Rarity.RARE, TierDropRule.defaults(3).min());
        assertEquals(1.0, TierDropRule.defaults(3).chance());
        assertEquals(Rarity.HERO, TierDropRule.defaults(4).min());
        assertEquals(Rarity.LEGENDARY, TierDropRule.defaults(4).max());
        assertEquals(2, TierDropRule.defaults(4).items());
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
        assertEquals(Rarity.RARE, TierDropRule.from(c.getConfigurationSection("mythic-tiers"), 3).min());
        assertEquals(TierDropRule.defaults(1), TierDropRule.from(null, 1));
    }

    @Test
    void directorLevelGrowsWithGearAndCompany() {
        assertEquals(3, EncounterDirector.levelFrom(0, 0, 30));
        assertEquals(8, EncounterDirector.levelFrom(10, 0, 30));
        assertEquals(12, EncounterDirector.levelFrom(10, 2, 30));
        assertEquals(30, EncounterDirector.levelFrom(100, 9, 30));
    }
}
