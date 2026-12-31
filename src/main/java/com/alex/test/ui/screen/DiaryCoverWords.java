package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.village.brain.DiaryRibbons;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;

/**
 * The words inside a diary's cover and on its ribbons (honest diary round 5,
 * docs/features/village-life/2026-12-28-honest-diary.plan.md). What a ribbon says is worked out from the book by
 * {@link DiaryRibbons}; nothing here may say more than the book does.
 */
final class DiaryCoverWords {

    private DiaryCoverWords() {}

    static String belongsTo() {
        return Tr.s("screen.dynamicvillages.diary.cover.belongs", "This book belongs to");
    }

    static String inside() {
        return Tr.s("screen.dynamicvillages.diary.cover.inside", "Inside the cover");
    }

    static String insideTip() {
        return Tr.s("screen.dynamicvillages.diary.cover.inside_tip", "Who wrote this, and the days worth finding again.");
    }

    // The facts on the left.

    static String villageHead() {
        return Tr.s("screen.dynamicvillages.diary.cover.village", "In the village");
    }

    static String firstPageHead() {
        return Tr.s("screen.dynamicvillages.diary.cover.first_page", "The first page");
    }

    /** {@code day}: as the player reads it (from 1); {@code ago}: days since. */
    static String cameHere(boolean born, long day, long ago) {
        if (born) {
            return ago <= 0 ? Tr.s("screen.dynamicvillages.diary.cover.born_today", "Born here today.")
                    : ago == 1 ? Tr.s("screen.dynamicvillages.diary.cover.born_yesterday", "Born here yesterday.")
                    : Tr.s("screen.dynamicvillages.diary.cover.born", "Born here on Day %s, %s days ago.", day, ago);
        }
        return ago <= 0 ? Tr.s("screen.dynamicvillages.diary.cover.came_today", "Came to live here today.")
                : ago == 1 ? Tr.s("screen.dynamicvillages.diary.cover.came_yesterday", "Came to live here yesterday.")
                : Tr.s("screen.dynamicvillages.diary.cover.came", "Came to live here on Day %s, %s days ago.", day, ago);
    }

    static String firstPage(long day, long ago) {
        return ago <= 0 ? Tr.s("screen.dynamicvillages.diary.cover.first_today", "Written today.")
                : ago == 1 ? Tr.s("screen.dynamicvillages.diary.cover.first_yesterday", "Written yesterday.")
                : Tr.s("screen.dynamicvillages.diary.cover.first", "Day %s, %s days ago.", day, ago);
    }

    static String friendHead() {
        return Tr.s("screen.dynamicvillages.diary.cover.friend", "Closest friend");
    }

    static String friend(String name, int talks) {
        return Tr.s("screen.dynamicvillages.diary.cover.friend_talks", "%s, after %s talks.", name, talks);
    }

    static String noFriend() {
        return Tr.s("screen.dynamicvillages.diary.cover.no_friend", "Nobody yet. That takes a few good talks.");
    }

    static String foodHead() {
        return Tr.s("screen.dynamicvillages.diary.cover.food", "Favourite food");
    }

    static String haulHead() {
        return Tr.s("screen.dynamicvillages.diary.cover.haul", "Best haul");
    }

    static String haul(Item item, int count, long day) {
        return Tr.s("screen.dynamicvillages.diary.cover.haul_day", "%s on Day %s.", DiaryNames.amount(item, count), day);
    }

    // The days on the right, and the ribbons.

    static String daysHead() {
        return Tr.s("screen.dynamicvillages.diary.cover.days", "Days to remember");
    }

    static String noDays() {
        return Tr.s("screen.dynamicvillages.diary.cover.no_days",
                "None yet. A big haul, a new home, a gift or a raid gets a ribbon here.");
    }

    static String clickTip() {
        return Tr.s("screen.dynamicvillages.diary.cover.click", "Click to read that day.");
    }

    /** For a narrow page: only the first name, then a shorter and shorter piece of it ({@link #what(String, int)}). */
    static final int[] NAME_LENGTHS = {20, 8, 6, 4};

    /** One special thing of a day, a code of {@link DiaryRibbons}; null for one this version does not know. */
    @Nullable
    static String what(String code) {
        return what(code, Integer.MAX_VALUE);
    }

    /** The same with first names of at most {@code longest} letters ("Barthol. died."). */
    @Nullable
    static String what(String code, int longest) {
        String[] part = code.split("\t");
        // The one at 1 is a player's plain name, or a villager's saved as JSON; a haul has its item there.
        String name = part.length > 1 ? part[1] : null;
        if (name != null && !java.util.Set.of("HAUL", "JOB", "PAGES").contains(part[0])) name = shorter(DiaryPage.nameOf(name), longest);
        return switch (part[0]) {
            case "BORN" -> Tr.s("screen.dynamicvillages.diary.ribbon.born", "I was born.");
            case "CAME" -> Tr.s("screen.dynamicvillages.diary.ribbon.came", "I came to this village.");
            case "FREED" -> name == null ? Tr.s("screen.dynamicvillages.diary.ribbon.freed", "Free at last!")
                    : Tr.s("screen.dynamicvillages.diary.ribbon.freed_by", "%s set me free.", name);
            case "DIED" -> name == null ? null
                    : Tr.s("screen.dynamicvillages.diary.ribbon.died", "%s died.", name);
            case "TAKEN" -> name == null ? null
                    : Tr.s("screen.dynamicvillages.diary.ribbon.taken", "%s was carried off.", name);
            case "BACK" -> name == null ? null : Tr.s("screen.dynamicvillages.diary.ribbon.back", "%s is free again.", name);
            case "SAVED" -> name == null ? null : Tr.s("screen.dynamicvillages.diary.ribbon.saved", "%s got me back up.", name);
            case "JOB" -> {
                Profession job = name == null ? Profession.NONE : Profession.byName(name);
                yield job == Profession.NONE ? null : Tr.s("screen.dynamicvillages.diary.ribbon.job", "New job: %s.", job.shownName());
            }
            case "FRIEND" -> name == null ? null : Tr.s("screen.dynamicvillages.diary.ribbon.friend", "%s became a friend.", name);
            case "PAGES" -> name == null ? null : Tr.s("screen.dynamicvillages.diary.ribbon.pages", "Page %s of this book.", name);
            case "CHILD" -> name == null ? Tr.s("screen.dynamicvillages.diary.ribbon.child", "My child was born.")
                    : Tr.s("screen.dynamicvillages.diary.ribbon.child_name", "My child %s was born.", name);
            case "GREW" -> name == null ? Tr.s("screen.dynamicvillages.diary.ribbon.grew", "I grew up.")
                    : Tr.s("screen.dynamicvillages.diary.ribbon.grew_child", "My child %s grew up.", name);
            case "BED" -> name == null ? Tr.s("screen.dynamicvillages.diary.ribbon.bed", "A bed at last.")
                    : Tr.s("screen.dynamicvillages.diary.ribbon.bed_from", "A bed, from %s.", name);
            case "MOVED" -> Tr.s("screen.dynamicvillages.diary.ribbon.moved", "I moved to another house.");
            case "HAUL" -> {
                Item item = name == null ? null : DiaryPage.itemOf(name);
                yield item == null || part.length < 3 ? null
                        // What it was comes first where the end may be cut off.
                        : longest < Integer.MAX_VALUE ? Tr.s("screen.dynamicvillages.diary.ribbon.haul_short", "%s x%s, my best haul.",
                                item.getDescription().getString(), part[2])
                        : Tr.s("screen.dynamicvillages.diary.ribbon.haul", "My best haul: %s.", DiaryNames.amount(item, DiaryPage.parseInt(part[2])));
            }
            case "GIFT" -> {
                Item item = part.length < 3 ? null : DiaryPage.itemOf(part[2]);
                // Tools and armour come one at a time, food by the handful.
                yield item == null ? null : Tr.s("screen.dynamicvillages.diary.ribbon.gift", "From %s: %s.", name,
                        item.getDefaultMaxStackSize() == 1 ? DiaryNames.a(item) : DiaryNames.some(item));
            }
            case "RAID" -> Tr.s("screen.dynamicvillages.diary.ribbon.raid", "Raiders came.");
            case "RAID_WON" -> Tr.s("screen.dynamicvillages.diary.ribbon.raid_won", "We beat the raiders.");
            case "RAID_LOST" -> Tr.s("screen.dynamicvillages.diary.ribbon.raid_lost", "We lost to the raiders.");
            case "RAID_LEFT" -> Tr.s("screen.dynamicvillages.diary.ribbon.raid_left", "Raiders came, and left.");
            case "BIRTH" -> part.length < 3 ? null : Tr.s("screen.dynamicvillages.diary.ribbon.birth",
                    "A child for %s and %s.", name, shorter(DiaryPage.nameOf(part[2]), longest));
            default -> null;
        };
    }

    private static String shorter(String name, int longest) {
        if (longest == Integer.MAX_VALUE) return name;
        int space = name.indexOf(' ');
        String first = space >= 3 ? name.substring(0, space) : name;
        return first.length() <= longest ? first : first.substring(0, longest - 1).trim() + ".";
    }

    /** The cloth a ribbon is made of. */
    static int colour(DiaryRibbons.Kind kind) {
        return switch (kind) {
            case BORN, CHILD, BIRTH -> 0xFFC97B8E;
            case CAME, GREW -> 0xFF5B7F3A;
            case FREED, BACK -> 0xFF4A86A8;
            case SAVED -> 0xFF4F9A8B;
            case JOB -> 0xFF6B7A8F;
            case FRIEND -> 0xFFA9B040;
            case PAGES -> 0xFF8F8A80;
            case LOSS -> 0xFF45414A;
            case HOME -> 0xFFC06A28;
            case HAUL -> 0xFFD0A02C;
            case GIFT -> 0xFF7E4C96;
            case RAID -> 0xFF9E3030;
        };
    }

    /** What the villager wrote on the inside of its cover: one of these, for life. Nothing here may state a fact. */
    static DiaryWords.W motto() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.motto",
                        "If you found this book, please bring it back. If you read it, please don't laugh.\nPrivate! Except for the parts about food.\n"
                                + "To whoever reads this: I can explain.\nMy days, one page at a time.\nNobody reads this but me. Right?\n"
                                + "Handle with care. There's a lot of me in here.\nA small book about a small life. I like both.\n"
                                + "Please turn the pages gently.\nThe spelling is my own.\nNot for sale. Not even for emeralds."),
                Tr.s("screen.dynamicvillages.diary.w.motto.hard",
                        "Work first, write later.\nA good day's work makes a good page.\nIf there's nothing in here, I was busy."),
                Tr.s("screen.dynamicvillages.diary.w.motto.easy",
                        "Best read lying down.\nShort days, long naps, and this book.\nIf there's nothing in here, I was asleep."),
                Tr.s("screen.dynamicvillages.diary.w.motto.chatty",
                        "Hello, reader! Sit down, this will take a while.\nIf you read this, come and tell me what you think!\nWhat I couldn't tell anybody today is in here. It isn't much."),
                Tr.s("screen.dynamicvillages.diary.w.motto.quiet",
                        "Please don't read this out loud.\nI'd rather write it than say it.\nQuiet, please. Somebody is writing."),
                Tr.s("screen.dynamicvillages.diary.w.motto.quick",
                        "Short pages. I have things to do.\nRead fast. I write fast.\nNo time for a long word up front. Turn the page!"),
                Tr.s("screen.dynamicvillages.diary.w.motto.steady",
                        "One day after the other. That's how it goes.\nNo hurry. A book is patient.\nEvery day gets its page. That's the rule."),
                Tr.s("screen.dynamicvillages.diary.w.motto.child",
                        "KEEP OUT! That means you!\nThis is MY book. I write all of it myself.\nTop secret! No reading!\n"
                                + "Whoever reads this owes me a cookie.\nIf you can read this, you are too close to my book."));
    }
}
