package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.enchanter.EnchanterTrance;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;

import java.util.function.Function;

/**
 * What an enchanter's trance looks like to this client's own player besides the clips ({@link EnchanterTranceClient}):
 * the head that turns to them, on top of whatever the clip does with it, the eyes going white ({@link EnchanterEyesLayer})
 * and the light dimming round the screen's edge.
 */
@Mod.EventBusSubscriber(modid = DynamicVillages.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class EnchanterTranceLook {
    /** The furthest the head turns off the way the body faces, on top of the clip; the omen's goes further than a neck should. */
    private static final float MAX_TURN = 70f, OMEN_TURN = 100f;
    /** To its right only this far while it hangs: the arm the book holds it by is there. */
    private static final float MAX_RIGHT = 45f;
    /** Degrees a tick: snapping round when it notices you, creeping after you while it hangs from the book. */
    private static final float SNAP = 45f, CREEP = 2.5f, SLOWLY = 5.5f, EASY = 9f;
    /** The same when the book grabs it out of its look at you, or lets it fall: gone before the body whips round. */
    private static final float TORN_AWAY = 30f;
    /** The omen looks at you from here to there, in clip ticks after the blend in: first it stops dead, then only the head comes round. */
    private static final int OMEN_LOOK_FROM = 10, OMEN_LOOK_TO = 29;
    /** Taken: the head finds you once it has been yanked up. Slammed shut: it looks up at you and smiles. */
    private static final int TAKEN_LOOK_FROM = 35, SLAM_LOOK_FROM = 34, SLAM_LOOK_TO = 52;
    /** Taken: it holds out against the book until here; then the eyes roll white and it is plucked off its feet. */
    private static final int TAKEN_WHITE_FROM = 21;

    private static final ResourceLocation VIGNETTE = new ResourceLocation("textures/misc/vignette.png");
    /** How dark the edge of the screen gets while the book has it. */
    private static final float DARKEST = 0.75f;

    private EnchanterTranceLook() {}

    /** Every client tick of a villager EnchanterTranceClient follows; {@code clip}: clip ticks into the phase's clip. */
    static void tick(NpcEntity npc, Player player, EnchanterTrance.Phase phase, double clip) {
        boolean looks = switch (phase) {
            case OMEN -> clip >= OMEN_LOOK_FROM && clip < OMEN_LOOK_TO;
            // Torn away from you as the book grabs, then slowly round again.
            case TAKEN -> clip >= TAKEN_LOOK_FROM;
            case HOLLOW, TWITCH -> true;
            case SLAM -> clip >= SLAM_LOOK_FROM && clip < SLAM_LOOK_TO;
            default -> false;
        };
        float to = 0f;
        if (looks) {
            double yaw = Math.toDegrees(Math.atan2(player.getZ() - npc.getZ(), player.getX() - npc.getX())) - 90.0;
            float most = phase == EnchanterTrance.Phase.OMEN ? OMEN_TURN : MAX_TURN;
            float right = phase.possessed() ? MAX_RIGHT : most;
            to = Mth.clamp((float) Mth.wrapDegrees(yaw - npc.yBodyRot), -most, right);
        }
        float pace = switch (phase) {
            case OMEN -> looks ? SNAP : EASY;
            case HOLLOW, TWITCH -> CREEP;
            case TAKEN -> looks ? CREEP : TORN_AWAY;
            case DROPPED -> TORN_AWAY;
            case SLAM -> looks ? SLOWLY : EASY;
            default -> EASY;
        };
        npc.tranceTurnBefore = npc.tranceTurn;
        // Eased at the end of the way, never faster than its pace; the snap stops dead, torn away it does not linger.
        npc.tranceTurn += Mth.clamp((to - npc.tranceTurn) * (pace >= TORN_AWAY ? 1f : 0.45f), -pace, pace);
        if (!looks && Math.abs(npc.tranceTurn) < 0.05f) npc.tranceTurn = 0f;

        // White from the yank up to the drop, or to the book slamming shut.
        boolean white = phase == EnchanterTrance.Phase.TAKEN && clip >= TAKEN_WHITE_FROM || phase == EnchanterTrance.Phase.HOLLOW
                || phase == EnchanterTrance.Phase.TWITCH
                || phase == EnchanterTrance.Phase.SLAM && clip < VillagerAnimationState.ENCH_SLAM_SHUT_TICKS;
        npc.tranceEyesBefore = npc.tranceEyes;
        npc.tranceEyes = Mth.clamp(npc.tranceEyes + (white ? 0.34f : -0.34f), 0f, 1f);
    }

    /** Whether nothing of it shows any more: the head is back and the eyes are its own. */
    static boolean isOver(NpcEntity npc) {
        return npc.tranceTurn == 0f && npc.tranceTurnBefore == 0f && npc.tranceEyes == 0f && npc.tranceEyesBefore == 0f;
    }

    /** Off at once: another world, or it is gone. */
    static void clear(NpcEntity npc) {
        npc.tranceTurn = npc.tranceTurnBefore = npc.tranceEyes = npc.tranceEyesBefore = 0f;
    }

    /** Turns the head to the player, after the clips have posed the bones ({@link VillagerGeoModel}). */
    static void apply(NpcEntity npc, Function<String, GeoBone> bones, float partialTick) {
        float turn = Mth.lerp(partialTick, npc.tranceTurnBefore, npc.tranceTurn);
        if (turn == 0f) return;
        GeoBone head = bones.apply("head");
        if (head == null) return;
        // About the upright, not the neck: a head the clip tilts keeps its tilt whichever side it turns to.
        Quaternionf chest = new Quaternionf();
        for (GeoBone bone = head.getParent(); bone != null; bone = bone.getParent()) chest.premul(turnOf(bone));
        Quaternionf turned = new Quaternionf(chest).conjugate().rotateY(-turn * Mth.DEG_TO_RAD).mul(chest).mul(turnOf(head));
        // Through a matrix: joml reads these angles wrongly from a quaternion.
        Vector3f angles = new Matrix3f().set(turned).getEulerAnglesZYX(new Vector3f());
        head.setRotX(angles.x);
        head.setRotY(angles.y);
        head.setRotZ(angles.z);
        // Not the clip's doing: left marked, the next villager posed on this bone would keep the turn (StandIn).
        head.resetStateChanges();
    }

    /** How a bone is turned within the one it hangs on, the way GeckoLib turns it. */
    private static Quaternionf turnOf(GeoBone bone) {
        return new Quaternionf().rotationZYX(bone.getRotZ(), bone.getRotY(), bone.getRotX());
    }

    @SubscribeEvent
    public static void registerLayers(RegisterGuiOverlaysEvent event) {
        // The portal picture is the last of 1.20.1's camera pictures. Forge puts the mod id before the name itself.
        event.registerAbove(VanillaGuiOverlay.PORTAL.id(), "enchanter_trance",
                (gui, graphics, partialTick, width, height) -> darkenEdge(graphics, partialTick));
    }

    /** Vanilla's own vignette, laid over the world and under the hearts and the hotbar. */
    private static void darkenEdge(GuiGraphics graphics, float partialTick) {
        float dark = EnchanterTranceClient.dim(partialTick) * DARKEST;
        if (dark <= 0.004f || Minecraft.getInstance().options.hideGui) return;
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ZERO,
                com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR,
                com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ONE,
                com.mojang.blaze3d.platform.GlStateManager.DestFactor.ZERO);
        graphics.setColor(dark, dark, dark, 1f);
        graphics.blit(VIGNETTE, 0, 0, -90, 0f, 0f, graphics.guiWidth(), graphics.guiHeight(),
                graphics.guiWidth(), graphics.guiHeight());
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        graphics.setColor(1f, 1f, 1f, 1f);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }
}
