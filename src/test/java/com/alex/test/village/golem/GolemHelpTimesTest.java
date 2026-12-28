package com.alex.test.village.golem;

import com.alex.test.animation.VillagerAnimationState;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class GolemHelpTimesTest {

    @Test
    void aHelperComesAtAQuarterHalfAndThreeQuarters() {
        assertFalse(GolemHelpTimes.isTimeFor(0, 24, 100));
        assertTrue(GolemHelpTimes.isTimeFor(0, 25, 100));
        assertFalse(GolemHelpTimes.isTimeFor(1, 49, 100));
        assertTrue(GolemHelpTimes.isTimeFor(1, 50, 100));
        assertFalse(GolemHelpTimes.isTimeFor(2, 74, 100));
        assertTrue(GolemHelpTimes.isTimeFor(2, 75, 100));
        assertFalse(GolemHelpTimes.isTimeFor(3, 99, 100));
    }

    /** One that nobody has helped with waits even when it is carved; one that got its help does not ask for more then. */
    @Test
    void aCarvedStatueOnlyWaitsForTheFirstVisit() {
        assertTrue(GolemHelpTimes.isTimeFor(0, 100, 100));
        assertFalse(GolemHelpTimes.isTimeFor(1, 100, 100));
        assertFalse(GolemHelpTimes.isTimeFor(2, 100, 100));
    }

    @Test
    void theRoundIsTheClipsLength() {
        for (VillagerAnimationState state : VillagerAnimationState.values())
            if (state.getId() >= 620 && state.getId() <= 628 && state.getId() != 624 && state.getId() != 625) assertEquals(GolemHelpTimes.ROUND, VillagerAnimationState.cycleTicks(state), state.toString());
    }

    /** The hammer is heard when it lands: the blows stand in the Blacksmith's baked track. */
    @Test
    void theHammerIsHeardWhenItLands() throws IOException {
        String track = Files.readString(Path.of("src/main/resources/assets/towntopia/sculptor_props/help_smith.json"));
        int from = track.indexOf("\"blows\"");
        assertTrue(from >= 0, "no blows in the track");
        List<Integer> hits = new ArrayList<>();
        Matcher blow = Pattern.compile("\\G[\\s,]*\\[([\\d.]+),[^]]*]").matcher(track.substring(track.indexOf('[', from) + 1));
        while (blow.find()) hits.add((int) Math.round(Double.parseDouble(blow.group(1)) * 20 + 1e-6));
        assertEquals(GolemHelpTimes.SMITH_HITS.length, hits.size());
        for (int i = 0; i < hits.size(); i++) assertTrue(Math.abs(hits.get(i) - GolemHelpTimes.SMITH_HITS[i]) <= 1, "hit " + i + " at " + hits.get(i));
    }
}
