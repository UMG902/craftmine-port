package dev.craftmine.registry;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.resources.Identifier;

/**
 * Central bootstrap for every craftmine registration.
 *
 * Registration windows (26.4 + fabric-api):
 * - PRIMARY: BuiltInRegistriesStaticMixin fires at the TAIL of
 *   BuiltInRegistries.bootStrap() - after vanilla's createContents populated
 *   the registries and while fabric-api's redirected freeze is still deferred
 *   (fabric re-invokes the wrapper after mod init to actually freeze). This is
 *   the sanctioned 26.4 fabric-api mod-registration window.
 * - SECONDARY (no fabric-api): BuiltInRegistriesMixin injects inside the
 *   builder's bootStrap() body right before freeze().
 * - FALLBACK: Craftmine.onInitialize re-checks sentinel entries and runs this
 *   method if they are absent; entrypoints still run before fabric's
 *   afterModInit freeze in every fabric environment.
 *
 * The completion guard makes all three triggers idempotent: exactly the first
 * invocation that reaches a writable window performs the registrations.
 *
 * Two fill phases are involved:
 * - this method (pre-freeze): vanilla-extended registries (attributes, memory
 *   modules, data components, content, sounds, triggers, presets) and the
 *   world-effect definitions needed by datapack JSON decode.
 * - after item components are bound (ReloadableServerResources
 *   .updateComponentsAndStaticRegistryTags): the craftmine-only registries'
 *   full entry fill (world effects stacks, player unlocks, special mines,
 *   events), because their static initializers build ItemStacks - impossible
 *   before 26.3 binds item components post-datapack-load.
 */
public final class CraftmineBootstrap {

    private static final Logger LOGGER = LoggerFactory.getLogger("CraftmineBootstrap");

    private static boolean bootstrapAllCompleted = false;
    private static boolean customRegistriesInitialized = false;
    private static boolean worldEffectsInitialized = false;

    private CraftmineBootstrap() {}

    /** Runs in the pre-freeze window (see class javadoc for the triggers). */
    public static void bootstrapAll() {
        if (bootstrapAllCompleted) {
            return;
        }
        long start = System.nanoTime();
        // Per-section try/catch: a failure in one section must still log
        // loudly and let the others register, instead of silently hanging or
        // half-booting without any trace in the user's log.
        section("CraftmineRegistries.registerRootRegistries", () -> {
            // craftmine registry OBJECTS must be known to the root
            // registry-of-registries pre-freeze (network holderRegistry lookups
            // resolve through RegistryLayer.STATIC_ACCESS = fromRegistryOfRegistries
            // (BuiltInRegistries.REGISTRY) - see CraftmineRegistries.registerRootRegistries)
            CraftmineRegistries.registerRootRegistries();
        });
        section("CraftmineAttributes.bootstrap", CraftmineAttributes::bootstrap);
        section("CraftmineMemoryModules.bootstrap", CraftmineMemoryModules::bootstrap);
        section("CraftmineActivities.boop", CraftmineActivities::boop);
        section("CraftmineDataComponents.bootstrap", CraftmineDataComponents::bootstrap);
        section("CraftmineContent.bootstrap", CraftmineContent::bootstrap);
        section("bootstrapWorldEffectsForDatapackDecode", CraftmineBootstrap::worldEffectsSection);
        section("CraftmineParticleTypes.bootstrap", CraftmineParticleTypes::bootstrap);
        section("CraftmineTriggers.bootstrap", CraftmineTriggers::bootstrap);
        section("CraftmineEntityPredicates.bootstrap", CraftmineEntityPredicates::bootstrap);
        section("CraftmineLootContextParamSets.bootstrap", CraftmineLootContextParamSets::bootstrap);
        section("CraftmineSoundEvents.bootstrap", () ->
            dev.craftmine.registry.CraftmineSoundEvents.bootstrap());
        section("CraftmineMultiNoisePresets.bootstrap", () ->
            dev.craftmine.level.biome.CraftmineMultiNoisePresets.bootstrap());

        bootstrapAllCompleted = true;
        logBootstrapSummary(start);
    }

    private static void worldEffectsSection() {
        // World effects are referenced by world_modifiers inside villager_trade
        // JSONs, which RegistryDataLoader decodes before the post-component hook.
        // Their static bootstrap only registers immutable definitions (item model
        // ids are resolved from registry keys); it does not construct effect stacks.
        // Register effects and sets now, but leave them unfrozen until the normal
        // custom-registry phase so tags and registry lifecycle remain intact.
        if (!worldEffectsInitialized) {
            worldEffectsInitialized = true;
            CraftmineRegistries.bootstrapWorldEffects();
        }
    }

    private interface SectionTask {
        void run() throws Exception;
    }

    private static void section(String name, SectionTask task) {
        try {
            task.run();
        } catch (Throwable t) {
            LOGGER.error("Craftmine bootstrap section '{}' FAILED - content from this " +
                "section will be missing at world creation (see stack trace)", name, t);
        }
    }

    /**
     * Verifiable post-conditions of bootstrapAll, logged as one line so a
     * broken registration window is visible in any user log without a debugger.
     */
    private static void logBootstrapSummary(long startNanos) {
        try {
            var sounds = net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT;
            var generators = net.minecraft.core.registries.BuiltInRegistries.CHUNK_GENERATOR;
            var featureTypes = net.minecraft.core.registries.BuiltInRegistries.FEATURE_TYPE;
            var structureTypes = net.minecraft.core.registries.BuiltInRegistries.STRUCTURE_TYPE;
            var root = net.minecraft.core.registries.BuiltInRegistries.REGISTRY;
            LOGGER.info("Craftmine: bootstrap verification - hub generator={} place_template={} mine_exit={} " +
                    "and_action={} endish preset={} world_effect registry in root={} craftmine registries in root={} ({} ms)",
                generators.keySet().contains(id("hub")),
                featureTypes.keySet().contains(id("place_template")),
                structureTypes.keySet().contains(id("mine_exit")),
                sounds.keySet().contains(Identifier.fromNamespaceAndPath("nothingtoseehere", "and_action")),
                dev.craftmine.level.biome.CraftmineMultiNoisePresets.isEndishRegistered(),
                root.keySet().contains(CraftmineRegistries.WORLD_EFFECT_KEY.identifier()),
                root.keySet().stream().filter(k -> CraftmineRegistries.isCraftmineRootRegistryId(k)).count(),
                (System.nanoTime() - startNanos) / 1_000_000);
        } catch (Throwable t) {
            LOGGER.error("Craftmine: bootstrap verification logging failed", t);
        }
    }

    private static Identifier id(String path) {
        return Identifier.withDefaultNamespace(path);
    }

    /**
     * Runs once components are bound, from ReloadableServerResourcesMixin.
     * updateComponentsAndStaticRegistryTags() is also invoked on /reload,
     * so this is idempotent.
     */
    public static void bootstrapCustomRegistries() {
        if (customRegistriesInitialized) {
            return;
        }
        customRegistriesInitialized = true;
        // craftmine-only registries: world effects, player unlocks, special mines, events
        CraftmineRegistries.bootstrap();
        // vanilla-namespace pet sound instances (26.3 binds registry holders at
        // freeze, so id->instance lookups only work from this post-freeze point on)
        dev.craftmine.registry.CraftmineSoundEvents.resolveVanillaInstances();
    }

    /**
     * True once the deferred custom-registry fill has happened (or started).
     * MappedRegistryMixin keys its freeze-cancel on this: while false, vanilla
     * BuiltInRegistries.freeze() must skip the (still entry-less) craftmine
     * registries; once true, freeze() must go through so they end up frozen AND
     * tag-bound (freeze is vanilla's tag binder - registries without datapack
     * tag files are only ever bound there, and the configuration-phase
     * TagNetworkSerialization.serializeTagsToNetwork throws "Tags not bound"
     * on any registry whose TagSet was never bound).
     */
    public static boolean isCustomRegistriesInitialized() {
        return customRegistriesInitialized;
    }

    /** True after the world-effect entries have been registered during vanilla bootstrap. */
    public static boolean areWorldEffectsInitialized() {
        return worldEffectsInitialized;
    }

    /** True once bootstrapAll has completed in any window. */
    public static boolean isBootstrapAllCompleted() {
        return bootstrapAllCompleted;
    }
}
