package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.ClientConfig;
import com.alex.test.client.ConstructionSiteOutline;
import com.alex.test.client.IrisShadowPass;
import com.alex.test.network.BuildOrderPayloads;
import com.alex.test.village.villagers.builder.blueprint.BlueprintLimits;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Ordered buildings see-through in the world ({@link SiteGhost}): the nearest {@link #MOST} within the range of their tape,
 * for every player who has them switched on ({@link ClientConfig#showBuildGhosts}). A building's file is asked for once
 * and kept for the session; what to mark on it is asked every two seconds, so nothing on the server has to know who
 * looks at what. Client thread only.
 */
public final class SiteGhosts {
    private SiteGhosts() {}

    private static final int MOST = 2;
    /** One that shows stays until another is this much nearer (blocks), or they would take turns. */
    private static final double STAYS = 8;
    /** Client ticks: between two looks which are nearest; between two questions about one; between two files. */
    private static final int CHOOSE_TICKS = 5, ASK_TICKS = 40, FILE_TICKS = 50;
    /** A file that did not come is asked for again after this long, then twice as long each time, up to the last. */
    private static final int AGAIN_TICKS = 200, LONGEST_TICKS = 6000;
    /** Files kept, the ones not used for longest go. */
    private static final int KEEP_FILES = 8;

    /** Nearest first. */
    private static final List<SiteGhost> SHOWN = new ArrayList<>();
    private static final Map<String, byte[]> FILES = new LinkedHashMap<>(16, 0.75F, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, byte[]> eldest) {
            return size() > KEEP_FILES;
        }
    };
    /** Per file: how often it was asked for, and the tick from which it may be asked for again. */
    private static final Map<String, int[]> ASKED = new HashMap<>();
    /** Files the server doesn't have any more, as it said itself. */
    private static final Set<String> GONE = new HashSet<>();
    private static int now, nextFile;

    /** A file on its way here. */
    private static final class Incoming {
        final String hash;
        final byte[] bytes;
        int received;

        Incoming(String hash, int size) {
            this.hash = hash;
            this.bytes = new byte[size];
        }
    }
    @Nullable private static Incoming incoming;

    // =========================================================================
    // Which ones
    // =========================================================================

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        now++;
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null || !ClientConfig.showBuildGhosts()) {
            closeAll();
            return;
        }
        if (now % CHOOSE_TICKS == 0) choose(level, minecraft.player.position());
        for (SiteGhost ghost : SHOWN) {
            ghost.tick();
            ask(ghost);
        }
    }

    private static void choose(ClientLevel level, Vec3 at) {
        record Near(BuildOrderPayloads.SiteRow site, @Nullable SiteGhost ghost, double distance) {}
        List<Near> near = new ArrayList<>();
        for (BuildOrderPayloads.SiteRow site : ConstructionSiteOutline.sites()) {
            if (site.file().isEmpty()) continue;
            SiteGhost ghost = shown(site.id());
            if (ghost != null && ghost.level != level) ghost = null;
            double distance = Math.sqrt(box(site).distanceToSqr(at));
            if (distance > (ghost == null ? BuildOrderPayloads.GHOST_RANGE : BuildOrderPayloads.GHOST_KEEP)) continue;
            near.add(new Near(site, ghost, ghost == null ? distance : distance - STAYS));
        }
        near.sort(Comparator.comparingDouble(Near::distance));
        List<SiteGhost> now = near.stream().limit(MOST)
                .map(each -> each.ghost() != null ? each.ghost() : new SiteGhost(each.site(), level)).toList();
        // Finished, cancelled, too far off, or of the world the player was in before.
        for (SiteGhost ghost : SHOWN) if (!now.contains(ghost)) ghost.close();
        SHOWN.clear();
        SHOWN.addAll(now);
    }

    private static AABB box(BuildOrderPayloads.SiteRow site) {
        return new AABB(site.origin().getX(), site.origin().getY(), site.origin().getZ(), site.origin().getX() + site.sizeX(),
                site.origin().getY() + site.sizeY(), site.origin().getZ() + site.sizeZ());
    }

    @Nullable
    private static SiteGhost shown(UUID id) {
        for (SiteGhost ghost : SHOWN) if (ghost.site.id().equals(id)) return ghost;
        return null;
    }

    private static void closeAll() {
        if (SHOWN.isEmpty()) return;
        for (SiteGhost ghost : SHOWN) ghost.close();
        SHOWN.clear();
    }

    /** An ordered building's file, if it came already ("Build again" on the desk). */
    @Nullable
    static byte[] bytes(String hash) {
        return FILES.get(hash);
    }

    /** The server said it doesn't have that file. {@link #askingFor} forgets it. */
    static boolean gone(String hash) {
        return GONE.contains(hash);
    }

    /** It is asked for once more: what was said about it before doesn't count. */
    static void askingFor(String hash) {
        GONE.remove(hash);
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        closeAll();
        FILES.clear();
        ASKED.clear();
        GONE.clear();
        incoming = null;
        nextFile = 0;
    }

    // =========================================================================
    // Asking the server
    // =========================================================================

    private static void ask(SiteGhost ghost) {
        String hash = ghost.site.file();
        boolean file = false;
        if (ghost.needsFile()) {
            byte[] bytes = FILES.get(hash);
            if (bytes != null) {
                ghost.read(bytes);
            } else {
                file = now >= nextFile && now >= ASKED.getOrDefault(hash, new int[2])[1];
            }
        }
        if (!file && now < ghost.nextAsk) return;
        ghost.nextAsk = now + ASK_TICKS;
        if (file) {
            int times = ASKED.getOrDefault(hash, new int[2])[0];
            ASKED.put(hash, new int[] {times + 1, now + Math.min(LONGEST_TICKS, AGAIN_TICKS << Math.min(times, 5))});
            nextFile = now + FILE_TICKS;
        }
        PacketDistributor.sendToServer(new BuildOrderPayloads.GhostRequest(ghost.site.id(), file, ghost.stamp()));
    }

    public static void marks(BuildOrderPayloads.GhostMarks payload) {
        SiteGhost ghost = shown(payload.projectId());
        if (ghost != null) ghost.marks(payload);
    }

    public static void file(BuildOrderPayloads.GhostFile piece) {
        if (piece.size() == 0) GONE.add(piece.hash());
        if (piece.size() <= 0 || piece.size() > BlueprintLimits.MAX_FILE_BYTES) return;
        if (piece.from() == 0) incoming = new Incoming(piece.hash(), piece.size());
        Incoming in = incoming;
        if (in == null || !in.hash.equals(piece.hash()) || in.bytes.length != piece.size() || in.received != piece.from()
                || piece.data().length > in.bytes.length - in.received) {
            incoming = null;
            return;
        }
        System.arraycopy(piece.data(), 0, in.bytes, in.received, piece.data().length);
        in.received += piece.data().length;
        if (in.received == in.bytes.length) {
            incoming = null;
            FILES.put(in.hash, in.bytes);
            GONE.remove(in.hash);
            return;
        }
        // Slow, but coming: nothing else is asked for meanwhile, nor this one again.
        nextFile = Math.max(nextFile, now + FILE_TICKS);
        ASKED.computeIfPresent(in.hash, (hash, asked) -> new int[] {asked[0], Math.max(asked[1], now + AGAIN_TICKS)});
    }

    // =========================================================================
    // Drawing, and the switch by command
    // =========================================================================

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (SHOWN.isEmpty() || event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        // Iris's shadow pass may run this stage too. F1 hides them with the rest.
        if (IrisShadowPass.active()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.options.hideGui) return;
        // The far one first: the near one is drawn over it.
        for (int i = SHOWN.size() - 1; i >= 0; i--) {
            SiteGhost ghost = SHOWN.get(i);
            if (ghost.level != minecraft.level || !event.getFrustum().isVisible(box(ghost.site).inflate(0.1))
                    || BuilderPlanClient.covers(ghost.site)) continue;
            ghost.render(minecraft, event.getCamera().getPosition(), event.getPartialTick().getGameTimeDeltaPartialTick(false));
        }
    }

    /** {@code /buildghosts [on|off]}: the switch of the desk's Projects tab, and what is drawn now. */
    @SubscribeEvent
    public static void registerCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("buildghosts").executes(ctx -> report(ctx.getSource()))
                .then(Commands.literal("on").executes(ctx -> {
                    ClientConfig.setShowBuildGhosts(true);
                    return report(ctx.getSource());
                }))
                .then(Commands.literal("off").executes(ctx -> {
                    ClientConfig.setShowBuildGhosts(false);
                    return report(ctx.getSource());
                })));
    }

    private static int report(CommandSourceStack source) {
        boolean on = ClientConfig.showBuildGhosts();
        source.sendSuccess(() -> on ? Tr.c("screen.dynamicvillages.builder_desk.ghosts_command_on", "Ghosts of ordered buildings are on.")
                : Tr.c("screen.dynamicvillages.builder_desk.ghosts_command_off", "Ghosts of ordered buildings are off. /buildghosts on shows them again."), false);
        if (on) for (SiteGhost ghost : SHOWN) source.sendSuccess(() -> Component.literal(ghost.report()), false);
        return 1;
    }
}
