package com.alex.test.village.brain;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.entity.visitor.AbstractTravelerEntity;

import javax.annotation.Nullable;

/**
 * Small things a villager really did, each with a line of its own (honest diary round 4,
 * docs/features/village-life/2026-12-28-honest-diary.plan.md): up in the night, beside a hurt golem, bowing its head,
 * a story at the table. Book line: {@code MOMENT what [name]}. Called where the thing itself happens, never where it is
 * planned. A new one needs words in {@code ui/screen/DiaryMomentWords}. Server thread only.
 */
public final class DiaryMoments {

    /** What it did; the name is whom it was with or about. */
    public enum What {
        /** Up in the night: a bottle of water, sat in the dark, looked out of the window, went to a child that dreamed badly. */
        DRINK, SIT, WINDOW, COMFORT,
        /** A child: a bad dream. */
        DREAM,
        /** Told a child a story; the child heard one; stood by a child's bed at bedtime. */
        STORY, HEARD, TUCKED,
        /** Sat down beside a golem that was hurt. */
        GOLEM,
        /** Lent the Golem Sculptor a hand with a golem; woke one with its magic; made snow for one. */
        GOLEM_HELP, GOLEM_WOKE, SNOW,
        /** On a golem day: pulled the rope against the iron golem; looked on. */
        TUG, GOLEM_WATCHED,
        /** On a golem day: a child in the snowball contest; a Bard that played beside a game. */
        SNOWBALLS, GOLEM_MUSIC,
        /** Bowed its head: for somebody, or (no name) after a raid that cost much. */
        MOURN,
        /** Sat alone at the table, the day after somebody of its house died. */
        ALONE,
        /** Was knocked down, and a Cleric or a player (the name) got it back on its feet. */
        SAVED,
        /** An iron golem carried it out of a fight, or to the Infirmary; a copper golem brought its lunch to where it works. */
        CARRIED, GOLEM_LUNCH
    }

    /** How many stories there are to tell ({@code DiaryMomentWords.storyAbout}): both books name the same one. */
    static final int STORIES = 16;

    private DiaryMoments() {}

    /** {@code teller} told {@code child} a story: {@code MOMENT STORY child number} and {@code MOMENT HEARD teller number}. */
    static void story(NpcEntity teller, NpcEntity child) {
        if (teller.givenName() == null || child.givenName() == null) return;
        long now = teller.level().getDayTime();
        // Another one every evening, and not the same in two houses.
        long night = EveningSchedule.dayIndex(now) + Math.floorMod(teller.getUUID().getLeastSignificantBits(), (long) STORIES);
        String story = Long.toString(Math.floorMod(night * 5, (long) STORIES));
        DiaryBook.add(teller, now, "MOMENT", What.STORY.name(), child.givenName(), story);
        DiaryBook.add(child, now, "MOMENT", What.HEARD.name(), teller.givenName(), story);
    }

    public static void did(@Nullable NpcEntity npc, What what, @Nullable String name) {
        if (npc == null || npc.level().isClientSide || npc instanceof MayorEntity || npc instanceof AbstractTravelerEntity) return;
        long now = npc.level().getDayTime();
        if (name == null || name.isBlank()) DiaryBook.add(npc, now, "MOMENT", what.name());
        else DiaryBook.add(npc, now, "MOMENT", what.name(), name);
    }
}
