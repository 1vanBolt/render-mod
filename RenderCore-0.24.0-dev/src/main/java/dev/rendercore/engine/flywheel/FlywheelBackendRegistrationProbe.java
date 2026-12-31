package dev.rendercore.engine.flywheel;

import dev.engine_room.flywheel.api.backend.Backend;
import dev.engine_room.flywheel.lib.backend.SimpleBackend;
import net.minecraft.resources.ResourceLocation;

/**
 * Opt-in registration-only probe for the Flywheel 1.0.7-48 ABI.
 *
 * <p>This backend is deliberately never supported. Its factory is a hard guard:
 * if Flywheel ever tries to instantiate it, the integration assumptions are wrong
 * and the failure must be visible instead of silently dropping Create visuals.
 */
public final class FlywheelBackendRegistrationProbe {
    private static final ResourceLocation BACKEND_ID =
            ResourceLocation.fromNamespaceAndPath("rendercore", "registration_probe");
    private static final int PROVISIONAL_PRIORITY = 499;
    private static volatile Backend registeredBackend;

    private FlywheelBackendRegistrationProbe() {
    }

    /**
     * @return REGISTERED, ALREADY_REGISTERED, ID_CONFLICT, or REGISTRY_FROZEN
     */
    public static String register() {
        if (Backend.REGISTRY.isFrozen()) {
            return "REGISTRY_FROZEN";
        }

        Backend existing = Backend.REGISTRY.get(BACKEND_ID);
        if (existing != null) {
            return existing == registeredBackend ? "ALREADY_REGISTERED" : "ID_CONFLICT";
        }

        Backend backend = SimpleBackend.builder()
                .engineFactory(level -> {
                    throw new IllegalStateException(
                            "RenderCore registration probe must never create a Flywheel Engine");
                })
                .priority(PROVISIONAL_PRIORITY)
                .supported(() -> false)
                .register(BACKEND_ID);

        registeredBackend = backend;

        // Verify the observable registry contract without creating an Engine or touching GL.
        if (backend.isSupported()
                || backend.priority() != PROVISIONAL_PRIORITY
                || !BACKEND_ID.equals(Backend.REGISTRY.getId(backend))) {
            throw new IllegalStateException("Flywheel registration probe failed its post-registration invariant");
        }

        return "REGISTERED";
    }
}
