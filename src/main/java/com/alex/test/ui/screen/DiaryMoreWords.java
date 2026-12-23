package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.village.brain.WorkReason;

import javax.annotation.Nullable;

/**
 * The diary's words for trouble, feelings, bedtime, page titles, short endings (round 15), the day's facts (round 19)
 * and each villager's habits (round 20); docs/features/village-life/2026-12-04-diary-polish.plan.md. Same rules as
 * {@link DiaryWords}: one key a line, one wording a line of the text. The asks ({@link #ask}) are one exact line per
 * reason: they say what to do and where, so never give them several wordings.
 */
final class DiaryMoreWords {

    private DiaryMoreWords() {}

    // ---------------------------------------------------------------------
    // Trouble: the feeling (the ask follows it)
    // ---------------------------------------------------------------------

    static String stillDays(int streak) {
        return Tr.s("screen.dynamicvillages.diary.w.still.days",
                "Day %1$s of this.\n%1$s days now.\nThat's %1$s days in a row.\n%1$s days and counting.\nStill going, %1$s days on.\nThis is day %1$s.\n%1$s days, and nothing has changed.\nI've counted: %1$s days.\n%1$s days of the same trouble.\nDay %1$s, and still waiting.", streak);
    }

    static String stillAgain() {
        return Tr.s("screen.dynamicvillages.diary.w.still.again",
                "Still not sorted.\nStill the same trouble.\nThis again.\nSame as yesterday.\nNothing's changed.\nStill stuck on this.\nYesterday's trouble is still here.\nAgain, yes. The same thing.\nNo luck since yesterday.\nIt didn't fix itself overnight.");
    }

    static DiaryWords.W trouble(DiaryVoice.Trouble kind) {
        return switch (kind) {
            case TOOL -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.tool",
                    "I'm missing a tool.\nCan't work without the right tool.\nNo tool, no work.\nI need a tool for this.\nMy hands alone won't do it.\nWithout a tool I'm stuck.\nLooked everywhere for a tool. Nothing.\nThe right tool would fix everything.\nCan't do my job with bare hands.\nI looked at my empty hands for a while.\nThe work's there. The tool isn't.\nYou can't do this job without the tool for it."),
                    Tr.s("screen.dynamicvillages.diary.w.t.tool.hard",
                            "I could be working right now, but I'm missing a tool!\nItching to work, but no tool!\nAll this work waiting and no tool to do it.\nIt drives me mad: work to do and no tool.\nEvery hour without a tool is an hour wasted."),
                    Tr.s("screen.dynamicvillages.diary.w.t.tool.easy",
                            "No tool, so I took it easy.\nNo tool today. Not the worst thing.\nCan't work without a tool. Time for a nap?\nNo tool. I'll wait in the shade.\nNo tool. Well, the clouds are nice."),
                    Tr.s("screen.dynamicvillages.diary.w.t.tool.chatty",
                            "Asked everyone for the tool I need. No luck!\nTold the whole village I need a tool.\nNobody has a spare tool. I asked!\nI've asked half the village for a tool!"),
                    Tr.s("screen.dynamicvillages.diary.w.t.tool.quiet",
                            "I didn't want to bother anyone, but I'm missing a tool.\nI hate to ask, but I need a tool.\nKept quiet about it, but I have no tool.\nI won't make a fuss, but I need a tool."),
                    Tr.s("screen.dynamicvillages.diary.w.t.tool.quick",
                            "I'd be done by now with the right tool.\nSo much to do, and no tool to do it fast.\nNo tool. Wasting time."),
                    Tr.s("screen.dynamicvillages.diary.w.t.tool.steady",
                            "Waiting for the right tool. I can wait.\nNo tool yet. I'll be patient.\nNo tool. It'll come."),
                    null);
            case SUPPLY -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.supply",
                    "Ran out of what I need.\nNothing left to work with.\nMy supplies ran dry.\nOut of supplies.\nThe shelves are bare.\nNot a scrap left to work with.\nNothing to work with today.\nSupplies ran out.\nI reached for more and there wasn't any.\nThe last of it is gone.\nI can't make something out of nothing."),
                    Tr.s("screen.dynamicvillages.diary.w.t.supply.hard",
                            "Ready to work, but nothing to work with!\nOut of supplies, and I hate sitting still.\nI could do so much with a few supplies.\nNo supplies. Hands idle. I hate it."),
                    Tr.s("screen.dynamicvillages.diary.w.t.supply.easy",
                            "Ran out of supplies. Oh well.\nOut of supplies. A little break, then.\nNothing to work with. I'll put my feet up."),
                    Tr.s("screen.dynamicvillages.diary.w.t.supply.chatty",
                            "Told everyone we're out of supplies!\nAsked around for supplies. Nobody has any!\nEveryone knows: I'm out of supplies!"),
                    Tr.s("screen.dynamicvillages.diary.w.t.supply.quiet",
                            "Out of supplies. I kept quiet about it, but...\nI didn't want to make a fuss, but I'm out of supplies.\nOut of supplies. I'll just wait."),
                    Tr.s("screen.dynamicvillages.diary.w.t.supply.quick",
                            "Ran through my supplies already.\nUsed up everything already!\nOut already. Too fast."),
                    Tr.s("screen.dynamicvillages.diary.w.t.supply.steady",
                            "Out of supplies. I'll wait.\nNothing to work with. I'll wait it out.\nOut of supplies. No rush."),
                    null);
            case FOOD -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.food",
                    "There's nothing to eat.\nThe storage has no food.\nLooked for food. Found none.\nNo food anywhere.\nEmpty chests, empty stomach.\nNot a crumb in storage.\nThe chests are empty of food.\nSearched every chest. No food."),
                    Tr.s("screen.dynamicvillages.diary.w.t.food.hard",
                            "Kept working on an empty stomach.\nHungry, but I kept at it.\nWorking hungry is hard work.\nHungry hands make slow work."),
                    Tr.s("screen.dynamicvillages.diary.w.t.food.easy",
                            "My stomach won't stop growling.\nCan't relax on an empty stomach.\nNo food. Not even a snack."),
                    Tr.s("screen.dynamicvillages.diary.w.t.food.chatty",
                            "Everyone's talking about it: no food!\nNobody can talk about anything but food.\nAll anyone says: where's the food?\nAsked everyone for food. No luck!"),
                    Tr.s("screen.dynamicvillages.diary.w.t.food.quiet",
                            "I didn't say anything, but I'm so hungry.\nHungry. I didn't want to complain.\nI kept my hunger to myself."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.t.food.child",
                            "I'm hungry and there's no food.\nWhere's all the food?\nMy tummy keeps rumbling."));
            case FOOD_REACH -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.food_reach",
                    "I can see the food. I can't get to it.\nHungry, and the food is out of reach.\nThe food's there. The way to it isn't.\nSo close to a meal, and I can't get there.\nI walked round and round for something to eat. No way in."),
                    null, null, null, null, null, null, null);
            case STARVE -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.starve",
                    "I'm starving. I feel weak.\nSo hungry it hurts.\nI can barely stand, I'm so hungry.\nStarving. Everything's a blur.\nI need food. Badly."),
                    Tr.s("screen.dynamicvillages.diary.w.t.starve.hard",
                            "Too weak to work. I'm starving.\nTried to work, but I'm too hungry.\nMy arms won't lift the tools, I'm so hungry."),
                    null,
                    Tr.s("screen.dynamicvillages.diary.w.t.starve.chatty",
                            "I can't even talk, I'm so hungry.\nToo hungry to chat.\nNo words left. Just hunger."),
                    Tr.s("screen.dynamicvillages.diary.w.t.starve.quiet",
                            "I'm starving. I can't keep quiet about it any more.\nStarving. I have to say something.\nI never complain, but I'm starving."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.t.starve.child",
                            "My tummy hurts. I'm so hungry.\nI'm so hungry I could cry.\nI really need food."));
            case BED -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.bed",
                    "Still no bed of my own.\nNo bed to go home to.\nNowhere to sleep again.\nNo bed. The ground again tonight.\nNo house has a bed for me.\nNo bed waiting for me tonight.\nStill sleeping rough.\nI made do without a bed again.\nAnother night with nowhere to lie down.\nI still don't have a place to sleep."),
                    Tr.s("screen.dynamicvillages.diary.w.t.bed.hard",
                            "No bed again. I'll be stiff at work tomorrow.\nNo bed. Hard to work well like this.\nA worker needs a bed."),
                    Tr.s("screen.dynamicvillages.diary.w.t.bed.easy",
                            "No bed, but the stars are nice.\nNo bed. The ground's not so bad.\nNo bed. I'll find a soft patch of grass.\nNo bed. Found a soft spot anyway."),
                    Tr.s("screen.dynamicvillages.diary.w.t.bed.chatty",
                            "Everyone has a bed but me!\nAsked around. No spare beds anywhere!\nI told everyone I've got no bed."),
                    Tr.s("screen.dynamicvillages.diary.w.t.bed.quiet",
                            "No bed again. I didn't want to complain.\nNo bed. I didn't make a fuss.\nNo bed. I'll manage."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.t.bed.child",
                            "I don't have a bed.\nI want my own bed.\nWhere do I sleep?"));
            case PLACE -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.place",
                    "I have nowhere to do my job.\nNo place to work.\nNowhere to work today.\nThere's no spot for my work.\nI need a place to work.\nNo workplace for me yet.\nNowhere to set up."),
                    Tr.s("screen.dynamicvillages.diary.w.t.place.hard",
                            "Ready to work, but there's nowhere to do it!\nI want to work! But where?\nAll ready and nowhere to work."),
                    Tr.s("screen.dynamicvillages.diary.w.t.place.easy",
                            "Nowhere to work, so I wandered about.\nNo workplace. More free time, I suppose.\nNowhere to work. Oh well."),
                    Tr.s("screen.dynamicvillages.diary.w.t.place.chatty",
                            "Asked around. Nobody knows where I should work.\nEveryone asks what I do. I have nowhere to do it!\nTold everyone I need a workplace."),
                    Tr.s("screen.dynamicvillages.diary.w.t.place.quiet",
                            "Nowhere to work. I'll wait quietly.\nNo place to work. I didn't want to bother anyone.\nNo workplace. I'll keep waiting."),
                    null, null, null);
            case MISSING -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.missing",
                    "Something's missing where I work.\nThe room I work in isn't finished yet.\nWhere I work, one thing is still missing.\nEverything's there for my work. Nearly everything.\nMy work needs one more thing in the room."),
                    null, null, null, null, null, null, null);
            case WEAK_TOOL -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.weak_tool",
                    "My axe isn't up to the big trees.\nI looked up at the big trees, then at my little axe.\nThis axe is too weak for what's left.\nMy axe is fine for small trees. The rest are big.\nThe big trees don't even notice my axe."),
                    null, null, null, null, null, null, null);
            case PACK -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.pack",
                    "My pack is full.\nI can't carry any more.\nMy pack is stuffed to the top.\nNo room left in my pack.\nNot one more thing fits in my pack."),
                    null, null, null, null, null, null, null);
            case REACH -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.reach",
                    "I can't get to where I need to go.\nSomething's in my way.\nCan't find a way through.\nThe way to my work is blocked.\nWalked in circles. Couldn't get there.\nCan't get through, try as I might.\nSomething blocks the way.\nI know where I have to be. I just can't get there.\nEvery path I try stops short.\nI turned back again. There's no way through.\nMy feet can't find the way.\nSo close, and no way in."),
                    Tr.s("screen.dynamicvillages.diary.w.t.reach.hard",
                            "Tried every way. I just can't get there!\nSomething's blocking me, and I've got work to do!\nI'd climb a wall if I could.\nI keep walking into the same wall!\nI've tried this way ten times. Something's in the way!\nThe work's right there and I can't reach it!\nI don't give up easily, but I can't get through."),
                    Tr.s("screen.dynamicvillages.diary.w.t.reach.easy",
                            "Couldn't get there. Maybe later.\nCan't get there. Oh well, I'll rest.\nBlocked. I'll sit a while.\nNo way through. I tried, then I sat down.\nCan't get to my work. I didn't mind at first.\nI went the long way. That's blocked too."),
                    Tr.s("screen.dynamicvillages.diary.w.t.reach.chatty",
                            "Asked for directions. Still can't get there!\nTold everyone I'm stuck. Nobody knows the way!\nEveryone's heard: I can't get through.\nI've asked everyone how to get there. Nobody knows!\nThere's no way to my work! Has anyone else noticed?\nI can't get to my work, and I've told the whole street!"),
                    Tr.s("screen.dynamicvillages.diary.w.t.reach.quiet",
                            "I can't get there. I'll keep trying.\nSomething's in the way. I'll keep trying, quietly.\nStill blocked. I'll try again.\nBlocked again. I'll keep at it.\nI stood there a while. There's no way through.\nNo way to my work. I didn't like to say.\nI couldn't get there. I went back quietly."),
                    Tr.s("screen.dynamicvillages.diary.w.t.reach.quick",
                            "Can't get through! So slow!\nBlocked. Again.\nNo way through. Annoying.\nRan there. Blocked. Ran back.\nI'd have been done by now if I could get through!\nBlocked! What a waste of a run."),
                    Tr.s("screen.dynamicvillages.diary.w.t.reach.steady",
                            "Can't get there yet. I'll find a way.\nBlocked for now. Patience.\nI tried one way, then the next. All blocked.\nNo way through yet. I'll look again later.\nI took my time looking. There's no path."),
                    null);
            case PAUSED -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.paused",
                    "My work is on hold.\nWork's been paused.\nNothing to do till work starts again.\nMy job's stopped for now."),
                    Tr.s("screen.dynamicvillages.diary.w.t.paused.hard",
                            "My work is on hold, and I hate standing still.\nPaused again! I want to get going.\nOn hold. I'm itching to start."),
                    Tr.s("screen.dynamicvillages.diary.w.t.paused.easy",
                            "Work's on hold. A little rest, then.\nPaused. Fine by me.\nOn hold. More time for naps."),
                    Tr.s("screen.dynamicvillages.diary.w.t.paused.chatty",
                            "Work's on hold. Plenty of time to chat!\nPaused! Time to catch up with friends."),
                    Tr.s("screen.dynamicvillages.diary.w.t.paused.quiet",
                            "Work's on hold. A quiet day.\nPaused. I don't mind the quiet."),
                    null, null, null);
            case DUG_OUT -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.dug_out",
                    "The mine is dug out.\nNothing left to dig down there.\nBare walls all the way down the mine.\nI knocked on every wall. The mine has nothing left.\nI went down to dig and came back up with nothing.\nThe mine has given all it had."),
                    null, null, null, null, null, null, null);
            case FULL -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.full",
                    "No room to put my things.\nStorage is full.\nNowhere to put my work.\nEvery chest is full.\nMy arms are full and the chests are too.\nStorage is stuffed full.\nNowhere left to put things."),
                    Tr.s("screen.dynamicvillages.diary.w.t.full.hard",
                            "My arms are full and there's nowhere to put it all!\nSo much work done, and nowhere to put it!\nAll that work, and no room for it."),
                    Tr.s("screen.dynamicvillages.diary.w.t.full.easy",
                            "No room in storage. I'll hang on to it.\nFull storage. I'll hold on to it a while."),
                    Tr.s("screen.dynamicvillages.diary.w.t.full.chatty",
                            "Told everyone: the storage is full!\nAsked around for space. Everything's full!"),
                    Tr.s("screen.dynamicvillages.diary.w.t.full.quiet",
                            "No room anywhere. I'll carry it for now.\nStorage is full. I didn't want to complain."),
                    null, null, null);
            case LOW -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.low",
                    "I feel low today.\nNot a good day for me.\nEverything feels heavy today.\nI'm not myself today.\nA grey sort of day inside.\nMy smile stayed in bed today.\nI don't feel like much today.\nEverything's a bit too much today.\nI'm out of sorts.\nThere's a cloud over me today."),
                    Tr.s("screen.dynamicvillages.diary.w.t.low.hard",
                            "Feeling low. Hard to keep going.\nFeeling down. I couldn't bring myself to work.\nI can't get going today. That's not like me.\nI looked at my work and just couldn't.\nI'm low. I'd work it off if I could."),
                    Tr.s("screen.dynamicvillages.diary.w.t.low.easy",
                            "Feeling low. Even resting doesn't help.\nFeeling down. A nap didn't help.\nI took it easy, and it still felt heavy.\nNot even a sunny spot helped.\nFeeling low. The chair was no comfort."),
                    Tr.s("screen.dynamicvillages.diary.w.t.low.chatty",
                            "Feeling low. Nobody to cheer me up.\nFeeling down. I could use a good talk.\nI'm low. I didn't want to talk to anyone. Me!\nFeeling down. I need someone to listen.\nI'm not myself. I've hardly said a word!"),
                    Tr.s("screen.dynamicvillages.diary.w.t.low.quiet",
                            "Feeling low. I kept it to myself.\nA gloomy day. I kept to myself.\nI'm low. I didn't tell anyone.\nA heavy day. I said I was fine.\nNot a good day. I stayed out of the way."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.t.low.child",
                            "I'm sad today.\nI don't feel happy today.\nI want a hug.\nI don't want to play today.\nEverything is boring and sad.\nI sat in a corner today."));
        };
    }

    /** What it asks for, plainly: what, and where. Matches the reason's fix on the villager screen. One wording each. */
    static String ask(WorkReason reason) {
        return switch (reason) {
            case NEEDS_AXE -> Tr.s("screen.dynamicvillages.diary.ask.axe", "Could someone put an axe in storage?");
            case NEEDS_PICKAXE -> Tr.s("screen.dynamicvillages.diary.ask.pickaxe", "Could someone put a pickaxe in storage?");
            case NEEDS_HOE -> Tr.s("screen.dynamicvillages.diary.ask.hoe", "Could someone put a hoe in storage?");
            case NEEDS_SHOVEL -> Tr.s("screen.dynamicvillages.diary.ask.shovel", "Could someone put a shovel in storage?");
            case NEEDS_SHEARS -> Tr.s("screen.dynamicvillages.diary.ask.shears", "Could someone put shears in storage?");
            case NEEDS_BUCKET -> Tr.s("screen.dynamicvillages.diary.ask.bucket", "Could someone put an empty bucket in storage?");
            case NEEDS_SWORD -> Tr.s("screen.dynamicvillages.diary.ask.sword", "Could someone put a sword in storage?");
            case NEEDS_LEAD -> Tr.s("screen.dynamicvillages.diary.ask.lead", "Could someone put a lead in storage?");
            case WEAK_AXE -> Tr.s("screen.dynamicvillages.diary.ask.weak_axe", "The big trees need an iron axe or better. One in storage, please.");
            case WEAK_AXE_SWITCHED_OFF -> Tr.s("screen.dynamicvillages.diary.ask.weak_axe_off", "Could someone let me use a better axe on my Settings page?");
            case NEEDS_SEEDS -> Tr.s("screen.dynamicvillages.diary.ask.seeds", "Some seeds in storage, please.");
            case NEEDS_BONE_MEAL -> Tr.s("screen.dynamicvillages.diary.ask.bone_meal", "Some bone meal or bones in storage, please.");
            case NO_INGREDIENTS -> Tr.s("screen.dynamicvillages.diary.ask.ingredients", "Some wheat, meat, potatoes or carrots in storage, please.");
            case NEEDS_ANIMAL_FEED -> Tr.s("screen.dynamicvillages.diary.ask.feed", "Some wheat, seeds or carrots in storage for the animals, please.");
            case NEEDS_BOOKS -> Tr.s("screen.dynamicvillages.diary.ask.books", "Some books in storage, please, or paper and leather.");
            case NEEDS_LAPIS -> Tr.s("screen.dynamicvillages.diary.ask.lapis", "Some lapis in storage, please.");
            case NO_FOOD -> Tr.s("screen.dynamicvillages.diary.ask.food", "Please, we need food in storage!");
            case STARVING -> Tr.s("screen.dynamicvillages.diary.ask.starving", "Please put food in storage, right away!");
            case FOOD_UNREACHABLE -> Tr.s("screen.dynamicvillages.diary.ask.food_reach", "There's food, but I can't reach the chests. Please clear the way!");
            case NO_BED -> Tr.s("screen.dynamicvillages.diary.ask.bed", "A free bed in a house would mean a lot.");
            case NO_WORKPLACE -> Tr.s("screen.dynamicvillages.diary.ask.workplace", "Please build my workplace, with its token by the door.");
            case NO_RANCH -> Tr.s("screen.dynamicvillages.diary.ask.ranch", "Please build a pen with a Ranch token on it.");
            case NO_BUTCHERY -> Tr.s("screen.dynamicvillages.diary.ask.butchery", "Please build me a room with a Butchery token by its door.");
            case NO_CHOPPING_BLOCK -> Tr.s("screen.dynamicvillages.diary.ask.chopping_block", "The Butchery needs a chopping block. Please place one.");
            case NO_ENCHANTING_TABLE -> Tr.s("screen.dynamicvillages.diary.ask.enchanting_table", "Please put an enchanting table in the library.");
            case NO_FREE_LECTERN -> Tr.s("screen.dynamicvillages.diary.ask.lectern", "Please put one more lectern in a school room.");
            case NEEDS_BOOKSHELVES -> Tr.s("screen.dynamicvillages.diary.ask.bookshelves", "More bookshelves around my table would help.");
            case NO_FARMLAND -> Tr.s("screen.dynamicvillages.diary.ask.farmland", "Please till some dirt next to water in the village.");
            case WORK_UNREACHABLE -> Tr.s("screen.dynamicvillages.diary.ask.work_reach", "Please check the way to my work: a wall, water, a fence or a missing door?");
            case BUTCHERY_TOO_FAR -> Tr.s("screen.dynamicvillages.diary.ask.butchery_far", "Please build the Butchery closer to the pens.");
            case BUTCHERY_PAUSED -> Tr.s("screen.dynamicvillages.diary.ask.butchery_paused", "Please fix the Butchery room, then press Try again now on its token.");
            case MINE_PAUSED -> Tr.s("screen.dynamicvillages.diary.ask.mine_paused", "Please press Resume this mine on its token.");
            case MINE_DUG_OUT -> Tr.s("screen.dynamicvillages.diary.ask.mine_dug_out", "Please make my mine bigger, or set up a new one.");
            case STORAGE_FULL -> Tr.s("screen.dynamicvillages.diary.ask.storage_full", "Please add chests to a storage room, or empty one.");
            case PACK_FULL -> Tr.s("screen.dynamicvillages.diary.ask.pack_full", "My pack is too full for what I make. Could you take a look?");
            case UNHAPPY -> Tr.s("screen.dynamicvillages.diary.ask.unhappy", "Good food, my own bed, some free time or friends would cheer me up.");
            default -> "";
        };
    }

    // ---------------------------------------------------------------------
    // Feelings (FELT topics)
    // ---------------------------------------------------------------------

    static String feltSchoolTeacher() {
        return Tr.s("screen.dynamicvillages.diary.w.f.school.teacher",
                "Taught my class today.\nThe children learned well today.\nA good lesson today.\nThe little ones listened well.\nTaught them something new today.");
    }

    /** A new memory's words, or null for a topic the diary leaves out. */
    @Nullable
    static DiaryWords.W felt(String topic) {
        return switch (topic) {
            case "RAIN" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.rain",
                    "It started to rain.\nRain came in.\nThe rain started.\nGrey skies and rain.\nThe first drops of rain fell.\nRain, pattering down.\nClouds rolled in. Rain.\nThe sky opened up.\nA soft rain began.\nRain again.\nIt rained. The roofs drummed.\nRain. Everything smelled fresh.\nPuddles everywhere."),
                    Tr.s("screen.dynamicvillages.diary.w.f.rain.hard", "Rain started. It won't stop me.\nRain. I've got a coat."),
                    Tr.s("screen.dynamicvillages.diary.w.f.rain.easy", "Rain on the roof. Lovely sound.\nRain! A good excuse to slow down."),
                    Tr.s("screen.dynamicvillages.diary.w.f.rain.chatty", "Rain! Everyone ran for cover.\nRain! We all huddled under a roof."),
                    Tr.s("screen.dynamicvillages.diary.w.f.rain.quiet", "Rain. Good weather for staying in.\nThe rain made everything quiet."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.rain.child", "Rain! Puddles!\nSplashed in the puddles!\nI caught raindrops on my tongue!"));
            case "STORM" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.storm",
                    "A storm rolled in.\nThunder! A storm's here.\nA big storm started.\nLightning lit up the sky.\nThe wind howled. A storm.\nDark clouds and thunder.\nThe storm shook the windows.\nA storm. The whole sky growled.\nThunder rolled over the roofs.\nWind and thunder, all at once."),
                    Tr.s("screen.dynamicvillages.diary.w.f.storm.hard", "Storm or not, there's work to do.\nA storm. Worked through it."),
                    Tr.s("screen.dynamicvillages.diary.w.f.storm.easy", "Waited out the storm indoors.\nA storm. Perfect for staying in."),
                    Tr.s("screen.dynamicvillages.diary.w.f.storm.chatty", "That thunder! Everyone jumped.\nWhat a storm! We all talked about it."),
                    Tr.s("screen.dynamicvillages.diary.w.f.storm.quiet", "Stayed in through the storm.\nA storm. I kept my head down."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.storm.child", "The thunder was so loud!\nI hid from the thunder.\nI counted the seconds after the lightning!"));
            // Remembered after the day's first finished job: more may follow, so nothing about the whole day's work.
            case "WORK_DONE" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.work_done",
                    "One job done.\nThe first job of the day, done.\nA good start on the work.\nSome work behind me already.\nThat's one thing done.\nOne thing off today's list.\nGot something done.\nThat's a start."),
                    Tr.s("screen.dynamicvillages.diary.w.f.work_done.hard", "One job done, and done well.\nA good start. That's how I like it.\nThat's one done. I could do ten more.\nOne done. On to the next.\nFirst job done. My hands are warm now."),
                    Tr.s("screen.dynamicvillages.diary.w.f.work_done.easy", "One job done. That'll do for now.\nGot something done. I'm as surprised as you.\nOne job done, and I'm still awake.\nOne thing done. No need to overdo it.\nThat's one job. I didn't even hurry."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.work_done.quick", "One done already!\nFirst job, done. Fast.\nOne job done in one go.\nThat's one. What's next?\nOne done before I noticed."),
                    Tr.s("screen.dynamicvillages.diary.w.f.work_done.steady", "One job done, bit by bit.\nOne thing done, and done properly.\nA good start, without rushing.\nOne done. No corners cut.\nOne thing finished. Now the next one."),
                    null);
            case "SKILL_UP" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.skill",
                    "Getting better at my job.\nI'm getting the hang of this.\nGot a little better today.\nLearned a new trick today.\nMy hands know the work better now.\nI'm improving. I can feel it.\nGetting good at this.\nEach day a little better.\nSomething clicked today.\nI did it better than last week.\nWhat used to be hard is easy now.\nI surprised myself today."),
                    Tr.s("screen.dynamicvillages.diary.w.f.skill.hard", "All that work is paying off. I'm getting better!\nPractice, practice. It's working.\nBetter every day. That's what the work is for.\nI put the hours in, and it shows.\nGetting good at this. Not good enough yet."),
                    Tr.s("screen.dynamicvillages.diary.w.f.skill.easy", "Getting better without even trying. Nice.\nI got better at my job. I must have been half asleep.\nBetter at my job, and I didn't even break a sweat.\nIt gets easier. I like easier.\nTurns out I'm good at this. Who knew?"),
                    Tr.s("screen.dynamicvillages.diary.w.f.skill.chatty", "Told everyone I'm getting better at my job!\nI'm improving! I told everyone.\nI'm getting really good! Just ask anyone. I've told them all!\nBetter at my job today! I'll be hard to live with.\nDid you see that? I'm getting good at this!"),
                    Tr.s("screen.dynamicvillages.diary.w.f.skill.quiet", "I'm getting better. I noticed, that's enough.\nBetter at my work today. Nobody has to know.\nI got something right today that I never got right before.\nA little better. I allowed myself a smile."),
                    Tr.s("screen.dynamicvillages.diary.w.f.skill.quick", "Getting quicker at this.\nFaster every day.\nSame work, half the time.\nMy hands are faster than my head now.\nQuicker today than yesterday."),
                    Tr.s("screen.dynamicvillages.diary.w.f.skill.steady", "Practice pays. I'm getting better.\nBit by bit, I'm getting good.\nSlowly does it, and slowly I get better.\nA little better today. That's how it goes.\nDay after day, and now I can see it."),
                    Tr.s("screen.dynamicvillages.diary.w.f.skill.child", "I learned something new!\nI'm getting so smart!\nI can do it now! All by myself!\nI got better at something today!\nI know more than yesterday!"));
            case "GOOD_MEAL" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.good_meal",
                    "That hit the spot.\nA good meal.\nThat was tasty.\nVery nice.\nDelicious.\nJust what I needed.\nThat was a fine meal.\nLovely and filling.\nI could eat that every day.\nNow that's food.\nIt tasted as good as it smelled.\nI wiped the plate clean."),
                    Tr.s("screen.dynamicvillages.diary.w.f.good_meal.hard", "Good food. I can work on that.\nThat'll keep me going till dark.\nA worker's meal, that was.\nStrength for the rest of the day.\nThat was worth stopping for."),
                    Tr.s("screen.dynamicvillages.diary.w.f.good_meal.easy", "A proper meal. Bliss.\nSo good. I could nap now.\nLoosened my belt after that.\nA meal like that needs a sit down after.\nGood food, no hurry. Perfect.\nI'd get up for that. Slowly."),
                    Tr.s("screen.dynamicvillages.diary.w.f.good_meal.chatty", "So good that I stopped talking for a minute!\nI told the cook it was lovely. Twice.\nA meal worth talking about!\nI'll be telling people about that one.\nGood food gives you something to talk about."),
                    Tr.s("screen.dynamicvillages.diary.w.f.good_meal.quiet", "Good. I didn't need company for that.\nA good meal needs no words.\nI enjoyed that, quietly.\nSimple and good.\nA nod to the cook for that."),
                    Tr.s("screen.dynamicvillages.diary.w.f.good_meal.quick", "Good, and gone.\nI barely tasted it, but it was good.\nDown in four bites. Lovely.\nFast food, good food."),
                    Tr.s("screen.dynamicvillages.diary.w.f.good_meal.steady", "Every bite was worth it.\nI took my time, and it was worth it.\nA good, honest meal.\nWarm, filling, just right."),
                    Tr.s("screen.dynamicvillages.diary.w.f.good_meal.child", "Yummy!\nSo good!\nI licked the plate!\nCan I have that again?\nIt was so yummy I did a little dance!\nMy tummy says thank you!\nEven the green bits were good!"));
            case "FAVOURITE_MEAL" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.favourite",
                    "My favourite! What a treat.\nMy favourite food!\nThe best food there is.\nMy favourite. Made my day.\nOh, my favourite!\nMy favourite! Lucky me.\nMy favourite! I ate slowly to make it last.\nMy favourite. The day can't go wrong now.\nSomebody up there likes me. My favourite food!\nI'd know that taste anywhere. My favourite."),
                    Tr.s("screen.dynamicvillages.diary.w.f.favourite.hard", "My favourite! I've earned that.\nMy favourite. I could do a week's work on that.\nMy favourite food. Now I can do anything.\nMy favourite! Worth every hour of work."),
                    Tr.s("screen.dynamicvillages.diary.w.f.favourite.easy", "My favourite! I closed my eyes and chewed.\nMy favourite, and nowhere to be. Heaven.\nMy favourite food. I sighed out loud.\nMy favourite! I may not move for an hour."),
                    Tr.s("screen.dynamicvillages.diary.w.f.favourite.chatty", "My favourite food! I told everyone.\nMy favourite! Everyone heard about it.\nMy favourite! I couldn't stop talking about it!\nGuess who had their favourite food? Me!\nMy favourite food! I'd have shared, but no.\nMy favourite! I'll be talking about this for days!"),
                    Tr.s("screen.dynamicvillages.diary.w.f.favourite.quiet", "My favourite. Savoured every bite.\nMy favourite, enjoyed in peace.\nMy favourite. I smiled at my plate.\nMy favourite. I didn't tell anyone. More for me.\nMy favourite. A small, good moment.\nMy favourite food. No words needed."),
                    Tr.s("screen.dynamicvillages.diary.w.f.favourite.quick", "My favourite! It didn't last long.\nMy favourite. I ate it and looked for more.\nMy favourite food! Gone in a blink.\nMy favourite! For once I slowed down."),
                    Tr.s("screen.dynamicvillages.diary.w.f.favourite.steady", "My favourite. I made it last.\nMy favourite, one small bite at a time.\nMy favourite food. Always has been.\nMy favourite. Some things never let you down."),
                    Tr.s("screen.dynamicvillages.diary.w.f.favourite.child", "My favourite!!\nMy most favourite food ever!\nMy favourite! I ate it super slowly!\nMy favourite! Best food in the whole world!\nIt was my favourite and I had ALL of it!\nMy favourite! I want it every day for ever!\nMy favourite! I hugged the plate!"));
            case "BORING_FOOD" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.boring",
                    "The same food again. I'm getting tired of it.\nThis again...\nThat again.\nI could do with something different.\nAgain? Really?\nSame food. Again. And again.\nI know this meal by heart.\nThe same food, the same plate, the same me.\nI'd give a lot for something new to eat.\nMy tongue fell asleep.\nDoes the kitchen know any other food?"),
                    Tr.s("screen.dynamicvillages.diary.w.f.boring.hard", "The same food. It fills the belly, that's all.\nThe same again. I ate it and got on with things.\nI could cook this in my sleep by now."),
                    Tr.s("screen.dynamicvillages.diary.w.f.boring.easy", "The same again. Even chewing got dull.\nThe same food. I nearly nodded off.\nI'd get up for something new. Not for this."),
                    Tr.s("screen.dynamicvillages.diary.w.f.boring.chatty", "The same food again! Everyone's tired of it.\nSame food again! I said so, loudly.\nThe same food again! I had a lot to say about it.\nSame food! I asked around, everyone's bored of it!\nThe same again! I've run out of jokes about it."),
                    Tr.s("screen.dynamicvillages.diary.w.f.boring.quiet", "Same food again. I won't complain... much.\nThe same again. Fine.\nThe same food. I ate it and said nothing.\nAgain. I chewed quietly.\nThe same again. I sighed, but only a little."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.boring.child", "Not this again...\nI want something else!\nThis again? Yuck.\nIt's always the same food!\nI pushed it round my plate."));
            case "SPOILED_FOOD" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.spoiled",
                    "It was spoiled. Yuck.\nThat tasted off.\nUgh, that was bad.\nShouldn't have eaten that.\nMy stomach didn't like that."),
                    null, null, null, null, null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.spoiled.child", "Yuck! It was bad.\nEw! Gross!"));
            case "CARED_FOR" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.cared",
                    "Someone looked after me today. That was kind.\nGot looked after. I feel better.\nSomeone helped me feel better.\nKindness today. It helped.\nSomeone was kind to me today.\nSomebody took care of me today. It helped.\nI was looked after today. I won't forget it.\nA kind hand today. I needed that."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.cared.chatty", "Someone looked after me today. I said thank you twice!\nGot looked after! I told everyone how kind it was."),
                    Tr.s("screen.dynamicvillages.diary.w.f.cared.quiet", "Someone looked after me. I didn't ask, but I'm glad.\nA bit of care today. It meant a lot."),
                    null, null, null);
            case "LONELY" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.lonely",
                    "Lonely today. Nobody to talk to.\nA lonely day.\nI missed having someone to talk to.\nNobody came by.\nToo quiet today. Lonely.\nNobody to share the day with.\nNot one good talk all day.\nI ate, I worked, I spoke to nobody.\nThe day was long without a friendly word."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.lonely.chatty", "Nobody to talk to all day. That's the worst.\nNot a single chat today. Awful."),
                    Tr.s("screen.dynamicvillages.diary.w.f.lonely.quiet", "Alone all day. Even I missed some company.\nToo alone, even for me."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.lonely.child", "Nobody wanted to play.\nI played alone today."));
            case "CROWDED" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.crowded",
                    "Too many people in here.\nSo crowded!\nNo room to move.\nElbows everywhere.\nPacked in tight today.\nCouldn't turn around without bumping into someone.\nSomebody stood on my foot.\nToo many people, not enough room.\nIt was a squeeze in there.\nStanding room only.\nI had to wait for people to move.\nFull to the door."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.crowded.chatty", "So many people! Fun, but cramped.\nPacked in like fish! Lots to talk about, though.\nShoulder to shoulder! I heard three stories at once.\nPacked! I love a full house, but my toes don't.\nSo many people that I couldn't pick who to talk to!\nCrowded! At least nobody was lonely.\nIt was so full I had to shout to be heard.\nEveryone in one place! Loud, hot and lovely."),
                    Tr.s("screen.dynamicvillages.diary.w.f.crowded.quiet", "Too crowded. I need some space.\nToo many people. I wanted to hide.\nSo many voices. I looked for the door.\nPacked in. I counted the minutes.\nI'd have liked half the people.\nToo full. I kept to the wall.\nEveryone at once. I needed air.\nCrowds wear me out."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.crowded.child", "So many big people! I could only see knees.\nIt was so full I got squished!\nEverybody's in here! I crawled under the table.\nToo many legs in the way!\nI got lost in all the people for a bit."));
            case "MAYOR_VISIT" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.mayor",
                    "The Mayor came by.\nSaw the Mayor today.\nThe Mayor stopped by.\nThe Mayor checked on us.\nThe Mayor came round today.\nThe Mayor had a word with me today.\nThe Mayor came to see how things were going.\nHad a visit from the Mayor."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.mayor.chatty", "The Mayor came by! We had a good talk.\nThe Mayor! I told them everything."),
                    Tr.s("screen.dynamicvillages.diary.w.f.mayor.quiet", "The Mayor came by. I nodded politely.\nThe Mayor visited. I kept it short."),
                    null, null, null);
            case "TRADED" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.traded",
                    "Did some trading today.\nTraded a few things.\nMade a trade today.\nSwapped a few things."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.traded.chatty", "Did some trading. Good haggling!\nA trade, and a good chat with it."),
                    null, null, null, null);
            case "SCHOOL_DAY" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.school",
                    "A day at school.\nSchool today."),
                    null, null, null, null, null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.school.child",
                            "School today. I learned a lot!\nSchool! The teacher was nice.\nWe learned about numbers today!\nSchool was fun today."));
            case "DANGER" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.danger",
                    "That was close. I'm still shaking.\nDanger came too close today.\nA scary moment today.\nMy heart's still racing."),
                    Tr.s("screen.dynamicvillages.diary.w.f.danger.hard", "Danger came close. I stood my ground."),
                    Tr.s("screen.dynamicvillages.diary.w.f.danger.easy", "Too much excitement for one day."),
                    Tr.s("screen.dynamicvillages.diary.w.f.danger.chatty", "Did you see that?! So scary.\nWhat a fright! Everyone's talking about it."),
                    Tr.s("screen.dynamicvillages.diary.w.f.danger.quiet", "That scared me. I hid."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.danger.child", "I was so scared!\nThere was a monster!"));
            case "INJURY" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.injury",
                    "Got hurt today. It still aches.\nI got hurt. Ow.\nHurt myself today.\nOuch. That'll bruise."),
                    Tr.s("screen.dynamicvillages.diary.w.f.injury.hard", "Got hurt, but I'll be fine.\nA scratch. Back to work."),
                    null, null, null, null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.injury.child", "I got hurt. Ouch.\nI scraped my knee."));
            case "MISERY" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.misery",
                    "A miserable day.\nEverything went wrong today.\nA rotten day, all round.\nNothing went right.\nI couldn't find one good thing about today.\nA bad day from start to finish.\nI'd like to take this day back.\nEverything felt grey today.\nI sighed a lot today."),
                    null, null, null, null, null, null, null);
            default -> null;
        };
    }

    /** The day's haul passed a good amount of one thing. */
    static DiaryWords.W haul(int count, String item) {
        return new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.haul",
                "A good haul today: %1$s %2$s.\nPut away %1$s %2$s. Not bad.\n%1$s %2$s in storage today.\nBrought in %1$s %2$s.\nA fine haul: %1$s %2$s.\n%1$s %2$s stacked in storage.\nBrought home %1$s %2$s.\nA pile of %1$s %2$s in storage.\n%1$s %2$s. A good day's take.", count, item),
                Tr.s("screen.dynamicvillages.diary.w.haul.hard", "Put away %1$s %2$s today. Good work.\n%1$s %2$s in storage. Proud of that.\n%1$s %2$s. I'll beat that tomorrow.", count, item),
                Tr.s("screen.dynamicvillages.diary.w.haul.easy", "%1$s %2$s put away. Not bad at all.\n%1$s %2$s, and I didn't even rush.", count, item),
                Tr.s("screen.dynamicvillages.diary.w.haul.chatty", "%1$s %2$s! I'll tell everyone.\nBrought in %1$s %2$s! Wait till they hear.", count, item),
                Tr.s("screen.dynamicvillages.diary.w.haul.quiet", "%1$s %2$s put away, quietly.\n%1$s %2$s. Nobody saw, but I know.", count, item),
                Tr.s("screen.dynamicvillages.diary.w.haul.quick", "%1$s %2$s already. Fast!\n%1$s %2$s. Quick work.", count, item),
                Tr.s("screen.dynamicvillages.diary.w.haul.steady", "%1$s %2$s, bit by bit.\n%1$s %2$s, one at a time.", count, item),
                null);
    }

    // ---------------------------------------------------------------------
    // Bedtime thoughts
    // ---------------------------------------------------------------------

    static String nightRaidWon() {
        return Tr.s("screen.dynamicvillages.diary.w.night.raid_won",
                "The raiders are gone. I can breathe.\nWe beat the raiders. Proud of us.\nSafe again. We won.\nThe raid is over, and we're still here.\nWe stood together and won.");
    }

    static String nightRaidLost() {
        return Tr.s("screen.dynamicvillages.diary.w.night.raid_lost",
                "We lost to the raiders. I can't sleep.\nThe raiders won. I keep thinking about it.\nA dark day. The raiders beat us.\nI can still hear the horns.\nWe lost today. It hurts.");
    }

    static String nightLoss(String name) {
        return Tr.s("screen.dynamicvillages.diary.w.night.loss",
                "I keep thinking about %1$s.\nI'll miss %1$s.\nThe village feels empty without %1$s.\nGoodnight, %1$s, wherever you are.\nI wish %1$s were still here.", name);
    }

    static String nightBirth() {
        return Tr.s("screen.dynamicvillages.diary.w.night.birth",
                "A new baby in the village. A good day.\nA baby! The village is growing.\nA little one joined us today.\nThe village got a bit bigger today.\nA baby! Everyone's smiling.");
    }

    static DiaryWords.W nightHungry() {
        return new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.night.hungry",
                "Hungry again. Someone should fill the storage.\nWent to bed hungry. Again.\nHard to sleep on an empty stomach.\nMy stomach's keeping me awake.\nAnother hungry night.\nI dreamed of a full plate last time. Maybe again tonight.\nFood first tomorrow. Before anything else.\nMy stomach has a lot to say tonight."),
                null, null, null, null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.night.hungry.child", "I'm still hungry.\nMy tummy's grumbling.\nI dreamed about cake."));
    }

    static String nightNoBed() {
        return Tr.s("screen.dynamicvillages.diary.w.night.no_bed",
                "Another night without a bed.\nNo bed again. Maybe tomorrow.\nThe ground again tonight.\nI'd love a bed of my own.\nStars for a roof again.\nThe ground is hard. I'll manage.\nI hope there's a bed for me soon.\nNo bed tonight. Maybe tomorrow.");
    }

    static DiaryWords.W nightHaul() {
        return new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.night.haul",
                "Long day, but a good one.\nTired, but it was worth it.\nA busy day. A good one.\nMy arms ache. Good.\nI did a lot today.\nHeavy arms, light heart.\nA full day and a full storage.\nThat was a proper day's work."),
                Tr.s("screen.dynamicvillages.diary.w.night.haul.hard", "Worked hard today. Proud of it.\nA big day's work. More tomorrow.\nI gave it everything today.\nSore and satisfied.\nThat's how a day should go."),
                Tr.s("screen.dynamicvillages.diary.w.night.haul.easy", "Did more than I meant to. Time to rest.\nSo much work! I need a long sleep.\nAll that work! I hardly know myself.\nI worked. A lot. Let's not make a habit of it.\nMy feet would like a word with me."),
                null, null, null, null, null);
    }

    static DiaryWords.W nightFriend(String friend) {
        return new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.night.friend",
                "Good talk with %1$s today.\nGlad I saw %1$s today.\n%1$s made my day.\nThinking about what %1$s said.\nTime with %1$s. That was nice.\nI'm glad %1$s is around.\nI hope %1$s sleeps well too.\n%1$s said something funny today. I'm still smiling.\nA day with %1$s in it is a good day.", friend),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.night.friend.chatty", "Talking with %1$s was the best part of today!\nCan't wait to see %1$s again!\nI've already thought of ten things to tell %1$s tomorrow!\n%1$s and I could talk till morning!\nI'm still laughing about my chat with %1$s!", friend),
                Tr.s("screen.dynamicvillages.diary.w.night.friend.quiet", "A good chat with %1$s. That was enough.\n%1$s is good company.\nI like how quiet it can be with %1$s.\n%1$s doesn't mind when I say little. That's a friend.\nSaw %1$s today. The good kind of company.", friend),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.night.friend.child", "Playing with %1$s was the best!\n%1$s is my best friend!\nTomorrow I'm going to play with %1$s again!\n%1$s and me are a team!\nI told %1$s I'd see them tomorrow!", friend));
    }

    static String feelHungry() {
        return Tr.s("screen.dynamicvillages.diary.w.feel.hungry",
                "Went to bed hungry.\nMy stomach's growling as I fall asleep.\nHungry. Tomorrow I eat first.\nToo hungry to sleep well.\nI'll dream of bread tonight.\nMy belly kept me company tonight. Loudly.\nWent to sleep thinking of soup.\nNo full belly tonight.\nBed on an empty stomach.");
    }

    static DiaryWords.W feelLow() {
        return new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.feel.low",
                "A rough day. Tomorrow will be better.\nNot my best day.\nA hard day. Glad it's done.\nOne of those days.\nTomorrow's a fresh start.\nNot a day I'll miss.\nI'll be glad to turn this page.\nToday was heavy.\nI hope tomorrow is kinder.\nSome days are just like this."),
                Tr.s("screen.dynamicvillages.diary.w.feel.low.hard", "A rough day. I'll do better tomorrow.\nA bad day. I worked through it.\nNot good enough today. Tomorrow, then.\nA hard day. Hard days end too."),
                Tr.s("screen.dynamicvillages.diary.w.feel.low.easy", "A rough day. Best to sleep it off.\nNot a nice day. Blanket over my head.\nA bad day. Sleep fixes most things.\nEven my chair felt wrong today."),
                Tr.s("screen.dynamicvillages.diary.w.feel.low.chatty", "A rough day. I need a good talk tomorrow.\nA bad day. I didn't even feel like talking.\nNot a good day. Somebody cheer me up tomorrow!\nA rough one. I'll tell someone about it, that helps."),
                Tr.s("screen.dynamicvillages.diary.w.feel.low.quiet", "A rough day. Glad it's over.\nA bad day. I'd rather not write more.\nNot a good day. I kept it inside.\nLow today. The quiet didn't help."),
                Tr.s("screen.dynamicvillages.diary.w.feel.low.quick", "A bad day. At least it's over.\nI couldn't outrun this one.\nA rough day. On to the next."),
                Tr.s("screen.dynamicvillages.diary.w.feel.low.steady", "A bad day. They pass, like all days.\nA rough one. Tomorrow I'll start again.\nNot a good day. I'll sleep, and then we'll see."),
                Tr.s("screen.dynamicvillages.diary.w.feel.low.child", "I didn't like today.\nToday was a bad day. I want a hug.\nTomorrow has to be better.\nI was a bit sad today."));
    }

    static DiaryWords.W feelGood() {
        return new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.feel.good",
                "A good day.\nA fine day, all in all.\nA nice day. I'm happy.\nToday was kind to me.\nA good one. More like this, please.\nToday was a good one.\nA day I'd keep.\nToday went well.\nNothing to complain about. A good day.\nI'd call that a good day."),
                Tr.s("screen.dynamicvillages.diary.w.feel.good.hard", "Good, honest work today.\nA day well spent.\nTired in the good way.\nToday counted for something.\nA useful day. The best kind."),
                Tr.s("screen.dynamicvillages.diary.w.feel.good.easy", "A nice, easy day.\nA lovely, lazy day.\nNothing went wrong and nobody rushed me.\nA soft sort of day.\nGood day. Barely a worry in it."),
                Tr.s("screen.dynamicvillages.diary.w.feel.good.chatty", "A good day with good people.\nGood day, good friends.\nA good day. I've got stories for a week!\nWhat a lovely day. I want to tell someone!\nGood company, good day."),
                Tr.s("screen.dynamicvillages.diary.w.feel.good.quiet", "A good, quiet day.\nPeaceful and good.\nA small, good day.\nA good day. I'll keep it to myself.\nCalm and kind, today was."),
                Tr.s("screen.dynamicvillages.diary.w.feel.good.quick", "Good day. Fast day.\nA good day, over in a blink.\nBusy, fast and good.\nToday flew. I liked it.\nGood day. Next one, please."),
                Tr.s("screen.dynamicvillages.diary.w.feel.good.steady", "Slow day. Good day.\nA day in good order.\nEverything in its time. A good day.\nA calm, good day from start to end.\nToday went just as a day should."),
                Tr.s("screen.dynamicvillages.diary.w.feel.good.child", "Best day ever!\nToday was so fun!\nToday was the best!\nI want today again tomorrow!\nI had fun all day!\nToday gets a gold star!"));
    }

    static DiaryWords.W feelOk() {
        return new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.feel.ok",
                "An ordinary day.\nNothing special today.\nA plain sort of day.\nJust another day.\nNot bad, not great.\nA day like any other.\nIt was a day. It's done.\nToday was fine.\nSome days just go by.\nA middling sort of day."),
                Tr.s("screen.dynamicvillages.diary.w.feel.ok.hard", "Could have done more.\nDecent. Tomorrow, more.\nA fair day. I can do better.\nNot my best work, not my worst.\nFine. Tomorrow I'll push harder."),
                Tr.s("screen.dynamicvillages.diary.w.feel.ok.easy", "Nothing special. That's fine.\nA calm day. Fine by me.\nNothing much happened. Lovely.\nAn easy enough day.\nA day of not very much. I approve."),
                Tr.s("screen.dynamicvillages.diary.w.feel.ok.chatty", "Not much going on today.\nQuiet day. Not enough news.\nNothing worth telling twice.\nI've had days with more to tell.\nA plain day. I'll have to make it sound better."),
                Tr.s("screen.dynamicvillages.diary.w.feel.ok.quiet", "Nothing much. That suits me.\nA day without fuss.\nA plain day. I've no complaints.\nToday was quiet enough."),
                Tr.s("screen.dynamicvillages.diary.w.feel.ok.quick", "An ordinary day, quickly gone.\nNothing special. Next.\nToday went by while I was busy.\nA normal day at a normal run."),
                Tr.s("screen.dynamicvillages.diary.w.feel.ok.steady", "Another day. That's fine.\nSteady as ever.\nA day like the others. I like the others.\nOne more day, neatly done.\nToday went along at its own pace."),
                null);
    }

    // ---------------------------------------------------------------------
    // Page titles
    // ---------------------------------------------------------------------

    static String titleRaid() { return Tr.s("screen.dynamicvillages.diary.w.title.raid", "Raid day\nThe day of the raid\nA day of fighting"); }
    static String titleLoss() { return Tr.s("screen.dynamicvillages.diary.w.title.loss", "A sad day\nA day of loss\nA heavy day"); }
    static String titleBirth() { return Tr.s("screen.dynamicvillages.diary.w.title.birth", "A happy day\nA day of new life\nA joyful day"); }
    static String titleHungry() { return Tr.s("screen.dynamicvillages.diary.w.title.hungry", "A hungry day\nAn empty day\nA day without food\nEmpty plates\nA growling day"); }
    static String titleNoBed() { return Tr.s("screen.dynamicvillages.diary.w.title.no_bed", "Another night outside\nNo bed again\nA night under the stars\nThe ground again\nStill no bed\nA day without a bed\nNowhere to sleep\nNo bed of my own"); }
    static String titleStorm() { return Tr.s("screen.dynamicvillages.diary.w.title.storm", "A stormy day\nThunder and rain\nA wild day\nThe day the sky growled\nLoud skies"); }
    static String titleTrouble() { return Tr.s("screen.dynamicvillages.diary.w.title.trouble", "A hard day\nA frustrating day\nA day of trouble\nA tough day\nA day of sighs\nNot my day\nAn uphill day\nOne of those days"); }
    static String titleHaul() { return Tr.s("screen.dynamicvillages.diary.w.title.haul", "A long day of work\nA busy day\nA productive day\nA big day's work\nA heavy basket\nA full storage\nPlenty to carry\nA day that paid off"); }
    static String titleLonely() { return Tr.s("screen.dynamicvillages.diary.w.title.lonely", "A lonely day\nA quiet, lonely day\nA day on my own\nNobody about\nJust me today"); }
    static String titleRain() { return Tr.s("screen.dynamicvillages.diary.w.title.rain", "A rainy day\nA wet day\nA grey day\nA drizzly day\nRain on the roof\nA day of puddles\nUmbrella weather\nWet boots"); }
    static String titleMet() { return Tr.s("screen.dynamicvillages.diary.w.title.met", "A day of new faces\nA day of hellos\nNew friends\nA new face or two\nNew names to learn"); }
    static String titleGood() { return Tr.s("screen.dynamicvillages.diary.w.title.good", "A good day\nA bright day\nA lucky day\nA happy little day\nA day to keep\nA sunny sort of day\nEverything went right\nA day with a smile"); }
    static String titleWork() { return Tr.s("screen.dynamicvillages.diary.w.title.work", "A day of hard work\nA working day\nA full day\nBusy hands\nHands full\nWork, work, work\nNose to the grindstone\nA day of doing"); }

    // ---------------------------------------------------------------------
    // Round 15: short endings in a lean or a mood
    // ---------------------------------------------------------------------

    @Nullable
    static String leanEnd(DiaryVoice.Lean lean, DiaryVoice.Topic topic) {
        return switch (lean) {
            case HARD -> switch (topic) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.end.hard.work", "Tomorrow, more.\nNo slacking.\nWork's good for you.\nThere's always more to do.\nGood, solid work.");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.end.hard.rest", "Not too long, though.\nThen on with things.\nShort and sweet.");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.end.hard.food", "Fuel for work.\nNow, back to it.\nEnough to keep going.");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.end.hard.people", "Then back to work.\nNice, but work's waiting.");
                case NIGHT -> Tr.s("screen.dynamicvillages.diary.w.end.hard.night", "Early start tomorrow.\nRested for tomorrow's work.");
            };
            case EASY -> switch (topic) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.end.easy.work", "Then a nap, maybe.\nNo rush.\nIt wasn't so bad, once I'd started.\nI'll get there.\nGently does it.");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.end.easy.rest", "Bliss.\nI could do this all day.\nThe best part of the day.");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.end.easy.food", "Delicious.\nI could eat that again.\nNap time next.");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.end.easy.people", "Nice and easy.\nGood company, no rush.");
                case NIGHT -> Tr.s("screen.dynamicvillages.diary.w.end.easy.night", "Sleep, lovely sleep.\nThe pillow calls.");
            };
            case CHATTY -> switch (topic) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.end.chatty.work", "Told everyone about it!\nSaid hello to everyone on the way!\nI'll tell them all later!");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.end.chatty.rest", "Hoped someone would come by!\nAnyone around for a chat?");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.end.chatty.food", "Told everyone how good it was!\nBetter with company!");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.end.chatty.people", "I love a good chat!\nSo much to talk about!\nWe could have talked all day!");
                case NIGHT -> Tr.s("screen.dynamicvillages.diary.w.end.chatty.night", "So much to tell tomorrow!\nGoodnight, everyone!");
            };
            case QUIET -> switch (topic) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.end.quiet.work", "Nice and quiet...\nNobody bothered me...\nJust me and the work...");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.end.quiet.rest", "Peace, at last...\nSo still...");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.end.quiet.food", "In peace...\nAlone, and fine...");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.end.quiet.people", "That was enough talking...\nNow, some quiet...");
                case NIGHT -> Tr.s("screen.dynamicvillages.diary.w.end.quiet.night", "Quiet, finally...\nThe village sleeps...");
            };
            case QUICK -> switch (topic) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.end.quick.work", "Done. Next.\nNo time to waste.\nOn to the next thing.");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.end.quick.rest", "Short one.\nEnough rest.");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.end.quick.food", "Gone in a flash.\nDone eating.");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.end.quick.people", "Quick chat. Moving on.\nShort and sweet.");
                case NIGHT -> Tr.s("screen.dynamicvillages.diary.w.end.quick.night", "Out like a light.\nSleep. Fast.");
            };
            case STEADY -> switch (topic) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.end.steady.work", "One thing at a time.\nSlow and sure.\nNo need to hurry.");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.end.steady.rest", "Took my time.\nA calm moment.");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.end.steady.food", "No need to hurry.\nEvery bite counted.");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.end.steady.people", "Good to take time for people.\nA calm talk.");
                case NIGHT -> Tr.s("screen.dynamicvillages.diary.w.end.steady.night", "Slow day. Good day.\nAll in good order.");
            };
            case CHILD -> switch (topic) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.end.child.work", "I learned stuff!\nThe teacher smiled at me!");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.end.child.rest", "So fun!\nAgain tomorrow!");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.end.child.food", "Yum!\nMore please!");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.end.child.people", "We're friends now!\nBest day!");
                case NIGHT -> Tr.s("screen.dynamicvillages.diary.w.end.child.night", "Night night!\nSweet dreams, me!");
            };
            case PLAIN -> null;
        };
    }

    static String glumEnd(DiaryVoice.Topic topic) {
        return switch (topic) {
            case WORK -> Tr.s("screen.dynamicvillages.diary.w.end.glum.work", "Sigh.\nHard to care today.\nNot my day.");
            case REST -> Tr.s("screen.dynamicvillages.diary.w.end.glum.rest", "Didn't help much.\nStill feel heavy.");
            case FOOD -> Tr.s("screen.dynamicvillages.diary.w.end.glum.food", "Hard to enjoy it.\nTasted of nothing today.");
            case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.end.glum.people", "Didn't cheer me up much.\nI wasn't much company.");
            case NIGHT -> Tr.s("screen.dynamicvillages.diary.w.end.glum.night", "Long day.\nEnough of today.");
        };
    }

    static String brightEnd(DiaryVoice.Topic topic) {
        return switch (topic) {
            case WORK -> Tr.s("screen.dynamicvillages.diary.w.end.bright.work", "Feeling good!\nWhat a day!\nEverything's going right.");
            case REST -> Tr.s("screen.dynamicvillages.diary.w.end.bright.rest", "Feeling great.\nLife's good.");
            case FOOD -> Tr.s("screen.dynamicvillages.diary.w.end.bright.food", "Lovely!\nEven tastier today.");
            case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.end.bright.people", "That made my day!\nSuch good company.");
            case NIGHT -> Tr.s("screen.dynamicvillages.diary.w.end.bright.night", "A good one.\nSmiling as I fall asleep.");
        };
    }

    // ---------------------------------------------------------------------
    // Round 19: the day's facts, added after a line
    // ---------------------------------------------------------------------

    static String factHaul(int count, String item) {
        return Tr.s("screen.dynamicvillages.diary.w.fact.haul",
                "%1$s %2$s so far.\nThat's %1$s %2$s today.\n%1$s %2$s put away already.\nUp to %1$s %2$s now.\n%1$s %2$s, and the day's not over.\nI counted %1$s %2$s so far.\nAlready %1$s %2$s today.\n%1$s %2$s up to now.", count, item);
    }

    static String factAfterMeal() {
        return Tr.s("screen.dynamicvillages.diary.w.fact.after_meal",
                "Full belly, back to it.\nFed and ready.\nThat meal helped.\nGood to have eaten first.\nWork goes better on a full stomach.\nI had crumbs on my sleeve.\nFood first, then work. That's the rule.\nStill tasting that meal.");
    }

    static String factLateWork() {
        return Tr.s("screen.dynamicvillages.diary.w.fact.late_work",
                "Getting late, though.\nThe day's nearly done.\nNot long till evening.\nThe sun's getting low.\nAlmost evening already.\nThe shadows are getting long.\nOne last push before evening.\nWhere did the day go?");
    }

    static String factHomeLate() {
        return Tr.s("screen.dynamicvillages.diary.w.fact.home_late",
                "Home in the dark.\nHome after dark.\nLate home tonight.\nThe stars were out already.\nIt was dark when I got in.\nA long day. Home late.\nI needed a light to find my door.\nThe sun was long gone.");
    }

    static String factLateNight() {
        return Tr.s("screen.dynamicvillages.diary.w.fact.late_night",
                "Late night.\nWay past bedtime.\nIt's very late.\nUp far too late.\nI should have been asleep hours ago.\nTomorrow I'll feel this.\nUp later than I meant to be.\nNobody else was awake, I think.");
    }

    static String factUpEarly() {
        return Tr.s("screen.dynamicvillages.diary.w.fact.up_early",
                "Up before the sun.\nStill dark out.\nThe stars were still out.\nUp before the birds.\nUp earlier than usual.\nThe village was still dark.\nAwake before the sun had its boots on.\nI beat the sun today.");
    }

    static String factSleptIn() {
        return Tr.s("screen.dynamicvillages.diary.w.fact.slept_in",
                "Slept in a bit.\nLater than usual.\nOverslept a little.\nThe sun was well up.\nI stayed in bed a little too long.\nThe day had started without me.\nA late start today.\nMy pillow wouldn't let go of me.");
    }

    static String factMealCount(int meals) {
        return Tr.s("screen.dynamicvillages.diary.w.fact.meal_count",
                "That's meal number %1$s today.\n%1$s meals today. Hungry work.\nMeal number %1$s. Who's counting?\n%1$s meals so far today.\n%1$s meals and counting.\nI've eaten %1$s times today.\nNumber %1$s. I'm a good eater.\n%1$s times at the table today.", meals);
    }

    static String factLateLunch() {
        return Tr.s("screen.dynamicvillages.diary.w.fact.late_lunch",
                "A late lunch.\nFirst food all day!\nFinally, some food.\nAte late today.\nI nearly forgot to eat today.\nIt took me half the day to get to food.\nA long wait for a first bite.\nMy stomach had given up on me.");
    }

    // ---------------------------------------------------------------------
    // Round 20: each villager's habits for life (one option kept per villager)
    // ---------------------------------------------------------------------

    /** A pet phrase it now and then adds. */
    static String pet() {
        return Tr.s("screen.dynamicvillages.diary.w.habit.pet",
                "Onwards.\nLovely stuff.\nSuch is life.\nRight then.\nNot bad, not bad.\nGood, good.\nOh well.\nFancy that.\nThere we are.\nAnd so it goes.\nMustn't grumble.\nSplendid.\nThat's that.\nWell, well.\nCan't complain.\nBless it.\nFair enough.\nOn we go.\nHow about that.\nAll good.\nTime will tell.\nSuch is the day.\nNothing beats it.\nYou live and learn.\nThat'll do.\nCould be worse.\nSmall steps.\nSteady on.");
    }

    /** A morning greeting some villagers write before waking. */
    static String hello() {
        return Tr.s("screen.dynamicvillages.diary.w.habit.hello",
                "Morning, diary.\nRight, a new day.\nHello again, diary.\nWell, here we go.\nGood morning, me.\nAnother page, then.\nUp we get.\nAh, morning.\nHello, sunshine.\nGood morning, book.\nThere you are, diary.\nA fresh page. I like those.\nLet's see what today brings.\nMorning again.\nHello, day.\nNew day, new page.");
    }

    /** A bedtime sign-off after the last thought. */
    static String bye() {
        return Tr.s("screen.dynamicvillages.diary.w.habit.bye",
                "Night, diary.\nUntil tomorrow.\nSleep well, me.\nThat's all for today.\nMore tomorrow.\nGoodnight.\nTill the morning.\nRest now.\nEnough writing.\nSee you tomorrow, diary.\nThe end, for today.\nBedtime, diary.\nGoodnight, book.\nThat's my day.\nClosing the book now.\nCandle's nearly out.\nSo much for today.\nTill next time.\nMy eyes are closing.\nEnough for one day.");
    }
}
