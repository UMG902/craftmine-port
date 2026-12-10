package dev.craftmine.mixin;

import java.util.Map;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.craftmine.client.render.MineTravelParticle;
import dev.craftmine.registry.CraftmineParticleTypes;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleResources;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.Registry;
import net.minecraft.core.WritableRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

/**
 * Adds the existing mine-travel provider to 26.4's client particle-provider
 * registry. 26.4 moved particle bootstrap to a static registry bootstrap and
 * changed provider lookup from numeric particle IDs to ResourceKeys.
 */
@Mixin(ParticleResources.class)
public abstract class ParticleResourcesMixin {

    @Shadow @Final
    private static Map<ResourceKey<ParticleProvider<?>>, ?> SPRITE_SETS;

    @Inject(method = "bootstrap", at = @At("TAIL"))
    private static void craftmine$registerMineTravel(
        WritableRegistry<ParticleProvider<?>> providers,
        CallbackInfo ci
    ) {
        var particleType = CraftmineParticleTypes.MINE_TRAVEL;
        Identifier particleId = BuiltInRegistries.PARTICLE_TYPE.getKey(particleType);
        ResourceKey<ParticleProvider<?>> providerKey = ResourceKey.create(
            ClientRegistries.PARTICLE_PROVIDER,
            particleId
        );
        SpriteSet spriteSet = craftmine$newMutableSpriteSet();

        // MutableSpriteSet is private, so shadow the map with a wildcard and
        // perform the one erased-value insertion that vanilla's register()
        // helper performs.
        ((Map<ResourceKey<ParticleProvider<?>>, Object>) (Map<?, ?>) SPRITE_SETS)
            .put(providerKey, spriteSet);
        Registry.register(providers, providerKey, new MineTravelParticle.Provider(spriteSet));
    }

    /** MutableSpriteSet is private; construct it just as ParticleResources.register does. */
    private static SpriteSet craftmine$newMutableSpriteSet() {
        try {
            // Resolve the nested implementation through ParticleResources.class
            // rather than a hard-coded binary name: Loom remaps class symbols,
            // but not String literals, so Class.forName("...$MutableSpriteSet")
            // would fail in a remapped production game.
            for (Class<?> nested : ParticleResources.class.getDeclaredClasses()) {
                if (!SpriteSet.class.isAssignableFrom(nested)) {
                    continue;
                }
                var ctor = nested.getDeclaredConstructor();
                ctor.setAccessible(true);
                return (SpriteSet) ctor.newInstance();
            }
            throw new IllegalStateException("No nested SpriteSet implementation found in ParticleResources");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot instantiate ParticleResources sprite set", e);
        }
    }
}
