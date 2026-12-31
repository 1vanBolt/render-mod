package dev.rendercore.mixin;

import dev.rendercore.engine.flywheel.FlywheelIrisBridgeLifecycle;
import net.minecraft.server.packs.resources.ResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Optional Flywheel hook; enabled only when both Flywheel and Iris are present. */
@Mixin(targets = "dev.engine_room.flywheel.backend.compile.FlwPrograms", remap = false)
public abstract class FlywheelFlwProgramsMixin {
    @Inject(method = "reload(Lnet/minecraft/server/packs/resources/ResourceManager;)V",
            at = @At("TAIL"), remap = false)
    private static void rendercore$afterFlywheelShaderReload(ResourceManager resourceManager, CallbackInfo ci) {
        FlywheelIrisBridgeLifecycle.onProgramsReloaded();
    }
}
