package com.alex.test.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;

/**
 * Test harness screenshots (mctest {@code client_smoke}), for the dev render client only: it is inert unless the
 * JVM runs with {@code -Dtowntopia.testkit.shots=true}, which only the {@code renderClient} run in build.gradle sets.
 *
 * <p>A system chat line {@code [mctest-shot] <name>} (sent with {@code /tellraw} over RCON) saves the frame as
 * {@code screenshots/<name>.png} and is not shown in chat. 26.3 reads keys through SDL, so the F2 the harness used to
 * post to the parked window no longer takes a screenshot; this way nothing touches the window or its input.
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class TestShots {
    private static final boolean ON = Boolean.getBoolean("towntopia.testkit.shots");
    private static final String PREFIX = "[mctest-shot] ";
    /** {@code [mctest-walkprobe] <seconds>}: log every villager's walk track twice a second (TestShots.walk lines). */
    private static final String PROBE = "[mctest-walkprobe] ";
    private static int probeTicks;
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    @SubscribeEvent
    public static void onClientTick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event) {
        if (!ON || probeTicks <= 0) return;
        probeTicks--;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || probeTicks % 10 != 0) return;
        for (net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof com.alex.test.entity.NpcEntity npc && npc.distanceToSqr(mc.player) < 48 * 48) {
                LOGGER.info("[TestShots.walk] {} {} {} {} | {}", npc.getId(), npc.getName().getString(), npc.getAnimation(),
                        npc.walkProbe(), npc.handProbe);
            }
        }
    }

    private TestShots() {}

    /** A walk probe is running (the held-item layer then notes its hand flags). */
    static boolean probing() {
        return ON && probeTicks > 0;
    }

    @SubscribeEvent
    public static void onSystemChat(ClientChatReceivedEvent.System event) {
        if (!ON) return;
        String text = event.getMessage().getString();
        if (text.startsWith(PROBE)) {
            event.setCanceled(true);
            try {
                probeTicks = Integer.parseInt(text.substring(PROBE.length()).trim()) * 20;
            } catch (NumberFormatException e) {
                probeTicks = 200;
            }
            return;
        }
        if (!text.startsWith(PREFIX)) return;
        event.setCanceled(true);
        String name = text.substring(PREFIX.length()).trim().replaceAll("[^A-Za-z0-9_.-]", "_");
        if (name.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> Screenshot.grab(mc.gameDirectory, name + ".png", mc.gameRenderer.mainRenderTarget(), 1,
                message -> { }));
    }
}
