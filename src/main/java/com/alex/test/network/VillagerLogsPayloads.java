package com.alex.test.network;

import com.alex.test.DynamicVillages;
import com.alex.test.client.ClientVillagerLogs;
import com.alex.test.entity.NpcEntity;
import com.alex.test.ui.VillagerMenu;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.ThoughtState;
import com.alex.test.village.brain.VillagerBrain;
import com.alex.test.village.brain.VillagerDiary;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The villager screen's Logs tab (operators only; tabs round B of
 * docs/features/village-life/2026-12-04-villager-diary-and-work-reasons.plan.md): the window asks
 * ({@link Request}) when the tab opens and on Refresh; the server answers ({@link Logs}) with a
 * "Now" line and the last lines of that villager's diary file. Asked again on the server every
 * time: permission 2 and that villager's screen open. The file is read on the diary thread.
 */
public final class VillagerLogsPayloads {

    public static final int MAX_LINES = 300;
    /** Characters of diary sent at most, so a huge log cannot flood the client. */
    public static final int MAX_CHARS = 32_000;
    private static final int MAX_LINE = 512;

    private VillagerLogsPayloads() {}

    public static void register(PayloadRegistrar registrar) {
        registrar.playToServer(Request.TYPE, Request.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> answer(payload, ctx.player())));
        registrar.playToClient(Logs.TYPE, Logs.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientVillagerLogs.set(payload.villagerId(),
                        payload.now(), payload.lines())));
    }

    private static void answer(Request request, Player sender) {
        if (!(sender instanceof ServerPlayer player) || !VillagerMenu.mayReadLogs(player)) return;
        if (!(player.containerMenu instanceof VillagerMenu menu) || menu.getVillagerId() != request.villagerId()) return;
        Entity entity = player.level().getEntity(request.villagerId());
        if (!(entity instanceof NpcEntity npc) || !(player.level() instanceof ServerLevel level)) return;
        VillagerModel model = npc.resolveVillageModel(level);
        VillagerBrain brain = model == null ? null : model.brain();
        String now = nowLine(npc, brain, level);
        MinecraftServer server = level.getServer();
        if (brain == null) {
            PacketDistributor.sendToPlayer(player, new Logs(request.villagerId(), now,
                    List.of("(no village brain for this villager: it belongs to no village)")));
            return;
        }
        if (!VillagerDiary.enabled) {
            PacketDistributor.sendToPlayer(player, new Logs(request.villagerId(), now,
                    List.of("(diaries are switched off: /villager diary on)")));
            return;
        }
        brain.diary().readTail(MAX_LINES, MAX_CHARS, lines -> server.execute(() -> {
            // The player may have closed the screen or left while the file was read.
            if (player.hasDisconnected() || !(player.containerMenu instanceof VillagerMenu open)
                    || open.getVillagerId() != request.villagerId()) return;
            PacketDistributor.sendToPlayer(player, new Logs(request.villagerId(), now,
                    lines.isEmpty() ? List.of("(no diary lines yet)") : lines));
        }));
    }

    /** One line about what the villager is doing right now, for the top of the tab. */
    private static String nowLine(NpcEntity npc, VillagerBrain brain, ServerLevel level) {
        StringBuilder out = new StringBuilder();
        out.append(npc.getProfession().name());
        if (brain != null) {
            Activity current = brain.currentActivity();
            if (current == null) {
                out.append(" · idle");
            } else {
                long seconds = Math.max(0L, (level.getGameTime() - brain.activitySince()) / 20L);
                out.append(" · ").append(current.name()).append(" ").append(seconds).append(" s");
            }
            ThoughtState thought = brain.lastThought();
            if (thought != null) out.append(" · thought ").append(thought.name());
            out.append(String.format(Locale.ROOT, " · food %.0f · mood %.0f", brain.needs().hunger, brain.needs().wellbeing));
        }
        out.append(" · why ").append(npc.workReason().name());
        out.append(String.format(Locale.ROOT, " · hp %.0f/%.0f · at %d %d %d",
                npc.getHealth(), npc.getMaxHealth(), npc.getBlockX(), npc.getBlockY(), npc.getBlockZ()));
        return out.toString();
    }

    /** "Send me this villager's logs" (its entity id; that villager's screen must be open). */
    public record Request(int villagerId) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(Identifier.fromNamespaceAndPath(
                DynamicVillages.MODID, "villager_logs_request"));
        public static final StreamCodec<FriendlyByteBuf, Request> CODEC = new StreamCodec<>() {
            @Override public Request decode(FriendlyByteBuf buffer) {
                return new Request(buffer.readVarInt());
            }
            @Override public void encode(FriendlyByteBuf buffer, Request payload) {
                buffer.writeVarInt(payload.villagerId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** The "Now" line and the diary's last lines, oldest first. */
    public record Logs(int villagerId, String now, List<String> lines) implements CustomPacketPayload {
        public static final Type<Logs> TYPE = new Type<>(Identifier.fromNamespaceAndPath(
                DynamicVillages.MODID, "villager_logs"));
        public static final StreamCodec<FriendlyByteBuf, Logs> CODEC = new StreamCodec<>() {
            @Override public Logs decode(FriendlyByteBuf buffer) {
                int id = buffer.readVarInt();
                String now = buffer.readUtf(MAX_LINE);
                int count = Math.min(MAX_LINES, Math.max(0, buffer.readVarInt()));
                List<String> lines = new ArrayList<>(count);
                for (int i = 0; i < count; i++) lines.add(buffer.readUtf(MAX_LINE));
                return new Logs(id, now, List.copyOf(lines));
            }
            @Override public void encode(FriendlyByteBuf buffer, Logs payload) {
                buffer.writeVarInt(payload.villagerId());
                buffer.writeUtf(cut(payload.now()), MAX_LINE);
                int count = Math.min(MAX_LINES, payload.lines().size());
                buffer.writeVarInt(count);
                for (int i = payload.lines().size() - count; i < payload.lines().size(); i++) {
                    buffer.writeUtf(cut(payload.lines().get(i)), MAX_LINE);
                }
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

        private static String cut(String line) {
            return line.length() <= MAX_LINE ? line : line.substring(0, MAX_LINE - 3) + "...";
        }
    }
}
