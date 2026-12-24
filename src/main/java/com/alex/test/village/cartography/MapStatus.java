package com.alex.test.village.cartography;

import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.claims.ClaimLock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import com.alex.test.util.Legacy;

/**
 * The map window's facts besides what is drawn: the land in chunks, who draws the map, how far it is, and what the
 * player looking at it may do.
 *
 * @param mapmaker the best living Cartographer's name, "" with none
 * @param level    his level, 0 with none
 * @param newest   the latest day anything on the map was looked at, {@link VillageMap#NEVER} on a blank map
 * @param noted    chunks in the notes, not drawn yet
 * @param draws    may change what is drawn (Owner and Officers)
 * @param friend   may see villagers, buildings' names and the defences
 * @param owner    may order a bigger border
 */
public record MapStatus(int minX, int minZ, int maxX, int maxZ, BlockPos townHall, String mapmaker, int level,
                        long today, long newest, int drawn, int noted, long firstFull,
                        boolean draws, boolean friend, boolean owner) {

    public int[] land() { return new int[] {minX, minZ, maxX, maxZ}; }
    public int chunks() { return (maxX - minX + 1) * (maxZ - minZ + 1); }
    public boolean sameLand(MapStatus other) {
        return minX == other.minX && minZ == other.minZ && maxX == other.maxX && maxZ == other.maxZ;
    }

    public static MapStatus of(ServerPlayer player, VillageManager village) {
        int[] land = village.landChunks();
        BlockPos hall = village.getBellPos();
        if (hall == null) hall = BlockPos.ZERO;
        if (land == null) land = new int[] {hall.getX() >> 4, hall.getZ() >> 4, hall.getX() >> 4, hall.getZ() >> 4};
        VillageMap map = VillageMaps.find(village);
        VillageMap.Mapmaker best = map == null ? null : map.best();
        long newest = VillageMap.NEVER;
        if (map != null) for (VillageMap.Placed placed : map.drawnSince(0, land)) newest = Math.max(newest, placed.sheet().day());
        return new MapStatus(land[0], land[1], land[2], land[3], hall.immutable(),
                best == null ? "" : best.name(), best == null ? 0 : best.level(),
                VillageMaps.today(player.level()), newest,
                map == null ? 0 : map.drawnOf(land), map == null ? 0 : map.sheetsNoted(),
                map == null ? VillageMap.NEVER : map.firstFullDay(),
                mayDraw(player, village), isFriend(player, village), isOwner(player, village));
    }

    /** Owner and Officers, or anyone in a village nobody owns. */
    public static boolean mayDraw(ServerPlayer player, VillageManager village) {
        return ClaimLock.mayIn(player, village, ClaimLock.Act.MANAGE);
    }

    /** Anyone the owner lets use the village's things. */
    public static boolean isFriend(ServerPlayer player, VillageManager village) {
        return ClaimLock.mayIn(player, village, ClaimLock.Act.USE);
    }

    /** The owner; anyone in a village nobody owns or with claims off; an operator. */
    public static boolean isOwner(ServerPlayer player, VillageManager village) {
        return !village.claim().hasOwner() || !VillageManagerRegistry.get(player.level().getServer()).claimsEnabled()
                || village.claim().isOwner(player.getUUID()) || Legacy.hasPermission(player, 2);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeInt(minX);
        buf.writeInt(minZ);
        buf.writeInt(maxX);
        buf.writeInt(maxZ);
        buf.writeBlockPos(townHall);
        buf.writeUtf(mapmaker);
        buf.writeVarInt(level);
        buf.writeLong(today);
        buf.writeLong(newest);
        buf.writeVarInt(drawn);
        buf.writeVarInt(noted);
        buf.writeLong(firstFull);
        buf.writeByte((draws ? 1 : 0) | (friend ? 2 : 0) | (owner ? 4 : 0));
    }

    public static MapStatus read(FriendlyByteBuf buf) {
        int minX = buf.readInt(), minZ = buf.readInt(), maxX = buf.readInt(), maxZ = buf.readInt();
        BlockPos hall = buf.readBlockPos();
        String mapmaker = buf.readUtf();
        int level = buf.readVarInt();
        long today = buf.readLong(), newest = buf.readLong();
        int drawn = buf.readVarInt(), noted = buf.readVarInt();
        long firstFull = buf.readLong();
        int rights = buf.readByte();
        return new MapStatus(minX, minZ, maxX, maxZ, hall, mapmaker, level, today, newest, drawn, noted, firstFull,
                (rights & 1) != 0, (rights & 2) != 0, (rights & 4) != 0);
    }
}
