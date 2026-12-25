package com.alex.test.network;

import com.alex.test.DynamicVillages;
import com.alex.test.client.ClientVillagerDiary;
import com.alex.test.entity.NpcEntity;
import com.alex.test.ui.VillagerMenu;
import com.alex.test.village.brain.DiaryBook;
import com.alex.test.village.brain.EveningSchedule;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Diary tab's pages (docs/features/village-life/2026-12-04-diary-tab-redesign.plan.md round 2): the window
 * asks for one day of the villager's diary book ({@link Request}, day -1 = today) and the server reads it on the
 * diary file thread and answers ({@link Page}). Anyone with that villager's screen open may ask (no operator
 * rights: these are the player-facing lines, as codes). Each page reads the whole book on the one diary thread
 * every villager writes on, so a player has one page being read at a time and a short wait between pages
 * ({@link #ASKS}); a page asked for too soon is read when its turn comes, and only the newest one waits.
 */
public final class VillagerDiaryPayloads {

    public static final int MAX_ENTRIES = 400;
    private static final int MAX_ENTRY = 256;
    /** Ticks between the start of one page and the next for one player (a page flip is rarely faster). */
    static final int COOLDOWN_TICKS = 5;
    /** A page not answered by then is let go, so a player is never left without pages. */
    private static final int GIVE_UP_TICKS = 200;
    private static final RequestGate<UUID, Request> ASKS = new RequestGate<>(COOLDOWN_TICKS, GIVE_UP_TICKS);

    private VillagerDiaryPayloads() {}

    public static void register(PayloadRegistrar registrar) {
        registrar.playToServer(Request.TYPE, Request.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> offer(payload, ctx.player())));
        registrar.playToClient(Page.TYPE, Page.CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientVillagerDiary.set(payload)));
    }

    private static void offer(Request request, Player sender) {
        if (!(sender instanceof ServerPlayer player) || !asking(request, player)) return;
        Request now = ASKS.offer(player.getUUID(), request, player.server.getTickCount());
        if (now != null) answer(now, player);
    }

    /** Pages that waited for their turn. */
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        for (Map.Entry<UUID, Request> due : ASKS.due(server.getTickCount())) {
            ServerPlayer player = server.getPlayerList().getPlayer(due.getKey());
            if (player == null) {
                ASKS.forget(due.getKey());
            } else {
                answer(due.getValue(), player);
            }
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        ASKS.forget(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ASKS.clear();
    }

    /** The player still has that villager's screen open. */
    private static boolean asking(Request request, ServerPlayer player) {
        return player.containerMenu instanceof VillagerMenu menu && menu.getVillagerId() == request.villagerId();
    }

    /** Starts the read; the player's turn ends when the answer is out, or at once when there is nothing to read. */
    private static void answer(Request request, ServerPlayer player) {
        long turn = ASKS.turn(player.getUUID());
        Entity entity = asking(request, player) ? player.level().getEntity(request.villagerId()) : null;
        if (!(entity instanceof NpcEntity npc) || npc.getNpcId() == null || !(player.level() instanceof ServerLevel level)) {
            ASKS.done(player.getUUID(), turn);
            return;
        }
        DiaryBook.settle(npc);
        // Today is the page the villager writes on now (polish round 1), not the game's day.
        long today = DiaryBook.pageOf(npc, level.getDayTime());
        long day = request.day() < 0 || request.day() > today ? -1 : request.day();
        MinecraftServer server = level.getServer();
        DiaryBook.readDay(npc.getNpcId(), day, today, page -> server.execute(() -> {
            ASKS.done(player.getUUID(), turn);
            if (player.hasDisconnected() || !(player.containerMenu instanceof VillagerMenu open)
                    || open.getVillagerId() != request.villagerId()) return;
            PacketDistributor.sendToPlayer(player, new Page(request.villagerId(), page.day(), page.today(),
                    page.firstDay(), withoutTheDead(page.entries(), server)));
        }));
    }

    /**
     * A friend can die or leave where the villager does not hear of it: a page never misses somebody whose name no
     * villager carries any more ({@code PAST MISSED name days}, village/brain/DiaryPast).
     */
    private static List<String> withoutTheDead(List<String> entries, MinecraftServer server) {
        return entries.stream().filter(entry -> {
            String[] part = entry.split("\t");
            return part.length < 4 || !part[1].equals("PAST") || !part[2].equals("MISSED")
                    || com.alex.test.village.names.VillagerNameBook.get(server).isTaken(part[3]);
        }).toList();
    }

    /** "Send me this day of this villager's diary book" (entity id; day -1 = today). */
    public record Request(int villagerId, long day) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "villager_diary_request"));
        public static final StreamCodec<FriendlyByteBuf, Request> CODEC = new StreamCodec<>() {
            @Override public Request decode(FriendlyByteBuf buffer) {
                return new Request(buffer.readVarInt(), buffer.readVarLong());
            }
            @Override public void encode(FriendlyByteBuf buffer, Request payload) {
                buffer.writeVarInt(payload.villagerId());
                buffer.writeVarLong(payload.day());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** One day: its entries ("time TAB KIND TAB args"), oldest first, plus today and the book's first day. */
    public record Page(int villagerId, long day, long today, long firstDay, List<String> entries)
            implements CustomPacketPayload {
        public static final Type<Page> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(
                DynamicVillages.MODID, "villager_diary_page"));
        public static final StreamCodec<FriendlyByteBuf, Page> CODEC = new StreamCodec<>() {
            @Override public Page decode(FriendlyByteBuf buffer) {
                int id = buffer.readVarInt();
                long day = buffer.readVarLong();
                long today = buffer.readVarLong();
                long first = buffer.readVarLong();
                int count = Math.min(MAX_ENTRIES, Math.max(0, buffer.readVarInt()));
                List<String> entries = new ArrayList<>(count);
                for (int i = 0; i < count; i++) entries.add(buffer.readUtf(MAX_ENTRY));
                return new Page(id, day, today, first, List.copyOf(entries));
            }
            @Override public void encode(FriendlyByteBuf buffer, Page payload) {
                buffer.writeVarInt(payload.villagerId());
                buffer.writeVarLong(payload.day());
                buffer.writeVarLong(payload.today());
                buffer.writeVarLong(payload.firstDay());
                int count = Math.min(MAX_ENTRIES, payload.entries().size());
                buffer.writeVarInt(count);
                for (int i = 0; i < count; i++) {
                    String entry = payload.entries().get(i);
                    buffer.writeUtf(entry.length() <= MAX_ENTRY ? entry : entry.substring(0, MAX_ENTRY), MAX_ENTRY);
                }
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
