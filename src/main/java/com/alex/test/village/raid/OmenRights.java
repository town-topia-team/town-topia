package com.alex.test.village.raid;

import com.alex.test.Config;
import com.alex.test.Tr;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.claims.ClaimLock;
import com.alex.test.village.names.VillageNames;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Who may call the Toller to a village with a Bad Omen. In a village someone owns (claims on), only players its
 * {@link ClaimLock.Act#RAID_OMEN} row allows: the Owner, and Officers and Friends to start with. A passing stranger's
 * Bad Omen does nothing there, even while nobody from the village is online. Operators with
 * {@code /villager claim bypass} and machines pass; {@code /raid omen} is not asked. Server switch:
 * {@link Config#badOmenNeedsRight()}.
 *
 * <p>Two ways in, both covered: our own look at the omen ({@link RaidEvents#onPlayerTick}, a player in the border), and
 * Minecraft's own raid ({@code RaidsOmenRightsMixin}), which a Raid Omen taken just outside the border can start: it
 * centres on the occupied village beds and workstations within 64 blocks. On a village of ours it never comes (12-30).
 */
public final class OmenRights {
    private OmenRights() {}

    /** How far Minecraft's own raid looks around the omen for the village it falls on (Raids.createOrExtendRaid). */
    private static final int VANILLA_REACH = 64;
    /** Ticks between two refusal lines for one player (the omen is looked at every 5 seconds). */
    private static final int TELL_EVERY = 1200;
    /** How long a refused omen comes back for, as when the village refuses it for any other reason. */
    private static final int GIVE_BACK_TICKS = 120000;

    private static final Map<UUID, Integer> lastTold = new HashMap<>();

    /** May this player start (or add to) a Bad Omen raid on this village? */
    public static boolean mayBring(ServerPlayer player, VillageManager village) {
        return !Config.badOmenNeedsRight() || ClaimLock.mayIn(player, village, ClaimLock.Act.RAID_OMEN);
    }

    /**
     * For Minecraft's own raid about to start (or grow) at this spot: an owned village close enough for the raid to
     * fall on it that does not let this player bring one; null when none.
     */
    @Nullable
    public static VillageManager refusingNear(ServerPlayer player, ServerLevel level, BlockPos pos) {
        return Config.badOmenNeedsRight() ? near(level, pos, village -> village.claim().hasOwner() && !mayBring(player, village)) : null;
    }

    /** Minecraft's own raid would fall on this village of ours; null: on none. */
    @Nullable
    public static VillageManager near(ServerLevel level, BlockPos pos) {
        return near(level, pos, village -> village.raids().canTakeOmen(level));
    }

    /**
     * The village of ours Minecraft's own raid would have its middle in, too small for the Toller or with raids switched off: no raid there either
     * (its raiders walk as Minecraft has them, and stood before walls). Null: none, or Minecraft would not raid at all.
     */
    @Nullable
    public static VillageManager under(ServerLevel level, BlockPos pos) {
        if (level.getServer() == null || level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL || !level.dimensionType().hasRaids()
                || level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DISABLE_RAIDS)) return null;
        // As Raids.createOrExtendRaid works out the middle.
        java.util.List<net.minecraft.world.entity.ai.village.poi.PoiRecord> taken = level.getPoiManager().getInRange(
                kind -> kind.is(net.minecraft.tags.PoiTypeTags.VILLAGE), pos, VANILLA_REACH,
                net.minecraft.world.entity.ai.village.poi.PoiManager.Occupancy.IS_OCCUPIED).toList();
        double x = 0, y = 0, z = 0;
        for (net.minecraft.world.entity.ai.village.poi.PoiRecord one : taken) {
            x += one.getPos().getX();
            y += one.getPos().getY();
            z += one.getPos().getZ();
        }
        BlockPos middle = taken.isEmpty() ? pos : BlockPos.containing(x / taken.size(), y / taken.size(), z / taken.size());
        VillageManager village = VillageManagerRegistry.get(level.getServer()).findVillageAt(level, middle);
        return village == null || VillageManagerRegistry.get(level.getServer()).isVillageInactive(village.getVillageId()) ? null : village;
    }

    @Nullable
    private static VillageManager near(ServerLevel level, BlockPos pos, java.util.function.Predicate<VillageManager> which) {
        if (level.getServer() == null) return null;
        double x = pos.getX() + 0.5;
        double z = pos.getZ() + 0.5;
        for (VillageManager village : VillageManagerRegistry.get(level.getServer()).all()) {
            if (village.getLevel() != level || VillageManagerRegistry.get(level.getServer()).isVillageInactive(village.getVillageId())) continue;
            AABB border = village.borderBounds();
            boolean near;
            if (border != null) {
                AABB reach = border.inflate(VANILLA_REACH, 0, VANILLA_REACH);
                near = x >= reach.minX && x <= reach.maxX && z >= reach.minZ && z <= reach.maxZ;
            } else {
                near = village.contains(pos) || village.getBellPos().closerThan(pos, VANILLA_REACH * 2);
            }
            if (near && which.test(village)) return village;
        }
        return null;
    }

    /** Says why the omen did nothing, at most once a minute per player. */
    public static void tellRefused(ServerPlayer player, VillageManager village) {
        int now = player.server.getTickCount();
        Integer last = lastTold.get(player.getUUID());
        if (last != null && now >= last && now - last < TELL_EVERY) return;
        lastTold.put(player.getUUID(), now);
        RaidMessages.tell(player, RaidMessages.MARK_WARNING, ChatFormatting.YELLOW,
                Tr.c("chat.dynamicvillages.raid.omen_refused.rights",
                        "Your Bad Omen has no effect on %s: only people %s lets bring raids there can start one.",
                        VillageNames.get(village, VillageNames.Form.IN_SENTENCE), village.claim().ownerName()));
    }

    /**
     * Minecraft had already turned the omen into a Raid Omen: the player gets their Bad Omen back. Given on the next
     * tick, as this can be asked while the player's effects are being ticked.
     */
    public static void giveBack(ServerPlayer player, int omenLevel) {
        player.server.tell(new TickTask(player.server.getTickCount() + 1, () -> {
            if (player.isRemoved()) return;
            player.removeEffect(MobEffects.RAID_OMEN);
            player.clearRaidOmenPosition();
            if (!player.hasEffect(MobEffects.BAD_OMEN)) {
                player.addEffect(new MobEffectInstance(MobEffects.BAD_OMEN, GIVE_BACK_TICKS,
                        RaidOmenMath.clampLevel(omenLevel) - 1));
            }
        }));
    }

    /** Instead of Minecraft's own raid: the omen goes to the village, whose raid is the Toller. On the next tick, as in {@link #giveBack}. */
    public static void calls(ServerPlayer player, VillageManager village, int omenLevel) {
        player.server.tell(new TickTask(player.server.getTickCount() + 1, () -> {
            if (player.isRemoved() || village.getLevel() != player.level()) return;
            if (!village.raids().onBadOmen(player.serverLevel(), player, omenLevel)) giveBack(player, omenLevel);
        }));
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        lastTold.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        lastTold.clear();
    }
}
