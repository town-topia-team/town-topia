package com.alex.test.client;

import com.alex.test.Tr;
import com.alex.test.entity.merchant.MerchantPropEntity;
import com.alex.test.entity.merchant.MerchantWares;
import com.alex.test.entity.merchant.StallMerchant;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * A merchant's price on his rugs (docs/features/visitors/2026-12-19-merchant-rug-prices.plan.md part B): each item drawn
 * at a rug spot notes where it lies ({@link #note}, from {@link MerchantStockLayer}); looking at one from up to
 * {@link #REACH} blocks shows one line under the crosshair: "Diamond: 8 emeralds, 2 left". Drawing only, nothing to click.
 */
public final class MerchantRugPrices {

    private MerchantRugPrices() {}

    static final double REACH = 6.0;
    /** How far off the look line (blocks, at the item) still counts as looking at it. */
    private static final double AIM = 0.22;
    /** A spot not drawn for this long is forgotten (ms). */
    private static final long KEEP_MS = 250;

    private record Seen(int entityId, int spot, Vec3 at, long when) {}

    private static final Map<Long, Seen> SEEN = new HashMap<>();

    /** An item at rug spot {@code spot} (1-based) of {@code entity} is drawn at {@code at} (world). */
    static void note(Entity entity, int spot, Vec3 at) {
        if (IrisShadowPass.active()) return;                   // the shadow pass draws from elsewhere
        long key = ((long) entity.getId() << 8) | spot, now = System.currentTimeMillis();
        SEEN.put(key, new Seen(entity.getId(), spot, at, now));
        // today's rare ware twinkles now and then on his rug (plan 2026-12-19-merchant-rare-item-tidy A);
        // not while paused: particles do not move then, so they would pile up and burst out on unpause
        if (Minecraft.getInstance().isPaused()) return;
        Long last = SPARKLED.get(key);
        if (last != null && now - last < SPARKLE_MS) return;
        SPARKLED.put(key, now);
        if (last == null) return;                              // first sight: wait one beat
        StallMerchant m = merchantOf(entity);
        if (m == null) return;
        List<MerchantWares.Spot> spots = m.wareSpots();
        if (spot < 1 || spot > spots.size() || !spots.get(spot - 1).rare() || spots.get(spot - 1).left() <= 0) return;
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        var r = level.getRandom();
        level.addParticle(net.minecraft.core.particles.ParticleTypes.WAX_OFF, at.x + (r.nextDouble() - 0.5) * 0.4,
                at.y + 0.15 + r.nextDouble() * 0.25, at.z + (r.nextDouble() - 0.5) * 0.4, 0, 0.02, 0);
        if (SPARKLED.size() > 256) SPARKLED.clear();
    }

    /** When each rug spot last twinkled; one sparkle per spot this often. */
    private static final Map<Long, Long> SPARKLED = new HashMap<>();
    private static final long SPARKLE_MS = 700;

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null || mc.level == null || SEEN.isEmpty()) return;
        long now = System.currentTimeMillis();
        Vec3 eye = mc.player.getEyePosition(event.getPartialTick().getGameTimeDeltaPartialTick(true));
        Vec3 look = mc.player.getViewVector(1f);
        Seen best = null;
        double bestOff = AIM;
        for (Iterator<Seen> it = SEEN.values().iterator(); it.hasNext(); ) {
            Seen s = it.next();
            if (now - s.when() > KEEP_MS) {
                it.remove();
                continue;
            }
            Vec3 to = s.at().subtract(eye);
            double along = to.dot(look);
            if (along <= 0 || along > REACH) continue;
            double off = to.subtract(look.scale(along)).length();
            if (off < bestOff) {
                bestOff = off;
                best = s;
            }
        }
        if (best == null) return;
        // not through a wall or the counter: the line of sight to it must be clear
        Vec3 target = best.at().add(0, 0.05, 0);
        HitResult wall = mc.level.clip(new ClipContext(eye, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        if (wall.getType() == HitResult.Type.BLOCK && wall.getLocation().distanceToSqr(target) > 0.04) return;
        StallMerchant m = merchantOf(mc.level.getEntity(best.entityId()));
        if (m == null) return;
        List<MerchantWares.Spot> spots = m.wareSpots();
        if (best.spot() < 1 || best.spot() > spots.size()) return;
        MerchantWares.Spot spot = spots.get(best.spot() - 1);
        if (spot.price() <= 0 || spot.left() <= 0) return;
        draw(event, mc, spot);
    }

    private static StallMerchant merchantOf(Entity e) {
        if (e instanceof StallMerchant m) return m;
        if (e instanceof MerchantPropEntity p) return p.ownerHere();
        return null;
    }

    private static void draw(RenderGuiEvent.Post event, Minecraft mc, MerchantWares.Spot spot) {
        ItemStack item = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(spot.id())));
        // his only map is an explorer map (MerchantShop): "Map" alone does not say what it leads to
        String base = "minecraft:filled_map".equals(spot.id())
                ? Tr.s("hud.dynamicvillages.rug_price.explorer_map", "Explorer Map") : item.getHoverName().getString();
        String name = base + (spot.lot() > 1 ? " x" + spot.lot() : "");
        String price = spot.price() == 1 ? Tr.s("hud.dynamicvillages.rug_price.one", "%s: 1 emerald, %s left", name, spot.left())
                : Tr.s("hud.dynamicvillages.rug_price", "%1$s: %2$s emeralds, %3$s left", name, spot.price(), spot.left());
        var graphics = event.getGuiGraphics();
        var font = mc.font;
        int width = 20 + font.width(price) + 8;
        int x = (graphics.guiWidth() - width) / 2;
        int y = graphics.guiHeight() / 2 + 14;                  // under the crosshair
        graphics.fill(x - 1, y - 1, x + width + 1, y + 21, 0xFF080808);
        graphics.fill(x, y, x + width, y + 20, 0xFF454545);
        graphics.fill(x + 1, y + 1, x + width - 1, y + 19, 0xF0202020);
        graphics.fill(x + 1, y + 18, x + width - 1, y + 19, 0xFF6BAF72);
        graphics.renderFakeItem(new ItemStack(net.minecraft.world.item.Items.EMERALD), x + 3, y + 2);
        graphics.drawString(font, price, x + 22, y + 6, 0xFFF3F3F3, false);
        if (spot.rare()) {                                      // gold edge and a word under it
            graphics.fill(x + 1, y + 18, x + width - 1, y + 19, 0xFFE8C04A);
            String rare = Tr.s("hud.dynamicvillages.rug_price.rare", "\u2605 Rare find today");
            graphics.drawString(font, rare, (graphics.guiWidth() - font.width(rare)) / 2, y + 23, 0xFFE8C04A, true);
        }
    }
}
