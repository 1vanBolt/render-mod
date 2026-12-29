package dev.rendercore.engine;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/** Best-effort reflective discovery to avoid hard dependencies on optional renderer mods. */
public final class ExternalModDiscovery {
    private ExternalModDiscovery() {}

    /** Result distinguishes a genuinely empty mod set from an unavailable ModList API. */
    public record DetectionResult(Set<String> loadedModIds, boolean available) {
        public DetectionResult {
            loadedModIds = loadedModIds == null ? Set.of() : Set.copyOf(loadedModIds);
        }
    }

    public static Set<String> detect(Collection<String> candidateModIds) {
        return detectWithStatus(candidateModIds).loadedModIds();
    }

    public static DetectionResult detectWithStatus(Collection<String> candidateModIds) {
        if (candidateModIds == null || candidateModIds.isEmpty()) {
            return new DetectionResult(Set.of(), true);
        }
        try {
            Class<?> modListType = Class.forName("net.neoforged.fml.ModList");
            Object modList = modListType.getMethod("get").invoke(null);
            Method isLoaded = modListType.getMethod("isLoaded", String.class);
            Set<String> loaded = new LinkedHashSet<>();
            for (String id : candidateModIds) {
                if (id == null || id.isBlank()) continue;
                Object result = isLoaded.invoke(modList, id);
                if (Boolean.TRUE.equals(result)) loaded.add(id.toLowerCase(java.util.Locale.ROOT));
            }
            return new DetectionResult(loaded, true);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            // Callers that need a trustworthy negative result can distinguish this from "not loaded".
            return new DetectionResult(Set.of(), false);
        }
    }
}
