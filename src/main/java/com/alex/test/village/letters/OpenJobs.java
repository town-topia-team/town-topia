package com.alex.test.village.letters;

import com.alex.test.Tr;
import com.alex.test.village.VillageManager;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;

/** The one place that says whether a job is open in a village, and that opens one. */
public final class OpenJobs {

    /**
     * Whether the thirteen jobs wait at all. False puts everything back on sale as it was before the letters, and
     * letters, invitations and visits still work.
     */
    public static final boolean LOCKED = true;

    private OpenJobs() {}

    /** Open to everyone: the seven first jobs, no village at all, or a job this village has opened. */
    public static boolean isOpen(@Nullable VillageManager village, @Nullable Profession job) {
        Newcomer who = job == null ? null : Newcomer.forJob(job.name());
        if (!LOCKED || who == null || village == null || !(village.getLevel() instanceof ServerLevel level)) return true;
        return LettersData.get(level.getServer()).of(village).isOpen(who);
    }

    /**
     * A job token was really used on somebody here: whoever holds one may use it (tokens from before the letters, from a
     * chest, from creative), and that opens the job like having had it all along.
     */
    public static void tokenUsed(VillageManager village, Profession job) {
        if (!(village.getLevel() instanceof ServerLevel level)) return;
        LettersData data = LettersData.get(level.getServer());
        VillageLetters letters = data.of(village);
        // Somebody does it now: nobody else is wanted. One paid for with a token stays, or that token would be lost.
        if (!letters.isPaid(job.name()) && letters.takePosterDown(job.name())) {
            BoardSigning.forgetOld(village, level, letters);
            data.setDirty();
            VillageBoards.changed(village, level);
        }
        Newcomer who = Newcomer.forJob(job.name());
        if (who == null) return;
        if (!data.of(village).isOpen(who)) open(village, level, who, VillageLetters.Why.HAD);
    }

    /** A newcomer moved in, perhaps before showing anything: they are met, and nobody else comes under their name. */
    public static void movedIn(VillageManager village, ServerLevel level, Newcomer who) { open(village, level, who, VillageLetters.Why.HAD); }

    /** Opens it and remembers a meeting for the owner's other villages. False when it was open that way already. */
    static boolean open(VillageManager village, ServerLevel level, Newcomer who, VillageLetters.Why why) {
        LettersData data = LettersData.get(level.getServer());
        if (!data.of(village).open(who, why)) return false;
        if (why != VillageLetters.Why.PAID) data.rememberFor(village, who);
        data.setDirty();
        // Their letter came down with it. Whoever is only paid for keeps theirs, and the one who opens it tells the boards.
        if (why != VillageLetters.Why.PAID) VillageBoards.changed(village, level);
        return true;
    }

    /** The operator's command: every job of this village. Returns how many were opened. */
    public static int openAll(VillageManager village, ServerLevel level) {
        int opened = 0;
        for (Newcomer who : Newcomer.values()) {
            if (!LettersData.get(level.getServer()).of(village).isOpen(who)
                    && open(village, level, who, VillageLetters.Why.PAID)) opened++;
        }
        return opened;
    }

    public static Profession job(Newcomer who) { return Profession.valueOf(who.name()); }

    /** The job's name in each player's own language. */
    public static MutableComponent jobName(Newcomer who) {
        Profession job = job(who);
        return Component.translatableWithFallback(job.translationKey(), job.displayName());
    }

    static MutableComponent villageLine(Component line) {
        return Tr.c("chat.dynamicvillages.village.line", "[Village] %s", line).withStyle(ChatFormatting.GOLD);
    }
}
