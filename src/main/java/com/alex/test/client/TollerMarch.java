package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.ModSounds;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.raid.toller.CurseRules;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerAct;
import com.alex.test.village.raid.toller.TollerClip;
import com.alex.test.village.raid.toller.TollerMath;
import it.unimi.dsi.fastutil.floats.FloatConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.FloatSampleSource;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

import javax.annotation.Nullable;
import java.io.IOException;
import java.util.concurrent.CompletableFuture;

/**
 * The music of the Toller's march. The server says when beat one was ({@link Toller#firstBeat}) and every step he takes is on a
 * beat counted from it; the music is kept to the same count, so the drum is his footfall. Parts come and go with what he
 * does. Under the slider for hostile creatures; one march at a time.
 */
@EventBusSubscriber(modid = DynamicVillages.MODID, value = Dist.CLIENT)
public final class TollerMarch extends AbstractTickableSoundInstance {

    /** In this order everywhere: the drum on the beat, the bowed strings, the wood between the beats, and what swells while he tolls. */
    private static final String[] PARTS = {"drum", "strings", "wood", "dread"};
    /** After them the choir: so many parts of two voices, one voice for every cursed villager near him. */
    private static final int CHOIR = 4;
    private static final float CHOIR_LOUD = 0.55F;
    /** So many beats, then round again; how long one is, is the act's. */
    private static final int BEATS = 32;
    /** Full loudness this near (blocks), nothing from there on. */
    private static final double NEAR = 24, FAR = 96;
    /** This far off his step (ticks) for so long: moved; not again for a while. */
    private static final double OFF = 2.5;
    private static final int OFF_FOR = 40, MOVE_GAP = 80;
    /** No tick for so long (ms): the game stood still, start anew. */
    private static final long STOOD = 500;
    /** Not one tick for so long (ns) after it was asked for. */
    private static final long NEVER_CAME = 2_000_000_000L;
    private static final int HUSH = 14, BACK = 40, SEEN_AFTER = 40;

    @Nullable private static TollerMarch playing;

    private final Toller toller;
    private final long firstBeat, askedAt;
    private final int samples;
    private final TollerAct act;
    private double ticksThen;
    private long lastTick;
    private boolean wasMute;
    private int age, offFor, movedAt = -MOVE_GAP, hush = HUSH + BACK;
    private double struckAt = Double.NaN;
    @Nullable private volatile TollerMarchStream stream;
    private volatile float[] gains = withChoir(new float[] {1, 0, 0, 0}, 0, 0);
    private int cursed;

    private TollerMarch(Toller toller) {
        super(ModSounds.TOLLER_MARCH.get(), SoundSource.HOSTILE, RandomSource.create());
        this.toller = toller;
        this.firstBeat = toller.firstBeat();
        this.act = toller.act();
        this.samples = act.beats(BEATS) * TollerMarchStream.RATE / 20;
        this.askedAt = System.nanoTime();
        this.ticksThen = beat();
        this.lastTick = askedAt;
        this.relative = true;
        this.attenuation = SoundInstance.Attenuation.NONE;
        this.volume = 0;
    }

    /** Once a tick for every Toller in sight. */
    static void tick(Toller toller) {
        if (toller.firstBeat() == 0) return;
        TollerMarch now = playing;
        Minecraft mc = Minecraft.getInstance();
        // Turned away at the door (no sound at all, or no room for one more): it never ticks, and would be waited for for good.
        boolean never = now != null && now.age == 0 && System.nanoTime() - now.askedAt > NEVER_CAME;
        if (now != null && !now.isStopped() && !never && (now.age < SEEN_AFTER || mc.getSoundManager().isActive(now))) return;
        // A slider at zero: asked again only now and then.
        if (now != null && toller.tickCount % SEEN_AFTER != 0 && !now.isStopped()) return;
        if (now != null) now.stop();
        playing = new TollerMarch(toller);
        mc.getSoundManager().play(playing);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (playing != null) playing.stop();
        playing = null;
    }

    /** Over: nobody holds on to it, or his world and the music would stay in memory until the player leaves the game. */
    private void ends() {
        stop();
        stream = null;
        if (playing == this) playing = null;
    }

    /** How loud his music is for the player here: 0 to 1. */
    static float loudness(Toller toller) {
        Minecraft mc = Minecraft.getInstance();
        double share = mc.player == null ? 0 : Mth.clamp((FAR - mc.player.distanceTo(toller)) / (FAR - NEAR), 0, 1);
        return (float) (share * share);
    }

    /** The last notes, once: they play on when he himself is gone. */
    static void end(Toller toller, SoundEvent ending) {
        float loud = loudness(toller);
        if (loud <= 0.01F) return;
        Minecraft.getInstance().getMusicManager().stopPlaying();
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(ending.getLocation(), SoundSource.HOSTILE, loud, 1,
                RandomSource.create(), false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true));
    }

    /** Ticks since beat one, by this game's clock. */
    private double beat() {
        return toller.level().getGameTime() - firstBeat;
    }

    /** Where the music is at that moment. */
    private double heard(long nanos) {
        return ticksThen + (nanos - askedAt) / 5.0e7;
    }

    @Override
    public void tick() {
        long now = System.nanoTime();
        boolean stood = (now - lastTick) / 1_000_000 > STOOD;
        lastTick = now;
        age++;
        Minecraft mc = Minecraft.getInstance();
        // Minecraft stops a sound whose slider goes to zero and does not take it up again: a new one, once the slider is up.
        boolean mute = mc.options.getSoundSourceVolume(SoundSource.HOSTILE) <= 0, turnedUp = wasMute && !mute;
        wasMute = mute;
        if (stood || turnedUp || mc.player == null || mc.level != toller.level()) {
            ends();
            return;
        }
        // Before his winning toll he walks no more, but the drum and the dread swell up to it.
        boolean lastToll = toller.show().clip().kin() == TollerClip.WON && toller.tickCount - toller.show().startedAt() < toller.show().clip().wonRings();
        boolean over = toller.isRemoved() || toller.firstBeat() != firstBeat && !lastToll;
        if (over && volume <= 0.01F) {
            ends();
            return;
        }
        mix();
        float wanted = over ? 0 : loudness(toller) * hushed();
        // Away at once when the bell is struck, back slowly.
        volume = wanted < volume && !over ? Math.max(wanted, volume - 0.3F) : Mth.approach(volume, wanted, 0.04F);
        if (volume > 0.2F && age % 60 == 1) mc.getMusicManager().stopPlaying();
        keepStep(now);
    }

    /**
     * The more cracks in his bell, the fuller the march: the drum alone, then his staff between the beats, then the strings, and before the last
     * blow the dread never quite leaves. While he tolls it always swells: that is how one hears the opening come.
     */
    private void mix() {
        TollerClip clip = toller.show().clip();
        int cracks = Math.min(TollerMath.CLANGS, toller.cracks());
        float wood = cracks >= 1 ? 1 : 0, strings = cracks >= 2 ? 1 : 0, dread = cracks >= 3 ? 0.4F : 0;
        // In act two all of it plays from the start; only the dread waits until two more wrong notes are left.
        if (act.isChained()) dread = act == TollerAct.THREE ? 0.25F + 0.05F * toller.tolls() : toller.notes() >= 2 ? 0.4F : 0;
        float[] next = switch (clip.kin()) {
            case WALK -> new float[] {1, strings, Mth.clamp(toller.paceShare(1), 0, 1) > 0.4F ? wood : 0, dread};
            // Before the Hush all falls quiet but the dread.
            case HUSH -> new float[] {0.5F, 0, 0, 1};
            case TOLL, WAVE, GRAVE -> new float[] {1, 0.35F * strings, 0, 1};
            case CHAIN_FALL, CHAIN_CATCH -> new float[] {1, strings, 0, 1};
            case CHAIN_BELOW, CHAIN_BURST -> new float[] {0.45F, 0, 0, 1};
            case SINK, RISE -> new float[] {0.6F, 0, 0, 0.8F};
            case CLANG, CLANG_PERFECT -> new float[] {0.7F, 0.2F * strings, 0, 0};
            // The march is over and an ending of its own follows (TollerSight): at his last toll, or with the last crack.
            case WON -> toller.tickCount - toller.show().startedAt() < clip.wonRings() ? new float[] {1, 0.35F * strings, 0, 1} : new float[4];
            case BEATEN -> new float[4];
            case THIRD_KNEEL, THIRD_KNELT, THIRD_SHATTER -> new float[4];
            // Act three: he stands at the bell, and the march goes on without a step.
            case IDLE, STRIKE, BOLT -> act == TollerAct.THREE ? new float[] {1, strings, wood, dread} : new float[] {0.9F, 0.8F * strings, 0, dread};
            default -> new float[] {0.9F, 0.8F * strings, 0, dread};
        };
        if (age % 10 == 1) cursed = cursedNear();
        // Only a breath of them while the opening comes: that is the dread's, and his ending is his own.
        float choir = clip.kin() == TollerClip.BEATEN || clip.kin() == TollerClip.WON && next[0] == 0 ? 0 : clip.isStruck() ? 0.4F : clip.kin() == TollerClip.HUSH ? 0.3F : clip.isToll() && clip != TollerClip.CHAIN_FALL ? 0.6F : 1;
        next = withChoir(next, CurseRules.voices(cursed), choir);
        gains = next;
        TollerMarchStream mixed = stream;
        if (mixed != null) mixed.setGains(next);
    }

    /** A part of the choir has two voices: with one it is half as loud. */
    private static float[] withChoir(float[] march, int voices, float loud) {
        float[] all = java.util.Arrays.copyOf(march, PARTS.length + CHOIR);
        for (int part = 0; part < CHOIR; part++) all[PARTS.length + part] = loud * CHOIR_LOUD * Mth.clamp((voices - 2 * part) / 2F, 0, 1);
        return all;
    }

    private int cursedNear() {
        int count = 0;
        for (NpcEntity npc : toller.level().getEntitiesOfClass(NpcEntity.class, toller.getBoundingBox().inflate(FAR, 32, FAR))) if (npc.isCursed()) count++;
        return count;
    }

    /** A CLANG strikes the music dumb for a moment. */
    private float hushed() {
        boolean struck = toller.show().clip().isStruck();
        if (struck && toller.show().startedAt() != struckAt) {
            struckAt = toller.show().startedAt();
            hush = 0;
        }
        hush = Math.min(HUSH + BACK, hush + 1);
        return hush <= HUSH ? 0.06F : 0.06F + 0.94F * (hush - HUSH) / BACK;
    }

    private void keepStep(long now) {
        double off = beat() - heard(now);
        offFor = Math.abs(off) > OFF ? offFor + 1 : 0;
        TollerMarchStream mixed = stream;
        if (mixed == null || offFor < OFF_FOR || age - movedAt < MOVE_GAP) return;
        mixed.move(off);
        ticksThen += off;
        movedAt = age;
        offFor = 0;
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public CompletableFuture<AudioStream> getStream(SoundBufferLibrary buffers, Sound sound, boolean looping) {
        CompletableFuture<?>[] opening = new CompletableFuture<?>[PARTS.length + CHOIR];
        short[][] parts = new short[opening.length][];
        // Acts two and three have the same four, faster.
        String two = act == TollerAct.THREE ? "3_" : act == TollerAct.TWO ? "2_" : "_";
        for (int i = 0; i < opening.length; i++) {
            int part = i;
            String name = "sounds/toller/" + (i < PARTS.length ? "march" + two + PARTS[i] : "choir" + two + (i - PARTS.length + 1));
            opening[i] = buffers.getStream(ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, name + ".ogg"), false)
                    .thenAccept(from -> parts[part] = readAll(from, samples));
        }
        return CompletableFuture.allOf(opening).thenApply(done -> {
            TollerMarchStream mixed = new TollerMarchStream(parts, gains, this::heard);
            stream = mixed;
            return mixed;
        });
    }

    private static short[] readAll(AudioStream from, int samples) {
        short[] all = new short[samples];
        int[] count = {0};
        FloatConsumer into = value -> {
            if (count[0] < samples) all[count[0]++] = (short) (Mth.clamp(value, -1, 1) * 32767);
        };
        try (AudioStream open = from) {
            FloatSampleSource source = (FloatSampleSource) open;
            while (count[0] < samples && source.readChunk(into)) { }
        } catch (IOException e) {
            DynamicVillages.LOGGER.warn("Could not read the Toller's march: {}", e.toString());
        }
        return all;
    }
}
