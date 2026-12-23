package com.alex.test.ui.screen;

import com.alex.test.village.brain.Personality;
import com.alex.test.village.villagers.core.Profession;

/** The one thing of a villager's diary that others may know: what kind of writer it is. Worked out, never saved; either side. */
public final class DiaryTemper {

    /**
     * The name of its {@code DiaryCharacter}, or "" for a child.
     *
     * @param number {@code VillagerMenu.diaryNumberOf}: its id's hash
     */
    public static String of(Personality p, Profession job, int number) {
        DiaryCharacter character = new DiaryVoice(new float[] {p.workDrive, p.sociability, p.workSpeed}, job, number).character();
        return character == null ? "" : character.name();
    }

    private DiaryTemper() {}
}
