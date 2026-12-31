package com.alex.test.network;

import com.alex.test.Tr;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.Component;
import com.alex.test.DynamicVillages;
import com.alex.test.village.tokens.ItemFrameTokenRegistry.TokenType;
import com.alex.test.village.villagers.builder.blueprint.BlueprintLimits;
import com.alex.test.village.villagers.builder.project.BlueprintDownloads;
import com.alex.test.village.villagers.builder.project.BlueprintUploads;
import com.alex.test.village.villagers.builder.project.BuildOrders;
import com.alex.test.village.villagers.builder.project.BuildStatus;
import com.alex.test.village.villagers.builder.project.OrderToken;
import com.alex.test.village.villagers.builder.project.PutOff;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Ordering a build (round 4 of the blueprint plan, lean): the client sends the blueprint in
 * pieces ({@link UploadBegin}, {@link UploadChunk}), then {@link Order} with the spot; the
 * server answers {@link OrderResult}. {@link ProjectsSync} fills the desk's Projects tab,
 * {@link ProjectCancel} removes one, {@link Sites} gives every player the outlines, and near a site
 * {@link GhostRequest} brings what it takes to draw the building see-through.
 */
public final class BuildOrderPayloads {
    private BuildOrderPayloads() {}

    /** Most rows one message carries (8 per village, many villages). */
    private static final int MAX_ROWS = 256;
    /** Most kinds of block in one order's Blocks list. To a player a message may be far longer than from one. */
    private static final int MAX_BLOCK_ROWS = 4096;

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, path);
    }

    public record UploadBegin(int uploadId, int size) implements CustomPacketPayload {
        public static final Type<UploadBegin> TYPE = new Type<>(id("build_upload_begin"));
        public static final StreamCodec<FriendlyByteBuf, UploadBegin> CODEC = new StreamCodec<>() {
            @Override public UploadBegin decode(FriendlyByteBuf buffer) {
                return new UploadBegin(buffer.readVarInt(), buffer.readVarInt());
            }
            @Override public void encode(FriendlyByteBuf buffer, UploadBegin payload) {
                buffer.writeVarInt(payload.uploadId());
                buffer.writeVarInt(payload.size());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record UploadChunk(int uploadId, byte[] data) implements CustomPacketPayload {
        public static final Type<UploadChunk> TYPE = new Type<>(id("build_upload_chunk"));
        public static final StreamCodec<FriendlyByteBuf, UploadChunk> CODEC = new StreamCodec<>() {
            @Override public UploadChunk decode(FriendlyByteBuf buffer) {
                return new UploadChunk(buffer.readVarInt(), buffer.readByteArray(BlueprintUploads.CHUNK_BYTES));
            }
            @Override public void encode(FriendlyByteBuf buffer, UploadChunk payload) {
                buffer.writeVarInt(payload.uploadId());
                buffer.writeByteArray(payload.data());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * Build the uploaded blueprint, turned and mirrored like this, with its lowest corner at {@code origin}.
     * {@code usesPlan}: the plan in the player's hand is used up by it; not from the desk, nor with "Place another".
     */
    public record Order(int uploadId, int villagerId, String name, BlockPos origin, Rotation rotation, Mirror mirror,
                        boolean give, boolean usesPlan)
            implements CustomPacketPayload {
        public static final Type<Order> TYPE = new Type<>(id("build_order"));
        public static final StreamCodec<FriendlyByteBuf, Order> CODEC = new StreamCodec<>() {
            @Override public Order decode(FriendlyByteBuf buffer) {
                return new Order(buffer.readVarInt(), buffer.readVarInt(), buffer.readUtf(64), buffer.readBlockPos(),
                        buffer.readEnum(Rotation.class), buffer.readEnum(Mirror.class), buffer.readBoolean(), buffer.readBoolean());
            }
            @Override public void encode(FriendlyByteBuf buffer, Order payload) {
                buffer.writeVarInt(payload.uploadId());
                buffer.writeVarInt(payload.villagerId());
                String name = payload.name();
                buffer.writeUtf(name.length() > 64 ? name.substring(0, 64) : name, 64);
                buffer.writeBlockPos(payload.origin());
                buffer.writeEnum(payload.rotation());
                buffer.writeEnum(payload.mirror());
                buffer.writeBoolean(payload.give());
                buffer.writeBoolean(payload.usesPlan());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** The answer to a desk button (Give, take back, a plan there is no room for): shown on the open desk, else over the hotbar. */
    public record Notice(boolean ok, Component message) implements CustomPacketPayload {
        public static final Type<Notice> TYPE = new Type<>(id("build_notice"));
        public static final StreamCodec<FriendlyByteBuf, Notice> CODEC = new StreamCodec<>() {
            @Override public Notice decode(FriendlyByteBuf buffer) {
                return new Notice(buffer.readBoolean(), readText(buffer));
            }
            @Override public void encode(FriendlyByteBuf buffer, Notice payload) {
                buffer.writeBoolean(payload.ok());
                writeText(buffer, payload.message());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * How an order went. {@code uploadId} is the number the client gave it, so a late answer is never taken for the
     * next order's; {@code order}: the order as the desk lists it, null when it was refused.
     */
    public record OrderResult(int uploadId, boolean ok, Component message, @Nullable UUID order) implements CustomPacketPayload {
        public static final Type<OrderResult> TYPE = new Type<>(id("build_order_result"));
        public static final StreamCodec<FriendlyByteBuf, OrderResult> CODEC = new StreamCodec<>() {
            @Override public OrderResult decode(FriendlyByteBuf buffer) {
                return new OrderResult(buffer.readVarInt(), buffer.readBoolean(), readText(buffer),
                        buffer.readBoolean() ? buffer.readUUID() : null);
            }
            @Override public void encode(FriendlyByteBuf buffer, OrderResult payload) {
                buffer.writeVarInt(payload.uploadId());
                buffer.writeBoolean(payload.ok());
                writeText(buffer, payload.message());
                buffer.writeBoolean(payload.order() != null);
                if (payload.order() != null) buffer.writeUUID(payload.order());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    /** Words for a player go as a key with its values: each player's own game makes the sentence. */
    static Component readText(FriendlyByteBuf buffer) {
        return ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC.decode(buffer);
    }

    static void writeText(FriendlyByteBuf buffer, Component text) {
        ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC.encode(buffer, text);
    }

    /**
     * What an order will be for the village and the token in its slot. {@code kind}: the building, null when nobody knows,
     * {@code sure}: its file says so; {@code slot}: it takes a token now; {@code in}: the one that lies there, {@code yours}:
     * the viewer gave it; {@code hint}: what a finished one still lacks, {@code hungAt}: where its token hangs.
     */
    public record TokenRow(@Nullable TokenType kind, boolean sure, boolean slot, @Nullable TokenType in, boolean yours,
                           OrderToken.Hint hint, @Nullable BlockPos hungAt) {
        public static final TokenRow NONE = new TokenRow(null, false, false, null, false, OrderToken.Hint.NONE, null);

        static TokenRow read(FriendlyByteBuf buffer) {
            return new TokenRow(readKind(buffer), buffer.readBoolean(), buffer.readBoolean(), readKind(buffer), buffer.readBoolean(),
                    buffer.readEnum(OrderToken.Hint.class), buffer.readBoolean() ? buffer.readBlockPos() : null);
        }

        void write(FriendlyByteBuf buffer) {
            writeKind(buffer, kind);
            buffer.writeBoolean(sure);
            buffer.writeBoolean(slot);
            writeKind(buffer, in);
            buffer.writeBoolean(yours);
            buffer.writeEnum(hint);
            buffer.writeBoolean(hungAt != null);
            if (hungAt != null) buffer.writeBlockPos(hungAt);
        }

        @Nullable
        private static TokenType readKind(FriendlyByteBuf buffer) {
            return buffer.readBoolean() ? buffer.readEnum(TokenType.class) : null;
        }

        private static void writeKind(FriendlyByteBuf buffer, @Nullable TokenType kind) {
            buffer.writeBoolean(kind != null);
            if (kind != null) buffer.writeEnum(kind);
        }

        /** What is left to do for a finished one, in words; "" for nothing. */
        public String words() {
            Component words = kind == null ? null : OrderToken.words(hint, kind, sure, hungAt);
            return words == null ? "" : words.getString();
        }
    }

    /**
     * Whether an order can be taken down again: nothing of it is the Builder's, he can, nobody noted which blocks are his
     * (an order from before 12-28), or it is being taken down.
     */
    public enum Down { NOTHING, CAN, NOT_KNOWN, IS }

    /**
     * One order as the desk's Projects tab lists it: the open ones first, then the finished; {@code missed}: blocks a
     * finished one left out, or left standing; {@code file}: its building's stored file, for {@link #FILE}.
     */
    public record ProjectRow(UUID id, String name, BlockPos origin, int sizeX, int sizeY, int sizeZ, int blocks,
                             BuildStatus status, String orderedBy, int progress, boolean paused, boolean finished, int missed,
                             TokenRow token, Down down, String file) {
        static ProjectRow read(FriendlyByteBuf buffer) {
            return new ProjectRow(buffer.readUUID(), buffer.readUtf(64), buffer.readBlockPos(), buffer.readVarInt(),
                    buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                    readStatus(buffer), orderer(buffer.readUtf(64)), buffer.readVarInt(), buffer.readBoolean(),
                    buffer.readBoolean(), buffer.readVarInt(), TokenRow.read(buffer), buffer.readEnum(Down.class),
                    buffer.readUtf(MAX_HASH));
        }

        private static String orderer(String name) {
            return name.equals(BuildOrders.SOMEONE) ? BuildOrders.someone().getString() : name;
        }

        void write(FriendlyByteBuf buffer) {
            buffer.writeUUID(id);
            buffer.writeUtf(cut(name, 64), 64);
            buffer.writeBlockPos(origin);
            buffer.writeVarInt(sizeX);
            buffer.writeVarInt(sizeY);
            buffer.writeVarInt(sizeZ);
            buffer.writeVarInt(blocks);
            buffer.writeNbt(status.save());
            buffer.writeUtf(cut(orderedBy, 64), 64);
            buffer.writeVarInt(Math.max(0, Math.min(100, progress)));
            buffer.writeBoolean(paused);
            buffer.writeBoolean(finished);
            buffer.writeVarInt(missed);
            token.write(buffer);
            buffer.writeEnum(down);
            buffer.writeUtf(file, MAX_HASH);
        }
    }

    /** An order's status goes as a code with its values: each player's own game makes the words. */
    public static BuildStatus readStatus(FriendlyByteBuf buffer) {
        CompoundTag tag = buffer.readNbt();
        return tag == null ? BuildStatus.WAITING : BuildStatus.load(tag);
    }

    /** One item the viewing player gave this village's Builder, and how many are left. */
    public record GivenRow(ResourceLocation item, int count) {}

    /** Most given items one message carries. */
    private static final int MAX_GIVEN = 64;

    /**
     * To the client: the Projects tab of the open desk ({@code containerId}): the orders, what
     * the viewing player gave the Builder, and who keeps its Free Building on ("" when off).
     */
    public record ProjectsSync(int containerId, List<ProjectRow> rows, List<GivenRow> given, String freeBy)
            implements CustomPacketPayload {
        public static final Type<ProjectsSync> TYPE = new Type<>(id("build_projects_sync"));
        public static final StreamCodec<FriendlyByteBuf, ProjectsSync> CODEC = new StreamCodec<>() {
            @Override public ProjectsSync decode(FriendlyByteBuf buffer) {
                int containerId = buffer.readVarInt();
                int count = Math.min(buffer.readVarInt(), MAX_ROWS);
                List<ProjectRow> rows = new ArrayList<>(count);
                for (int i = 0; i < count; i++) rows.add(ProjectRow.read(buffer));
                int givenCount = Math.min(buffer.readVarInt(), MAX_GIVEN);
                List<GivenRow> given = new ArrayList<>(givenCount);
                for (int i = 0; i < givenCount; i++) given.add(new GivenRow(buffer.readResourceLocation(), buffer.readVarInt()));
                return new ProjectsSync(containerId, rows, given, buffer.readUtf(64));
            }
            @Override public void encode(FriendlyByteBuf buffer, ProjectsSync payload) {
                buffer.writeVarInt(payload.containerId());
                int count = Math.min(payload.rows().size(), MAX_ROWS);
                buffer.writeVarInt(count);
                for (int i = 0; i < count; i++) payload.rows().get(i).write(buffer);
                int givenCount = Math.min(payload.given().size(), MAX_GIVEN);
                buffer.writeVarInt(givenCount);
                for (int i = 0; i < givenCount; i++) {
                    buffer.writeResourceLocation(payload.given().get(i).item());
                    buffer.writeVarInt(payload.given().get(i).count());
                }
                buffer.writeUtf(cut(payload.freeBy(), 64), 64);
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** From the Projects tab: the player's own given blocks of one item back into their inventory. */
    public record GivenTakeBack(int villagerId, ResourceLocation item) implements CustomPacketPayload {
        public static final Type<GivenTakeBack> TYPE = new Type<>(id("build_given_take_back"));
        public static final StreamCodec<FriendlyByteBuf, GivenTakeBack> CODEC = new StreamCodec<>() {
            @Override public GivenTakeBack decode(FriendlyByteBuf buffer) {
                return new GivenTakeBack(buffer.readVarInt(), buffer.readResourceLocation());
            }
            @Override public void encode(FriendlyByteBuf buffer, GivenTakeBack payload) {
                buffer.writeVarInt(payload.villagerId());
                buffer.writeResourceLocation(payload.item());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * From the Projects tab's give bar: up to {@code amount} of one block for one order, out of the
     * player's inventory. Only a wish: the server caps it like Give.
     */
    public record GiveItem(int villagerId, UUID projectId, ResourceLocation item, int amount)
            implements CustomPacketPayload {
        public static final Type<GiveItem> TYPE = new Type<>(id("build_give_item"));
        public static final StreamCodec<FriendlyByteBuf, GiveItem> CODEC = new StreamCodec<>() {
            @Override public GiveItem decode(FriendlyByteBuf buffer) {
                return new GiveItem(buffer.readVarInt(), buffer.readUUID(), buffer.readResourceLocation(),
                        buffer.readVarInt());
            }
            @Override public void encode(FriendlyByteBuf buffer, GiveItem payload) {
                buffer.writeVarInt(payload.villagerId());
                buffer.writeUUID(payload.projectId());
                buffer.writeResourceLocation(payload.item());
                buffer.writeVarInt(payload.amount());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ProjectCancel(int villagerId, UUID projectId) implements CustomPacketPayload {
        public static final Type<ProjectCancel> TYPE = new Type<>(id("build_project_cancel"));
        public static final StreamCodec<FriendlyByteBuf, ProjectCancel> CODEC = new StreamCodec<>() {
            @Override public ProjectCancel decode(FriendlyByteBuf buffer) {
                return new ProjectCancel(buffer.readVarInt(), buffer.readUUID());
            }
            @Override public void encode(FriendlyByteBuf buffer, ProjectCancel payload) {
                buffer.writeVarInt(payload.villagerId());
                buffer.writeUUID(payload.projectId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** {@link #FILE}: the building's file, please ({@link GhostFile}); {@link #LIST}: a book with the blocks it is short of. */
    public static final int PAUSE = 0, UP = 1, DOWN = 2, GIVE = 3, RETRY = 4, TOKEN_IN = 5, TOKEN_OUT = 6, TAKE_DOWN = 7,
            WITHOUT = 8, RESUME = 9, FIRST = 10, FILE = 11, LIST = 12;

    /** Most kinds of block one {@link MaterialsRequest} asks for; a building with more asks several times. */
    public static final int MAX_KINDS = MAX_ROWS;

    /**
     * How many of these items the village storage has for the Builder and how many it could make; {@code needed}: how many
     * of each. {@code foundation}: so many more blocks go under the building, of cobblestone or dirt as the server sees
     * fit; both are among the items then.
     */
    public record MaterialsRequest(int requestId, int villagerId, List<ResourceLocation> items, int[] needed, int foundation)
            implements CustomPacketPayload {
        public static final Type<MaterialsRequest> TYPE = new Type<>(id("build_materials_request"));
        public static final StreamCodec<FriendlyByteBuf, MaterialsRequest> CODEC = new StreamCodec<>() {
            @Override public MaterialsRequest decode(FriendlyByteBuf buffer) {
                int requestId = buffer.readVarInt(), villagerId = buffer.readVarInt();
                int count = Math.min(buffer.readVarInt(), MAX_ROWS);
                List<ResourceLocation> items = new ArrayList<>(count);
                for (int i = 0; i < count; i++) items.add(buffer.readResourceLocation());
                return new MaterialsRequest(requestId, villagerId, items, buffer.readVarIntArray(MAX_ROWS), buffer.readVarInt());
            }
            @Override public void encode(FriendlyByteBuf buffer, MaterialsRequest payload) {
                buffer.writeVarInt(payload.requestId());
                buffer.writeVarInt(payload.villagerId());
                int count = Math.min(payload.items().size(), MAX_ROWS);
                buffer.writeVarInt(count);
                for (int i = 0; i < count; i++) buffer.writeResourceLocation(payload.items().get(i));
                buffer.writeVarIntArray(payload.needed());
                buffer.writeVarInt(payload.foundation());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * The answer, one number per asked item in the same order: what storage has, and how many of the ones it lacks the
     * Builder could make. Both empty when the Builder can't be asked. {@code cobblestone}: the foundation would be of it, not of dirt.
     */
    public record MaterialsReply(int requestId, int[] counts, int[] makes, boolean cobblestone, int other) implements CustomPacketPayload {
        public static final Type<MaterialsReply> TYPE = new Type<>(id("build_materials_reply"));
        public static final StreamCodec<FriendlyByteBuf, MaterialsReply> CODEC = new StreamCodec<>() {
            @Override public MaterialsReply decode(FriendlyByteBuf buffer) {
                return new MaterialsReply(buffer.readVarInt(), buffer.readVarIntArray(MAX_ROWS), buffer.readVarIntArray(MAX_ROWS),
                        buffer.readBoolean(), buffer.readVarInt());
            }
            @Override public void encode(FriendlyByteBuf buffer, MaterialsReply payload) {
                buffer.writeVarInt(payload.requestId());
                buffer.writeVarIntArray(payload.counts());
                buffer.writeVarIntArray(payload.makes());
                buffer.writeBoolean(payload.cobblestone());
                buffer.writeVarInt(payload.other());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** From the Projects tab's Blocks list: what this order still needs. Asked again every 2 s while it shows. */
    public record OrderBlocksRequest(int villagerId, UUID projectId) implements CustomPacketPayload {
        public static final Type<OrderBlocksRequest> TYPE = new Type<>(id("build_order_blocks_request"));
        public static final StreamCodec<FriendlyByteBuf, OrderBlocksRequest> CODEC = new StreamCodec<>() {
            @Override public OrderBlocksRequest decode(FriendlyByteBuf buffer) {
                return new OrderBlocksRequest(buffer.readVarInt(), buffer.readUUID());
            }
            @Override public void encode(FriendlyByteBuf buffer, OrderBlocksRequest payload) {
                buffer.writeVarInt(payload.villagerId());
                buffer.writeUUID(payload.projectId());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * One kind of block an order still places: {@code need} from the blueprint, {@code have} in
     * the village storage plus the Builder's pack, {@code given} by players. {@code own}: when he is short of it, how many
     * lie in storage that belong to players, and {@code ownMakes} how many he could make of other things there that are
     * theirs. {@code without}: he doesn't wait for more of them. Of those that are short:
     * {@code makes} the Builder can make, {@code other} the asking player could have made of something else they carry.
     * {@code count} of {@code bring} would do for the rest (null: only the block itself does).
     */
    public record BlockNeed(ResourceLocation item, int need, int have, int given, int own, int ownMakes, boolean without, int makes,
                            int other, @Nullable ResourceLocation bring, int count) {}

    /**
     * A block a finished order left out, where and why; {@code clear}: {@code block} still stands where nothing should.
     * For an armour stand, which is no block, it is the item.
     */
    public record GapRow(ResourceLocation block, BlockPos pos, PutOff why, boolean clear) {}

    /** Most of them one message carries. */
    public static final int MAX_GAPS = 128;

    /**
     * The answer: what an open order still needs, or what a finished one left out ({@code gaps}). {@code ready} is false
     * while the order's blueprint is still being read.
     */
    public record OrderBlocksReply(UUID projectId, boolean ready, List<BlockNeed> rows, List<GapRow> gaps)
            implements CustomPacketPayload {
        public static final Type<OrderBlocksReply> TYPE = new Type<>(id("build_order_blocks_reply"));
        public static final StreamCodec<FriendlyByteBuf, OrderBlocksReply> CODEC = new StreamCodec<>() {
            @Override public OrderBlocksReply decode(FriendlyByteBuf buffer) {
                UUID projectId = buffer.readUUID();
                boolean ready = buffer.readBoolean();
                int count = Math.min(buffer.readVarInt(), MAX_BLOCK_ROWS);
                List<BlockNeed> rows = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    rows.add(new BlockNeed(buffer.readResourceLocation(), buffer.readVarInt(), buffer.readVarInt(),
                            buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean(), buffer.readVarInt(),
                            buffer.readVarInt(), buffer.readNullable(FriendlyByteBuf::readResourceLocation), buffer.readVarInt()));
                }
                int left = Math.min(buffer.readVarInt(), MAX_GAPS);
                List<GapRow> gaps = new ArrayList<>(left);
                for (int i = 0; i < left; i++) {
                    gaps.add(new GapRow(buffer.readResourceLocation(), buffer.readBlockPos(), buffer.readEnum(PutOff.class),
                            buffer.readBoolean()));
                }
                return new OrderBlocksReply(projectId, ready, rows, gaps);
            }
            @Override public void encode(FriendlyByteBuf buffer, OrderBlocksReply payload) {
                buffer.writeUUID(payload.projectId());
                buffer.writeBoolean(payload.ready());
                int count = Math.min(payload.rows().size(), MAX_BLOCK_ROWS);
                buffer.writeVarInt(count);
                for (int i = 0; i < count; i++) {
                    BlockNeed row = payload.rows().get(i);
                    buffer.writeResourceLocation(row.item());
                    buffer.writeVarInt(row.need());
                    buffer.writeVarInt(row.have());
                    buffer.writeVarInt(row.given());
                    buffer.writeVarInt(row.own());
                    buffer.writeVarInt(row.ownMakes());
                    buffer.writeBoolean(row.without());
                    buffer.writeVarInt(row.makes());
                    buffer.writeVarInt(row.other());
                    buffer.writeNullable(row.bring(), FriendlyByteBuf::writeResourceLocation);
                    buffer.writeVarInt(row.count());
                }
                int left = Math.min(payload.gaps().size(), MAX_GAPS);
                buffer.writeVarInt(left);
                for (int i = 0; i < left; i++) {
                    GapRow gap = payload.gaps().get(i);
                    buffer.writeResourceLocation(gap.block());
                    buffer.writeBlockPos(gap.pos());
                    buffer.writeEnum(gap.why());
                    buffer.writeBoolean(gap.clear());
                }
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * From the Projects tab: {@link #PAUSE}, {@link #RESUME}, {@link #UP}, {@link #DOWN}, {@link #FIRST}, {@link #GIVE}, the token slot
     * ({@link #TOKEN_IN}, {@link #TOKEN_OUT}), or {@link #RETRY} for a finished one.
     */
    public record ProjectAction(int villagerId, UUID projectId, int action) implements CustomPacketPayload {
        public static final Type<ProjectAction> TYPE = new Type<>(id("build_project_action"));
        public static final StreamCodec<FriendlyByteBuf, ProjectAction> CODEC = new StreamCodec<>() {
            @Override public ProjectAction decode(FriendlyByteBuf buffer) {
                return new ProjectAction(buffer.readVarInt(), buffer.readUUID(), buffer.readVarInt());
            }
            @Override public void encode(FriendlyByteBuf buffer, ProjectAction payload) {
                buffer.writeVarInt(payload.villagerId());
                buffer.writeUUID(payload.projectId());
                buffer.writeVarInt(payload.action());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * One ordered build's box, for the outline in the world. {@code file}: the hash of its blueprint, to ask for it once
     * ({@link GhostRequest}); {@code spots}: what a player has to see to there (a chest to empty), at most {@link #MAX_SPOTS}.
     */
    public record SiteRow(UUID id, String name, String file, BlockPos origin, int sizeX, int sizeY, int sizeZ,
                          List<BlockPos> spots) {}

    public static final int MAX_SPOTS = 32;

    /** To the client: every ordered build in its world (replaces the old list). */
    public record Sites(List<SiteRow> rows) implements CustomPacketPayload {
        public static final Type<Sites> TYPE = new Type<>(id("build_sites"));
        public static final StreamCodec<FriendlyByteBuf, Sites> CODEC = new StreamCodec<>() {
            @Override public Sites decode(FriendlyByteBuf buffer) {
                int count = Math.min(buffer.readVarInt(), MAX_ROWS);
                List<SiteRow> rows = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    UUID id = buffer.readUUID();
                    String name = buffer.readUtf(64);
                    String file = buffer.readUtf(MAX_HASH);
                    BlockPos origin = buffer.readBlockPos();
                    int sizeX = buffer.readVarInt(), sizeY = buffer.readVarInt(), sizeZ = buffer.readVarInt();
                    int marked = Math.min(buffer.readVarInt(), MAX_SPOTS);
                    List<BlockPos> spots = new ArrayList<>(marked);
                    for (int k = 0; k < marked; k++) spots.add(buffer.readBlockPos());
                    rows.add(new SiteRow(id, name, file, origin, sizeX, sizeY, sizeZ, spots));
                }
                return new Sites(rows);
            }
            @Override public void encode(FriendlyByteBuf buffer, Sites payload) {
                int count = Math.min(payload.rows().size(), MAX_ROWS);
                buffer.writeVarInt(count);
                for (int i = 0; i < count; i++) {
                    SiteRow row = payload.rows().get(i);
                    buffer.writeUUID(row.id());
                    buffer.writeUtf(cut(row.name(), 64), 64);
                    buffer.writeUtf(cut(row.file(), MAX_HASH), MAX_HASH);
                    buffer.writeBlockPos(row.origin());
                    buffer.writeVarInt(row.sizeX());
                    buffer.writeVarInt(row.sizeY());
                    buffer.writeVarInt(row.sizeZ());
                    int marked = Math.min(row.spots().size(), MAX_SPOTS);
                    buffer.writeVarInt(marked);
                    for (int k = 0; k < marked; k++) buffer.writeBlockPos(row.spots().get(k));
                }
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** A blueprint file's name: a SHA-1 in hex. */
    private static final int MAX_HASH = 40;
    /** Kinds of block and cells one {@link GhostMarks} tells of at most. */
    public static final int MAX_GHOST_KINDS = 256, MAX_GHOST_OFF = 1024, MAX_GHOST_ONLY = 20_000;
    /** A site is drawn see-through for a player this near its box, in blocks; the server answers a little further out. */
    public static final int GHOST_RANGE = 96, GHOST_KEEP = 112, GHOST_ANSWER = 128;

    /**
     * From a player near a site, every two seconds: what is there to mark on it now ({@link GhostMarks}, sent when its
     * stamp is another than {@code known}), and with {@code file} its blueprint too ({@link GhostFile}).
     */
    public record GhostRequest(UUID projectId, boolean file, int known) implements CustomPacketPayload {
        public static final Type<GhostRequest> TYPE = new Type<>(id("build_ghost_request"));
        public static final StreamCodec<FriendlyByteBuf, GhostRequest> CODEC = new StreamCodec<>() {
            @Override public GhostRequest decode(FriendlyByteBuf buffer) {
                return new GhostRequest(buffer.readUUID(), buffer.readBoolean(), buffer.readInt());
            }
            @Override public void encode(FriendlyByteBuf buffer, GhostRequest payload) {
                buffer.writeUUID(payload.projectId());
                buffer.writeBoolean(payload.file());
                buffer.writeInt(payload.known());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /**
     * What to mark on an ordered build's ghost. {@code shortOf}: the blocks there are none of; {@code putOff}: the cells he
     * left for later, by their number in the blueprint; {@code only}: ordered with "Try again", the cells it is about
     * (empty: all). {@code stamp} stands for all three, never 0.
     */
    public record GhostMarks(UUID projectId, int stamp, List<ResourceLocation> shortOf, int[] putOff, int[] only)
            implements CustomPacketPayload {
        public static final Type<GhostMarks> TYPE = new Type<>(id("build_ghost_marks"));
        public static final StreamCodec<FriendlyByteBuf, GhostMarks> CODEC = new StreamCodec<>() {
            @Override public GhostMarks decode(FriendlyByteBuf buffer) {
                UUID id = buffer.readUUID();
                int stamp = buffer.readInt(), kinds = Math.min(buffer.readVarInt(), MAX_GHOST_KINDS);
                List<ResourceLocation> shortOf = new ArrayList<>(kinds);
                for (int i = 0; i < kinds; i++) shortOf.add(buffer.readResourceLocation());
                return new GhostMarks(id, stamp, shortOf, buffer.readVarIntArray(MAX_GHOST_OFF),
                        buffer.readVarIntArray(MAX_GHOST_ONLY));
            }
            @Override public void encode(FriendlyByteBuf buffer, GhostMarks payload) {
                buffer.writeUUID(payload.projectId());
                buffer.writeInt(payload.stamp());
                int kinds = Math.min(payload.shortOf().size(), MAX_GHOST_KINDS);
                buffer.writeVarInt(kinds);
                for (int i = 0; i < kinds; i++) buffer.writeResourceLocation(payload.shortOf().get(i));
                buffer.writeVarIntArray(payload.putOff());
                buffer.writeVarIntArray(payload.only());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** A piece of an ordered build's blueprint file: its bytes from {@code from} on, of {@code size} in all. */
    public record GhostFile(String hash, int size, int from, byte[] data) implements CustomPacketPayload {
        public static final Type<GhostFile> TYPE = new Type<>(id("build_ghost_file"));
        public static final StreamCodec<FriendlyByteBuf, GhostFile> CODEC = new StreamCodec<>() {
            @Override public GhostFile decode(FriendlyByteBuf buffer) {
                return new GhostFile(buffer.readUtf(MAX_HASH), buffer.readVarInt(), buffer.readVarInt(),
                        buffer.readByteArray(BlueprintDownloads.CHUNK_BYTES));
            }
            @Override public void encode(FriendlyByteBuf buffer, GhostFile payload) {
                buffer.writeUtf(payload.hash(), MAX_HASH);
                buffer.writeVarInt(payload.size());
                buffer.writeVarInt(payload.from());
                buffer.writeByteArray(payload.data());
            }
        };
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    private static String cut(String text, int max) {
        return text.length() > max ? text.substring(0, max) : text;
    }

    public static void register(PayloadRegistrar registrar) {
        registrar.playToServer(UploadBegin.TYPE, UploadBegin.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            if (!BlueprintUploads.begin(player, payload.uploadId(), payload.size())) {
                PacketDistributor.sendToPlayer(player, new OrderResult(payload.uploadId(), false,
                        Tr.c("chat.dynamicvillages.builder.upload_too_big", "That blueprint is bigger than %s MB.", BlueprintLimits.MAX_FILE_BYTES / (1024 * 1024)), null));
            }
        }));
        registrar.playToServer(UploadChunk.TYPE, UploadChunk.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) BlueprintUploads.chunk(player, payload.uploadId(), payload.data());
        }));
        registrar.playToServer(Order.TYPE, Order.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) {
                BuildOrders.order(player, payload.villagerId(), payload.uploadId(), payload.name(), payload.origin(),
                        payload.rotation(), payload.mirror(), payload.give(), payload.usesPlan());
            }
        }));
        registrar.playToServer(ProjectCancel.TYPE, ProjectCancel.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) BuildOrders.cancel(player, payload.villagerId(), payload.projectId());
        }));
        registrar.playToServer(ProjectAction.TYPE, ProjectAction.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) {
                BuildOrders.act(player, payload.villagerId(), payload.projectId(), payload.action());
            }
        }));
        registrar.playToServer(GivenTakeBack.TYPE, GivenTakeBack.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(payload.item())
                    .ifPresent(item -> BuildOrders.takeBack(player, payload.villagerId(), item));
        }));
        registrar.playToServer(GiveItem.TYPE, GiveItem.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)) return;
            net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(payload.item()).ifPresent(item ->
                    BuildOrders.giveItem(player, payload.villagerId(), payload.projectId(), item, payload.amount()));
        }));
        registrar.playToServer(MaterialsRequest.TYPE, MaterialsRequest.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) BuildOrders.materials(player, payload);
        }));
        registrar.playToServer(OrderBlocksRequest.TYPE, OrderBlocksRequest.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) {
                BuildOrders.sendOrderBlocks(player, payload.villagerId(), payload.projectId());
            }
        }));
        registrar.playToServer(GhostRequest.TYPE, GhostRequest.CODEC, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) {
                BuildOrders.ghost(player, payload.projectId(), payload.file(), payload.known());
            }
        }));
        registrar.playToClient(GhostMarks.TYPE, GhostMarks.CODEC, (payload, ctx) -> ctx.enqueueWork(() ->
                com.alex.test.ui.screen.SiteGhosts.marks(payload)));
        registrar.playToClient(GhostFile.TYPE, GhostFile.CODEC, (payload, ctx) -> ctx.enqueueWork(() ->
                com.alex.test.ui.screen.SiteGhosts.file(payload)));
        registrar.playToClient(OrderBlocksReply.TYPE, OrderBlocksReply.CODEC, (payload, ctx) -> ctx.enqueueWork(() ->
                com.alex.test.ui.screen.BuildOrderClient.orderBlocks(payload)));
        registrar.playToClient(MaterialsReply.TYPE, MaterialsReply.CODEC, (payload, ctx) -> ctx.enqueueWork(() ->
                com.alex.test.ui.screen.BuildOrderClient.materialsReply(payload)));
        registrar.playToClient(OrderResult.TYPE, OrderResult.CODEC, (payload, ctx) -> ctx.enqueueWork(() ->
                com.alex.test.ui.screen.BuildOrderClient.result(payload)));
        registrar.playToClient(Notice.TYPE, Notice.CODEC, (payload, ctx) -> ctx.enqueueWork(() ->
                com.alex.test.ui.screen.BuildOrderClient.notice(payload.ok(), payload.message().getString())));
        registrar.playToClient(ProjectsSync.TYPE, ProjectsSync.CODEC, (payload, ctx) -> ctx.enqueueWork(() ->
                com.alex.test.ui.screen.BuildOrderClient.projects(payload.containerId(), payload.rows(), payload.given(),
                        payload.freeBy())));
        registrar.playToClient(Sites.TYPE, Sites.CODEC, (payload, ctx) -> ctx.enqueueWork(() ->
                com.alex.test.client.ConstructionSiteOutline.set(payload.rows())));
    }
}
