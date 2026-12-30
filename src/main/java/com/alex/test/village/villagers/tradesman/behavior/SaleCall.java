package com.alex.test.village.villagers.tradesman.behavior;

import javax.annotation.Nullable;
import java.util.Set;

/**
 * Whether {@code /villager tradesman sale} may take a Tradesman away from what he does now. As a new job token may
 * ({@code VillagerBrain.tryStartWorkImmediately}), and not out of a hiding place or a snack before work either. No
 * Minecraft classes, so the JUnit tests can reach it.
 */
final class SaleCall {

    /** What he does for himself, by {@code Activity.name()}. */
    private static final Set<String> FOR_HIMSELF = Set.of("flee", "shelter", "eat", "pre_task_hunger", "sleep", "go_home", "sick_bed", "toller_guard", "wake_called", "ring_out");

    private SaleCall() {}

    /** {@code doing}: the name of his activity, null for none; {@code hungry}: he would stop for a meal anyway. */
    static boolean may(@Nullable String doing, boolean hungry, boolean asleep) {
        return !hungry && !asleep && (doing == null || !FOR_HIMSELF.contains(doing) && !doing.startsWith("fetch_"));
    }
}
