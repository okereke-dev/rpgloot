package com.okereke.rpgloot;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

final class CustomItemProviderRegistry {

    private final Map<String, CustomItemProvider> providers = new LinkedHashMap<>();

    void register(CustomItemProvider provider) {
        Objects.requireNonNull(provider, "provider");
        String id = Objects.requireNonNull(provider.id(), "provider ID").toLowerCase(Locale.ROOT);
        if (id.isBlank()) throw new IllegalArgumentException("Provider ID must not be blank");
        providers.put(id, provider);
    }

    void remove(String id) {
        providers.remove(id.toLowerCase(Locale.ROOT));
    }

    CustomItemProvider get(String id) {
        return providers.get(id.toLowerCase(Locale.ROOT));
    }

    Collection<CustomItemProvider> all() {
        return List.copyOf(providers.values());
    }
}
