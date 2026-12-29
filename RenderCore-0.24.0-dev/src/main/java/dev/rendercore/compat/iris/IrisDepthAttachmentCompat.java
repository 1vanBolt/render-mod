package dev.rendercore.compat.iris;

import dev.rendercore.logging.RenderCoreLog;
import net.neoforged.fml.ModList;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Fail-closed compatibility bridge for Iris' cached main-depth attachment.
 *
 * Iris 1.21.1 caches the depth texture ID and a per-RenderTarget version. A
 * RenderCore target swap can change the texture ID without changing that version.
 * The optional Iris mixin calls onRenderTargetsResize before Iris performs its
 * own resize/re-attachment logic.
 */
public final class IrisDepthAttachmentCompat {
    private static final String IRIS_API = "net.irisshaders.iris.api.v0.IrisApi";
    private static volatile Class<?> resolvedTargetClass;
    private static volatile Field currentDepthTextureField;
    private static volatile Field cachedDepthBufferVersionField;
    private static volatile boolean ready;
    private static volatile boolean unavailable;
    private static volatile boolean warnedUnavailable;

    private IrisDepthAttachmentCompat() {
    }

    /**
     * Returns true only when an active Iris shader pack requires the adapter but
     * the adapter has not verified that its target hook is operational.
     */
    public static boolean shouldSkipWorldScaling() {
        if (!ModList.get().isLoaded("iris")) {
            return false;
        }

        return shouldSkipForState(isShaderPackInUse(), ready, unavailable);
    }

    static boolean shouldSkipForState(Boolean shaderPackInUse,
                                      boolean adapterReady,
                                      boolean adapterUnavailable) {
        if (shaderPackInUse == null) {
            return true;
        }
        if (!shaderPackInUse) {
            return false;
        }
        return adapterUnavailable || !adapterReady;
    }

    /**
     * Called at the HEAD of Iris RenderTargets.resizeIfNeeded().
     * No Iris classes appear in this method's signature so RenderCore has no
     * compile-time dependency on Iris.
     */
    public static void onRenderTargetsResize(Object renderTargets,
                                             int newDepthBufferVersion,
                                             int newDepthTextureId) {
        if (unavailable) {
            return;
        }

        try {
            resolveFields(renderTargets.getClass());
            int cachedTextureId = currentDepthTextureField.getInt(renderTargets);
            int cachedVersion = cachedDepthBufferVersionField.getInt(renderTargets);

            if (requiresVersionBump(cachedTextureId, newDepthTextureId,
                    cachedVersion, newDepthBufferVersion)) {
                // Force Iris' existing version-mismatch path. That path updates
                // currentDepthTexture, stores the real version, and reattaches
                // every Iris-owned framebuffer that uses the main depth texture.
                cachedDepthBufferVersionField.setInt(renderTargets, newDepthBufferVersion ^ 1);
                RenderCoreLog.info("Iris depth texture identity changed without a version bump; forcing Iris-owned framebuffer reattachment"
                        + " | previousTexture=" + cachedTextureId
                        + " | currentTexture=" + newDepthTextureId
                        + " | version=" + newDepthBufferVersion);
            }

            ready = true;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            unavailable = true;
            ready = false;
            if (!warnedUnavailable) {
                warnedUnavailable = true;
                RenderCoreLog.warn("Iris depth attachment compatibility could not verify the 1.21.1 target layout; RenderCore world scaling will remain disabled while Iris shader packs are active. Reason: "
                        + failure);
            }
        }
    }

    static boolean requiresVersionBump(int cachedTextureId, int newTextureId,
                                       int cachedVersion, int newVersion) {
        return cachedTextureId != newTextureId && cachedVersion == newVersion;
    }

    private static synchronized void resolveFields(Class<?> targetClass) throws ReflectiveOperationException {
        if (resolvedTargetClass == targetClass) {
            return;
        }

        Field textureField = targetClass.getDeclaredField("currentDepthTexture");
        Field versionField = targetClass.getDeclaredField("cachedDepthBufferVersion");
        if (!textureField.trySetAccessible() || !versionField.trySetAccessible()) {
            throw new IllegalAccessException("Iris RenderTargets fields are not reflectively accessible");
        }

        currentDepthTextureField = textureField;
        cachedDepthBufferVersionField = versionField;
        resolvedTargetClass = targetClass;
    }

    private static Boolean isShaderPackInUse() {
        try {
            ClassLoader loader = IrisDepthAttachmentCompat.class.getClassLoader();
            Class<?> apiClass = Class.forName(IRIS_API, false, loader);
            Method getInstance = apiClass.getMethod("getInstance");
            Object api = getInstance.invoke(null);
            Object result = apiClass.getMethod("isShaderPackInUse").invoke(api);
            return result instanceof Boolean value ? value : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            // Unknown is not treated as "no shader pack": preserve native rendering.
            return null;
        }
    }
}
