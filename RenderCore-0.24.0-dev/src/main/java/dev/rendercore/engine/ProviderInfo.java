package dev.rendercore.engine;

import java.util.Objects;

public record ProviderInfo(String id, String displayName, ProviderStatus status, String reason) {
    public ProviderInfo {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(displayName, "displayName");
        Objects.requireNonNull(status, "status");
        reason = reason == null ? "" : reason;
    }

    public boolean isAvailable() {
        return status == ProviderStatus.AVAILABLE;
    }
}
