package dev.craftmine.mixin;

import dev.craftmine.client.CraftmineClientRenderers;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.core.WritableRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds CraftMine block-entity renderer providers to the 26.4 registry. */
@Mixin(BlockEntityRenderers.class)
public abstract class BlockEntityRenderersMixin {
    @Inject(method = "bootstrap", at = @At("TAIL"))
    private static void craftmine$registerBlockEntityRenderers(
        WritableRegistry<BlockEntityRendererProvider<?, ?>> registry,
        CallbackInfo ci
    ) {
        CraftmineClientRenderers.registerBlockEntityRenderers(registry);
    }
}
