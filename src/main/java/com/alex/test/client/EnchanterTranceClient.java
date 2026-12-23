package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.ModSounds;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.enchanter.EnchanterTrance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Decides, for this client's own player, how far each writing enchanter near it is in its trance ({@link
 * EnchanterTrance.Phase}). About six blocks off it notices you: the head snaps round ({@code OMEN}), the light dims a
 * little and the music creeps in; then it writes on ({@code WATCHED}). Closer, the book takes it ({@code TAKEN}), it
 * hangs there with a shudder now and then ({@code HOLLOW}, {@code TWITCH}) and its head follows you. Step back and it is
 * dropped; stay until the book is done and that slams shut by itself ({@code SLAM}, where everyone else sees the seal).
 * Out of its writing pose (its screen is open, it is called away) it is NORMAL at once. The phase is written onto the
 * villager, whose work controller then plays the trance's clip. Also runs the one ominous loop (the nearest enchanter's)
 * and ducks the calm enchanting loop under it.
 */
@Mod.EventBusSubscriber(modid = DynamicVillages.MODID, value = Dist.CLIENT)
public final class EnchanterTranceClient {
    /** It has looked at you long enough by then (clip ticks); standing close already, the book takes it from here. */
    private static final int OMEN_SEEN_TICKS = 29;
    /** The book has it off its feet by then (clip ticks of being taken). */
    private static final int PLUCKED_TICKS = 27;
    /** How often it hangs on for a second round before it shudders; a shudder comes only between two, where the leaves meet. */
    private static final float SECOND_ROUND = 0.35f;
    /** The music's share of its full loudness while you are only noticed. */
    private static final float NOTICED_MUSIC = 0.35f;
    private static final int SCAN_INTERVAL = 5;
    /** A table this close to an entranced enchanter is the one it writes at (it stands beside it). */
    private static final double TABLE_RANGE_SQ = 2.25 * 2.25;

    private static final Map<Integer, Tracked> TRACKED = new HashMap<>();
    private static ClientLevel trackedLevel;
    private static TranceMusic music;
    /** 0..1, how far the light has dimmed, this tick and the one before. */
    private static float dim, dimBefore;

    private EnchanterTranceClient() {}

    private static final class Tracked {
        final NpcEntity npc;
        final EnchanterTrance.Hold hold = new EnchanterTrance.Hold();
        EnchanterTrance.Phase phase = EnchanterTrance.Phase.NORMAL;
        /** Clip ticks shown of this phase: a sad enchanter's clips play slower. */
        double shown;
        /** In clip ticks. */
        int twitchAfter;

        Tracked(NpcEntity npc) {
            this.npc = npc;
        }

        /** The blend in of the clip on screen: known from the tick after it began. */
        double blendIn() {
            return npc.enchanterClipBlend();
        }

        boolean over(VillagerAnimationState clip) {
            return shown - blendIn() >= VillagerAnimationState.cycleTicks(clip);
        }
    }

    /** 0..1: how far the ominous loop has faded in; the calm loop plays at 1 minus this. */
    public static float musicMix() {
        return music == null ? 0.0f : music.fade;
    }

    /** 0..1: how far the light has dimmed around the player (EnchanterTranceLook draws it). */
    static float dim(float partialTick) {
        return dimBefore + (dim - dimBefore) * partialTick;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        LocalPlayer player = minecraft.player;
        if (level != trackedLevel || level == null || player == null) {
            clear();
            trackedLevel = level;
            if (level == null || player == null) return;
        }
        if (minecraft.isPaused()) return;

        if (level.getGameTime() % SCAN_INTERVAL == 0) {
            double scan = EnchanterTrance.NOTICE_IN + 2.0;
            for (NpcEntity npc : level.getEntitiesOfClass(NpcEntity.class,
                    player.getBoundingBox().inflate(scan), NpcEntity::isEnchanting)) {
                TRACKED.computeIfAbsent(npc.getId(), id -> new Tracked(npc));
            }
        }

        NpcEntity loudest = null;
        double loudestDist = Double.MAX_VALUE;
        float share = 0f;
        for (Iterator<Tracked> it = TRACKED.values().iterator(); it.hasNext(); ) {
            Tracked t = it.next();
            NpcEntity npc = t.npc;
            if (npc.isRemoved() || npc.level() != level) {
                npc.setTrancePhase(EnchanterTrance.Phase.NORMAL);
                EnchanterTranceLook.clear(npc);
                it.remove();
                continue;
            }
            double dist = npc.distanceTo(player);
            step(t, t.hold.update(npc, player, 1), level);
            npc.setTrancePhase(t.phase);
            EnchanterTranceLook.tick(npc, player, t.phase, t.shown - t.blendIn());
            if (t.phase == EnchanterTrance.Phase.NORMAL && !npc.isEnchanting() && EnchanterTranceLook.isOver(npc)) {
                it.remove();
                continue;
            }
            float loud = musicShare(t);
            if (loud > share || loud == share && loud > 0f && dist < loudestDist) {
                loudest = npc;
                loudestDist = dist;
                share = loud;
            }
        }
        dimBefore = dim;
        dim += net.minecraft.util.Mth.clamp((share >= 1f ? 1f : share > 0f ? 0.55f : 0f) - dim, -0.05f, 0.03f);

        // Dropped without a word when the sounds are read anew, or never begun with the volume at 0: once more.
        if (music != null && level.getGameTime() % 20 == 0 && !minecraft.getSoundManager().isActive(music)) music = null;
        if (loudest != null && (music == null || music.isStopped())) {
            music = new TranceMusic();
            minecraft.getSoundManager().play(music);
        }
        if (music != null) music.follow(loudest, share);
    }

    /** How loud the ominous loop plays for it: softly while you are only noticed, and out when the book slams shut. */
    private static float musicShare(Tracked t) {
        return switch (t.phase) {
            case OMEN, WATCHED -> NOTICED_MUSIC;
            case TAKEN, HOLLOW, TWITCH -> 1f;
            case SLAM -> t.shown - t.blendIn() < VillagerAnimationState.ENCH_SLAM_SHUT_TICKS ? 1f : 0f;
            default -> 0f;
        };
    }

    private static void step(Tracked t, int stage, ClientLevel level) {
        t.shown += t.npc.workClipSpeed();
        // The book is done. Seen by everyone, but not by a player it had the enchanter in front of.
        if (t.npc.getAnimation() == VillagerAnimationState.ENCH_SEAL) {
            if (hangs(t)) enter(t, EnchanterTrance.Phase.SLAM);
            else if (t.phase != EnchanterTrance.Phase.SLAM) enter(t, EnchanterTrance.Phase.NORMAL);
            return;
        }
        if (!t.npc.isWritingBook()) {
            // Not in its writing pose: there is no trance on screen to let go of.
            enter(t, EnchanterTrance.Phase.NORMAL);
            return;
        }
        boolean taken = stage == EnchanterTrance.TAKEN;
        switch (t.phase) {
            case NORMAL, SLAM -> {
                if (stage != EnchanterTrance.FREE) {
                    enter(t, EnchanterTrance.Phase.OMEN);
                    heartbeat(t, level, 0.35f);
                } else if (t.phase != EnchanterTrance.Phase.NORMAL) enter(t, EnchanterTrance.Phase.NORMAL);
            }
            case OMEN -> {
                if (taken && t.shown - t.blendIn() >= OMEN_SEEN_TICKS) take(t, level);
                else if (t.over(VillagerAnimationState.ENCH_OMEN)) enter(t, EnchanterTrance.Phase.WATCHED);
            }
            case WATCHED -> {
                if (taken) take(t, level);
                else if (stage == EnchanterTrance.FREE) enter(t, EnchanterTrance.Phase.NORMAL);
            }
            case TAKEN -> {
                // It is let go only once it hangs: the drop falls from there.
                if (!t.over(VillagerAnimationState.ENCH_TAKEN)) return;
                if (taken) hang(t);
                else enter(t, EnchanterTrance.Phase.DROPPED);
            }
            case HOLLOW -> {
                if (!taken) enter(t, EnchanterTrance.Phase.DROPPED);
                else if (t.shown - t.blendIn() >= t.twitchAfter) enter(t, EnchanterTrance.Phase.TWITCH);
            }
            case TWITCH -> {
                if (!taken) enter(t, EnchanterTrance.Phase.DROPPED);
                else if (t.over(VillagerAnimationState.ENCH_TWITCH)) hang(t);
            }
            case DROPPED -> {
                // Let it come to first; close again by then, the book takes it straight from here.
                if (!t.over(VillagerAnimationState.ENCH_DROPPED)) return;
                if (taken) take(t, level);
                else enter(t, stage == EnchanterTrance.FREE ? EnchanterTrance.Phase.NORMAL : EnchanterTrance.Phase.WATCHED);
            }
        }
    }

    /** Up in the air by the book: only from there can that slam shut and drop it. */
    private static boolean hangs(Tracked t) {
        return t.phase.possessed() && (t.phase != EnchanterTrance.Phase.TAKEN || t.shown - t.blendIn() >= PLUCKED_TICKS);
    }

    private static void take(Tracked t, ClientLevel level) {
        enter(t, EnchanterTrance.Phase.TAKEN);
        heartbeat(t, level, 0.7f);
    }

    private static void hang(Tracked t) {
        enter(t, EnchanterTrance.Phase.HOLLOW);
        t.twitchAfter = VillagerAnimationState.cycleTicks(VillagerAnimationState.ENCH_HOLLOW)
                * (t.npc.getRandom().nextFloat() < SECOND_ROUND ? 2 : 1);
    }

    private static void heartbeat(Tracked t, ClientLevel level, float volume) {
        level.playLocalSound(t.npc.getX(), t.npc.getY() + 1.0, t.npc.getZ(), SoundEvents.WARDEN_HEARTBEAT,
                SoundSource.HOSTILE, volume, 0.8f, false);
    }

    private static void enter(Tracked t, EnchanterTrance.Phase phase) {
        if (t.phase == phase) return;
        t.phase = phase;
        t.shown = 0;
    }

    /** Whether an enchanter the book has taken writes at {@code station}, so no item floats over it. */
    static boolean hidesBubbleAt(BlockPos station) {
        for (Tracked t : TRACKED.values()) {
            if (t.phase != EnchanterTrance.Phase.NORMAL && t.phase != EnchanterTrance.Phase.WATCHED
                    && t.npc.distanceToSqr(station.getX() + 0.5, station.getY(), station.getZ() + 0.5) <= TABLE_RANGE_SQ) {
                return true;
            }
        }
        return false;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    private static void clear() {
        for (Tracked t : TRACKED.values()) {
            t.npc.setTrancePhase(EnchanterTrance.Phase.NORMAL);
            EnchanterTranceLook.clear(t.npc);
        }
        TRACKED.clear();
        dim = dimBefore = 0f;
        if (music != null) music.finish();
        music = null;
    }

    /**
     * The ominous loop. Stereo, so not placed in the world: it plays "in the
     * head": softly while an enchanter only notices the player, all of it once the
     * book has it (0.7 s to full), out over 0.5 s after, then stopped. Muffled outside the library like the
     * calm loop ({@link EnchanterSound#roomShare}).
     */
    private static final class TranceMusic extends AbstractTickableSoundInstance {
        private static final float FADE_IN = 1.0f / 14;
        private static final float FADE_OUT = 1.0f / 10;
        float fade;
        private float room = -1.0f;
        private NpcEntity source;
        /** The loudness it is on its way to. */
        private float share;

        TranceMusic() {
            super(ModSounds.ENCHANTER_TRANCE.get(), SoundSource.NEUTRAL, RandomSource.create());
            this.looping = true;
            this.delay = 0;
            this.relative = true;
            this.attenuation = SoundInstance.Attenuation.NONE;
            this.x = 0;
            this.y = 0;
            this.z = 0;
            this.volume = 0.0f;
        }

        void follow(NpcEntity entranced, float loud) {
            source = entranced;
            share = loud;
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.level != trackedLevel || minecraft.player == null) {
                finish();
                return;
            }
            if (source != null) {
                fade = fade < share ? Math.min(share, fade + FADE_IN) : Math.max(share, fade - FADE_OUT);
                room = EnchanterSound.easeRoom(room, EnchanterSound.roomShare(source, minecraft.player));
            } else {
                fade -= FADE_OUT;
                if (fade <= 0.0f) {
                    finish();
                    return;
                }
            }
            volume = fade * Math.max(room, 0.0f);
        }

        void finish() {
            fade = 0.0f;
            stop();
            Minecraft.getInstance().getSoundManager().stop(this);
        }
    }

    /** Whether {@code entity} is an enchanter this client currently shows in a trance (any phase but noticed). */
    public static boolean inTrance(Entity entity) {
        return entity instanceof NpcEntity npc && npc.getTrancePhase() != EnchanterTrance.Phase.NORMAL
                && npc.getTrancePhase() != EnchanterTrance.Phase.WATCHED;
    }
}
