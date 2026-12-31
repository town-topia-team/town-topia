package com.alex.test.village.villagers.builder.project;

import com.alex.test.Tr;
import com.alex.test.village.building.Building;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A village building's name in the player's language. A building only knows its English name
 * ({@link Building#getDisplayName}: "Kitchen", "3 Bed House"), and that is what the desk is sent.
 */
public final class BuildingNames {
    private static final Pattern HOUSE = Pattern.compile("(\\d+) Bed House");

    private BuildingNames() {}

    public static Component of(Building building) {
        return of(building.getDisplayName());
    }

    /** A name nobody knows (a building of another kind) stays as it is. */
    public static Component of(String english) {
        Matcher house = HOUSE.matcher(english);
        if (house.matches()) {
            return switch (house.group(1)) {
                case "2" -> Tr.c("building.dynamicvillages.2_bed_house", "2 Bed House");
                case "4" -> Tr.c("building.dynamicvillages.4_bed_house", "4 Bed House");
                case "6" -> Tr.c("building.dynamicvillages.6_bed_house", "6 Bed House");
                default -> Tr.c("building.dynamicvillages.n_bed_house", "%s Bed House", house.group(1));
            };
        }
        return switch (english) {
            case "Storage" -> Tr.c("building.dynamicvillages.storage", "Storage");
            case "Merchant Stall" -> Tr.c("building.dynamicvillages.stall", "Merchant Stall");
            default -> Component.translatableWithFallback(
                    "building.dynamicvillages." + english.toLowerCase(Locale.ROOT).replace(' ', '_'), english);
        };
    }
}
