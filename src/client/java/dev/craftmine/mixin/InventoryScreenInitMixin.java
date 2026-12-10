package dev.craftmine.mixin;

import dev.craftmine.client.screen.PlayerUnlocksScreen;
import dev.craftmine.duck.CraftmineClientUnlocksDuck;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 26.4 no longer declares InventoryScreen.init(); the override lives in
 * AbstractRecipeBookScreen. Attach the existing unlock button after that
 * initialization and restrict it to InventoryScreen instances.
 */
@Mixin(AbstractRecipeBookScreen.class)
public abstract class InventoryScreenInitMixin {
    @Inject(method = "init", at = @At("TAIL"))
    private void craftmine$addUnlocksButton(CallbackInfo ci) {
        if (!((Object) this instanceof InventoryScreen screen)) {
            return;
        }
        ScreenAccessor screenAccessor = (ScreenAccessor) screen;
        Minecraft minecraft = screenAccessor.craftmine$minecraft();
        SpriteIconButton unlocksButton = SpriteIconButton.builder(
                PlayerUnlocksScreen.TITLE,
                button -> minecraft.gui.setScreen(new PlayerUnlocksScreen(
                    ((CraftmineClientUnlocksDuck) minecraft.player.connection).craftmine$getUnlocks(), screen)),
                true)
            .sprite(net.minecraft.resources.Identifier.withDefaultNamespace("icon/player_unlocks"), 24, 24)
            .size(24, 24)
            .tooltip(PlayerUnlocksScreen.TITLE)
            .build();
        AbstractContainerScreenAccessor containerAccessor = (AbstractContainerScreenAccessor) screen;
        unlocksButton.setX(containerAccessor.craftmine$leftPos() + containerAccessor.craftmine$imageWidth());
        unlocksButton.setY(containerAccessor.craftmine$topPos() - 22);
        screenAccessor.craftmine$addRenderableWidget(unlocksButton);
    }
}
