package com.alex.test.client;

import net.minecraft.client.sounds.AudioStream;
import org.lwjgl.BufferUtils;

import javax.sound.sampled.AudioFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * The parts of the Toller's march, wholly in memory and mixed sample by sample, round and round without a seam. Unlike
 * {@link BandMixStream} it hands Minecraft a seventh of a second at a time (Minecraft keeps four pieces queued, by itself four
 * seconds), so a part comes in half a second after it is wanted, and it can be moved to another place of the music.
 * It hands out two channels: a part recorded in stereo as it is, a part with one channel in the middle.
 */
final class TollerMarchStream implements AudioStream {

    static final int RATE = 44100;
    private static final int PIECE = RATE / 7;
    /** A part comes in or goes out over so long; a move to another place is faded over so long. */
    private static final float GLIDE = 1F / (0.5F * RATE);
    private static final int MOVE = RATE / 20;
    private static final float ROUND_FROM = 24000;
    /**
     * How loud Minecraft's sound library plays one channel on each side when it has no place in the world (measured, 12-30). Without it
     * our own parts would be 4.5 dB louder in this mix than they were alone.
     */
    static final float MIDDLE = 0.596F;

    /** One part: as many frames as the whole round has, or a half, a third of it: then it goes round more often. Two values each when it is stereo. */
    record Part(short[] samples, boolean stereo) {
        int frames() {
            return stereo ? samples.length / 2 : samples.length;
        }
    }

    private final Part[] parts;
    /** Frames of the whole round. */
    private final int length;
    private final float[] gains;
    /** Where the music should be at a moment ({@code System.nanoTime}), in ticks: only asked for the first piece. */
    private final java.util.function.LongToDoubleFunction where;
    private volatile float[] wanted;
    private volatile double moveBy;
    private boolean begun;
    private long at, old;
    private int moving;
    private float left, right;

    TollerMarchStream(Part[] parts, int length, float[] gains, java.util.function.LongToDoubleFunction where) {
        this.parts = parts;
        this.length = length;
        this.gains = gains.clone();
        this.wanted = gains.clone();
        this.where = where;
    }

    void setGains(float[] gains) {
        wanted = gains.clone();
    }

    /** So many ticks further on (or back). Game thread; carried out with the next piece. */
    void move(double ticks) {
        moveBy = ticks;
    }

    @Override
    public AudioFormat getFormat() {
        return new AudioFormat(RATE, 16, 2, true, false);
    }

    @Override
    public ByteBuffer read(int size) {
        if (!begun) {
            begun = true;
            at = Math.round(where.applyAsDouble(System.nanoTime()) * RATE / 20);
        }
        double by = moveBy;
        if (by != 0) {
            moveBy = 0;
            old = at;
            at += Math.round(by * RATE / 20);
            moving = MOVE;
        }
        int count = Math.min(Math.max(1, size / 4), PIECE);
        ByteBuffer out = BufferUtils.createByteBuffer(count * 4).order(ByteOrder.LITTLE_ENDIAN);
        float[] goal = wanted;
        for (int i = 0; i < count; i++) {
            for (int p = 0; p < gains.length; p++) {
                if (gains[p] < goal[p]) gains[p] = Math.min(goal[p], gains[p] + GLIDE);
                else if (gains[p] > goal[p]) gains[p] = Math.max(goal[p], gains[p] - GLIDE);
            }
            sum(at++);
            if (moving > 0) {
                float still = moving-- / (float) MOVE, newLeft = left, newRight = right;
                sum(old++);
                left = newLeft * (1 - still) + left * still;
                right = newRight * (1 - still) + right * still;
            }
            out.putShort((short) Math.round(soft(left))).putShort((short) Math.round(soft(right)));
        }
        out.flip();
        return out;
    }

    /** All parts and the whole choir at once go over the top now and then: rounded off from three quarters up instead of cut. */
    private static float soft(float x) {
        float loud = Math.abs(x);
        if (loud <= ROUND_FROM) return x;
        float room = 32767 - ROUND_FROM, over = loud - ROUND_FROM;
        return Math.signum(x) * (ROUND_FROM + room * over / (over + room));
    }

    /** Both channels at that moment of the music, into {@link #left} and {@link #right}. */
    private void sum(long time) {
        int round = (int) Math.floorMod(time, (long) length);
        left = right = 0;
        for (int p = 0; p < parts.length; p++) {
            float gain = gains[p];
            if (gain <= 0) continue;
            short[] samples = parts[p].samples();
            int i = round % parts[p].frames();
            if (parts[p].stereo()) {
                left += samples[2 * i] * gain;
                right += samples[2 * i + 1] * gain;
            } else {
                float middle = samples[i] * gain * MIDDLE;
                left += middle;
                right += middle;
            }
        }
    }

    @Override
    public void close() {}
}
