package com.alex.test.village.letters;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;

/**
 * One village's letters, invitations and open jobs: all the rules, no Minecraft, so they are unit tested
 * ({@code VillageLettersTest}). {@link LettersData} saves it, {@link LettersClock} feeds it.
 */
public final class VillageLetters {

    public static final int MOST_LETTERS = 3;
    public static final int MOST_INVITED = 3;
    /** Somebody who died on the way: another letter from them this many days later. */
    public static final int DAYS_AFTER_DEATH = 4;

    /** Why a job is open here. PAID is the only one that is not also "met". */
    public enum Why { HAD, MET, PAID }

    /** An open invitation: which wishes were met so far, as bits by place in {@link Newcomer#wishes()}. */
    public static final class Invitation {
        int met;
        /** The village day they set out for; -1 while something is still missing. */
        long comesOn = -1L;

        public int metBits() { return met; }
        public long comesOn() { return comesOn; }
    }

    final EnumMap<Newcomer, Why> open = new EnumMap<>(Newcomer.class);
    final EnumSet<Newcomer> letters = EnumSet.noneOf(Newcomer.class);
    final EnumMap<Newcomer, Invitation> invited = new EnumMap<>(Newcomer.class);
    /** Not to write again before this day. */
    final EnumMap<Newcomer, Long> quietUntil = new EnumMap<>(Newcomer.class);
    /** The first day a new letter may hang; a place freed today is filled tomorrow. */
    long nextLetterDay;
    boolean boardTaken;
    /** The jobs whose tokens hang on the board, by Profession name, in the order they were pinned. */
    final List<String> pins = new ArrayList<>();
    /** The nomads who put their name under them. */
    final Set<UUID> signed = new LinkedHashSet<>();
    /** Where boards of this village stand (their bottom right part), packed; checked against the world when used. */
    final Set<Long> boards = new LinkedHashSet<>();
    /** Who walks around here right now, still a visitor. */
    final EnumMap<Newcomer, UUID> visiting = new EnumMap<>(Newcomer.class);
    /** The last day somebody came: they take the place of that morning's nomads. */
    long lastArrivalDay = -1L;

    // --- jobs -------------------------------------------------------------------------------------------------------

    public boolean isOpen(Newcomer who) { return open.containsKey(who); }

    @Nullable
    public Why whyOpen(Newcomer who) { return open.get(who); }

    public boolean hasMet(Newcomer who) {
        Why why = open.get(who);
        return why == Why.HAD || why == Why.MET;
    }

    public int metCount() {
        int count = 0;
        for (Newcomer who : Newcomer.values()) if (hasMet(who)) count++;
        return count;
    }

    /** Opens the job for good. Meeting somebody after paying for their job still counts as meeting them. */
    public boolean open(Newcomer who, Why why) {
        Why before = open.get(who);
        if (before == why || before != null && (before != Why.PAID || why == Why.PAID)) return false;
        open.put(who, why);
        if (why != Why.PAID) {
            letters.remove(who);
            invited.remove(who);
        }
        return true;
    }

    // --- letters ----------------------------------------------------------------------------------------------------

    public Set<Newcomer> letters() { return Set.copyOf(letters); }

    public Map<Newcomer, Invitation> invitations() { return Map.copyOf(invited); }

    @Nullable
    public Invitation invitation(Newcomer who) { return invited.get(who); }

    public boolean canInvite(Newcomer who) {
        return !hasMet(who) && !invited.containsKey(who) && invited.size() < MOST_INVITED;
    }

    /** Answering a letter and writing first are the same thing. A letter that hung stays up until they arrive. */
    public boolean invite(Newcomer who, VillageFacts facts, boolean known) {
        if (!canInvite(who)) return false;
        invited.put(who, new Invitation());
        look(who, facts, known);
        return true;
    }

    public boolean cancel(Newcomer who) { return !visiting.containsKey(who) && invited.remove(who) != null; }

    /**
     * Once a morning: one new letter when there is room, from whoever the village is closest to ready for. Null when
     * nobody wrote.
     */
    @Nullable
    public Newcomer morning(long day, VillageFacts facts, Collection<Newcomer> known) {
        if (letters.size() >= MOST_LETTERS || day < nextLetterDay) return null;
        Newcomer best = null;
        double bestShare = -1.0;
        for (Newcomer who : Newcomer.values()) {
            if (hasMet(who) || letters.contains(who) || invited.containsKey(who)
                    || day < quietUntil.getOrDefault(who, Long.MIN_VALUE)) continue;
            double share = readiness(who, facts, known.contains(who));
            if (share > bestShare) {
                bestShare = share;
                best = who;
            }
        }
        if (best == null) return null;
        letters.add(best);
        nextLetterDay = day + 1;
        return best;
    }

    /** A letter from this very person (a command); false without room for it. */
    public boolean hang(Newcomer who) {
        return letters.size() < MOST_LETTERS && !hasMet(who) && letters.add(who);
    }

    /** From 0 (nothing they ask for is here) to 1 (they could come tomorrow). */
    static double readiness(Newcomer who, VillageFacts facts, boolean known) {
        double sum = 0;
        int count = 0;
        for (Wish asked : who.wishes()) {
            if (known && !who.asksKnownOwner(asked)) continue;
            Wish wish = asked.in(facts);
            sum += wish.have(facts) / (double) wish.need();
            count++;
        }
        return count == 0 ? 1 : sum / count;
    }

    // --- invitations ------------------------------------------------------------------------------------------------

    /** Ticks off what is there now. Returns the wishes met for the first time, as bits. */
    public int look(Newcomer who, VillageFacts facts, boolean known) {
        Invitation invitation = invited.get(who);
        if (invitation == null) return 0;
        int before = invitation.met;
        int now = 0;
        List<Wish> wishes = who.wishes();
        for (int i = 0; i < wishes.size(); i++) {
            Wish asked = wishes.get(i);
            boolean waived = known && !who.asksKnownOwner(asked);
            boolean kept = asked.staysMet() && (before & 1 << i) != 0;
            if (waived || kept || asked.in(facts).metBy(facts)) now |= 1 << i;
        }
        invitation.met = now;
        if (now != all(who)) invitation.comesOn = -1L;
        return now & ~before;
    }

    static int all(Newcomer who) { return (1 << who.wishes().size()) - 1; }

    public boolean ready(Newcomer who) {
        Invitation invitation = invited.get(who);
        return invitation != null && invitation.met == all(who);
    }

    /** Everything is there: they come tomorrow. True the first time only. */
    public boolean setOut(Newcomer who, long today) {
        if (!ready(who) || invited.get(who).comesOn >= 0) return false;
        invited.get(who).comesOn = today + 1;
        return true;
    }

    /** Who should walk in today: one at a time, the one who has waited longest. */
    @Nullable
    public Newcomer dueOn(long day) {
        Newcomer first = null;
        for (var each : invited.entrySet()) {
            long comes = each.getValue().comesOn;
            if (comes < 0 || comes > day || !ready(each.getKey()) || visiting.containsKey(each.getKey())) continue;
            if (first == null || comes < invited.get(first).comesOn) first = each.getKey();
        }
        return first;
    }

    /** Their entity while they are here; null otherwise. */
    @Nullable
    public UUID visitor(Newcomer who) { return visiting.get(who); }

    public boolean isVisiting(Newcomer who) { return visiting.containsKey(who); }

    public boolean isVisitor(UUID entity) { return visiting.containsValue(entity); }

    public void arrived(Newcomer who, UUID entity, long day) {
        visiting.put(who, entity);
        lastArrivalDay = day;
    }

    /**
     * Whether this morning belongs to a newcomer, so no nomads come. Only the first two mornings: somebody who cannot get
     * here (a long raid, no way in) must not keep the nomads out for ever.
     */
    public boolean takesMorning(long day) {
        if (lastArrivalDay == day) return true;
        Newcomer due = dueOn(day);
        return due != null && day - invited.get(due).comesOn <= 1;
    }

    /**
     * The visitor is gone from the world: hired, moved on, dead, or lost while nobody was near. Dead before the job was
     * open: they write again later. Lost: they simply set out again tomorrow. Null when it was no newcomer.
     */
    @Nullable
    public Newcomer visitEnded(UUID entity, long day, boolean died) {
        Newcomer who = null;
        for (var each : visiting.entrySet()) if (each.getValue().equals(entity)) who = each.getKey();
        if (who == null) return null;
        visiting.remove(who);
        if (hasMet(who)) return who;
        if (died) lostOnTheWay(who, day);
        else if (invited.containsKey(who)) invited.get(who).comesOn = day + 1;
        return who;
    }

    /** Whether a new letter may hang today. */
    public boolean letterDue(long day) { return letters.size() < MOST_LETTERS && day >= nextLetterDay; }

    /** The very first letter does not wait for a morning: a board that was just put up is not empty. */
    public boolean neverWritten() { return nextLetterDay == 0; }

    /** Whoever wrote it takes it off the board: its place is free from tomorrow. */
    public void letterTakenDown(Newcomer who, long day) {
        if (letters.remove(who)) nextLetterDay = Math.max(nextLetterDay, day + 1);
    }

    /** Of the people not met, invited or here yet, the one this village is closest to ready for; null when there is nobody left. */
    @Nullable
    public Newcomer nextToMeet(VillageFacts facts, Collection<Newcomer> known) {
        Newcomer best = null;
        double bestShare = -1.0;
        for (Newcomer who : Newcomer.values()) {
            double share = hasMet(who) || invited.containsKey(who) || visiting.containsKey(who) ? -1.0 : readiness(who, facts, known.contains(who));
            if (share > bestShare) {
                bestShare = share;
                best = who;
            }
        }
        return best;
    }

    /** They showed what they can do: the job is open, their letter is down, its place is free from tomorrow. */
    public void met(Newcomer who, long day) {
        if (letters.contains(who)) nextLetterDay = Math.max(nextLetterDay, day + 1);
        open(who, Why.MET);
    }

    /** Killed before they could show anything: the invitation is gone, they write again some days later. */
    public void lostOnTheWay(Newcomer who, long day) {
        if (hasMet(who)) return;
        invited.remove(who);
        if (letters.remove(who)) nextLetterDay = Math.max(nextLetterDay, day + 1);
        quietUntil.put(who, day + DAYS_AFTER_DEATH);
    }

    /** Reached once, kept for good. */
    VillageSize size = VillageSize.HAMLET;
    /** Looked at once with everybody there: from now on growing is news. Before, an old world's city is just noted. */
    boolean sizeKnown;

    public VillageSize size() { return size; }

    /** The next size once, when it is reached; null otherwise. A villager who dies later takes nothing back. */
    @Nullable
    public VillageSize grow(int villagers) {
        VillageSize now = VillageSize.of(villagers, metCount());
        if (now.ordinal() <= size.ordinal()) return null;
        size = now;
        return sizeKnown ? now : null;
    }

    // --- hiring at the board -----------------------------------------------------------------------------------------

    public static final int MOST_PINS = 3;

    public List<String> pins() { return List.copyOf(pins); }

    /** One token per job, three at most. */
    public boolean pin(String job) {
        if (pins.size() >= MOST_PINS || pins.contains(job)) return false;
        return pins.add(job);
    }

    public boolean unpin(String job) {
        if (!pins.remove(job)) return false;
        if (pins.isEmpty()) signed.clear();
        return true;
    }

    public boolean hasSigned(UUID nomad) { return signed.contains(nomad); }
}
