package com.alex.test.village.brain;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * When a villager's trouble is worth a line in its diary book
 * (docs/features/village-life/2026-12-28-honest-diary.plan.md round 2). It is shown the villager every 2 seconds with the
 * reason it has now ({@link WorkTrouble#why}) and answers with the lines to write:
 * <ul>
 *   <li>{@code WHY reason days}: the trouble has lasted about an hour of the day without a break, or {@link #IN_ALL} on and
 *       off (no bed: also when it lies down outside).
 *       {@code days} counts this page and the pages in a row before it on which the trouble was still there when its
 *       workday ended.</li>
 *   <li>{@code SORTED reason}: a trouble on this page is over, and there is something to show for it: what it lacked for its
 *       work is there again, it has eaten, it feels better, it lies in a bed (that also ends yesterday's night outside). That
 *       a reason is merely not shown proves nothing: a missing bed only shows at night, and a farmer without a hoe has
 *       nothing to say about it while there is something to harvest.</li>
 * </ul>
 * One a villager, plain Java. Times are the game's running clock, so a trouble is noticed also while the time of day stands
 * still. Never changes what the villager does.
 */
final class DiaryTrouble {

    /** What a reason is about, and so what shows that it is over. WAIT = nothing is wrong; QUIET = no line for it. */
    enum Kind { WORK, FOOD, BED, MOOD, WAIT, QUIET }

    enum Rest { AWAKE, IN_BED, OUTSIDE,
        /** Where a Cleric put it to bed: a bed for the night, but none of its own. */
        SICK_BED }

    /**
     * The villager now. {@code mended}: asked with the name of a WORK reason, whether what is seen now proves that it is over.
     * {@code onDuty}: its workday is on; always true for who works by night.
     */
    record Look(long now, long page, String reason, Kind kind, Predicate<String> mended, boolean fed, boolean content,
                boolean onDuty, Rest rest) {}

    /** A line to write, for something that began {@code ago} ticks ago; {@code days} is 0 for SORTED. */
    record Line(long ago, String kind, String reason, int days) {}

    /** About an hour of the day. */
    static final long HOUR = 1_000L;
    /** On and off for this long in all is worth a line too, so that no real trouble goes missing. */
    static final long IN_ALL = 3 * HOUR;
    /** Gone for no longer than this, it is the same trouble going on. */
    static final long GAP = 200L;

    /** The name of the missing bed among the reasons. */
    static final String NO_BED = "NO_BED";

    private static final long NEVER = -2L;

    private static final class Run {
        final Kind kind;
        /** Since when it has lasted without a break, and when it was last seen. */
        long since = NEVER, last = NEVER;
        /** The {@link #since} its last line was written for. */
        long told = NEVER;
        /** How long it was seen on this page since its last line, breaks left out. */
        long seen;
        /** Since when there is something to show that it is over. */
        long better = NEVER;
        /** It has a line on this page that no SORTED line followed. */
        boolean open;
        boolean toldToday, thereAtEnd;
        /** The last page it was still there at the end of the workday, and how many pages in a row. */
        long dayPage = NEVER;
        int days;

        Run(Kind kind) { this.kind = kind; }
    }

    private final Map<String, Run> runs = new LinkedHashMap<>();
    private long page = NEVER, lastAwake = NEVER;
    private boolean wasOnDuty, workdayOver;
    private Rest rest = Rest.AWAKE;

    List<Line> look(Look look) {
        List<Line> lines = new ArrayList<>(2);
        if (look.page() != page) turnPage(look.page());
        if (look.rest() != Rest.AWAKE) {
            if (look.rest() == Rest.OUTSIDE && rest != Rest.OUTSIDE) liesOutside(look, lines);
            if (look.rest() == Rest.IN_BED && rest != Rest.IN_BED) liesInBed(lines);
            if (look.rest() == Rest.SICK_BED && rest != Rest.SICK_BED) liesInSickBed();
            rest = look.rest();
            return lines;
        }
        rest = Rest.AWAKE;
        lastAwake = look.now();

        Run now = null;
        if (look.kind() != Kind.QUIET) {
            now = runs.computeIfAbsent(look.reason(), reason -> new Run(look.kind()));
            if (now.since == NEVER || look.now() < now.last || look.now() - now.last > GAP) now.since = look.now();
            else now.seen += look.now() - now.last;
            now.last = look.now();
            now.better = NEVER;
            if (now.told != now.since && (look.now() - now.since >= HOUR || now.seen >= IN_ALL)) tell(look.now(), look.reason(), now, lines);
        }
        for (Map.Entry<String, Run> entry : runs.entrySet()) {
            Run run = entry.getValue();
            if (run == now || !run.open) continue;
            boolean better = switch (run.kind) {
                // Another trouble may only be hiding this one.
                case WORK -> run.better != NEVER || (now == null || now.kind == Kind.WAIT) && look.mended().test(entry.getKey());
                case FOOD -> look.fed();
                case MOOD -> look.content();
                default -> false;
            };
            if (!better) run.better = NEVER;
            else if (run.better == NEVER) run.better = look.now();
            // Again: while another trouble shows, this one may be back behind it.
            boolean seen = run.kind != Kind.WORK || now == null || now.kind == Kind.WAIT;
            if (better && seen && look.now() - run.last >= HOUR) {
                lines.add(new Line(look.now() - run.better, "SORTED", entry.getKey(), 0));
                run.open = false;
            }
        }
        if (wasOnDuty && !look.onDuty() && !workdayOver) workdayEnds(look.now());
        wasOnDuty = look.onDuty();
        return lines;
    }

    private void tell(long now, String reason, Run run, List<Line> lines) {
        run.told = run.since;
        run.seen = 0L;
        run.toldToday = true;
        run.open = run.kind != Kind.WAIT;
        lines.add(new Line(now - run.since, "WHY", reason, run.dayPage == page - 1 ? run.days + 1 : 1));
    }

    /** Asleep without a bed: that settles it, however short it looked for one, and also when another trouble hid it. */
    private void liesOutside(Look look, List<Line> lines) {
        Run bed = runs.computeIfAbsent(NO_BED, reason -> new Run(Kind.BED));
        if (bed.since == NEVER || look.now() < bed.last || look.now() - bed.last > HOUR) bed.since = look.now();
        bed.last = look.now();
        if (bed.told != bed.since) tell(look.now(), NO_BED, bed, lines);
        bed.thereAtEnd = true;
    }

    private void liesInBed(List<Line> lines) {
        Run bed = runs.get(NO_BED);
        if (bed == null) return;
        if (bed.open || bed.dayPage == page - 1) lines.add(new Line(0L, "SORTED", NO_BED, 0));
        bed.open = bed.thereAtEnd = false;
        bed.dayPage = NEVER;
    }

    /** A Cleric put it to bed: that is no bed of its own, so one more day without one, and nothing to be glad about yet. */
    private void liesInSickBed() {
        Run bed = runs.get(NO_BED);
        if (bed == null || !bed.toldToday && bed.dayPage != page - 1) return;
        bed.toldToday = bed.thereAtEnd = true;
    }

    private void workdayEnds(long now) {
        workdayOver = true;
        for (Run run : runs.values()) {
            if (run.kind == Kind.BED || run.since == NEVER) continue;
            run.thereAtEnd = run.better == NEVER && now >= run.last && now - run.last <= HOUR;
        }
    }

    /** What lasts into the new day starts its hour again there; the days in a row are kept. */
    private void turnPage(long next) {
        if (!workdayOver) workdayEnds(lastAwake);
        for (Run run : runs.values()) {
            if (run.toldToday && run.thereAtEnd) {
                run.days = run.dayPage == page - 1 ? Math.min(99, run.days + 1) : 1;
                run.dayPage = page;
            }
            run.since = run.last = run.told = run.better = NEVER;
            run.seen = 0L;
            run.open = run.toldToday = run.thereAtEnd = false;
        }
        runs.values().removeIf(run -> run.dayPage != next - 1);
        page = next;
        wasOnDuty = workdayOver = false;
    }

    /** It has another job: what kept it from the old one is neither there nor sorted. */
    void newJob() {
        runs.values().removeIf(run -> run.kind == Kind.WORK || run.kind == Kind.WAIT);
    }

    // ---------------------------------------------------------------------
    // Kept on the villager
    // ---------------------------------------------------------------------

    /** As one text; empty when there is nothing to remember. */
    String save() {
        if (runs.isEmpty()) return "";
        StringBuilder out = new StringBuilder();
        out.append(page).append(',').append(lastAwake).append(',').append(wasOnDuty).append(',').append(workdayOver)
                .append(',').append(rest);
        runs.forEach((reason, run) -> out.append(';').append(reason).append(',').append(run.kind)
                .append(',').append(run.since).append(',').append(run.last).append(',').append(run.told).append(',').append(run.better)
                .append(',').append(run.open).append(',').append(run.toldToday).append(',').append(run.thereAtEnd)
                .append(',').append(run.dayPage).append(',').append(run.days).append(',').append(run.seen));
        return out.toString();
    }

    /** What {@link #save} wrote; anything it cannot read starts afresh. */
    static DiaryTrouble load(String text) {
        DiaryTrouble trouble = new DiaryTrouble();
        if (text == null || text.isEmpty()) return trouble;
        try {
            String[] parts = text.split(";");
            String[] own = parts[0].split(",");
            trouble.page = Long.parseLong(own[0]);
            trouble.lastAwake = Long.parseLong(own[1]);
            trouble.wasOnDuty = Boolean.parseBoolean(own[2]);
            trouble.workdayOver = Boolean.parseBoolean(own[3]);
            trouble.rest = Rest.valueOf(own[4]);
            for (int i = 1; i < parts.length; i++) {
                String[] of = parts[i].split(",");
                Run run = new Run(Kind.valueOf(of[1]));
                run.since = Long.parseLong(of[2]);
                run.last = Long.parseLong(of[3]);
                run.told = Long.parseLong(of[4]);
                run.better = Long.parseLong(of[5]);
                run.open = Boolean.parseBoolean(of[6]);
                run.toldToday = Boolean.parseBoolean(of[7]);
                run.thereAtEnd = Boolean.parseBoolean(of[8]);
                run.dayPage = Long.parseLong(of[9]);
                run.days = Integer.parseInt(of[10]);
                run.seen = Long.parseLong(of[11]);
                trouble.runs.put(of[0], run);
            }
            return trouble;
        } catch (RuntimeException broken) {
            return new DiaryTrouble();
        }
    }
}
