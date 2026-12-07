package com.okereke.rpgloot;

import org.junit.Test;

import static org.junit.Assert.*;

public class CustomDropConfigLoaderTest {

    @Test
    public void validatesChanceAndQuantityBounds() {
        assertTrue(CustomDropConfigLoader.validChance(0));
        assertTrue(CustomDropConfigLoader.validChance(100));
        assertFalse(CustomDropConfigLoader.validChance(Double.NaN));
        assertFalse(CustomDropConfigLoader.validChance(-0.01));
        assertFalse(CustomDropConfigLoader.validChance(100.01));

        assertTrue(CustomDropConfigLoader.validQuantityRange(1, 1));
        assertTrue(CustomDropConfigLoader.validQuantityRange(1, 64));
        assertFalse(CustomDropConfigLoader.validQuantityRange(0, 1));
        assertFalse(CustomDropConfigLoader.validQuantityRange(3, 2));
        assertFalse(CustomDropConfigLoader.validQuantityRange(1, 65));
    }

    @Test
    public void rejectsAutomatedSpawnOrigins() {
        assertTrue(CustomDropConfigLoader.isFarmingSpawnReason("SPAWNER"));
        assertTrue(CustomDropConfigLoader.isFarmingSpawnReason("SPAWNER_EGG"));
        assertTrue(CustomDropConfigLoader.isFarmingSpawnReason("TRIAL_SPAWNER"));
        assertTrue(CustomDropConfigLoader.isFarmingSpawnReason("COMMAND"));
        assertFalse(CustomDropConfigLoader.isFarmingSpawnReason("NATURAL"));
        assertFalse(CustomDropConfigLoader.isFarmingSpawnReason("BUILD_WITHER"));
    }
}
