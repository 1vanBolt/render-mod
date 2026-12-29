package dev.rendercore.engine;

import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;
import net.neoforged.neoforgespi.locating.IModFile;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Best-effort discovery of optional mods and their loader-owned runtime metadata. */
public final class ExternalModDiscovery {
    private ExternalModDiscovery() {}

    public static Set<String> detect(Collection<String> candidateModIds) {
        if (candidateModIds == null || candidateModIds.isEmpty()) return Set.of();
        ModList modList = ModList.get();
        if (modList == null) return Set.of();

        Set<String> loaded = new LinkedHashSet<>();
        for (String id : candidateModIds) {
            if (id == null || id.isBlank()) continue;
            try {
                if (modList.isLoaded(id)) loaded.add(id.toLowerCase(java.util.Locale.ROOT));
            } catch (LinkageError ignored) {
                // Optional integrations must never prevent Minecraft from starting.
            }
        }
        return Set.copyOf(loaded);
    }

    /**
     * Reads loader-owned metadata only. It does not load optional mod classes or touch the GL context.
     * The file name helps distinguish a standalone mod jar from a jar-in-jar provider.
     */
    public static List<RuntimeModInfo> inspect(Collection<String> candidateModIds) {
        if (candidateModIds == null || candidateModIds.isEmpty()) return List.of();
        ModList modList = ModList.get();
        if (modList == null) return List.of();

        List<RuntimeModInfo> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String rawId : candidateModIds) {
            if (rawId == null || rawId.isBlank()) continue;
            String id = rawId.trim().toLowerCase(java.util.Locale.ROOT);
            if (!seen.add(id)) continue;

            try {
                IModFileInfo fileInfo = modList.getModFileById(id);
                if (fileInfo == null) continue;

                String version = "unknown";
                for (IModInfo modInfo : fileInfo.getMods()) {
                    if (id.equalsIgnoreCase(modInfo.getModId())) {
                        version = String.valueOf(modInfo.getVersion());
                        break;
                    }
                }

                IModFile file = fileInfo.getFile();
                String fileName = file == null ? "unknown" : safe(file.getFileName());
                // In the 1.21.1 SPI, the owning file ID is represented by its first declared mod ID.
                String fileId = file == null || file.getModInfos().isEmpty()
                        ? "unknown" : safe(file.getModInfos().get(0).getModId());
                result.add(new RuntimeModInfo(id, version, fileName, fileId));
            } catch (RuntimeException | LinkageError ignored) {
                // A broken optional metadata entry must not prevent client startup.
            }
        }
        return List.copyOf(result);
    }

    private static String safe(String value) {
        if (value == null || value.isBlank()) return "unknown";
        return value.replace('\n', '_').replace('\r', '_').replace('|', '/');
    }

    public record RuntimeModInfo(String modId, String version, String fileName, String fileId) {
        public String toDiagnosticLine() {
            return "External mod runtime | id=" + safe(modId)
                    + " | version=" + safe(version)
                    + " | file=" + safe(fileName)
                    + " | fileId=" + safe(fileId);
        }
    }
}
