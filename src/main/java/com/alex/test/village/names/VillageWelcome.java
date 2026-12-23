package com.alex.test.village.names;

import com.alex.test.Config;
import com.alex.test.DynamicVillages;
import com.alex.test.Tr;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.claims.ClaimLock;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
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

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * "Welcome to Oakvale" when a player walks, rides or teleports into a village, and "Leaving Oakvale" when they
 * go out: one line just above the health and hunger bars, never in chat, worded a few ways at random. Checked twice a second per player; a line shows only when the village they are in
 * changes, and the same village says it again only after {@link Config#villageWelcomeRepeatSeconds}, so walking
 * along the border says it once. Nothing at login or respawn: the village they are in then is just noted.
 * The owner gets a homely line, the people the owner listed "Welcome back", a Hostile player a red one. A village
 * nobody owns adds "(Unclaimed)": "You are now entering the Village of Evergreen (Unclaimed)". Each player can turn the lines off for
 * themselves (client setting), and the server for everyone.
 */
public final class VillageWelcome {

    private static final int CHECK_TICKS = 10;

    /** Each player's village as of the last check (absent: outside every village). */
    private static final Map<UUID, UUID> INSIDE = new HashMap<>();
    /** Player + village -> game time of the last welcome, and of the last "Leaving". */
    private static final Map<String, Long> LAST_WELCOME = new HashMap<>();
    private static final Map<String, Long> LAST_LEAVING = new HashMap<>();
    /** Whether the lines were on at the last check: turned back on, where everyone stands is only noted. */
    private static boolean wasOn;

    private VillageWelcome() {}

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return; // Forge fires start and end; NeoForge's Post is the end
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % CHECK_TICKS != 0) return;
        boolean welcome = Config.villageWelcome();
        boolean leaving = Config.villageLeaving();
        if (!welcome && !leaving) {
            INSIDE.clear();
            wasOn = false;
            return;
        }
        VillageManagerRegistry registry = VillageManagerRegistry.get(server);
        if (!wasOn) {
            // Just turned on (or the server just started): note where everyone is, as at login, so the
            // players already inside a village aren't all welcomed at once.
            wasOn = true;
            for (ServerPlayer player : server.getPlayerList().getPlayers()) note(player);
            return;
        }
        long now = server.overworld().getGameTime();
        long again = Config.villageWelcomeRepeatSeconds() * 20L;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isSpectator() || !player.isAlive()) continue;
            VillageManager here = villageAt(registry, player);
            UUID hereId = here == null ? null : here.getVillageId();
            UUID before = INSIDE.get(player.getUUID());
            if (java.util.Objects.equals(hereId, before)) continue;
            if (hereId == null) INSIDE.remove(player.getUUID());
            else INSIDE.put(player.getUUID(), hereId);

            VillageManager left = before == null ? null : registry.get(before);
            if (leaving && left != null && due(LAST_LEAVING, player, left, now, again)) {
                send(player, leavingLine(player, left));
            }
            if (welcome && here != null && due(LAST_WELCOME, player, here, now, again)) {
                send(player, welcomeLine(player, here));
            }
        }
        if (LAST_WELCOME.size() + LAST_LEAVING.size() > 512) {
            LAST_WELCOME.values().removeIf(at -> now - at > again);
            LAST_LEAVING.values().removeIf(at -> now - at > again);
        }
    }

    /** Who the player is to the village, for which lines they get. */
    private enum Who { HOSTILE, OWNER, MEMBER, VISITOR }

    private static Who who(ServerPlayer player, VillageManager village) {
        if (ClaimLock.isHostileIn(player, village)) return Who.HOSTILE;
        if (!village.claim().hasOwner()) return Who.VISITOR;
        return switch (village.claim().rankOf(player.getUUID())) {
            case OWNER -> Who.OWNER;
            case OFFICER, FRIEND -> Who.MEMBER;
            default -> Who.VISITOR;
        };
    }

    /**
     * One of a few lines for walking in, picked at random: red for a Hostile player, homely for the owner,
     * "Welcome back" for the people the owner listed, a plain welcome for everyone else. A village nobody owns
     * adds "(Unclaimed)".
     */
    private static Component welcomeLine(ServerPlayer player, VillageManager village) {
        Component name = VillageNames.get(village, VillageNames.Form.IN_SENTENCE).copy().withStyle(ChatFormatting.GOLD);
        Component start = VillageNames.get(village, VillageNames.Form.SENTENCE_START).copy().withStyle(ChatFormatting.GOLD);
        int pick = player.getRandom().nextInt(3);
        net.minecraft.network.chat.MutableComponent line = switch (who(player, village)) {
            case HOSTILE -> (switch (pick) {
                case 0 -> Tr.c("chat.dynamicvillages.name.hostile_1", "You are not welcome in %s", name);
                case 1 -> Tr.c("chat.dynamicvillages.name.hostile_2", "%s does not want you here", start);
                default -> Tr.c("chat.dynamicvillages.name.hostile_3", "Turn back: %s is closed to you", name);
            }).withStyle(ChatFormatting.RED);
            case OWNER -> switch (pick) {
                case 0 -> Tr.c("chat.dynamicvillages.name.home_1", "Welcome home to %s", name);
                case 1 -> Tr.c("chat.dynamicvillages.name.home_2", "Home sweet home: %s", name);
                default -> Tr.c("chat.dynamicvillages.name.home_3", "Back home in %s", name);
            };
            case MEMBER -> switch (pick) {
                case 0 -> Tr.c("chat.dynamicvillages.name.member_1", "Welcome back to %s", name);
                case 1 -> Tr.c("chat.dynamicvillages.name.member_2", "Good to see you again in %s", name);
                default -> Tr.c("chat.dynamicvillages.name.member_3", "You are back in %s", name);
            };
            case VISITOR -> switch (pick) {
                case 0 -> Tr.c("chat.dynamicvillages.name.welcome_1", "Welcome to %s", name);
                case 1 -> Tr.c("chat.dynamicvillages.name.welcome_2", "You are now entering %s", name);
                default -> Tr.c("chat.dynamicvillages.name.welcome_3", "Now entering %s", name);
            };
        };
        if (!village.claim().hasOwner()) {
            line.append(Tr.c("chat.dynamicvillages.name.unclaimed", " (Unclaimed)").withStyle(ChatFormatting.GRAY));
        }
        return line;
    }

    /** One of a few lines for walking out. */
    private static Component leavingLine(ServerPlayer player, VillageManager village) {
        Component name = VillageNames.get(village, VillageNames.Form.IN_SENTENCE).copy().withStyle(ChatFormatting.GOLD);
        int pick = player.getRandom().nextInt(3);
        return switch (who(player, village)) {
            case HOSTILE -> Tr.c("chat.dynamicvillages.name.leaving_hostile", "You left %s", name).withStyle(ChatFormatting.RED);
            case OWNER, MEMBER -> switch (pick) {
                case 0 -> Tr.c("chat.dynamicvillages.name.leaving_home_1", "Leaving %s. Safe travels!", name);
                case 1 -> Tr.c("chat.dynamicvillages.name.leaving_home_2", "You are leaving %s", name);
                default -> Tr.c("chat.dynamicvillages.name.leaving_home_3", "%s will be here when you get back", name);
            };
            case VISITOR -> switch (pick) {
                case 0 -> Tr.c("chat.dynamicvillages.name.leaving_1", "Leaving %s", name);
                case 1 -> Tr.c("chat.dynamicvillages.name.leaving_2", "You are now leaving %s", name);
                default -> Tr.c("chat.dynamicvillages.name.leaving_3", "Farewell from %s", name);
            };
        };
    }

    private static boolean due(Map<String, Long> last, ServerPlayer player, VillageManager village, long now, long again) {
        String key = player.getUUID() + "/" + village.getVillageId();
        Long at = last.get(key);
        if (at != null && now >= at && now - at < again) return false;
        last.put(key, now);
        return true;
    }

    private static void send(ServerPlayer player, Component line) {
        PacketDistributor.sendToPlayer(player, new Shown(line));
    }

    /** The village whose border holds the player, running or paused; null for none. */
    @Nullable
    private static VillageManager villageAt(VillageManagerRegistry registry, ServerPlayer player) {
        BlockPos pos = player.blockPosition();
        for (VillageManager village : registry.all()) {
            if (village.getLevel() != player.level() || village.getBellPos() == null) continue;
            if (village.contains(pos)) return village;
        }
        return null;
    }

    /** At login or respawn the village the player is in is only noted, so nothing shows. */
    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        note(event.getEntity());
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        note(event.getEntity());
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        INSIDE.remove(event.getEntity().getUUID());
    }

    private static void note(net.minecraft.world.entity.player.Player entity) {
        if (!(entity instanceof ServerPlayer player)) return;
        VillageManager here = villageAt(VillageManagerRegistry.get(player.server), player);
        if (here == null) INSIDE.remove(player.getUUID());
        else INSIDE.put(player.getUUID(), here.getVillageId());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        INSIDE.clear();
        wasOn = false;
        LAST_WELCOME.clear();
        LAST_LEAVING.clear();
    }

    /** The line to show above the hotbar (entering or leaving): never in chat. */
    public record Shown(Component line) implements CustomPacketPayload {
        public static final Type<Shown> TYPE = new Type<>(new ResourceLocation(
                DynamicVillages.MODID, "village_welcome"));
        private static final StreamCodec<FriendlyByteBuf, Component> TEXT = ByteBufCodecs.COMPONENT;
        public static final StreamCodec<FriendlyByteBuf, Shown> CODEC = new StreamCodec<>() {
            @Override
            public Shown decode(FriendlyByteBuf buffer) {
                return new Shown(TEXT.decode(buffer));
            }

            @Override
            public void encode(FriendlyByteBuf buffer, Shown payload) {
                TEXT.encode(buffer, payload.line());
            }
        };

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
