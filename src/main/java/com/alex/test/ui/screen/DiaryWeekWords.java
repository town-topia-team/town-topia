package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.village.villagers.core.Profession;

import javax.annotation.Nullable;

/**
 * Words for less of the same (docs/features/village-life/2026-12-28-diary-polish-review.plan.md round 7): the skill it got better
 * at by its name, titles for ordinary days and for evenings out, the second talk with somebody, and a look back over a week.
 * One key a line, every wording on its own line of the text, as in {@link DiaryWords}. What each may claim stands on the
 * sheet in 2026-12-28-honest-diary.md.
 */
final class DiaryWeekWords {

    private DiaryWeekWords() {}

    // ---------------------------------------------------------------------
    // Better at its work, by the name of the work
    // ---------------------------------------------------------------------

    /** What somebody of this job does all day, in the middle of a sentence ("better at farming"); null for who has no such work. */
    @Nullable
    static String skill(Profession job) {
        return switch (job) {
            case FARMER -> Tr.s("screen.dynamicvillages.diary.skill.farmer", "farming");
            case LUMBERJACK -> Tr.s("screen.dynamicvillages.diary.skill.lumberjack", "felling trees");
            case MINER -> Tr.s("screen.dynamicvillages.diary.skill.miner", "mining");
            case RANCHER -> Tr.s("screen.dynamicvillages.diary.skill.rancher", "ranching");
            case BUTCHER -> Tr.s("screen.dynamicvillages.diary.skill.butcher", "butchering");
            case COOK -> Tr.s("screen.dynamicvillages.diary.skill.cook", "cooking");
            case BLACKSMITH -> Tr.s("screen.dynamicvillages.diary.skill.blacksmith", "forging");
            case BUILDER -> Tr.s("screen.dynamicvillages.diary.skill.builder", "building");
            case BARD -> Tr.s("screen.dynamicvillages.diary.skill.bard", "making music");
            case CLERIC -> Tr.s("screen.dynamicvillages.diary.skill.cleric", "healing");
            case DRUID -> Tr.s("screen.dynamicvillages.diary.skill.druid", "making things grow");
            case ENCHANTER -> Tr.s("screen.dynamicvillages.diary.skill.enchanter", "enchanting");
            case TEACHER -> Tr.s("screen.dynamicvillages.diary.skill.teacher", "teaching");
            case TRADESMAN -> Tr.s("screen.dynamicvillages.diary.skill.tradesman", "trading");
            case GUARD, CAPTAIN -> Tr.s("screen.dynamicvillages.diary.skill.guard", "sword fighting");
            case ARCHER -> Tr.s("screen.dynamicvillages.diary.skill.archer", "archery");
            case MAGE -> Tr.s("screen.dynamicvillages.diary.skill.mage", "magic");
            case CARTOGRAPHER -> Tr.s("screen.dynamicvillages.diary.skill.cartographer", "mapmaking");
            case SCULPTOR -> Tr.s("screen.dynamicvillages.diary.skill.sculptor", "golem making");
            // A Delver's proud moment can be a rare find just as well: words of its own (proudDig).
            default -> null;
        };
    }

    static DiaryWords.W better(String skill) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.f.skill_of",
                        "Getting better at %1$s.\nI'm getting the hang of %1$s.\nA little better at %1$s now.\nSomething about %1$s clicked today.\n"
                                + "%1$s used to be hard. Now it's only half as hard.\nMy hands know more about %1$s than they used to.\n"
                                + "I'm no beginner at %1$s any more, I think.\n%1$s and I understand each other better now.\n"
                                + "I caught myself being good at %1$s.\nI'm better at %1$s than I was. It's a good feeling.\n"
                                + "I'm starting to see how %1$s really works.\nI didn't know I had it in me to be good at %1$s.\n"
                                + "If there were a prize for %1$s, I'd ask how to enter.\nThere's a trick to %1$s. I think I've found it.\n"
                                + "Either %1$s got easier or I got better. I'll say it was me.\n"
                                + "I could teach somebody a thing or two about %1$s. One thing, anyway.", skill),
                Tr.s("screen.dynamicvillages.diary.w.f.skill_of.hard",
                        "All that practice at %1$s is paying off. I'm getting better!\nPractice, practice. I'm better at %1$s for it.\n"
                                + "Better at %1$s. Not good enough yet.\nI'm getting good at %1$s. That's what the hours are for.", skill),
                Tr.s("screen.dynamicvillages.diary.w.f.skill_of.easy",
                        "Better at %1$s, and I didn't even break a sweat.\nThe better I get at %1$s, the sooner I'm done. That's the plan.\n"
                                + "%1$s gets easier. I like easier.\nTurns out I'm good at %1$s. Who knew?", skill),
                Tr.s("screen.dynamicvillages.diary.w.f.skill_of.chatty",
                        "I'm getting good at %1$s! Everyone should know!\nAsk me about %1$s! Go on, ask me!\n"
                                + "Better at %1$s! I'll be hard to live with!\nI could talk about %1$s all day now! I know what I'm saying!", skill),
                Tr.s("screen.dynamicvillages.diary.w.f.skill_of.quiet",
                        "Better at %1$s. I noticed, that's enough.\nA little better at %1$s. I allowed myself a smile.\n"
                                + "I'm getting good at %1$s. That can stay between me and this page.", skill),
                Tr.s("screen.dynamicvillages.diary.w.f.skill_of.quick",
                        "Better at %1$s already! What's next?\nI learned that quickly. I'm good at %1$s!\nBetter at %1$s. I'd like to be best by next week.", skill),
                Tr.s("screen.dynamicvillages.diary.w.f.skill_of.steady",
                        "A bit better at %1$s. That's how it goes, a bit at a time.\nThere are no shortcuts in %1$s. I'm getting better the long way.\n"
                                + "Better at %1$s. Slowly is a way, too.", skill),
                null);
    }

    /** A Delver got better at its work, or found something rare: the book does not say which. */
    static String proudDig() {
        return Tr.s("screen.dynamicvillages.diary.w.f.proud_dig",
                "I had a moment today that I'll remember.\nThe old stones and I are getting along.\nOne good moment makes up for all the dust.\n"
                        + "I'm proud of my work today. I'm allowed to be.\nThis is why I dig.\nFor a moment I felt like a real expert.\n"
                        + "Old things and I understand each other.\nI do have a nose for old things.\nDust on my nose, and very pleased with myself.\n"
                        + "Some days you know why you picked this work.");
    }

    // ---------------------------------------------------------------------
    // Titles for the days without a big moment
    // ---------------------------------------------------------------------

    /** Of a page that is written to its end. Opinions only: the day may have had small troubles and small joys. */
    static String titleOrdinary() {
        return Tr.s("screen.dynamicvillages.diary.w.title.ordinary",
                "An ordinary day\nA day like most\nJust a day\nA plain sort of day\nOne more page\nA day in the middle\nMy day, in short\nNeither here nor there\n"
                        + "This and that\nBits and pieces\nA day, more or less\nNothing to shout about\nSo that was today\nOne for the book\n"
                        + "A bit of everything\nA day without a name\nTitle to follow\nDear diary\nUntitled\nI had no better title\n"
                        + "Odds and ends\nOne of many\nA day, as days go\nAs usual, me\nLet's see what I wrote\nSome day or other\n"
                        + "In no special order\nThe day I wrote this\nWhat I did today\nThe long and the short of it");
    }

    /** The same for a page of only a few lines. */
    static String titleShort() {
        return Tr.s("screen.dynamicvillages.diary.w.title.short",
                "Not much to tell\nA short page\nA few words\nShort and plain\nThat's all\nA small page\nOnly the main things\nSaving ink\nThe short version\n"
                        + "Few words, one day\nA page with room on it\nBriefly");
    }

    /** It went to bed low, or was miserable for a while, and nothing in the book says why. */
    static String titleHeavy() {
        return Tr.s("screen.dynamicvillages.diary.w.title.heavy",
                "Not my best day\nA heavy sort of day\nA day to leave behind\nLet's not talk about it\nTurn the page, please\nOne of those days\n"
                        + "Tomorrow, then\nBetter luck tomorrow\nA long sort of day\nNot much of a day\nUphill all day\nI've had better");
    }

    static String titleOrdinaryChild() {
        return Tr.s("screen.dynamicvillages.diary.w.title.ordinary_child",
                "Just a day\nA day, by me\nMy page\nA middle-sized day\nStuff I did\nThis and that, by me\nMy very own page\nDo not read\n"
                        + "A day of small things\nWritten by me\nAll about today\nThe day I wrote this");
    }

    /** The evening it really spent there ({@link DiaryEvening}); null for an evening at home. */
    @Nullable
    static String titleEvening(String plan) {
        return switch (plan) {
            case "TAVERN" -> Tr.s("screen.dynamicvillages.diary.w.title.evening_tavern",
                    "An evening at the tavern\nOff to the tavern\nOut for the evening\nThe tavern and me\nTavern first, bed later\nOne evening out\nNot home tonight\nA night out");
            case "LIBRARY" -> Tr.s("screen.dynamicvillages.diary.w.title.evening_library",
                    "An evening of books\nAmong the shelves\nMe and the library\nA library evening\nBetween the books\nPaper and quiet\nA quiet night out\nBooks before bed");
            case "VISIT" -> Tr.s("screen.dynamicvillages.diary.w.title.evening_visit",
                    "Out visiting\nAn evening visit\nA guest tonight\nOff to a neighbour's\nNot my own four walls\nKnock, knock\nThe evening guest\nIn good company");
            case "BARD" -> Tr.s("screen.dynamicvillages.diary.w.title.evening_bard",
                    "Music tonight\nAn evening of my music\nA song or two\nPlaying for the tavern\nMe and my tunes\nA musical evening\nNotes, high and low");
            default -> null;
        };
    }

    // ---------------------------------------------------------------------
    // The second talk with somebody
    // ---------------------------------------------------------------------

    static DiaryWords.W second(String name) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.second",
                        "%1$s remembered my name.\n%1$s still knew my name. I hadn't expected that.\nSecond talk with %1$s. No need to say who I am any more.\n"
                                + "%1$s and I picked up where we left off.\nA second chat with %1$s. It went easier than the first.\n"
                                + "Twice now, %1$s and I. That's nearly a habit.\nA second talk with %1$s. The first one was practice.\n"
                                + "I remembered the name this time. It's %1$s.\nTalked with %1$s for the second time. We're getting somewhere.\n"
                                + "%1$s and I aren't strangers any more. That was talk number two.\nMy second chat with %1$s. I'd like a third.\n"
                                + "I talked with %1$s a second time. I had better things to say.", name),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.second.chatty",
                        "%1$s and me, part two! There's so much we didn't get to!\nSecond talk with %1$s, and I still had plenty left to say!\n"
                                + "%1$s remembered my name! Of course, I had said it five times!\nI've talked with %1$s twice now! That's how it starts!", name),
                Tr.s("screen.dynamicvillages.diary.w.second.quiet",
                        "%1$s remembered my name. I liked that more than I showed.\nA second talk with %1$s. I was a little less shy.\n"
                                + "Talked with %1$s for the second time. The second time is easier.", name),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.second.child",
                        "%1$s knew my name! From last time!\n%1$s and me talked a second time! Now we know each other!\nTwo talks with %1$s! I counted!\n"
                                + "I told %1$s the rest of what I wanted to say last time!", name));
    }

    // ---------------------------------------------------------------------
    // Every seventh page: a look back over the seven before it
    // ---------------------------------------------------------------------

    /** What it put away most of in those seven days, all of it together ("212 wheat"). */
    static String weekHaul(String amount) {
        return Tr.s("screen.dynamicvillages.diary.w.past.week_haul",
                "I leafed back a week and added it up: %1$s for the storage.\n%1$s in seven days. I counted twice, then I was proud.\n"
                        + "Put my last seven days in a pile and you get %1$s.\nI looked back over a week of pages. %1$s, all put away by me.\n"
                        + "The last seven days in numbers: %1$s.\nI did some sums. A week of me is worth %1$s.\n"
                        + "Seven pages back, up to yesterday: %1$s. No wonder my arms know the way.\nI read back a week. It comes to %1$s. That's a lot of carrying.", amount);
    }

    /** So many people it talked with for the first time in those seven days. */
    static String weekMet(String people) {
        return Tr.s("screen.dynamicvillages.diary.w.past.week_met",
                "I leafed back a week: %1$s people I had never talked with before.\n%1$s first chats in seven days. I'm starting to know this village.\n"
                        + "I counted the new names on my last seven pages. %1$s!\nA week of pages, %1$s new names. I hope I keep them straight.\n"
                        + "%1$s people on my last seven pages are new to me. Were, I mean.\nI read back a week. So many hellos: %1$s of them were first ones.", people);
    }

    /** On so many of the seven pages stands a chat with this one. */
    static String weekFriend(String name, String pages) {
        return Tr.s("screen.dynamicvillages.diary.w.past.week_friend",
                "I leafed back a week. %1$s is on %2$s of the seven pages.\nI read my last seven pages. %1$s turns up on %2$s of them.\n"
                        + "%2$s pages out of seven have %1$s on them. I'm not complaining.\nIf this book had a second name on it, it would be %1$s.\n"
                        + "Looked back over a week. A lot of it is %1$s and me, talking.\nI counted: a chat with %1$s on %2$s of the last seven days. That's my kind of week.", name, pages);
    }

    /** So many of the seven evenings it was at the same place ("the tavern"). */
    static String weekEvening(String place, String evenings) {
        return Tr.s("screen.dynamicvillages.diary.w.past.week_evening",
                "I leafed back a week: %2$s evenings at %1$s.\n%2$s of my last seven evenings went to %1$s. They were good ones.\n"
                        + "Seven days, %2$s evenings at %1$s. I'm not even sorry.\nI counted my evenings. %1$s got %2$s of the last seven.\n"
                        + "By the look of my last seven pages, I live at %1$s.\nI read back a week. When it gets late, I'm at %1$s.", place, evenings);
    }

    /** It only looked. */
    static String weekPages() {
        return Tr.s("screen.dynamicvillages.diary.w.past.week",
                "I leafed back a week. My writing gets worse towards the evening.\nI read my last seven pages. Did I really write that?\n"
                        + "Looked back over the last week. It went by faster than it reads.\nI read the page from a week ago. I was a week younger. It shows.\n"
                        + "I read back a week. I sound just like me.\nI read my last seven pages. Some of it I'd already forgotten. That's what the book is for.\n"
                        + "I leafed back a week and crossed out one word. It was \"very\".\nI turned seven pages back, and forward again. Nothing fell out.\n"
                        + "I read back a week. It's nicer the second time.\nI leafed back a week. There's a thumb on nearly every page. Mine.");
    }

    static String weekPagesChild() {
        return Tr.s("screen.dynamicvillages.diary.w.past.week_child",
                "I read my last seven pages all by myself!\nI looked back a whole week! I wrote so much!\nI read the page from a week ago! I was so little then!\n"
                        + "I leafed back a week. My letters are getting better!\nSeven pages! That's nearly a real book!");
    }
}
