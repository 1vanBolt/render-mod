package dev.rendercore.accessor;

import com.mojang.blaze3d.pipeline.RenderTarget;

/** Public bridge implemented by the Minecraft main-target accessor mixin. */
public interface MinecraftMainRenderTargetAccess {
    void rendercore$setMainRenderTarget(RenderTarget target);
}
