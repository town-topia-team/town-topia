package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.enchanter.EnchanterTrance;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.renderer.base.BoneSnapshots;

import java.util.function.Function;

/**
 * What an enchanter's trance looks like to this client's own player besides the clips ({@link EnchanterTranceClient}):
 * the head that turns to them, on top of whatever the clip does with it, the eyes going white ({@link EnchanterEyesLayer})
 * and the light dimming round the screen's edge.
 */
@EventBusSubscriber(modid = DynamicVillages.MODID, value = Dist.CLIENT)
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

    private static final Identifier VIGNETTE = Identifier.withDefaultNamespace("textures/misc/vignette.png");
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

    /**
     * Turns the head to the player, after the clips have posed the bones ({@link VillagerGeoModel}). The pose of this draw is
     * in {@code snapshots} (26.3: the bones themselves never change): read from there, and the head's new turn goes there.
     */
    static void apply(NpcEntity npc, Function<String, GeoBone> bones, BoneSnapshots snapshots, float partialTick) {
        float turn = Mth.lerp(partialTick, npc.tranceTurnBefore, npc.tranceTurn);
        if (turn == 0f) return;
        GeoBone head = bones.apply("head");
        if (head == null) return;
        // About the upright, not the neck: a head the clip tilts keeps its tilt whichever side it turns to.
        Quaternionf chest = new Quaternionf();
        for (GeoBone bone = head.parent(); bone != null; bone = bone.parent()) chest.premul(turnOf(bone, snapshots));
        Quaternionf turned = new Quaternionf(chest).conjugate().rotateY(-turn * Mth.DEG_TO_RAD).mul(chest)
                .mul(turnOf(head, snapshots));
        // Through a matrix: joml reads these angles wrongly from a quaternion.
        Vector3f angles = new Matrix3f().set(turned).getEulerAnglesZYX(new Vector3f());
        // A snapshot holds what is added to the bone's own rest turn. It is this draw's alone: nothing to take back after.
        var pose = snapshots.get(head);
        pose.setRotX(angles.x - head.baseRotX()).setRotY(angles.y - head.baseRotY());
        // PORT-CHECK: setRotZ is taken to exist beside setRotX and setRotY; only those two, and getRotZ, were seen in use.
        pose.setRotZ(angles.z - head.baseRotZ());
    }

    /**
     * How a bone is turned within the one it hangs on in this draw, the way GeckoLib turns it: its rest turn plus what the
     * clips added.
     */
    private static Quaternionf turnOf(GeoBone bone, BoneSnapshots snapshots) {
        // PORT-CHECK: taken that the snapshots already hold the clips' turns when the renderer asks for changes
        // (adjustModelBonesForRender); the 26.3 code so far only wrote to them there and never read them.
        var pose = snapshots.get(bone);
        return new Quaternionf().rotationZYX(bone.baseRotZ() + pose.getRotZ(), bone.baseRotY() + pose.getRotY(),
                bone.baseRotX() + pose.getRotX());
    }

    @SubscribeEvent
    public static void registerLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS,
                Identifier.fromNamespaceAndPath(DynamicVillages.MODID, "enchanter_trance"), EnchanterTranceLook::darkenEdge);
    }

    /** Vanilla's own vignette, laid over the world and under the hearts and the hotbar. */
    private static void darkenEdge(GuiGraphicsExtractor graphics, DeltaTracker time) {
        float dark = EnchanterTranceClient.dim(time.getGameTimeDeltaPartialTick(false)) * DARKEST;
        if (dark <= 0.004f || Minecraft.getInstance().gui.hud.isHidden()) return;
        // As Minecraft draws its own on 26.3 (Hud.extractVignette): the vignette pipeline takes the picture, times this
        // colour, out of what is behind it; the blend set by hand on 1.21.1 was the same one.
        graphics.blit(RenderPipelines.VIGNETTE, VIGNETTE, 0, 0, 0f, 0f, graphics.guiWidth(), graphics.guiHeight(),
                graphics.guiWidth(), graphics.guiHeight(), ARGB.colorFromFloat(1f, dark, dark, dark));
    }
}
