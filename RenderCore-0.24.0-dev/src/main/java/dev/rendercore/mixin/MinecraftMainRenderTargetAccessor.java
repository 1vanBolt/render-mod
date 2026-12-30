package dev.rendercore.mixin;

import dev.rendercore.accessor.MinecraftMainRenderTargetAccess;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;

/** Accesses Minecraft's vanilla main target without reflective field writes. */
@Mixin(Minecraft.class)
public abstract class MinecraftMainRenderTargetAccessor implements MinecraftMainRenderTargetAccess {
    @Mutable
    @Shadow
    @Final
    private RenderTarget mainRenderTarget;

    @Override
    public void rendercore$setMainRenderTarget(RenderTarget target) {
        this.mainRenderTarget = target;
    }
}
