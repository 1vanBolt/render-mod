package dev.rendercore.mixin;

import dev.rendercore.accessor.LevelRendererPostChainAccess;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.PostChain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Exposes the complete entity-outline chain so all of its full-sized targets can be resized together. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererPostChainAccessor implements LevelRendererPostChainAccess {
    @Shadow
    private PostChain entityEffect;

    @Shadow
    private PostChain transparencyChain;

    @Override
    public PostChain rendercore$getEntityEffect() {
        return this.entityEffect;
    }

    @Override
    public PostChain rendercore$getTransparencyChain() {
        return this.transparencyChain;
    }
}
