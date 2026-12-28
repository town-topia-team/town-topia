package com.alex.test.village.villagers.sculptor.settings;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.golem.GolemKind;
import com.alex.test.village.golem.GolemWaker;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import com.alex.test.village.villagers.settings.SettingsSchema;

import java.util.List;

/** Golem Sculptor's settings (see {@code DruidSettingsSchema} for the shape). New rows go last in their section. */
public final class SculptorSettingsSchema {

    public static final String WORK_ENABLED = "work_enabled";
    public static final String MAKE_GOLEMS = "make_golems";
    public static final String MEND_GOLEMS = "mend_golems";
    /** How many iron golems it makes up to; its level can hold it lower (SculptorBalance.golemLimit). */
    public static final String IRON_GOLEMS = "iron_golems";
    /** How many snow golems it makes up to, 0 for none; its level can hold it lower. */
    public static final String SNOW_GOLEMS = "snow_golems";
    /** Iron it leaves in storage, in ingots; a block counts as 9. */
    public static final String COPPER_GOLEMS = "copper_golems";
    public static final String KEEP_IRON = "keep_iron";

    /** Whose magic wakes them: an index into its three choices. */
    public static final String WAKER = "waker";

    /** The most any Sculptor can look after, at the highest level. */
    public static final int MOST_GOLEMS = 4;

    public static final SettingsSchema SCHEMA = new SettingsSchema(
            Profession.SCULPTOR,
            "SculptorSettings",
            List.of(
                    new SettingsSchema.Section("Behaviour", List.of(
                            SettingsSchema.Row.masterToggle(
                                    WORK_ENABLED, "Working", true)
                                    .describedAs("ON: works at the Golem Workshop.\n"
                                            + "OFF: puts the chisel down. Your\ngolems stay, but nobody mends them."),
                            SettingsSchema.Row.behaviorToggle(
                                    MAKE_GOLEMS, "Making Golems", true)
                                    .describedAs("ON: makes new golems from the iron,\nsnow, copper and pumpkins in storage.\n"
                                            + "OFF: makes no new ones."),
                            SettingsSchema.Row.behaviorToggle(
                                    MEND_GOLEMS, "Mending Golems", true)
                                    .describedAs("ON: mends hurt golems with iron,\nsnow and copper from storage, and\nscrapes the green off copper golems.\n"
                                            + "OFF: leaves them as they are."))),
                    new SettingsSchema.Section("Golems", List.of(
                            SettingsSchema.Row.numericStepper(
                                    IRON_GOLEMS, "Iron golems to have", MOST_GOLEMS, 1, MOST_GOLEMS, 1)
                                    .describedAs("Makes new ones until the village has\nthis many. A new Sculptor can care\n"
                                            + "for 2, a better one for 3 or 4."),
                            SettingsSchema.Row.numericStepper(
                                    SNOW_GOLEMS, "Snow golems to have", 2, 0, MOST_GOLEMS, 1)
                                    .describedAs("Made from 2 blocks of snow and a pumpkin.\nA Mage has to live here: only magic\n"
                                            + "makes snow in a village."),
                            SettingsSchema.Row.numericStepper(
                                    COPPER_GOLEMS, "Copper golems to have", 2, 0, MOST_GOLEMS, 1)
                                    .describedAs("Made from 9 copper ingots and a pumpkin.\nThe Blacksmith smelts the ingots from\n"
                                            + "the Miner's raw copper."),
                            SettingsSchema.Row.choice(
                                    WAKER, "Woken by", 0, List.of("Either", "Druid", "Mage"))
                                    .describedAs("A Druid's golem heals itself a little and\ngives more flowers. A Mage's hits harder.\n"
                                            + "Copper: a Druid's brings seeds to Farmers,\na Mage's carries faster."),
                            SettingsSchema.Row.numericStepper(
                                    KEEP_IRON, "Iron to leave in storage", 16, 0, 256, 8)
                                    .describedAs("Never goes below this many ingots, so\nthe Blacksmith has iron too.\n"
                                            + "A block of iron counts as 9.")))));

    private SculptorSettingsSchema() {}

    /** How many of this kind the player wants made, below 0 while making is switched off. */
    public static int wanted(ProfessionSettings settings, GolemKind kind) {
        if (!settings.getBool(MAKE_GOLEMS)) return -1;
        return settings.getInt(switch (kind) {
            case IRON -> IRON_GOLEMS;
            case SNOW -> SNOW_GOLEMS;
            case COPPER -> COPPER_GOLEMS;
        });
    }

    /** NONE for either. */
    public static GolemWaker waker(ProfessionSettings settings) {
        return GolemWaker.values()[Math.max(0, Math.min(2, settings.getInt(WAKER)))];
    }

    public static ProfessionSettings of(NpcEntity npc) {
        return ProfessionSettings.of(npc, SCHEMA);
    }
}
