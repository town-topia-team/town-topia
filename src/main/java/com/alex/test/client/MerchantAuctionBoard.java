package com.alex.test.client;

import com.alex.test.Tr;
import com.alex.test.client.gui.LegacyGui;
import com.alex.test.entity.merchant.StallDisplayEntity;
import com.alex.test.entity.visitor.VisitorEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.util.LightCoordsUtil;

/**
 * The Large Merchant's auction notice board (docs/features/visitors/2026-12-19-merchant-auction.plan.md R5): while an
 * auction runs, a small board on an oak post stands one tile past his outer chests on the counter row (his right, else
 * his left, else beside the customer's tile), the lot turning in front of it. Looking at it shows one card: the lot, the
 * top bid and the time left. Drawn only, never a block: the walking map and the building checks never see it. The state
 * comes from {@link VisitorEntity#auctionBoard()} (synced to everyone, not only to open screens).
 */
public final class MerchantAuctionBoard {

    private MerchantAuctionBoard() {}

    /** Frame tiles (right, forward) tried in order: past the outer chests, then beside the customer. */
    private static final int[][] TILES = {{2, 1}, {-2, 1}, {1, 2}, {-1, 2}};
    static final double REACH = 6.0;
    private static final double AIM = 0.45;

    private static final class Place {
        @Nullable Vec3 at;          // the post's foot (world)
        float yaw;                  // the board's front faces his forward
        int check;
    }

    private static final Map<VisitorEntity, Place> PLACES = new WeakHashMap<>();
    /** Where boards were drawn this last moment, for the look-at card. */
    private static final Map<VisitorEntity, Long> DRAWN = new WeakHashMap<>();

    /** The synced board: the lot, the top bid, the game time bidding closes, the leader's name. */
    public record Board(String lotId, int top, long closes, String leader) {
        @Nullable
        static Board parse(String s) {
            if (s == null || s.isEmpty()) return null;
            String[] p = s.split("\\|", 4);
            if (p.length < 4) return null;
            try {
                return new Board(p[0], Integer.parseInt(p[1]), Long.parseLong(p[2]), p[3]);
            } catch (NumberFormatException bad) {
                return null;
            }
        }
    }

    private static final BlockDisplayContext BLOCK_DISPLAY = BlockDisplayContext.create();
    private static BlockModelResolver blockResolver;

    /**
     * A block's own model as one piece where {@code pose} stands, in the light given: 1.21.1's
     * {@code renderSingleBlock}. As {@code ViewBlocks.submitBlock}, which is always full bright.
     */
    private static void block(BlockState state, PoseStack pose, SubmitNodeCollector out, int light, int outline) {
        if (blockResolver == null) blockResolver = new BlockModelResolver(Minecraft.getInstance().getModelManager());
        BlockModelRenderState model = new BlockModelRenderState();
        blockResolver.update(model, state, BLOCK_DISPLAY);
        model.submit(pose, out, light, OverlayTexture.NO_OVERLAY, outline);
    }

    /**
     * From {@link VisitorMerchantRenderer}: the board beside his stall, in the merchant's render frame.
     * {@code outline}: the merchant's own (0: none), as the board was drawn into his buffers on 1.21.1 and so stood
     * inside his outline while he glowed.
     */
    public static void render(VisitorEntity m, float partialTick, PoseStack pose, SubmitNodeCollector out, int outline) {
        Board board = Board.parse(m.auctionBoard());
        if (board == null) return;
        Place place = PLACES.computeIfAbsent(m, k -> new Place());
        if (--place.check <= 0) {
            place.check = 20;
            find(m, place);
        }
        if (place.at == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (!IrisShadowPass.active()) DRAWN.put(m, System.currentTimeMillis());
        double ex = Mth.lerp(partialTick, m.xOld, m.getX()), ey = Mth.lerp(partialTick, m.yOld, m.getY()),
                ez = Mth.lerp(partialTick, m.zOld, m.getZ());
        int light = LightCoordsUtil.getLightCoords(mc.level, BlockPos.containing(place.at.add(0, 0.5, 0)));
        pose.pushPose();
        pose.translate(place.at.x - ex, place.at.y - ey, place.at.z - ez);
        pose.rotate(Axis.YP.rotationDegrees(-place.yaw));
        // the post: an oak fence post, a little thinner
        pose.pushPose();
        pose.translate(0.1, 0, 0.1);
        pose.scale(0.8f, 1.0f, 0.8f);
        pose.translate(-0.5, 0, -0.5);
        block(Blocks.OAK_FENCE.defaultBlockState(), pose, out, light, outline);
        pose.popPose();
        // the board: a thin plank panel on top, a dark frame behind
        pose.pushPose();
        pose.translate(0, 0.95, 0);
        pose.scale(0.85f, 0.6f, 0.08f);
        pose.translate(-0.5, 0, -0.5);
        block(Blocks.SPRUCE_PLANKS.defaultBlockState(), pose, out, light, outline);
        pose.popPose();
        pose.pushPose();
        pose.translate(0, 1.0, 0.04);
        pose.scale(0.72f, 0.5f, 0.02f);
        pose.translate(-0.5, 0, -0.5);
        block(Blocks.BIRCH_PLANKS.defaultBlockState(), pose, out, light, outline);
        pose.popPose();
        // the lot, turning slowly in front of the board
        ItemStack lot = lotStack(board.lotId());
        float turn = (mc.level.getGameTime() % 160 + partialTick) * (360f / 160f);
        pose.pushPose();
        pose.translate(0, 1.25, 0.16);
        pose.rotate(Axis.YP.rotationDegrees(turn));
        pose.scale(0.42f, 0.42f, 0.42f);
        // 26.3 lays an item out into a state first; a new one each time, it is kept until drawn later in the frame
        ItemStackRenderState item = new ItemStackRenderState();
        mc.getItemModelResolver().updateForTopItem(item, lot, ItemDisplayContext.FIXED, mc.level, null, m.getId());
        item.submit(pose, out, light, OverlayTexture.NO_OVERLAY, outline);
        pose.popPose();
        pose.popPose();
    }

    /** His stand and forward from his goods' display (it sits on his stand, the barrel one block forward). */
    private static void find(VisitorEntity m, Place place) {
        place.at = null;
        for (StallDisplayEntity d : m.level().getEntitiesOfClass(StallDisplayEntity.class, m.getBoundingBox().inflate(4),
                d -> d.ownerHere() == m)) {
            float y = d.getYRot() * Mth.DEG_TO_RAD;
            int fx = Math.round(-Mth.sin(y)), fz = Math.round(Mth.cos(y));
            if (Math.abs(fx) + Math.abs(fz) != 1) return;
            int rx = -fz, rz = fx;                              // his right: forward turned clockwise
            BlockPos stand = BlockPos.containing(d.getX(), d.getY() + 0.5, d.getZ());
            for (int[] t : TILES) {
                BlockPos at = stand.offset(t[0] * rx + t[1] * fx, 0, t[0] * rz + t[1] * fz);
                var level = m.level();
                if (!level.getBlockState(at).getCollisionShape(level, at).isEmpty()
                        || !level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()
                        || !level.getBlockState(at.below()).isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP)) continue;
                place.at = Vec3.atBottomCenterOf(at);
                place.yaw = (float) (Math.atan2(fx, fz) * 180 / Math.PI);
                return;
            }
            return;
        }
    }

    static ItemStack lotStack(String id) { return com.alex.test.village.visitors.MerchantGames.lotDisplayStack(id); }

    /**
     * Time left to bid, the same words on the board and his screen: hours rounded to the nearest, "Last hour" under
     * 1000 ticks. {@code ticksToClose}: until bidding closes, not until he leaves.
     */
    public static String timeText(long ticksToClose) {
        if (ticksToClose < com.alex.test.entity.merchant.MerchantAuction.LAST_HOUR)
            return Tr.s("screen.dynamicvillages.merchant.auction.last_hour", "Last hour! Going once...");
        long hours = Math.max(1, (ticksToClose + 500) / 1000);
        return hours == 1 ? Tr.s("screen.dynamicvillages.merchant.auction.one_hour", "About 1 hour left")
                : Tr.s("screen.dynamicvillages.merchant.auction.hours", "About %s hours left", hours);
    }

    // ---------------------------------------------------------------- the look-at card

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() != null || mc.player == null || mc.level == null || DRAWN.isEmpty()) return;
        long now = System.currentTimeMillis();
        Vec3 eye = mc.player.getEyePosition(event.getPartialTick().getGameTimeDeltaPartialTick(true));
        Vec3 look = mc.player.getViewVector(1f);
        VisitorEntity best = null;
        Vec3 bestAt = null;
        double bestOff = AIM;
        for (var e : DRAWN.entrySet()) {
            if (now - e.getValue() > 250) continue;
            Place place = PLACES.get(e.getKey());
            if (place == null || place.at == null) continue;
            Vec3 at = place.at.add(0, 1.2, 0);
            Vec3 to = at.subtract(eye);
            double along = to.dot(look);
            if (along <= 0 || along > REACH) continue;
            double off = to.subtract(look.scale(along)).length();
            if (off < bestOff) {
                bestOff = off;
                best = e.getKey();
                bestAt = at;
            }
        }
        if (best == null) return;
        HitResult wall = mc.level.clip(new ClipContext(eye, bestAt, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        if (wall.getType() == HitResult.Type.BLOCK && wall.getLocation().distanceToSqr(bestAt) > 0.25) return;
        Board board = Board.parse(best.auctionBoard());
        if (board == null) return;
        ItemStack lot = lotStack(board.lotId());
        String name = com.alex.test.village.visitors.MerchantGames.lotName(board.lotId()).getString();
        String first = Tr.s("hud.dynamicvillages.auction_board", "Auction: %s", name);
        String bid = board.top() <= 0 ? Tr.s("hud.dynamicvillages.auction_board.none", "No bids yet")
                : Tr.s("hud.dynamicvillages.auction_board.top", "Top bid %1$s by %2$s", board.top(), board.leader());
        String time = timeText(Math.max(0, board.closes() - mc.level.getGameTime()));
        String second = bid + ", " + time;
        var g = event.getGuiGraphics();
        var font = mc.font;
        int width = 22 + Math.max(font.width(first), font.width(second)) + 8;
        int x = (g.guiWidth() - width) / 2, y = g.guiHeight() / 2 + 14;
        g.fill(x - 1, y - 1, x + width + 1, y + 27, 0xFF080808);
        g.fill(x, y, x + width, y + 26, 0xFF454545);
        g.fill(x + 1, y + 1, x + width - 1, y + 25, 0xF0202020);
        g.fill(x + 1, y + 24, x + width - 1, y + 25, 0xFFE8C04A);
        g.fakeItem(lot, x + 3, y + 4);
        LegacyGui.text(g, font, first, x + 22, y + 3, 0xFFE8C04A, false);
        LegacyGui.text(g, font, second, x + 22, y + 14, 0xFFF3F3F3, false);
    }
}
