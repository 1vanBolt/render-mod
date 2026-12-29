package dev.rendercore.config;

import dev.rendercore.logging.RenderCoreLog;
import dev.rendercore.nativebackend.NativeRendererBackend;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Properties;

/**
 * Small, dependency-free client config store. Sodium's Config API is a UI API,
 * so persistence is owned by RenderCore as recommended by Sodium's documentation.
 */
public final class RenderCoreConfig {
    private static final RenderCoreConfig INSTANCE = new RenderCoreConfig();
    private static final Path CONFIG_PATH = Path.of("config", "rendercore.properties");

    private boolean enabled = true;
    private boolean nativeRendererEnabled = false;
    private NativeRendererBackend nativeRendererBackend = NativeRendererBackend.OPENGL;
    private String nativeLibraryPath = "";
    private QualityPreset qualityPreset = QualityPreset.AUTO;
    private UpscalerMode upscalerMode = UpscalerMode.AUTO;
    private TemporalUpscalerMode temporalUpscalerMode = TemporalUpscalerMode.NOT_CONNECTED;
    private int renderScale = 100;
    private SharpeningMode sharpeningMode = SharpeningMode.AUTO;
    private int sharpness = 50;
    private int rcasDenoise = 100;
    private boolean frameGenerationEnabled = false;
    private FrameGenerationMode frameGenerationMode = FrameGenerationMode.OFF;
    private FrameGenerationProviderMode frameGenerationProvider = FrameGenerationProviderMode.AUTO;
    private FrameGenerationMethod frameGenerationMethod = FrameGenerationMethod.FRAME_BLEND;
    private int shadowRebuildInterval = 2;
    private boolean dynamicResolution = false;
    private int dynamicResolutionTargetFps = 60;
    private int dynamicResolutionMinScale = 50;
    private boolean preserveHud = true;
    private boolean frameLedger = false;
    private boolean telemetryOverlay = false;
    private OverlayAnchor overlayAnchor = OverlayAnchor.BOTTOM_RIGHT;
    private int overlayOffsetX = 0;
    private int overlayOffsetY = 0;
    private boolean renderTargetProbe = false;
    private boolean verboseDiagnostics = false;
    private boolean gpuPassTiming = false;
    private boolean temporalInputDiagnostics = true;
    private boolean temporalColorHistoryCapture = false;
    private boolean temporalReconstructionEnabled = false;
    private int temporalHistoryWeight = 50;
    private boolean temporalStabilityGuardEnabled = true;
    private boolean temporalOpticalFlowEnabled = false;
    private MotionVectorDebugMode motionVectorDebugMode = MotionVectorDebugMode.OFF;
    private boolean frameGenerationDiagnostics = true;

    private RenderCoreConfig() {
    }

    public static RenderCoreConfig get() {
        return INSTANCE;
    }

    public synchronized void load() {
        if (!Files.isRegularFile(CONFIG_PATH)) {
            save();
            return;
        }
        Properties p = new Properties();
        try (Reader reader = Files.newBufferedReader(CONFIG_PATH)) {
            p.load(reader);
            RenderCoreLog.info("Configuration loaded from " + CONFIG_PATH.toAbsolutePath());
            enabled = bool(p, "enabled", enabled);
            nativeRendererEnabled = bool(p, "nativeRendererEnabled", nativeRendererEnabled);
            nativeRendererBackend = NativeRendererBackend.parse(p.getProperty("nativeRendererBackend", nativeRendererBackend.id()));
            nativeLibraryPath = p.getProperty("nativeLibraryPath", nativeLibraryPath).trim();
            qualityPreset = enumValue(p, "qualityPreset", QualityPreset.class, qualityPreset);
            upscalerMode = enumValue(p, "upscalerMode", UpscalerMode.class, upscalerMode);
            temporalUpscalerMode = enumValue(p, "temporalUpscalerMode", TemporalUpscalerMode.class, TemporalUpscalerMode.NOT_CONNECTED);
            renderScale = dev.rendercore.performance.DynamicResolutionController.quantize(
                    integer(p, "renderScale", renderScale));
            sharpeningMode = enumValue(p, "sharpeningMode", SharpeningMode.class, sharpeningMode);
            sharpness = clamp(integer(p, "sharpness", sharpness), 0, 100);
            rcasDenoise = clamp(integer(p, "rcasDenoise", rcasDenoise), 0, 100);
            frameGenerationEnabled = bool(p, "frameGenerationEnabled", frameGenerationEnabled);
            frameGenerationMode = enumValue(p, "frameGenerationMode", FrameGenerationMode.class, frameGenerationMode);
            frameGenerationProvider = enumValue(p, "frameGenerationProvider", FrameGenerationProviderMode.class, frameGenerationProvider);
            frameGenerationMethod = enumValue(p, "frameGenerationMethod", FrameGenerationMethod.class, frameGenerationMethod);
            shadowRebuildInterval = clamp(integer(p, "shadowRebuildInterval", shadowRebuildInterval), 1, 8);
            dynamicResolution = bool(p, "dynamicResolution", dynamicResolution);
            dynamicResolutionTargetFps = clamp(integer(p, "dynamicResolutionTargetFps", dynamicResolutionTargetFps), 20, 240);
            dynamicResolutionMinScale = dev.rendercore.performance.DynamicResolutionController.normalizeMinimum(
                    integer(p, "dynamicResolutionMinScale", dynamicResolutionMinScale), renderScale);
            preserveHud = bool(p, "preserveHud", preserveHud);
            frameLedger = bool(p, "frameLedger", frameLedger);
            telemetryOverlay = bool(p, "telemetryOverlay", telemetryOverlay);
            overlayAnchor = enumValue(p, "overlayAnchor", OverlayAnchor.class, overlayAnchor);
            overlayOffsetX = clamp(integer(p, "overlayOffsetX", overlayOffsetX), -600, 600);
            overlayOffsetY = clamp(integer(p, "overlayOffsetY", overlayOffsetY), -600, 600);
            renderTargetProbe = bool(p, "renderTargetProbe", renderTargetProbe);
            verboseDiagnostics = bool(p, "verboseDiagnostics", verboseDiagnostics);
            gpuPassTiming = bool(p, "gpuPassTiming", gpuPassTiming);
            temporalInputDiagnostics = bool(p, "temporalInputDiagnostics", temporalInputDiagnostics);
            temporalColorHistoryCapture = bool(p, "temporalColorHistoryCapture", temporalColorHistoryCapture);
            temporalReconstructionEnabled = bool(p, "temporalReconstructionEnabled", temporalReconstructionEnabled);
            // Migrate 0.13/0.14 configs: the old experimental checkbox becomes the
            // concrete RenderCore Camera Reprojection provider selection.
            if (temporalUpscalerMode == TemporalUpscalerMode.RENDERCORE_CAMERA_REPROJECTION) {
                temporalReconstructionEnabled = true;
            } else if (temporalReconstructionEnabled) {
                temporalUpscalerMode = TemporalUpscalerMode.RENDERCORE_CAMERA_REPROJECTION;
            }
            if (temporalReconstructionEnabled && renderScale >= 100) renderScale = 75;
            normalizeDynamicResolutionMinimum();
            temporalHistoryWeight = clamp(integer(p, "temporalHistoryWeight", temporalHistoryWeight), 0, 95);
            temporalStabilityGuardEnabled = bool(p, "temporalStabilityGuardEnabled", temporalStabilityGuardEnabled);
            temporalOpticalFlowEnabled = bool(p, "temporalOpticalFlowEnabled", temporalOpticalFlowEnabled);
            motionVectorDebugMode = enumValue(p, "motionVectorDebugMode", MotionVectorDebugMode.class, motionVectorDebugMode);
            frameGenerationDiagnostics = bool(p, "frameGenerationDiagnostics", frameGenerationDiagnostics);
            RenderCoreLog.debug("Config values | enabled=" + enabled + " | renderScale=" + renderScale
                    + "% | upscaler=" + upscalerMode + " | sharpening=" + sharpeningMode
                    + " | sharpness=" + sharpness + "% | rcasDenoise=" + rcasDenoise + "%"
                    + " | frameLedger=" + frameLedger + " | telemetryOverlay=" + telemetryOverlay
                    + " | gpuPassTiming=" + gpuPassTiming + " | temporalInputDiagnostics=" + temporalInputDiagnostics
                    + " | temporalColorHistoryCapture=" + temporalColorHistoryCapture
                    + " | temporalReconstructionEnabled=" + temporalReconstructionEnabled
                    + " | temporalHistoryWeight=" + temporalHistoryWeight + "%"
                    + " | temporalStabilityGuard=" + temporalStabilityGuardEnabled
                    + " | temporalOpticalFlow=" + temporalOpticalFlowEnabled
                    + " | motionVectorDebugMode=" + motionVectorDebugMode
                    + " | frameGenerationDiagnostics=" + frameGenerationDiagnostics
                    + " | renderTargetProbe=" + renderTargetProbe, verboseDiagnostics);
        } catch (IOException e) {
            System.err.println("[RenderCore] Failed to read config: " + e.getMessage());
            RenderCoreLog.error("Failed to read config " + CONFIG_PATH.toAbsolutePath(), e);
        }
    }

    public synchronized void save() {
        Properties p = new Properties();
        p.setProperty("enabled", Boolean.toString(enabled));
        p.setProperty("nativeRendererEnabled", Boolean.toString(nativeRendererEnabled));
        p.setProperty("nativeRendererBackend", nativeRendererBackend.id());
        p.setProperty("nativeLibraryPath", nativeLibraryPath);
        p.setProperty("qualityPreset", qualityPreset.name());
        p.setProperty("upscalerMode", upscalerMode.name());
        p.setProperty("temporalUpscalerMode", temporalUpscalerMode.name());
        p.setProperty("renderScale", Integer.toString(renderScale));
        p.setProperty("sharpeningMode", sharpeningMode.name());
        p.setProperty("sharpness", Integer.toString(sharpness));
        p.setProperty("rcasDenoise", Integer.toString(rcasDenoise));
        p.setProperty("frameGenerationEnabled", Boolean.toString(frameGenerationEnabled));
        p.setProperty("frameGenerationMode", frameGenerationMode.name());
        p.setProperty("frameGenerationProvider", frameGenerationProvider.name());
        p.setProperty("frameGenerationMethod", frameGenerationMethod.name());
        p.setProperty("shadowRebuildInterval", Integer.toString(shadowRebuildInterval));
        p.setProperty("dynamicResolution", Boolean.toString(dynamicResolution));
        p.setProperty("dynamicResolutionTargetFps", Integer.toString(dynamicResolutionTargetFps));
        p.setProperty("dynamicResolutionMinScale", Integer.toString(dynamicResolutionMinScale));
        p.setProperty("preserveHud", Boolean.toString(preserveHud));
        p.setProperty("frameLedger", Boolean.toString(frameLedger));
        p.setProperty("telemetryOverlay", Boolean.toString(telemetryOverlay));
        p.setProperty("overlayAnchor", overlayAnchor.name());
        p.setProperty("overlayOffsetX", Integer.toString(overlayOffsetX));
        p.setProperty("overlayOffsetY", Integer.toString(overlayOffsetY));
        p.setProperty("renderTargetProbe", Boolean.toString(renderTargetProbe));
        p.setProperty("verboseDiagnostics", Boolean.toString(verboseDiagnostics));
        p.setProperty("gpuPassTiming", Boolean.toString(gpuPassTiming));
        p.setProperty("temporalInputDiagnostics", Boolean.toString(temporalInputDiagnostics));
        p.setProperty("temporalColorHistoryCapture", Boolean.toString(temporalColorHistoryCapture));
        p.setProperty("temporalReconstructionEnabled", Boolean.toString(temporalReconstructionEnabled));
        p.setProperty("temporalHistoryWeight", Integer.toString(temporalHistoryWeight));
        p.setProperty("temporalStabilityGuardEnabled", Boolean.toString(temporalStabilityGuardEnabled));
        p.setProperty("temporalOpticalFlowEnabled", Boolean.toString(temporalOpticalFlowEnabled));
        p.setProperty("motionVectorDebugMode", motionVectorDebugMode.name());
        p.setProperty("frameGenerationDiagnostics", Boolean.toString(frameGenerationDiagnostics));

        try {
            Files.createDirectories(CONFIG_PATH.getParent());
            Path temp = CONFIG_PATH.resolveSibling(CONFIG_PATH.getFileName() + ".tmp");
            try (Writer writer = Files.newBufferedWriter(temp)) {
                p.store(writer, "RenderCore client configuration; unimplemented provider-specific options remain preferences until their backend is connected.");
            }
            try {
                Files.move(temp, CONFIG_PATH, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temp, CONFIG_PATH, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            System.err.println("[RenderCore] Failed to save config: " + e.getMessage());
            RenderCoreLog.error("Failed to save config " + CONFIG_PATH.toAbsolutePath(), e);
        }
    }

    private static boolean bool(Properties p, String key, boolean fallback) {
        String value = p.getProperty(key);
        return value == null ? fallback : Boolean.parseBoolean(value.trim());
    }

    private static int integer(Properties p, String key, int fallback) {
        try {
            return Integer.parseInt(p.getProperty(key, Integer.toString(fallback)).trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static <E extends Enum<E>> E enumValue(Properties p, String key, Class<E> type, E fallback) {
        String value = p.getProperty(key);
        if (value == null) return fallback;
        try {
            return Enum.valueOf(type, value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }

    public synchronized boolean isEnabled() { return enabled; }
    public synchronized boolean isNativeRendererEnabled() { return nativeRendererEnabled; }
    public synchronized void setNativeRendererEnabled(boolean value) { nativeRendererEnabled = value; }
    public synchronized NativeRendererBackend getNativeRendererBackend() { return nativeRendererBackend; }
    public synchronized void setNativeRendererBackend(NativeRendererBackend value) { nativeRendererBackend = value == null ? NativeRendererBackend.OPENGL : value; }
    public synchronized String getNativeLibraryPath() { return nativeLibraryPath; }
    public synchronized void setNativeLibraryPath(String value) { nativeLibraryPath = value == null ? "" : value.trim(); }
    public synchronized void setEnabled(boolean value) { enabled = value; }
    public synchronized QualityPreset getQualityPreset() { return qualityPreset; }
    public synchronized void setQualityPreset(QualityPreset value) { qualityPreset = value; }
    public synchronized UpscalerMode getUpscalerMode() { return upscalerMode; }
    public synchronized void setUpscalerMode(UpscalerMode value) { upscalerMode = value; }
    public synchronized TemporalUpscalerMode getTemporalUpscalerMode() { return temporalUpscalerMode; }
    public synchronized void setTemporalUpscalerMode(TemporalUpscalerMode value) {
        temporalUpscalerMode = value == null ? TemporalUpscalerMode.NOT_CONNECTED : value;
        temporalReconstructionEnabled = temporalUpscalerMode == TemporalUpscalerMode.RENDERCORE_CAMERA_REPROJECTION;
        if (temporalReconstructionEnabled) {
            temporalInputDiagnostics = true;
            // The temporal provider needs a sub-native input. Give it a sensible
            // starting scale when the user selects it from the default 100% state.
            if (renderScale >= 100) renderScale = 75;
        }
        normalizeDynamicResolutionMinimum();
    }
    public synchronized int getRenderScale() { return renderScale; }
    public synchronized void setRenderScale(int value) {
        renderScale = dev.rendercore.performance.DynamicResolutionController.quantize(value);
        normalizeDynamicResolutionMinimum();
    }
    public synchronized SharpeningMode getSharpeningMode() { return sharpeningMode; }
    public synchronized void setSharpeningMode(SharpeningMode value) { sharpeningMode = value == null ? SharpeningMode.AUTO : value; }
    public synchronized int getSharpness() { return sharpness; }
    public synchronized void setSharpness(int value) { sharpness = clamp(value, 0, 100); }
    public synchronized int getRcasDenoise() { return rcasDenoise; }
    public synchronized void setRcasDenoise(int value) { rcasDenoise = clamp(value, 0, 100); }
    public synchronized boolean isFrameGenerationEnabled() { return frameGenerationEnabled; }
    public synchronized void setFrameGenerationEnabled(boolean value) { frameGenerationEnabled = value; }
    public synchronized FrameGenerationMode getFrameGenerationMode() { return frameGenerationMode; }
    public synchronized void setFrameGenerationMode(FrameGenerationMode value) { frameGenerationMode = value; }
    public synchronized FrameGenerationProviderMode getFrameGenerationProvider() { return frameGenerationProvider; }
    public synchronized void setFrameGenerationProvider(FrameGenerationProviderMode value) { frameGenerationProvider = value; }
    public synchronized FrameGenerationMethod getFrameGenerationMethod() { return frameGenerationMethod; }
    public synchronized void setFrameGenerationMethod(FrameGenerationMethod value) { frameGenerationMethod = value; }
    public synchronized int getShadowRebuildInterval() { return shadowRebuildInterval; }
    public synchronized void setShadowRebuildInterval(int value) { shadowRebuildInterval = clamp(value, 1, 8); }
    public synchronized boolean isDynamicResolution() { return dynamicResolution; }
    public synchronized void setDynamicResolution(boolean value) { dynamicResolution = value; }
    public synchronized int getDynamicResolutionTargetFps() { return dynamicResolutionTargetFps; }
    public synchronized void setDynamicResolutionTargetFps(int value) {
        dynamicResolutionTargetFps = clamp(value, 20, 240);
    }
    public synchronized int getDynamicResolutionMinScale() { return dynamicResolutionMinScale; }
    public synchronized void setDynamicResolutionMinScale(int value) {
        dynamicResolutionMinScale = dev.rendercore.performance.DynamicResolutionController.normalizeMinimum(value, renderScale);
    }

    private void normalizeDynamicResolutionMinimum() {
        dynamicResolutionMinScale = dev.rendercore.performance.DynamicResolutionController.normalizeMinimum(
                dynamicResolutionMinScale, renderScale);
    }
    public synchronized boolean isPreserveHud() { return preserveHud; }
    public synchronized void setPreserveHud(boolean value) { preserveHud = value; }
    public synchronized boolean isFrameLedger() { return frameLedger; }
    public synchronized void setFrameLedger(boolean value) { frameLedger = value; }
    public synchronized boolean isTelemetryOverlay() { return telemetryOverlay; }
    public synchronized void setTelemetryOverlay(boolean value) { telemetryOverlay = value; }
    public synchronized OverlayAnchor getOverlayAnchor() { return overlayAnchor; }
    public synchronized void setOverlayAnchor(OverlayAnchor value) { overlayAnchor = value == null ? OverlayAnchor.BOTTOM_RIGHT : value; }
    public synchronized int getOverlayOffsetX() { return overlayOffsetX; }
    public synchronized void setOverlayOffsetX(int value) { overlayOffsetX = clamp(value, -600, 600); }
    public synchronized int getOverlayOffsetY() { return overlayOffsetY; }
    public synchronized void setOverlayOffsetY(int value) { overlayOffsetY = clamp(value, -600, 600); }
    public synchronized boolean isRenderTargetProbe() { return renderTargetProbe; }
    public synchronized void setRenderTargetProbe(boolean value) { renderTargetProbe = value; }
    public synchronized boolean isVerboseDiagnostics() { return verboseDiagnostics; }
    public synchronized void setVerboseDiagnostics(boolean value) { verboseDiagnostics = value; }
    public synchronized boolean isGpuPassTiming() { return gpuPassTiming; }
    public synchronized void setGpuPassTiming(boolean value) { gpuPassTiming = value; }
    public synchronized boolean isTemporalInputDiagnostics() { return temporalInputDiagnostics; }
    public synchronized void setTemporalInputDiagnostics(boolean value) { temporalInputDiagnostics = value; }
    public synchronized boolean isTemporalColorHistoryCapture() { return temporalColorHistoryCapture; }
    public synchronized void setTemporalColorHistoryCapture(boolean value) { temporalColorHistoryCapture = value; }
    public synchronized boolean isTemporalReconstructionEnabled() { return temporalReconstructionEnabled; }
    public synchronized void setTemporalReconstructionEnabled(boolean value) {
        temporalReconstructionEnabled = value;
        temporalUpscalerMode = value ? TemporalUpscalerMode.RENDERCORE_CAMERA_REPROJECTION : TemporalUpscalerMode.NOT_CONNECTED;
        if (value) {
            temporalInputDiagnostics = true;
            if (renderScale >= 100) renderScale = 75;
        }
        normalizeDynamicResolutionMinimum();
    }
    public synchronized int getTemporalHistoryWeight() { return temporalHistoryWeight; }
    public synchronized void setTemporalHistoryWeight(int value) { temporalHistoryWeight = clamp(value, 0, 95); }
    public synchronized boolean isTemporalStabilityGuardEnabled() { return temporalStabilityGuardEnabled; }
    public synchronized void setTemporalStabilityGuardEnabled(boolean value) { temporalStabilityGuardEnabled = value; }
    public synchronized boolean isTemporalOpticalFlowEnabled() { return temporalOpticalFlowEnabled; }
    public synchronized void setTemporalOpticalFlowEnabled(boolean value) { temporalOpticalFlowEnabled = value; }
    public synchronized MotionVectorDebugMode getMotionVectorDebugMode() { return motionVectorDebugMode; }
    public synchronized void setMotionVectorDebugMode(MotionVectorDebugMode value) { motionVectorDebugMode = value == null ? MotionVectorDebugMode.OFF : value; }
    public synchronized boolean isFrameGenerationDiagnostics() { return frameGenerationDiagnostics; }
    public synchronized void setFrameGenerationDiagnostics(boolean value) { frameGenerationDiagnostics = value; }
}
