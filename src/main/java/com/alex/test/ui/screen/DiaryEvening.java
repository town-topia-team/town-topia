package com.alex.test.ui.screen;

import java.util.List;

/**
 * What became of the evening a villager chose, as far as its page knows
 * (docs/features/village-life/2026-12-28-honest-diary.plan.md round 2): the choice is written when the evening begins,
 * before it has gone anywhere. Plain Java. Entries are the page's, in order of time: {@code ticks TAB KIND TAB args}.
 */
final class DiaryEvening {

    /** GOING = it means to, and nothing says yet that it got there; MISSED = the evening is over and it never did. */
    enum State { GOING, THERE, MISSED }

    private DiaryEvening() {}

    /** For the {@code CHOSE plan reason wanted [THERE]} entry at {@code index}. */
    static State of(List<String> entries, int index) {
        String[] choice = entries.get(index).split("\t");
        String plan = choice.length > 2 ? choice[2] : "";
        // Since round 2 the choice says that a THERE line follows once it is there. Before that, the best there is: the line
        // that it set out, which it did not always finish.
        boolean told = choice.length > 5 && choice[5].equals("THERE");
        long since = ticksOf(entries.get(index));
        boolean there = switch (plan) {
            case "TAVERN", "LIBRARY", "VISIT", "HOME" -> false;
            case "BARD" -> !told;
            // An early night is a choice, not a place.
            default -> true;
        };
        for (String entry : entries) {
            String[] part = entry.split("\t");
            if (part.length < 3) continue;
            if (part[1].equals("NOT_THERE") && part[2].equals(plan)) return State.MISSED;
            if (ticksOf(entry) < since) continue;
            // An old book does not say whether the music ever began; who went to bed within half an hour did not play.
            if (plan.equals("BARD") && !told && part[1].equals("DO") && part[2].equals("SLEEP") && ticksOf(entry) - since <= 600L) return State.MISSED;
            there |= switch (part[1]) {
                case "THERE" -> part[2].equals(plan);
                case "DO" -> switch (plan) {
                    case "HOME" -> part[2].equals("EVENING_HOME") || part[2].equals("SLEEP");
                    case "TAVERN" -> !told && part[2].equals("EVENING_TAVERN");
                    case "VISIT" -> !told && part[2].equals("EVENING_VISIT");
                    case "LIBRARY" -> !told && part[2].equals("LIBRARY");
                    default -> false;
                };
                default -> false;
            };
        }
        return there ? State.THERE : State.GOING;
    }

    private static long ticksOf(String entry) {
        int tab = entry.indexOf('\t');
        try {
            return Long.parseLong(tab < 0 ? entry : entry.substring(0, tab));
        } catch (NumberFormatException broken) {
            return 0L;
        }
    }
}
