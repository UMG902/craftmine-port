package dev.craftmine.mixin;

import dev.craftmine.level.biome.CraftmineBiomeCopies;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Task 63 (FT-6 campsites in mines): 26.4 moved the structure-placement
 * helper from ChunkGenerator.tryGenerateStructure to the static
 * StructureSet.tryGenerateStructure method. Keep the same biome-set redirect
 * at the new call site so copied mine biomes continue to pass structure tests.
 */
@Mixin(StructureSet.class)
public abstract class StructureSetMixin {
    @Redirect(
        method = "tryGenerateStructure",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/structure/Structure;biomes()Lnet/minecraft/core/HolderSet;"
        )
    )
    private static HolderSet<Biome> craftmine$copyAwareBiomes(
        Structure structure,
        Holder<Structure> structureHolder,
        ChunkGenerator generator
    ) {
        return CraftmineBiomeCopies.copyAware(structure, generator.getBiomeSource());
    }
}
