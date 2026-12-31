package dev.rendercore.nativebackend;

/** Startup state only; PREPARED does not mean the native renderer is running yet. */
public enum NativeRendererState {
    NOT_RUN, DISABLED, PREPARING, PREPARED, PRESET_EXTERNAL, FALLBACK_OPENGL, FAILED
}
