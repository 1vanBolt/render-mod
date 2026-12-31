package dev.rendercore;

import dev.rendercore.client.RenderCoreClientEvents;
import dev.rendercore.config.RenderCoreConfig;
import dev.rendercore.engine.ExternalModDiscovery;
import dev.rendercore.engine.RenderCoreIntegration;
import dev.rendercore.engine.RenderCoreRenderHook;
import dev.rendercore.engine.RenderCoreRenderHooks;
import dev.rendercore.engine.RenderCoreProviderCatalog;
import dev.rendercore.engine.ProviderDescriptor;
import dev.rendercore.logging.RenderCoreLog;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Client-only entry point for the unified rendering provider platform. */
@Mod(value = RenderCore.MOD_ID, dist = Dist.CLIENT)
public final class RenderCore {
    public static final String MOD_ID = "rendercore";
    public static final String VERSION = "0.24.0-dev";
    public static final Logger LOGGER = LoggerFactory.getLogger("RenderCore");
    private static volatile RenderCoreProviderCatalog providerCatalog;
    private static final Set<String> registeredIntegrations = ConcurrentHashMap.newKeySet();

    public RenderCore() {
        RenderCoreLog.initialize(VERSION);
        RenderCoreLog.info("Initializing unified rendering core and loading configuration.");
        RenderCoreConfig.get().load();

        RenderCoreProviderCatalog catalog = providers();
        logProviders("Renderer backend", catalog.backends().all());
        logProviders("Upscaler", catalog.upscalers().all());
        logProviders("Frame generation", catalog.frameGenerators().all());
        logProviders("Shadow scheduler", catalog.shadowSchedulers().all());
        logProviders("Sharpening", catalog.sharpeners().all());

        runFlywheelRegistrationProbeIfRequested();

        NeoForge.EVENT_BUS.addListener(RenderCoreClientEvents::onFramePre);
        NeoForge.EVENT_BUS.addListener(RenderCoreClientEvents::onGuiPost);
        NeoForge.EVENT_BUS.addListener(RenderCoreClientEvents::onRenderLevelStage);
        LOGGER.info("RenderCore {} initialized. Dedicated diagnostics: logs/rendercore.log", VERSION);
        RenderCoreLog.info("Unified provider catalog initialized. Native bootstrap state="
                + System.getProperty("rendercore.native.state", "NOT_RUN")
                + " | backend=" + System.getProperty("rendercore.native.backend", "OPENGL")
                + " | detail=" + System.getProperty("rendercore.native.detail", "not available")
                + ". Native backend activation is opt-in and only prepares the LWJGL OpenGL library override; native execution is not yet validated. Existing OpenGL scaling, GUI/HUD and vanilla input paths remain unchanged.");
    }

    private static void runFlywheelRegistrationProbeIfRequested() {
        if (!Boolean.getBoolean("rendercore.flywheel.registrationProbe")) {
            return;
        }
        if (!ExternalModDiscovery.detect(List.of("flywheel")).contains("flywheel")) {
            RenderCoreLog.info("Flywheel registration probe | outcome=SKIPPED_NOT_INSTALLED");
            return;
        }
        try {
            Class<?> probe = Class.forName(
                    "dev.rendercore.engine.flywheel.FlywheelBackendRegistrationProbe",
                    true,
                    RenderCore.class.getClassLoader());
            Object result = probe.getMethod("register").invoke(null);
            RenderCoreLog.info("Flywheel registration probe | outcome=" + result
                    + " | backend=rendercore:registration_probe"
                    + " | supported=false"
                    + " | engineFactory=guarded");
        } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
            // The probe is opt-in and must never prevent the regular OpenGL client from starting.
            RenderCoreLog.error("Flywheel registration probe failed; optional integration remains disabled.", failure);
        }
    }

    public static RenderCoreProviderCatalog providers() {
        RenderCoreProviderCatalog current = providerCatalog;
        if (current != null) return current;
        synchronized (RenderCore.class) {
            if (providerCatalog == null) {
                Set<String> externalMods = ExternalModDiscovery.detect(
                        List.of("apirender", "dx12gl", "ggtu", "neoggtu", "vira"));
                providerCatalog = RenderCoreProviderCatalog.createDefault(externalMods);
            }
            return providerCatalog;
        }
    }

    /**
     * Register an optional add-on before it attempts to activate a provider.
     * Add-ons must use unique IDs and must not bundle ARR-licensed third-party code.
     */
    public static synchronized void registerIntegration(RenderCoreIntegration integration) {
        if (integration == null || integration.integrationId() == null || integration.integrationId().isBlank()) {
            throw new IllegalArgumentException("RenderCore integration ID must not be blank");
        }
        String id = integration.integrationId().trim().toLowerCase(java.util.Locale.ROOT);
        if (!registeredIntegrations.add(id)) {
            throw new IllegalStateException("RenderCore integration '" + id + "' is already registered");
        }
        try {
            integration.registerProviders(providers());
            RenderCoreLog.info("External integration registered | id=" + id);
        } catch (RuntimeException exception) {
            registeredIntegrations.remove(id);
            throw exception;
        }
    }

    /**
     * Register a synchronous render lifecycle hook. The callback runs on Minecraft's
     * render thread and must restore any GL state it changes before returning.
     */
    public static RenderCoreRenderHooks.Registration registerRenderHook(
            String id, RenderCoreRenderHook hook) {
        return RenderCoreRenderHooks.register(id, hook);
    }

    private static void logProviders(String category, List<? extends ProviderDescriptor> providers) {
        for (ProviderDescriptor provider : providers) {
            RenderCoreLog.info(category + " provider | id=" + provider.info().id()
                    + " | status=" + provider.info().status()
                    + (provider.info().reason().isBlank() ? "" : " | reason=" + provider.info().reason()));
        }
    }
}
