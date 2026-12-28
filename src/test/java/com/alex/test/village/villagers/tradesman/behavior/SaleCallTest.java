package com.alex.test.village.villagers.tradesman.behavior;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The command for a sale leaves him his meal, his bed and his hiding place. */
class SaleCallTest {

    private static final Path BRAIN = Path.of("src/main/java/com/alex/test/village/brain");

    @Test
    void notFromAMealABedOrAHidingPlace() {
        for (String doing : List.of("flee", "shelter", "eat", "pre_task_hunger", "sleep", "go_home", "sick_bed", "fetch_food"))
            assertFalse(SaleCall.may(doing, false, false), doing);
        assertFalse(SaleCall.may("wander", true, false), "hungry");
        assertFalse(SaleCall.may(null, false, true), "asleep");
    }

    @Test
    void fromAnythingElse() {
        assertTrue(SaleCall.may(null, false, false));
        for (String doing : List.of("wander", "socialize", "converse", "leisure")) assertTrue(SaleCall.may(doing, false, false), doing);
    }

    /** Whatever a new job does not interrupt, the command does not either: read from the brain's own list and the names there. */
    @Test
    void asTheBrainHasItForANewJob() throws IOException {
        String brain = Files.readString(BRAIN.resolve("VillagerBrain.java"));
        int from = brain.indexOf("public boolean tryStartWorkImmediately(");
        String list = brain.substring(from, brain.indexOf("return false;", brain.indexOf("if (!shouldWorkNow", from)));
        Matcher kept = Pattern.compile("current instanceof (\\w+)").matcher(list);
        int found = 0;
        while (kept.find()) {
            String activity = kept.group(1);
            if (activity.equals("WorkActivity")) continue;                      // at work already: the command says so
            String code = Files.readString(BRAIN.resolve(activity + ".java"));
            if (activity.equals("FetchFromStorageActivity")) code = Files.readString(BRAIN.resolve("FetchFoodActivity.java"));
            else code = code.substring(code.indexOf("public String name()"), code.indexOf(";", code.indexOf("public String name()")));
            Matcher name = Pattern.compile("\"([a-z_]+)\"").matcher(code);
            assertTrue(name.find(), activity + " has no name");
            do assertFalse(SaleCall.may(name.group(1), false, false), activity + " " + name.group(1));
            while (!activity.equals("FetchFromStorageActivity") && name.find());
            found++;
        }
        assertTrue(found >= 4, "the brain's list is not where it was: " + list);
        assertTrue(list.contains("isLow(needs)"), "a hungry one");
    }
}
