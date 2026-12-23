package com.alex.test.village.names;

import com.alex.test.DynamicVillages;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import com.alex.test.network.compat.ByteBufCodecs;
import com.alex.test.network.compat.StreamCodec;
import com.alex.test.network.compat.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.TickEvent;
import com.alex.test.network.compat.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Every village's name, sent to every player's game: at login, and again whenever one changes (a rename, a
 * new owner, a new village, another mod's style). Already written out on the server, so a game never has to
 * ask: the Mayor's title and rename panel read it, and other mods' screens may too ({@code ClientVillageNames}).
 * Worked out again every {@link #CHECK_TICKS}, and the next tick after {@link #markChanged}; sent only when
 * something differs. The list goes in parts of {@link #PART_SIZE} (a world with thousands of villages would
 * otherwise pass the packet size limit); the game swaps in the new list when the last part arrives.
 */
public final class VillageNameSync {

    private static final int CHECK_TICKS = 100;
    /** More than this many villages are not sent (a game only needs the ones near it, and this is plenty). */
    private static final int MAX_SENT = 4096;
    /** Villages per packet: well under the 1 MiB packet limit even with long, styled names. */
    private static final int PART_SIZE = 128;

    private static volatile boolean changed = true;
    private static List<Entry> last = List.of();

    private VillageNameSync() {}

    /**
     * One village: the name the owner gave it ("" for none), and its name as a title and inside a sentence
     * (written by any formatter, or the owner's default when it has no name), and when a player first claimed
     * or founded it (real-life ms since 1970, 0 for not yet; {@code foundedDateOnly}: a calendar day an operator
     * set, see {@link FoundedDate}).
     */
    public record Entry(UUID villageId, String name, Component title, Component inSentence, long foundedAt,
                        boolean foundedDateOnly) {
        public boolean custom() {
            return !name.isEmpty();
        }
    }

    public static void markChanged() {
        changed = true;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return; // Forge fires start and end; NeoForge's Post is the end
        MinecraftServer server = event.getServer();
        if (!changed && server.getTickCount() % CHECK_TICKS != 0) return;
        changed = false;
        List<Entry> now = entries(server);
        if (now.equals(last)) return;
        last = now;
        for (Names part : parts(now)) PacketDistributor.sendToAllPlayers(part);
    }

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        // Only this player: the last list sent is left alone, so a change still waiting for the next check
        // reaches everyone else too.
        for (Names part : parts(entries(player.server))) PacketDistributor.sendToPlayer(player, part);
    }

    /** The list in packets of {@link #PART_SIZE}; at least one, so an empty list still clears the game's. */
    private static List<Names> parts(List<Entry> entries) {
        List<Names> out = new ArrayList<>();
        int size = entries.size();
        for (int from = 0; from < size || from == 0; from += PART_SIZE) {
            int to = Math.min(size, from + PART_SIZE);
            out.add(new Names(entries.subList(from, to), from == 0, to >= size));
        }
        return out;
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        last = List.of();
        changed = true;
    }

    private static List<Entry> entries(MinecraftServer server) {
        List<Entry> out = new ArrayList<>();
        for (VillageManager village : VillageManagerRegistry.get(server).all()) {
            if (out.size() >= MAX_SENT) break;
            // Owned before founding dates were kept: its count starts now.
            if (village.claim().hasOwner()) VillageNames.noteFounded(village);
            out.add(new Entry(village.getVillageId(), VillageNames.customName(village),
                    VillageNames.get(village, VillageNames.Form.TITLE),
                    VillageNames.get(village, VillageNames.Form.IN_SENTENCE), VillageNames.foundedAt(village),
                    VillageNames.foundedDateOnly(village)));
        }
        return List.copyOf(out);
    }

    /**
     * One part of the list: {@code first} starts a new list, {@code last} makes it the game's (replacing what
     * it had).
     */
    public record Names(List<Entry> entries, boolean first, boolean last) implements CustomPacketPayload {
        public static final Type<Names> TYPE = new Type<>(new ResourceLocation(
                DynamicVillages.MODID, "village_names"));
        private static final StreamCodec<FriendlyByteBuf, Component> TEXT = ByteBufCodecs.COMPONENT;
        public static final StreamCodec<FriendlyByteBuf, Names> CODEC = new StreamCodec<>() {
            @Override
            public Names decode(FriendlyByteBuf buffer) {
                boolean first = buffer.readBoolean();
                boolean last = buffer.readBoolean();
                int count = Math.min(buffer.readVarInt(), PART_SIZE);
                List<Entry> entries = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    entries.add(new Entry(buffer.readUUID(), buffer.readUtf(VillageNames.MAX_LENGTH * 4),
                            TEXT.decode(buffer), TEXT.decode(buffer), buffer.readVarLong(), buffer.readBoolean()));
                }
                return new Names(List.copyOf(entries), first, last);
            }

            @Override
            public void encode(FriendlyByteBuf buffer, Names payload) {
                buffer.writeBoolean(payload.first());
                buffer.writeBoolean(payload.last());
                buffer.writeVarInt(payload.entries().size());
                for (Entry entry : payload.entries()) {
                    buffer.writeUUID(entry.villageId());
                    buffer.writeUtf(entry.name(), VillageNames.MAX_LENGTH * 4);
                    TEXT.encode(buffer, entry.title());
                    TEXT.encode(buffer, entry.inSentence());
                    buffer.writeVarLong(entry.foundedAt());
                    buffer.writeBoolean(entry.foundedDateOnly());
                }
            }
        };

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
