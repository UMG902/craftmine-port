package dev.craftmine;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Craftmine implements ModInitializer {
        public static final String MOD_ID = "craftmine";
        public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

        /** One-shot diagnostic flag: Player Unlocks screen was opened via the keybind. */
        public static boolean craftmineLoggedKeyOpen = false;

        /** Bump on every delivered build so users can verify which jar actually runs. */
        public static final String BUILD_TAG = "1.0.0+26.4.3-bootstrapfix (2026-12-10)";

        @Override
        public void onInitialize() {
                LOGGER.info("Craftmine initializing... (build {})", BUILD_TAG);
                // Load the config now (creates config/craftmine.properties on first launch).
                dev.craftmine.CraftmineConfig.init();

                // FALLBACK REGISTRATION WINDOW.
                //
                // Primary/secondary triggers are the BuiltInRegistries(Static) mixins
                // (see CraftmineBootstrap). If BOTH of them failed to fire in some
                // environment, the sentinel entries below would be missing here -
                // and fabric-api still has NOT frozen the registries at this point
                // (its freeze happens later, in Minecraft.<init> "afterModInit" on
                // the client and Main.main "afterModInit" on the dedicated server),
                // so registering now is still legal. If the registries were already
                // frozen by an unexpected environment, the per-section catches in
                // bootstrapAll log the failure loudly instead of hanging silently
                // at world creation.
                if (!dev.craftmine.registry.CraftmineBootstrap.isBootstrapAllCompleted()) {
                        LOGGER.warn("Craftmine: bootstrap mixins did not register content - " +
                                "falling back to entrypoint-time registration (pre-freeze window)");
                        dev.craftmine.registry.CraftmineBootstrap.bootstrapAll();
                }

                LOGGER.info("Craftmine initialized.");
        }
}
