package com.alex.test.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 1.20.1 draws the world in the camera's own frame: a pose handed to a renderer already holds the camera's turn, and
 * the light that shades mobs and items is turned with it. On 1.21 that turn sits in the model view matrix, so a pose
 * there is in the world's directions. Code from 1.21 that reads a place off a pose, or sets directions outright, goes
 * through here; code that only turns and moves the pose it was given needs nothing.
 */
final class ViewFrame {

    private ViewFrame() {}

    /** On a menu (flat projection) poses hold no camera's turn, as on 1.21. */
    private static boolean onMenu() { return RenderSystem.getProjectionMatrix().m23() == 0f; }

    /** A place or direction read off a pose, in the world's directions (a place stays measured from the camera). */
    static Vector3f toWorld(Vector3f read) {
        return onMenu() ? read : RenderSystem.getInverseViewRotationMatrix().transform(read);
    }

    /** How a pose is turned in the world, into {@code into}. */
    static Quaternionf turnInWorld(Matrix4f pose, Quaternionf into) {
        Quaternionf turn = pose.getNormalizedRotation(into);
        return onMenu() ? turn : turn.premul(RenderSystem.getInverseViewRotationMatrix().getNormalizedRotation(new Quaternionf()));
    }

    /** A direction of the world as poses hold it. */
    static Vector3f toView(Vector3f world) {
        return view().transform(world);
    }

    /** The camera's turn: what 1.21 calls the identity. */
    static Matrix3f view() {
        return onMenu() ? new Matrix3f() : new Matrix3f(RenderSystem.getInverseViewRotationMatrix()).transpose();
    }

    /**
     * Squashes a box of straight sides. 1.21 straightens the sides' directions after an uneven scale, 1.20.1 leaves them
     * too short or too long, and the box too dark; a straight box keeps its directions anyway.
     */
    static void squash(PoseStack pose, float x, float y, float z) {
        Matrix3f directions = new Matrix3f(pose.last().normal());
        pose.scale(x, y, z);
        pose.last().normal().set(directions);
    }

    /** Turns a flat picture to the player, +Z towards him, as 1.21's camera orientation does; 1.20.1's own faces away. */
    static Quaternionf facing() {
        return new Quaternionf(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation()).rotateY((float) Math.PI);
    }
}
