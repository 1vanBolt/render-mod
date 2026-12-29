package dev.rendercore.engine;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/** Best-effort reflective discovery to avoid hard dependencies on optional renderer mods. */
public final class ExternalModDiscovery {
    private ExternalModDiscovery() {}

    public static Set<String> detect(Collection<String> candidateModIds) {
        if (candidateModIds == null || candidateModIds.isEmpty()) return Set.of();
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
            return Set.copyOf(loaded);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            // Optional integrations must never prevent Minecraft from starting.
            return Set.of();
        }
    }
}
