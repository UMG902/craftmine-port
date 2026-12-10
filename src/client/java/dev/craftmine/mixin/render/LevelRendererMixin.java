package dev.craftmine.mixin.render;

import com.mojang.blaze3d.framegraph.FrameGraphBuilder;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.craftmine.client.render.SkyWindowRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;

/**
 * Registers the Craftmine SkyWindows pass on the 26.4 frame graph.
 *
 * <p>Snapshot-faithful content, 26.4-native placement. In 25w14craftmine the
 * sky_block surface is a real chunk-mesh layer (RenderType "sky_block") listed
 * FIRST among the six chunk layers - before solid/cutout/translucent - and its
 * shader samples the color target AS IT WAS when the layer drew: sky only, no
 * terrain. The layer writes depth, so the main terrain pass afterwards simply
 * depth-rejects everything behind the window surfaces - that is why in the
 * snapshot "nothing renders behind" a sky wall, and it is also why the effect
 * is temporally stable (the sampled sky never varies with the scene).</p>
 *
 * <p><b>Why the 26.3 placement (between sky and main) does not work on 26.4:</b>
 * 26.4 moved the sky out of the main target. {@code addSkyPass} renders the
 * sky into a separate internal {@code targets.sky} resource, and the "main"
 * pass (a) opens with a depth+color clear, (b) re-renders the sky into main
 * through {@code SkyRenderer.render}, and (c) then draws terrain. Anything
 * written into main before that pass is wiped by its clear, and a copy of
 * main taken before it captures only stale last-frame content. Both effects
 * shipped together in the first 26.4 port: the windows were erased/overdrawn
 * and their shader sampled the previous frame's finished scene - which at a
 * still camera reads as x-ray ("the memory lane is visible; the sky block
 * shows what is behind it"; shimmering doors invisible).</p>
 *
 * <p><b>The 26.4 placement.</b> Injecting at {@code addMainPass} TAIL registers
 * one pass after the main pass (and before the post chains added next in
 * {@code LevelRenderer.render}):</p>
 *
 * <ol>
 *   <li>{@code craftmine_sky_windows} - draws the window geometry (sky block,
 *       shimmering door, dimension control) into main color+depth, sampling
 *       {@code targets.sky} as the shader's Sampler1. {@code targets.sky} is
 *       exactly the snapshot's sampled state: the pure sky (clear + code rain)
 *       with no terrain, rendered by vanilla's own sky pass every frame. The
 *       pass declares {@code reads(targets.sky)} so the graph orders it after
 *       the sky pass and keeps the sky target alive for it.</li>
 *   <li>Depth handling gives the snapshot's occlusion back: the main pass has
 *       already filled main's depth buffer, so terrain IN FRONT of a window
 *       depth-rejects the window fragment, while the opaque window output
 *       overwrites the terrain BEHIND it ("nothing renders behind a sky
 *       wall"). Translucent terrain is composited inside the main pass, so it
 *       also sorts correctly against the windows.</li>
 *   <li>Sampling {@code targets.sky} instead of main removes the feedback
 *       hazard entirely: the windows no longer read the target they write, so
 *       the 26.3 aux blit pass is gone. Nothing temporal is sampled anywhere
 *       (flicker fix preserved).</li>
 * </ol>
 *
 * <p>The pass is fully mesher-agnostic: the window blocks are
 * RenderShape.INVISIBLE and all their geometry comes from SkyWindowRenderer,
 * so Sodium is supported by design.</p>
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {

        @Shadow
        @Final
        private LevelTargetBundle targets;

        @Shadow
        @Final
        private LevelRenderState levelRenderState;

        @Shadow
        @Final
        private SkyRenderer skyRenderer;

        @Inject(method = "addMainPass", at = @At("TAIL"))
        private void craftmine$addSkyWindowPass(FrameGraphBuilder frame,
                FeatureRenderDispatcher.PreparedFrame featureFrame, GpuBufferSlice terrainFog,
                ChunkSectionsToRender chunkSectionsToRender, boolean consistentDepthRequired, CallbackInfo ci) {
                SkyWindowRenderer.get().registerPass(frame, this.targets, this.levelRenderState, terrainFog,
                        this.skyRenderer);
        }
}
