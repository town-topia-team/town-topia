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
 */
final class TollerMarchStream implements AudioStream {

    static final int RATE = 44100;
    private static final int PIECE = RATE / 7;
    /** A part comes in or goes out over so long; a move to another place is faded over so long. */
    private static final float GLIDE = 1F / (0.5F * RATE);
    private static final int MOVE = RATE / 20;
    private static final float ROUND_FROM = 24000;

    private final short[][] parts;
    private final int length;
    private final float[] gains;
    /** Where the music should be at a moment ({@code System.nanoTime}), in ticks: only asked for the first piece. */
    private final java.util.function.LongToDoubleFunction where;
    private volatile float[] wanted;
    private volatile double moveBy;
    private boolean begun;
    private long at, old;
    private int moving;

    TollerMarchStream(short[][] parts, float[] gains, java.util.function.LongToDoubleFunction where) {
        this.parts = parts;
        this.length = parts[0].length;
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
        return new AudioFormat(RATE, 16, 1, true, false);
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
        int count = Math.min(Math.max(1, size / 2), PIECE);
        ByteBuffer out = BufferUtils.createByteBuffer(count * 2).order(ByteOrder.LITTLE_ENDIAN);
        float[] goal = wanted;
        for (int i = 0; i < count; i++) {
            for (int p = 0; p < gains.length; p++) {
                if (gains[p] < goal[p]) gains[p] = Math.min(goal[p], gains[p] + GLIDE);
                else if (gains[p] > goal[p]) gains[p] = Math.max(goal[p], gains[p] - GLIDE);
            }
            float sum = sample(at++);
            if (moving > 0) {
                float left = moving-- / (float) MOVE;
                sum = sum * (1 - left) + sample(old++) * left;
            }
            out.putShort((short) Math.round(soft(sum)));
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

    private float sample(long time) {
        int i = (int) Math.floorMod(time, (long) length);
        float sum = 0;
        for (int p = 0; p < parts.length; p++) if (gains[p] > 0) sum += parts[p][i] * gains[p];
        return sum;
    }

    @Override
    public void close() {}
}
