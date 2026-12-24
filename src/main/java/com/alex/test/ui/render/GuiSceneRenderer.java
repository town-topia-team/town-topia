package com.alex.test.ui.render;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.gui.render.state.BlitRenderState;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.renderer.CachedOrthoProjectionMatrixBuffer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.joml.Matrix4fStack;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;

/**
 * Renders a {@link GuiScene} into its own colour and depth texture and blits it into the GUI. Vanilla's
 * {@link PictureInPictureRenderer#prepare} with three changes: the pose maps GUI coordinates (so the 1.21.1 views'
 * maths stays as it was), the depth range is wide enough for their z band at any GUI scale, and the view may draw
 * its own GPU meshes in passes of its own before and after the features.
 */
final class GuiSceneRenderer extends PictureInPictureRenderer<GuiScene> {
    private @Nullable GpuTexture texture, depthTexture;
    private @Nullable GpuTextureView textureView, depthTextureView;
    /** Orthographic, z from -range (far) to +range (near); rebuilt when the GUI scale changes the range. */
    private @Nullable CachedOrthoProjectionMatrixBuffer projectionBuffer;
    private float projectionRange;
    private @Nullable GpuBuffer lights;

    GuiSceneRenderer(MultiBufferSource.BufferSource bufferSource) {
        super(bufferSource);
    }

    @Override
    public Class<GuiScene> getRenderStateClass() {
        return GuiScene.class;
    }

    @Override
    protected String getTextureLabel() {
        return "towntopia 3d view";
    }

    @Override
    protected void renderToTexture(GuiScene state, PoseStack poseStack) {
        // Not used: prepare does the whole job.
    }

    @Override
    public boolean canBeReusedFor(GuiScene state, int textureWidth, int textureHeight) {
        return texture == null || texture.getWidth(0) == textureWidth && texture.getHeight(0) == textureHeight;
    }

    @Override
    public void prepare(GuiScene state, GuiRenderState guiRenderState, int guiScale) {
        int width = (state.x1() - state.x0()) * guiScale;
        int height = (state.y1() - state.y0()) * guiScale;
        if (width <= 0 || height <= 0) return;
        ensureTextures(width, height);
        GpuDevice device = RenderSystem.getDevice();
        device.createCommandEncoder().clearColorAndDepthTextures(texture, 0, depthTexture, 1.0);
        // The views keep 1.21.1's GUI z band (a few hundred either side of 0), scaled with the GUI.
        float range = 1200F * guiScale;
        if (projectionBuffer == null || projectionRange != range) {
            if (projectionBuffer != null) projectionBuffer.close();
            projectionBuffer = new CachedOrthoProjectionMatrixBuffer("TownTopia 3D view", -range, range, true);
            projectionRange = range;
        }
        RenderSystem.setProjectionMatrix(projectionBuffer.getBuffer(width, height), ProjectionType.ORTHOGRAPHIC);
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        FeatureRenderDispatcher dispatcher = Minecraft.getInstance().gameRenderer.getFeatureRenderDispatcher();
        RenderSystem.outputColorTextureOverride = textureView;
        RenderSystem.outputDepthTextureOverride = depthTextureView;
        try {
            PoseStack pose = new PoseStack();
            pose.scale(guiScale, guiScale, guiScale);
            pose.translate(-state.x0(), -state.y0(), 0F);
            Phased collector = new Phased(dispatcher.getSubmitNodeStorage());
            GuiScene.Frame frame = new GuiScene.Frame(this, pose, collector, guiScale);
            state.painter().submit(frame);
            try (RenderPass pass = openPass(device)) {
                state.painter().drawBefore(frame, pass);
            }
            // The features draw through the shared buffers into the override textures (vanilla's PiP way): the
            // opaque ones first, all flushed (chests, beds and signs wait in fixed buffers until then), then the
            // blended custom geometry held back (glass, water, shadows), so it lies over them as in the world.
            dispatcher.renderAllFeatures();
            bufferSource.endBatch();
            if (collector.replayHeld()) {
                dispatcher.renderAllFeatures();
                bufferSource.endBatch();
            }
            try (RenderPass pass = openPass(device)) {
                state.painter().drawAfter(frame, pass);
            }
        } finally {
            RenderSystem.outputColorTextureOverride = null;
            RenderSystem.outputDepthTextureOverride = null;
            modelView.popMatrix();
            // As 1.21.1's views left it: the GUI's item light.
            Minecraft.getInstance().gameRenderer.getLighting().setupFor(Lighting.Entry.ITEMS_3D);
        }
        guiRenderState.submitBlitToCurrentLayer(new BlitRenderState(
                RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA,
                TextureSetup.singleTexture(textureView, RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST)),
                state.pose(), state.x0(), state.y0(), state.x1(), state.y1(),
                0.0F, 1.0F, 1.0F, 0.0F, -1, state.scissorArea(), null));
    }

    /**
     * The collector a view submits to: everything goes straight on, except custom geometry with a blended pipeline,
     * which waits for {@link #replayHeld}. 1.21.11 draws features type by type through the shared buffers, so
     * without this a translucent block batch could be drawn before a chest in a fixed buffer behind it.
     */
    static final class Phased extends ForwardingSubmits implements SubmitNodeCollector {
        private record Held(int order, PoseStack pose, RenderType type, SubmitNodeCollector.CustomGeometryRenderer renderer) {
        }

        private final SubmitNodeCollector root;
        private final List<Held> held = new ArrayList<>();

        Phased(SubmitNodeCollector root) {
            super(root);
            this.root = root;
        }

        @Override
        public OrderedSubmitNodeCollector order(int order) {
            return new Layer(root.order(order), order);
        }

        @Override
        public void submitCustomGeometry(PoseStack poseStack, RenderType renderType,
                                         SubmitNodeCollector.CustomGeometryRenderer renderer) {
            if (!hold(-1, poseStack, renderType, renderer)) inner.submitCustomGeometry(poseStack, renderType, renderer);
        }

        private boolean hold(int order, PoseStack poseStack, RenderType renderType,
                             SubmitNodeCollector.CustomGeometryRenderer renderer) {
            if (renderType.pipeline().getBlendFunction().isEmpty()) return false;
            PoseStack copy = new PoseStack();
            copy.last().set(poseStack.last());
            held.add(new Held(order, copy, renderType, renderer));
            return true;
        }

        /** Submits what was held back, in the order it came; false when there was none. */
        boolean replayHeld() {
            if (held.isEmpty()) return false;
            for (Held h : held) {
                OrderedSubmitNodeCollector to = h.order() < 0 ? root : root.order(h.order());
                to.submitCustomGeometry(h.pose(), h.type(), h.renderer());
            }
            held.clear();
            return true;
        }

        private final class Layer extends ForwardingSubmits {
            private final int order;

            Layer(OrderedSubmitNodeCollector inner, int order) {
                super(inner);
                this.order = order;
            }

            @Override
            public void submitCustomGeometry(PoseStack poseStack, RenderType renderType,
                                             SubmitNodeCollector.CustomGeometryRenderer renderer) {
                if (!hold(order, poseStack, renderType, renderer)) inner.submitCustomGeometry(poseStack, renderType, renderer);
            }
        }
    }

    private RenderPass openPass(GpuDevice device) {
        RenderPass pass = device.createCommandEncoder().createRenderPass(() -> "TownTopia 3D view", textureView,
                OptionalInt.empty(), depthTextureView, OptionalDouble.empty());
        RenderSystem.bindDefaultUniforms(pass);
        return pass;
    }

    private void ensureTextures(int width, int height) {
        if (texture != null && (texture.getWidth(0) != width || texture.getHeight(0) != height)) closeTextures();
        if (texture != null) return;
        GpuDevice device = RenderSystem.getDevice();
        texture = device.createTexture(() -> "UI towntopia 3d view texture", 12, TextureFormat.RGBA8, width, height, 1, 1);
        textureView = device.createTextureView(texture);
        // As NeoForge's PiP: the main target's depth format, so a stencil setting carries over.
        TextureFormat depthFormat = Minecraft.getInstance().getMainRenderTarget().getDepthTexture().getFormat();
        depthTexture = device.createTexture(() -> "UI towntopia 3d view depth", 8, depthFormat, width, height, 1, 1);
        depthTextureView = device.createTextureView(depthTexture);
    }

    /** Writes the two light directions into this renderer's own light buffer and lights with it. */
    void setLights(Vector3fc light0, Vector3fc light1) {
        if (lights == null) {
            lights = RenderSystem.getDevice().createBuffer(() -> "TownTopia 3D view lights",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, Lighting.UBO_SIZE);
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer data = Std140Builder.onStack(stack, Lighting.UBO_SIZE).putVec3(light0).putVec3(light1).get();
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(lights.slice(), data);
        }
        RenderSystem.setShaderLights(lights.slice());
    }

    private void closeTextures() {
        if (texture != null) texture.close();
        if (textureView != null) textureView.close();
        if (depthTexture != null) depthTexture.close();
        if (depthTextureView != null) depthTextureView.close();
        texture = depthTexture = null;
        textureView = depthTextureView = null;
    }

    @Override
    public void close() {
        closeTextures();
        if (projectionBuffer != null) projectionBuffer.close();
        projectionBuffer = null;
        if (lights != null) lights.close();
        lights = null;
        super.close();
    }
}
