package com.alex.test.client;

import com.alex.test.network.BuildOrderPayloads;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.model.data.ModelData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Construction tape round every ordered build, for every player within {@link #RANGE} blocks:
 * oak fence posts standing on the ground in the ring of cells just outside the site (at the
 * corners and at most {@link #MAX_SPAN} blocks apart), and a band of yellow and black concrete
 * stripes, 3 pixels tall and 1 thick, strung between them just under their tops.
 *
 * <p>Drawn with the game's own fence model and concrete textures, lit by the world's light at
 * each post and shaded like any block a mob carries, so it darkens at night and in shade. Drawn
 * only, never placed: a real block would change the villagers' walking map and the building
 * checks, and could be left behind. The server sends the list ({@link BuildOrderPayloads.Sites})
 * on join, on a world change and whenever an order is added or cancelled, or a spot on it starts or
 * stops to need a player: those get a thin line round them.
 */
public final class ConstructionSiteOutline {
    private ConstructionSiteOutline() {}

    private static final double RANGE = 96, NAME_RANGE = 64;
    /** At most this many blocks between two posts along a side. */
    private static final int MAX_SPAN = 4;
    /** The band: from 12 to 15 pixels up the 16 pixel post, 1 pixel thick. */
    private static final float TAPE_LOW = 12 / 16F, TAPE_HIGH = 15 / 16F, TAPE_HALF = 0.5F / 16F;
    /** Each stripe is half a block (8 pixels) long, yellow then black. */
    private static final float STRIPE = 0.5F;
    /** How far a post looks up and down from the site's base for the ground. */
    private static final int SEARCH_UP = 6, SEARCH_DOWN = 12;
    /** The ground and the light at the posts are read again this often (game ticks): the Builder digs. */
    private static final long REFRESH_TICKS = 20;
    private static List<BuildOrderPayloads.SiteRow> sites = List.of();
    /** Per site: where its posts stand, and when the ground and light there were read. */
    private static final Map<UUID, Posts> POSTS = new HashMap<>();
    /** The tape's own vertex memory, kept for the game: it never draws through the shared buffers. */
    @Nullable private static ByteBufferBuilder bytes;
    /** The fence post's quads, made again when the model changes (a resource reload). */
    @Nullable private static BakedModel postModel;
    private static List<BakedQuad> postQuads = List.of();

    /** Posts in order round the site: cell x and z, the height each stands at, and the light there. */
    private record Posts(int[] x, int[] z, int[] ground, int[] light, long at) {}

    public static void set(List<BuildOrderPayloads.SiteRow> rows) {
        // The same list again (a status changed): it stays the same object, so nobody draws it anew.
        if (!sites.equals(rows)) sites = List.copyOf(rows);
        POSTS.clear();
    }

    /** Every ordered build in this world, for the previews of a new one; another object once something on it changed. */
    public static List<BuildOrderPayloads.SiteRow> sites() {
        return sites;
    }

    /** The first ordered build whose box meets this one ({@code size} blocks from {@code min} on), as the server checks; or null. */
    @Nullable
    public static BuildOrderPayloads.SiteRow overlapping(BlockPos min, int sizeX, int sizeY, int sizeZ) {
        for (BuildOrderPayloads.SiteRow site : sites) {
            BlockPos at = site.origin();
            if (min.getX() < at.getX() + site.sizeX() && min.getX() + sizeX > at.getX()
                    && min.getY() < at.getY() + site.sizeY() && min.getY() + sizeY > at.getY()
                    && min.getZ() < at.getZ() + site.sizeZ() && min.getZ() + sizeZ > at.getZ()) return site;
        }
        return null;
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        sites = List.of();
        POSTS.clear();
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        RenderLevelStageEvent.Stage stage = event.getStage();
        // The tape with the mobs, before water and glass, which are then drawn over it; the names last.
        boolean tape = stage == RenderLevelStageEvent.Stage.AFTER_ENTITIES;
        if (!tape && stage != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS || sites.isEmpty()) return;
        // Iris's shadow pass may run these stages too; the names go to the shared buffer.
        if (IrisShadowPass.active()) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.options.hideGui) return;
        Vec3 camera = event.getCamera().getPosition();
        if (tape) {
            drawTape(minecraft, level, event, camera);
            drawSpots(event, camera);
        } else drawNames(minecraft, event.getCamera(), camera);
    }

    // =========================================================================
    // Spots that need a player
    // =========================================================================

    /** A thin line round each block the Builder can't clear by himself (a full chest), in the colour of the site's name. */
    private static void drawSpots(RenderLevelStageEvent event, Vec3 camera) {
        MultiBufferSource.BufferSource buffers = null;
        VertexConsumer out = null;
        for (BuildOrderPayloads.SiteRow site : sites) {
            for (BlockPos spot : site.spots()) {
                if (spot.distToCenterSqr(camera) > NAME_RANGE * NAME_RANGE) continue;
                AABB box = new AABB(spot).inflate(0.01);
                if (!event.getFrustum().isVisible(box)) continue;
                if (out == null) {
                    if (bytes == null) bytes = new ByteBufferBuilder(1 << 16);
                    buffers = MultiBufferSource.immediate(bytes);
                    out = buffers.getBuffer(RenderType.lines());
                }
                LevelRenderer.renderLineBox(event.getPoseStack(), out, box.move(-camera.x, -camera.y, -camera.z),
                        0.91F, 0.69F, 0.25F, 1.0F);
            }
        }
        if (buffers != null) buffers.endBatch();
    }

    // =========================================================================
    // Posts and tape
    // =========================================================================

    private static void drawTape(Minecraft minecraft, ClientLevel level, RenderLevelStageEvent event, Vec3 camera) {
        long now = level.getGameTime();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = null;
        VertexConsumer out = null;
        List<BakedQuad> post = List.of();
        TextureAtlasSprite yellow = null, black = null;
        for (BuildOrderPayloads.SiteRow site : sites) {
            BlockPos origin = site.origin();
            double x0 = origin.getX() - 1 - camera.x, z0 = origin.getZ() - 1 - camera.z;
            double x1 = x0 + site.sizeX() + 2, z1 = z0 + site.sizeZ() + 2;
            // Flat distance from the camera to the nearest point of the site.
            double dx = Math.max(Math.max(x0, -x1), 0), dz = Math.max(Math.max(z0, -z1), 0);
            if (dx * dx + dz * dz > RANGE * RANGE) continue;
            AABB box = new AABB(origin.getX() - 1, origin.getY() - SEARCH_DOWN, origin.getZ() - 1,
                    origin.getX() + site.sizeX() + 1, origin.getY() + SEARCH_UP + 2, origin.getZ() + site.sizeZ() + 1);
            if (!event.getFrustum().isVisible(box)) continue;
            if (out == null) {
                if (bytes == null) bytes = new ByteBufferBuilder(1 << 16);
                buffers = MultiBufferSource.immediate(bytes);
                // Block textures on the entity shader: lit by the light map and the sun's angle, like a falling block.
                out = buffers.getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS));
                post = postQuads(minecraft);
                yellow = sprite(minecraft, Blocks.YELLOW_CONCRETE.defaultBlockState());
                black = sprite(minecraft, Blocks.BLACK_CONCRETE.defaultBlockState());
            }
            draw(out, pose, posts(level, site, now, at), camera, post, yellow, black);
        }
        if (buffers != null) buffers.endBatch();
    }

    /** Each post, then the band from it to the next post round the site. */
    private static void draw(VertexConsumer out, PoseStack pose, Posts posts, Vec3 camera, List<BakedQuad> post,
                             TextureAtlasSprite yellow, TextureAtlasSprite black) {
        int count = posts.x().length;
        float along = 0;
        for (int i = 0; i < count; i++) {
            int j = (i + 1) % count;
            double cx = posts.x()[i] - camera.x, cy = posts.ground()[i] - camera.y, cz = posts.z()[i] - camera.z;
            pose.pushPose();
            pose.translate(cx, cy, cz);
            PoseStack.Pose here = pose.last();
            for (BakedQuad quad : post) {
                out.putBulkData(here, quad, 1F, 1F, 1F, 1F, posts.light()[i], OverlayTexture.NO_OVERLAY);
            }
            pose.popPose();
            // From the middle of this post to the middle of the next.
            float ax = (float) (cx + 0.5), ay = (float) cy, az = (float) (cz + 0.5);
            float bx = (float) (posts.x()[j] - camera.x + 0.5), by = (float) (posts.ground()[j] - camera.y);
            float bz = (float) (posts.z()[j] - camera.z + 0.5);
            float length = (float) Math.sqrt((bx - ax) * (bx - ax) + (bz - az) * (bz - az));
            band(out, pose.last(), ax, ay, az, bx, by, bz, length, along, posts.light()[i], posts.light()[j], yellow, black);
            along += length;
        }
    }

    /**
     * The striped band from post a to post b: a thin box per stripe, its faces textured with the
     * concrete at one block per picture (pixels stay pixel sized). {@code along} is how far round
     * the site a stands, so the stripes run on round the corners; the ends sit inside the posts.
     */
    private static void band(VertexConsumer out, PoseStack.Pose pose, float ax, float ay, float az, float bx, float by,
                             float bz, float length, float along, int lightA, int lightB,
                             TextureAtlasSprite yellow, TextureAtlasSprite black) {
        if (length <= 0) return;
        float dx = (bx - ax) / length, dz = (bz - az) / length;
        // Level and sideways: the way the band's two faces look.
        float nx = -dz, nz = dx;
        float ox = nx * TAPE_HALF, oz = nz * TAPE_HALF;
        for (int k = (int) Math.floor(along / STRIPE); k * STRIPE < along + length; k++) {
            float s0 = Math.max(k * STRIPE - along, 0), s1 = Math.min((k + 1) * STRIPE - along, length);
            if (s1 <= s0) continue;
            TextureAtlasSprite sprite = (k & 1) == 0 ? yellow : black;
            // The light of the nearer post.
            int light = s0 + s1 < length ? lightA : lightB;
            float u0 = sprite.getU(s0 + along - k * STRIPE), u1 = sprite.getU(s1 + along - k * STRIPE);
            float vHigh = sprite.getV(1 - TAPE_HIGH), vLow = sprite.getV(1 - TAPE_LOW);
            float vBack = sprite.getV(0.5F - TAPE_HALF), vFront = sprite.getV(0.5F + TAPE_HALF);
            float x0 = ax + dx * s0, z0 = az + dz * s0, y0 = ay + (by - ay) * s0 / length;
            float x1 = ax + dx * s1, z1 = az + dz * s1, y1 = ay + (by - ay) * s1 / length;
            // Front and back.
            for (int side = -1; side <= 1; side += 2) {
                float sx = ox * side, sz = oz * side;
                vertex(out, pose, x0 + sx, y0 + TAPE_LOW, z0 + sz, u0, vLow, light, nx * side, 0, nz * side);
                vertex(out, pose, x1 + sx, y1 + TAPE_LOW, z1 + sz, u1, vLow, light, nx * side, 0, nz * side);
                vertex(out, pose, x1 + sx, y1 + TAPE_HIGH, z1 + sz, u1, vHigh, light, nx * side, 0, nz * side);
                vertex(out, pose, x0 + sx, y0 + TAPE_HIGH, z0 + sz, u0, vHigh, light, nx * side, 0, nz * side);
            }
            // Top and bottom edges.
            for (int up = -1; up <= 1; up += 2) {
                float y = up > 0 ? TAPE_HIGH : TAPE_LOW;
                vertex(out, pose, x0 - ox, y0 + y, z0 - oz, u0, vBack, light, 0, up, 0);
                vertex(out, pose, x1 - ox, y1 + y, z1 - oz, u1, vBack, light, 0, up, 0);
                vertex(out, pose, x1 + ox, y1 + y, z1 + oz, u1, vFront, light, 0, up, 0);
                vertex(out, pose, x0 + ox, y0 + y, z0 + oz, u0, vFront, light, 0, up, 0);
            }
        }
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float u, float v,
                               int light, float nx, float ny, float nz) {
        out.addVertex(pose, x, y, z).setColor(255, 255, 255, 255).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose, nx, ny, nz);
    }

    /** An unconnected oak fence: just its post, as the game's model draws it. */
    private static List<BakedQuad> postQuads(Minecraft minecraft) {
        BlockState fence = Blocks.OAK_FENCE.defaultBlockState();
        BakedModel model = minecraft.getBlockRenderer().getBlockModel(fence);
        if (model != postModel) {
            List<BakedQuad> quads = new ArrayList<>();
            RandomSource random = RandomSource.create();
            for (Direction side : Direction.values()) {
                random.setSeed(42L);
                quads.addAll(model.getQuads(fence, side, random, ModelData.EMPTY, null));
            }
            random.setSeed(42L);
            quads.addAll(model.getQuads(fence, null, random, ModelData.EMPTY, null));
            postModel = model;
            postQuads = List.copyOf(quads);
        }
        return postQuads;
    }

    /** A block's picture as its model has it (a resource pack's own included). */
    private static TextureAtlasSprite sprite(Minecraft minecraft, BlockState state) {
        return minecraft.getBlockRenderer().getBlockModel(state).getParticleIcon(ModelData.EMPTY);
    }

    // =========================================================================
    // Where the posts stand
    // =========================================================================

    /** The site's posts: kept, the ground and light at them read again every {@link #REFRESH_TICKS}. */
    private static Posts posts(ClientLevel level, BuildOrderPayloads.SiteRow site, long now, BlockPos.MutableBlockPos at) {
        Posts kept = POSTS.get(site.id());
        if (kept != null && now >= kept.at() && now - kept.at() < REFRESH_TICKS) return kept;
        int[][] cells = SiteTapeLayout.posts(site.origin().getX(), site.origin().getZ(), site.sizeX(), site.sizeZ(),
                MAX_SPAN);
        int count = cells.length;
        int[] xs = new int[count], zs = new int[count], ground = new int[count], light = new int[count];
        for (int i = 0; i < count; i++) {
            xs[i] = cells[i][0];
            zs[i] = cells[i][1];
            ground[i] = ground(level, at, xs[i], zs[i], site.origin().getY());
            light[i] = light(level, at, xs[i], ground[i], zs[i]);
        }
        Posts made = new Posts(xs, zs, ground, light, now);
        POSTS.put(site.id(), made);
        return made;
    }

    /**
     * The height a post stands at in this column: the open cell over the ground nearest the
     * site's base. A wall or cliff taller than {@link #SEARCH_UP}, or no ground found, leaves
     * it at the base.
     */
    private static int ground(ClientLevel level, BlockPos.MutableBlockPos at, int x, int z, int base) {
        if (!level.hasChunk(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z))) return base;
        int y = base;
        if (holds(level, at.set(x, y, z))) {
            for (int i = 0; i < SEARCH_UP; i++) {
                if (!holds(level, at.set(x, ++y, z))) return y;
            }
            return base;
        }
        for (int i = 0; i < SEARCH_DOWN; i++) {
            if (holds(level, at.set(x, y - 1, z))) return y;
            y--;
        }
        return base;
    }

    /** Ground a post stands on: anything solid underfoot, or water. Never leaves or a tree trunk. */
    private static boolean holds(ClientLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)) return false;
        return !state.getFluidState().isEmpty() || !state.getCollisionShape(level, pos).isEmpty();
    }

    /** The world's light at a post: its own cell's, or the cell above's where brighter (a post stuck in a wall). */
    private static int light(ClientLevel level, BlockPos.MutableBlockPos at, int x, int y, int z) {
        int here = LevelRenderer.getLightColor(level, at.set(x, y, z));
        int above = LevelRenderer.getLightColor(level, at.set(x, y + 1, z));
        return LightTexture.pack(Math.max(LightTexture.block(here), LightTexture.block(above)),
                Math.max(LightTexture.sky(here), LightTexture.sky(above)));
    }

    // =========================================================================
    // Names
    // =========================================================================

    /** Each order's name over its site, facing the camera, readable from afar; within {@link #NAME_RANGE}. */
    private static void drawNames(Minecraft minecraft, net.minecraft.client.Camera camera, Vec3 at) {
        net.minecraft.client.gui.Font font = minecraft.font;
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        PoseStack pose = new PoseStack();
        for (BuildOrderPayloads.SiteRow site : sites) {
            double x = site.origin().getX() + site.sizeX() / 2.0 - at.x;
            double y = site.origin().getY() + site.sizeY() + 0.6 - at.y;
            double z = site.origin().getZ() + site.sizeZ() / 2.0 - at.z;
            double distance = Math.sqrt(x * x + y * y + z * z);
            if (distance > NAME_RANGE) continue;
            float scale = 0.025F * (float) Math.max(1.0, distance / 12.0);
            pose.pushPose();
            pose.translate(x, y, z);
            pose.mulPose(camera.rotation());
            pose.scale(scale, -scale, scale);
            String text = site.name();
            font.drawInBatch(text, -font.width(text) / 2.0F, 0, 0xFFE8B040, false, pose.last().pose(), buffers,
                    net.minecraft.client.gui.Font.DisplayMode.SEE_THROUGH, 0x50000000,
                    net.minecraft.client.renderer.LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
        buffers.endBatch();
    }
}
