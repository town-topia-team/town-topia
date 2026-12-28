package com.alex.test.client;

import com.alex.test.network.TollerPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Every message of the bell fight, in and out, goes through here, so that a slow line can be tried out on a fast one
 * ({@code /vtest toller delay}): half the delay on the way in, half on the way out. Without it nothing waits.
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class TollerLine {

    private record Waiting(long due, Runnable what) {}

    private static final Deque<Waiting> WAITING = new ArrayDeque<>();
    private static int slowMs;

    private TollerLine() {}

    /** Something heard from the server. */
    public static void in(Runnable what) {
        later(what);
    }

    static void out(CustomPacketPayload payload) {
        later(() -> {
            if (Minecraft.getInstance().getConnection() != null) PacketDistributor.sendToServer(payload);
        });
    }

    /** The server asks how long the line is. */
    public static void answer(TollerPayloads.Ask ask) {
        in(() -> out(new TollerPayloads.Answer(ask.number())));
    }

    public static void slow(int ms) {
        slowMs = ms;
    }

    /** A made-up delay stays in the world it was made for. */
    @SubscribeEvent
    public static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
        WAITING.clear();
        slowMs = 0;
    }

    private static void later(Runnable what) {
        if (slowMs <= 0 && WAITING.isEmpty()) what.run();
        else WAITING.addLast(new Waiting(System.nanoTime() + slowMs * 500_000L, what));
    }

    @SubscribeEvent
    public static void onFrame(RenderFrameEvent.Pre event) {
        if (WAITING.isEmpty()) return;
        if (Minecraft.getInstance().level == null) {
            WAITING.clear();
            slowMs = 0;
            return;
        }
        // Only those that were waiting when the frame began: an answer put in by one of them has its own half to wait.
        for (int left = WAITING.size(); left > 0 && WAITING.peekFirst().due() - System.nanoTime() <= 0; left--) WAITING.pollFirst().what().run();
    }
}
