package com.alex.test.ui.render;

import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The mod's own meshes ({@link GpuMesh}) for one render pass. 1.21.11 allows no buffer writes while a pass is open, and
 * every mesh needs its matrix written: so the meshes are noted down first (their matrices are written then), and the
 * pass is opened and filled after. Nothing is opened when nothing was noted.
 */
public final class MeshPass {
    private final List<Consumer<RenderPass>> draws = new ArrayList<>();

    private MeshPass() {
    }

    /** Runs {@code body}, which notes its meshes down, then draws them in the pass {@code open} makes. */
    static void run(Consumer<MeshPass> body, Supplier<RenderPass> open) {
        MeshPass noted = new MeshPass();
        body.accept(noted);
        if (noted.draws.isEmpty()) return;
        try (RenderPass pass = open.get()) {
            RenderSystem.bindDefaultUniforms(pass);
            for (Consumer<RenderPass> draw : noted.draws) draw.accept(pass);
        }
    }

    void add(Consumer<RenderPass> draw) {
        draws.add(draw);
    }
}
