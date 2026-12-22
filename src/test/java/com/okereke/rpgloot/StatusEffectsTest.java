package com.okereke.rpgloot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StatusEffectsTest {

    @Test
    void parsesStateNamesAndAliases() {
        assertEquals(StatusEffects.State.BLEEDING, StatusEffects.State.parse("bleeding"));
        assertEquals(StatusEffects.State.POISON, StatusEffects.State.parse("Poisonous"));
        assertEquals(StatusEffects.State.FROST, StatusEffects.State.parse("chilling"));
        assertEquals(StatusEffects.State.SHIELD, StatusEffects.State.parse("guard"));
        assertEquals(StatusEffects.State.SHADOWSTEP, StatusEffects.State.parse("wraith"));
        assertEquals(StatusEffects.State.VOLATILE, StatusEffects.State.parse("volatile"));
        assertNull(StatusEffects.State.parse("summoner"));
    }

    @Test
    void poisonNeverKills() {
        assertEquals(0.0, StatusEffects.nonLethal(1.0, 3.0));
        assertEquals(2.0, StatusEffects.nonLethal(3.0, 5.0));
        assertEquals(1.5, StatusEffects.nonLethal(20.0, 1.5));
    }

    @Test
    void burstDamageIsAQuarterOfMaxHealthWithinBounds() {
        assertEquals(5.0, StatusEffects.burstDamage(20.0));
        assertEquals(2.0, StatusEffects.burstDamage(4.0));
        assertEquals(10.0, StatusEffects.burstDamage(300.0));
    }

    @Test
    void zeroRangesNeverRoll() {
        assertFalse(ItemRarityService.rollable(BonusStat.VOLATILE.getRangeFor(Rarity.UNCOMMON)));
        assertFalse(ItemRarityService.rollable(BonusStat.VOLATILE.getRangeFor(Rarity.RARE)));
        assertTrue(ItemRarityService.rollable(BonusStat.VOLATILE.getRangeFor(Rarity.HERO)));
        assertFalse(ItemRarityService.rollable(BonusStat.SHADOWSTEP.getRangeFor(Rarity.UNCOMMON)));
        assertTrue(ItemRarityService.rollable(BonusStat.SHADOWSTEP.getRangeFor(Rarity.RARE)));
    }

    @Test
    void mobLevelScalesTenPercentPerLevel() {
        assertEquals(1.0, MythicStates.scaled(1.0, 1));
        assertEquals(2.0, MythicStates.scaled(1.0, 11), 1e-9);
        assertEquals(1.0, MythicStates.scaled(1.0, 0));
    }

    @Test
    void meleeWeaponsCarryTheNewStates() {
        assertTrue(WeaponType.SWORD.getBonusPool().contains(BonusStat.POISON_CHANCE));
        assertTrue(WeaponType.AXE.getBonusPool().contains(BonusStat.FROST_CHANCE));
        assertTrue(WeaponType.SPEAR.getBonusPool().contains(BonusStat.VOLATILE));
        assertTrue(WeaponType.CHESTPLATE.getBonusPool().contains(BonusStat.GUARD));
        assertTrue(WeaponType.BOOTS.getBonusPool().contains(BonusStat.SHADOWSTEP));
    }
}
