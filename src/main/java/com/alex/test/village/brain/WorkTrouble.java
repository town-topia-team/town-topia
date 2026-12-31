package com.alex.test.village.brain;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.lumberjack.LumberjackBigTrees;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;

/**
 * The one place a villager says why it is not working (plan:
 * docs/features/village-life/2026-12-04-villager-diary-and-work-reasons.plan.md).
 *
 * <p>Two kinds of reason meet here:
 * <ul>
 *   <li><b>Noted</b> by a job where it already gives up or waits ({@link #note}),
 *       saved on the villager with the job it belongs to, until that job
 *       {@link #clear}s it. Saying why never changes what the job does.</li>
 *   <li><b>Worked out</b> every 2 s from the needs and the job's own "no work"
 *       check ({@link #why}, from {@link ThoughtState}); never saved.</li>
 * </ul>
 * {@link #why} picks the one the villager screen shows, most urgent first.
 */
public final class WorkTrouble {

    private static final String TAG_REASON = "WorkReason";
    private static final String TAG_JOB = "WorkReasonJob";
    private static final String TAG_LOGGED = "WorkReasonLogged";
    /** The one item a reason is about ("which seed"), round E; an item id, absent for none. */
    private static final String TAG_ITEM = "WorkReasonItem";

    private WorkTrouble() {}

    /**
     * The job says why it cannot go on. Saved with the job, so a villager that
     * changes job does not keep its old job's trouble; the diary gets a line
     * once a village day per reason ({@code detail} is diary English only).
     */
    public static void note(Activity.Context ctx, WorkReason reason, String detail) {
        note(ctx, reason, detail, null);
    }

    /** The same, naming the one item the reason is about (round E: "Needed: Carrot"). */
    public static void note(Activity.Context ctx, WorkReason reason, String detail, @Nullable Item item) {
        NpcEntity npc = ctx.npc();
        if (npc == null) return;
        if (reason == WorkReason.NONE) {
            clear(npc);
            return;
        }
        CompoundTag data = npc.getBrainData();
        data.putString(TAG_REASON, reason.name());
        data.putString(TAG_JOB, npc.getProfession().name());
        if (item == null) data.remove(TAG_ITEM);
        else data.putString(TAG_ITEM, BuiltInRegistries.ITEM.getKey(item).toString());
        String logged = EveningSchedule.dayIndex(ctx.level().getDayTime()) + ":" + reason.name();
        if (logged.equals(data.getString(TAG_LOGGED))) return;
        data.putString(TAG_LOGGED, logged);
        if (ctx.brain() == null) return;
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " WHY " + reason.name()
                + (item == null ? "" : " (" + BuiltInRegistries.ITEM.getKey(item) + ")")
                + (detail.isEmpty() ? "" : ": " + detail));
    }

    /**
     * The reason a job's own "is there work" check gave for its last no (rounds 7-17 of
     * docs/features/village-life/2026-12-04-why-not-working-every-job.plan.md). The check calls
     * {@link #because} where it already says no; the job's {@code hasImmediateWork} wraps the check in
     * {@link #startCheck} / {@link #takeCheck} and hands it to {@link #say}. Server thread only.
     */
    private static WorkReason because = WorkReason.NONE;
    @Nullable private static Item becauseItem;

    /** Marks why the check is about to say no; returns false so a check can {@code return because(..)}. */
    public static boolean because(WorkReason reason) {
        because = reason;
        becauseItem = null;
        return false;
    }

    public static void startCheck() {
        because = WorkReason.NONE;
        becauseItem = null;
    }

    /** The same, naming the one item the no is about (round E). */
    public static boolean because(WorkReason reason, @Nullable Item item) {
        because = reason;
        becauseItem = item;
        return false;
    }

    /** The item of the last {@link #takeCheck}, read by {@link #say}. */
    @Nullable private static Item takenItem;

    public static WorkReason takeCheck() {
        takenItem = becauseItem;
        becauseItem = null;
        WorkReason reason = because;
        because = WorkReason.NONE;
        return reason;
    }

    /**
     * The shared "say why" of every job: notes {@code why} when there is no work, clears the job's
     * reason when there is (or when it has none of its own, so the needs speak). Says only; never
     * changes what the villager does. Quiet while the villager runs its own work activity.
     *
     * @param workClass the job's work activity; null when it has none to skip
     * @param tag       the diary's job word ("MINER")
     */
    public static void say(Activity.Context ctx, boolean work, WorkReason why,
                           @javax.annotation.Nullable Class<?> workClass, String tag) {
        NpcEntity npc = ctx.npc();
        if (npc == null) return;
        if (work || why == WorkReason.NONE) {
            if (noted(npc) != WorkReason.NONE) clear(npc);
            return;
        }
        if (workClass != null && ctx.brain() != null && workClass.isInstance(ctx.brain().currentActivity())) return;
        Item item = takenItem;
        takenItem = null;
        note(ctx, why, tag + " idle: " + why.name(), item);
    }

    /** The job can work again: its noted reason goes. */
    public static void clear(NpcEntity npc) {
        CompoundTag data = npc.getBrainData();
        data.remove(TAG_REASON);
        data.remove(TAG_JOB);
        data.remove(TAG_ITEM);
    }

    /**
     * The item the shown reason is about, or null: only when {@code shown} is the job's own noted
     * reason (a need shown instead has no item). Sent to the villager screen with the reason.
     */
    @Nullable
    public static Item itemFor(NpcEntity npc, WorkReason shown) {
        if (shown == WorkReason.NONE || shown != noted(npc)) return null;
        CompoundTag data = npc.getBrainData();
        if (!data.contains(TAG_ITEM)) return null;
        net.minecraft.resources.ResourceLocation id = net.minecraft.resources.ResourceLocation.tryParse(data.getString(TAG_ITEM));
        if (id == null) return null;
        Item item = BuiltInRegistries.ITEM.get(id);
        return item == net.minecraft.world.item.Items.AIR ? null : item;
    }

    /** The reason the villager's current job noted, or NONE. */
    public static WorkReason noted(NpcEntity npc) {
        CompoundTag data = npc.getBrainData();
        if (!data.contains(TAG_REASON)) return WorkReason.NONE;
        if (!npc.getProfession().name().equals(data.getString(TAG_JOB))) return WorkReason.NONE;
        return WorkReason.byName(data.getString(TAG_REASON));
    }

    /**
     * What the villager screen shows, most urgent first: no food at all, then
     * what the job noted, then a weak axe, no bed or unhappy, hungry or tired,
     * off duty, and last "nothing to do right now". Asked every 2 s by the
     * brain, which keeps the answer for the screen.
     *
     * @param working the brain is running a work activity now
     */
    public static WorkReason why(Activity.Context ctx, ThoughtState thought, boolean working) {
        NpcEntity npc = ctx.npc();
        switch (thought) {
            case STARVING: return WorkReason.STARVING;
            case NO_FOOD_IN_VILLAGE: return WorkReason.NO_FOOD;
            case FOOD_UNREACHABLE: return WorkReason.FOOD_UNREACHABLE;
            default: break;
        }
        WorkReason noted = noted(npc);
        // Gold and red ones first; a grey one ("Crops are growing", "Work switched off") only in the
        // place of "Nothing to do", after the needs and "Off duty" (round F).
        // A paused order is the player's own wish: it never hides what troubles the villager itself.
        if (noted != WorkReason.NONE && noted.tone() != WorkReason.Tone.DOING && noted != WorkReason.BUILD_PAUSED) return noted;
        switch (thought) {
            case NEEDS_BIG_AXE:
                return LumberjackBigTrees.bigTreeAxeAllowed(npc) ? WorkReason.WEAK_AXE : WorkReason.WEAK_AXE_SWITCHED_OFF;
            case HOMELESS: return WorkReason.NO_BED;
            case UNHAPPY: return WorkReason.UNHAPPY;
            case HUNGRY: return WorkReason.HUNGRY;
            case SLEEPY: return WorkReason.TIRED;
            default: break;
        }
        // The Builder looks at houses while his order is paused or can't go on yet.
        if (working) {
            return noted == WorkReason.BUILD_PAUSED || noted == WorkReason.BUILD_FAR || noted == WorkReason.BUILD_LATER ? noted
                    : WorkReason.NONE;
        }
        Profession job = npc.getProfession();
        // Guards and the like keep night shifts: never "off duty" for them.
        if (job != Profession.NONE && job != Profession.CHILD && !ctx.brain().isDefender()
                && !VillagerBrain.isWorkHours(ctx)) {
            return WorkReason.OFF_DUTY;
        }
        if (noted != WorkReason.NONE) return noted;
        if (thought == ThoughtState.WORKLESS_LUMBERJACK) return WorkReason.NO_TREES;
        if (thought == ThoughtState.WORKLESS) return WorkReason.NO_WORK;
        return WorkReason.NONE;
    }
}
