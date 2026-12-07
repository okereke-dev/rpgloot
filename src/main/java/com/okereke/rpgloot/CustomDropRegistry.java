package com.okereke.rpgloot;

import org.bukkit.entity.EntityType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

final class CustomDropRegistry {

    private final List<CustomDropDefinition> definitions;
    private final Map<EntityType, List<CustomDropDefinition>> byEntity;

    CustomDropRegistry(List<CustomDropDefinition> definitions) {
        this.definitions = List.copyOf(definitions);
        Map<EntityType, List<CustomDropDefinition>> indexed = new EnumMap<>(EntityType.class);
        for (CustomDropDefinition definition : definitions) {
            if (!definition.enabled()) continue;
            for (EntityType entityType : definition.entityTypes()) {
                indexed.computeIfAbsent(entityType, ignored -> new ArrayList<>()).add(definition);
            }
        }
        indexed.replaceAll((ignored, values) -> List.copyOf(values));
        this.byEntity = Collections.unmodifiableMap(indexed);
    }

    List<CustomDropDefinition> definitions() {
        return definitions;
    }

    List<CustomDropDefinition> forEntity(EntityType type) {
        return byEntity.getOrDefault(type, List.of());
    }
}
