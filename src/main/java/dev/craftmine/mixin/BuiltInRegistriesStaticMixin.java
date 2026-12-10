package dev.craftmine.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.registries.BuiltInRegistries;

/**
 * PRIMARY 26.4+fabric-api registration trigger.
 *
 * Fabric's registry-sync rewrites the 26.4 bootstrap choreography: inside
 * BuiltInRegistries.bootStrap() the call to BuiltinRegistryBuilder.bootStrap()
 * is @Redirect-ed (fabric-registry-sync-v0 BuiltInRegistriesMixin). The
 * redirected handler runs the builder's createContents() on the FIRST call but
 * SKIPS its body - so a mixin injecting INTO BuiltinRegistryBuilder.bootStrap()
 * (our old BuiltInRegistriesMixin) is dead code in every fabric-api
 * environment, and its handler never runs. That is exactly why every
 * bootstrapAll()-registered entry (minecraft:hub / place_template /
 * mine_exit, nothingtoseehere sounds, world effects, endish preset) was
 * missing at world creation on the 95-mod SKLauncher instance while the
 * clinit-registered blocks/items still worked.
 *
 * Fabric DELAYS the actual freeze of the common root: it re-invokes
 * BuiltInRegistries.bootStrap() later (client: fabric client MinecraftMixin
 * "afterModInit" inside Minecraft.<init>; dedicated server: registry-sync
 * MainMixin "afterModInit" inside Main.main), and only that second invocation
 * takes the redirect's freeze() branch. So after the FIRST
 * BuiltInRegistries.bootStrap() call (from net.minecraft.server.Bootstrap) the
 * registries are fully populated with vanilla content but NOT yet frozen -
 * which is the sanctioned 26.4 fabric-api mod-registration window.
 *
 * Injecting at the TAIL of the static wrapper therefore fires in every fabric
 * environment (the wrapper body itself still executes - only its inner call is
 * redirected), at a point where vanilla content exists and all registries are
 * still writable. CraftmineBootstrap.bootstrapAll() is guarded and idempotent,
 * so the later freeze-triggering re-invocation is a no-op here.
 *
 * In a hypothetical fabric-api-less environment the old
 * BuiltInRegistriesMixin (inject inside the builder's bootStrap body, before
 * freeze()) still covers registration; the shared completion guard makes the
 * two triggers complementary instead of conflicting (the wrapper TAIL fires
 * after that freeze and skips via the guard).
 */
@Mixin(BuiltInRegistries.class)
public abstract class BuiltInRegistriesStaticMixin {

    @Inject(method = "bootStrap", at = @At("TAIL"))
    private static void craftmine$registerContentAtWrapperTail(CallbackInfo ci) {
        dev.craftmine.registry.CraftmineBootstrap.bootstrapAll();
    }
}
