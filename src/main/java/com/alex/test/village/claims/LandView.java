package com.alex.test.village.claims;

import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * What the Mayor's Land tab shows (village claims round 3, look only): the owner, the village's square and the
 * villages around it. Sent once with the Mayor's opening data; the map's ground is read on the client.
 * Round 4 adds the people the owner listed, round 9 the village's rights grid (the Rights page, and what the
 * window greys), round 10 its land guards (the Protection page). {@code mapped}: the village has a Cartographer's map.
 */
/**
 * {@code square} is the land the claim locks; {@code border} the whole village (the same, unless an owned village's
 * border was made bigger than its lock: the ring between is worked, not locked, VillageManager.lockedLandChunks).
 */
public record LandView(boolean claimsOn, @Nullable UUID ownerId, String ownerName,
                       Square square, Square border, BlockPos townHall, List<Neighbour> neighbours,
                       List<Person> people,
                       ClaimRights rights, int guardsOff, List<String> realmTowns, boolean mapped) {

    /** At most this many other realm towns are named (Config.maxRealmTowns allows up to 16). */
    private static final int MAX_REALM_TOWNS = 16;

    /** Chunks shown around the village's own square on the map. */
    public static final int VIEW_MARGIN = 3;
    /** At most this many neighbours are sent (villages never overlap, so a handful at most fit the view). */
    private static final int MAX_NEIGHBOURS = 16;

    /** A square of chunks, both ends included. */
    public record Square(int minX, int minZ, int maxX, int maxZ) {
        public int widthChunks() {
            return maxX - minX + 1;
        }

        public int depthChunks() {
            return maxZ - minZ + 1;
        }

        public boolean contains(int chunkX, int chunkZ) {
            return chunkX >= minX && chunkX <= maxX && chunkZ >= minZ && chunkZ <= maxZ;
        }

        public boolean overlaps(Square other) {
            return other.maxX >= minX && other.minX <= maxX && other.maxZ >= minZ && other.minZ <= maxZ;
        }

        /** Grown on its shorter sides until it is as deep as it is wide. */
        public Square squared() {
            int wide = Math.max(0, depthChunks() - widthChunks());
            int deep = Math.max(0, widthChunks() - depthChunks());
            return new Square(minX - wide / 2, minZ - deep / 2, maxX + wide - wide / 2, maxZ + deep - deep / 2);
        }

        public Square grow(int chunks) {
            return new Square(minX - chunks, minZ - chunks, maxX + chunks, maxZ + chunks);
        }

        @Nullable
        static Square of(@Nullable int[] chunks) {
            return chunks == null ? null : new Square(chunks[0], chunks[1], chunks[2], chunks[3]);
        }

        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(minX);
            buf.writeVarInt(minZ);
            buf.writeVarInt(maxX);
            buf.writeVarInt(maxZ);
        }

        static Square read(FriendlyByteBuf buf) {
            return new Square(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
        }
    }

    /**
     * Another village whose square shows on the map: its name as a title ("" when it has none of its own),
     * its owner's name ("" for none) and whether it is paused.
     */
    public record Neighbour(Square square, Square border, String villageName, String ownerName, boolean paused) {}

    /** Whether this land has a ring that is worked, not locked. */
    public boolean hasWorkedRing() {
        return !border.equals(square);
    }

    /** A player the owner listed (round 4), never the owner. */
    public record Person(UUID id, String name, ClaimRank rank) {}

    /** The player's rank here: Owner, their listed rank, or Visitor. */
    public ClaimRank rankOf(UUID playerId) {
        if (playerId.equals(ownerId)) return ClaimRank.OWNER;
        for (Person person : people) {
            if (person.id().equals(playerId)) return person.rank();
        }
        return ClaimRank.VISITOR;
    }

    /**
     * The rank the Mayor's window goes by: as {@link #rankOf} while claims are on and someone owns the village,
     * else Owner (claims off, or nobody's village: every tab as before claims).
     */
    public ClaimRank windowRank(UUID playerId) {
        return claimsOn && ownerId != null ? rankOf(playerId) : ClaimRank.OWNER;
    }

    /** The land shown on the map, always square: the whole border and at least {@link #VIEW_MARGIN} chunks round it. */
    public Square view() {
        return border.grow(VIEW_MARGIN).squared();
    }

    /** What a village locks, and its whole border; the same for one nobody owns (nothing is locked there). */
    @Nullable
    private static Square[] squares(VillageManager village) {
        int[] land = village.landChunks();
        Square border = Square.of(land);
        if (border == null) return null;
        Square locked = village.claim().hasOwner() ? Square.of(village.lockedLandChunks(land)) : border;
        return new Square[] {locked != null ? locked : border, border};
    }

    /** The Land tab's facts for this village; null for one with no Town Hall (or not in the registry's level). */
    @Nullable
    public static LandView of(ServerLevel level, @Nullable VillageManager village) {
        if (village == null || level.getServer() == null) return null;
        Square[] own = squares(village);
        BlockPos townHall = village.getBellPos();
        if (own == null || townHall == null) return null;
        VillageManagerRegistry registry = VillageManagerRegistry.get(level.getServer());
        Square view = own[1].grow(VIEW_MARGIN).squared();
        List<Neighbour> neighbours = new ArrayList<>();
        for (VillageManager other : registry.all()) {
            if (other == village || other.getLevel() == null
                    || !other.getLevel().dimension().equals(level.dimension())) continue;
            Square[] theirs = squares(other);
            if (theirs == null || !theirs[1].overlaps(view)) continue;
            String name = com.alex.test.village.names.VillageNames.hasCustomName(other)
                    ? com.alex.test.village.names.VillageNames.plain(other, com.alex.test.village.names.VillageNames.Form.TITLE)
                    : "";
            neighbours.add(new Neighbour(theirs[0], theirs[1], name, other.claim().ownerName(),
                    registry.isVillageInactive(other.getVillageId())));
            if (neighbours.size() >= MAX_NEIGHBOURS) break;
        }
        VillageClaim claim = village.claim();
        List<Person> people = new ArrayList<>();
        claim.members().forEach((id, member) -> people.add(new Person(id, member.name(), member.rank())));
        // The realm's other towns that Hand over and Give up move: the same ones the server moves and confirms.
        List<String> realmTowns = new ArrayList<>();
        for (VillageManager town : VillageClaims.movingTowns(level.getServer(), village)) {
            if (town == village) continue;
            realmTowns.add(com.alex.test.village.names.VillageNames.plain(town,
                    com.alex.test.village.names.VillageNames.Form.TITLE));
            if (realmTowns.size() >= MAX_REALM_TOWNS) break;
        }
        return new LandView(registry.claimsEnabled(), claim.ownerId(), claim.ownerName(), own[0], own[1],
                townHall.immutable(), List.copyOf(neighbours), List.copyOf(people), claim.rights(),
                claim.guardsOff(), List.copyOf(realmTowns), com.alex.test.village.cartography.VillageMaps.find(village) != null);
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeBoolean(claimsOn);
        buf.writeBoolean(ownerId != null);
        if (ownerId != null) buf.writeUUID(ownerId);
        buf.writeUtf(ownerName);
        square.write(buf);
        border.write(buf);
        buf.writeBlockPos(townHall);
        buf.writeVarInt(neighbours.size());
        for (Neighbour neighbour : neighbours) {
            neighbour.square().write(buf);
            neighbour.border().write(buf);
            buf.writeUtf(neighbour.villageName());
            buf.writeUtf(neighbour.ownerName());
            buf.writeBoolean(neighbour.paused());
        }
        buf.writeVarInt(people.size());
        for (Person person : people) {
            buf.writeUUID(person.id());
            buf.writeUtf(person.name());
            buf.writeVarInt(person.rank().ordinal());
        }
        rights.write(buf);
        buf.writeVarInt(guardsOff);
        buf.writeVarInt(realmTowns.size());
        for (String town : realmTowns) buf.writeUtf(town);
        buf.writeBoolean(mapped);
    }

    public static LandView read(FriendlyByteBuf buf) {
        boolean claimsOn = buf.readBoolean();
        UUID ownerId = buf.readBoolean() ? buf.readUUID() : null;
        String ownerName = buf.readUtf();
        Square square = Square.read(buf);
        Square border = Square.read(buf);
        BlockPos townHall = buf.readBlockPos();
        int count = buf.readVarInt();
        List<Neighbour> neighbours = new ArrayList<>(Math.min(count, MAX_NEIGHBOURS));
        for (int i = 0; i < count; i++) {
            neighbours.add(new Neighbour(Square.read(buf), Square.read(buf), buf.readUtf(), buf.readUtf(), buf.readBoolean()));
        }
        int peopleCount = buf.readVarInt();
        List<Person> people = new ArrayList<>(Math.min(peopleCount, VillageClaim.MAX_MEMBERS));
        for (int i = 0; i < peopleCount; i++) {
            people.add(new Person(buf.readUUID(), buf.readUtf(), ClaimRank.byIndex(buf.readVarInt())));
        }
        ClaimRights rights = ClaimRights.read(buf);
        int guardsOff = buf.readVarInt();
        int townCount = buf.readVarInt();
        List<String> realmTowns = new ArrayList<>(Math.min(townCount, MAX_REALM_TOWNS));
        for (int i = 0; i < townCount; i++) realmTowns.add(buf.readUtf());
        return new LandView(claimsOn, ownerId, ownerName, square, border, townHall, List.copyOf(neighbours),
                List.copyOf(people), rights, guardsOff, List.copyOf(realmTowns), buf.readBoolean());
    }

    /** Whether this land guard is on (round 10). */
    public boolean guards(LandGuard.Kind kind) {
        return (guardsOff & 1 << kind.ordinal()) == 0;
    }

    /** Whether this player only looks at the village: claims on, owned, and they are a Visitor or Hostile here. */
    public boolean isVisitor(UUID playerId) {
        ClaimRank rank = windowRank(playerId);
        return rank == ClaimRank.VISITOR || rank == ClaimRank.HOSTILE;
    }
}
