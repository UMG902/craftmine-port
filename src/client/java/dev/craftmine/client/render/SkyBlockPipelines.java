package dev.craftmine.client.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.RenderPipeline;

import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.resources.Identifier;

/**
 * Pipeline for the Craftmine SkyWindows system (the 26.4 re-implementation of
 * the original 25w14craftmine snapshot's sky_block pass - see
 * {@link SkyWindowRenderer} for the architecture).
 *
 * <p>The pipeline is compiled from mod code because the snapshot built its
 * equivalent natively: {@code minecraft:pipeline/sky_block}, the window
 * surface shader. An inner snippet built on
 * {@link RenderPipelines#MATRICES_FOG_SNIPPET} (Projection +
 * DynamicTransforms UBOs + fog), the snapshot's core/sky_block shader pair
 * (Mojang's own assets, shipped unmodified by the snapshot jar and adapted to
 * the 26.4 GLSL layout), the SAMPLER0_SAMPLER1_SAMPLER2 bind group (block
 * atlas / vanilla sky target / enchanted glint), the BLOCK vertex format, quad
 * topology and the default depth-stencil state (so window fragments
 * depth-test against the terrain the main pass already left in the depth
 * buffer: terrain in front occludes, the opaque window output overwrites
 * what is behind). Opaque color target.</p>
 *
 * <p>(The 26.3 port also had a {@code pipeline/sky_window_copy} fullscreen
 * blit that snapshotted the main color target into an aux copy before the
 * window pass sampled it, because back then the windows wrote and sampled
 * main. On 26.4 the windows sample vanilla's dedicated sky target instead of
 * main, so the copy pass and its pipeline were removed.)</p>
 *
 * <p>26.4 keeps {@code RenderPipelines.MATRICES_FOG_SNIPPET} and
 * {@code RenderPipelines.compile} private - the port's access widener opens
 * them (same mechanism as the other widened internals).</p>
 */
public final class SkyBlockPipelines {

        public static final Identifier GLINT_TEXTURE = ItemFeatureRenderer.ENCHANTED_GLINT_ARMOR;

        /**
         * The opaque sky-block (window surface) pipeline.
         */
        public static final RenderPipeline SKY_BLOCK;

        static {
                RenderPipeline.Snippet snippet = RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
                        .withVertexShader("core/sky_block")
                        .withFragmentShader("core/sky_block")
                        .withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER1_SAMPLER2)
                        .withVertexBinding(0, DefaultVertexFormat.BLOCK)
                        .withPrimitiveTopology(PrimitiveTopology.QUADS)
                        .withDepthStencilState(DepthStencilState.DEFAULT)
                        .buildSnippet();
                SKY_BLOCK = RenderPipeline.builder(snippet)
                                .withLocation(Identifier.withDefaultNamespace("pipeline/sky_block"))
                                .withColorTargetState(ColorTargetState.DEFAULT)
                                .build();
        }

        private SkyBlockPipelines() {
        }
}
