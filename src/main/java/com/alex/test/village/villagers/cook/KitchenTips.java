package com.alex.test.village.villagers.cook;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Which of a kitchen's "and if there were a smoker, eggs, a second cook?" the player is told
 * ({@link KitchenMenu}). No Minecraft types.
 */
public final class KitchenTips {

    /**
     * One change. {@code score}: how well the village would eat with it ({@link KitchenOutlook#score});
     * {@code about}: what it is about, so no two tips say the same.
     */
    public record Idea<T>(T tip, double score, Set<?> about) {}

    private KitchenTips() {}

    /**
     * The up to {@code most} changes that help most, best first; of two alike the first one listed.
     * Only those that make it better than {@code now} by more than {@code worth}, and none that is
     * partly about the same thing as a better one ("eggs" after "eggs and milk").
     */
    public static <T> List<T> pick(double now, double worth, int most, List<Idea<T>> ideas) {
        List<Idea<T>> best = new ArrayList<>(ideas);
        best.removeIf(idea -> idea.score() <= now + worth);
        // Stable: ideas alike stay in the order they came.
        best.sort(Comparator.comparingDouble((Idea<T> idea) -> idea.score()).reversed());
        List<T> tips = new ArrayList<>();
        Set<Object> said = new HashSet<>();
        for (Idea<T> idea : best) {
            if (tips.size() >= most) break;
            if (idea.about().stream().anyMatch(said::contains)) continue;
            said.addAll(idea.about());
            tips.add(idea.tip());
        }
        return tips;
    }
}
