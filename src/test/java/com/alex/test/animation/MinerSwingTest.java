package com.alex.test.animation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** The miner's swing against the count that breaks the block: many hits, the last one inside the block's time, one block running into the next. */
class MinerSwingTest {

    /** Ticks a block takes, its swing's pace (MinerBalance) and the hits: netherite with Efficiency V, netherite, diamond, iron, stone, wood. */
    private static final int[] BLOCK = {46, 57, 104, 154, 206, 260}, HITS = {4, 4, 7, 10, 13, 16};
    private static final float[] PACE = {1.4f, 1.085f, 1.073f, 1.048f, 1.024f, 1.0f};

    @Test
    void aBlockTakesManyHitsAndMoreWithAWorsePickaxe() {
        for (int i = 0; i < BLOCK.length; i++) assertEquals(HITS[i], MinerSwing.hits(BLOCK[i], PACE[i]), BLOCK[i] + " ticks");
        assertTrue(MinerSwing.hits(1, 1f) >= 3);
    }

    @Test
    void theLastHitBreaksTheBlockWithinItsTime() {
        for (int ticks = 40; ticks <= 300; ticks++) {
            for (float pace : PACE) {
                int hits = MinerSwing.hits(ticks, pace);
                float speed = MinerSwing.speed(ticks, hits);
                assertTrue( speed > 0.8f && speed < 1.6f, ticks + " ticks at " + pace + ": speed " + speed);
                int before = 0;
                for (int hit = 1; hit <= hits; hit++) {
                    int at = MinerSwing.hitTick(hit, speed);
                    assertTrue(at > before && at <= ticks, ticks + " ticks: hit " + hit + " of " + hits + " at " + at);
                    before = at;
                }
            }
        }
    }

    @Test
    void theNextBlockCarriesOnWithTheSwingWhereTheLastLeftIt() {
        for (int i = 0; i < BLOCK.length; i++) {
            int hits = MinerSwing.hits(BLOCK[i], PACE[i]);
            float speed = MinerSwing.speed(BLOCK[i], hits);
            // On screen the swing is one long row of hits; the second block's are counted from its own start.
            for (int hit = 1; hit <= hits; hit++) {
                double onScreen = (VillagerAnimationState.WORK_BLEND_TICKS
                        + (hits + hit - 1) * MinerSwing.TICKS + MinerSwing.HIT_TICK) / (double) speed;
                double counted = BLOCK[i] + 1 + MinerSwing.hitTick(hit, speed);
                assertTrue(counted > onScreen && counted < onScreen + 2.01, "hit " + hit + ": " + (counted - onScreen));
            }
        }
    }

    @Test
    void theClipIsAsLongAsTheGameThinks() throws Exception {
        String file = Files.readString(Path.of("src/main/resources/assets/towntopia").resolve("geckolib/animations/" + MinerSwing.FILE + ".animation.json"));
        String clip = file.substring(file.indexOf("\"" + MinerSwing.CLIP + "\""));
        String length = clip.substring(clip.indexOf("\"animation_length\":") + 19).trim().split("[,\\s]")[0];
        assertEquals(MinerSwing.TICKS / 20.0, Double.parseDouble(length), 1e-6);
        assertTrue(clip.contains("\"loop\": true"));
    }
}
