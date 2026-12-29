package dev.rendercore.nativebackend;

/** Dependency-free smoke test for native backend selection semantics. */
public final class NativeRendererBackendSmokeTest {
    private NativeRendererBackendSmokeTest() {}

    public static void main(String[] args) {
        require(NativeRendererBackend.parse("opengl") == NativeRendererBackend.OPENGL, "OpenGL parse");
        require(NativeRendererBackend.parse("DX12") == NativeRendererBackend.DX12, "DX12 parse");
        require(NativeRendererBackend.parse("vulkan") == NativeRendererBackend.VULKAN, "Vulkan parse");
        require(NativeRendererBackend.parse("dx11") == NativeRendererBackend.DX11, "DX11 parse");
        require(NativeRendererBackend.parse("unknown") == NativeRendererBackend.OPENGL, "unknown must fail safe to OpenGL");
        require(!NativeRendererBackend.OPENGL.isNative(), "OpenGL is not a native replacement");
        require(NativeRendererBackend.DX12.isNative(), "DX12 is a native replacement");
        require("dx12gl.dll".equals(NativeRendererBackend.DX12.libraryFile()), "DX12 library mapping");
        require("dx12gl_vk.dll".equals(NativeRendererBackend.VULKAN.libraryFile()), "Vulkan library mapping");
        System.out.println("NativeRendererBackendSmokeTest passed.");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
