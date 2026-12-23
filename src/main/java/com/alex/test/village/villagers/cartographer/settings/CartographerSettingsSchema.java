package com.alex.test.village.villagers.cartographer.settings;

import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.settings.SettingsSchema;

import java.util.List;

/**
 * Cartographer's settings (see {@code DruidSettingsSchema} for the shape).
 * What he draws is chosen on the map itself, not here: these only say which
 * kinds of work he does. New rows go last, so the ones before keep their places.
 */
public final class CartographerSettingsSchema {

    public static final String WORK_ENABLED = "work_enabled";
    public static final String ROADS = "lay_roads";

    public static final SettingsSchema SCHEMA = new SettingsSchema(
            Profession.CARTOGRAPHER,
            "CartographerSettings",
            List.of(
                    new SettingsSchema.Section("Behaviour", List.of(
                            SettingsSchema.Row.masterToggle(
                                    WORK_ENABLED, "Working", true)
                                    .describedAs("ON: walks the village and\nkeeps its map up to date.\n"
                                            + "OFF: puts the pen down. The\nmap and all you drew stay."),
                            SettingsSchema.Row.behaviorToggle(
                                    ROADS, "Roads", true)
                                    .describedAs("ON: lays and mends the roads\nyou draw on the village map.\n"
                                            + "OFF: lays nothing. Roads that\nare there stay.")))));


    private CartographerSettingsSchema() {}
}
