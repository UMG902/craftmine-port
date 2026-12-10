package dev.craftmine.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.core.registries.BuiltInClientRegistries;

/**
 * Client-root twin of BuiltInRegistriesStaticMixin (belt and suspenders).
 *
 * Fabric's registry-sync ALSO redirects the BuiltinRegistryBuilder.bootStrap()
 * call inside BuiltInClientRegistries.bootStrap() (client BuiltInClientRegistriesMixin,
 * same first-call=createContents / later-call=freeze dance). Under normal
 * ordering the common-root wrapper TAIL (BuiltInRegistriesStaticMixin) already
 * ran registration during net.minecraft.server.Bootstrap, long before this
 * client wrapper is invoked from ClientBootstrap - and the shared completion
 * guard makes this handler a no-op then.
 *
 * Its purpose is pure robustness: if any environment ever runs
 * ClientBootstrap before/without the common-root wrapper call (or freezes the
 * common root at an unexpected point), registration still happens here while
 * the common-root registries are unfrozen, instead of silently never happening.
 * Registered in the client mixins section: BuiltInClientRegistries does not
 * exist on the dedicated server.
 */
@Mixin(BuiltInClientRegistries.class)
public abstract class BuiltInClientRegistriesStaticMixin {

    @Inject(method = "bootStrap", at = @At("TAIL"))
    private static void craftmine$registerContentAtClientWrapperTail(CallbackInfo ci) {
        dev.craftmine.registry.CraftmineBootstrap.bootstrapAll();
    }
}
