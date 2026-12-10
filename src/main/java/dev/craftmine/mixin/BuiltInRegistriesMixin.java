package dev.craftmine.mixin;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.core.WritableRegistry;
import net.minecraft.core.registries.BuiltinRegistryBuilder;
import net.minecraft.core.registries.Registries;

/**
 * SECONDARY registration trigger (fabric-api-less environments only).
 *
 * 26.4 moved built-in registry population and freezing into
 * BuiltinRegistryBuilder.bootStrap() (createContents -> freeze -> validate),
 * and the mod originally registered all content here, right before freeze().
 *
 * With fabric-api present this injection is DEAD CODE: fabric-registry-sync
 * @Redirects the BuiltinRegistryBuilder.bootStrap() CALL inside
 * BuiltInRegistries.bootStrap() (first call = createContents only, later call
 * = freeze), so the builder's bootStrap() method body never executes at all.
 * Registration in fabric environments is handled by BuiltInRegistriesStaticMixin
 * (TAIL of the static wrapper) instead. This handler remains as the fallback
 * for environments where fabric-api's registry-sync is absent and vanilla's
 * original flow runs; CraftmineBootstrap's completion guard makes the two
 * triggers mutually exclusive.
 *
 * The craftmine-only client-root pass is skipped via the key check below
 * (content belongs in the common root's registries; the check is irrelevant
 * for the static-wrapper trigger, which has no builder instance in scope).
 */
@Mixin(BuiltinRegistryBuilder.class)
public abstract class BuiltInRegistriesMixin {

    @Shadow @Final
    private WritableRegistry<WritableRegistry<?>> registry;

    @Inject(
        method = "bootStrap",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/core/registries/BuiltinRegistryBuilder;freeze()V"
        )
    )
    private void craftmine$registerContent(CallbackInfo ci) {
        // BuiltinRegistryBuilder is shared by the common and client registry
        // roots in 26.4 (both roots carry the identifier minecraft:root, so
        // this check alone does not deduplicate - the completion guard in
        // CraftmineBootstrap does). Keep it to skip registrations that would
        // target the client-only registry set in exotic no-fabric setups.
        if (this.registry.key().identifier().equals(Registries.ROOT_REGISTRY_NAME)) {
            dev.craftmine.registry.CraftmineBootstrap.bootstrapAll();
        }
    }

    /**
     * validate()'s per-registry lambda logs "Registry X was empty after loading"
     * for the craftmine registries - they are INTENTIONALLY empty at boot because
     * their entry fill is deferred to post-datapack-load. Skip the whole
     * per-registry check for them (they are not DefaultedRegistries either, so
     * nothing else in the lambda applies).
     */
    @Inject(
        method = "lambda$validate$0",
        at = @At("HEAD"),
        cancellable = true
    )
    private static void craftmine$skipEmptyLogForDeferredRegistries(net.minecraft.core.Registry<?> root,
                                                                    net.minecraft.core.Registry<?> registry,
                                                                    CallbackInfo ci) {
        if (dev.craftmine.registry.CraftmineRegistries.isDeferredFillRegistry(registry)) {
            ci.cancel();
        }
    }
}
