/*
 * Craftmine SkyWindows - the 26.4 implementation of the snapshot's sky_block
 * pass (the "window" surfaces: minecraft:sky, the shimmering door and the
 * dimension control block).
 *
 * Design goals, in order:
 *
 *  1. SNAPSHOT-FAITHFUL CONTENT. In 25w14craftmine the sky_block surface is a
 *     real chunk-mesh RenderType listed FIRST among the chunk layers - before
 *     solid terrain - and its shader samples the color target as it was at
 *     that moment: sky only, no terrain. On 26.4 vanilla renders exactly that
 *     state into a dedicated internal target every frame: the "sky" frame
 *     graph pass fills {@code LevelTargetBundle.sky} with the pure sky (clear
 *     color / skybox / code rain - no terrain). The window pass samples that
 *     target as Sampler1, so the window content is the true sky-only state,
 *     temporally stable (no flicker) and identical to the snapshot's look.
 *
 *  2. 26.4-NATIVE PLACEMENT. On 26.4 the sky no longer sits in the main
 *     target before the main pass: the main pass clears depth+color,
 *     re-renders the sky into main via SkyRenderer.render, and then draws
 *     terrain. Any pre-main geometry is wiped by that clear, and a pre-main
 *     copy of main is stale last-frame content (the previous port sampled
 *     that - which read as x-ray: "the sky block shows what is behind it").
 *     This implementation instead registers its pass at addMainPass TAIL
 *     (LevelRendererMixin), i.e. AFTER the main pass and BEFORE the post
 *     chains. Depth testing against main's finished depth buffer restores the
 *     snapshot's occlusion: terrain in front of a window depth-rejects the
 *     window fragment; the opaque window output overwrites the terrain behind
 *     it ("nothing renders behind a sky wall").
 *
 *  3. NO FEEDBACK LOOP. The windows write main and sample targets.sky - two
 *     different targets - so no aux blit pass is needed on 26.4 and the pass
 *     never reads what it writes.
 *
 *  The window shader itself (core/sky_block.*) and the pipeline layout are
 *  the original 25w14craftmine snapshot's (Mojang's own assets), ported to
 *  the 26.4 renderpearl API in SkyBlockPipelines.
 * Data flow:
 *   - Chunks in view distance are scanned once per level for the three block
 *     types (lazy, cached per ClientLevel).
 *   - ClientLevelMixin.sendBlockUpdated adds/removes single positions
 *     incrementally; ClientPacketListenerMixin invalidates a chunk when its
 *     full data (re)arrives or is forgotten. Any change re-tessellates that
 *     chunk before the next draw.
 *   - Tessellation: ModelBlockRenderer.tesselateBlock -> BlockQuadOutput ->
 *     BufferBuilder.putBlockBakedQuad (BLOCK vertex format) -> MeshData ->
 *     one GpuBuffer per chunk (GpuBuffer.Usage.VERTEX).
 *   - Draw: one RenderPass.Draw per chunk with its own DynamicTransforms
 *     (ModelOffset = chunkOrigin - camera, scrolling glint matrix), the
 *     shared sequential quad index buffer, pipeline = SkyBlockPipelines.
 *     SKY_BLOCK, Sampler0 = block atlas, Sampler1 = vanilla sky target,
 *     Sampler2 = enchanted glint.
 */
package dev.craftmine.client.render;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;

import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.blaze3d.framegraph.FramePass;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.RenderTargetDescriptor;
import com.mojang.blaze3d.resource.ResourceHandle;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DynamicGpuData;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.block.BlockModelLighter;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.block.state.BlockState;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import dev.craftmine.registry.CraftmineContent;

public final class SkyWindowRenderer {

        private static final boolean DEBUG = java.lang.Boolean.getBoolean("craftmine.debug.skyWindows");
        private static final org.slf4j.Logger LOGGER =
                com.mojang.logging.LogUtils.getLogger();

        public static final Identifier GLINT_TEXTURE =
                net.minecraft.client.renderer.feature.ItemFeatureRenderer.ENCHANTED_GLINT_ARMOR;

        private static final SkyWindowRenderer INSTANCE = new SkyWindowRenderer();

        public static SkyWindowRenderer get() {
                return INSTANCE;
        }

        private SkyWindowRenderer() {
        }

        /** A per-chunk indexed draw in 26.4's explicit vertex/index-buffer API. */
        private record WindowDraw(GpuBuffer vertexBuffer, int indexCount, int transformIndex) {
        }

        /** Per-chunk collected geometry. */
        private static final class ChunkWindows {
                final LongSet positions = new LongOpenHashSet();
                boolean scanned;
                boolean meshDirty;
                GpuBuffer vertexBuffer;
                int indexCount;
        }

        /**
         * Own 32-bit sequential quad index buffer. The vanilla shared one
         * ({@code RenderSystem.getSharedSequentialQuad}) indexes vertices with
         * 16-bit shorts - max vertex id 65535 (16k quads) - while a hub chunk's
         * window mesh easily reaches 30k+ quads (124k vertices): everything
         * past the 16k-th quad then indexes wrapped/garbage vertices and
         * silently vanishes from the draw (the missing door + wall regions).
         * This buffer holds the same [0,1,2,2,3,0] quad pattern but as 32-bit
         * ints, grown on demand.
         */
        private GpuBuffer quadIndexBuffer;
        private int quadIndexBufferQuads;

        private ClientLevel level;
        private int lastLoggedSky = -1;
        private int lastLoggedDoor = -1;
        private int lastLoggedCtrl = -1;
        private int probeFrames;
        private boolean drawLogged;
        private boolean drawCountsLogged;
        private boolean fallbackLogged;
        private final Long2ObjectOpenHashMap<ChunkWindows> chunks = new Long2ObjectOpenHashMap<>();

        /** Tessellation scratch - render thread only, like all of this class. */
        private ByteBufferBuilder byteBufferBuilder;
        private ModelBlockRenderer modelBlockRenderer;

        // ------------------------------------------------------------------
        // World-driven cache maintenance (called from client mixins, render
        // thread).
        // ------------------------------------------------------------------

        public void onLevelChanged(ClientLevel newLevel) {
                if (this.level == newLevel) {
                        return;
                }
                this.clear();
                this.level = newLevel;
        }

        private void clear() {
                for (ChunkWindows chunk : this.chunks.values()) {
                        this.closeChunk(chunk);
                }
                this.chunks.clear();
                if (this.quadIndexBuffer != null) {
                        this.quadIndexBuffer.close();
                        this.quadIndexBuffer = null;
                        this.quadIndexBufferQuads = 0;
                }
        }

        private void closeChunk(ChunkWindows chunk) {
                if (chunk.vertexBuffer != null) {
                        chunk.vertexBuffer.close();
                        chunk.vertexBuffer = null;
                }
                chunk.indexCount = 0;
        }

        /** A single block changed somewhere in the client level. */
        public void onBlockUpdated(BlockPos pos, BlockState oldState, BlockState newState) {
                if (this.level == null) {
                        return;
                }
                boolean oldIsWindow = isWindowBlock(oldState);
                boolean newIsWindow = isWindowBlock(newState);
                if (!oldIsWindow && !newIsWindow) {
                        return;
                }
                long chunkKey = ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4);
                ChunkWindows chunk = this.chunks.get(chunkKey);
                if (chunk == null) {
                        chunk = new ChunkWindows();
                        this.chunks.put(chunkKey, chunk);
                }
                if (oldIsWindow) {
                        chunk.positions.remove(pos.asLong());
                }
                if (newIsWindow) {
                        chunk.positions.add(pos.asLong());
                }
                chunk.meshDirty = true;
        }

        /** A chunk's full data arrived (fresh or replaced) - rescan it. */
        public void onChunkReload(int chunkX, int chunkZ) {
                if (this.level == null) {
                        return;
                }
                ChunkWindows chunk = this.chunks.remove(ChunkPos.pack(chunkX, chunkZ));
                if (chunk != null) {
                        this.closeChunk(chunk);
                }
        }

        private static boolean isWindowBlock(BlockState state) {
                return state.is(CraftmineContent.SKY) || state.is(CraftmineContent.SHIMMERING_DOOR)
                        || state.is(CraftmineContent.DIMENSION_CONTROL);
        }

        // ------------------------------------------------------------------
        // Frame entry point (from LevelRendererMixin, at addMainPass TAIL, so
        // the window pass executes after the main pass - terrain, features and
        // translucent compositing - and before the post chains; see the class
        // comment for why the 26.3 "between sky and main" slot is unusable on
        // 26.4).
        // ------------------------------------------------------------------

        public void registerPass(FrameGraphBuilder frame, LevelTargetBundle targets,
                LevelRenderState levelRenderState, GpuBufferSlice fogBuffer, SkyRenderer skyRenderer) {
                if (java.lang.Boolean.getBoolean("craftmine.disableSkyWindows")) {
                        return;
                }
                Minecraft minecraft = Minecraft.getInstance();
                this.onLevelChanged(minecraft.level);
                if (this.level == null) {
                        return;
                }

                this.scanAndTessellate();
                int buffers = 0;
                int totalIndices = 0;
                for (Long2ObjectMap.Entry<ChunkWindows> entry : this.chunks.long2ObjectEntrySet()) {
                        if (entry.getValue().indexCount > 0) {
                                buffers++;
                                totalIndices += entry.getValue().indexCount;
                        }
                }
                if (DEBUG) {
                        LOGGER.info("[skywindows] frame: chunks={} buffersWithGeometry={} totalIndices={}",
                                this.chunks.size(), buffers, totalIndices);
                }
                if (!this.hasGeometry()) {
                        if (DEBUG) {
                                LOGGER.info("[skywindows] no window geometry - pass NOT registered");
                        }
                        return;
                }
                if (DEBUG) {
                        LOGGER.info("[skywindows] registering craftmine_sky_windows pass (after main)");
                }

                FramePass windowPass = frame.addPass("craftmine_sky_windows");
                targets.main = windowPass.readsAndWrites(targets.main);

                // The sky-only content the windows show. With the default
                // "improved fog" option, vanilla's own "sky" pass fills
                // targets.sky with the pure sky (clear color / skybox / code
                // rain, no terrain) every frame; the declared read orders this
                // pass after it and keeps the sky target alive for it.
                //
                // With improved fog DISABLED vanilla never creates or fills
                // targets.sky (LevelRenderer only allocates it under
                // optionsRenderState.improvedFog) - the sky is instead rendered
                // straight into main at the head of the main pass and
                // immediately overdrawn by terrain, so sampling it would give
                // the x-ray look again. In that case fill an internal aux
                // target with the pure sky ourselves (a mirror of vanilla's
                // addSkyPass, through the same SkyRenderer - so the Dimension
                // Control custom skies drawn by SkyRendererMixin land in it
                // too) and sample that.
                ResourceHandle<RenderTarget> skySource = targets.sky;
                // Mirror vanilla: targets.sky exists ONLY when the improved
                // fog option is on (LevelRenderer allocates + fills it under
                // optionsRenderState.improvedFog, which Options copies from
                // this very OptionInstance every frame). Note the invalid
                // handle THROWS on get() - never dereference it, always
                // branch on the option.
                if (!minecraft.options.improvedFog().get()) {
                        RenderTarget mainAtRegistration = (RenderTarget) targets.main.get();
                        ResourceHandle<RenderTarget> aux = frame.createInternal("craftmine_sky_aux",
                                new RenderTargetDescriptor(mainAtRegistration.width, mainAtRegistration.height,
                                        new RenderTargetDescriptor.TextureProperties(null, GpuFormat.RGBA8_UNORM), null));
                        FramePass fillPass = frame.addPass("craftmine_sky_fill");
                        final ResourceHandle<RenderTarget> auxFinal = fillPass.readsAndWrites(aux);
                        fillPass.executes(() -> this.executeSkyFillPass(auxFinal, levelRenderState, fogBuffer, skyRenderer));
                        skySource = auxFinal;
                        if (!this.fallbackLogged) {
                                this.fallbackLogged = true;
                                LOGGER.info("[skywindows] improved fog disabled - sampling own craftmine_sky_fill aux target");
                        }
                }
                final ResourceHandle<RenderTarget> skyHandle = skySource;
                windowPass.reads(skyHandle);
                windowPass.executes(() -> this.executeWindowPass(targets, levelRenderState, skyHandle));
        }

        private boolean hasGeometry() {
                for (ChunkWindows chunk : this.chunks.values()) {
                        if (chunk.indexCount > 0) {
                                return true;
                        }
                }
                return false;
        }

        // ------------------------------------------------------------------
        // Scan + tessellate.
        // ------------------------------------------------------------------

        private void scanAndTessellate() {
                Minecraft minecraft = Minecraft.getInstance();
                ClientLevel clientLevel = this.level;
                if (minecraft.player == null) {
                        return;
                }
                if (DEBUG) {
                        int sky = 0, door = 0, ctrl = 0, missing = 0;
                        for (Long2ObjectMap.Entry<ChunkWindows> entry : this.chunks.long2ObjectEntrySet()) {
                                for (long packedPos : entry.getValue().positions) {
                                        BlockState st = clientLevel.getBlockState(BlockPos.of(packedPos));
                                        if (st.is(CraftmineContent.SKY)) sky++;
                                        else if (st.is(CraftmineContent.SHIMMERING_DOOR)) door++;
                                        else if (st.is(CraftmineContent.DIMENSION_CONTROL)) ctrl++;
                                        else missing++;
                                }
                        }
                        if (sky != this.lastLoggedSky || door != this.lastLoggedDoor || ctrl != this.lastLoggedCtrl) {
                                LOGGER.info("[skywindows] scan report: sky={} door={} dimensionControl={} stale={}",
                                        sky, door, ctrl, missing);
                                this.lastLoggedSky = sky;
                                this.lastLoggedDoor = door;
                                this.lastLoggedCtrl = ctrl;
                        }
                        if (this.probeFrames < 400) {
                                this.probeFrames++;
                                if (this.probeFrames % 40 == 0) {
                                        int px = minecraft.player.blockPosition().getX();
                                        int py = minecraft.player.blockPosition().getY();
                                        int pz = minecraft.player.blockPosition().getZ();
                                        StringBuilder sb = new StringBuilder("[skywindows] probe (player=" + px + "," + py + "," + pz + "): ");
                                        int[][] probes = {{0, 1, 8}, {16, 1, 8}, {13, 0, 8}, {13, 1, 8}, {13, 2, 8},
                                                {px, py, pz}, {px, py - 1, pz}, {0, 1, 0}, {16, 5, 8}, {13, 9, 8}};
                                        for (int[] p : probes) {
                                                BlockState st = clientLevel.getBlockState(new BlockPos(p[0], p[1], p[2]));
                                                sb.append(p[0]).append(',').append(p[1]).append(',').append(p[2])
                                                        .append('=').append(st.getBlock().getName().getString()).append("  ");
                                        }
                                        LOGGER.info("{}", sb.toString());
                                }
                        }
                }
                int viewDistance = minecraft.options.renderDistance().get();
                int centerChunkX = minecraft.player.blockPosition().getX() >> 4;
                int centerChunkZ = minecraft.player.blockPosition().getZ() >> 4;

                // 1) scan chunks that entered the view distance (lazy, once per
                // level entry per chunk)
                for (int dx = -viewDistance; dx <= viewDistance; dx++) {
                        for (int dz = -viewDistance; dz <= viewDistance; dz++) {
                                int chunkX = centerChunkX + dx;
                                int chunkZ = centerChunkZ + dz;
                                long chunkKey = ChunkPos.pack(chunkX, chunkZ);
                                ChunkWindows chunk = this.chunks.get(chunkKey);
                                if (chunk == null) {
                                        chunk = new ChunkWindows();
                                        this.chunks.put(chunkKey, chunk);
                                }
                                if (!chunk.scanned) {
                                        // Only mark the chunk scanned when it
                                        // was actually loaded: scanChunk
                                        // finds nothing in a not-yet-received
                                        // chunk, and marking it scanned anyway
                                        // left every chunk "scanned but empty"
                                        // on the first frames (all 1089 "not
                                        // loaded at scan time" in the smoke
                                        // log) with no rescan until its full
                                        // data happened to be re-sent.
                                        if (this.scanChunk(clientLevel, chunkX, chunkZ, chunk)) {
                                                chunk.scanned = true;
                                                chunk.meshDirty = true;
                                        }
                                }
                        }
                }

                // 2) rebuild dirty meshes
                boolean anyDirty = false;
                for (ChunkWindows chunk : this.chunks.values()) {
                        if (chunk.meshDirty) {
                                anyDirty = true;
                                break;
                        }
                }
                if (anyDirty) {
                        this.ensureTessellationResources();
                        BlockStateModelSet modelSet = minecraft.getModelManager().getBlockStateModelSet();
                        BlockModelLighter.enableCaching();
                        for (Long2ObjectMap.Entry<ChunkWindows> entry : this.chunks.long2ObjectEntrySet()) {
                                ChunkWindows chunk = entry.getValue();
                                if (chunk.meshDirty) {
                                        this.tessellateChunk(clientLevel, entry.getLongKey(), chunk, modelSet);
                                        chunk.meshDirty = false;
                                }
                        }
                        BlockModelLighter.clearCache();
                }
        }

        /** Scans one chunk for window blocks; false when the chunk is not loaded. */
        private boolean scanChunk(ClientLevel clientLevel, int chunkX, int chunkZ, ChunkWindows chunk) {
                net.minecraft.world.level.chunk.ChunkAccess chunkAccess = clientLevel.getChunk(chunkX, chunkZ,
                        ChunkStatus.FULL, false);
                if (chunkAccess == null) {
                        if (DEBUG) {
                                LOGGER.info("[skywindows] chunk {},{} not loaded at scan time", chunkX, chunkZ);
                        }
                        return false;
                }
                LevelChunkSection[] sections = chunkAccess.getSections();
                int minSectionY = clientLevel.getMinSectionY();
                for (int sectionIndex = 0; sectionIndex < sections.length; sectionIndex++) {
                        LevelChunkSection section = sections[sectionIndex];
                        if (section.hasOnlyAir()) {
                                continue;
                        }
                        int baseY = (minSectionY + sectionIndex) << 4;
                        for (int packedIndex = 0; packedIndex < 4096; packedIndex++) {
                                BlockState state = section.getBlockState(packedIndex & 15, (packedIndex >> 4) & 15,
                                        packedIndex >> 8);
                                if (isWindowBlock(state)) {
                                        int x = (chunkX << 4) + (packedIndex & 15);
                                        int z = (chunkZ << 4) + (packedIndex >> 8);
                                        chunk.positions.add(BlockPos.asLong(x, baseY + ((packedIndex >> 4) & 15), z));
                                }
                        }
                }
                return true;
        }

        private void ensureTessellationResources() {
                if (this.modelBlockRenderer == null) {
                        Minecraft minecraft = Minecraft.getInstance();
                        boolean ambientOcclusion = minecraft.options.ambientOcclusion().get();
                        // cull=true: vanilla SectionCompiler parity - interior
                        // faces between adjacent window blocks are culled just
                        // like the snapshot's real chunk-mesh RenderType.
                        this.modelBlockRenderer = new ModelBlockRenderer(ambientOcclusion, true,
                                minecraft.getBlockColors());
                }
                if (this.byteBufferBuilder == null) {
                        this.byteBufferBuilder = new ByteBufferBuilder(1 << 16);
                }
        }

        private void tessellateChunk(ClientLevel clientLevel, long chunkKey, ChunkWindows chunk,
                BlockStateModelSet modelSet) {
                this.closeChunk(chunk);
                if (chunk.positions.isEmpty()) {
                        return;
                }
                int chunkX = ChunkPos.getX(chunkKey);
                int chunkZ = ChunkPos.getZ(chunkKey);
                int minY = clientLevel.getMinY();
                // CLASSIC BLOCK-format vertex data. 26.4's SectionBufferBuilder
                // writes the new PACKED terrain format (8-bit quantized positions,
                // color at byte offset 5, per-quad baked-quad indirection) that
                // the GPU unpacks through terrain.vsh's usamplerBuffer texel
                // fetches. Feeding that byte soup to an attribute-based pipeline
                // (ours reads Position/Color/UV0/UV2 like the snapshot's
                // sky_block.vsh) yields garbage vertices - every triangle clipped
                // away, the window surfaces invisible with zero errors (the 26.4
                // "sky block is invisible" bug). So build the mesh with the
                // classic immediate path instead: BufferBuilder over
                // DefaultVertexFormat.BLOCK + VertexConsumer.putBakedQuad (the
                // same pair vanilla's moving blocks render through), with a
                // chunk-local translation pose per quad - mirroring
                // MovingBlockFeatureRenderer.putBakedQuad.
                BufferBuilder builder = new BufferBuilder(this.byteBufferBuilder, PrimitiveTopology.QUADS,
                        DefaultVertexFormat.BLOCK);
                PoseStack poseStack = new PoseStack();
                boolean debugQuads = DEBUG && chunkKey == ChunkPos.pack(0, 0);
                int[] quadCount = {0};
                BlockQuadOutput output = (x, y, z, quad, instance) -> {
                        poseStack.pushPose();
                        poseStack.translate(x, y, z);
                        builder.putBakedQuad(poseStack.last(), quad, instance);
                        poseStack.popPose();
                        quadCount[0]++;
                };
                for (long packedPos : chunk.positions) {
                        BlockPos pos = BlockPos.of(packedPos);
                        BlockState state = clientLevel.getBlockState(pos);
                        if (!isWindowBlock(state)) {
                                continue;
                        }
                        int before = quadCount[0];
                        this.modelBlockRenderer.tesselateBlock(output, pos.getX() & 15, pos.getY() - minY,
                                pos.getZ() & 15, clientLevel, pos, state, modelSet.get(state), state.getSeed(pos));
                        if (debugQuads && (state.is(CraftmineContent.SHIMMERING_DOOR)
                                || state.is(CraftmineContent.DIMENSION_CONTROL)
                                || pos.getY() == 9)) {
                                LOGGER.info("[skywindows] tessellate {} at {} -> {} quads (emitted total {})",
                                        state.getBlock().getName().getString(), pos.toShortString(),
                                        quadCount[0] - before, quadCount[0]);
                        }
                }
                if (debugQuads) {
                        LOGGER.info("[skywindows] chunk (0,0) total quads: {}", quadCount[0]);
                }
                MeshData mesh = builder.build();
                if (mesh != null) {
                        try {
                                GpuBuffer buffer = RenderSystem.getDevice().createBuffer(
                                        () -> "Craftmine Sky Window Chunk", GpuBuffer.USAGE_VERTEX,
                                        mesh.vertexBuffer());
                                chunk.vertexBuffer = buffer;
                                chunk.indexCount = mesh.drawState().indexCount();
                        } finally {
                                mesh.close();
                        }
                }
        }

        /**
         * The improved-fog-off fallback: fills the internal aux target with
         * the pure sky ("what the world looked like before any terrain"), a
         * mirror of vanilla's addSkyPass - clear-to-fog when the skybox is
         * suppressed (underwater/lava/boss fog), otherwise SkyRenderer.render
         * into the aux target. The same SkyRenderer the vanilla sky pass uses,
         * so SkyRendererMixin's Dimension Control custom skies are included.
         */
        private void executeSkyFillPass(ResourceHandle<RenderTarget> auxHandle, LevelRenderState levelRenderState,
                GpuBufferSlice fogBuffer, SkyRenderer skyRenderer) {
                RenderTarget aux = auxHandle.get();
                if (aux == null) {
                        return;
                }
                Vector4f fogColor = levelRenderState.cameraRenderState.fogData.color;
                if (!shouldRenderSky(levelRenderState)) {
                        RenderSystem.getDevice().createCommandEncoder()
                                .clearColorTexture(aux.getColorTexture(), fogColor);
                        return;
                }
                RenderSystem.setShaderFog(fogBuffer);
                skyRenderer.prepare(levelRenderState.skyRenderState);
                RenderPass renderPass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                        () -> "Craftmine Sky Fill", RenderPassLayouts.COLOR_ONLY, aux.getColorTextureView(),
                        Optional.of(fogColor));
                try {
                        RenderSystem.bindDefaultUniforms(renderPass);
                        skyRenderer.render(levelRenderState.skyRenderState, renderPass, fogColor);
                } finally {
                        renderPass.close();
                }
        }

        /** Vanilla LevelRenderer.shouldRenderSky, replicated. */
        private static boolean shouldRenderSky(LevelRenderState levelRenderState) {
                CameraRenderState cameraRenderState = levelRenderState.cameraRenderState;
                if (cameraRenderState.fogData.shouldCreateBossFog) {
                        return false;
                }
                FogType fogType = cameraRenderState.fogType;
                return fogType != FogType.POWDER_SNOW && fogType != FogType.LAVA
                        && !cameraRenderState.entityRenderState.doesMobEffectBlockSky
                        ? levelRenderState.skyRenderState.skybox != DimensionType.Skybox.NONE
                        : false;
        }

        // ------------------------------------------------------------------
        // Window pass.
        // ------------------------------------------------------------------

        private void executeWindowPass(LevelTargetBundle targets, LevelRenderState levelRenderState,
                ResourceHandle<RenderTarget> skyHandle) {
                if (this.level == null) {
                        return;
                }
                RenderTarget mainTarget = targets.main.get();
                RenderTarget skyTarget = skyHandle.get();
                if (DEBUG && !this.drawLogged) {
                        this.drawLogged = true;
                        LOGGER.info("[skywindows] executeWindowPass: mainTarget={} skyTarget={} skySize={}x{}",
                                mainTarget, skyTarget, skyTarget == null ? -1 : skyTarget.width,
                                skyTarget == null ? -1 : skyTarget.height);
                }
                if (mainTarget == null || skyTarget == null) {
                        return;
                }

                List<DynamicGpuData.Transform> transforms = new ArrayList<>();
                List<WindowDraw> draws = new ArrayList<>();
                int maxIndicesRequired = 0;

                if (Minecraft.getInstance().player == null) {
                        return;
                }
                double camX = levelRenderState.cameraRenderState.pos.x;
                double camY = levelRenderState.cameraRenderState.pos.y;
                double camZ = levelRenderState.cameraRenderState.pos.z;
                Matrix4f glintMatrix = setupGlintTexturing(0.01f);
                Vector4f white = new Vector4f(1.0f, 1.0f, 1.0f, 1.0f);
                int minY = this.level.getMinY();

                for (Long2ObjectMap.Entry<ChunkWindows> entry : this.chunks.long2ObjectEntrySet()) {
                        ChunkWindows chunk = entry.getValue();
                        if (chunk.vertexBuffer == null || chunk.indexCount <= 0) {
                                continue;
                        }
                        int chunkX = ChunkPos.getX(entry.getLongKey());
                        int chunkZ = ChunkPos.getZ(entry.getLongKey());
                        double centerX = (chunkX << 4) + 8.0 - camX;
                        double centerZ = (chunkZ << 4) + 8.0 - camZ;
                        if (centerX * centerX + centerZ * centerZ > 512.0 * 512.0) {
                                continue;
                        }
                        int transformIndex = transforms.size();
                        transforms.add(new DynamicGpuData.Transform(
                                levelRenderState.cameraRenderState.viewRotationMatrix, white,
                                new Vector3f((float) ((chunkX << 4) - camX), (float) (minY - camY),
                                        (float) ((chunkZ << 4) - camZ)),
                                glintMatrix));
                        final int slot = transformIndex;
                        draws.add(new WindowDraw(chunk.vertexBuffer, chunk.indexCount, slot));
                        if (chunk.indexCount > maxIndicesRequired) {
                                maxIndicesRequired = chunk.indexCount;
                        }
                }
                if (draws.isEmpty()) {
                        return;
                }
                if (DEBUG && !this.drawCountsLogged) {
                        this.drawCountsLogged = true;
                        LOGGER.info("[skywindows] drawing {} window draws ({} indices max)", draws.size(),
                                maxIndicesRequired);
                }

                GpuBuffer indexBuffer = this.quadIndexBuffer(maxIndicesRequired);
                IndexType indexType = IndexType.INT;
                GpuTextureView skyView = skyTarget.getColorTextureView();

                TextureHandle atlasTexture = Minecraft.getInstance().getTextureManager()
                        .getTexture(TextureAtlas.LOCATION_BLOCKS);
                TextureHandle glintTexture = Minecraft.getInstance().getTextureManager()
                        .getTexture(GLINT_TEXTURE);
                GpuTextureView mainColorView = mainTarget.getColorTextureView();
                GpuTextureView mainDepthView = mainTarget.getDepthTextureView();
                // Vanilla's own main-pass layout - same color+depth attachment
                // formats, so the compiled pipeline is interchangeable with the
                // terrain ones (and no per-frame layout construction).
                RenderPassLayout windowLayout = RenderPassLayouts.COLOR_DEPTH;
                try (RenderPass renderPass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                        () -> "Craftmine Sky Windows", windowLayout, mainColorView, Optional.empty(),
                        mainDepthView, OptionalDouble.empty())) {
                        RenderSystem.bindDefaultUniforms(renderPass);
                        // During quit-to-title / shutdown the pipeline cache is
                        // released one frame before the renderer stops
                        // scheduling these passes - skip the pass instead of
                        // crashing on the missing pipeline.
                        var compiled = RenderSystem.getCompiledPipelineNullable(
                                SkyBlockPipelines.SKY_BLOCK, renderPass.activeSubpass());
                        if (compiled == null) {
                                if (DEBUG) {
                                        LOGGER.warn("[skywindows] SKY_BLOCK pipeline NOT compiled - pass skipped");
                                }
                                return;
                        }
                        renderPass.setPipeline(compiled);
                        renderPass.setUniform("Sampler0", atlasTexture.textureView(), atlasTexture.sampler());
                        renderPass.setUniform("Sampler1", skyView,
                                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                        renderPass.setUniform("Sampler2", glintTexture.textureView(), glintTexture.sampler());
                        GpuBufferSlice[] transformSlices = RenderSystem.getDynamicUniforms()
                                .writeTransforms(transforms.toArray(new DynamicGpuData.Transform[0]));
                        renderPass.setIndexBuffer(indexBuffer, indexType);
                        for (WindowDraw draw : draws) {
                                renderPass.setVertexBuffer(0, draw.vertexBuffer().slice());
                                renderPass.setUniform("DynamicTransforms", transformSlices[draw.transformIndex()]);
                                renderPass.drawIndexed(draw.indexCount(), 1, 0, 0, 0);
                        }
                }
        }

        /**
         * Returns the 32-bit sequential quad index buffer sized for at least
         * {@code requiredIndices} indices, rebuilding (doubling) it when the
         * current capacity is too small. The pattern per quad i is
         * [4i, 4i+1, 4i+2, 4i+2, 4i+3, 4i] - identical to the vanilla shared
         * sequential quad buffer, just 32-bit.
         */
        private GpuBuffer quadIndexBuffer(int requiredIndices) {
                int requiredQuads = (requiredIndices + 5) / 6;
                if (this.quadIndexBuffer != null && this.quadIndexBufferQuads >= requiredQuads) {
                        return this.quadIndexBuffer;
                }
                int newQuads = Math.max(requiredQuads, Math.max(1024, this.quadIndexBufferQuads * 2));
                java.nio.ByteBuffer bytes = java.nio.ByteBuffer.allocateDirect(newQuads * 6 * 4)
                        .order(java.nio.ByteOrder.nativeOrder());
                java.nio.IntBuffer ints = bytes.asIntBuffer();
                for (int quad = 0; quad < newQuads; quad++) {
                        int base = quad * 4;
                        ints.put(base);
                        ints.put(base + 1);
                        ints.put(base + 2);
                        ints.put(base + 2);
                        ints.put(base + 3);
                        ints.put(base);
                }
                if (this.quadIndexBuffer != null) {
                        this.quadIndexBuffer.close();
                }
                this.quadIndexBuffer = RenderSystem.getDevice().createBuffer(
                        () -> "Craftmine Sky Window Quad Indices", GpuBuffer.USAGE_INDEX, bytes);
                this.quadIndexBufferQuads = newQuads;
                if (DEBUG) {
                        LOGGER.info("[skywindows] quad index buffer sized for {} quads ({} indices)",
                                newQuads, newQuads * 6);
                }
                return this.quadIndexBuffer;
        }

        /**
         * The scrolling enchanted-glint texture matrix (two different scroll
         * periods so the pattern takes long to repeat, rotated 10 degrees,
         * scaled to 1% - identical to the snapshot's setupGlintTexturing).
         */
        public static Matrix4f setupGlintTexturing(float scale) {
                long time = (long) ((double) Util.getMillis()
                        * (Double) Minecraft.getInstance().options.glintSpeed().get() * 8.0);
                float scrollX = (float) (time % 110000L) / 110000.0f;
                float scrollY = (float) (time % 30000L) / 30000.0f;
                Matrix4f matrix = new Matrix4f().translation(-scrollX, scrollY, 0.0f);
                matrix.rotateZ(0.17453292f).scale(scale);
                return matrix;
        }
}
