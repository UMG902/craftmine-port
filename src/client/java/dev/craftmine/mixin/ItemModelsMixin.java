package dev.craftmine.mixin;

import com.mojang.serialization.MapCodec;
import dev.craftmine.client.CraftmineClientRenderers;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModels;
import net.minecraft.core.WritableRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Registers CraftMine's custom unbaked item-model codec in the 26.4 registry. */
@Mixin(ItemModels.class)
public abstract class ItemModelsMixin {
    @Inject(method = "bootstrap", at = @At("TAIL"))
    private static void craftmine$registerItemModels(
        WritableRegistry<MapCodec<? extends ItemModel.Unbaked>> registry,
        CallbackInfo ci
    ) {
        CraftmineClientRenderers.registerItemModels(registry);
    }
}
