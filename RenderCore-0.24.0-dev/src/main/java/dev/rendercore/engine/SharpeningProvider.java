package dev.rendercore.engine;

/** Independent sharpening stage that runs after a selected reconstruction path. */
public interface SharpeningProvider extends ProviderDescriptor {
    default ProviderKind kind() { return ProviderKind.SHARPENING; }
    boolean supportsSpatialUpscaling();
    boolean supportsTemporalUpscaling();
    boolean supportsNativeResolution();
}
