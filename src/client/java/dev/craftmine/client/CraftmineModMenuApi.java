package dev.craftmine.client;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.craftmine.client.screen.CraftmineConfigScreen;

/**
 * Mod Menu hook: the config button on Craftmine's entry opens the in-game editor.
 * Loaded only by Mod Menu (the "modmenu" entrypoint), so the mod works without it.
 */
public final class CraftmineModMenuApi implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return parent -> new CraftmineConfigScreen(parent);
    }
}
