package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.DynamicVillages;
import com.alex.test.network.BuildOrderPayloads;
import com.alex.test.village.villagers.builder.blueprint.Blueprint;
import com.alex.test.village.villagers.builder.blueprint.BlueprintException;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * One ordered building, see-through and pale blue where it will stand, filling in as the Builder works: a block that is
 * built is no longer drawn. Cells that lack a block there is none of are amber, cells he left for later red. Which ones:
 * {@link SiteGhostCells}; when there is one: {@link SiteGhosts}. Client thread only; {@link #close} frees the buffers.
 */
final class SiteGhost {
    /**
     * How far each face lies inside its block. A built block covers its ghost with it until the ghost is drawn anew, and
     * far away the two are not taken for one another either.
     */
    private static final float IN = 0.02F;
    /** Blocks and marks looked at in a tick; blocks run through the tesselator in a frame once the building shows. */
    private static final int LOOK_PER_TICK = 2_000, AGAIN_PER_FRAME = 300;
    private static final float RED = 0.72F, GREEN = 0.88F, BLUE = 1.0F, ALPHA = 0.5F;
    private static final int BOX = 0x607FB4E8, AMBER_MARK = 0x90F0A830, RED_MARK = 0x80E05040;
    /** It comes up softly, and the marks swell and fade slowly (ms). */
    private static final float COME_UP = 600, SWELL = 3000;

    final BuildOrderPayloads.SiteRow site;
    final ClientLevel level;
    /** Client tick of the next question to the server ({@link SiteGhosts}). */
    int nextAsk;

    @Nullable private CompletableFuture<SiteGhostCells.Plan> reading;
    private boolean failed;
    @Nullable private SiteGhostCells cells;
    @Nullable private BuildOrderPayloads.GhostMarks told;

    // Made on the render thread.
    private final List<GhostMesh> pieces = new ArrayList<>();
    /** The piece being baked, or -1; {@link SiteGhostCells#round} of the pieces there are; all of them were baked once. */
    private int baking = -1, round = -1;
    private boolean whole;
    @Nullable private VertexBuffer boxes, marks;
    /** The models the blocks were baked with: another one after resources were loaded anew. */
    @Nullable private BakedModel models;
    private long shownSince;

    SiteGhost(BuildOrderPayloads.SiteRow site, ClientLevel level) {
        this.site = site;
        this.level = level;
    }

    // =========================================================================
    // What is known of it
    // =========================================================================

    boolean needsFile() {
        return cells == null && reading == null && !failed;
    }

    void read(byte[] bytes) {
        String hash = site.file();
        reading = CompletableFuture.supplyAsync(() -> {
            try {
                return SiteGhostCells.Plan.read(bytes, hash);
            } catch (BlueprintException e) {
                throw new CompletionException(e);
            }
        }, Util.backgroundExecutor());
    }

    /** The stamp of the marks shown, 0 when the server has told none yet. */
    int stamp() {
        return told == null ? 0 : told.stamp();
    }

    void marks(BuildOrderPayloads.GhostMarks now) {
        told = now;
        mark();
    }

    private void mark() {
        if (cells == null || told == null) return;
        List<Item> shortOf = told.shortOf().stream().map(BuiltInRegistries.ITEM::getOptional).flatMap(Optional::stream).toList();
        cells.mark(shortOf, told.putOff(), told.only());
    }

    void tick() {
        CompletableFuture<SiteGhostCells.Plan> job = reading;
        if (job != null && job.isDone()) {
            reading = null;
            if (job.isCompletedExceptionally()) {
                failed = true;
                DynamicVillages.LOGGER.warn("[Builder] The ordered build {} can't be shown in the world: {}", site.name(),
                        String.valueOf(job.handle((plan, error) -> error).join()));
            } else {
                cells = new SiteGhostCells(job.join(), site.origin());
                mark();
            }
        }
        if (cells != null && told != null) cells.look(level, this::loaded, LOOK_PER_TICK);
    }

    /** {@code level.hasChunkAt} is always true on the client, and a chunk that is not there reads as air. */
    private boolean loaded(BlockPos pos) {
        return level.getChunkSource().getChunk(SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ()), ChunkStatus.FULL, false) != null;
    }

    // =========================================================================
    // Drawing
    // =========================================================================

    /** Render thread; {@code camera} is where the camera stands. */
    void render(Minecraft minecraft, Vec3 camera, float partialTick) {
        // Not before the marks are known: an order tried again shows only some of its blocks.
        if (cells == null || told == null || !cells.looked()) return;
        BakedModel now = minecraft.getModelManager().getMissingModel();
        if (models != now || round != cells.round()) {
            models = now;
            round = cells.round();
            dropPieces();
            cells.drawAgain();
        }
        bake(minecraft);
        if (cells.marksChanged()) buildMarks(cells);
        if (!whole) return;
        if (shownSince == 0) shownSince = Util.getMillis();

        Matrix4f modelView = new Matrix4f(RenderSystem.getModelViewMatrix()).translate(
                (float) (site.origin().getX() - camera.x), (float) (site.origin().getY() - camera.y),
                (float) (site.origin().getZ() - camera.z));
        Matrix4f projection = RenderSystem.getProjectionMatrix();
        float comes = Mth.clamp((Util.getMillis() - shownSince) / COME_UP, 0, 1);
        // Drawn as bright as by day otherwise, whatever the hour: a house shining in the night.
        float day = 0.5F + 0.5F * level.getSkyDarken(partialTick);
        GhostMesh.draw(pieces, modelView, projection, RED * day, GREEN * day, BLUE * day, ALPHA * comes);

        if (boxes == null && marks == null) return;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        if (boxes != null) {
            RenderSystem.disableCull();
            RenderSystem.setShaderColor(day, day, day, comes);
            VillageModelView.drawBuffer(boxes, modelView, projection);
        }
        RenderSystem.enableCull();
        if (marks != null) {
            float swell = 0.8F + 0.2F * Mth.sin(Util.getMillis() % (long) SWELL / SWELL * Mth.TWO_PI);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, swell * comes);
            VillageModelView.drawBuffer(marks, modelView, projection);
        }
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    /** One piece at a time, a part a frame: all of them at first, later only those something changed in. */
    private void bake(Minecraft minecraft) {
        if (cells.boxes()) {
            if (!whole) boxes = BlueprintGhost.buildBoxes(cells.shape(), BOX, IN);
            whole = true;
            return;
        }
        while (pieces.size() < cells.pieces()) pieces.add(new GhostMesh());
        if (baking < 0) {
            baking = cells.nextPiece();
            if (baking < 0) {
                whole = true;
                return;
            }
            pieces.get(baking).start(BlueprintGhost.previewLevel(level, cells.shape(), site.origin()), cells.shape(),
                    cells.left(baking));
        }
        if (pieces.get(baking).step(minecraft, whole ? AGAIN_PER_FRAME : PlanWorldGhost.RECORD_PER_FRAME, IN)) baking = -1;
    }

    private void buildMarks(SiteGhostCells of) {
        Blueprint blueprint = of.shape().blueprint();
        Int2IntOpenHashMap colors = new Int2IntOpenHashMap();
        for (int cell : of.amber()) colors.put(cell, AMBER_MARK);
        // A cell he put off is red, also when its block is missing.
        for (int cell : of.red()) colors.put(cell, RED_MARK);
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(4096)) {
            BufferBuilder out = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            colors.int2IntEntrySet().fastForEach(each -> markCell(out, blueprint, colors, each.getIntKey(), each.getIntValue()));
            marks = VillageModelView.upload(marks, out, VertexBuffer.Usage.DYNAMIC);
        }
    }

    /**
     * The sides of a marked cell, a little outside it so they never lie in the face of the block next to it. Not those
     * towards a cell marked the same: together they are one shape, without walls inside.
     */
    static void markCell(VertexConsumer out, Blueprint blueprint, Int2IntOpenHashMap colors, int cell, int color) {
        int x = blueprint.xOf(cell), y = blueprint.yOf(cell), z = blueprint.zOf(cell);
        boolean[] open = new boolean[6];
        for (Direction side : Direction.values()) {
            int nx = x + side.getStepX(), ny = y + side.getStepY(), nz = z + side.getStepZ();
            open[side.ordinal()] = !blueprint.contains(nx, ny, nz) || colors.get(blueprint.index(nx, ny, nz)) != color;
        }
        float x0 = x - (open[Direction.WEST.ordinal()] ? IN : 0), x1 = x + 1 + (open[Direction.EAST.ordinal()] ? IN : 0);
        float y0 = y - (open[Direction.DOWN.ordinal()] ? IN : 0), y1 = y + 1 + (open[Direction.UP.ordinal()] ? IN : 0);
        float z0 = z - (open[Direction.NORTH.ordinal()] ? IN : 0), z1 = z + 1 + (open[Direction.SOUTH.ordinal()] ? IN : 0);
        // Corners anticlockwise as seen from outside: the other way round they are not drawn.
        if (open[Direction.DOWN.ordinal()]) quad(out, color, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        if (open[Direction.UP.ordinal()]) quad(out, color, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
        if (open[Direction.NORTH.ordinal()]) quad(out, color, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
        if (open[Direction.SOUTH.ordinal()]) quad(out, color, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        if (open[Direction.WEST.ordinal()]) quad(out, color, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        if (open[Direction.EAST.ordinal()]) quad(out, color, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
    }

    private static void quad(VertexConsumer out, int color, float... at) {
        for (int i = 0; i < 12; i += 3) out.addVertex(at[i], at[i + 1], at[i + 2]).setColor(color);
    }

    private void dropPieces() {
        for (GhostMesh piece : pieces) piece.close();
        pieces.clear();
        baking = -1;
        whole = false;
        if (boxes != null) boxes.close();
        boxes = null;
    }

    void close() {
        dropPieces();
        if (marks != null) marks.close();
        marks = null;
        reading = null;
        cells = null;
    }

    /** For {@code /buildghosts}. */
    String report() {
        if (failed) return Tr.s("screen.dynamicvillages.builder_desk.ghost_unreadable", "%s: its blueprint can't be read", site.name());
        if (cells == null) return Tr.s("screen.dynamicvillages.builder_desk.ghost_no_file", "%s: waiting for its blueprint", site.name());
        if (told == null) return Tr.s("screen.dynamicvillages.builder_desk.ghost_no_marks", "%s: waiting for the server", site.name());
        int amber = cells.amber().length, red = cells.red().length;
        return cells.boxes() ? Tr.s("screen.dynamicvillages.builder_desk.ghost_boxes", "%s: drawn as boxes, %s amber, %s red", site.name(), amber, red)
                : Tr.s("screen.dynamicvillages.builder_desk.ghost_blocks", "%s: %s of %s blocks still to come, pieces drawn: %s, %s amber, %s red", site.name(), cells.left(), cells.shown(), cells.pieces(), amber, red);
    }
}
