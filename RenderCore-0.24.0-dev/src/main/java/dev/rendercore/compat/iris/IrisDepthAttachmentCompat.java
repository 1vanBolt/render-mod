package dev.rendercore.compat.iris;

import dev.rendercore.logging.RenderCoreLog;
import net.neoforged.fml.ModList;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Fail-closed compatibility bridge for Iris' cached main-depth attachment.
 *
 * Iris keys its reattachment path on a per-RenderTarget version, but RenderCore
 * can replace the active target with a different target carrying the same version.
 * The optional Iris mixins repair that identity mismatch and notify Iris' DH
 * bridge when its framebuffer attachments must be restored.
 */
public final class IrisDepthAttachmentCompat {
    private static final String IRIS_API = "net.irisshaders.iris.api.v0.IrisApi";
    private static volatile Class<?> resolvedTargetClass;
    private static volatile Field currentDepthTextureField;
    private static volatile Field cachedDepthBufferVersionField;
    private static volatile boolean ready;
    private static volatile boolean unavailable;
    private static volatile boolean warnedUnavailable;
    private static volatile boolean dhHookReady;
    private static volatile boolean dhReattachPending;
    private static volatile boolean dhReconnectStarted;
    private static volatile Object irisApiInstance;
    private static volatile Method irisShaderPackInUseMethod;
    private static volatile boolean irisApiResolutionFailed;

    private IrisDepthAttachmentCompat() {
    }

    /** Returns true when active shader rendering cannot be proven safe. */
    public static boolean shouldSkipWorldScaling() {
        if (!ModList.get().isLoaded("iris")) {
            return false;
        }

        boolean dhLoaded = ModList.get().isLoaded("distanthorizons");
        return shouldSkipForState(isShaderPackInUse(), ready, unavailable,
                dhLoaded, dhHookReady, dhReattachPending);
    }

    static boolean shouldSkipForState(Boolean shaderPackInUse,
                                      boolean adapterReady,
                                      boolean adapterUnavailable,
                                      boolean dhLoaded,
                                      boolean dhHookVerified,
                                      boolean dhReattachPending) {
        if (shaderPackInUse == null) {
            return true;
        }
        if (!shaderPackInUse) {
            return false;
        }
        if (adapterUnavailable || !adapterReady) {
            return true;
        }
        return dhLoaded && (!dhHookVerified || dhReattachPending);
    }

    /**
     * Called at the HEAD of Iris RenderTargets.resizeIfNeeded().
     * No Iris classes appear in this method's signature.
     */
    public static void onRenderTargetsResize(Object renderTargets,
                                             int newDepthBufferVersion,
                                             int newDepthTextureId) {
        if (unavailable) {
            return;
        }

        // A previous successful call must not authorize scaling while this
        // invocation is mutating Iris-owned framebuffer attachments. If Iris
        // throws before RETURN, ready remains false and rendering stays native.
        ready = false;
        try {
            resolveFields(renderTargets.getClass());
            int cachedTextureId = currentDepthTextureField.getInt(renderTargets);
            int cachedVersion = cachedDepthBufferVersionField.getInt(renderTargets);

            boolean textureChanged = cachedTextureId != newDepthTextureId;
            boolean versionChanged = cachedVersion != newDepthBufferVersion;

            // Iris reattaches every owned framebuffer when its cached version
            // changes. That loop also catches DH-owned framebuffers; DH's own
            // reconnect method otherwise skips restoring its depth attachment
            // when the DH texture ID itself has not changed.
            if ((textureChanged || versionChanged)
                    && ModList.get().isLoaded("distanthorizons")) {
                dhReattachPending = true;
            }

            if (requiresVersionBump(cachedTextureId, newDepthTextureId,
                    cachedVersion, newDepthBufferVersion)) {
                // Force Iris' normal reattachment path for a target identity swap
                // whose per-target version happens to equal the cached version.
                cachedDepthBufferVersionField.setInt(renderTargets, newDepthBufferVersion ^ 1);
                RenderCoreLog.info("Iris depth texture identity changed without a version bump; forcing Iris-owned framebuffer reattachment"
                        + " | previousTexture=" + cachedTextureId
                        + " | currentTexture=" + newDepthTextureId
                        + " | version=" + newDepthBufferVersion);
            }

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

    /**
     * Called only at the normal RETURN of Iris RenderTargets.resizeIfNeeded().
     * A HEAD hook alone is not proof that Iris completed its reattachment work.
     */
    public static void afterRenderTargetsResize() {
        if (shouldConfirmReadyAfterResize(unavailable)) {
            ready = true;
        }
    }

    static boolean shouldConfirmReadyAfterResize(boolean adapterUnavailable) {
        return !adapterUnavailable;
    }

    /**
     * Called immediately before Iris DHCompatInternal reconnects its depth
     * texture. Returns true once after an Iris reattachment so the mixin can
     * invalidate DH's stored texture ID and make its existing reconnect path run.
     */
    public static boolean beforeDhReconnect() {
        dhHookReady = true;
        dhReconnectStarted = dhReattachPending;
        return dhReconnectStarted;
    }

    /**
     * Called only at the RETURN of Iris' reconnect method. Keeping the pending
     * flag set until the method returns prevents a failed/aborted DH restore
     * from accidentally re-enabling scaled rendering.
     */
    public static void afterDhReconnect() {
        if (shouldClearDhReattachPending(dhReconnectStarted, true)) {
            dhReattachPending = false;
            dhReconnectStarted = false;
            RenderCoreLog.debug("Restored Distant Horizons depth attachments after Iris target reattachment", true);
        }
    }

    static boolean shouldClearDhReattachPending(boolean reconnectStarted,
                                                boolean methodReturnedNormally) {
        return reconnectStarted && methodReturnedNormally;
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
        Method method = irisShaderPackInUseMethod;
        Object api = irisApiInstance;
        if (method == null || api == null) {
            synchronized (IrisDepthAttachmentCompat.class) {
                method = irisShaderPackInUseMethod;
                api = irisApiInstance;
                if (method == null || api == null) {
                    if (irisApiResolutionFailed) {
                        return null;
                    }
                    try {
                        ClassLoader loader = IrisDepthAttachmentCompat.class.getClassLoader();
                        Class<?> apiClass = Class.forName(IRIS_API, false, loader);
                        api = apiClass.getMethod("getInstance").invoke(null);
                        method = apiClass.getMethod("isShaderPackInUse");
                        if (api == null) {
                            throw new IllegalStateException("IrisApi.getInstance() returned null");
                        }
                        irisApiInstance = api;
                        irisShaderPackInUseMethod = method;
                    } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                        // Unknown is not treated as "no shader pack": preserve native rendering.
                        irisApiResolutionFailed = true;
                        return null;
                    }
                }
            }
        }

        try {
            Object result = method.invoke(api);
            return result instanceof Boolean value ? value : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            // Unknown is not treated as "no shader pack": preserve native rendering.
            return null;
        }
    }
}