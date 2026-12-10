package dev.craftmine.mixin;

import com.mojang.serialization.MapCodec;
import dev.craftmine.client.CraftmineClientRenderers;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.color.item.ItemTintSources;
import net.minecraft.core.WritableRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Registers CraftMine's grade tint codec in the 26.4 registry. */
@Mixin(ItemTintSources.class)
public abstract class ItemTintSourcesMixin {
    @Inject(method = "bootstrap", at = @At("TAIL"))
    private static void craftmine$registerItemTintSources(
        WritableRegistry<MapCodec<? extends ItemTintSource>> registry,
        CallbackInfo ci
    ) {
        CraftmineClientRenderers.registerItemTintSources(registry);
    }
}
