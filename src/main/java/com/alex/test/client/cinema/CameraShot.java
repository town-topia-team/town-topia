package com.alex.test.client.cinema;

import com.alex.test.ClientConfig;
import com.alex.test.village.raid.toller.TollerStaff;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;

/**
 * A short film shot in the game: for a few seconds the player sees through a camera of its own instead of their own eyes, with
 * black bars and a name. Their body stands where it is; sneaking ends it. One at a time. The caller sees to it that nothing
 * can happen to the player meanwhile. Off by {@link ClientConfig#cameraShots}.
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class CameraShot {

    /** Of the picture's height, each bar; how fast they come and go (ticks). */
    private static final double BAR = 0.11, BARS_IN = 8;
    private static final int NAME = 0xE9E1CB;
    /** The camera needs that much room round it, and its view is tried this often along the way (ticks). */
    private static final double ROOM = 0.25, TRY_EVERY = 8;
    /** The chat lies over the name: what is said meanwhile stands in it afterwards. */
    private static final Set<ResourceLocation> STAY = Set.of(VanillaGuiLayers.SUBTITLE_OVERLAY, VanillaGuiLayers.DEBUG_OVERLAY);

    /** Who stands this near the line from the camera to the one filmed (blocks) covers him: a body, and the bell beside him. */
    private static final double IN_THE_WAY = 0.7;
    /** Nor is anybody drawn this near the camera: they would fill half the picture. */
    private static final double TOO_NEAR = 2;

    /** {@code filmed}: whom it shows. {@code clock}: ticks into the shot, now; {@code goesOn}: false ends it early. The name shows from {@code nameFrom} on. */
    public record Script(Entity filmed, CameraPath path, Vec3 spot, double facing, Component name, double nameFrom, DoubleSupplier clock, BooleanSupplier goesOn) {}

    @Nullable private static Script script;
    @Nullable private static Eye eye;
    private static CameraType view = CameraType.FIRST_PERSON;
    private static boolean sneakLetGo;
    /** Who came in the way once is not drawn again until the shot is over, or they would flicker. */
    private static final Set<Integer> away = new HashSet<>();
    private static float bodyYaw, bodyPitch;

    private CameraShot() {}

    public static boolean isOn() {
        return script != null;
    }

    /** Someone or something between the camera and the one filmed is left out of the picture; not the staff he has just let go of. */
    public static boolean hides(Entity entity) {
        if (script == null || entity == script.filmed || entity instanceof TollerStaff) return false;
        if (away.contains(entity.getId())) return true;
        Vec3 from = eye.getEyePosition(), to = script.filmed.getBoundingBox().getCenter();
        AABB box = entity.getBoundingBox().inflate(IN_THE_WAY);
        if (entity.getBoundingBox().distanceToSqr(from) > TOO_NEAR * TOO_NEAR && box.clip(from, to).isEmpty()) return false;
        away.add(entity.getId());
        return true;
    }

    /** Begins the first of {@code sides} whose view is clear all the way; false: none is, or the player cannot or will not see one. */
    public static boolean begin(List<Script> sides) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (script != null || !ClientConfig.cameraShots() || player == null || mc.level == null || mc.screen != null || mc.getCameraEntity() != player) return false;
        if (!player.isAlive() || player.isSleeping() || player.isPassenger() || player.isSpectator() || player.isFallFlying()) return false;
        // In the air the body would fall on unseen.
        if (!player.onGround() && !player.getAbilities().flying && !player.isInWater()) return false;
        for (Script side : sides) {
            if (!isClear(mc.level, side)) continue;
            script = side;
            eye = new Eye(mc.level, player.getEyeHeight());
            view = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            sneakLetGo = !mc.options.keyShift.isDown();
            bodyYaw = player.getYRot();
            bodyPitch = player.getXRot();
            place();
            mc.setCameraEntity(eye);
            return true;
        }
        return false;
    }

    private static boolean isClear(Level level, Script side) {
        for (double tick = 0; tick <= side.path.length(); tick += TRY_EVERY) {
            CameraPath.Pose pose = side.path.at(tick, side.facing);
            Vec3 at = side.spot.add(pose.x(), pose.y(), pose.z()), way = Vec3.directionFromRotation((float) pose.pitch(), (float) pose.yaw());
            AABB room = AABB.ofSize(at, ROOM * 2, ROOM * 2, ROOM * 2);
            if (level.getBlockCollisions(null, room).iterator().hasNext() || level.containsAnyLiquid(room)) return false;
            // Up to a block before him: he himself comes out of the ground there.
            double far = Math.hypot(pose.x(), pose.z()) - 0.8;
            Entity by = Minecraft.getInstance().player;
            if (level.clip(new ClipContext(at, at.add(way.scale(far)), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, by)).getType() != HitResult.Type.MISS) return false;
        }
        return true;
    }

    /** Back into the player's own eyes at once. */
    public static void end() {
        if (script == null) return;
        script = null;
        away.clear();
        Minecraft mc = Minecraft.getInstance();
        holdLook(mc.player);
        if (mc.getCameraEntity() == eye && mc.player != null) mc.setCameraEntity(mc.player);
        mc.options.setCameraType(view);
        eye = null;
    }

    private static void place() {
        double tick = script.clock.getAsDouble();
        CameraPath.Pose pose = script.path.at(tick, script.facing);
        double shake = 0.5 * ClientConfig.cameraShake();
        eye.look(script.spot.add(pose.x(), pose.y(), pose.z()), (float) (pose.yaw() + shake * (0.5 * Math.sin(tick * 0.22) + 0.3 * Math.sin(tick * 0.6 + 1.3))),
                (float) (pose.pitch() + shake * (0.4 * Math.sin(tick * 0.28 + 0.8) + 0.2 * Math.sin(tick * 0.65))));
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Pre event) {
        if (script == null) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        boolean sneaks = mc.options.keyShift.isDown();
        if (player == null || !player.isAlive() || mc.getCameraEntity() != eye || !script.goesOn.getAsBoolean()
                || script.clock.getAsDouble() >= script.path.length() || sneaks && sneakLetGo) {
            end();
            return;
        }
        if (!sneaks) sneakLetGo = true;
        swallowKeys(mc.options);
        holdLook(player);
        // Without its eyes the body would go on the way it went last.
        player.xxa = 0;
        player.zza = 0;
        player.setJumping(false);
        player.setSprinting(false);
        player.setDeltaMovement(0, Math.min(0, player.getDeltaMovement().y), 0);
    }

    @SubscribeEvent
    public static void onFrame(RenderFrameEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (script == null || mc.level == null) return;
        place();
        holdLook(mc.player);
    }

    /** The mouse still turns the body nobody sees: it looks where it looked when the shot began. */
    private static void holdLook(@Nullable LocalPlayer player) {
        if (player == null) return;
        player.setYRot(bodyYaw);
        player.setXRot(bodyPitch);
    }

    /** Pressed without seeing what for: the view, a thing thrown away, the bags. */
    private static void swallowKeys(Options keys) {
        for (KeyMapping key : List.of(keys.keyTogglePerspective, keys.keyDrop, keys.keySwapOffhand, keys.keyInventory)) while (key.consumeClick()) { }
        for (KeyMapping key : keys.keyHotbarSlots) while (key.consumeClick()) { }
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov event) {
        if (script != null) event.setFOV(script.path.at(script.clock.getAsDouble(), script.facing).fov());
    }

    /** What the camera looks at is not what the player's hand reaches. */
    @SubscribeEvent
    public static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
        if (script == null) return;
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onHand(RenderHandEvent event) {
        if (script != null) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
        end();
    }

    @SubscribeEvent
    public static void onLayer(RenderGuiLayerEvent.Pre event) {
        if (script != null && !STAY.contains(event.getName())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onGui(RenderGuiEvent.Pre event) {
        if (script == null) return;
        Minecraft mc = Minecraft.getInstance();
        GuiGraphics gui = event.getGuiGraphics();
        double tick = script.clock.getAsDouble(), left = script.path.length() - tick;
        double share = CameraPath.Ease.SMOOTH.at(Mth.clamp(Math.min(tick, left) / BARS_IN, 0, 1));
        int width = gui.guiWidth(), height = gui.guiHeight(), bar = (int) Math.ceil(height * BAR * share);
        gui.fill(0, 0, width, bar, 0xFF000000);
        gui.fill(0, height - bar, width, height, 0xFF000000);
        int seen = (int) (255 * Mth.clamp(Math.min((tick - script.nameFrom) / 8, left / 5), 0, 1));
        // Letters fainter than this are drawn solid by the game.
        if (seen < 8) return;
        float size = Math.max(2, Math.round(height / 100F));
        gui.pose().pushPose();
        gui.pose().translate(width / 2F, height * (1 - BAR) - 14 * size, 0);
        gui.pose().scale(size, size, 1);
        gui.drawString(mc.font, script.name, -mc.font.width(script.name) / 2, 0, seen << 24 | NAME, true);
        gui.pose().popPose();
    }

    /** Where the picture is taken from: in no world, known to this screen only. */
    private static final class Eye extends Entity {
        private final float eyes;

        /** As high as the player's own, so that the game has no height to glide between. */
        private Eye(Level level, float eyes) {
            super(EntityType.MARKER, level);
            this.eyes = eyes;
            noPhysics = true;
            refreshDimensions();
        }

        @Override
        public EntityDimensions getDimensions(Pose pose) {
            return EntityDimensions.fixed(0, 0).withEyeHeight(eyes);
        }

        private void look(Vec3 at, float yaw, float pitch) {
            setPos(at.x, at.y - getEyeHeight(), at.z);
            xo = xOld = getX();
            yo = yOld = getY();
            zo = zOld = getZ();
            setYRot(yaw);
            setXRot(pitch);
            yRotO = yaw;
            xRotO = pitch;
        }

        @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}
        @Override protected void readAdditionalSaveData(CompoundTag tag) {}
        @Override protected void addAdditionalSaveData(CompoundTag tag) {}
    }
}
