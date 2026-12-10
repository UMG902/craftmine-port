/*
 * Ported from 25w14craftmine. Flat grid world generator ("mine" dimensions).
 * Adapted to the 26.4 ChunkTerrainBuilder pipeline; the explicit grid block
 * is retained separately because NoiseGeneratorSettings no longer has a
 * defaultBlock component.
 */
package dev.craftmine.worldgen;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.ChunkTerrainBuilder;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.level.levelgen.Beardifier;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;

public class GridChunkGenerator
extends ChunkGenerator {
    public static final MapCodec<GridChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
        BiomeSource.CODEC.fieldOf("biome_source").forGetter(generator -> generator.biomeSource),
        NoiseGeneratorSettings.CODEC.fieldOf("settings").forGetter(generator -> generator.settings),
        BlockState.CODEC.optionalFieldOf("grid_block", Blocks.STONE.defaultBlockState()).forGetter(generator -> generator.gridBlock),
        Codec.INT.fieldOf("spacing").forGetter(generator -> generator.spacing),
        Codec.INT.fieldOf("width").forGetter(generator -> generator.width),
        Codec.INT.fieldOf("y").forGetter(generator -> generator.y),
        Codec.BOOL.fieldOf("lines").forGetter(generator -> generator.lines)
    ).apply(instance, instance.stable(GridChunkGenerator::new)));
    private final Holder<NoiseGeneratorSettings> settings;
    private final BlockState gridBlock;
    private final int spacing;
    private final int width;
    private final int y;
    private final boolean lines;

    public GridChunkGenerator(BiomeSource biomeSource, Holder<NoiseGeneratorSettings> holder, BlockState gridBlock, int n, int n2, int n3, boolean bl) {
        super(biomeSource);
        this.settings = holder;
        this.gridBlock = gridBlock;
        this.spacing = n;
        this.width = n2;
        this.y = n3;
        this.lines = bl;
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    public NoiseGeneratorSettings getNoiseGeneratorSettings() {
        return this.settings.value();
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion worldGenRegion) {
    }

    @Override
    public int getGenDepth() {
        return 384;
    }

    @Override
    public CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess chunkAccess, Blender blender, RandomState randomState, StructureManager structureManager, WorldGenRegion worldGenRegion, Set<Holder<Biome>> biomes) {
        NoiseGeneratorSettings settings = this.settings.value();
        NoiseSettings noiseSettings = settings.noiseSettings().clampToHeightAccessor(chunkAccess.getHeightAccessorForGeneration());
        DensityVolume volume = new DensityVolume(
                16,
                noiseSettings.height(),
                16,
                chunkAccess.getPos().getMinBlockX(),
                noiseSettings.minY(),
                chunkAccess.getPos().getMinBlockZ());

        ContextMap.Builder samplerFields = ContextMap.builder()
                .set(Beardifier.CONTEXT_KEY, Beardifier.forStructuresInChunk(structureManager, chunkAccess.getPos()));
        if (!blender.isEmpty()) {
            Blender.OutputBuffer blending = blender.blendOffsetAndFactor(volume);
            samplerFields.set(Blender.CONTEXT_KEY, blender)
                    .set(Blender.ALPHA_KEY, blending.createAlphaSampler())
                    .set(Blender.OFFSET_KEY, blending.createOffsetSampler());
        }

        try (NoiseChunk noiseChunk = new NoiseChunk(
                randomState,
                volume,
                samplerFields.build(),
                settings.noiseRouter().finalDensity(),
                settings.aquifers().orElse(null),
                (x, y, z) -> new Aquifer.FluidStatus(-64, Blocks.AIR.defaultBlockState()))) {
            Climate.Sampler climateSampler = settings.noiseRouter().createClimateSampler(noiseChunk.cachingSamplers());
            BiomeResolver biomeResolver = this.biomeSource.createResolver(climateSampler)::getNoiseBiome;

            // 26.4 folds the old surface-building step into ChunkTerrainBuilder.
            // Build the terrain first, then lay the generator's deliberately
            // flat grid over it so the grid layout remains the source of truth.
            new ChunkTerrainBuilder(
                    randomState,
                    noiseChunk.cachingSamplers(),
                    noiseChunk.volumeWithBlocks(),
                    settings.materialRule().value(),
                    biomeResolver,
                    biomes).fillChunk(chunkAccess, noiseChunk, null);
        }

        BlockPos.MutableBlockPos mutableBlockPos = new BlockPos.MutableBlockPos();
        Heightmap oceanFloor = chunkAccess.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        Heightmap worldSurface = chunkAccess.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        for (int x = 0; x < 16; ++x) {
            for (int z = 0; z < 16; ++z) {
                if (!this.isSolid(x, z)) continue;
                chunkAccess.setBlockState(mutableBlockPos.set(x, this.y, z), this.gridBlock);
                oceanFloor.update(x, this.y, z, this.gridBlock);
                worldSurface.update(x, this.y, z, this.gridBlock);
            }
        }
        return CompletableFuture.completedFuture(chunkAccess);
    }

    private boolean isSolid(int n, int n2) {
        boolean bl;
        boolean bl2 = n % this.spacing < this.width;
        boolean bl3 = bl = n2 % this.spacing < this.width;
        return this.lines ? bl2 || bl : bl2 && bl;
    }

    @Override
    public int getSeaLevel() {
        return -63;
    }

    @Override
    public int getMinY() {
        return -64;
    }

    // 26.4 removed ChunkGenerator.getBaseHeight; height queries go through getBaseColumn.
    @Override
    public NoiseColumn getBaseColumn(int n, int n2, LevelHeightAccessor levelHeightAccessor, RandomState randomState) {
        NoiseColumn noiseColumn = new NoiseColumn(this.getMinY(), this.getGenDepth());
        if (this.isSolid(n, n2)) {
            // 26.4's NoiseColumn.setSolid(int) takes an ABSOLUTE world Y: it
            // subtracts minBlockY internally (verified in the 26.4 bytecode).
            noiseColumn.setSolid(this.y);
        }
        return noiseColumn;
    }

    @Override
    public void addDebugScreenInfo(java.util.function.BiConsumer<String, String> output, RandomState randomState, BlockPos blockPos, net.minecraft.world.level.levelgen.densityfunction.SamplerContext samplerContext) {
    }
}
