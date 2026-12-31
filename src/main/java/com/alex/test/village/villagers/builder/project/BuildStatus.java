package com.alex.test.village.villagers.builder.project;

import com.alex.test.Tr;
import com.alex.test.village.villagers.builder.craft.MaterialPlanner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What an order's line says (round 10 of the 12-28 plan): a kind with the values that go in it, never the words. The words
 * are made where they are read ({@link #text}), in that player's language, and nobody has to read the meaning out of them.
 *
 * @param count   blocks made, stuck or left out, by kind
 * @param item    the block fetched or made; {@code from}: what he fetches or smelts now to make it
 * @param given   made from blocks players gave
 * @param missing what he has none of, in the order he came to it; {@code more} kinds are not named
 * @param ask     what a player is to do so he can finish
 * @param old     {@link Kind#OLD}: the words themselves
 */
public record BuildStatus(Kind kind, int count, @Nullable Item item, Step step, @Nullable Item from, boolean given,
                          List<Missing> missing, int more, @Nullable Ask ask, String old) {

    public static final BuildStatus WAITING = of(Kind.WAITING), PAUSED = of(Kind.PAUSED);

    /** Saved and sent by name. */
    public enum Kind {
        /** Words from a save of before 12-28: shown as they are until he does something. */
        OLD,
        WAITING, PAUSED,
        /** He was at it, and now eats, sleeps or does something else. */
        AWAY,
        PLAN, BUILDING,
        /** Two Builders are at it. */
        PAIR,
        FETCHING, MAKING,
        /** Nothing left to do before blocks come or a player has seen to a spot. */
        NEEDS,
        /** Some blocks can't go in yet: he tries again in a while. {@link #NO_WAY}: he gets to none of them. */
        LATER, NO_WAY,
        /** His pack is full and storage takes nothing; {@link #NO_STORAGE}: because there is no storage room at all. */
        FULL, NO_STORAGE,
        /** Part of the site is not loaded. */
        FAR,
        UNREADABLE, NO_FILE,
        /** Finished, but for {@code count} blocks. */
        DONE,
        /** Taking a building down again (round 19); {@link #DOWN_PAIR}: two Builders are at it. */
        DOWN, DOWN_PAIR,
        /** {@code count} blocks can't come down yet: he tries again in a while. */
        DOWN_LATER,
        /** Taken down, but for {@code count} blocks that stay. */
        DOWN_DONE
    }

    /** How far he is with making blocks. */
    public enum Step {
        NONE, FETCHING,
        TO_STONECUTTER, TO_TABLE, TO_FURNACE,
        WAIT_STONECUTTER, WAIT_TABLE, WAIT_FURNACE,
        CUTTING, CRAFTING, SMELTING;

        public static Step to(MaterialPlanner.Kind kind) {
            return switch (kind) {
                case CUT -> TO_STONECUTTER;
                case CRAFT -> TO_TABLE;
                case SMELT -> TO_FURNACE;
            };
        }

        public static Step waitFor(MaterialPlanner.Kind kind) {
            return switch (kind) {
                case CUT -> WAIT_STONECUTTER;
                case CRAFT -> WAIT_TABLE;
                case SMELT -> WAIT_FURNACE;
            };
        }

        public static Step at(MaterialPlanner.Kind kind) {
            return switch (kind) {
                case CUT -> CUTTING;
                case CRAFT -> CRAFTING;
                case SMELT -> SMELTING;
            };
        }

        private String words(@Nullable Item from) {
            return switch (this) {
                case NONE -> "";
                case FETCHING -> Tr.s("screen.dynamicvillages.build_step.fetching", "fetching %s", BuildStatus.name(from));
                case TO_STONECUTTER -> Tr.s("screen.dynamicvillages.build_step.to_stonecutter", "walking to the stonecutter");
                case TO_TABLE -> Tr.s("screen.dynamicvillages.build_step.to_table", "walking to the crafting table");
                case TO_FURNACE -> Tr.s("screen.dynamicvillages.build_step.to_furnace", "walking to the furnace");
                case WAIT_STONECUTTER -> Tr.s("screen.dynamicvillages.build_step.wait_stonecutter", "waiting for the stonecutter");
                case WAIT_TABLE -> Tr.s("screen.dynamicvillages.build_step.wait_table", "waiting for the crafting table");
                case WAIT_FURNACE -> Tr.s("screen.dynamicvillages.build_step.wait_furnace", "waiting for the furnace");
                case CUTTING -> Tr.s("screen.dynamicvillages.build_step.cutting", "cutting");
                case CRAFTING -> Tr.s("screen.dynamicvillages.build_step.crafting", "crafting");
                case SMELTING -> from == null ? Tr.s("screen.dynamicvillages.build_step.smelting", "smelting")
                        : Tr.s("screen.dynamicvillages.build_step.smelting_what", "smelting %s", BuildStatus.name(from));
            };
        }
    }

    /** A block he has none of, how many the order lacks, and why there is none. */
    public record Missing(Item item, int count, ShortWhy why) {}

    /** What is in his way that only a player can see to. */
    public enum Thing { EMPTY, TAKE_AWAY, ROOM }

    /** {@code name}: the block's id, for a room its building's name; "" when not known. {@code more}: other such spots. */
    public record Ask(Thing thing, String name, BlockPos pos, int more) {
        private String text() {
            String where = more == 0 ? pos.toShortString()
                    : Tr.s("screen.dynamicvillages.build_ask.more", "%1$s (and %2$s more)", pos.toShortString(), more);
            if (thing == Thing.ROOM) {
                return name.isEmpty()
                        ? Tr.s("screen.dynamicvillages.build_ask.a_room", "The room of another building is in the way at %s."
                                + " Take its token down so I can finish", where)
                        : Tr.s("screen.dynamicvillages.build_ask.room", "The room of the %1$s is in the way at %2$s."
                                + " Take its token down so I can finish", name, where);
            }
            ResourceLocation id = ResourceLocation.tryParse(name);
            // A block of a mod taken out since reads as air.
            Block block = id == null || name.isEmpty() ? Blocks.CHEST : BuiltInRegistries.BLOCK.getOptional(id).orElse(Blocks.CHEST);
            String what = block.getName().getString();
            // In the middle of an English sentence; other languages keep the letters they have.
            if (Tr.sOr("language.code", "en_us").startsWith("en")) what = what.toLowerCase(Locale.ROOT);
            return thing == Thing.EMPTY
                    ? Tr.s("screen.dynamicvillages.build_ask.empty", "Empty the %1$s at %2$s so I can finish", what, where)
                    : Tr.s("screen.dynamicvillages.build_ask.take_away", "Empty or take away the %1$s at %2$s so I can finish", what, where);
        }
    }

    // =========================================================================
    // Making one
    // =========================================================================

    public static BuildStatus of(Kind kind) {
        return of(kind, 0);
    }

    public static BuildStatus of(Kind kind, int count) {
        return new BuildStatus(kind, count, null, Step.NONE, null, false, List.of(), 0, null, "");
    }

    public static BuildStatus fetching(Item item) {
        return new BuildStatus(Kind.FETCHING, 0, item, Step.NONE, null, false, List.of(), 0, null, "");
    }

    /** {@code from}: what he fetches for it now ({@link Step#FETCHING}) or has in the furnace ({@link Step#SMELTING}), else null. */
    public static BuildStatus making(Item item, int count, boolean given, Step step, @Nullable Item from) {
        return new BuildStatus(Kind.MAKING, count, item, step, from, given, List.of(), 0, null, "");
    }

    static BuildStatus old(String words) {
        return new BuildStatus(Kind.OLD, 0, null, Step.NONE, null, false, List.of(), 0, null, words);
    }

    /** The same, with what he lacks and what a player is to do. */
    public BuildStatus with(List<Missing> missing, int more, @Nullable Ask ask) {
        return new BuildStatus(kind, count, item, step, from, given, List.copyOf(missing), more, ask, old);
    }

    // =========================================================================
    // Asked
    // =========================================================================

    /** A Builder is at it. */
    public boolean atWork() {
        return switch (kind) {
            case PLAN, BUILDING, PAIR, FETCHING, MAKING, DOWN, DOWN_PAIR -> true;
            default -> false;
        };
    }

    /** The same order when nobody is at it any more: he does something else, or the world was just loaded. */
    public BuildStatus away() {
        return atWork() ? of(Kind.AWAY).with(missing, more, ask) : this;
    }

    /** He stands still and lacks blocks: the order goes no further before some come, or it is to do without them. */
    public boolean waitsForBlocks() {
        return !missing.isEmpty() && (kind == Kind.NEEDS || kind == Kind.LATER || kind == Kind.NO_WAY);
    }

    /** The order can't be built any more: its file is gone. */
    public boolean broken() {
        return kind == Kind.NO_FILE;
    }

    // =========================================================================
    // Its words
    // =========================================================================

    /** The whole line, in the language of whoever's game asks. */
    public String text() {
        List<String> parts = new ArrayList<>();
        String main = main();
        // What a player can do comes first where the line may be cut off.
        boolean last = kind == Kind.LATER || kind == Kind.NO_WAY;
        if (!last && !main.isEmpty()) parts.add(main);
        if (!missing.isEmpty()) {
            parts.add(kind == Kind.NEEDS
                    ? Tr.s("screen.dynamicvillages.build_status.needs", "Waiting for: %s", names(true))
                    : Tr.s("screen.dynamicvillages.build_status.missing", "Still missing: %s", names(false)));
        }
        if (ask != null) parts.add(ask.text());
        if (last) parts.add(main);
        return String.join(". ", parts);
    }

    private String main() {
        return switch (kind) {
            case OLD -> old;
            case WAITING -> Tr.s("screen.dynamicvillages.build_status.waiting", "Waiting for the Builder");
            case PAUSED -> Tr.s("screen.dynamicvillages.build_status.paused", "Paused");
            case AWAY -> Tr.s("screen.dynamicvillages.build_status.away", "Goes on when the Builder is back at work");
            case PLAN -> Tr.s("screen.dynamicvillages.build_status.plan", "Reading the plan");
            case BUILDING -> Tr.s("screen.dynamicvillages.build_status.building", "Building");
            case PAIR -> Tr.s("screen.dynamicvillages.build_status.pair", "Building (2 Builders)");
            case FETCHING -> Tr.s("screen.dynamicvillages.build_status.fetching", "Fetching %s", name(item));
            case MAKING -> {
                String making = given
                        ? Tr.s("screen.dynamicvillages.build_status.making_given", "Making %1$s %2$s from given blocks", count, name(item))
                        : Tr.s("screen.dynamicvillages.build_status.making", "Making %1$s %2$s", count, name(item));
                yield step == Step.NONE ? making : making + ": " + step.words(from);
            }
            case NEEDS -> missing.isEmpty() && ask == null ? WAITING.main() : "";
            case LATER -> count == 1
                    ? Tr.s("screen.dynamicvillages.build_status.later1", "1 block can't go in yet. Trying again soon")
                    : Tr.s("screen.dynamicvillages.build_status.later", "%s blocks can't go in yet. Trying again soon", count);
            case NO_WAY -> count == 1
                    ? Tr.s("screen.dynamicvillages.build_status.no_way1", "No way to 1 block. Trying again soon")
                    : Tr.s("screen.dynamicvillages.build_status.no_way", "No way to %s blocks. Trying again soon", count);
            case FULL -> Tr.s("screen.dynamicvillages.build_status.full", "The Builder's pack is full and storage has no room");
            case NO_STORAGE -> Tr.s("screen.dynamicvillages.build_status.no_storage", "The Builder's pack is full and the village has no storage room");
            case FAR -> Tr.s("screen.dynamicvillages.build_status.far", "Part of the site is not loaded. It goes on when you come closer");
            case UNREADABLE -> Tr.s("screen.dynamicvillages.build_status.unreadable", "The blueprint file can't be read. Trying again soon");
            case NO_FILE -> Tr.s("screen.dynamicvillages.build_status.no_file", "The blueprint file is missing. Cancel this order");
            case DONE -> count == 0 ? Tr.s("screen.dynamicvillages.build_status.done", "Finished")
                    : count == 1 ? Tr.s("screen.dynamicvillages.build_status.done_but1", "Done except 1 block")
                    : Tr.s("screen.dynamicvillages.build_status.done_but", "Done except %s blocks", count);
            case DOWN -> Tr.s("screen.dynamicvillages.build_status.down", "Taking it down");
            case DOWN_PAIR -> Tr.s("screen.dynamicvillages.build_status.down_pair", "Taking it down (2 Builders)");
            case DOWN_LATER -> count == 1
                    ? Tr.s("screen.dynamicvillages.build_status.down_later1", "1 block can't come down yet. Trying again soon")
                    : Tr.s("screen.dynamicvillages.build_status.down_later", "%s blocks can't come down yet. Trying again soon", count);
            case DOWN_DONE -> count == 0 ? Tr.s("screen.dynamicvillages.build_status.down_done", "Taken down")
                    : count == 1 ? Tr.s("screen.dynamicvillages.build_status.down_but1", "Taken down except 1 block")
                    : Tr.s("screen.dynamicvillages.build_status.down_but", "Taken down except %s blocks", count);
        };
    }

    /** What he lacks, for a question: "1 Bell and 12 Glass Panes". */
    public String lacks() {
        if (missing.size() != 2 || more > 0) return names(false);
        return Tr.s("screen.dynamicvillages.build_status.two", "%1$s and %2$s",
                missing.get(0).count() + " " + name(missing.get(0).item()), missing.get(1).count() + " " + name(missing.get(1).item()));
    }

    /** "64 Oak Planks (no crafting table in a storage room), 12 Glass Panes and 3 more". */
    private String names(boolean reasons) {
        List<String> each = new ArrayList<>();
        for (Missing one : missing) {
            String why = reasons ? one.why().words() : "";
            each.add(one.count() + " " + name(one.item()) + (why.isEmpty() ? "" : " (" + why + ")"));
        }
        String all = String.join(", ", each);
        return more == 0 ? all : Tr.s("screen.dynamicvillages.build_status.and_more", "%1$s and %2$s more", all, more);
    }

    private static String name(@Nullable Item item) {
        return item == null ? "?" : new ItemStack(item).getHoverName().getString();
    }

    // =========================================================================
    // Saved with the order, and sent the same way
    // =========================================================================

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("kind", kind.name());
        if (count != 0) tag.putInt("count", count);
        if (item != null) tag.putString("item", id(item));
        if (step != Step.NONE) tag.putString("step", step.name());
        if (from != null) tag.putString("from", id(from));
        if (given) tag.putBoolean("given", true);
        if (!missing.isEmpty()) {
            ListTag list = new ListTag();
            for (Missing one : missing) {
                CompoundTag each = new CompoundTag();
                each.putString("item", id(one.item()));
                each.putInt("count", one.count());
                if (one.why() != ShortWhy.NONE) each.putString("why", one.why().name());
                list.add(each);
            }
            tag.put("missing", list);
        }
        if (more != 0) tag.putInt("more", more);
        if (ask != null) {
            CompoundTag what = new CompoundTag();
            what.putString("thing", ask.thing().name());
            what.putString("name", ask.name());
            what.putLong("pos", ask.pos().asLong());
            what.putInt("more", ask.more());
            tag.put("ask", what);
        }
        if (!old.isEmpty()) tag.putString("old", old);
        return tag;
    }

    /** A kind this version does not know reads as {@link #WAITING}; a block of a mod taken out since is left out. */
    public static BuildStatus load(CompoundTag tag) {
        Kind kind = byName(Kind.values(), tag.getString("kind"), Kind.WAITING);
        List<Missing> missing = new ArrayList<>();
        for (Tag each : tag.getList("missing", Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) each;
            Item item = item(one.getString("item"));
            if (item != null) missing.add(new Missing(item, one.getInt("count"), ShortWhy.byName(one.getString("why"))));
        }
        Ask ask = null;
        if (tag.contains("ask")) {
            CompoundTag what = tag.getCompound("ask");
            ask = new Ask(byName(Thing.values(), what.getString("thing"), Thing.EMPTY), what.getString("name"),
                    BlockPos.of(what.getLong("pos")), what.getInt("more"));
        }
        return new BuildStatus(kind, tag.getInt("count"), item(tag.getString("item")),
                byName(Step.values(), tag.getString("step"), Step.NONE), item(tag.getString("from")),
                tag.getBoolean("given"), List.copyOf(missing), tag.getInt("more"), ask, tag.getString("old"));
    }

    private static <E extends Enum<E>> E byName(E[] all, String name, E otherwise) {
        for (E one : all) if (one.name().equals(name)) return one;
        return otherwise;
    }

    private static String id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    @Nullable
    private static Item item(String id) {
        ResourceLocation key = id.isEmpty() ? null : ResourceLocation.tryParse(id);
        return key == null ? null : BuiltInRegistries.ITEM.getOptional(key).orElse(null);
    }
}
