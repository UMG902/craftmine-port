/*
 * CraftMine client-side renderer and item-model registrations.
 *
 * Minecraft 26.4 moved these registrations into the built-in client
 * registries. The corresponding mixins call these helpers from the TAIL of
 * each vanilla bootstrap method, before the registries are frozen.
 */
package dev.craftmine.client;

import com.mojang.serialization.MapCodec;

import dev.craftmine.client.render.AngryGhastRenderer;
import dev.craftmine.client.render.GradeColor;
import dev.craftmine.client.render.MineIngredientModel;
import dev.craftmine.client.render.MineTravellingBlockEntityRenderer;
import dev.craftmine.client.render.MobTrophyRenderer;
import dev.craftmine.client.render.MobTrophySpecialRenderer;
import dev.craftmine.client.render.PetArmadilloRenderer;
import dev.craftmine.client.render.PetAxolotlRenderer;
import dev.craftmine.client.render.PetBeeRenderer;
import dev.craftmine.client.render.PetCatRenderer;
import dev.craftmine.client.render.PetChickenRenderer;
import dev.craftmine.client.render.PetCowRenderer;
import dev.craftmine.client.render.PetCreeperRenderer;
import dev.craftmine.client.render.PetFoxRenderer;
import dev.craftmine.client.render.PetFrogRenderer;
import dev.craftmine.client.render.PetMushroomCowRenderer;
import dev.craftmine.client.render.PetPolarBearRenderer;
import dev.craftmine.client.render.PetSlimeRenderer;
import dev.craftmine.client.render.PetTurtleRenderer;
import dev.craftmine.client.render.PetWolfRenderer;
import dev.craftmine.registry.CraftmineContent;
import net.minecraft.client.color.item.ItemTintSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.core.Registry;
import net.minecraft.core.WritableRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;

public final class CraftmineClientRenderers {
    private CraftmineClientRenderers() {
    }

    public static void registerEntityRenderers(WritableRegistry<EntityRendererProvider<?>> registry) {
        putEntityRenderer(registry, CraftmineContent.ANGRY_GHAST, AngryGhastRenderer::new);
        putEntityRenderer(registry, CraftmineContent.PET_ARMADILLO, PetArmadilloRenderer::new);
        putEntityRenderer(registry, CraftmineContent.PET_AXOLOTL, PetAxolotlRenderer::new);
        putEntityRenderer(registry, CraftmineContent.PET_BEE, PetBeeRenderer::new);
        putEntityRenderer(registry, CraftmineContent.PET_CAT, PetCatRenderer::new);
        putEntityRenderer(registry, CraftmineContent.PET_CHICKEN, PetChickenRenderer::new);
        putEntityRenderer(registry, CraftmineContent.PET_COW, PetCowRenderer::new);
        putEntityRenderer(registry, CraftmineContent.PET_CREEPER, PetCreeperRenderer::new);
        putEntityRenderer(registry, CraftmineContent.PET_FOX, PetFoxRenderer::new);
        putEntityRenderer(registry, CraftmineContent.PET_FROG, PetFrogRenderer::new);
        putEntityRenderer(registry, CraftmineContent.PET_MUSHROOM_COW, PetMushroomCowRenderer::new);
        putEntityRenderer(registry, CraftmineContent.PET_POLAR_BEAR, PetPolarBearRenderer::new);
        putEntityRenderer(registry, CraftmineContent.PET_SLIME, PetSlimeRenderer::new);
        putEntityRenderer(registry, CraftmineContent.PET_TURTLE, PetTurtleRenderer::new);
        putEntityRenderer(registry, CraftmineContent.PET_WOLF, PetWolfRenderer::new);
    }

    private static <T extends Entity> void putEntityRenderer(
        WritableRegistry<EntityRendererProvider<?>> registry,
        EntityType<T> entityType,
        EntityRendererProvider<T> provider
    ) {
        ResourceKey<EntityRendererProvider<?>> key = ResourceKey.create(
            ClientRegistries.ENTITY_RENDERER,
            BuiltInRegistries.ENTITY_TYPE.getKey(entityType)
        );
        Registry.register(registry, key, provider);
    }

    public static void registerBlockEntityRenderers(
        WritableRegistry<BlockEntityRendererProvider<?, ?>> registry
    ) {
        putBlockEntityRenderer(registry, CraftmineContent.MINE_TRAVELLING_BLOCK_ENTITY, MineTravellingBlockEntityRenderer::new);
        putBlockEntityRenderer(registry, CraftmineContent.MOB_TROPHY_BLOCK_ENTITY, MobTrophyRenderer::new);
    }

    private static <T extends BlockEntity, S extends BlockEntityRenderState> void putBlockEntityRenderer(
        WritableRegistry<BlockEntityRendererProvider<?, ?>> registry,
        BlockEntityType<T> blockEntityType,
        BlockEntityRendererProvider<T, S> provider
    ) {
        ResourceKey<BlockEntityRendererProvider<?, ?>> key = ResourceKey.create(
            ClientRegistries.BLOCK_ENTITY_RENDERER,
            BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(blockEntityType)
        );
        Registry.register(registry, key, provider);
    }

    public static void registerItemModels(
        WritableRegistry<MapCodec<? extends ItemModel.Unbaked>> registry
    ) {
        Registry.register(registry, Identifier.withDefaultNamespace("level_ingredient"), MineIngredientModel.Unbaked.MAP_CODEC);
    }

    public static void registerSpecialModels(
        WritableRegistry<MapCodec<? extends SpecialModelRenderer.Unbaked<?>>> registry
    ) {
        Registry.register(registry, Identifier.withDefaultNamespace("mob_trophy"), MobTrophySpecialRenderer.Unbaked.MAP_CODEC);
    }

    public static void registerItemTintSources(
        WritableRegistry<MapCodec<? extends ItemTintSource>> registry
    ) {
        Registry.register(registry, Identifier.withDefaultNamespace("grade"), GradeColor.MAP_CODEC);
    }
}
