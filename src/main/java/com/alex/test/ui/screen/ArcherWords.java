package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.ui.screen.WorkRoomScreen.Work;
import com.alex.test.ui.screen.WorkRoomScreen.Worker;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.villagers.archer.behavior.ArcherRoster.Archer;
import com.alex.test.village.villagers.archer.behavior.ArcherRoster.Doing;
import com.alex.test.village.villagers.archer.behavior.ArcherRoster.Hold;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** An archer's card in the windows of the Archery Range and the Watchtower (12-28): what it does now, its bow and its arrows. */
final class ArcherWords {
    private ArcherWords() {}

    /** {@code target}: the number of the target it is at, 0 for none. {@code range}: in the range's window, where what keeps it from practising is told. */
    static Worker worker(Archer one, int target, boolean range) {
        boolean bare = isBare(one);
        List<Work> kit = new ArrayList<>();
        if (one.bow()) kit.add(new Work(Items.BOW, 1, false, false, false, List.of(Items.BOW.getDescription())));
        if (one.arrows() > 0) {
            boolean few = range && one.hold() == Hold.FEW_ARROWS;
            List<Component> words = new ArrayList<>(List.of(Component.literal(Items.ARROW.getDescription().getString() + " x" + one.arrows())));
            if (few) words.addAll(fewWords(one));
            kit.add(new Work(Items.ARROW, one.arrows(), false, few, false, words));
        }
        int ink = one.doing() == Doing.FAR ? StorageUi.MUTED : bare ? StorageUi.GOLD
                : WorkRoomScreen.inkOf(isAtWork(one), one.doing() == Doing.ASLEEP, one.reason());
        return new Worker(one.entityId(), one.name(), one.level(), one.inside(), doing(one, target, range), ink, tip(one, target, range), kit);
    }

    /** Those busy here, then others who are here, then those on the way, then the rest; each lot by name, as they come. */
    static Stream<Archer> busyFirst(List<Archer> archers) {
        return archers.stream().sorted(Comparator.comparingInt(one -> one.inside() ? one.place() != null ? 0 : 1 : one.place() != null ? 2 : 3));
    }

    /** Stands here, but does something else than its job: a chat, a bite to eat. */
    static boolean isOnBreakHere(Archer one) {
        return one.inside() && one.doing() == Doing.BREAK && one.reason() == WorkReason.NONE && !isBare(one);
    }

    static boolean isAtWork(Archer one) {
        return switch (one.doing()) {
            case PRACTISING, COMING, WATCHING, CLIMBING, ELSEWHERE, OTHER_TOWER, FIGHTING, MAKING, ON_DUTY -> true;
            case ASLEEP, BREAK, FAR -> false;
        };
    }

    /** Has nothing to shoot with, and is not busy with something that says more. */
    private static boolean isBare(Archer one) {
        return !one.mage() && (one.doing() == Doing.ON_DUTY || one.doing() == Doing.BREAK) && (!one.bow() || one.arrows() == 0);
    }

    static String doing(Archer one, int target, boolean range) {
        if (isBare(one)) {
            return one.bow() ? Tr.s("screen.dynamicvillages.archer.no_arrows", "Has no arrows") : Tr.s("screen.dynamicvillages.archer.no_bow", "Has no bow");
        }
        return switch (one.doing()) {
            case PRACTISING -> Tr.s("screen.dynamicvillages.archer.practising", "Practising at target %s", target);
            case COMING -> Tr.s("screen.dynamicvillages.archer.coming", "Going to target %s", target);
            case WATCHING -> Tr.s("screen.dynamicvillages.archer.watching", "On watch up here");
            case CLIMBING -> Tr.s("screen.dynamicvillages.archer.climbing", "On duty here, not up now");
            case ELSEWHERE -> Tr.s("screen.dynamicvillages.archer.elsewhere", "At target practice");
            case OTHER_TOWER -> range ? Tr.s("screen.dynamicvillages.archer.tower", "On watch on a tower")
                    : Tr.s("screen.dynamicvillages.archer.other_tower", "On another tower");
            case FIGHTING -> Tr.s("screen.dynamicvillages.archer.fighting", "In a fight");
            case MAKING -> Tr.s("screen.dynamicvillages.archer.making", "Making arrows or a bow");
            case ON_DUTY -> Tr.s("screen.dynamicvillages.archer.duty", "Guarding the village");
            case ASLEEP -> Tr.s("screen.dynamicvillages.kitchen.cook.asleep", "Asleep");
            case FAR -> Tr.s("screen.dynamicvillages.kitchen.row.unseen", "Too far away to see");
            case BREAK -> isOnBreakHere(one) ? Tr.s("screen.dynamicvillages.archer.break_here", "Having a break here")
                    : one.reason() == WorkReason.NONE ? Tr.s("screen.dynamicvillages.kitchen.cook.break", "Not at work now")
                    : WorkReasonText.title(one.reason(), job(one));
        };
    }

    private static Profession job(Archer one) { return one.mage() ? Profession.MAGE : Profession.ARCHER; }

    private static List<Component> tip(Archer one, int target, boolean range) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(one.name()));
        boolean idle = one.doing() == Doing.BREAK && !isBare(one);
        lines.add(Component.literal(doing(one, target, range)).withColor(isBare(one) ? StorageUi.GOLD : isAtWork(one) ? StorageUi.ACCENT
                : idle ? WorkReasonText.colour(one.reason()) : StorageUi.MUTED));
        if (one.mage()) lines.addAll(Tr.lines("screen.dynamicvillages.archer.mage", "A mage: practises its magic\nat the targets."));
        if (idle && one.reason() != WorkReason.NONE) lines.addAll(WorkReasonText.fix(one.reason(), job(one)));
        if (!range) return lines;
        switch (one.hold()) {
            case NONE -> {}
            case OFF -> lines.addAll(Tr.lines("screen.dynamicvillages.archer.hold.off", "Practising is switched off\nin its settings."));
            case NO_BOW -> lines.addAll(Tr.lines("screen.dynamicvillages.archer.hold.bow", "Without a bow it can't practise."));
            case FEW_ARROWS -> lines.addAll(fewWords(one));
            case WORN_BOW -> lines.addAll(Tr.lines("screen.dynamicvillages.archer.hold.worn", "Its bow is nearly worn out, so it\nis kept for real fights."));
        }
        return lines;
    }

    private static List<Component> fewWords(Archer one) {
        return Tr.lines("screen.dynamicvillages.archer.hold.arrows", "It practises once it carries\n%s arrows. The rest it keeps\nfor real fights.", one.needs());
    }
}
