package dev.craftmine.mixin;

import com.mojang.serialization.MapCodec;
import dev.craftmine.client.CraftmineClientRenderers;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderers;
import net.minecraft.core.WritableRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Registers CraftMine's custom special-model codec in the 26.4 registry. */
@Mixin(SpecialModelRenderers.class)
public abstract class SpecialModelRenderersMixin {
    @Inject(method = "bootstrap", at = @At("TAIL"))
    private static void craftmine$registerSpecialModels(
        WritableRegistry<MapCodec<? extends SpecialModelRenderer.Unbaked<?>>> registry,
        CallbackInfo ci
    ) {
        CraftmineClientRenderers.registerSpecialModels(registry);
    }
}
