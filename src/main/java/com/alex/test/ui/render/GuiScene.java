package com.alex.test.ui.render;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.systems.RenderPass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.gui.render.state.pip.PictureInPictureRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * A 3D picture inside a GUI: 1.21.11's way of drawing depth-tested 3D (blocks, entities, the mod's own GPU meshes) in a
 * screen. 1.21.1 drew these straight into the GUI's buffers in a z band; the deferred 1.21.11 GUI has no depth between
 * elements, so each view renders into its own texture ({@link GuiSceneRenderer}) with its own depth buffer, and that
 * texture is blitted where the view is.
 *
 * <p>The {@link Painter} draws in GUI coordinates, as the 1.21.1 code did: x right, y down, larger z nearer the
 * viewer (the old GUI z band works unchanged; up to about +-1000). Everything outside the view's box is cut off.
 * It runs while the GUI is drawn, after the screen's {@code render} has queued everything (same frame, render
 * thread). Blended custom geometry is drawn after the other features ({@link GuiSceneRenderer.Phased}).
 */
public record GuiScene(Painter painter, int x0, int y0, int x1, int y1, Matrix3x2f pose,
                       @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds)
        implements PictureInPictureRenderState {

    /** What a view draws. Each step is optional; they run in this order. */
    public interface Painter {
        /** Submits features (block models through a render type, entities, block entities) to {@link Frame#collector}. */
        default void submit(Frame frame) {
        }

        /** Direct draws before the features (the mod's own static meshes: land, blocks). */
        default void drawBefore(Frame frame, RenderPass pass) {
        }

        /** Direct draws after the features (see-through boxes and lines over the blocks). */
        default void drawAfter(Frame frame, RenderPass pass) {
        }
    }

    @Override
    public float scale() {
        return 1F;
    }

    /** Queues {@code painter} for the box (x0, y0)-(x1, y1) in GUI coordinates, clipped as the graphics is now. */
    public static void draw(GuiGraphics graphics, int x0, int y0, int x1, int y1, Painter painter) {
        if (x1 <= x0 || y1 <= y0) return;
        ScreenRectangle scissor = graphics.peekScissorStack();
        Matrix3x2f pose = new Matrix3x2f(graphics.pose());
        graphics.submitPictureInPictureRenderState(new GuiScene(painter, x0, y0, x1, y1, pose, scissor,
                bounds(x0, y0, x1, y1, pose, scissor)));
    }

    /** The view's box on screen through {@code pose}, clipped (1.21.11's getBounds has no pose). */
    private static @Nullable ScreenRectangle bounds(int x0, int y0, int x1, int y1, Matrix3x2f pose,
                                                    @Nullable ScreenRectangle scissor) {
        ScreenRectangle box = new ScreenRectangle(x0, y0, x1 - x0, y1 - y0).transformMaxBounds(pose);
        return scissor != null ? scissor.intersection(box) : box;
    }

    /** One view being drawn: where to submit, the GUI-space pose, and the light. */
    public static final class Frame {
        /** GUI coordinates (x right, y down, z toward the viewer) to the view's texture. */
        public final PoseStack pose;
        public final SubmitNodeCollector collector;
        public final int guiScale;
        private final GuiSceneRenderer renderer;

        Frame(GuiSceneRenderer renderer, PoseStack pose, SubmitNodeCollector collector, int guiScale) {
            this.renderer = renderer;
            this.pose = pose;
            this.collector = collector;
            this.guiScale = guiScale;
        }

        /**
         * Lights lit features (entities, block entities) from these two directions, in the same space as the pose's
         * normals: 1.21.1's {@code RenderSystem.setShaderLights(dir0, dir1)}.
         */
        public void lights(Vector3fc light0, Vector3fc light1) {
            renderer.setLights(light0, light1);
        }

        /** Vanilla's light for an entity in a GUI (the inventory's player). */
        public void entityLights() {
            Minecraft.getInstance().gameRenderer.getLighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
        }

        /** The model-view matrix for a direct draw through {@code pose} (as the features get it). */
        public Matrix4f modelView(PoseStack.Pose at) {
            return new Matrix4f(RenderSystem.getModelViewMatrix()).mul(at.pose());
        }
    }
}
