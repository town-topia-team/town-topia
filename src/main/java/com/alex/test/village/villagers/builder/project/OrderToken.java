package com.alex.test.village.villagers.builder.project;

import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Component;
import com.alex.test.Tr;
import com.alex.test.village.building.BuildingRequirements;
import com.alex.test.village.tokens.ItemFrameTokenRegistry.TokenType;
import com.alex.test.village.villagers.builder.blueprint.Blueprint;
import com.alex.test.village.villagers.builder.blueprint.BlueprintKind;
import com.alex.test.village.villagers.builder.blueprint.BlueprintRoomGuess;
import com.alex.test.village.villagers.cartographer.CartographerSwitch;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * What an order is going to be for the village, and the building token a player put in its slot: the Builder hangs
 * it beside the door when the building stands (round 14 of the 12-28 plan). One per order, saved with it.
 *
 * <p>The token is worth emeralds: it is always in exactly one place. It is in here until it hangs in its frame, or
 * until the order leaves the open ones, which puts it on {@link BuildProjects}' list of what players get back.
 */
public final class OrderToken {
    /** What the finished building still lacks to be one of the village's. */
    public enum Hint {
        /** Nothing: it counts, or nobody knows what it is. */
        NONE,
        /** Its token is to be hung. */
        HANG,
        /** The token hangs, and the village does not count the building. */
        HUNG
    }

    /** The building this will be; null when nothing tells. */
    @Nullable private TokenType kind;
    /** Its file says so (a theme pack, a copy); else it is guessed from its blocks. */
    private boolean sure;
    /** There is a door to hang the token beside. */
    private boolean door;
    /** The three above were worked out: not yet for orders from before 12-28. */
    private boolean known;
    private ItemStack stack = ItemStack.EMPTY;
    @Nullable private UUID giver;
    /** Where the Builder hung it. */
    @Nullable public BlockPos hungAt;
    /** Not saved: the Builder who is hanging it now. */
    @Nullable public UUID hanger;
    /** What the building still lacked when somebody was last near it. */
    Hint last = Hint.HANG;
    /** Not saved: until this game time the village is still looking the room over, after the token was hung. */
    long settledAt;
    /** Not saved: what the desks were last told ({@link OrderTokens#row}); -1 when they were told nothing yet. */
    int shown = -1;

    /** Works out what the order is, once. True when that was news. */
    boolean learn(Blueprint blueprint) {
        if (known) return false;
        known = true;
        TokenType type = BlueprintRoomGuess.type(blueprint);
        kind = type == TokenType.MAP_ROOM && !CartographerSwitch.ON ? null : type;
        sure = blueprint.kind().told();
        for (int cell = 0; cell < blueprint.volume() && !door; cell++) {
            int p = blueprint.paletteIndex(cell);
            door = p != Blueprint.VOID && BlueprintKind.isDoor(blueprint.palette().get(p));
        }
        return true;
    }

    @Nullable
    public TokenType kind() {
        return kind;
    }

    public boolean sure() {
        return sure;
    }

    // =========================================================================
    // The slot
    // =========================================================================

    /** The Builder can hang this order's token: it goes beside a door, and there is one. */
    public boolean hangable() {
        return kind != null && door && byDoor(kind);
    }

    /**
     * Buildings whose token hangs beside the door, and nothing else to it. The Town Hall's is not bought but moved; the
     * others have their own places (a gate, a platform, a rock) and are the player's to hang.
     */
    public static boolean byDoor(TokenType type) {
        return switch (type) {
            case TWO_BED_HOUSE, FOUR_BED_HOUSE, SIX_BED_HOUSE, STORAGE, KITCHEN, BUTCHERY, FORGE, TAVERN, LIBRARY, SCHOOL,
                    STALL, BARRACKS, MAGE_TOWER, MAP_ROOM, INFIRMARY, GOLEM_WORKSHOP -> true;
            case TOWN_HALL, GUARD_POST, MINE, RANCH, ARCHERY_RANGE, WATCHTOWER, DIG_SITE -> false;
        };
    }

    /** How well a token fits this order ({@link #fit}); 0 too when it has no slot. */
    int fits(@Nullable TokenType token) {
        return hangable() ? fit(kind, sure, token) : 0;
    }

    /**
     * How well a token fits a building that is to be a {@code kind}: 0 not at all, 3 it is the one asked for, 2 a smaller size
     * of house (one with too few beds never counts), 1 any other that hangs by a door, when the kind is only guessed.
     */
    public static int fit(TokenType kind, boolean sure, @Nullable TokenType token) {
        if (token == null || !byDoor(token)) return 0;
        if (token == kind) return 3;
        if (token.isHouse() && kind.isHouse()) return token.housingCapacity() < kind.housingCapacity() ? 2 : 0;
        return sure ? 0 : 1;
    }

    /** A token lies in the slot (or is on its way to the frame). */
    public boolean held() {
        return !stack.isEmpty();
    }

    /** A copy of what lies in the slot. */
    public ItemStack stack() {
        return stack.copy();
    }

    @Nullable
    public UUID giver() {
        return giver;
    }

    /** One token into the empty slot; it is {@code by}'s until it hangs. */
    void put(ItemStack one, UUID by) {
        stack = one.copyWithCount(1);
        giver = by;
    }

    /** Out of the slot: whoever calls this must put it somewhere. */
    public ItemStack take() {
        ItemStack out = stack;
        stack = ItemStack.EMPTY;
        giver = null;
        hanger = null;
        return out;
    }

    // =========================================================================
    // Words
    // =========================================================================

    /** "Kitchen Token". */
    public static MutableComponent name(TokenType type) {
        return Tr.c("chat.dynamicvillages.builder.token", "%s Token", BuildingRequirements.name(type));
    }

    /** What is left for the player to do, said on the finished order; null when there is nothing. */
    @Nullable
    public static Component words(Hint hint, TokenType type, boolean sure, @Nullable BlockPos at) {
        if (hint == Hint.HUNG) {
            return at == null
                    ? Tr.c("chat.dynamicvillages.builder.hangs", "Its token hangs, but the building doesn't count yet. Right click the frame to hear why.")
                    : Tr.c("chat.dynamicvillages.builder.hangs_at", "Its token hangs at %s, but the building doesn't count yet. Right click the frame to hear why.", at.getX() + ", " + at.getY() + ", " + at.getZ());
        }
        if (hint == Hint.NONE) return null;
        Component token = name(type);
        MutableComponent line = switch (type) {
            case TOWN_HALL -> Tr.c("chat.dynamicvillages.builder.hang_town_hall", "To make it the Town Hall, move the Town Hall Token into an item frame next to its door.");
            case WATCHTOWER -> Tr.c("chat.dynamicvillages.builder.hang_watchtower", "Hang a %s in an item frame on its top floor to make it count.", token);
            case RANCH -> Tr.c("chat.dynamicvillages.builder.hang_ranch", "Hang a %s in an item frame next to the gate to make it count.", token);
            case ARCHERY_RANGE -> Tr.c("chat.dynamicvillages.builder.hang_archery_range", "Hang an %s in an item frame next to the gate or door to make it count.", token);
            case DIG_SITE -> Tr.c("chat.dynamicvillages.builder.hang_dig_site", "Hang a %s in an item frame outside, next to the gate or door, to make it count.", token);
            case GUARD_POST -> Tr.c("chat.dynamicvillages.builder.hang_guard_post", "Hang a %s in an item frame where a guard should stand to make it count.", token);
            case MINE -> Tr.c("chat.dynamicvillages.builder.hang_mine", "Hang a %s in an item frame on the rock to make it count.", token);
            case INFIRMARY -> Tr.c("chat.dynamicvillages.builder.hang_infirmary", "Hang an %s in an item frame next to the door to make it count.", token);
            default -> Tr.c("chat.dynamicvillages.builder.hang", "Hang a %s in an item frame next to the door to make it count.", token);
        };
        if (sure) return line;
        Component kind = BuildingRequirements.name(type);
        // English only: "an Archery Range", "an Infirmary".
        boolean an = type == TokenType.ARCHERY_RANGE || type == TokenType.INFIRMARY;
        return (an ? Tr.c("chat.dynamicvillages.builder.looks_an", "It looks like an %s.", kind) : Tr.c("chat.dynamicvillages.builder.looks_a", "It looks like a %s.", kind)).append(" ").append(line);
    }

    /** Its token has a place on this building: a door, for those that hang by one. */
    boolean hasPlace() {
        return kind != null && (door || !byDoor(kind) && kind != TokenType.TOWN_HALL);
    }

    // =========================================================================
    // Saved with the order
    // =========================================================================

    CompoundTag save(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("known", known);
        if (kind != null) tag.putString("kind", kind.savedBuildingType());
        tag.putBoolean("sure", sure);
        tag.putBoolean("door", door);
        if (held()) {
            tag.put("item", stack.save(registries));
            if (giver != null) tag.putUUID("giver", giver);
        }
        if (hungAt != null) tag.put("hung", NbtUtils.writeBlockPos(hungAt));
        tag.putString("last", last.name());
        return tag;
    }

    /** {@code orderedBy}: whose the token is when that was not saved. */
    void load(CompoundTag tag, HolderLookup.Provider registries, @Nullable UUID orderedBy) {
        known = tag.getBoolean("known");
        kind = BlueprintKind.byId(tag.getString("kind"));
        sure = tag.getBoolean("sure");
        door = tag.getBoolean("door");
        if (tag.contains("item", Tag.TAG_COMPOUND)) {
            stack = ItemStack.parseOptional(registries, tag.getCompound("item"));
            giver = tag.hasUUID("giver") ? tag.getUUID("giver") : orderedBy;
        }
        hungAt = NbtUtils.readBlockPos(tag, "hung").orElse(null);
        for (Hint hint : Hint.values()) if (hint.name().equals(tag.getString("last"))) last = hint;
    }
}
