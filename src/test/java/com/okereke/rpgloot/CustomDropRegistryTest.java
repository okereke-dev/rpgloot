package com.okereke.rpgloot;

import org.bukkit.entity.EntityType;
import org.junit.Test;

import java.util.Set;

import static org.junit.Assert.*;

public class CustomDropRegistryTest {

    @Test
    public void indexesEnabledDefinitionsByEligibleEntity() {
        CustomDropDefinition definition = new CustomDropDefinition(
                "scroll", true, "craftengine", "friendlyoaks:blank_scroll", Rarity.COMMON,
                3, 1, 1, Set.of(EntityType.ZOMBIE, EntityType.SKELETON), Set.of(), Set.of(),
                true, true, 0, false);
        CustomDropDefinition secondDefinition = new CustomDropDefinition(
                "second-scroll", true, "craftengine", "friendlyoaks:oak_scroll", Rarity.COMMON,
                1.5, 1, 1, Set.of(EntityType.ZOMBIE), Set.of(), Set.of(),
                true, true, 0, false);
        CustomDropDefinition disabled = new CustomDropDefinition(
                "disabled", false, "craftengine", "friendlyoaks:home_scroll", Rarity.COMMON,
                1, 1, 1, Set.of(EntityType.ZOMBIE), Set.of(), Set.of(),
                true, true, 0, false);
        CustomDropRegistry registry = new CustomDropRegistry(java.util.List.of(definition, secondDefinition, disabled));

        assertEquals(java.util.List.of(definition, secondDefinition), registry.forEntity(EntityType.ZOMBIE));
        assertEquals(java.util.List.of(definition), registry.forEntity(EntityType.SKELETON));
        assertTrue(registry.forEntity(EntityType.SPIDER).isEmpty());
        assertTrue(CustomDropService.roll(definition.chance(), 2.5));
        assertTrue(CustomDropService.roll(secondDefinition.chance(), 1.0));
        assertFalse(CustomDropService.roll(secondDefinition.chance(), 2.0));
    }
}
