package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.client.ConstructionSiteOutline;
import com.alex.test.network.BuildOrderPayloads;
import com.alex.test.ui.BuilderDeskMenu;
import com.alex.test.village.villagers.builder.blueprint.Blueprint;
import com.alex.test.village.villagers.builder.blueprint.Foundation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The Builder's plan's blueprint, drawn see-through in the real world.
 *
 * <p>While loose it follows the block the player looks at (up to {@link #REACH} away) and
 * stands on the ground there; pinned, it stays put. Turning and mirroring are worked out
 * off-thread by the desk's own {@link BlueprintGhost}; the blocks are then baked once
 * into a static GPU buffer, so a frame costs two draws (depth, then colour: only the
 * nearest faces show, at half strength). Blueprints with more than
 * {@link BlueprintGhost#MAX_REAL_BLOCKS} outside blocks show as green column boxes.
 *
 * <p>Checks, like the desk: every column inside the village border, no registered
 * building and no ordered one in the way (red, and the spot can't be confirmed). Ordered
 * buildings near it show as amber boxes. Blocks the Builder has to clear away are found a
 * slice per tick ({@link GroundScan}) and shown as red boxes; they don't stop a confirm. What goes
 * under it on a slope is found there too and shown in grey.
 */
final class PlanWorldGhost {
    /** How far away the loose ghost follows the look, in blocks. */
    static final int REACH = 64;
    /** How far down from the looked-at spot the ghost looks for ground to stand on. */
    private static final int GROUND_SEARCH = 24;
    /** Ordered buildings are drawn this far round it, in blocks. */
    private static final int ORDER_RANGE = 128;
    /** Red boxes drawn at most. */
    private static final int MAX_RED = 4_096;
    private static final int RED_BLOCK = 0x70E05040, RED_COLUMN = 0x50E07A6E;
    private static final int GOOD_LINE = 0xFF7FE08A, BAD_LINE = 0xFFFF6A5E, ORDER_LINE = 0xFFF0A020;


    private BuilderPlanClient.Carried carried;
    private final BlueprintGhost ghost = new BlueprintGhost();

    // Where it stands: the footprint's middle column and the height of its lowest layer.
    private boolean placed, pinned;
    private int centreX, centreZ, baseY;
    /** Up/Down while loose: added to the ground height under the look. */
    private int lift;
    /** The desk's spot, used once the turned shape is ready. */
    @Nullable private BlockPos wantOrigin;
    @Nullable private BlockPos origin;
    private boolean dirty;
    /** "Place another" in the question; stays ticked for the plan's next house. */
    boolean another;

    // What the checks found.
    private boolean inside = true, inWorld = true;
    @Nullable private BuilderDeskMenu.BuildingRow clash;
    /** An ordered building whose box meets this one's, and the list of orders that was looked at. */
    @Nullable private BuildOrderPayloads.SiteRow order;
    private List<BuildOrderPayloads.SiteRow> sites = List.of();
    private boolean recheck;
    private final List<int[]> redColumns = new ArrayList<>();
    private final GroundScan ground = new GroundScan(MAX_RED);

    // GPU, made on the render thread.
    private boolean blocksBaked;
    /** Shell blocks the world ghost draws as real blocks; more than this shows as column boxes. */
    static final int WORLD_MAX_REAL_BLOCKS = 60_000;
    /** Blocks tesselated per frame while a big ghost is being baked. */
    static final int RECORD_PER_FRAME = 1_500;
    private final GhostMesh blocks = new GhostMesh();
    /** One layer at a time: the highest layer shown, or -1 for the whole blueprint. */
    private int layer = -1;
    @Nullable private VertexBuffer boxes, red, frame;
    private boolean redDirty, frameDirty;

    PlanWorldGhost(BuilderPlanClient.Carried carried) {
        this.carried = carried;
        ghost.setCellCap(WORLD_MAX_REAL_BLOCKS);
        ghost.setSource(carried.blueprint(), carried.prepared());
        ghost.setTransform(carried.rotation(), carried.mirror());
        if (carried.origin() != null) {
            wantOrigin = carried.origin();
            pinned = true;
        }
    }

    // =========================================================================
    // State
    // =========================================================================

    BuilderPlanClient.Carried carried() {
        return carried;
    }

    /** The village got a building or lost one, or its border moved: the spot is looked at again. */
    void villageChanged(BuilderPlanClient.Carried now) {
        carried = now;
        dirty = true;
    }

    String name() {
        return carried.blueprint().name();
    }

    @Nullable BlueprintGhost.Shape shape() {
        return ghost.shape();
    }

    boolean busy() {
        return ghost.busy();
    }

    boolean pinned() {
        return pinned;
    }

    boolean placed() {
        return placed && origin != null;
    }

    @Nullable BlockPos origin() {
        return origin;
    }

    boolean valid() {
        return placed() && inside && clash == null && order == null && inWorld;
    }

    /** Why it can't go here, or null when it can. */
    @Nullable String reason() {
        if (!placed()) return Tr.s("screen.dynamicvillages.builder_desk.look_where", "Look at the ground where it should go");
        if (!inside) return BuilderWords.outside();
        if (clash != null) return BuilderWords.clash(clash);
        if (order != null) return BuilderWords.overlap(order.name());
        if (!inWorld) return BuilderWords.outOfWorld();
        return null;
    }

    /** What the Builder has to clear away here. */
    GroundScan ground() {
        return ground;
    }

    Rotation rotation() {
        return ghost.rotation();
    }

    Mirror mirror() {
        return ghost.mirror();
    }

    Direction facing() {
        return ghost.rotation().rotate(ghost.mirror().mirror(Direction.NORTH));
    }

    // =========================================================================
    // Controls
    // =========================================================================

    void togglePin() {
        if (!placed()) return;
        pinned = !pinned;
        if (!pinned) lift = 0;
    }

    /** The house is ordered here and one more is to be placed: it follows the look again, turned as it is. */
    void next(BuilderPlanClient.Carried now) {
        carried = now;
        pinned = false;
        lift = 0;
        dirty = true;
    }

    void turn(boolean back) {
        if (back) {
            ghost.turnBack();
        } else {
            ghost.turn();
        }
    }

    void cycleMirror() {
        ghost.cycleMirror();
    }

    /** Arrow keys: one block across the ground. Pins it first, so it stops following the look. */
    void nudge(int dx, int dz) {
        if (!placed()) return;
        pinned = true;
        centreX += dx;
        centreZ += dz;
        dirty = true;
    }

    void raise(int dy) {
        if (pinned) {
            baseY += dy;
            dirty = true;
        } else {
            lift += dy;
        }
    }

    // =========================================================================
    // Ticking
    // =========================================================================

    void tick(Minecraft minecraft) {
        ClientLevel world = minecraft.level;
        if (world == null || minecraft.player == null) return;
        if (ghost.poll()) {
            dropBlocks();
            dirty = true;
        }
        BlueprintGhost.Shape shape = ghost.shape();
        if (shape == null) return;
        if (wantOrigin != null) {
            if (ghost.busy()) return;
            centreX = wantOrigin.getX() + shape.sizeX() / 2;
            centreZ = wantOrigin.getZ() + shape.sizeZ() / 2;
            baseY = wantOrigin.getY();
            wantOrigin = null;
            placed = true;
            dirty = true;
        }
        if (!pinned) follow(minecraft, world, shape);
        if (placed) {
            BlockPos now = new BlockPos(centreX - shape.sizeX() / 2, baseY, centreZ - shape.sizeZ() / 2);
            if (!now.equals(origin)) {
                origin = now;
                dirty = true;
            }
        }
        if (dirty && origin != null) {
            dirty = false;
            recheck = true;
            ground.start(shape.blueprint(), origin, carried.buildings());
        }
        if (origin != null && (recheck || sites != ConstructionSiteOutline.sites())) {
            // It moved, or an order came or went.
            recheck = false;
            sites = ConstructionSiteOutline.sites();
            check(world, shape);
            redDirty = true;
            frameDirty = true;
        }
        if (ground.step(world)) redDirty = true;
    }

    /**
     * Loose: the column in front of the face looked at, standing on the first ground below it
     * (a copied building with its floor level with that ground).
     */
    private void follow(Minecraft minecraft, ClientLevel world, BlueprintGhost.Shape shape) {
        Vec3 eye = minecraft.player.getEyePosition();
        Vec3 end = eye.add(minecraft.player.getViewVector(1.0F).scale(REACH));
        BlockHitResult hit = world.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE,
                minecraft.player));
        if (hit.getType() == HitResult.Type.MISS) return;
        BlockPos spot = hit.getBlockPos().relative(hit.getDirection());
        int y = spot.getY();
        for (int i = 0; i < GROUND_SEARCH && y > world.getMinBuildHeight(); i++) {
            BlockPos below = new BlockPos(spot.getX(), y - 1, spot.getZ());
            if (world.getBlockState(below).blocksMotion()) break;
            y--;
        }
        centreX = spot.getX();
        centreZ = spot.getZ();
        baseY = y - shape.floorSink() + lift;
        placed = true;
    }

    /** Ordered buildings by their whole box, border and registered buildings per column, like the desk's check. */
    private void check(ClientLevel world, BlueprintGhost.Shape shape) {
        int[] border = carried.border();
        int ox = origin.getX(), oy = origin.getY(), oz = origin.getZ();
        int sx = shape.sizeX(), sz = shape.sizeZ();
        order = ConstructionSiteOutline.overlapping(origin, sx, shape.sizeY(), sz);
        inWorld = oy >= world.getMinBuildHeight() && oy + shape.sizeY() <= world.getMaxBuildHeight();
        List<BuilderDeskMenu.BuildingRow> near = new ArrayList<>();
        for (BuilderDeskMenu.BuildingRow row : carried.buildings()) {
            if (row.shellMax().getX() >= ox && row.shellMin().getX() < ox + sx
                    && row.shellMax().getZ() >= oz && row.shellMin().getZ() < oz + sz) near.add(row);
        }
        inside = true;
        clash = null;
        redColumns.clear();
        for (int z = 0; z < sz; z++) {
            for (int x = 0; x < sx; x++) {
                int column = z * sx + x;
                if (shape.low()[column] < 0) continue;
                int wx = ox + x, wz = oz + z;
                int y0 = oy + shape.low()[column], y1 = oy + shape.high()[column];
                if (wx < border[0] || wx > border[2] || wz < border[1] || wz > border[3]) {
                    inside = false;
                    if (redColumns.size() < MAX_RED) redColumns.add(new int[] {x, y0 - oy, z, y1 - oy});
                    continue;
                }
                for (BuilderDeskMenu.BuildingRow row : near) {
                    if (wx < row.shellMin().getX() || wx > row.shellMax().getX()
                            || wz < row.shellMin().getZ() || wz > row.shellMax().getZ()) continue;
                    int lo = Math.max(y0, row.shellMin().getY()), hi = Math.min(y1, row.shellMax().getY());
                    if (lo > hi) continue;
                    if (clash == null) clash = row;
                    if (redColumns.size() < MAX_RED) redColumns.add(new int[] {x, lo - oy, z, hi - oy});
                }
            }
        }
    }

    // =========================================================================
    // Drawing
    // =========================================================================

    /** Draws the ghost; {@code cameraPos} is where the camera stands. Render thread. */
    void render(Minecraft minecraft, Vec3 cameraPos) {
        BlueprintGhost.Shape shape = ghost.shape();
        if (shape == null || origin == null || minecraft.level == null) return;
        if (!blocksBaked) bake(minecraft, minecraft.level, shape);
        if (redDirty) buildRed(shape);
        if (frameDirty) buildFrame(shape);

        Matrix4f modelView = new Matrix4f(RenderSystem.getModelViewMatrix()).translate(
                (float) (origin.getX() - cameraPos.x), (float) (origin.getY() - cameraPos.y),
                (float) (origin.getZ() - cameraPos.z));
        Matrix4f projection = RenderSystem.getProjectionMatrix();
        boolean good = valid();

        if (good) {
            GhostMesh.draw(List.of(blocks), modelView, projection, 0.75F, 1.0F, 0.8F, 0.55F);
        } else {
            GhostMesh.draw(List.of(blocks), modelView, projection, 1.0F, 0.6F, 0.55F, 0.55F);
        }

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        if (boxes != null) VillageModelView.drawBuffer(boxes, modelView, projection);
        VillageModelView.drawBuffer(red, modelView, projection);
        // The frame shows through everything, so the spot can be found behind hills and walls.
        RenderSystem.disableDepthTest();
        VillageModelView.drawBuffer(frame, modelView, projection);
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    /** The blocks (or column boxes for a big one) into a static buffer, once per turned shape. */
    private void bake(Minecraft minecraft, ClientLevel world, BlueprintGhost.Shape shape) {
        if (shape.prepared().capped()) {
            // Too big even here: column boxes (and no layers).
            blocksBaked = true;
            layer = -1;
            boxes = BlueprintGhost.buildBoxes(shape, BlueprintGhost.BOX_COLOR, 0);
            return;
        }
        if (!blocks.baking()) {
            blocks.start(BlueprintGhost.previewLevel(minecraft, world, shape), shape,
                    layer < 0 ? shape.prepared().cells() : layerCells(shape));
        }
        if (blocks.step(minecraft, RECORD_PER_FRAME, 0)) blocksBaked = true;
    }

    private void buildRed(BlueprintGhost.Shape shape) {
        redDirty = false;
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(4096)) {
            BufferBuilder out = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            for (int[] c : redColumns) {
                VillageModelView.box(out, c[0] - 0.01F, c[1] - 0.01F, c[2] - 0.01F, c[0] + 1.01F, c[3] + 1.01F,
                        c[2] + 1.01F, RED_COLUMN);
            }
            for (BuildOrderPayloads.SiteRow site : sites) {
                VillageModelView.overlapBox(out, origin, shape.sizeX(), shape.sizeY(), shape.sizeZ(), site, origin.getX(),
                        origin.getY(), origin.getZ(), RED_COLUMN);
            }
            for (int[] b : ground.busy() ? List.<int[]>of() : ground.seen()) {
                VillageModelView.box(out, b[0] - 0.02F, b[1] - 0.02F, b[2] - 0.02F, b[0] + 1.02F, b[1] + 1.02F,
                        b[2] + 1.02F, RED_BLOCK);
            }
            Foundation under = ground.foundation();
            if (valid() && under != null) VillageModelView.foundation(out, under, 0, 0, 0);
            red = VillageModelView.upload(red, out, VertexBuffer.Usage.DYNAMIC);
        }
    }

    private void buildFrame(BlueprintGhost.Shape shape) {
        frameDirty = false;
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(1024)) {
            BufferBuilder out = new BufferBuilder(bytes, VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
            VillageModelView.outline(out, 0, 0, 0, shape.sizeX(), shape.sizeY(), shape.sizeZ(),
                    valid() ? GOOD_LINE : BAD_LINE);
            for (BuildOrderPayloads.SiteRow site : sites) {
                BlockPos at = site.origin().subtract(origin);
                if (at.getX() > shape.sizeX() + ORDER_RANGE || at.getX() + site.sizeX() < -ORDER_RANGE
                        || at.getZ() > shape.sizeZ() + ORDER_RANGE || at.getZ() + site.sizeZ() < -ORDER_RANGE) continue;
                VillageModelView.outline(out, at.getX(), at.getY(), at.getZ(), at.getX() + site.sizeX(),
                        at.getY() + site.sizeY(), at.getZ() + site.sizeZ(), ORDER_LINE);
            }
            frame = VillageModelView.upload(frame, out, VertexBuffer.Usage.DYNAMIC);
        }
    }

    /** Layer view: the outside blocks below the layer, and every block of the layer itself. */
    private int[] layerCells(BlueprintGhost.Shape shape) {
        Blueprint blueprint = shape.blueprint();
        it.unimi.dsi.fastutil.ints.IntArrayList out = new it.unimi.dsi.fastutil.ints.IntArrayList();
        for (int i : shape.prepared().cells()) {
            if (blueprint.yOf(i) < layer) out.add(i);
        }
        if (layer < blueprint.sizeY()) {
            for (int z = 0; z < blueprint.sizeZ(); z++) {
                for (int x = 0; x < blueprint.sizeX(); x++) {
                    int i = blueprint.index(x, layer, z);
                    int p = blueprint.paletteIndex(i);
                    if (p != Blueprint.VOID && !blueprint.palette().get(p).isAir()) out.add(i);
                }
            }
        }
        return out.toIntArray();
    }

    /** One layer at a time (starting at the bottom), or the whole blueprint again. False when it is too big for that. */
    boolean toggleLayers() {
        BlueprintGhost.Shape shape = ghost.shape();
        if (layer < 0 && shape != null && shape.prepared().capped()) return false;
        layer = layer < 0 ? 0 : -1;
        dropBlocks();
        return true;
    }

    /** Sneak + scroll in layer view: the next layer up or down. */
    void stepLayer(int dir) {
        BlueprintGhost.Shape shape = ghost.shape();
        if (layer < 0 || shape == null) return;
        int next = Math.max(0, Math.min(shape.sizeY() - 1, layer + dir));
        if (next == layer) return;
        layer = next;
        dropBlocks();
    }

    /** The layer shown (0 = bottom), or -1 when the whole blueprint shows. */
    int layer() {
        return layer;
    }

    private void dropBlocks() {
        blocksBaked = false;
        blocks.close();
        if (boxes != null) boxes.close();
        boxes = null;
    }

    /** Frees every buffer and stops any turn being worked out. */
    void close() {
        dropBlocks();
        if (red != null) red.close();
        if (frame != null) frame.close();
        red = frame = null;
        ghost.close();
    }
}
