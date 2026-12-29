package dev.rendercore.accessor;

import net.minecraft.client.renderer.PostChain;

/** Public bridge for resizing the complete vanilla entity-outline post chain. */
public interface LevelRendererPostChainAccess {
    PostChain rendercore$getEntityEffect();

    PostChain rendercore$getTransparencyChain();
}
