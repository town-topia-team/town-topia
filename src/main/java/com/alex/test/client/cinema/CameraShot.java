package com.alex.test.client.cinema;

import com.alex.test.ClientConfig;
import com.alex.test.DynamicVillages;
import com.alex.test.village.raid.toller.TollerStaff;
import net.minecraft.Util;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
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
 * black bars. Their body stands where it is; sneaking ends it. One at a time. The caller sees to it that nothing
 * can happen to the player meanwhile. Off by {@link ClientConfig#cameraShots}.
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class CameraShot {

    /** Of the picture's height, each bar; how fast they come and go (ticks). */
    private static final double BAR = 0.11, BARS_IN = 8;
    /** The chat is left out: what is said meanwhile stands in it afterwards. */
    private static final Set<ResourceLocation> STAY = Set.of(VanillaGuiLayers.SUBTITLE_OVERLAY, VanillaGuiLayers.DEBUG_OVERLAY);

    /** Who stands this near the line from the camera to the one filmed (blocks) covers him: a body, and the bell beside him. */
    private static final double IN_THE_WAY = 0.7;
    /** Nor is anybody drawn this near the camera: they would fill half the picture. */
    private static final double TOO_NEAR = 2;
    /** Chunks of land drawn each way round the one filmed, however far off that is. The server lends a game what it lacks of them (FilmLand). */
    private static final int LAND = 5;
    /** Black for so long at the most (ns) until the land in the picture is drawn: there, and round the player again. In {@code CLEARS} it is light. */
    private static final long BLACK_THERE = 2_000_000_000L, BLACK_BACK = 1_000_000_000L, CLEARS = 300_000_000L;
    /** Why there is none, for good: looking again a tick later is in vain. */
    public static final String NO_VIEW = "no clear view from any side";

    /** {@code filmed}: whom it shows. {@code clock}: ticks into the shot, now; {@code goesOn}: false ends it early. */
    public record Script(Entity filmed, CameraPath path, Vec3 spot, double facing, DoubleSupplier clock, BooleanSupplier goesOn) {}

    @Nullable private static Script script;
    @Nullable private static Eye eye;
    private static CameraType view = CameraType.FIRST_PERSON;
    private static boolean sneakLetGo;
    /** Who came in the way once is not drawn again until the shot is over, or they would flicker. */
    private static final Set<Integer> away = new HashSet<>();
    private static float bodyYaw, bodyPitch;
    /** 1: the picture is black, 0: it is not. It stays so until the land at that place is drawn (null: it is). */
    private static double black;
    @Nullable private static Vec3 blackUntil;
    private static long blackSince, blackAt, blackMost;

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

    /** Tries once, and says in the log why there is none. */
    public static void begin(List<Script> sides) {
        String hinders = tries(sides, false);
        if (hinders != null) notShown(hinders);
    }

    public static void notShown(String why) {
        DynamicVillages.LOGGER.info("[Film] not shown: {}", why);
    }

    /**
     * Begins the first of {@code sides} whose view is clear all the way; else says what hinders it. {@code always}: also for somebody who
     * rides or sleeps, and behind whatever window is open.
     */
    @Nullable
    public static String tries(List<Script> sides, boolean always) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        String hinders = player == null || mc.level == null ? "no world" : hinders(mc, player, always);
        if (hinders != null) return hinders;
        for (Script side : sides) {
            if (!CameraView.isClear(mc.level, side.path, side.spot, side.facing)) continue;
            Vec3 there = side.spot.add(0, 0.5, 0);
            boolean drawn = isDrawn(mc, there);
            script = side;
            eye = new Eye(mc.level, player.getEyeHeight());
            view = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            sneakLetGo = !mc.options.keyShift.isDown();
            bodyYaw = player.getYRot();
            bodyPitch = player.getXRot();
            place();
            mc.setCameraEntity(eye);
            black = 0;
            if (!drawn) goesBlack(there, BLACK_THERE);
            return null;
        }
        return NO_VIEW;
    }

    /** Why this player cannot or will not see one now; null: nothing. */
    @Nullable
    private static String hinders(Minecraft mc, LocalPlayer player, boolean always) {
        if (script != null) return "another is on";
        if (!ClientConfig.cameraShots()) return "switched off in the settings";
        if (!always && mc.screen != null) return "a window is open";
        if (mc.getCameraEntity() != player) return "seen through other eyes already";
        if (!player.isAlive() || player.isSpectator() || player.isFallFlying()) return "dead, gliding or only watching";
        if (player.isSleeping() || player.isPassenger()) return always ? null : "asleep or riding";
        // In the air the body would fall on unseen, and the server hears nothing of it: that looks like flying.
        return !player.onGround() && !player.getAbilities().flying && !player.isInWater() && !player.onClimbable() ? "in the air" : null;
    }

    // --- Land far from the player ---------------------------------------------------------------------------------------------------

    /** The server lends this game land it does not know, for a film: it has to have room for it. {@code wide} 0: it is taken back. */
    public static void lends(int wide, int usual) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) level.getChunkSource().updateViewRadius(Math.max(wide, usual));
    }

    /** Where the middle of the drawn land lies: with the player, and in a shot as far towards the camera as it needs ({@code LevelRendererFilmMixin}). */
    public static double landX(double player) {
        return script == null ? player : land(player, eye.getX());
    }

    public static double landZ(double player) {
        return script == null ? player : land(player, eye.getZ());
    }

    /** No further than that: what stays in it need not be drawn anew when the shot is over. */
    private static double land(double player, double camera) {
        double reach = Math.max(0, Minecraft.getInstance().options.getEffectiveRenderDistance() - LAND) * 16.0;
        return Mth.clamp(player, camera - reach, camera + reach);
    }

    /** The land at that place is in the picture already. Asked with the middle as it is now. */
    private static boolean isDrawn(Minecraft mc, Vec3 at) {
        BlockPos pos = BlockPos.containing(at);
        if (mc.level == null || mc.player == null || mc.level.isOutsideBuildHeight(pos)) return true;
        int wide = mc.options.getEffectiveRenderDistance();
        // Beyond that Minecraft answers for another place.
        return Math.abs(SectionPos.posToSectionCoord(landX(mc.player.getX())) - SectionPos.blockToSectionCoord(pos.getX())) <= wide
                && Math.abs(SectionPos.posToSectionCoord(landZ(mc.player.getZ())) - SectionPos.blockToSectionCoord(pos.getZ())) <= wide
                && mc.levelRenderer.isSectionCompiled(pos);
    }

    private static void goesBlack(Vec3 until, long most) {
        black = 1;
        blackUntil = until;
        blackSince = blackAt = Util.getNanos();
        blackMost = most;
    }

    private static void drawBlack(Minecraft mc, GuiGraphics gui) {
        if (black <= 0) return;
        long now = Util.getNanos();
        // Nothing has been drawn for that long (the hidden display): nobody waits for it any more.
        if (now - blackAt > BLACK_THERE) {
            black = 0;
            return;
        }
        if (blackUntil != null && (now - blackSince > blackMost || isDrawn(mc, blackUntil))) {
            blackUntil = null;
            blackAt = now;
        }
        if (blackUntil == null) black -= (double) (now - blackAt) / CLEARS;
        blackAt = now;
        int seen = (int) (255 * Math.min(1, black));
        if (seen > 0) gui.fill(0, 0, gui.guiWidth(), gui.guiHeight(), seen << 24);
    }

    // ---------------------------------------------------------------------------------------------------------------------------------

    /** Back into the player's own eyes at once. */
    public static void end() {
        if (script == null) return;
        Minecraft mc = Minecraft.getInstance();
        // With the middle as the last picture had it.
        boolean drawn = mc.player == null || isDrawn(mc, mc.player.getEyePosition());
        script = null;
        away.clear();
        holdLook(mc.player);
        if (mc.getCameraEntity() == eye && mc.player != null) mc.setCameraEntity(mc.player);
        mc.options.setCameraType(view);
        eye = null;
        black = 0;
        if (!drawn) goesBlack(mc.player.getEyePosition(), BLACK_BACK);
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

    /** Whoever rides would ride on unseen, and dismount with the key that ends the shot. */
    @SubscribeEvent
    public static void onKeys(MovementInputUpdateEvent event) {
        if (script == null) return;
        Input keys = event.getInput();
        keys.leftImpulse = 0;
        keys.forwardImpulse = 0;
        keys.up = false;
        keys.down = false;
        keys.left = false;
        keys.right = false;
        keys.jumping = false;
        keys.shiftKeyDown = false;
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
        black = 0;
    }

    @SubscribeEvent
    public static void onLayer(RenderGuiLayerEvent.Pre event) {
        if (script != null && !STAY.contains(event.getName())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onGui(RenderGuiEvent.Pre event) {
        GuiGraphics gui = event.getGuiGraphics();
        drawBlack(Minecraft.getInstance(), gui);
        if (script == null) return;
        double tick = script.clock.getAsDouble(), left = script.path.length() - tick;
        double share = CameraPath.Ease.SMOOTH.at(Mth.clamp(Math.min(tick, left) / BARS_IN, 0, 1));
        int width = gui.guiWidth(), height = gui.guiHeight(), bar = (int) Math.ceil(height * BAR * share);
        gui.fill(0, 0, width, bar, 0xFF000000);
        gui.fill(0, height - bar, width, height, 0xFF000000);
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
