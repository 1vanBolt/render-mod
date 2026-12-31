package dev.rendercore.nativebackend;

import java.util.Locale;

/** Native implementation behind Minecraft's OpenGL-compatible LWJGL command API. */
public enum NativeRendererBackend {
    OPENGL("opengl", null),
    DX12("dx12", "dx12gl.dll"),
    VULKAN("vulkan", "dx12gl_vk.dll"),
    DX11("dx11", "dx12gl_dx11.dll");

    private final String id;
    private final String libraryFile;

    NativeRendererBackend(String id, String libraryFile) {
        this.id = id;
        this.libraryFile = libraryFile;
    }

    public String id() { return id; }
    public String libraryFile() { return libraryFile; }
    public boolean isNative() { return this != OPENGL; }

    public static NativeRendererBackend parse(String value) {
        if (value == null || value.isBlank()) return OPENGL;
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        for (NativeRendererBackend backend : values()) {
            if (backend.id.equals(normalized) || backend.name().equalsIgnoreCase(normalized)) return backend;
        }
        return OPENGL;
    }
}
