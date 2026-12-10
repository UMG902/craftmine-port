package dev.craftmine.mixin;

import dev.craftmine.client.CraftmineClientRenderers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.core.WritableRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Adds CraftMine entity renderer providers to the 26.4 entity-renderer registry. */
@Mixin(EntityRenderers.class)
public abstract class EntityRenderersMixin {
    @Inject(method = "bootstrap", at = @At("TAIL"))
    private static void craftmine$registerEntityRenderers(
        WritableRegistry<EntityRendererProvider<?>> registry,
        CallbackInfo ci
    ) {
        CraftmineClientRenderers.registerEntityRenderers(registry);
    }
}
