package dev.rendercore.client.sodium;

import dev.rendercore.RenderCore;
import dev.rendercore.config.FrameGenerationMethod;
import dev.rendercore.config.FrameGenerationMode;
import dev.rendercore.config.FrameGenerationProviderMode;
import dev.rendercore.config.OverlayAnchor;
import dev.rendercore.config.MotionVectorDebugMode;
import dev.rendercore.config.QualityPreset;
import dev.rendercore.config.SharpeningMode;
import dev.rendercore.config.TemporalUpscalerMode;
import dev.rendercore.config.RenderCoreConfig;
import dev.rendercore.config.UpscalerMode;
import net.caffeinemc.mods.sodium.api.config.ConfigEntryPoint;
import net.caffeinemc.mods.sodium.api.config.StorageEventHandler;
import net.caffeinemc.mods.sodium.api.config.option.OptionImpact;
import net.caffeinemc.mods.sodium.api.config.structure.ConfigBuilder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Adds the RenderCore settings page to Sodium Video Settings. */
public final class RenderCoreSodiumConfig implements ConfigEntryPoint {
    private final RenderCoreConfig config = RenderCoreConfig.get();
    private final StorageEventHandler storage = config::save;

    public RenderCoreSodiumConfig() {
        config.load();
    }

    @Override
    public void registerConfigLate(ConfigBuilder builder) {
        var options = builder.registerOwnModOptions()
                .setName("RenderCore")
                .setColorTheme(builder.createColorTheme().setFullThemeRGB(0xD96B27, 0xFF9A55, 0x69300F));

        options.addPage(builder.createOptionPage()
                .setName(Component.translatable("rendercore.page.general"))
                .addOptionGroup(builder.createOptionGroup()
                        .setName(Component.translatable("rendercore.group.status"))
                        .addOption(builder.createBooleanOption(id("enabled"))
                                .setName(Component.translatable("rendercore.option.enabled"))
                                .setTooltip(Component.translatable("rendercore.tooltip.enabled"))
                                .setImpact(OptionImpact.LOW)
                                .setStorageHandler(storage)
                                .setBinding(config::setEnabled, config::isEnabled)
                                .setDefaultValue(true))
                        .addOption(enumOption(builder, "quality_preset", "rendercore.option.quality_preset",
                                QualityPreset.class, config::setQualityPreset, config::getQualityPreset, QualityPreset.AUTO,
                                "rendercore.tooltip.quality_preset").setEnabled(false))));

        options.addPage(builder.createOptionPage()
                .setName(Component.translatable("rendercore.page.upscaling"))
                .addOptionGroup(builder.createOptionGroup()
                        .setName(Component.translatable("rendercore.group.upscaling"))
                        .addOption(enumOption(builder, "upscaler", "rendercore.option.upscaler",
                                UpscalerMode.class, config::setUpscalerMode, config::getUpscalerMode, UpscalerMode.AUTO,
                                "rendercore.tooltip.upscaler"))
                        .addOption(builder.createIntegerOption(id("render_scale"))
                                .setName(Component.translatable("rendercore.option.render_scale"))
                                .setTooltip(Component.translatable("rendercore.tooltip.render_scale"))
                                .setImpact(OptionImpact.HIGH)
                                .setRange(25, 100, 5)
                                .setValueFormatter(value -> Component.literal(value + "%"))
                                .setStorageHandler(storage)
                                .setBinding(config::setRenderScale, config::getRenderScale)
                                .setDefaultValue(100))
                        .addOption(enumOption(builder, "sharpening_mode", "rendercore.option.sharpening_mode",
                                SharpeningMode.class, config::setSharpeningMode, config::getSharpeningMode, SharpeningMode.AUTO,
                                "rendercore.tooltip.sharpening_mode"))
                        .addOption(builder.createIntegerOption(id("sharpness"))
                                .setName(Component.translatable("rendercore.option.sharpness"))
                                .setTooltip(Component.translatable("rendercore.tooltip.sharpness"))
                                .setImpact(OptionImpact.LOW)
                                .setRange(0, 100, 5)
                                .setValueFormatter(value -> Component.literal(value + "%"))
                                .setStorageHandler(storage)
                                .setBinding(config::setSharpness, config::getSharpness)
                                .setDefaultValue(50))
                        .addOption(builder.createIntegerOption(id("rcas_denoise"))
                                .setName(Component.translatable("rendercore.option.rcas_denoise"))
                                .setTooltip(Component.translatable("rendercore.tooltip.rcas_denoise"))
                                .setImpact(OptionImpact.LOW)
                                .setRange(0, 100, 5)
                                .setValueFormatter(value -> Component.literal(value + "%"))
                                .setStorageHandler(storage)
                                .setBinding(config::setRcasDenoise, config::getRcasDenoise)
                                .setDefaultValue(100))
                        .addOption(builder.createBooleanOption(id("dynamic_resolution"))
                                .setName(Component.translatable("rendercore.option.dynamic_resolution"))
                                .setTooltip(Component.translatable("rendercore.tooltip.dynamic_resolution"))
                                .setImpact(OptionImpact.VARIES)
                                .setStorageHandler(storage)
                                .setBinding(config::setDynamicResolution, config::isDynamicResolution)
                                .setDefaultValue(false))
                        .addOption(builder.createIntegerOption(id("dynamic_resolution_target_fps"))
                                .setName(Component.translatable("rendercore.option.dynamic_resolution_target_fps"))
                                .setTooltip(Component.translatable("rendercore.tooltip.dynamic_resolution_target_fps"))
                                .setImpact(OptionImpact.VARIES)
                                .setRange(30, 240, 5)
                                .setValueFormatter(value -> Component.literal(value + " FPS"))
                                .setStorageHandler(storage)
                                .setBinding(config::setDynamicResolutionTargetFps, config::getDynamicResolutionTargetFps)
                                .setDefaultValue(60))
                        .addOption(builder.createIntegerOption(id("dynamic_resolution_min_scale"))
                                .setName(Component.translatable("rendercore.option.dynamic_resolution_min_scale"))
                                .setTooltip(Component.translatable("rendercore.tooltip.dynamic_resolution_min_scale"))
                                .setImpact(OptionImpact.VARIES)
                                .setRange(25, 100, 5)
                                .setValueFormatter(value -> Component.literal(value + "%"))
                                .setStorageHandler(storage)
                                .setBinding(config::setDynamicResolutionMinScale, config::getDynamicResolutionMinScale)
                                .setDefaultValue(50))
                        .addOption(builder.createBooleanOption(id("preserve_hud"))
                                .setName(Component.translatable("rendercore.option.preserve_hud"))
                                .setTooltip(Component.translatable("rendercore.tooltip.preserve_hud"))
                                .setImpact(OptionImpact.LOW)
                                .setEnabled(false)
                                .setStorageHandler(storage)
                                .setBinding(config::setPreserveHud, config::isPreserveHud)
                                .setDefaultValue(true))));

        options.addPage(builder.createOptionPage()
                .setName(Component.translatable("rendercore.page.temporal"))
                .addOptionGroup(builder.createOptionGroup()
                        .setName(Component.translatable("rendercore.group.temporal"))
                        .addOption(enumOption(builder, "temporal_upscaler", "rendercore.option.temporal_upscaler",
                                TemporalUpscalerMode.class, config::setTemporalUpscalerMode,
                                config::getTemporalUpscalerMode, TemporalUpscalerMode.NOT_CONNECTED,
                                "rendercore.tooltip.temporal_upscaler"))
                        .addOption(builder.createBooleanOption(id("temporal_input_diagnostics"))
                                .setName(Component.translatable("rendercore.option.temporal_input_diagnostics"))
                                .setTooltip(Component.translatable("rendercore.tooltip.temporal_input_diagnostics"))
                                .setImpact(OptionImpact.LOW)
                                .setStorageHandler(storage)
                                .setBinding(config::setTemporalInputDiagnostics, config::isTemporalInputDiagnostics)
                                .setDefaultValue(true))
                        .addOption(builder.createBooleanOption(id("temporal_color_history_capture"))
                                .setName(Component.translatable("rendercore.option.temporal_color_history_capture"))
                                .setTooltip(Component.translatable("rendercore.tooltip.temporal_color_history_capture"))
                                .setImpact(OptionImpact.VARIES)
                                .setStorageHandler(storage)
                                .setBinding(config::setTemporalColorHistoryCapture, config::isTemporalColorHistoryCapture)
                                .setDefaultValue(false))
                        .addOption(builder.createIntegerOption(id("temporal_history_weight"))
                                .setName(Component.translatable("rendercore.option.temporal_history_weight"))
                                .setTooltip(Component.translatable("rendercore.tooltip.temporal_history_weight"))
                                .setImpact(OptionImpact.VARIES)
                                .setRange(0, 95, 5)
                                .setValueFormatter(value -> Component.literal(value + "%"))
                                .setStorageHandler(storage)
                                .setBinding(config::setTemporalHistoryWeight, config::getTemporalHistoryWeight)
                                .setDefaultValue(50))
                        .addOption(builder.createBooleanOption(id("temporal_stability_guard"))
                                .setName(Component.translatable("rendercore.option.temporal_stability_guard"))
                                .setTooltip(Component.translatable("rendercore.tooltip.temporal_stability_guard"))
                                .setImpact(OptionImpact.LOW)
                                .setStorageHandler(storage)
                                .setBinding(config::setTemporalStabilityGuardEnabled, config::isTemporalStabilityGuardEnabled)
                                .setDefaultValue(true))
                        .addOption(builder.createBooleanOption(id("temporal_optical_flow_enabled"))
                                .setName(Component.translatable("rendercore.option.temporal_optical_flow_enabled"))
                                .setTooltip(Component.translatable("rendercore.tooltip.temporal_optical_flow_enabled"))
                                .setImpact(OptionImpact.HIGH)
                                .setStorageHandler(storage)
                                .setBinding(config::setTemporalOpticalFlowEnabled, config::isTemporalOpticalFlowEnabled)
                                .setDefaultValue(false))
                        .addOption(enumOption(builder, "motion_vector_debug_mode", "rendercore.option.motion_vector_debug_mode",
                                MotionVectorDebugMode.class, config::setMotionVectorDebugMode, config::getMotionVectorDebugMode,
                                MotionVectorDebugMode.OFF, "rendercore.tooltip.motion_vector_debug_mode"))));

        options.addPage(builder.createOptionPage()
                .setName(Component.translatable("rendercore.page.frame_generation"))
                .addOptionGroup(builder.createOptionGroup()
                        .setName(Component.translatable("rendercore.group.frame_generation"))
                        .addOption(builder.createBooleanOption(id("frame_generation_enabled"))
                                .setName(Component.translatable("rendercore.option.frame_generation_enabled"))
                                .setTooltip(Component.translatable("rendercore.tooltip.frame_generation_enabled"))
                                .setImpact(OptionImpact.HIGH)
                                .setEnabled(false)
                                .setStorageHandler(storage)
                                .setBinding(config::setFrameGenerationEnabled, config::isFrameGenerationEnabled)
                                .setDefaultValue(false))
                        .addOption(enumOption(builder, "frame_generation_provider", "rendercore.option.frame_generation_provider",
                                FrameGenerationProviderMode.class, config::setFrameGenerationProvider,
                                config::getFrameGenerationProvider, FrameGenerationProviderMode.AUTO,
                                "rendercore.tooltip.frame_generation_provider").setEnabled(false))
                        .addOption(enumOption(builder, "frame_generation_method", "rendercore.option.frame_generation_method",
                                FrameGenerationMethod.class, config::setFrameGenerationMethod,
                                config::getFrameGenerationMethod, FrameGenerationMethod.FRAME_BLEND,
                                "rendercore.tooltip.frame_generation_method").setEnabled(false))
                        .addOption(enumOption(builder, "frame_generation_mode", "rendercore.option.frame_generation_mode",
                                FrameGenerationMode.class, config::setFrameGenerationMode, config::getFrameGenerationMode,
                                FrameGenerationMode.OFF, "rendercore.tooltip.frame_generation_multiplier").setEnabled(false))
                        .addOption(builder.createBooleanOption(id("frame_generation_diagnostics"))
                                .setName(Component.translatable("rendercore.option.frame_generation_diagnostics"))
                                .setTooltip(Component.translatable("rendercore.tooltip.frame_generation_diagnostics"))
                                .setImpact(OptionImpact.LOW)
                                .setStorageHandler(storage)
                                .setBinding(config::setFrameGenerationDiagnostics, config::isFrameGenerationDiagnostics)
                                .setDefaultValue(true))));

        options.addPage(builder.createOptionPage()
                .setName(Component.translatable("rendercore.page.shadows"))
                .addOptionGroup(builder.createOptionGroup()
                        .setName(Component.translatable("rendercore.group.shadows"))
                        .addOption(builder.createIntegerOption(id("shadow_rebuild_interval"))
                                .setName(Component.translatable("rendercore.option.shadow_rebuild_interval"))
                                .setTooltip(Component.translatable("rendercore.tooltip.shadow_rebuild_interval"))
                                .setImpact(OptionImpact.VARIES)
                                .setRange(1, 8, 1)
                                .setValueFormatter(value -> Component.literal(value == 1 ? "Every frame" : "Every " + value + " frames"))
                                .setStorageHandler(storage)
                                .setBinding(config::setShadowRebuildInterval, config::getShadowRebuildInterval)
                                .setDefaultValue(2)
                                .setEnabled(false))));

        options.addPage(builder.createOptionPage()
                .setName(Component.translatable("rendercore.page.diagnostics"))
                .addOptionGroup(builder.createOptionGroup()
                        .setName(Component.translatable("rendercore.group.diagnostics"))
                        .addOption(builder.createBooleanOption(id("frame_ledger"))
                                .setName(Component.translatable("rendercore.option.frame_ledger"))
                                .setTooltip(Component.translatable("rendercore.tooltip.frame_ledger"))
                                .setImpact(OptionImpact.LOW)
                                .setStorageHandler(storage)
                                .setBinding(config::setFrameLedger, config::isFrameLedger)
                                .setDefaultValue(false))
                        .addOption(builder.createBooleanOption(id("telemetry_overlay"))
                                .setName(Component.translatable("rendercore.option.telemetry_overlay"))
                                .setTooltip(Component.translatable("rendercore.tooltip.telemetry_overlay"))
                                .setImpact(OptionImpact.LOW)
                                .setStorageHandler(storage)
                                .setBinding(config::setTelemetryOverlay, config::isTelemetryOverlay)
                                .setDefaultValue(false))
                        .addOption(enumOption(builder, "overlay_anchor", "rendercore.option.overlay_anchor",
                                OverlayAnchor.class, config::setOverlayAnchor, config::getOverlayAnchor,
                                OverlayAnchor.BOTTOM_RIGHT, "rendercore.tooltip.overlay_anchor"))
                        .addOption(builder.createIntegerOption(id("overlay_offset_x"))
                                .setName(Component.translatable("rendercore.option.overlay_offset_x"))
                                .setTooltip(Component.translatable("rendercore.tooltip.overlay_offset_x"))
                                .setImpact(OptionImpact.LOW)
                                .setRange(-600, 600, 5)
                                .setValueFormatter(value -> Component.literal((value > 0 ? "+" : "") + value + " px"))
                                .setStorageHandler(storage)
                                .setBinding(config::setOverlayOffsetX, config::getOverlayOffsetX)
                                .setDefaultValue(0))
                        .addOption(builder.createIntegerOption(id("overlay_offset_y"))
                                .setName(Component.translatable("rendercore.option.overlay_offset_y"))
                                .setTooltip(Component.translatable("rendercore.tooltip.overlay_offset_y"))
                                .setImpact(OptionImpact.LOW)
                                .setRange(-600, 600, 5)
                                .setValueFormatter(value -> Component.literal((value > 0 ? "+" : "") + value + " px"))
                                .setStorageHandler(storage)
                                .setBinding(config::setOverlayOffsetY, config::getOverlayOffsetY)
                                .setDefaultValue(0))
                        .addOption(builder.createBooleanOption(id("render_target_probe"))
                                .setName(Component.translatable("rendercore.option.render_target_probe"))
                                .setTooltip(Component.translatable("rendercore.tooltip.render_target_probe"))
                                .setImpact(OptionImpact.VARIES)
                                .setStorageHandler(storage)
                                .setBinding(config::setRenderTargetProbe, config::isRenderTargetProbe)
                                .setDefaultValue(false))
                        .addOption(builder.createBooleanOption(id("gpu_pass_timing"))
                                .setName(Component.translatable("rendercore.option.gpu_pass_timing"))
                                .setTooltip(Component.translatable("rendercore.tooltip.gpu_pass_timing"))
                                .setImpact(OptionImpact.LOW)
                                .setStorageHandler(storage)
                                .setBinding(config::setGpuPassTiming, config::isGpuPassTiming)
                                .setDefaultValue(false))
                        .addOption(builder.createBooleanOption(id("verbose_diagnostics"))
                                .setName(Component.translatable("rendercore.option.verbose_diagnostics"))
                                .setTooltip(Component.translatable("rendercore.tooltip.verbose_diagnostics"))
                                .setImpact(OptionImpact.LOW)
                                .setStorageHandler(storage)
                                .setBinding(config::setVerboseDiagnostics, config::isVerboseDiagnostics)
                                .setDefaultValue(false))));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(RenderCore.MOD_ID, path);
    }

    private <E extends Enum<E>> net.caffeinemc.mods.sodium.api.config.structure.EnumOptionBuilder<E> enumOption(
            ConfigBuilder builder,
            String id,
            String nameKey,
            Class<E> enumType,
            Consumer<E> setter,
            Supplier<E> getter,
            E defaultValue,
            String tooltipKey) {
        return builder.createEnumOption(id(id), enumType)
                .setName(Component.translatable(nameKey))
                .setTooltip(Component.translatable(tooltipKey))
                .setImpact(OptionImpact.VARIES)
                .setStorageHandler(storage)
                .setBinding(setter, getter)
                .setDefaultValue(defaultValue)
                .setElementNameProvider(value -> Component.translatable(
                        "rendercore.value." + value.getDeclaringClass().getSimpleName().toLowerCase(Locale.ROOT)
                                + "." + value.name().toLowerCase(Locale.ROOT)));
    }
}
