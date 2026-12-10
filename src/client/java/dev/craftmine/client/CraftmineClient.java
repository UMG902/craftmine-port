package dev.craftmine.client;

import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.Minecraft;

public class CraftmineClient implements ClientModInitializer {
        @Override
        public void onInitializeClient() {
                // 26.4 renderer/model registrations happen in the corresponding
                // vanilla registry bootstrap methods (see the client mixins).
                // Task 31: the shared unlock-gating slot classes resolve the
                // unlock state through this client resolver (the client keeps
                // its unlock state on the ClientPacketListener, the fork kept
                // it on the Player).
                dev.craftmine.inventory.CraftmineUnlockGate.setClientResolver((player, holder) -> {
                        var connection = Minecraft.getInstance().getConnection();
                        return connection != null && ((dev.craftmine.duck.CraftmineClientUnlocksDuck) connection)
                                .craftmine$getUnlocks().isActive(holder);
                });
        }
}
