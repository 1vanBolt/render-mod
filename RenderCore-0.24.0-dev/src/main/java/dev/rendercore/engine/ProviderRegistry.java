package dev.rendercore.engine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Thread-safe registry for independent renderer providers. Registration is explicit;
 * the registry never silently replaces a provider with the same id.
 */
public final class ProviderRegistry<P extends ProviderDescriptor> {
    private final Map<String, P> providers = new LinkedHashMap<>();

    public synchronized void register(P provider) {
        if (provider == null || provider.info() == null) {
            throw new IllegalArgumentException("Provider and provider metadata must not be null");
        }
        String id = provider.info().id();
        if (id.isBlank()) {
            throw new IllegalArgumentException("Provider id must not be blank");
        }
        P previous = providers.putIfAbsent(id, provider);
        if (previous != null) {
            throw new IllegalStateException("A provider with id '" + id + "' is already registered");
        }
    }

    public synchronized Optional<P> find(String id) {
        return Optional.ofNullable(providers.get(id));
    }

    public synchronized List<P> all() {
        return List.copyOf(new ArrayList<>(providers.values()));
    }

    public synchronized List<P> available() {
        return providers.values().stream()
                .filter(provider -> provider.info().isAvailable())
                .toList();
    }

    public synchronized boolean contains(String id) {
        return providers.containsKey(id);
    }

    public synchronized int size() {
        return providers.size();
    }
}
