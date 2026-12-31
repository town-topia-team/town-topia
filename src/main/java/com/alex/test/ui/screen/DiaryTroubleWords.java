package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.villagers.core.Profession;

import javax.annotation.Nullable;

/**
 * Words for a page that agrees with itself (docs/features/village-life/2026-12-28-diary-polish-review.plan.md round 4): a trouble on a
 * day with finished work, the troubles that had no request of their own before, a full room by its name, danger and injury
 * of those who fight, and several things put away in one sentence. One key a line, every wording on its own line of the
 * text, as in {@link DiaryWords}. What each may claim stands on the sheet in 2026-12-28-honest-diary.md: nothing here says which
 * came first, the work or the trouble, or that something ran out.
 */
final class DiaryTroubleWords {

    private DiaryTroubleWords() {}

    private static DiaryWords.W plain(String plain) {
        return new DiaryWords.W(plain, null, null, null, null, null, null, null);
    }

    // ---------------------------------------------------------------------
    // Held up, but something did get done that day
    // ---------------------------------------------------------------------

    /** ... and it came: the rest of the work never stopped. {@code when} = "by the afternoon". */
    static String sortedSideTool(String when) {
        return Tr.s("screen.dynamicvillages.diary.w.sorted.tool_side",
                "I had the tool %1$s.\nThe tool was there %1$s.\n%1$s I had what I was missing.\n%1$s I could do that part, too.\n"
                        + "Got hold of the tool %1$s.\nThe missing tool turned up %1$s.\n%1$s I had the right tool in my hands.", when);
    }

    /** One more tool for part of this job; without it the rest of the work goes on, so nobody stands there with empty hands. */
    static boolean isSideTool(WorkReason reason, Profession job) {
        return switch (job) {
            case FARMER -> reason == WorkReason.NEEDS_SHEARS || reason == WorkReason.NEEDS_AXE;
            case BUTCHER -> reason == WorkReason.NEEDS_LEAD;
            case RANCHER -> reason == WorkReason.NEEDS_BUCKET || reason == WorkReason.NEEDS_SHEARS;
            default -> false;
        };
    }

    /** The feeling about a trouble on a page with finished work; null = the usual words are true then, too. */
    @Nullable
    static DiaryWords.W partly(DiaryVoice.Trouble kind, WorkReason reason, Profession job) {
        return switch (kind) {
            // One room to work in: no way there is no work at all, so it was only for a while.
            case REACH -> job == Profession.CARTOGRAPHER || job == Profession.SCULPTOR || job == Profession.TEACHER
                    ? plain(Tr.s("screen.dynamicvillages.diary.w.part.reach_room",
                    "Part of the day I couldn't get to my work.\nFor a while there was no way to my work.\nMy work was out of reach for some of the day.\nI got some work done. For a while I couldn't get to it at all."
                            + "\nI know where I have to be. I just can't always get there.\nMy work and I met today, but not as often as we wanted.\nI could have done more, if there had always been a way there.\nHalf my trouble today was the way there."))
                    : new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.part.reach",
                    "I couldn't get to all of my work. Some of it got done, though.\nPart of the day I couldn't get to my work.\nSome of my work was out of reach.\nNot every way to my work is open.\nThere's work I can't get to. I did some of the rest."
                            + "\nI got something done today. I also found out which way doesn't work.\nSomething's in the way of part of my work.\nSome work done, and some work behind something I can't get past."
                            + "\nI know where I have to be. I just can't always get there.\nMy work and I met today, but not as often as we wanted.\nI got some work done. For the rest I'd need wings."
                            + "\nThe work I could get to was fine. The work I couldn't get to, I can't say.\nI could have done more, if there had been a way to it.\nHalf my trouble today was the way there."
                            + "\nPart of my work is somewhere I can't go.\nI did what I could get to. That's not all there was.\nThere's a job waiting for me where I can't get to it."
                            + "\nSome of today went into work, some of it into looking for a way.\nIf I had longer legs, I'd have done more."
                            + "\nMy work comes in two piles: done, and out of reach.\nNot all of my work wants to be reached.\nSome work done. The rest might as well be on the moon."
                            + "\nI got to some of it. The rest and I are still looking for each other.\nA way through would have helped. I did some work without it."),
                    Tr.s("screen.dynamicvillages.diary.w.part.reach.hard",
                            "I worked, and I'd have worked more if I could have got to it!\nSome of my work is out of reach, and it bothers me more than the work I did pleases me."
                                    + "\nThere was more to do, and no way to it! I hate leaving work undone!\nI'd climb over anything to get to the rest!"),
                    Tr.s("screen.dynamicvillages.diary.w.part.reach.easy",
                            "Some of my work is out of reach. I did some of the other kind.\nI couldn't get to all of my work. I'm not going to climb for it."
                                    + "\nSome of it was out of reach. I can't say I cried.\nI got to the easy half. The other half can come to me."),
                    Tr.s("screen.dynamicvillages.diary.w.part.reach.chatty",
                            "I got work done! I'd have got more done, if there were a way through!\nI couldn't get to all of my work! I'm telling everyone who has feet!"),
                    Tr.s("screen.dynamicvillages.diary.w.part.reach.quiet",
                            "There's a part of my work I can't get to. I did some of the rest.\nI couldn't get to all of it. I didn't make a fuss."),
                    Tr.s("screen.dynamicvillages.diary.w.part.reach.quick",
                            "I'd have done twice as much if the way were clear!\nSome work done. The rest is behind something, and that takes the speed out of me."),
                    Tr.s("screen.dynamicvillages.diary.w.part.reach.steady",
                            "Some work done. The part I can't get to has to wait.\nWhat I could reach, I did properly. The rest will keep."
                                    + "\nBit by bit, where I could. The rest is behind something."),
                    null);
            case SUPPLY -> reason == WorkReason.NO_INGREDIENTS || reason == WorkReason.PLAYERS_FOOD ? new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.part.cook",
                    "For a while I had nothing to cook with.\nPart of the day I had nothing to cook with.\nThere wasn't always something to cook with today.\nSome of the day my kitchen had nothing to do.\nI know more dishes than I had food for."
                            + "\nA cook needs something to cook. For a while I was just somebody in a kitchen.\nMy spoon had some time off today.\nI could have cooked more, if there had been more to cook."
                            + "\nI looked at the recipe, then at what there was. They didn't match."),
                    Tr.s("screen.dynamicvillages.diary.w.part.cook.hard", "I could have cooked so much more today, if there had been something to cook!"),
                    Tr.s("screen.dynamicvillages.diary.w.part.cook.easy", "For a while there was nothing to cook with. I've had worse whiles."),
                    Tr.s("screen.dynamicvillages.diary.w.part.cook.chatty", "For a while I had nothing to cook with! Me, a cook! I told the stove all about it!"),
                    Tr.s("screen.dynamicvillages.diary.w.part.cook.quiet", "Part of the day there was nothing to cook with. It was quiet in here."),
                    null, null, null)
                    : new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.part.supply",
                    "I got some work done, but I didn't always have what I needed.\nPart of the day I had nothing to work with.\nSome work done. For the rest, something was missing.\nI could have done more with a bit more to work with."
                            + "\nMy work stood still for a while. I didn't have what I needed.\nToday I had hands and time. What I didn't always have was something to work with."
                            + "\nNot enough to work with today. Something got done all the same.\nI did what I could with what there was.\nFor a while my work was waiting for me, and I was waiting for something to do it with."
                            + "\nSome of today went into work. Some of it went into wishing I had what I need."),
                    Tr.s("screen.dynamicvillages.diary.w.part.supply.hard", "I'd have done twice as much with enough to work with!\nSome work done. Too little! I need more to work with!"),
                    Tr.s("screen.dynamicvillages.diary.w.part.supply.easy", "For a while I had nothing to work with. I've had worse whiles.\nSome work done. The rest needs something I haven't got, so it can't blame me."),
                    Tr.s("screen.dynamicvillages.diary.w.part.supply.chatty", "Nothing to work with for part of the day! I've written it down so that somebody reads it!"),
                    Tr.s("screen.dynamicvillages.diary.w.part.supply.quiet", "I was short of something for a while. I didn't make a fuss.\nPart of my work had to wait for what it needs. I kept that to myself."),
                    Tr.s("screen.dynamicvillages.diary.w.part.supply.quick", "I was fast today. My supplies weren't."),
                    Tr.s("screen.dynamicvillages.diary.w.part.supply.steady", "Some of my work has to wait for what it needs. I can wait, too."),
                    null);
            case TOOL -> plain(Tr.s("screen.dynamicvillages.diary.w.part.tool",
                    "For a while I had no tool to work with.\nI got some work done. With the right tool I'd get more done.\nSome of my work needs a tool I don't have.\nPart of the day I was a worker without a tool.\nI did what I could. The rest needs a tool."
                            + "\nSome work done, and some work that needs more than my hands.\nMy hands did what they could today. They'd like a tool.\nFor part of my work I'm one tool short."));
            case PLACE -> plain(Tr.s("screen.dynamicvillages.diary.w.part.place",
                    "Part of the day I had nowhere to work.\nFor a while I had no place to do my work.\nSome work got done today. A proper place for it would help.\nI've got hands, time and plans. A place to work I didn't have all day."
                            + "\nSome of today I stood there and had nowhere to do my job.\nWork needs a place, too. Part of the day I had none."));
            default -> null;
        };
    }

    // ---------------------------------------------------------------------
    // Troubles with words of their own
    // ---------------------------------------------------------------------

    /** No ladder into the pit of its Dig Site. */
    static DiaryWords.W ladders() {
        return plain(Tr.s("screen.dynamicvillages.diary.w.t.ladders",
                "There's no ladder down into the pit.\nThe pit is down there, and I'm up here.\nI can't get down into the pit without a ladder.\nI looked down into the pit. It's a long way to look."
                        + "\nWithout a ladder it's one step down, and a very big one.\nI could jump in. It's the getting out that worries me.\nA pit without a ladder is just a hole.\nMy work is at the bottom of a hole with no way down."));
    }

    /** The ground beside the top of the pit's ladder is covered or gone. */
    static DiaryWords.W ladderSpot() {
        return plain(Tr.s("screen.dynamicvillages.diary.w.t.ladder_spot",
                "I can't get onto my ladder. The spot beside it is no good any more.\nThe pit is fine. The way to the ladder isn't.\nThere's still plenty to dig, and no good step onto the ladder.\nAll I need is one flat, empty step beside the ladder."
                        + "\nThe ladder and I can't get to each other.\nOne bad step, and the whole pit has to wait."));
    }

    /** Nothing left to dig in the pit. */
    static DiaryWords.W pit() {
        return plain(Tr.s("screen.dynamicvillages.diary.w.t.pit",
                "The pit is as deep as it goes. Nothing left to sift.\nNothing left to dig in the pit.\nThe pit has told me everything it knows.\nThere's no earth left for my brush.\nI'm good at finding things, but not where there's nothing left to look through."
                        + "\nThe bottom of the pit is just the bottom now.\nAll dug. It's a very good hole, and that's all it is.\nI've asked the pit for one more secret. It's out of them."));
    }

    /** No place left at the Dig Site. */
    static DiaryWords.W pitFull() {
        return plain(Tr.s("screen.dynamicvillages.diary.w.t.pit_full",
                "Every spot at the dig is taken. No room for my brush.\nThe dig has no place left for me.\nThere's a pit, and there's no room for me in it.\nOne brush too many at the dig, and it's mine.\nI'd need a spot at the dig, and there isn't one."
                        + "\nThe pit is too small for one more of us.\nNo spot for me at the dig. I'm thin, but not that thin."));
    }

    static DiaryWords.W iron(Profession job) {
        return job == Profession.BLACKSMITH ? plain(Tr.s("screen.dynamicvillages.diary.w.t.iron_smith",
                "A few more ingots, and I can start on something good.\nI could make something small. I'd rather wait and make something that lasts.\nNot enough iron for what I want to make.\nI'm saving up iron. It goes slowly.\nMy hammer is ready. The iron isn't enough."
                        + "\nAll I need is a bit more iron.\nI know what I'm making next. I just need the iron for it.\nI counted the ingots. Then I counted them again, hoping."))
                : plain(Tr.s("screen.dynamicvillages.diary.w.t.iron_golem",
                "I have a golem in my head and not enough iron to build it with.\nI counted the iron. Not enough for a golem.\nA golem needs a lot of iron. More than there is for me.\nThe golem is finished, in my head. Out here it needs iron."
                        + "\nI need iron. A wooden golem would only catch fire.\nWithout iron a golem is only a good idea.\nI counted the iron. It won't even make both legs, let alone a head for business."
                        + "\nI dream in iron. I wake up with too little of it."));
    }

    static DiaryWords.W copper() {
        return plain(Tr.s("screen.dynamicvillages.diary.w.t.copper",
                "Nine ingots of copper, that is all I ask. It is only a small golem.\nNot enough copper for a copper golem.\nA small golem needs a little copper. There's less than a little.\nI have the plan for a copper golem. I don't have the copper."
                        + "\nCopper! A little copper, and there'd be a little golem.\nI can already hear its small feet. All I need is the copper."));
    }

    static DiaryWords.W mendIron() {
        return plain(Tr.s("screen.dynamicvillages.diary.w.t.mend_iron",
                "There's a hurt golem, and I have no iron to mend it with.\nI have a hammer, a plan and no iron. And a golem that needs all three.\nOne ingot would help that golem. I don't have one ingot.\nA golem needs mending. Iron is all that's missing."
                        + "\nI told the golem I'd see to it. I just need iron first.\nIt doesn't complain. That makes it worse. I need iron for it."));
    }

    static DiaryWords.W mendCopper() {
        return plain(Tr.s("screen.dynamicvillages.diary.w.t.mend_copper",
                "The little one has a dent, and I have nothing to put on it.\nA copper golem needs mending, and there's no copper.\nOne bit of copper would do a lot for that little golem.\nI know just where the patch has to go. I don't have a patch."
                        + "\nThe little golem is hurt. I need copper, and I haven't got any."));
    }

    static DiaryWords.W pumpkin() {
        return plain(Tr.s("screen.dynamicvillages.diary.w.t.pumpkin",
                "I need a pumpkin. One with a kind face, if I may choose.\nA golem needs a head, and a head needs a pumpkin.\nA golem without a head is only a heap.\nNo pumpkin, no head. No head, no golem.\nI've got a whole golem in mind, up to the neck."
                        + "\nOf all the things a golem needs, I'm short of a vegetable."));
    }

    static DiaryWords.W materials() {
        return plain(Tr.s("screen.dynamicvillages.diary.w.t.materials",
                "There's something to make, and nothing to make it from.\nI know what's wanted. What it's made of isn't there.\nMy hammer is ready. What I need to hit isn't.\nI can't make things out of air. I've thought about it.\nI need more to work with at the anvil."
                        + "\nSomething is wanted from me, and I'm short of what goes into it.\nThe work is there. What it's made of isn't."));
    }

    static DiaryWords.W blocks() {
        return plain(Tr.s("screen.dynamicvillages.diary.w.t.blocks",
                "The build stands still. The blocks I need for it aren't there.\nNo blocks, no walls.\nI know where the next block goes. I just don't have it.\nI need more blocks before I can build on.\nThe build is waiting for blocks, and so am I."
                        + "\nA builder without blocks is somebody with a plan.\nThe plan is clear. The blocks are missing.\nI could build on right now, if there were blocks for it."));
    }

    /** The requests of those: what, and where. They match the reason's fix on the villager screen ({@link WorkReasonText#fix}). */
    @Nullable
    static String ask(WorkReason reason) {
        return switch (reason) {
            case NEEDS_BRUSH -> Tr.s("screen.dynamicvillages.diary.ask.brush", "A Blacksmith could make me a brush from copper, a feather and a stick.");
            case NEEDS_LADDERS -> Tr.s("screen.dynamicvillages.diary.ask.ladders", "I make my own ladders. I need a crafting table at the Dig Site, and sticks from a Lumberjack.");
            case DIG_SITE_LADDER_BLOCKED -> Tr.s("screen.dynamicvillages.diary.ask.ladder_spot", "Could someone clear the ground beside the top of the pit's ladder, or fill it back in?");
            case DIG_SITE_DUG_OUT -> Tr.s("screen.dynamicvillages.diary.ask.pit", "A Druid could grow the pit back. Or could someone fill it in?");
            case DIG_SITE_FULL -> Tr.s("screen.dynamicvillages.diary.ask.pit_full", "Please make the pit bigger, or build another Dig Site.");
            case NEEDS_IRON, GOLEM_MEND_NEEDS_IRON -> Tr.s("screen.dynamicvillages.diary.ask.iron", "A Miner could dig more iron for the village.");
            case NEEDS_COPPER, GOLEM_MEND_NEEDS_COPPER -> Tr.s("screen.dynamicvillages.diary.ask.copper", "A Miner for raw copper and a Blacksmith to smelt it would help.");
            case NEEDS_PUMPKIN -> Tr.s("screen.dynamicvillages.diary.ask.pumpkin", "A Farmer could grow some pumpkins.");
            case NEEDS_MATERIALS -> Tr.s("screen.dynamicvillages.diary.ask.materials", "A Miner for stone and coal, or a Lumberjack for wood, would help.");
            case BUILD_NEEDS_BLOCKS -> Tr.s("screen.dynamicvillages.diary.ask.blocks", "The Projects tab of my desk lists the blocks. Could someone right click me with some in hand?");
            default -> null;
        };
    }

    // ---------------------------------------------------------------------
    // A full room by its name
    // ---------------------------------------------------------------------

    /** The kind of building {@code CrowdingSense} wrote down, in the middle of a sentence; null for one this version does not know. */
    @Nullable
    static String crowdedPlace(String kind) {
        return switch (kind) {
            case "LIBRARY" -> Tr.s("screen.dynamicvillages.diary.place.the_library", "the library");
            case "SCHOOL" -> Tr.s("screen.dynamicvillages.diary.place.the_school", "the school");
            case "KITCHEN" -> Tr.s("screen.dynamicvillages.diary.place.the_kitchen", "the kitchen");
            case "STORAGE" -> Tr.s("screen.dynamicvillages.diary.place.the_storage", "the storage room");
            case "BARRACKS" -> Tr.s("screen.dynamicvillages.diary.place.the_barracks", "the Barracks");
            case "TOWN_HALL" -> Tr.s("screen.dynamicvillages.diary.place.the_town_hall", "the Town Hall");
            case "BUTCHERY" -> Tr.s("screen.dynamicvillages.diary.place.the_butchery", "the Butchery");
            case "FORGE" -> Tr.s("screen.dynamicvillages.diary.place.the_forge", "the Forge");
            case "INFIRMARY" -> Tr.s("screen.dynamicvillages.diary.place.the_infirmary", "the Infirmary");
            case "MAGE_TOWER" -> Tr.s("screen.dynamicvillages.diary.place.the_mage_tower", "the Mage Tower");
            case "MAP_ROOM" -> Tr.s("screen.dynamicvillages.diary.place.the_map_room", "the Map Room");
            case "HOUSE" -> Tr.s("screen.dynamicvillages.diary.place.the_house", "the house");
            default -> null;
        };
    }

    static DiaryWords.W crowdedIn(String place) {
        return new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.crowded_in",
                "Too many people in %1$s today.\nIt was so full in %1$s that I breathed in to make room.\nNo room to turn round in %1$s.\nSo many elbows in %1$s, and only one of me.\nA squeeze in %1$s today."
                        + "\nIf one more had come into %1$s, the walls would have moved.\nThere are more of us than there is room in %1$s.\nI said sorry a lot in %1$s. It's that full."
                        + "\nMy toes didn't feel safe in %1$s.\nAll of us in %1$s at once. It isn't built for that.\nI couldn't see the floor in %1$s for feet.\nStanding room only in %1$s.", place),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.f.crowded_in.chatty",
                        "So many people in %1$s! I love a full house, but my toes don't!\nShoulder to shoulder in %1$s! That's how you make friends!\nSo full in %1$s, you can hardly hear yourself talk! And I tried!", place),
                Tr.s("screen.dynamicvillages.diary.w.f.crowded_in.quiet",
                        "Too many people in %1$s. I need some space.\nSo many voices in %1$s. I looked for the door.\nSo full in %1$s. I made myself small.", place),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.f.crowded_in.child",
                        "So many big people in %1$s! I could only see knees!\nI got squished in %1$s!\nToo many legs in %1$s!", place));
    }

    // ---------------------------------------------------------------------
    // Those who fight
    // ---------------------------------------------------------------------

    /** Something attacked a guard, an archer or a mage. */
    static String dangerFighter() {
        return Tr.s("screen.dynamicvillages.diary.w.f.danger.fighter",
                "Something came at me today. That's what I'm here for.\nA close one. Part of the job.\nMy heart's still racing. My hands were steady. I think.\nI've had calmer days.\nIt came closer than I like."
                        + "\nBetter it comes at me than at the others.\nThat was too close. I'll be quicker next time.\nI wasn't scared. My knees may say something else.\nThey don't tell you how loud it is when it comes at you."
                        + "\nTrouble found me today. It knew where to look.");
    }

    /** ... and left it badly hurt. */
    static String injuryFighter() {
        return Tr.s("screen.dynamicvillages.diary.w.f.injury.fighter",
                "I got hurt today. That's the kind of work it is.\nIt got me good. I'll remember that one.\nI got hurt. Better me than the others.\nI took some hits today. I can count them when I lie down."
                        + "\nThat one got past me. It hurts, and it's a lesson.\nHurt. It'll heal, and then I'll be harder to hit.\nI have a new sore spot. It can meet the old ones.\nThat hurt more than I showed.");
    }

    // ---------------------------------------------------------------------
    // Several things put away on one day
    // ---------------------------------------------------------------------

    /** The two it put away most of, as one part of a sentence; {@code more}: there were others, too. */
    static String haulOf(int count, String item, int count2, String item2, boolean more) {
        return more ? Tr.s("screen.dynamicvillages.diary.haul.two_more", "%1$s %2$s, %3$s %4$s and more", count, item, count2, item2)
                : Tr.s("screen.dynamicvillages.diary.haul.two", "%1$s %2$s and %3$s %4$s", count, item, count2, item2);
    }

    /** {@code things} = {@link #haulOf}. */
    static DiaryWords.W haulMany(String things) {
        return new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.haul_many",
                "Put away today: %1$s.\n%1$s, all put away.\n%1$s. A good day's take.\nA good haul today: %1$s.\n%1$s. I had to go more than once.\nInto storage today: %1$s.\n%1$s. The chests felt it.\n%1$s, safe in storage.\nCounted twice: %1$s."
                        + "\n%1$s. Not a small pile.\n%1$s. My back knows every one of them.\nLook at that: %1$s.\n%1$s for the village today.\n%1$s. Somebody will be glad of that.", things),
                Tr.s("screen.dynamicvillages.diary.w.haul_many.hard", "%1$s. That's what a day is for.\n%1$s. I could carry more. Tomorrow I will.\n%1$s in storage. Proud of that.", things),
                Tr.s("screen.dynamicvillages.diary.w.haul_many.easy", "%1$s, and I didn't even rush.\n%1$s. That should last a while. So I can rest a while.", things),
                Tr.s("screen.dynamicvillages.diary.w.haul_many.chatty", "%1$s! Go and have a look at the storage!\n%1$s! Wait till they hear!\n%1$s! That's a story by itself!", things),
                Tr.s("screen.dynamicvillages.diary.w.haul_many.quiet", "%1$s. I put it all away and went on.\n%1$s. Nobody saw, but I know.", things),
                Tr.s("screen.dynamicvillages.diary.w.haul_many.quick", "%1$s. Quick work.\n%1$s, in and away.", things),
                Tr.s("screen.dynamicvillages.diary.w.haul_many.steady", "%1$s, bit by bit.\n%1$s. Many small bits make a big pile.", things),
                null);
    }
}
