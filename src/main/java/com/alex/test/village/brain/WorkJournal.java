package com.alex.test.village.brain;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.stats.VillagerStats;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * The villager's Diary book (round 4 of
 * docs/features/village-life/2026-12-04-villager-diary-and-work-reasons.plan.md):
 * what held it up today and yesterday, one line per reason and part of the day.
 *
 * <p>A line is added when {@link WorkTrouble#why} turns to a new reason; the same
 * reason again in the same part of the same day only counts up ("(x3)"). Saved on
 * the villager as codes (reason name, day, part, count), at most {@link #MAX_LINES},
 * so the book reads in each player's own language. Never changes what it does.
 */
public final class WorkJournal {

    private static final String TAG = "WorkJournal";
    /** Lines kept: enough for two busy days, small enough to send with every villager screen. */
    public static final int MAX_LINES = 16;

    /** Parts of a village day, by time of day (0 = 6 in the morning). */
    public static final int MORNING = 0, AFTERNOON = 1, EVENING = 2, NIGHT = 3;

    /** One line of the book as the screen gets it: {@code daysAgo} 0 is today. */
    public record Line(WorkReason reason, int daysAgo, int part, int count) {}

    private WorkJournal() {}

    public static int partOf(long dayTime) {
        long t = Math.floorMod(dayTime, 24_000L);
        if (t < 6_000L) return MORNING;
        if (t < 12_000L) return AFTERNOON;
        if (t < 14_000L) return EVENING;
        return NIGHT;
    }

    /** {@code reason} just began: a new line, or one more on its line for this part of today. */
    public static void add(NpcEntity npc, long dayTime, WorkReason reason) {
        if (reason == WorkReason.NONE) return;
        long today = EveningSchedule.dayIndex(dayTime);
        int part = partOf(dayTime);
        CompoundTag data = npc.getBrainData();
        ListTag lines = data.getList(TAG, Tag.TAG_COMPOUND);
        // Older than yesterday goes first: the book only ever shows two days.
        for (int i = lines.size() - 1; i >= 0; i--) {
            if (lines.getCompound(i).getLong("d") < today - 1) lines.remove(i);
        }
        for (int i = 0; i < lines.size(); i++) {
            CompoundTag line = lines.getCompound(i);
            if (line.getLong("d") == today && line.getByte("p") == part && reason.name().equals(line.getString("r"))) {
                line.putInt("n", Math.min(999, line.getInt("n") + 1));
                data.put(TAG, lines);
                return;
            }
        }
        CompoundTag line = new CompoundTag();
        line.putString("r", reason.name());
        line.putLong("d", today);
        line.putByte("p", (byte) part);
        line.putInt("n", 1);
        lines.add(line);
        while (lines.size() > MAX_LINES) lines.remove(0);
        data.put(TAG, lines);
    }

    /** BrainData key: what {@link DiaryTrouble} remembers. */
    private static final String TAG_TROUBLE = "DiaryTroubles";

    /**
     * The same reason for the diary book, shown every 2 s: it gets a line once it has lasted ({@link DiaryTrouble}).
     * {@code why} = its reason now, {@code working} = it is at work now. Returns what it remembers, made when null.
     */
    static DiaryTrouble watch(@javax.annotation.Nullable DiaryTrouble trouble, Activity.Context ctx, WorkReason why, boolean working) {
        NpcEntity npc = ctx.npc();
        CompoundTag data = npc.getBrainData();
        if (trouble == null) {
            trouble = DiaryTrouble.load(data.getString(TAG_TROUBLE));
            // The days in a row as they were counted before: any moment of a trouble made it one more day.
            data.remove("DiaryTrouble");
        }
        long dayTime = ctx.level().getDayTime(), page = DiaryBook.openPage(npc, dayTime);
        List<DiaryTrouble.Line> lines = trouble.look(lookAt(ctx, page, why, working));
        if (!lines.isEmpty() && DiaryBook.pageOf(npc, dayTime) != page) {
            // Writing them would turn the page (up all night): the trouble starts its hour again on the new one.
            trouble.look(lookAt(ctx, DiaryBook.openPage(npc, dayTime), why, working));
            return trouble;
        }
        for (DiaryTrouble.Line line : lines) {
            // The mark after the days: counted the new way. Lines without it say nothing about days in a row.
            if (line.kind().equals("WHY")) {
                DiaryBook.addAgo(npc, dayTime, line.ago(), "WHY", line.reason(), Integer.toString(line.days()), "HELD");
            } else {
                DiaryBook.addAgo(npc, dayTime, line.ago(), line.kind(), line.reason());
            }
        }
        // With the bookmark of the lines just written, so neither is saved without the other.
        if (!lines.isEmpty()) save(npc, trouble);
        return trouble;
    }

    /**
     * Whether being at work again proves that {@code reason} is over. Only for what stops the whole job, or when the missing
     * tool is in its pack now. Otherwise it may just have found something else to do: a farmer whose one field is walled in
     * harvests the next, a butcher works at the near pen, a delver at the grindstone while the pit is empty.
     */
    private static boolean mended(NpcEntity npc, WorkReason reason) {
        return switch (reason) {
            case NO_WORKPLACE, NO_RANCH, MINE_PAUSED, DIG_SITE_FULL, NO_ENCHANTING_TABLE, NO_FREE_LECTERN -> true;
            // One room to work in: no way there is no work at all.
            case WORK_UNREACHABLE -> switch (npc.getProfession()) {
                case CARTOGRAPHER, SCULPTOR, TEACHER -> true;
                default -> false;
            };
            case NEEDS_AXE -> carries(npc, stack -> stack.is(ItemTags.AXES));
            case NEEDS_PICKAXE -> carries(npc, stack -> stack.is(ItemTags.PICKAXES));
            case NEEDS_HOE -> carries(npc, stack -> stack.is(ItemTags.HOES));
            case NEEDS_SHOVEL -> carries(npc, stack -> stack.is(ItemTags.SHOVELS));
            case NEEDS_SWORD -> carries(npc, stack -> stack.is(ItemTags.SWORDS));
            case NEEDS_SHEARS -> carries(npc, stack -> stack.is(Items.SHEARS));
            case NEEDS_BUCKET -> carries(npc, stack -> stack.is(Items.BUCKET));
            case NEEDS_LEAD -> carries(npc, stack -> stack.is(Items.LEAD));
            case NEEDS_BRUSH -> carries(npc, stack -> stack.is(Items.BRUSH));
            default -> false;
        };
    }

    private static boolean carries(NpcEntity npc, java.util.function.Predicate<ItemStack> tool) {
        for (ItemStack stack : npc.getInventory().getSlots()) {
            if (stack != null && !stack.isEmpty() && tool.test(stack) && npc.getInventory().mayUse(stack)) return true;
        }
        return false;
    }

    private static DiaryTrouble.Look lookAt(Activity.Context ctx, long page, WorkReason why, boolean working) {
        VillagerStats needs = ctx.brain().needs();
        return new DiaryTrouble.Look(ctx.level().getGameTime(), page, why.name(), kindOf(why),
                reason -> working && mended(ctx.npc(), WorkReason.byName(reason)),
                needs.hunger >= 30f, needs.wellbeing >= 35f,
                // Who keeps watch at night has no end of the workday in the evening: its bedtime counts.
                ctx.brain().isDefender() || VillagerBrain.isWorkHours(ctx), DiaryBook.rest(ctx.npc()));
    }

    static void save(NpcEntity npc, @javax.annotation.Nullable DiaryTrouble trouble) {
        if (trouble == null) return;
        String text = trouble.save();
        if (text.isEmpty()) npc.getBrainData().remove(TAG_TROUBLE);
        else npc.getBrainData().putString(TAG_TROUBLE, text);
    }

    /** Whether a reason is about the work in its job; food, a bed and its mood stay the same in another one. */
    public static boolean isAboutJob(WorkReason reason) {
        return switch (kindOf(reason)) {
            case WORK, WAIT -> true;
            default -> false;
        };
    }

    private static DiaryTrouble.Kind kindOf(WorkReason reason) {
        return switch (reason) {
            // Only what the day's timeline says already.
            case NONE, HUNGRY, TIRED, OFF_DUTY, DONE_FOR_TODAY, ALL_WELL -> DiaryTrouble.Kind.QUIET;
            case STARVING, NO_FOOD, FOOD_UNREACHABLE -> DiaryTrouble.Kind.FOOD;
            case NO_BED -> DiaryTrouble.Kind.BED;
            case UNHAPPY -> DiaryTrouble.Kind.MOOD;
            // The player's own wish: nothing is wrong.
            case BUILD_PAUSED -> DiaryTrouble.Kind.WAIT;
            default -> reason.tone() == WorkReason.Tone.DOING ? DiaryTrouble.Kind.WAIT : DiaryTrouble.Kind.WORK;
        };
    }

    /** Today's and yesterday's lines, oldest first. */
    public static List<Line> read(NpcEntity npc, long dayTime) {
        long today = EveningSchedule.dayIndex(dayTime);
        ListTag lines = npc.getBrainData().getList(TAG, Tag.TAG_COMPOUND);
        List<Line> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            CompoundTag line = lines.getCompound(i);
            long ago = today - line.getLong("d");
            WorkReason reason = WorkReason.byName(line.getString("r"));
            if (ago < 0 || ago > 1 || reason == WorkReason.NONE) continue;
            out.add(new Line(reason, (int) ago, Math.floorMod(line.getByte("p"), 4), Math.max(1, line.getInt("n"))));
        }
        return out;
    }

    public static void write(RegistryFriendlyByteBuf buffer, List<Line> lines) {
        int count = Math.min(MAX_LINES, lines.size());
        buffer.writeVarInt(count);
        for (int i = lines.size() - count; i < lines.size(); i++) {
            Line line = lines.get(i);
            buffer.writeVarInt(line.reason().ordinal());
            buffer.writeVarInt(line.daysAgo());
            buffer.writeByte(line.part());
            buffer.writeVarInt(line.count());
        }
    }

    // ------------------------------------------------------------------------------------
    // Good days (round G of docs/features/village-life/2026-12-04-why-not-working-every-job.plan.md)
    // ------------------------------------------------------------------------------------

    private static final String TAG_GOOD = "WorkJournalGood";
    /** Kinds of item counted per day: the rest of a busy day only adds to the total. */
    private static final int GOOD_KINDS = 12;

    /** What went well on one day: what it banked most of, how many, and everything banked. */
    public record Good(int daysAgo, Item item, int count, int total) {}

    /**
     * {@code npc} put {@code count} of {@code item} into storage (from {@link DepositActivity}, beside
     * the visitors' MadeToday). Kept for today and yesterday only. Never changes what it does.
     */
    public static void banked(NpcEntity npc, long dayTime, Item item, int count) {
        if (count <= 0 || item == Items.AIR) return;
        // A spare tool handed back is not today's work (MadeToday's rule).
        if (new ItemStack(item).isDamageableItem() && npc.getProfession() != Profession.BLACKSMITH) return;
        // The Tradesman puts what it could not sell back where it came from: only what it earned is new.
        if (npc.getProfession() == Profession.TRADESMAN && item != Items.EMERALD) return;
        DiaryBook.add(npc, dayTime, "BANK", net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).toString(), Integer.toString(count));
        long today = EveningSchedule.dayIndex(dayTime);
        CompoundTag data = npc.getBrainData();
        ListTag days = data.getList(TAG_GOOD, Tag.TAG_COMPOUND);
        for (int i = days.size() - 1; i >= 0; i--) {
            if (days.getCompound(i).getLong("d") < today - 1) days.remove(i);
        }
        CompoundTag day = null;
        for (int i = 0; i < days.size(); i++) {
            if (days.getCompound(i).getLong("d") == today) day = days.getCompound(i);
        }
        if (day == null) {
            day = new CompoundTag();
            day.putLong("d", today);
            day.put("i", new CompoundTag());
            days.add(day);
        }
        day.putInt("t", Math.min(99_999, day.getInt("t") + count));
        CompoundTag items = day.getCompound("i");
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        if (items.contains(id) || items.size() < GOOD_KINDS) {
            items.putInt(id, Math.min(99_999, items.getInt(id) + count));
        }
        day.put("i", items);
        data.put(TAG_GOOD, days);
    }

    /** Today's and yesterday's good line, today first; a day with nothing banked has none. */
    public static List<Good> readGood(NpcEntity npc, long dayTime) {
        long today = EveningSchedule.dayIndex(dayTime);
        ListTag days = npc.getBrainData().getList(TAG_GOOD, Tag.TAG_COMPOUND);
        List<Good> out = new ArrayList<>();
        for (int ago = 0; ago <= 1; ago++) {
            for (int i = 0; i < days.size(); i++) {
                CompoundTag day = days.getCompound(i);
                if (today - day.getLong("d") != ago) continue;
                CompoundTag items = day.getCompound("i");
                Item best = null;
                int bestCount = 0;
                for (String key : items.getAllKeys()) {
                    ResourceLocation id = ResourceLocation.tryParse(key);
                    Item item = id == null ? Items.AIR : BuiltInRegistries.ITEM.get(id);
                    if (item == Items.AIR || items.getInt(key) <= bestCount) continue;
                    best = item;
                    bestCount = items.getInt(key);
                }
                if (best != null) out.add(new Good(ago, best, bestCount, Math.max(bestCount, day.getInt("t"))));
            }
        }
        return out;
    }

    public static void writeGood(RegistryFriendlyByteBuf buffer, List<Good> good) {
        buffer.writeVarInt(Math.min(2, good.size()));
        for (int i = 0; i < Math.min(2, good.size()); i++) {
            Good line = good.get(i);
            buffer.writeVarInt(line.daysAgo());
            buffer.writeVarInt(BuiltInRegistries.ITEM.getId(line.item()));
            buffer.writeVarInt(line.count());
            buffer.writeVarInt(line.total());
        }
    }

    public static List<Good> readGood(RegistryFriendlyByteBuf buffer) {
        int count = Math.min(2, Math.max(0, buffer.readVarInt()));
        List<Good> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int ago = buffer.readVarInt();
            Item item = BuiltInRegistries.ITEM.byId(buffer.readVarInt());
            int n = buffer.readVarInt();
            int total = buffer.readVarInt();
            if (item != Items.AIR) out.add(new Good(ago, item, n, total));
        }
        return List.copyOf(out);
    }

    public static List<Line> read(RegistryFriendlyByteBuf buffer) {
        int count = Math.min(MAX_LINES, Math.max(0, buffer.readVarInt()));
        List<Line> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            WorkReason reason = WorkReason.byId(buffer.readVarInt());
            int ago = buffer.readVarInt();
            int part = Math.floorMod(buffer.readByte(), 4);
            int n = buffer.readVarInt();
            if (reason != WorkReason.NONE) out.add(new Line(reason, ago, part, n));
        }
        return List.copyOf(out);
    }
}
