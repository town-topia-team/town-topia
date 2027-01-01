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

    static String stillDays(String streak) {
        return Tr.s("screen.dynamicvillages.diary.w.still.days",
                "Day %1$s of this.\n%1$s days now.\nThat's %1$s days in a row.\n%1$s days and counting.\nStill going, %1$s days on.\nThis is day %1$s.\n%1$s days, and nothing has changed.\nI've counted: %1$s days.\n%1$s days of the same trouble.\nDay %1$s, and still waiting."
                        + "\n%1$s days. I'm used to it, and I don't like that.\nDay %1$s. I could draw it from memory.\n%1$s days. Somebody will help soon, I'm sure."
                        + "\nDay %1$s. Same trouble, new page.\nThat makes %1$s days.\n%1$s days. I've got more patience than I thought.\nDay %1$s. I keep hoping."
                        + "\nEvery day for %1$s days.", streak);
    }

    static String stillAgain() {
        return Tr.s("screen.dynamicvillages.diary.w.still.again",
                "Still not sorted.\nStill the same trouble.\nThis again.\nSame as yesterday.\nNothing's changed.\nStill stuck on this.\nYesterday's trouble is still here.\nAgain, yes. The same thing.\nNo luck since yesterday.\nIt didn't fix itself overnight."
                        + "\nIt was there yesterday. It's here today.\nI hoped it would be gone this morning.\nOne more day of the same.\nSlept on it. It's still there."
                        + "\nThe trouble got up before me.\nNo change there.\nYesterday I wrote about this, too.\nSee yesterday.");
    }

    /** When a trouble was over ({@link DiaryVoice#sorted}): in the middle or at the start of a sentence. */
    static String sortedWhen(int part) {
        return switch (part) {
            case -1 -> Tr.s("screen.dynamicvillages.diary.when.later", "after a while");
            case com.alex.test.village.brain.WorkJournal.MORNING -> Tr.s("screen.dynamicvillages.diary.when.morning", "later in the morning");
            case com.alex.test.village.brain.WorkJournal.AFTERNOON -> Tr.s("screen.dynamicvillages.diary.when.afternoon", "by the afternoon");
            case com.alex.test.village.brain.WorkJournal.EVENING -> Tr.s("screen.dynamicvillages.diary.when.evening", "by the evening");
            case com.alex.test.village.brain.WorkJournal.NIGHT -> Tr.s("screen.dynamicvillages.diary.when.night", "during the night");
            default -> Tr.s("screen.dynamicvillages.diary.when.next_morning", "the next morning");
        };
    }

    /** A child without a school that is ready (one may stand there with a hole in its wall); its own words, never a grown-up's workplace. */
    static String troubleSchool() {
        return Tr.s("screen.dynamicvillages.diary.w.t.school",
                "No school for me! I could play all day.\nI wish I had a school to go to. I want to learn things.\nNo school to go to. I have so many questions."
                        + "\nWho's going to teach me to count past twenty? I've no school to go to.\nNo school for me. I made up my own sums. They're all right, I think."
                        + "\nI want to go to school, but I can't yet.\nNo school. I can write my name, and that's all.\nNo school I can go to. I looked twice.");
    }

    static String askSchool() {
        return Tr.s("screen.dynamicvillages.diary.ask.school", "Could someone get a School ready for us, please? And find us a Teacher!");
    }

    /** ... and then it was seen on its way to class. */
    static String sortedSchool(String when) {
        return Tr.s("screen.dynamicvillages.diary.w.sorted.school",
                "And %1$s there was school after all!\nI did get to go to school %1$s!\nAnd %1$s it was school time. Really!\nSchool %1$s! I can't believe it.", when);
    }

    /** Seen at work again, and nothing of the trouble for an hour. */
    static DiaryWords.W sortedWork(String when) {
        return new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.sorted.work",
                "Sorted %1$s.\nI could work again %1$s.\n%1$s I was back at work.\nThat was over %1$s.\nI got going again %1$s.\n%1$s I could get on with it."
                        + "\nIt did get sorted %1$s.\nAnd %1$s it was all right again.\nBack to normal %1$s.\nIt came right %1$s.", when),
                Tr.s("screen.dynamicvillages.diary.w.sorted.work.hard", "Working again %1$s. At last!\n%1$s I was back at it. About time!"
                        + "\nSorted %1$s. Now I can make up for it.\nBack at it %1$s, and with a vengeance.", when),
                Tr.s("screen.dynamicvillages.diary.w.sorted.work.easy", "Over %1$s. I'd just got used to the rest.\nBack to work %1$s. Oh well."
                        + "\nAll right again %1$s. The rest was nice, though.", when),
                Tr.s("screen.dynamicvillages.diary.w.sorted.work.chatty", "Working again %1$s! Good news!\n%1$s I was back at work! What a relief!"
                        + "\nAll sorted %1$s! I'd got so used to complaining!\nIt was over %1$s! You should have heard me cheer!", when),
                Tr.s("screen.dynamicvillages.diary.w.sorted.work.quiet", "It was over %1$s. I was glad.\n%1$s I was working again. Good."
                        + "\nOver %1$s. No need to make anything of it.\nIt came right %1$s. I nodded.", when),
                null, null, null);
    }

    /** It has eaten since. */
    static DiaryWords.W sortedFood(String when) {
        return new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.sorted.food",
                "I got something to eat %1$s.\n%1$s I had food in my belly.\nI had a meal %1$s. Thank goodness.\n%1$s I had eaten. That's better."
                        + "\nI ate %1$s. The world came back.\n%1$s there was food for me. I ate every bit.\nMy stomach got its answer %1$s."
                        + "\nFed %1$s, at last.", when),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.sorted.food.chatty", "I got to eat %1$s! I could sing!", when),
                null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.sorted.food.child", "I got to eat %1$s!\n%1$s my tummy was happy again!"
                        + "\nI ate %1$s! I'm all better!\nI had food %1$s! I ate so fast!", when));
    }

    /** It lies in a bed after all. */
    static DiaryWords.W sortedBed() {
        return new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.sorted.bed",
                "I did get a bed in the end.\nA bed after all! What a relief.\nIn the end there was a bed for me.\nThen there was a bed after all."
                        + "\nI found a bed in the end. My bones are cheering.\nA bed. I sat on it for a while just to believe it.\nI got a bed, with a pillow and everything."
                        + "\nThere was a bed for me in the end. My back cried a little."),
                null, null, null, null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.sorted.bed.child", "I got a bed after all!\nA bed! A real bed!"
                        + "\nI have a bed! I'm going to jump on it! Once!\nThere was a bed for me! It's the best bed!"));
    }

    /** Its mood is up again. */
    static DiaryWords.W sortedLow(String when) {
        return new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.sorted.low",
                "I felt better %1$s.\n%1$s things looked brighter.\n%1$s I felt more like myself.\nMy smile was back %1$s."
                        + "\nMy heart got lighter %1$s.\n%1$s I caught myself humming.\nThe cloud moved on %1$s.\n%1$s it wasn't so bad any more.", when),
                null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.sorted.low.quiet", "It passed %1$s.\n%1$s it was lighter. I kept that to myself, too."
                        + "\nIt got better %1$s. I didn't say anything. I just felt it.\nThe heavy feeling went %1$s. Good.", when),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.sorted.low.child", "I felt better %1$s!\n%1$s I was happy again!"
                        + "\n%1$s I was all right again!\nI stopped being sad %1$s!", when));
    }

    static DiaryWords.W trouble(DiaryVoice.Trouble kind, com.alex.test.village.villagers.core.Profession job) {
        return switch (kind) {
            case LADDERS -> DiaryTroubleWords.ladders();
            case LADDER_SPOT -> DiaryTroubleWords.ladderSpot();
            case PIT -> DiaryTroubleWords.pit();
            case PIT_FULL -> DiaryTroubleWords.pitFull();
            case IRON -> DiaryTroubleWords.iron(job);
            case COPPER -> DiaryTroubleWords.copper();
            case MEND_IRON -> DiaryTroubleWords.mendIron();
            case MEND_COPPER -> DiaryTroubleWords.mendCopper();
            case PUMPKIN -> DiaryTroubleWords.pumpkin();
            case MATERIALS -> DiaryTroubleWords.materials();
            case BLOCKS -> DiaryTroubleWords.blocks();
            case TOOL -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.tool",
                    "I'm missing a tool.\nCan't work without the right tool.\nNo tool, no work.\nI need a tool for this.\nMy hands alone won't do it.\nWithout a tool I'm stuck.\nNo tool for me in storage.\nThe right tool would fix everything.\nCan't do my job with bare hands.\nI looked at my empty hands for a while.\nThe work's there. The tool isn't.\nYou can't do this job without the tool for it."
                            + "\nTwo good hands, and nothing in them.\nI can do the work, if somebody gives me something to do it with.\nI went to get my tool. There wasn't one for me."
                            + "\nToday I'm a worker without a tool. That's half a worker.\nAll I need is one tool.\nI made the movements. It isn't the same without the tool."
                            + "\nNothing in storage that I can work with."),
                    Tr.s("screen.dynamicvillages.diary.w.t.tool.hard",
                            "I could be working right now, but I'm missing a tool!\nItching to work, but no tool!\nAll this work waiting and no tool to do it.\nIt drives me mad: work to do and no tool.\nEvery hour without a tool is an hour wasted."
                        + "\nGive me a tool and stand back!\nI hate this. I'm ready, and I've got no tool.\nMy hands are twitching. One tool, that's all I ask!"),
                    Tr.s("screen.dynamicvillages.diary.w.t.tool.easy",
                            "No tool, so I took it easy.\nNo tool today. Not the worst thing.\nCan't work without a tool. Time for a nap?\nNo tool. I'll wait in the shade.\nNo tool. Well, the clouds are nice."
                        + "\nNo tool. My hands don't mind the rest.\nNo tool, no hurry."),
                    Tr.s("screen.dynamicvillages.diary.w.t.tool.chatty",
                            "I need a tool! I'll tell anyone who'll listen!\nAsk me what I need. Go on, ask me! A tool!\nA tool! My work for a tool!\nI could talk about my missing tool all day!"
                        + "\nHas anybody got a tool for me? Anybody?\nA worker without a tool! There's a joke in there, but it's on me!"),
                    Tr.s("screen.dynamicvillages.diary.w.t.tool.quiet",
                            "I didn't want to bother anyone, but I'm missing a tool.\nI hate to ask, but I need a tool.\nKept quiet about it, but I have no tool.\nI won't make a fuss, but I need a tool."
                        + "\nNo tool. I looked in storage and went away again.\nI need a tool. There, I've written it down."),
                    Tr.s("screen.dynamicvillages.diary.w.t.tool.quick",
                            "I'd be done by now with the right tool.\nSo much to do, and no tool to do it fast.\nNo tool. Wasting time."
                        + "\nNo tool! I'm only half as fast without it.\nAll dressed up for work, and no tool!"),
                    Tr.s("screen.dynamicvillages.diary.w.t.tool.steady",
                            "Waiting for the right tool. I can wait.\nNo tool yet. I'll be patient.\nNo tool. It'll come."
                        + "\nNo tool for now. One will turn up.\nI can't begin without a tool. I'll look again later."),
                    null);
            case SUPPLY -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.supply",
                    "I have nothing to work with.\nI don't have what I need.\nThere's none of what I need.\nNothing to work with today.\nNot a scrap to work with.\nMy hands are ready. The supplies aren't there.\nThe work's there. What I need for it isn't.\nI can't make something out of nothing.\nI looked for what I need. There isn't any."
                            + "\nI turned storage over with my eyes. It isn't there.\nEverything's ready but the one thing I need.\nI can't start without it, and there's none for me."
                            + "\nThe chests couldn't help me today.\nI know just what I need. That doesn't bring it here.\nI'm ready to begin, as soon as there's something to begin with."
                            + "\nWork needs something to work on."),
                    Tr.s("screen.dynamicvillages.diary.w.t.supply.hard",
                            "Ready to work, but nothing to work with!\nNo supplies, and I hate sitting still.\nI could do so much with a few supplies.\nNo supplies. Hands idle. I hate it."
                        + "\nNothing to work with! It hurts to watch the day go by.\nI'd have so much done by now, if I only had what I need."),
                    Tr.s("screen.dynamicvillages.diary.w.t.supply.easy",
                            "No supplies. Oh well.\nNo supplies. A little break, then.\nNothing to work with. I'll put my feet up."
                        + "\nNo supplies. The work and I are both having a rest.\nNothing to do it with, so I didn't do it."),
                    Tr.s("screen.dynamicvillages.diary.w.t.supply.chatty",
                            "I've got no supplies! Somebody should know!\nNo supplies, and I won't be quiet about it!\nSupplies! I need supplies! There, I said it!"
                        + "\nI can't work without supplies! I've explained this to three chests!\nNo supplies! Ask me what I need! I'll tell you twice!"),
                    Tr.s("screen.dynamicvillages.diary.w.t.supply.quiet",
                            "No supplies. I kept quiet about it, but...\nI didn't want to make a fuss, but I've got no supplies.\nNo supplies. I'll just wait."
                        + "\nThere's nothing for me to work with. I closed the chest again.\nI need a few things. I don't like to ask."),
                    Tr.s("screen.dynamicvillages.diary.w.t.supply.quick",
                            "No supplies! I could have been halfway done by now.\nAll set to go, and nothing to work with!\nNo supplies. What a waste of time."
                        + "\nNo supplies, no speed.\nI ran to storage for nothing. It isn't there."),
                    Tr.s("screen.dynamicvillages.diary.w.t.supply.steady",
                            "No supplies yet. I'll wait.\nNothing to work with. I'll wait it out.\nNo supplies. No rush."
                        + "\nNo supplies for now. I'll check again.\nI'd rather wait for the right things than start without them."),
                    null);
            case FOOD -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.food",
                    "There's nothing to eat.\nThe storage has no food.\nLooked for food. Found none.\nNo food anywhere.\nEmpty stomach, and nothing to put in it.\nNot a crumb in storage.\nThe chests are empty of food.\nNot a thing to eat in storage."
                            + "\nI opened every chest with my nose. Nothing.\nThere's nothing to eat for me here.\nA meal is only an idea just now.\nI'd eat anything. There isn't anything."
                            + "\nI looked at what's in storage. You can't eat any of it.\nMy stomach asked a question. Storage had no answer."
                            + "\nNothing to chew on but my thoughts."),
                    Tr.s("screen.dynamicvillages.diary.w.t.food.hard",
                            "Work is hard on an empty stomach.\nHungry. I'd work better with a meal in me.\nWorking hungry is hard work.\nHungry hands make slow work."
                        + "\nI can work without a lot of things. Not without food.\nNo food. My arms noticed."),
                    Tr.s("screen.dynamicvillages.diary.w.t.food.easy",
                            "My stomach won't stop growling.\nCan't relax on an empty stomach.\nNo food. Not even a snack."
                        + "\nNo food. I'm saving my strength by not moving it.\nNothing to eat. That takes the fun out of resting."),
                    Tr.s("screen.dynamicvillages.diary.w.t.food.chatty",
                            "No food! Somebody has to say it!\nI can't talk about anything but food.\nWhere's the food? I'll keep asking!\nNo food! Even I have no words for it. Well, two: I'm hungry."
                        + "\nIs there really nothing to eat? I asked, and my stomach asked louder!\nNo food! I'd write more, but I keep thinking about bread!"),
                    Tr.s("screen.dynamicvillages.diary.w.t.food.quiet",
                            "I didn't say anything, but I'm so hungry.\nHungry. I didn't want to complain.\nI kept my hunger to myself."
                        + "\nNothing to eat. My stomach talks more than I do.\nNo food. I drank some water and said nothing."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.t.food.child",
                            "I'm hungry and there's no food.\nWhere's all the food?\nMy tummy keeps rumbling."
                        + "\nI'm so hungry I could eat a whole pie!\nThere's nothing to eat! I looked!\nCan somebody make some food, please?"));
            case FOOD_REACH -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.food_reach",
                    "I know where the food is. I can't get to it.\nHungry, and the food is out of reach.\nThe food's there. The way to it isn't.\nSo close to a meal, and I can't get there.\nThere's food, and no way to it for me."
                            + "\nMy food is on the other side of something.\nI can nearly smell it. Nearly doesn't fill a stomach.\nThere's a meal with my name on it, and no road to it."
                            + "\nI looked for a way to the food. I found several that weren't.\nThere's food in this village. I just can't get to it."),
                    null, null, null, null, null, null, null);
            case STARVE -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.starve",
                    "I'm starving. I feel weak.\nSo hungry it hurts.\nI can barely stand, I'm so hungry.\nStarving. Everything's a blur.\nI need food. Badly."
                            + "\nI can't think of anything but food.\nMy knees shake. I need to eat.\nI'd trade everything I own for one meal."
                            + "\nPlease. Anything. A crust.\nIt's hard to hold the pen. I'm that hungry."),
                    Tr.s("screen.dynamicvillages.diary.w.t.starve.hard",
                            "Too weak to work. I'm starving.\nTried to work, but I'm too hungry.\nMy arms won't lift the tools, I'm so hungry."
                        + "\nI'd work, if my legs would hold me. I need food.\nThere's no strength left in me. I'm starving."),
                    null,
                    Tr.s("screen.dynamicvillages.diary.w.t.starve.chatty",
                            "I can't even talk, I'm so hungry.\nToo hungry to chat.\nNo words left. Just hunger."
                        + "\nI can't finish my senten...\nMe, with nothing to say. That's how hungry I am."),
                    Tr.s("screen.dynamicvillages.diary.w.t.starve.quiet",
                            "I'm starving. I can't keep quiet about it any more.\nStarving. I have to say something.\nI never complain, but I'm starving."
                        + "\nPlease, some food. I don't ask for much.\nI need to eat. I wouldn't write it if it wasn't bad."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.t.starve.child",
                            "My tummy hurts. I'm so hungry.\nI'm so hungry I could cry.\nI really need food."
                        + "\nI feel all wobbly. I need food.\nPlease can I have something to eat?"));
            case BED -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.bed",
                    "Still no bed of my own.\nNo bed to go home to.\nNowhere to sleep again.\nNo bed. The ground again tonight.\nNo house has a bed for me.\nNo bed waiting for me tonight.\nStill sleeping rough.\nI made do without a bed again.\nAnother night with nowhere to lie down.\nI still don't have a place to sleep."
                            + "\nSo many roofs, and no bed for me under any of them.\nOthers have a pillow. I have an elbow."
                            + "\nI looked for a free bed. There wasn't one.\nI'd be happy with a small bed. A very small one.\nNo bed for me. My back won't like it."
                            + "\nAll I want tonight is a bed and a door.\nThe ground and I are not friends."),
                    Tr.s("screen.dynamicvillages.diary.w.t.bed.hard",
                            "No bed again. I'll be stiff at work tomorrow.\nNo bed. Hard to work well like this.\nA worker needs a bed."
                        + "\nNo bed. I work all day, and then I lie on the floor of the world.\nI'd work twice as well after a night in a bed."),
                    Tr.s("screen.dynamicvillages.diary.w.t.bed.easy",
                            "No bed, but the stars are nice.\nNo bed. The ground's not so bad.\nNo bed. I'll find a soft patch of grass.\nNo bed. I'll find a soft spot somehow."
                        + "\nNo bed. For somebody who loves sleep, that's cruel.\nAll I'm good at is sleeping, and I've got no bed for it."),
                    Tr.s("screen.dynamicvillages.diary.w.t.bed.chatty",
                            "I want a bed, and I'll tell anyone who listens!\nNo bed for me! Where do I sleep?\nNo bed! Somebody ought to know about this!"
                        + "\nNo bed for me! I've mentioned it to everybody, and now to you!\nDoes anybody have a spare bed? A corner? Half a mattress?"),
                    Tr.s("screen.dynamicvillages.diary.w.t.bed.quiet",
                            "No bed again. I didn't want to complain.\nNo bed. I didn't make a fuss.\nNo bed. I'll manage."
                        + "\nNo bed. I'll find a place where I'm in nobody's way.\nI don't have a bed. I don't talk about it."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.t.bed.child",
                            "I don't have a bed.\nI want my own bed.\nWhere do I sleep?"
                        + "\nCan I have a bed? Please? A small one?\nOther people have a bed. Not me."));
            case PLACE -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.place",
                    "I have nowhere to do my job.\nNo place to work.\nNowhere to work today.\nThere's no spot for my work.\nI need a place to work.\nNo workplace for me yet.\nNowhere to set up."
                            + "\nI know my trade. I just don't have a place for it.\nGive me the right spot and I'll do the rest."
                            + "\nOthers have somewhere to work. I have somewhere to stand.\nMy work has no home.\nI'm a worker without a workplace."
                            + "\nI looked for my place to work. It isn't there.\nI'm ready. The place isn't."),
                    Tr.s("screen.dynamicvillages.diary.w.t.place.hard",
                            "Ready to work, but there's nowhere to do it!\nI want to work! But where?\nAll ready and nowhere to work."
                        + "\nTwo strong arms and no place to use them!\nGive me a place to work, and I'll never leave it!"),
                    Tr.s("screen.dynamicvillages.diary.w.t.place.easy",
                            "Nowhere to work, so no hurry either.\nNo workplace. More free time, I suppose.\nNowhere to work. Oh well."
                        + "\nNowhere to work. What a shame. I'll be resting.\nNo place to work yet. I've got plenty of places to nap."),
                    Tr.s("screen.dynamicvillages.diary.w.t.place.chatty",
                            "Where do I work? Somebody tell me!\nAsk me what I do! I have nowhere to do it!\nI need a workplace, and I'll keep saying so!"
                        + "\nI know what I do! I'd like to know where!\nNo workplace! I've got plans for it, though! Many plans!"),
                    Tr.s("screen.dynamicvillages.diary.w.t.place.quiet",
                            "Nowhere to work. I'll wait quietly.\nNo place to work. I didn't want to bother anyone.\nNo workplace. I'll keep waiting."
                        + "\nThere's no place for my work. I kept to the side.\nNowhere to work. I don't take up much room, if that helps."),
                    null, null, null);
            case MISSING -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.missing",
                    "Something's missing where I work.\nThe room I work in isn't finished yet.\nWhere I work, one thing is still missing.\nEverything's there for my work. Nearly everything.\nMy work needs one more thing in the room."
                            + "\nNearly right. Something isn't there.\nMy workroom has a gap in it.\nI could do so much more, if that were there."
                            + "\nI counted what I need. I came up short.\nIt's a good room. It's only missing the important bit."),
                    null, null, null, null, null, null, null);
            case WEAK_TOOL -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.weak_tool",
                    "My axe isn't up to the big trees.\nI looked up at the big trees, then at my little axe.\nThis axe is too weak for what's left.\nMy axe is fine for small trees. The rest are big.\nThe big trees don't even notice my axe."
                            + "\nI gave the big tree a tap. It wasn't impressed.\nSmall axe, big tree. You can guess the rest.\nMy axe and the big trees aren't a fair match."
                            + "\nI'd need a better axe for trees like these.\nThose trunks are too much for this axe."),
                    null, null, null, null, null, null, null);
            case PACK -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.pack",
                    "My pack is full.\nI can't carry any more.\nMy pack is stuffed to the top.\nNo room left in my pack.\nNot one more thing fits in my pack."
                            + "\nMy pack weighs more than I do.\nOne more thing and the straps give up.\nMy pack is full to the buckle.\nI'm carrying so much that I walk like a donkey."
                            + "\nI'd pick up more, but where would I put it?"),
                    null, null, null, null, null, null, null);
            case REACH -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.reach",
                    "I can't get to where I need to go.\nSomething's in my way.\nCan't find a way through.\nThe way to my work is blocked.\nI can't work out how to get there.\nCan't get through, try as I might.\nSomething blocks the way.\nI know where I have to be. I just can't get there.\nEvery path I try stops short.\nThere's no way through for me.\nMy feet can't find the way.\nSo close, and no way in."
                            + "\nI stood there and looked at where I should be.\nI went left, I went right. Neither goes there.\nI've got a job to get to and no way to get there."
                            + "\nSomebody should make a path. Or take something out of it.\nMy work is over there. I'm over here.\nHowever I turn it, I can't get through."
                            + "\nI went as far as I could. It wasn't far enough.\nThe village has many ways. None of them is mine today."),
                    Tr.s("screen.dynamicvillages.diary.w.t.reach.hard",
                            "Tried every way. I just can't get there!\nSomething's blocking me, and I've got work to do!\nI'd climb a wall if I could.\nThere's a way in somewhere. I just can't find it!\nI want to get to work. Something's in the way!\nThe work's right there and I can't reach it!\nI don't give up easily, but I can't get through."
                        + "\nI'd be hard at work, if I could only get to it!\nI tried every side of it. I'll find a way in, or wear one out!"),
                    Tr.s("screen.dynamicvillages.diary.w.t.reach.easy",
                            "Couldn't get there. Maybe later.\nCan't get there. Oh well, I'll rest.\nBlocked. I'll sit a while.\nNo way through. I'm not climbing over anything.\nCan't get to my work. I didn't mind at first.\nNo way to my work. I'll wait till there is one."
                        + "\nI can't get to my work. I took that calmly.\nThe way's blocked. I'm in no rush to argue with it."),
                    Tr.s("screen.dynamicvillages.diary.w.t.reach.chatty",
                            "How do I get to my work? Anyone?\nI can't get to my work! Somebody should hear this!\nI can't get through, and I'll say it as often as it takes!\nIf you know the way to my work, tell me!\nThere's no way to my work! Has anyone else noticed?\nI can't get to my work! It's all I talk about!"
                        + "\nI'd ask for directions, but nobody knows a way through!\nBlocked! I gave it a good talking to! It's still blocked!"),
                    Tr.s("screen.dynamicvillages.diary.w.t.reach.quiet",
                            "I can't get there. I'll keep trying.\nSomething's in the way. I'll keep trying, quietly.\nNo way in. I'll try later.\nBlocked. I'll keep at it.\nThere's no way through. I'll wait and see.\nNo way to my work. I didn't like to say.\nI couldn't get there. I didn't make a fuss."
                        + "\nI can't get through. I turned round and tried again.\nThe way is shut. I waited beside it for a bit."),
                    Tr.s("screen.dynamicvillages.diary.w.t.reach.quick",
                            "Can't get through! So slow!\nBlocked. Of course.\nNo way through. Annoying.\nReady to go, nowhere to go. Blocked!\nI'd have been done by now if I could get through!\nBlocked! What a waste of time."
                        + "\nBlocked! My feet are faster than this village's paths!\nNo way through, and I'd built up such speed!"),
                    Tr.s("screen.dynamicvillages.diary.w.t.reach.steady",
                            "Can't get there yet. I'll find a way.\nBlocked for now. Patience.\nI'll look for a way, one step at a time.\nNo way through yet. I'll look again later.\nThere's no path yet. I'll keep my eyes open."
                        + "\nThe way's blocked. I'll think it through once more.\nNot this way, then. And not that way. I'll go on looking."),
                    null);
            case FAR -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.far",
                    "The pens and the Butchery are too far apart.\nIt's too long a way from the pens to my work.\nThe animals are there, and my work is here. Too far.\nToo much way between the pens and me.\nMy work is in two places, and they're no neighbours."
                            + "\nIt's a long way to bring an animal. Too long.\nI looked at the way to the pens. My feet said no.\nIf the pens were next door, I'd have started already.\nToo far to do it properly.\nThat's not a way to work. That's a journey."),
                    Tr.s("screen.dynamicvillages.diary.w.t.far.hard",
                            "I'd do it if it were nearer. It's too far as it is!\nThe way to the pens has beaten me. I don't like being beaten!\nSo much work, and all of it too far away!"),
                    Tr.s("screen.dynamicvillages.diary.w.t.far.easy",
                            "All that way? No. My legs and I agree.\nToo far. I'm tired just thinking about it."),
                    Tr.s("screen.dynamicvillages.diary.w.t.far.chatty",
                            "The pens are so far off, I'd need a packed lunch!\nToo far! I could tell my whole life story on the way there!"),
                    Tr.s("screen.dynamicvillages.diary.w.t.far.quiet",
                            "It's too far. I didn't like to say.\nThe pens are a long way off. I thought somebody should know."),
                    Tr.s("screen.dynamicvillages.diary.w.t.far.quick",
                            "Too far! Even for me!\nA way that long? I'd be all day at it!"),
                    Tr.s("screen.dynamicvillages.diary.w.t.far.steady",
                            "Too far to do it well, so I'd rather not do it badly.\nOne step at a time is fine. That many steps isn't."),
                    null);
            case PAUSED -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.paused",
                    "My work is on hold.\nWork's been paused.\nNothing to do till work starts again.\nMy job's stopped for now."
                            + "\nEverything stopped, so I stopped too.\nMy work is asleep. I'm not.\nOn hold. I'll be here when it starts again.\nNothing for me to do until it starts again."
                            + "\nMy tools are having a holiday."),
                    Tr.s("screen.dynamicvillages.diary.w.t.paused.hard",
                            "My work is on hold, and I hate standing still.\nPaused! I want to get going.\nOn hold. I'm itching to start."),
                    Tr.s("screen.dynamicvillages.diary.w.t.paused.easy",
                            "Work's on hold. A little rest, then.\nPaused. Fine by me.\nOn hold. More time for naps."),
                    Tr.s("screen.dynamicvillages.diary.w.t.paused.chatty",
                            "Work's on hold. Plenty of time to chat!\nPaused! Time to catch up with friends."),
                    Tr.s("screen.dynamicvillages.diary.w.t.paused.quiet",
                            "Work's on hold. A quiet day.\nPaused. I don't mind the quiet."),
                    null, null, null);
            case DUG_OUT -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.dug_out",
                    "The mine is dug out.\nNothing left to dig down there.\nBare walls all the way down the mine.\nThe mine has nothing left for my pickaxe.\nThere's nothing down there for me any more.\nThe mine has given all it had."
                            + "\nI tapped every wall. The mine is done.\nAll dug. It's just a big empty room now.\nThere's no more rock for me down there."
                            + "\nThe mine and I have finished with each other."),
                    null, null, null, null, null, null, null);
            case FULL -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.full",
                    "No room to put my things.\nStorage is full.\nNowhere to put my work.\nEvery chest is full.\nMy arms are full and the chests are too.\nStorage is stuffed full.\nNowhere left to put things."
                            + "\nI went to put things away. Away was full.\nThere isn't a gap in storage for so much as a button.\nI've got things to store and nowhere to store them."
                            + "\nThe lids hardly close any more.\nStorage has had enough. I haven't got anywhere else."),
                    Tr.s("screen.dynamicvillages.diary.w.t.full.hard",
                            "My arms are full and there's nowhere to put it all!\nSo much work done, and nowhere to put it!\nAll that work, and no room for it."
                        + "\nI'd bring more, if there was anywhere to put it!\nMy work ends at a full chest. That's no way to end!"),
                    Tr.s("screen.dynamicvillages.diary.w.t.full.easy",
                            "No room in storage. I'll hang on to it.\nFull storage. I'll hold on to it a while."
                        + "\nStorage is full. I'll carry it around for a while.\nFull chests. I'll take that as a sign to slow down."),
                    Tr.s("screen.dynamicvillages.diary.w.t.full.chatty",
                            "The storage is full! Somebody should hear about it!\nNot one free spot in storage! Not one!"
                        + "\nFull! Every chest! I knocked on all of them!\nNo room in storage! I said so to the chests, and they had no answer!"),
                    Tr.s("screen.dynamicvillages.diary.w.t.full.quiet",
                            "No room anywhere. I'll carry it for now.\nStorage is full. I didn't want to complain."
                        + "\nStorage is full. I stood there with my arms full, too.\nNo room. I kept my things on me and said nothing."),
                    null, null, null);
            case LOW -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.t.low",
                    "I feel low today.\nNot a good day for me.\nEverything feels heavy today.\nI'm not myself today.\nA grey sort of day inside.\nMy smile stayed in bed today.\nI don't feel like much today.\nEverything's a bit too much today.\nI'm out of sorts.\nThere's a cloud over me today."
                            + "\nMy heart is as heavy as a stone today.\nEverything is grey, and I'm the greyest.\nI tried smiling. It didn't fit."
                            + "\nToday I'd like to be somebody else.\nNothing's fun today.\nMy heart's in my boots.\nI don't know what's wrong. Everything, a little."
                            + "\nI feel as if it's raining, only on me."),
                    Tr.s("screen.dynamicvillages.diary.w.t.low.hard",
                            "Feeling low. Hard to keep going.\nFeeling down. I couldn't bring myself to work.\nI can't get going today. That's not like me.\nI looked at my work and just couldn't.\nI'm low. I'd work it off if I could."
                        + "\nMy heart isn't in my work. It isn't in anything.\nI'm slow today, and that bothers me."),
                    Tr.s("screen.dynamicvillages.diary.w.t.low.easy",
                            "Feeling low. Even resting doesn't help.\nFeeling down. Not even a nap would help.\nI took it easy, and it still felt heavy.\nNot even sunshine would help today.\nFeeling low. I'd rather not get up for anything."
                        + "\nFeeling low. I'd like to skip today.\nI don't even enjoy doing nothing."),
                    Tr.s("screen.dynamicvillages.diary.w.t.low.chatty",
                            "Feeling low. Somebody cheer me up!\nFeeling down. I could use a good talk.\nI'm low. I didn't want to talk to anyone. Me!\nFeeling down. I need someone to listen.\nI'm not myself. I don't even feel like talking!"
                        + "\nI'm sad. If you see me, say something nice.\nI don't feel like talking. That's rare."),
                    Tr.s("screen.dynamicvillages.diary.w.t.low.quiet",
                            "Feeling low. I kept it to myself.\nA gloomy day. I kept to myself.\nI'm low. I didn't tell anyone.\nA heavy day. I said I was fine.\nNot a good day. I stayed out of the way."
                        + "\nFeeling low. If anyone asks, I'm only tired.\nI'm sad today. I'd rather not explain."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.t.low.child",
                            "I'm sad today.\nI don't feel happy today.\nI want a hug.\nI don't want to play today.\nEverything is boring and sad.\nMy smile went away today."
                        + "\nI don't feel good inside.\nNothing is fun today. Not even jumping."));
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
            case NEEDS_BUCKET -> Tr.s("screen.dynamicvillages.diary.ask.bucket", "A Blacksmith could make me a bucket.");
            case NEEDS_SWORD -> Tr.s("screen.dynamicvillages.diary.ask.sword", "Could someone put a sword in storage?");
            case NEEDS_LEAD -> Tr.s("screen.dynamicvillages.diary.ask.lead", "My lead is gone. Could I have it back?");
            case WEAK_AXE -> Tr.s("screen.dynamicvillages.diary.ask.weak_axe", "The big trees need an iron axe or better. One in storage, please.");
            case WEAK_AXE_SWITCHED_OFF -> Tr.s("screen.dynamicvillages.diary.ask.weak_axe_off", "Could someone let me use a better axe on my Settings page?");
            case NEEDS_SEEDS -> Tr.s("screen.dynamicvillages.diary.ask.seeds", "Could someone plant the first seeds? I'll do the rest.");
            case NEEDS_BONE_MEAL -> Tr.s("screen.dynamicvillages.diary.ask.bone_meal", "Some bone meal or bones in storage, please.");
            case NO_INGREDIENTS -> Tr.s("screen.dynamicvillages.diary.ask.ingredients", "A Farmer, a Rancher or a Butcher would give me something to cook.");
            case NEEDS_FUEL -> Tr.s("screen.dynamicvillages.diary.ask.fuel", "A Miner for coal or a Lumberjack for logs would help. Or a campfire in my kitchen.");
            case NO_COOK_STOVE -> Tr.s("screen.dynamicvillages.diary.ask.cook_stove", "Please put a campfire, a furnace or a smoker in my kitchen.");
            case PLAYERS_FOOD -> Tr.s("screen.dynamicvillages.diary.ask.players_food", "I can only cook what the village grows. A Farmer would help.");
            case NEEDS_ANIMAL_FEED -> Tr.s("screen.dynamicvillages.diary.ask.feed", "A Farmer could grow some wheat, seeds or carrots for the animals.");
            case NEEDS_BOOKS -> Tr.s("screen.dynamicvillages.diary.ask.books", "Some sugar cane and leather from the others, please. I have no books left.");
            case NEEDS_LAPIS -> Tr.s("screen.dynamicvillages.diary.ask.lapis", "Some lapis from a Miner, please.");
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
            case BUTCHERY_PAUSED_SURVIVED -> Tr.s("screen.dynamicvillages.diary.ask.butchery_paused_survived", "Please press Try again now on the Butchery token if I should try sooner.");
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
                "Taught my class today.\nThe children learned well today.\nA good lesson today.\nThe little ones listened well.\nTaught them something new today."
                        + "\nSmall faces, big thoughts. I like looking at them think.\nSo many questions. That's how I like it.\nI explained it three ways. The third one worked, I think."
                        + "\nSchool today. My ears are ringing, and I'm happy.");
    }

    /** A new memory's words, or null for a topic the diary leaves out. */
    @Nullable
    static DiaryWords.W felt(String topic) {
        return switch (topic) {
            case "RAIN" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.rain",
                    "It started to rain.\nRain came in.\nThe rain started.\nGrey skies and rain.\nThe first drops of rain fell.\nRain, pattering down.\nClouds rolled in. Rain.\nThe sky opened up.\nA soft rain began.\nRain, then.\nIt rained. The roofs drummed.\nRain. Everything smelled fresh.\nPuddles everywhere."
                            + "\nRain. The ground drank it up.\nRain. The sky must have had its reasons.\nDrip, drip, drip, says the sky."
                            + "\nRain. You can't argue with it.\nThe sky had been holding it in. Not any more.\nRain, and the smell of wet earth."
                            + "\nHere comes the rain.\nIt started raining. The whole village drips."),
                    Tr.s("screen.dynamicvillages.diary.w.f.rain.hard", "Rain started. It won't stop me.\nRain. I've got a coat."
                            + "\nIt's raining. My work doesn't mind.\nRain. It'll have to work around me."),
                    Tr.s("screen.dynamicvillages.diary.w.f.rain.easy", "Rain on the roof. Lovely sound.\nRain! A good excuse to slow down."
                            + "\nRain. The best sound to do nothing to.\nRain. That settles it: slowly today."),
                    Tr.s("screen.dynamicvillages.diary.w.f.rain.chatty", "Rain! Now we've all got something to talk about.\nRain! I could complain about it all day!"
                            + "\nRain! And just when I had so much to talk about outside!\nRain! Now everybody will be saying what I'm saying: rain!"),
                    Tr.s("screen.dynamicvillages.diary.w.f.rain.quiet", "Rain. Good weather for staying in.\nThe rain made everything quiet."
                            + "\nRain. It says the same thing over and over, and I don't mind.\nIt started to rain. Everything got softer."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.rain.child", "Rain! Puddles!\nI want to splash in the puddles!\nI caught raindrops on my tongue!"
                            + "\nRain! I want to stick my tongue out!\nRain! I want to jump in all of it!"));
            case "SNOW" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.snow",
                    "It started to snow.\nSnow came down.\nThe first flakes fell.\nSnow, soft and slow.\nIt snowed. Everything went white.\nSnowflakes, big ones.\nSnow, then.\nThe sky let go of some snow.\nSnow. The air smelled cold and clean."
                            + "\nSnow. The whole world has a clean page.\nIt's snowing. I'd like to catch one.\nThe world is turning white."
                            + "\nSnow. My breath makes clouds.\nThe snow came down as if it had all the time in the world."),
                    Tr.s("screen.dynamicvillages.diary.w.f.snow.hard", "Snow. Work keeps me warm.\nSnow won't stop me."),
                    Tr.s("screen.dynamicvillages.diary.w.f.snow.easy", "Snow! A fine excuse for a warm fire.\nSnow. I'd like to watch it from under a blanket."
                            + "\nSnow. I'm staying near something warm, if I can.\nIt snowed. The village looks like it's sleeping in."),
                    Tr.s("screen.dynamicvillages.diary.w.f.snow.chatty", "Snow! Look, everyone, snow!\nSnow! Now that's something to talk about!"),
                    Tr.s("screen.dynamicvillages.diary.w.f.snow.quiet", "Snow. It makes everything sound softer.\nI like how quiet snow is."
                            + "\nSnow. Everything whispers now.\nIt's snowing. I could listen to that for hours."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.snow.child", "Snow! Snow! Snow!\nI caught a snowflake on my tongue!\nI want to build a snowman!"
                            + "\nSnow! I'm going to make a footprint!\nIt's snowing! I want to eat some!"));
            case "STORM" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.storm",
                    "A storm rolled in.\nThunder! A storm's here.\nA big storm started.\nLightning lit up the sky.\nThe wind howled. A storm.\nDark clouds and thunder.\nThe storm shook the windows.\nA storm. The whole sky growled.\nThunder rolled over the roofs.\nWind and thunder, all at once."
                            + "\nThunder. I felt that one in my teeth.\nA storm. The sky has something to say today.\nFlash, bang. A proper storm."
                            + "\nA storm came up. I counted between the flash and the bang.\nThunder, close by. I don't care for it.\nThat storm makes a lot of noise for something made of clouds."),
                    Tr.s("screen.dynamicvillages.diary.w.f.storm.hard", "Storm or not, there's work to do.\nA storm. I've seen worse."
                            + "\nThunder. It can shout all it likes, I'm busy.\nA storm. We've both got work to do."),
                    Tr.s("screen.dynamicvillages.diary.w.f.storm.easy", "A storm. I'd rather be under a blanket.\nA storm. Perfect for staying in."
                            + "\nA storm. I'd like to watch it from under something.\nThunder. So much for a nap."),
                    Tr.s("screen.dynamicvillages.diary.w.f.storm.chatty", "That thunder! I jumped!\nWhat a storm! I'll be talking about it for days!"
                            + "\nThunder! I said something, and nobody could hear it! Terrible!\nA storm! I shouted hello to it!"),
                    Tr.s("screen.dynamicvillages.diary.w.f.storm.quiet", "A storm. I'd rather listen than talk, anyway.\nA storm. I kept my head down."
                            + "\nA storm. The one time I'd like it quieter outside than in my head.\nThunder. I held my breath and counted."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.storm.child", "The thunder was so loud!\nI covered my ears at the thunder!\nI counted the seconds after the lightning!"
                            + "\nBoom! That was the sky!\nThe thunder growled at me. I growled back. Quietly."));
            // Remembered after the day's first finished job: more may follow, so nothing about the whole day's work.
            case "WORK_DONE" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.work_done",
                    "One job done.\nThe first job of the day, done.\nA good start on the work.\nSome work behind me already.\nThat's one thing done.\nOne thing off today's list.\nGot something done.\nThat's a start."
                            + "\nOne thing done. The rest can line up.\nThat's the first one out of the way.\nDone with one. It feels good to say that."
                            + "\nOne job finished. My hands remember how.\nTicked one off, in my head. I've got no list.\nOne done. A small nod to myself."
                            + "\nThe first one is always the hardest. Done.\nOne job behind me. My hands know the way now.\nSomething's finished. That's a nice thing to write."
                            + "\nOne down."),
                    Tr.s("screen.dynamicvillages.diary.w.f.work_done.hard", "One job done, and done well.\nA good start. That's how I like it.\nThat's one done. I could do ten more.\nOne done. On to the next.\nFirst job done. My hands are warm now."
                            + "\nOne done. Don't stop now.\nFirst job finished. I didn't look up once.\nThat's one. A day is made of these."),
                    Tr.s("screen.dynamicvillages.diary.w.f.work_done.easy", "One job done. That'll do for now.\nGot something done. I'm as surprised as you.\nOne job done, and I'm still awake.\nOne thing done. No need to overdo it.\nThat's one job. I didn't even hurry."
                            + "\nOne job done. I'll admire it for a while.\nOne thing finished. The rest won't run away.\nDone with one. That deserves a yawn."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.work_done.quick", "One done already!\nFirst job, done. Fast.\nOne job done in one go.\nThat's one. What's next?\nOne done before I noticed."
                            + "\nOne done. I hardly slowed down for it.\nFinished one. Where's the next?\nThat's one, and I'm just getting going."),
                    Tr.s("screen.dynamicvillages.diary.w.f.work_done.steady", "One job done, bit by bit.\nOne thing done, and done properly.\nA good start, without rushing.\nOne done. No corners cut.\nOne thing finished. Now the next one."
                            + "\nOne done. I looked it over twice.\nThe first one's done. The others get their turn.\nOne job, start to finish, no hurry."),
                    null);
            case "SKILL_UP" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.skill",
                    "Getting better at my job.\nI'm getting the hang of this.\nGot a little better today.\nLearned a new trick today.\nMy hands know the work better now.\nI'm improving. I can feel it.\nGetting good at this.\nEach day a little better.\nSomething clicked today.\nI did it better than last week.\nWhat used to be hard is easy now.\nI surprised myself today."
                            + "\nI didn't have to think about it today. My hands just did it.\nA thing I always got wrong went right today.\nI'm better at this than I was. It's a good feeling."
                            + "\nToday I caught myself doing it the clever way.\nI've learned something. It only took a hundred tries.\nIt used to take me two goes. Now it takes one and a half."
                            + "\nSomebody should have seen that. I was good.\nI'm not a beginner any more, I think.\nGetting there. Slowly, but there."
                            + "\nThe work and I understand each other better now."),
                    Tr.s("screen.dynamicvillages.diary.w.f.skill.hard", "All that work is paying off. I'm getting better!\nPractice, practice. It's working.\nBetter every day. That's what the work is for.\nI put the hours in, and it shows.\nGetting good at this. Not good enough yet."
                            + "\nBetter at my work today. That's what I get up for.\nEvery mistake was worth it. I'm getting good."),
                    Tr.s("screen.dynamicvillages.diary.w.f.skill.easy", "Getting better without even trying. Nice.\nI got better at my job. I must have been half asleep.\nBetter at my job, and I didn't even break a sweat.\nIt gets easier. I like easier.\nTurns out I'm good at this. Who knew?"
                            + "\nI got better at my job and I wasn't even trying to.\nBetter at it now. That means I'll be done sooner."),
                    Tr.s("screen.dynamicvillages.diary.w.f.skill.chatty", "I'm getting better at my job! Everyone should know!\nI'm improving! Ask me about it!\nI'm getting really good! You heard it here first!\nBetter at my job today! I'll be hard to live with.\nDid you see that? I'm getting good at this!"
                            + "\nI'm better at my job than I was! I'd give lessons, if anybody asked!\nI did it so well today that I told myself about it!"),
                    Tr.s("screen.dynamicvillages.diary.w.f.skill.quiet", "I'm getting better. I noticed, that's enough.\nBetter at my work today. Nobody has to know.\nI got something right today that I never got right before.\nA little better. I allowed myself a smile."
                            + "\nSomething went right today that never did before. I kept working and smiled.\nBetter at it. It's a quiet sort of pride."),
                    Tr.s("screen.dynamicvillages.diary.w.f.skill.quick", "Getting quicker at this.\nFaster every day.\nSame work, half the time.\nMy hands are faster than my head now.\nQuicker today than yesterday."
                            + "\nI'm getting fast. And good. Mostly fast.\nBetter and quicker. I like both."),
                    Tr.s("screen.dynamicvillages.diary.w.f.skill.steady", "Practice pays. I'm getting better.\nBit by bit, I'm getting good.\nSlowly does it, and slowly I get better.\nA little better today. That's how it goes.\nDay after day, and now I can see it."
                            + "\nA bit better than before. It adds up.\nPractice, and more practice. Today it showed."),
                    Tr.s("screen.dynamicvillages.diary.w.f.skill.child", "I learned something new!\nI'm getting so smart!\nI can do it now! All by myself!\nI got better at something today!\nI know more than yesterday!"
                            + "\nI got better! I'm nearly as good as a grown up!\nLook what I can do! I couldn't do that before!\nI did it right the first time! Well, the third!"));
            case "GOOD_MEAL" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.good_meal",
                    "That hit the spot.\nA good meal.\nThat was tasty.\nVery nice.\nDelicious.\nJust what I needed.\nThat was a fine meal.\nLovely and filling.\nI could eat that every day.\nNow that's food.\nIt tasted as good as it smelled.\nI wiped the plate clean."
                            + "\nI closed my eyes for the last bite.\nSomething in that was just right.\nSomebody should write a song about it."
                            + "\nThat one I'll remember.\nWhoever made that, thank you.\nThat was food the way it's meant to be.\nI could have done with one more bite of that."),
                    Tr.s("screen.dynamicvillages.diary.w.f.good_meal.hard", "Good food. I can work on that.\nThat'll keep me going.\nA worker's meal, that was.\nStrength for the rest of the day.\nThat was worth stopping for."
                            + "\nFood like that makes heavy things lighter.\nThat was worth putting my tools down for."),
                    Tr.s("screen.dynamicvillages.diary.w.f.good_meal.easy", "A proper meal. Bliss.\nSo good. I could nap now.\nLoosened my belt after that.\nA meal like that needs a sit down after.\nGood food, no hurry. Perfect.\nI'd get up for that. Slowly."
                            + "\nI sighed after every bite. That good.\nThat was so good I forgot to be tired."),
                    Tr.s("screen.dynamicvillages.diary.w.f.good_meal.chatty", "So good that I stopped talking for a minute!\nMy compliments to the cook! Twice!\nA meal worth talking about!\nI'll be telling people about that one.\nGood food gives you something to talk about."
                            + "\nI said mmm out loud. Twice!\nMmm! That's all. And that's a lot, coming from me: mmm!"),
                    Tr.s("screen.dynamicvillages.diary.w.f.good_meal.quiet", "Good. I didn't need company for that.\nA good meal needs no words.\nI enjoyed that, quietly.\nSimple and good.\nGood. I'd eat that again."
                            + "\nThat was good. I nodded at my plate.\nGood food. We understood each other."),
                    Tr.s("screen.dynamicvillages.diary.w.f.good_meal.quick", "Good, and gone.\nI barely tasted it, but it was good.\nDown in four bites. Lovely.\nFast food, good food."
                            + "\nSo good that I nearly slowed down. Me!\nEaten in a flash, and I still taste it."),
                    Tr.s("screen.dynamicvillages.diary.w.f.good_meal.steady", "Every bite was worth it.\nI took my time, and it was worth it.\nA good, honest meal.\nWarm, filling, just right."
                            + "\nThe kind of meal that puts a day right.\nGood from the first bite to the last."),
                    Tr.s("screen.dynamicvillages.diary.w.f.good_meal.child", "Yummy!\nSo good!\nI licked the plate!\nCan I have that again?\nIt was so yummy I did a little dance!\nMy tummy says thank you!\nEven the green bits were good!"
                            + "\nI want that every day for ever!\nMmmmmm!\nThat was the best thing I ate in my whole life! Today!"));
            case "FAVOURITE_MEAL" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.favourite",
                    "My favourite! What a treat.\nMy favourite food!\nThe best food there is.\nMy favourite. Made my day.\nOh, my favourite!\nMy favourite! Lucky me.\nMy favourite! I ate slowly to make it last.\nMy favourite. The day can't go wrong now.\nSomebody up there likes me. My favourite food!\nI'd know that taste anywhere. My favourite."
                            + "\nMy favourite! My stomach clapped.\nI'd have shared, if anybody had been quick enough. My favourite!\nMy favourite food. I didn't look up until it was gone."
                            + "\nThere's nothing wrong with a day that has my favourite food in it.\nMy favourite! I thought about it before, during and after."),
                    Tr.s("screen.dynamicvillages.diary.w.f.favourite.hard", "My favourite! I've earned that.\nMy favourite. I could do a week's work on that.\nMy favourite food. Now I can do anything.\nMy favourite! Worth every hour of work."
                            + "\nMy favourite food. That's a good day's pay.\nMy favourite! Now show me the work!"),
                    Tr.s("screen.dynamicvillages.diary.w.f.favourite.easy", "My favourite! I closed my eyes and chewed.\nMy favourite, and nowhere to be. Heaven.\nMy favourite food. I sighed out loud.\nMy favourite! I may not move for an hour."
                            + "\nMy favourite. I ate it with my eyes half shut.\nMy favourite food. I'm going to think about it for a while."),
                    Tr.s("screen.dynamicvillages.diary.w.f.favourite.chatty", "My favourite food! Everyone should try it!\nMy favourite! I want to tell everyone!\nMy favourite! I could talk about it for hours!\nGuess who had their favourite food? Me!\nMy favourite food! I'd have shared, but no.\nMy favourite! I'll be talking about this for days!"),
                    Tr.s("screen.dynamicvillages.diary.w.f.favourite.quiet", "My favourite. Savoured every bite.\nMy favourite, enjoyed in peace.\nMy favourite. I smiled at my plate.\nMy favourite. I didn't tell anyone. More for me.\nMy favourite. A small, good moment.\nMy favourite food. No words needed."
                            + "\nMy favourite. I hummed, but only on the inside.\nMy favourite food. For a moment everything was right."),
                    Tr.s("screen.dynamicvillages.diary.w.f.favourite.quick", "My favourite! It didn't last long.\nMy favourite. I ate it and looked for more.\nMy favourite food! Gone in a blink.\nMy favourite! For once I slowed down."
                            + "\nMy favourite! It never had a chance.\nMy favourite! I'd have raced anybody for it."),
                    Tr.s("screen.dynamicvillages.diary.w.f.favourite.steady", "My favourite. I made it last.\nMy favourite, one small bite at a time.\nMy favourite food. Always has been.\nMy favourite. Some things never let you down."
                            + "\nMy favourite. I saved the best bite for last.\nMy favourite food. Some things are worth taking slowly."),
                    Tr.s("screen.dynamicvillages.diary.w.f.favourite.child", "My favourite!!\nMy most favourite food ever!\nMy favourite! I ate it super slowly!\nMy favourite! Best food in the whole world!\nIt was my favourite and I had ALL of it!\nMy favourite! I want it every day for ever!\nMy favourite! I hugged the plate!"
                            + "\nMy favourite! I did a wiggle!\nMy favourite! I want it for breakfast, lunch and supper!"));
            case "BORING_FOOD" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.boring",
                    "The same food again. I'm getting tired of it.\nThis again...\nThat again.\nI could do with something different.\nAgain? Really?\nSame food. Again. And again.\nI know this meal by heart.\nThe same food, the same plate, the same me.\nI'd give a lot for something new to eat.\nMy tongue fell asleep.\nDoes the kitchen know any other food?"
                            + "\nWe meet again, same old food.\nI chewed. My thoughts were on some other meal.\nI could tell you how it tastes without eating it."
                            + "\nNot that I'm picky, but this again?\nMy plate and I have nothing new to say to each other.\nMy mouth was bored before I'd finished."
                            + "\nIt fills a hole. That's the best I can say.\nI'd like to be surprised by my food one day."),
                    Tr.s("screen.dynamicvillages.diary.w.f.boring.hard", "The same food. It fills the belly, that's all.\nThe same again. I ate it and got on with things.\nI could cook this in my sleep by now."
                            + "\nSame food. I chewed faster to get it over with.\nI don't eat for fun, but this is no fun at all."),
                    Tr.s("screen.dynamicvillages.diary.w.f.boring.easy", "The same again. Even chewing got dull.\nThe same food. I nearly nodded off.\nI'd get up for something new. Not for this."
                            + "\nThe same again. I couldn't even be bothered to sigh.\nSame food. I took a nap in my head while I chewed."),
                    Tr.s("screen.dynamicvillages.diary.w.f.boring.chatty", "The same food again! Am I the only one who's tired of it?\nSame food again! I'll say it loudly: again!\nThe same food again! I had a lot to say about it.\nSame food! I'd trade it for a good story!\nThe same again! I've run out of jokes about it."
                            + "\nSomebody tell the world there are other foods!\nThis again! I complained to my spoon."),
                    Tr.s("screen.dynamicvillages.diary.w.f.boring.quiet", "Same food again. I won't complain... much.\nThe same again. Fine.\nThe same food. I ate it and said nothing.\nAgain. I chewed quietly.\nThe same again. I sighed, but only a little."
                            + "\nThe same food. I looked at it. It looked at me.\nThe same as ever. I didn't say it out loud."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.boring.child", "Not this again...\nI want something else!\nThis again? Yuck.\nIt's always the same food!\nI pushed it round my plate."
                            + "\nI already know this one!\nI made a face at my food. It didn't change."));
            case "SPOILED_FOOD" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.spoiled",
                    "It was spoiled. Yuck.\nThat tasted off.\nUgh, that was bad.\nShouldn't have eaten that.\nMy stomach didn't like that."
                            + "\nSomething in there was older than me.\nThat wasn't food any more.\nI regretted it halfway down.\nMy tongue sent a warning. Too late."),
                    null, null, null, null, null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.spoiled.child", "Yuck! It was bad.\nEw! Gross!"
                            + "\nBleh! Bleh! Bleh!\nIt tasted like old socks!"));
            // Cured of the Toller's curse.
            case "BELL" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.bell",
                    "I heard a bell, and then nothing. Now I'm me again. There is a pale streak in my hair.\nThe bell has let me go. I remember walking. I don't remember wanting to.\nMy hands were green. They are mine again now. I keep looking at them."
                            + "\nSomebody brought me back with a golden apple. I can still taste it.\nIt was quiet in there, under the bell. I'm glad of every noise today.\nThey tell me I sang. I hope I never learn the words."),
                    null, null, null, null, null, null,
                    null);
            case "CARED_FOR" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.cared",
                    "Someone looked after me today. That was kind.\nGot looked after. I feel better.\nSomeone helped me feel better.\nKindness today. It helped.\nSomeone was kind to me today.\nSomebody took care of me today. It helped.\nI was looked after today. I won't forget it.\nA kind hand today. I needed that."
                            + "\nSomebody had time for me today. That's no small thing.\nI was looked after. I'll pass it on when I can.\nSomebody was good to me today. I needed it more than I knew."
                            + "\nA bit of kindness, and the day looks different.\nSomebody made sure I was all right.\nIt's good to live among people who look after each other."
                            + "\nI got some care today. It works better than sleep."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.cared.chatty", "Someone looked after me today. Thank you, thank you!\nGot looked after! How kind is that?"
                            + "\nSomebody was so kind to me today! I nearly ran out of thank yous!\nI got looked after! I'll be telling everybody how nice that was!"),
                    Tr.s("screen.dynamicvillages.diary.w.f.cared.quiet", "Someone looked after me. I didn't ask, but I'm glad.\nA bit of care today. It meant a lot."
                            + "\nSomebody was kind to me. I said thank you. I meant it.\nI don't like to be a bother. It was nice, all the same."),
                    null, null, null);
            case "LONELY" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.lonely",
                    "Lonely today.\nA lonely day.\nI missed having someone to talk to.\nI kept hoping somebody would come by.\nToo quiet today. Lonely.\nSomebody to share the day with would be nice.\nI could have done with a good talk.\nI'd have liked some company today."
                            + "\nNobody to talk to. My own jokes don't surprise me any more.\nI waited for a chat, and none came along.\nNobody about to share a word with. It makes a day long."
                            + "\nI had things to tell, and nobody to tell them to.\nA chat would have been nice. Just a small one."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.lonely.chatty", "Lonely! Me! I need somebody to talk to.\nI've got so much to say and nobody to say it to."
                            + "\nNobody came by! And I had such good stories ready!"),
                    Tr.s("screen.dynamicvillages.diary.w.f.lonely.quiet", "Even I missed some company today.\nToo alone, even for me."
                            + "\nI like it quiet, but not this quiet.\nNobody came by. I noticed it more than I thought I would."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.lonely.child", "I wish somebody would play with me.\nI felt all by myself today."
                            + "\nNobody came to play. I talked to my shadow.\nI waited and waited, but nobody came."));
            case "CROWDED" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.crowded",
                    "Too many people in here.\nSo crowded!\nNo room to move.\nElbows everywhere.\nPacked in tight today.\nCouldn't turn around without bumping into someone.\nMy toes didn't feel safe.\nToo many people, not enough room.\nIt was a squeeze in there.\nStanding room only.\nI had to wait for people to move.\nFull to the door."
                            + "\nI breathed in to make room.\nI learned what my neighbour's elbow feels like.\nIt was full. My hat would have needed its own seat."
                            + "\nSo many people that I forgot where I was going.\nI said sorry a lot. So did everybody else.\nIf one more had come in, the walls would have moved."
                            + "\nA lot of people. A lot of elbows. One of me.\nFull, fuller, and then me."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.crowded.chatty", "So many people! Fun, but cramped.\nPacked in like fish! Lots to talk about, though.\nShoulder to shoulder! Somebody always has a story.\nPacked! I love a full house, but my toes don't.\nSo many people that I couldn't pick who to talk to!\nCrowded! At least nobody was lonely.\nSo full you can hardly hear yourself talk!\nEveryone in one place! Loud, hot and lovely."
                            + "\nFull to the walls! I wanted to have four chats at once!\nSo many people! I hardly knew where to begin!\nShoulder to shoulder! That's how you make friends!"),
                    Tr.s("screen.dynamicvillages.diary.w.f.crowded.quiet", "Too crowded. I need some space.\nToo many people. I wanted to hide.\nSo many voices. I looked for the door.\nPacked in. I counted the minutes.\nI'd have liked half the people.\nToo full for my taste.\nEveryone at once. I needed air.\nCrowds wear me out."
                            + "\nToo many voices. I hummed to myself so I could hear me.\nSo full. I made myself small.\nEverybody talked. I counted beams."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.crowded.child", "So many big people! I could only see knees.\nIt was so full I got squished!\nEverybody's in here! I'm too small for this!\nToo many legs in the way!\nSo many people! Where did the floor go?"
                            + "\nI was between two big people and I couldn't see a thing!\nIt was so full! I held my breath to get through!"));
            case "MAYOR_VISIT" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.mayor",
                    "The Mayor came by.\nSaw the Mayor today.\nThe Mayor stopped by.\nThe Mayor checked on us.\nThe Mayor came round today.\nThe Mayor had a word with me today.\nThe Mayor came to see how things were going.\nHad a visit from the Mayor."
                            + "\nA talk with the Mayor. I said I was fine. I am, mostly.\nA word from the Mayor today. I stood up straight.\nThe Mayor had time for me today."
                            + "\nTalked with the Mayor. I'd thought up something clever to say. I forgot it.\nThe Mayor stopped to talk to me. I hope I had nothing on my face."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.mayor.chatty", "The Mayor came by! We had a good talk.\nThe Mayor! I could have told them so much more!"
                            + "\nA talk with the Mayor! I had a whole list, and I got to point two!\nI talked with the Mayor! Me! That's what I call a Mayor!"),
                    Tr.s("screen.dynamicvillages.diary.w.f.mayor.quiet", "The Mayor came by. I nodded politely.\nThe Mayor visited. I kept it short."
                            + "\nThe Mayor talked with me. I said what was needed.\nA few words with the Mayor. My ears went red."),
                    null, null, null);
            case "TRADED" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.traded",
                    "Did some trading today.\nTraded a few things.\nMade a trade today.\nSwapped a few things."
                            + "\nA trade today. I'm pleased with it.\nMade a deal. A fair one, I think.\nTraded something for something else. That's how things get around."
                            + "\nA little trading today."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.traded.chatty", "Did some trading. I love a good trade!\nA trade! Who got the better deal? I'm not telling!"
                            + "\nA trade! I talked more than I traded!\nMade a deal today! I did most of the talking."),
                    null, null, null, null);
            case "SCHOOL_DAY" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.school",
                    "A day at school.\nSchool today."),
                    null, null, null, null, null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.school.child",
                            "School today. I learned a lot!\nSchool! The teacher was nice.\nSchool! My head is full of new things!\nSchool was fun today."
                        + "\nSchool! I answered a question! It was the right answer, I think!\nSchool today. I drew a cow on my sums.\nAt school I learned a thing, and I forgot another thing."
                        + "\nSchool! I had a good seat today."));
            case "DANGER" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.danger",
                    "That was close. I'm still shaking.\nDanger came too close today.\nA scary moment today.\nMy heart's still racing."
                            + "\nI've never been so glad to be in one piece.\nThat was far too close.\nI can still hear my own heart.\nI'd like tomorrow to be very boring, please."
                            + "\nMy knees gave me their opinion."),
                    Tr.s("screen.dynamicvillages.diary.w.f.danger.hard", "Danger came close. I don't scare easily. Today I did."),
                    Tr.s("screen.dynamicvillages.diary.w.f.danger.easy", "Too much excitement for one day."),
                    Tr.s("screen.dynamicvillages.diary.w.f.danger.chatty", "That was so scary!\nWhat a fright! I have to tell somebody!"
                            + "\nI screamed! I think! I'll say I shouted!\nThat was a fright and a half! Wait till I tell it!"),
                    Tr.s("screen.dynamicvillages.diary.w.f.danger.quiet", "That scared me. I'm still listening for it."),
                    null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.danger.child", "I was so scared!\nThat was the scariest thing ever!"
                            + "\nI wasn't scared! Only a lot!\nMy heart went boom boom boom!"));
            case "INJURY" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.injury",
                    "Got hurt today. It still aches.\nI got hurt. Ow.\nSomething got me today, and it hurt.\nOuch. That was no small knock."
                            + "\nThat hurt. I said a word I won't write down.\nSomething hurts that didn't hurt before.\nHurt today. I'll be careful with it for a while."
                            + "\nI have a sore spot and a story.\nOw. And ow again when I move."),
                    Tr.s("screen.dynamicvillages.diary.w.f.injury.hard", "Got hurt, but I'll be fine.\nThat hurt. It won't keep me down."
                            + "\nIt hurts. It'll heal.\nI got hurt badly. It takes more than that to stop me."),
                    null, null, null, null, null,
                    Tr.s("screen.dynamicvillages.diary.w.f.injury.child", "I got hurt. Ouch.\nOw! It still hurts."
                            + "\nI got hurt, but I was brave. I only cried a bit.\nOwie. A big one."));
            case "MISERY" -> new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.f.misery",
                    "A miserable day.\nA rotten sort of day.\nI'd like to take this day back.\nEverything felt grey today.\nI sighed a lot today.\nI felt like a wet sock today.\nMy feet were heavy today, and so was the rest of me."
                            + "\nI'd give this day away, but who'd want it?\nThere was a cloud over all of it.\nIf today were a soup, I'd send it back."
                            + "\nOne bad thing, and then its friends came along.\nI kept waiting for the good part."),
                    null, null, null, null, null, null, null);
            default -> null;
        };
    }

    /** The day's haul passed a good amount of one thing. */
    static DiaryWords.W haul(int count, String item) {
        return new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.haul",
                "A good haul today: %1$s %2$s.\nPut away %1$s %2$s. Not bad.\n%1$s %2$s in storage today.\nBrought in %1$s %2$s.\nA fine haul: %1$s %2$s.\n%1$s %2$s stacked in storage.\nBrought home %1$s %2$s.\nA pile of %1$s %2$s in storage.\n%1$s %2$s. A good day's take."
                        + "\n%1$s %2$s. I'm pleased with that.\nLook at that: %1$s %2$s in storage.\n%1$s %2$s, all put away.\n%1$s %2$s. The chests felt it."
                        + "\nCounted twice: %1$s %2$s.\n%1$s %2$s today. Not a small pile.\nThere was a gap in storage. Now it holds %1$s %2$s."
                        + "\n%1$s %2$s. I wouldn't want to carry that twice.\n%1$s %2$s, safe in storage.\n%1$s %2$s for the village today."
                        + "\n%1$s %2$s. Somebody will be glad of that.", count, item),
                Tr.s("screen.dynamicvillages.diary.w.haul.hard", "Put away %1$s %2$s today. Good work.\n%1$s %2$s in storage. Proud of that.\n%1$s %2$s. I'll beat that tomorrow."
                        + "\n%1$s %2$s. That's what a day is for.\n%1$s %2$s today. My arms know the number.\n%1$s %2$s. I could carry more. Tomorrow I will.", count, item),
                Tr.s("screen.dynamicvillages.diary.w.haul.easy", "%1$s %2$s put away. Not bad at all.\n%1$s %2$s, and I didn't even rush."
                        + "\n%1$s %2$s. I surprised myself.\n%1$s %2$s in storage. That should last a while. So I can rest a while.", count, item),
                Tr.s("screen.dynamicvillages.diary.w.haul.chatty", "%1$s %2$s! I'll tell everyone.\nBrought in %1$s %2$s! Wait till they hear."
                        + "\n%1$s %2$s! Go and have a look at the storage!\n%1$s %2$s! I'd shout it from the roof!\n%1$s %2$s today! That's a story by itself!", count, item),
                Tr.s("screen.dynamicvillages.diary.w.haul.quiet", "%1$s %2$s put away, quietly.\n%1$s %2$s. Nobody saw, but I know."
                        + "\n%1$s %2$s. I put it all away and went on.\n%1$s %2$s in storage. I don't need a cheer.", count, item),
                Tr.s("screen.dynamicvillages.diary.w.haul.quick", "%1$s %2$s already. Fast!\n%1$s %2$s. Quick work."
                        + "\n%1$s %2$s, in and away.\n%1$s %2$s, in and stacked before I'd counted to ten.", count, item),
                Tr.s("screen.dynamicvillages.diary.w.haul.steady", "%1$s %2$s, bit by bit.\n%1$s %2$s, one at a time."
                        + "\n%1$s %2$s. Many small bits make a big pile.\n%1$s %2$s, stacked neatly.", count, item),
                null);
    }

    // ---------------------------------------------------------------------
    // Bedtime thoughts
    // ---------------------------------------------------------------------

    static String nightRaidWon() {
        return Tr.s("screen.dynamicvillages.diary.w.night.raid_won",
                "The raiders are gone. I can breathe.\nWe beat the raiders. Proud of us.\nSafe again. We won.\nThe raid is over, and we're still here.\nWe stood together and won."
                        + "\nI'll sleep tonight. We all will.\nWe're still here. The raiders aren't.\nI'm proud to live with people like these."
                        + "\nThe horns have stopped. What a lovely sound that is, nothing.");
    }

    static String nightRaidLost() {
        return Tr.s("screen.dynamicvillages.diary.w.night.raid_lost",
                "We lost to the raiders. I can't sleep.\nThe raiders won. I keep thinking about it.\nA dark day. The raiders beat us.\nI can still hear the horns.\nWe lost today. It hurts."
                        + "\nI keep hearing the horn. It isn't there.\nThey were too strong for us today.\nTomorrow we pick up the pieces."
                        + "\nI'd like to wake up and find that today was a dream.");
    }

    static String nightLoss(String name) {
        return Tr.s("screen.dynamicvillages.diary.w.night.loss",
                "I keep thinking about %1$s.\nI'll miss %1$s.\nThe village feels empty without %1$s.\nGoodnight, %1$s, wherever you are.\nI wish %1$s were still here."
                        + "\nI'll leave a thought here for %1$s.\nEvery quiet moment has %1$s in it.\nGoodnight, %1$s. I'll remember you.\nI had things to tell %1$s. Now I tell them to this page.", name);
    }

    static String nightBirth() {
        return Tr.s("screen.dynamicvillages.diary.w.night.birth",
                "A new baby in the village. A good day.\nA baby! The village is growing.\nA little one has joined us.\nThe village got a bit bigger today.\nA baby! That made me smile."
                        + "\nSomewhere there's a tiny new voice tonight.\nA baby. The world starts over again.\nI wonder what the little one will be one day."
                        + "\nNew life in the village. I'll sleep well on that.");
    }

    static DiaryWords.W nightHungry() {
        return new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.night.hungry",
                "Hungry. Someone should fill the storage.\nWent to bed hungry.\nHard to sleep on an empty stomach.\nMy stomach's keeping me awake.\nA hungry night.\nMaybe I'll dream of a full plate.\nFood first tomorrow. Before anything else.\nMy stomach has a lot to say tonight."
                        + "\nIf I dream, it'll be of soup.\nHungry to bed, hungry to rise. I hope not.\nMy stomach has been talking all evening. I have no answer for it."
                        + "\nI drank some water and told myself it was stew."),
                null, null, null, null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.night.hungry.child", "I'm still hungry.\nMy tummy's grumbling.\nI dreamed about cake."));
    }

    static String nightNoBed() {
        return Tr.s("screen.dynamicvillages.diary.w.night.no_bed",
                "Another night without a bed.\nNo bed again. Maybe tomorrow.\nThe ground again tonight.\nI'd love a bed of my own.\nStars for a roof again.\nThe ground is hard. I'll manage.\nI hope there's a bed for me soon.\nNo bed tonight. Maybe tomorrow."
                        + "\nI'll look for a soft bit of ground and call it home.\nOne day I'll have a door, and a bed behind it.\nThe sky is a high ceiling. It lets the cold in."
                        + "\nI've picked a spot. It's as good as any other spot.\nA bed isn't much to ask. Is it?\nNo pillow, no blanket, no door. Goodnight.");
    }

    static DiaryWords.W nightHaul() {
        return new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.night.haul",
                "Long day, but a good one.\nTired, but it was worth it.\nA busy day. A good one.\nMy arms ache. Good.\nI did a lot today.\nHeavy arms, light heart.\nA full day, and plenty to show for it.\nThat was a proper day's work."
                        + "\nI'll sleep like a log. A log that worked all day.\nMy hands are still warm from it.\nI left something behind today that wasn't there this morning."
                        + "\nTired in every finger. It was a good day.\nI look at my hands and I'm quite pleased with them.\nWork like that makes a pillow soft."
                        + "\nThe chests are fuller and I'm emptier. Fair enough.\nI can point at something and say: that was me.\nGood tired. That's the best kind."
                        + "\nA day with weight to it."),
                Tr.s("screen.dynamicvillages.diary.w.night.haul.hard", "Worked hard today. Proud of it.\nA big day's work. More tomorrow.\nI gave it everything today.\nSore and satisfied.\nThat's how a day should go."
                        + "\nThat was a day I can be proud of.\nEverything I had went into today.\nIf every day went like that, we'd have a city by spring."),
                Tr.s("screen.dynamicvillages.diary.w.night.haul.easy", "Did more than I meant to. Time to rest.\nSo much work! I need a long sleep.\nAll that work! I hardly know myself.\nI worked. A lot. Let's not make a habit of it.\nMy feet would like a word with me."
                        + "\nI did so much today that I scared myself.\nSomebody worked very hard today. It was me. I'm as surprised as you."
                        + "\nTomorrow I'll do half. Or a quarter."),
                null, null, null, null, null);
    }

    static DiaryWords.W nightFriend(String friend) {
        return new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.night.friend",
                "Good talk with %1$s today.\nGlad I saw %1$s today.\n%1$s made my day.\nThinking about what %1$s said.\nTime with %1$s. That was nice.\nI'm glad %1$s is around.\nI hope %1$s sleeps well too.\n%1$s is good for a smile.\nA day with %1$s in it is a good day."
                        + "\nMy chat with %1$s is still going round in my head.\nTalked with %1$s today. It's easier to sleep after that.\nI should tell %1$s more often that I like our talks."
                        + "\nA good word from %1$s goes a long way.\nIf I count the good things of today, %1$s is one of them.\nSome people make a village a home. %1$s does."
                        + "\nGoodnight, %1$s. You can't hear me, but still.", friend),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.night.friend.chatty", "Talking with %1$s was the best part of today!\nCan't wait to see %1$s again!\nI've already thought of ten things to tell %1$s tomorrow!\n%1$s and I could talk till morning!\nMy chat with %1$s was over far too soon!"
                        + "\nThings I forgot to tell %1$s today: too many!\nIf %1$s were here now, I'd still be talking!\nMy chat with %1$s today! I keep thinking of things I should have said!", friend),
                Tr.s("screen.dynamicvillages.diary.w.night.friend.quiet", "A good chat with %1$s. That was enough.\n%1$s is good company.\nI like how quiet it can be with %1$s.\n%1$s doesn't mind when I say little. That's a friend.\nSaw %1$s today. The good kind of company."
                        + "\n%1$s and I talked today. I liked it. That's a lot, from me.\nI don't need many people. %1$s is one of them.\nToday %1$s and I talked. I'm still thinking about it. In a good way.", friend),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.night.friend.child", "I like %1$s so much!\n%1$s is my best friend!\nTomorrow I'm going to talk to %1$s again!\n%1$s and me are a team!\nI hope I see %1$s tomorrow!"
                        + "\nGoodnight, %1$s! Goodnight, me!\nMe and %1$s are going to live in a castle one day!\nI talked with %1$s today and it was the best part!", friend));
    }

    static String feelHungry() {
        return Tr.s("screen.dynamicvillages.diary.w.feel.hungry",
                "Went to bed hungry.\nMy stomach's growling as I fall asleep.\nHungry. Tomorrow I eat first.\nToo hungry to sleep well.\nI'll dream of bread tonight.\nMy belly kept me company tonight. Loudly.\nWent to sleep thinking of soup.\nNo full belly tonight.\nBed on an empty stomach."
                        + "\nMy stomach and I don't agree about bedtime.\nGoodnight. I'd eat this page if it had butter on it.\nHungry. I counted loaves instead of sheep."
                        + "\nI'm trying to sleep. My stomach is telling stories.\nAn empty stomach makes a long night.");
    }

    static DiaryWords.W feelLow() {
        return new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.feel.low",
                "A rough day. Tomorrow will be better.\nNot my best day.\nA hard day. Glad it's done.\nOne of those days.\nTomorrow's a fresh start.\nNot a day I'll miss.\nI'll be glad to turn this page.\nToday was heavy.\nI hope tomorrow is kinder.\nSome days are just like this."
                        + "\nToday sat on my shoulders.\nI'll put today in a drawer and close it.\nI don't want to talk about today. I'll sleep instead."
                        + "\nA grey day, inside. Tomorrow can't be the same colour.\nI got through it. That counts.\nToday had too many hours in it."
                        + "\nI'm tired of today.\nA day with the sun behind something.\nNot every page can be a nice one."),
                Tr.s("screen.dynamicvillages.diary.w.feel.low.hard", "A rough day. I'll do better tomorrow.\nA bad day. I'll work it off tomorrow.\nNot good enough today. Tomorrow, then.\nA hard day. Hard days end too."
                        + "\nI'm not proud of today. I'll make up for it.\nToday was uphill. I like hills, but not that one.\nA bad day. I gave what I had. It wasn't much."),
                Tr.s("screen.dynamicvillages.diary.w.feel.low.easy", "A rough day. Best to sleep it off.\nNot a nice day. Blanket over my head.\nA bad day. Sleep fixes most things.\nEven resting felt wrong today."
                        + "\nToday was too much of everything. Sleep, please.\nI'd like to hand today back."),
                Tr.s("screen.dynamicvillages.diary.w.feel.low.chatty", "A rough day. I need a good talk tomorrow.\nA bad day. I didn't even feel like talking.\nNot a good day. Somebody cheer me up tomorrow!\nA rough one. I'll tell someone about it, that helps."
                        + "\nA bad day. When I don't talk, that's how you know.\nA sad day. I'd have liked an ear or two."),
                Tr.s("screen.dynamicvillages.diary.w.feel.low.quiet", "A rough day. Glad it's over.\nA bad day. I'd rather not write more.\nNot a good day. I kept it inside.\nLow today. The quiet didn't help."
                        + "\nA bad day. I'll say no more.\nI was sad today. I don't think it showed."),
                Tr.s("screen.dynamicvillages.diary.w.feel.low.quick", "A bad day. At least it's over.\nI couldn't outrun this one.\nA rough day. On to the next."
                        + "\nNot a good day. I'd have run out of it if I could.\nBad day. Over now. Good."),
                Tr.s("screen.dynamicvillages.diary.w.feel.low.steady", "A bad day. They pass, like all days.\nA rough one. Tomorrow I'll start again.\nNot a good day. I'll sleep, and then we'll see."
                        + "\nA low day. The next one is already on its way.\nToday was heavy. I'll put it down now."),
                Tr.s("screen.dynamicvillages.diary.w.feel.low.child", "I didn't like today.\nToday was a bad day. I want a hug.\nTomorrow has to be better.\nI was a bit sad today."
                        + "\nToday wasn't nice. I don't want it again.\nI was sad today. My shoes were sad, too.\nI hope tomorrow is a happy one."));
    }

    static DiaryWords.W feelGood() {
        return new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.feel.good",
                "A good day.\nA fine day, all in all.\nA nice day. I'm happy.\nToday was kind to me.\nA good one. More like this, please.\nToday was a good one.\nA day I'd keep.\nToday went well.\nVery little to complain about. A good day.\nI'd call that a good day."
                        + "\nI went looking for the best bit of today and couldn't choose.\nToday fitted me like an old boot.\nA good day. I'll remember it when I need one."
                        + "\nToday was all right by me. More than all right.\nIf days were apples, I'd have picked this one.\nA day that went by with a smile."
                        + "\nI'm glad I got up today.\nGood things don't have to be big. Today they weren't.\nI'd do today again just as it was."
                        + "\nThe kind of day you don't notice until it's over. Then you miss it.\nAll in all, I'm a lucky one."),
                Tr.s("screen.dynamicvillages.diary.w.feel.good.hard", "A good, honest day.\nA day well spent.\nTired in the good way.\nToday counted for something.\nA useful day. The best kind."
                        + "\nA good day. I went to bed with nothing left over.\nGood. I gave it what I had.\nA day with some use in it. That's how I like them."),
                Tr.s("screen.dynamicvillages.diary.w.feel.good.easy", "A nice, easy day.\nA lovely, lazy day.\nI took my time, and the day took its own.\nA soft sort of day.\nGood day. I've put my worries down for now."
                        + "\nA good day. It didn't ask much, and I didn't give much.\nToday felt light. I only had to be there."
                        + "\nA day like a warm bath."),
                Tr.s("screen.dynamicvillages.diary.w.feel.good.chatty", "A good day! Ask me about it!\nGood day! I hope everyone had one.\nA good day. I've got stories for a week!\nWhat a lovely day. I want to tell someone!\nA good day! I'm in the mood for a chat."
                        + "\nA good day! I could fill three pages about it!\nToday was lovely! I'll tell anybody who stands still!\nGood day! And tomorrow I get to talk about it, too!"),
                Tr.s("screen.dynamicvillages.diary.w.feel.good.quiet", "A good, quiet day.\nPeaceful and good.\nA small, good day.\nA good day. I'll keep it to myself.\nCalm and kind, today was."
                        + "\nA good day. It was kind to me and asked no questions.\nToday was gentle. I like gentle.\nA good day. It didn't need many words. Nor do I."),
                Tr.s("screen.dynamicvillages.diary.w.feel.good.quick", "Good day. Fast day.\nA good day, over in a blink.\nBusy, fast and good.\nToday flew. I liked it.\nGood day. Next one, please."
                        + "\nA good day. It could hardly keep up with me.\nWhoosh. That was a good one.\nGood day. It was over before I could count it."),
                Tr.s("screen.dynamicvillages.diary.w.feel.good.steady", "Slow day. Good day.\nA day in good order.\nEverything in its time. A good day.\nA good day, all things counted.\nToday went just as a day should."
                        + "\nA good day, built one hour at a time.\nGood. I'd put this day on a shelf and look at it.\nA good day. I'd like it repeated, exactly."),
                Tr.s("screen.dynamicvillages.diary.w.feel.good.child", "Best day ever!\nToday was so fun!\nToday was the best!\nI want today again tomorrow!\nI had fun all day!\nToday gets a gold star!"
                        + "\nToday was as good as cake!\nI'm happy, from my head to my toes!\nGood day! I want to keep it in a jar!"
                        + "\nToday was super! I'm going to tell my pillow!"));
    }

    static DiaryWords.W feelOk() {
        return new DiaryWords.W(Tr.s("screen.dynamicvillages.diary.w.feel.ok",
                "An ordinary day.\nNothing special today.\nA plain sort of day.\nJust another day.\nNot bad, not great.\nA day like any other.\nIt was a day. It's done.\nToday was fine.\nSome days just go by.\nA middling sort of day."
                        + "\nA day. I've had worse, I've had better.\nToday came, stayed for a while and left.\nNot every day needs a story."
                        + "\nA day like a plain slice of bread. It does the job.\nToday was here. So was I."
                        + "\nA day. It had a beginning and an end, and me in the middle.\nIt went. Neither fast nor slow.\nA so-so sort of day.\nAn everyday sort of day. There are a lot of those."
                        + "\nA day in the middle of all the other days."),
                Tr.s("screen.dynamicvillages.diary.w.feel.ok.hard", "Could have done more.\nDecent. Tomorrow, more.\nA fair day. I can do better.\nNot my best work, not my worst.\nFine. Tomorrow I'll push harder."
                        + "\nAll right, but I've had days with more in them.\nFair. I left some of today unused.\nIt was enough. Enough isn't much."),
                Tr.s("screen.dynamicvillages.diary.w.feel.ok.easy", "Nothing special. That's fine.\nA calm day. Fine by me.\nNot much to write about. Lovely.\nAn easy enough day.\nA day of not very much. I approve."
                        + "\nA day that didn't push. We got on.\nA middling day. I met it halfway."),
                Tr.s("screen.dynamicvillages.diary.w.feel.ok.chatty", "Not much going on today.\nQuiet day. Not enough news.\nNothing worth telling twice.\nI've had days with more to tell.\nA plain day. I'll have to make it sound better."
                        + "\nA plain day. I'll add a dragon when I tell it.\nSo-so! Do you know how hard so-so is to talk about?"
                        + "\nA so-so day. It could have used more people in it."),
                Tr.s("screen.dynamicvillages.diary.w.feel.ok.quiet", "Nothing much. That suits me.\nA day without fuss.\nA plain day. I've no complaints.\nToday was quiet enough."
                        + "\nA day without corners. Fine.\nNobody will ask me about today. That's all right.\nA plain day. It passed quietly, like me."),
                Tr.s("screen.dynamicvillages.diary.w.feel.ok.quick", "An ordinary day, quickly gone.\nNothing special. Next.\nToday went by while I was busy.\nA normal day at a normal run."
                        + "\nOne more day behind me. That was fast.\nAn all right day. I didn't stop to look at it."),
                Tr.s("screen.dynamicvillages.diary.w.feel.ok.steady", "Another day. That's fine.\nSteady as ever.\nA day like the others. I like the others.\nOne more day, neatly done.\nToday went along at its own pace."
                        + "\nToday did what days do.\nToday kept to its lines, more or less.\nOne more page, one more day. Good enough."),
                null);
    }

    // ---------------------------------------------------------------------
    // Page titles
    // ---------------------------------------------------------------------

    static String titleRaid() { return Tr.s("screen.dynamicvillages.diary.w.title.raid", "Raid day\nThe day of the raid\nA day of fighting"
            + "\nRaiders at the door\nThe day the raiders came\nShields up\nThe day the horn blew"
            + "\nA day I'll tell stories about\nHorns and dust\nRaiders, of all things"); }
    static String titleLoss() { return Tr.s("screen.dynamicvillages.diary.w.title.loss", "A sad day\nA day of loss\nA heavy day"
            + "\nA day with a hole in it\nThe hardest kind of day\nA quiet, sad day\nNo words today\nA day of goodbyes\nA dark day"); }
    static String titleBirth() { return Tr.s("screen.dynamicvillages.diary.w.title.birth", "A happy day\nA day of new life\nA joyful day"
            + "\nSomebody new\nA very small neighbour\nA day of tiny toes\nA little surprise\nGood news in a blanket\nOne more of us"
            + "\nA cradle day"); }
    static String titleHungry() { return Tr.s("screen.dynamicvillages.diary.w.title.hungry", "A hungry day\nAn empty day\nEmpty plates\nA growling day"
            + "\nToo little on my plate\nMy loud stomach\nDreaming of bread\nCrumbs would have done\nHungry to bed\nA stomach with opinions"); }
    static String titleNoBed() { return Tr.s("screen.dynamicvillages.diary.w.title.no_bed", "Another night outside\nNo bed again\nA night under the stars\nThe ground again\nStill no bed\nA day without a bed\nNowhere to sleep\nNo bed of my own"
            + "\nA pillow would be nice\nThe ground for a mattress\nNo roof of my own\nBed wanted\nCold toes"); }
    static String titleStorm() { return Tr.s("screen.dynamicvillages.diary.w.title.storm", "A stormy day\nThunder and rain\nA wild day\nThe day the sky growled\nLoud skies"
            + "\nWind and growling\nLightning day\nA day for staying dry\nThe big rumble\nThe sky was angry\nHold on to your hat\nThunder over the roofs"); }
    static String titleTrouble() { return Tr.s("screen.dynamicvillages.diary.w.title.trouble", "A hard day\nA frustrating day\nA day of trouble\nA tough day\nA day of sighs\nNot my day\nAn uphill day\nOne of those days"
            + "\nNothing went as it should\nA day of sighing\nA stubborn day\nTwo steps back\nA bit of a mess\nA day that got in my way"
            + "\nMostly trouble\nCould have gone better\nA long, long day\nA knot of a day\nTry again tomorrow\nThings to fix"); }
    static String titleHaul() { return Tr.s("screen.dynamicvillages.diary.w.title.haul", "A day of piles\nA busy day\nA productive day\nA big day's work\nA heavy basket\nPlenty put away\nPlenty to carry\nA day that paid off"
            + "\nSore arms, happy heart\nA good day's take\nLook what I did\nFull baskets\nWorth the sweat\nThe chests know my name"
            + "\nA day to be proud of\nHeavy arms\nCarry, stack, repeat\nQuite a pile\nA job well done\nSomething to show for it"); }
    static String titleLonely() { return Tr.s("screen.dynamicvillages.diary.w.title.lonely", "A lonely day\nA quiet, lonely day\nA little bit alone\nWishing for company\nFeeling alone"
            + "\nWaiting for a hello\nOne stool, one me\nWhere is everybody?\nMissing a good chat"
            + "\nTalking to myself"); }
    static String titleRain() { return Tr.s("screen.dynamicvillages.diary.w.title.rain", "A rainy day\nA wet day\nA grey day\nA drizzly day\nRain on the roof\nA day of puddles\nUmbrella weather\nWet boots"
            + "\nDrip, drip, drip\nA drumming on the roof\nRain, rain, rain\nA day of grey skies\nA damp sort of day"
            + "\nGood weather for ducks\nPuddles everywhere\nClouds and drizzle\nA day for a warm drink\nGrey and dripping"); }
    static String titleMet() { return Tr.s("screen.dynamicvillages.diary.w.title.met", "A day of hellos\nGood to meet you\nFirst hellos\nA first chat or two\nNames I know now"
            + "\nMore than a nod\nA name for a face\nSomebody new to talk to\nOut of my shell\nGetting to know people\nHello, and hello again"
            + "\nA good first word\nNot a stranger any more\nHow do you do?"); }
    static String titleGood() { return Tr.s("screen.dynamicvillages.diary.w.title.good", "A good day\nA bright day\nA lucky day\nA happy little day\nA day to keep\nA sunny sort of day\nSomething went right\nA day with a smile"
            + "\nA lovely day\nOne of the good ones\nMore of these, please\nA day worth writing down\nA good bit of luck\nThe good sort of day"
            + "\nSmall joys\nA day like warm bread\nMore good than bad\nSomething to smile about\nJust right"
            + "\nA kind day"); }
    static String titleWork() { return Tr.s("screen.dynamicvillages.diary.w.title.work", "A day of hard work\nA working day\nA full day\nBusy hands\nHands full\nWork, work, work\nNose to the grindstone\nA day of doing"
            + "\nSleeves up\nSweat and sore feet\nOne job after another\nHard at it\nWork and more work\nA long shift\nTools down at last"
            + "\nAn honest day\nEarned my supper\nHands never still\nOn with the job\nAll in a day's work"); }

    // Titles that name who or what the day was about (honest diary round 6).
    static String titleLossOf(String name) {
        return Tr.s("screen.dynamicvillages.diary.w.title.loss_of",
                "Goodbye, %1$s\nFor %1$s\nMissing %1$s\nThinking of %1$s\nWithout %1$s", name);
    }

    static String titleCaughtOf(String name) {
        return Tr.s("screen.dynamicvillages.diary.w.title.caught_of",
                "Come home, %1$s\nWaiting for %1$s\nHold on, %1$s\nWorried about %1$s\nBring back %1$s", name);
    }

    static String titleMetOf(String name) {
        return Tr.s("screen.dynamicvillages.diary.w.title.met_of",
                "Hello, %1$s\nA first talk with %1$s\nGetting to know %1$s\nMe and %1$s\nSo that's %1$s\nNice to meet you, %1$s\nA chat with %1$s", name);
    }

    static String titleHaulOf(String item) {
        return Tr.s("screen.dynamicvillages.diary.w.title.haul_of",
                "The day of the %1$s\nA heap of %1$s\n%1$s everywhere\nUp to my ears in %1$s\n%1$s, %1$s, %1$s\nA mountain of %1$s\nA day full of %1$s\nI'll dream of %1$s\nMore %1$s, please\nMostly %1$s", item);
    }

    static String titleGoodChild() {
        return Tr.s("screen.dynamicvillages.diary.w.title.good_child",
                "Best day ever\nA gold star day\nA day like cake\nHooray\nA giggly day\nA day for a big smile\nA very good day, by me\nToday was a treasure\nAll good things");
    }

    /** A long time on duty: by day or by night. */
    static String titleWatch() {
        return Tr.s("screen.dynamicvillages.diary.w.title.watch",
                "A long watch\nOn guard\nEyes open\nMy watch\nOn duty, start to finish\nStanding straight\nOne more watch\nChin up, eyes open\nA good long look around\nBoots on, eyes open");
    }

    static String titleSchool() {
        return Tr.s("screen.dynamicvillages.diary.w.title.school",
                "A school day\nSo much school\nSums and letters\nMy head is full\nA day of learning\nBig words\nI know more now\nInk on my fingers\nHand up, please\nA very long lesson");
    }

    // ---------------------------------------------------------------------
    // Round 15: short endings in a lean or a mood
    // ---------------------------------------------------------------------

    @Nullable
    static String leanEnd(DiaryVoice.Lean lean, DiaryVoice.Topic topic) {
        return switch (lean) {
            case HARD -> switch (topic) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.end.hard.work", "Tomorrow, more.\nNo slacking.\nWork's good for you.\nThere's always more to do.\nGood, solid work."
                        + "\nThat's how things get done.\nI'm not tired yet.");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.end.hard.rest", "Not too long, though.\nThen on with things.\nShort and sweet."
                        + "\nNow I'm itching to go again.\nThat'll do.");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.end.hard.food", "Fuel for work.\nNow, back to it.\nEnough to keep going."
                        + "\nEnough. On I go.\nThat'll keep my arms going.");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.end.hard.people", "Then back to work.\nNice, but work's waiting."
                        + "\nGood. Now, things to do.\nAnd on we go.");
                case NIGHT -> Tr.s("screen.dynamicvillages.diary.w.end.hard.night", "Early start tomorrow.\nRested for tomorrow's work."
                        + "\nTomorrow won't build itself.\nI've earned this one.");
            };
            case EASY -> switch (topic) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.end.easy.work", "Then a nap, maybe.\nNo rush.\nIt wasn't so bad, once I'd started.\nI'll get there.\nGently does it."
                        + "\nOne yawn at a time.\nI'm pacing myself.");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.end.easy.rest", "Bliss.\nI could do this all day.\nThe best part of the day."
                        + "\nMore of that, please.\nI'm good at this.");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.end.easy.food", "Delicious.\nI could eat that again.\nNap time next."
                        + "\nI'd call that time well spent.\nMy belt and I need a word.");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.end.easy.people", "Nice and easy.\nGood company, no rush."
                        + "\nNo hurry at all.\nWe took it easy.");
                case NIGHT -> Tr.s("screen.dynamicvillages.diary.w.end.easy.night", "Sleep, lovely sleep.\nThe pillow calls."
                        + "\nThe best part of the day.\nDon't wake me.");
            };
            case CHATTY -> switch (topic) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.end.chatty.work", "You should have seen me!\nAnyone want to hear about it?\nI'll tell them all later!"
                        + "\nAsk me how it's going!\nI'll have a story about it later!");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.end.chatty.rest", "Hoped someone would come by!\nAnyone around for a chat?"
                        + "\nI had a few things to say, but to whom?\nIt was a bit quiet for me.");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.end.chatty.food", "I could talk about food all day!\nBetter with company!"
                        + "\nI'd have liked to tell somebody.\nFood and a story, that's the best meal.");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.end.chatty.people", "I love a good chat!\nSo much to talk about!\nWe could have talked all day!"
                        + "\nThere's always more to say!\nI'd barely started!\nI'll go on where we stopped!");
                case NIGHT -> Tr.s("screen.dynamicvillages.diary.w.end.chatty.night", "So much to tell tomorrow!\nGoodnight, everyone!"
                        + "\nI'll dream out loud.\nMore news tomorrow!");
            };
            case QUIET -> switch (topic) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.end.quiet.work", "Nice and quiet...\nNo fuss, no noise.\nJust me and the work..."
                        + "\nI like it when nobody talks to me.\nI kept my thoughts to myself...");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.end.quiet.rest", "Peace, at last...\nSo still..."
                        + "\nNobody noticed me...\nJust breathing...");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.end.quiet.food", "In peace...\nSimple, and fine."
                        + "\nNobody asked me anything...\nA good, quiet plate...");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.end.quiet.people", "That was enough talking...\nNow, some quiet..."
                        + "\nI'll be quiet for a while now...\nIt was nice. It was enough...");
                case NIGHT -> Tr.s("screen.dynamicvillages.diary.w.end.quiet.night", "Quiet, finally...\nThe village sleeps..."
                        + "\nNo more words for today...\nThe dark doesn't ask anything...");
            };
            case QUICK -> switch (topic) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.end.quick.work", "Done. Next.\nNo time to waste.\nOn to the next thing."
                        + "\nQuick hands today.\nOff like an arrow.");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.end.quick.rest", "Short one.\nEnough rest."
                        + "\nThat was plenty.\nAnd up again.");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.end.quick.food", "Gone in a flash.\nDone eating."
                        + "\nNext!\nDown in one go.");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.end.quick.people", "Quick chat. Moving on.\nShort and sweet."
                        + "\nSaid it, done, off again.\nTalk fast, walk fast.");
                case NIGHT -> Tr.s("screen.dynamicvillages.diary.w.end.quick.night", "Out like a light.\nSleep. Fast."
                        + "\nQuick, before I think of something.\nAsleep before I'm lying down.");
            };
            case STEADY -> switch (topic) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.end.steady.work", "One thing at a time.\nSlow and sure.\nNo need to hurry."
                        + "\nStep by step.\nIt'll be done when it's done.");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.end.steady.rest", "Took my time.\nA calm moment."
                        + "\nA good pause keeps you going.\nNice and even.");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.end.steady.food", "No need to hurry.\nEvery bite counted."
                        + "\nAs a meal should be.\nI like to finish what I start.");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.end.steady.people", "Good to take time for people.\nA calm talk."
                        + "\nWe didn't rush a word.\nGood talks need time.");
                case NIGHT -> Tr.s("screen.dynamicvillages.diary.w.end.steady.night", "Slow day. Good day.\nAll in good order."
                        + "\nOne day, neatly put away.\nEverything in its place.");
            };
            case CHILD -> switch (topic) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.end.child.work", "I like knowing stuff!\nMy head is full of questions!"
                        + "\nI'm getting clever!\nI know lots of things now!\nI'm going to put my hand up!");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.end.child.rest", "So fun!\nAgain tomorrow!"
                        + "\nI want more of that!\nI like not having to do anything!");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.end.child.food", "Yum!\nMore please!"
                        + "\nYum yum yum!\nAll gone!\nI want to lick the plate!");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.end.child.people", "I like talking!\nBest day!"
                        + "\nTalking is fun!\nI had so many things to say!");
                case NIGHT -> Tr.s("screen.dynamicvillages.diary.w.end.child.night", "Night night!\nSweet dreams, me!"
                        + "\nSee you tomorrow, moon!\nShh, I'm asleep already.");
            };
            case PLAIN -> null;
        };
    }

    static String glumEnd(DiaryVoice.Topic topic) {
        return switch (topic) {
            case WORK -> Tr.s("screen.dynamicvillages.diary.w.end.glum.work", "Sigh.\nHard to care today.\nNot my day."
                    + "\nOne hour, then another.\nI just want it done.");
            case REST -> Tr.s("screen.dynamicvillages.diary.w.end.glum.rest", "Didn't help much.\nStill feel heavy."
                    + "\nMy thoughts came along.\nIt didn't get lighter.");
            case FOOD -> Tr.s("screen.dynamicvillages.diary.w.end.glum.food", "Hard to enjoy it.\nTasted of nothing today."
                    + "\nIt didn't cheer me up.\nIt went down, that's all.");
            case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.end.glum.people", "Didn't cheer me up much.\nI wasn't much company."
                    + "\nMy mind was elsewhere.\nI tried to smile.");
            case NIGHT -> Tr.s("screen.dynamicvillages.diary.w.end.glum.night", "Long day.\nEnough of today."
                    + "\nGoodnight, bad day.\nI'm so tired of today.");
        };
    }

    static String brightEnd(DiaryVoice.Topic topic) {
        return switch (topic) {
            case WORK -> Tr.s("screen.dynamicvillages.diary.w.end.bright.work", "Feeling good!\nWhat a day!\nEverything's going right."
                    + "\nIt's going like a song.\nToday I could do anything.");
            case REST -> Tr.s("screen.dynamicvillages.diary.w.end.bright.rest", "Feeling great.\nLife's good."
                    + "\nHappy as I am.\nNot a worry in my head.");
            case FOOD -> Tr.s("screen.dynamicvillages.diary.w.end.bright.food", "Lovely!\nEven tastier today."
                    + "\nI could taste the good mood in it.\nEverything tastes better today.");
            case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.end.bright.people", "That made my day!\nSuch good company."
                    + "\nThat did me good.\nI could have hugged somebody.");
            case NIGHT -> Tr.s("screen.dynamicvillages.diary.w.end.bright.night", "A good one.\nSmiling as I fall asleep."
                    + "\nWhat a nice one.\nI'd do it all again.");
        };
    }

    // ---------------------------------------------------------------------
    // Round 19: the day's facts, added after a line
    // ---------------------------------------------------------------------

    static String factHaul(int count, String item) {
        return Tr.s("screen.dynamicvillages.diary.w.fact.haul",
                "%1$s %2$s so far.\nThat's %1$s %2$s today.\n%1$s %2$s put away already.\nUp to %1$s %2$s now.\n%1$s %2$s, and the day's not over.\nI counted %1$s %2$s so far.\nAlready %1$s %2$s today.\n%1$s %2$s up to now."
                        + "\n%1$s %2$s today, and counting.\nI'm at %1$s %2$s.\nThat brings me to %1$s %2$s.\n%1$s %2$s, if I've counted right."
                        + "\nI've carried %1$s %2$s so far.\n%1$s %2$s so far, and I'm not finished.", count, item);
    }

    static String factAfterMeal() {
        return Tr.s("screen.dynamicvillages.diary.w.fact.after_meal",
                "Full belly, back to it.\nFed and ready.\nThat meal helped.\nGood to have eaten first.\nWork goes better on a full stomach.\nI had crumbs on my sleeve.\nFood first, then work. That's the rule.\nStill tasting that meal."
                        + "\nMy stomach is on my side now.\nNothing like work with something in your belly.\nI still had crumbs on my chin."
                        + "\nFed, and it shows.\nI could work for two now. I won't, but I could.");
    }

    static String factLateWork() {
        return Tr.s("screen.dynamicvillages.diary.w.fact.late_work",
                "Getting late, though.\nThe day's nearly done.\nNot long till evening.\nThe sun's getting low.\nAlmost evening already.\nThe shadows are getting long.\nOne last push before evening.\nWhere did the day go?"
                        + "\nThe light is going.\nIt's later than I thought.\nI'll finish this bit, then that's it.\nThe day is folding itself up."
                        + "\nSoon it'll be too dark to see my hands.\nMy stomach is thinking of supper already.");
    }

    static String factHomeLate() {
        return Tr.s("screen.dynamicvillages.diary.w.fact.home_late",
                "Home in the dark.\nHome after dark.\nLate home tonight.\nThe stars were out already.\nIt was dark when I got in.\nA long day. Home late.\nI needed a light to find my door.\nThe sun was long gone."
                        + "\nI found the door by feel.\nLate. My supper gave up on me.\nLate. I'm not counting how late.\nThe way home is longer in the dark."
                        + "\nThe moon got here first.\nThe dark walked along with me.");
    }

    static String factLateNight() {
        return Tr.s("screen.dynamicvillages.diary.w.fact.late_night",
                "Late night.\nWay past bedtime.\nIt's very late.\nUp far too late.\nI should have been asleep hours ago.\nTomorrow I'll feel this.\nUp later than I meant to be.\nNobody else was awake, I think."
                        + "\nEven the night looked tired.\nI yawned so hard that my ears popped.\nFar too late to be sensible.\nIf I write any slower, it's morning."
                        + "\nI'll be sorry in the morning.\nThe candle looked at me funny.");
    }

    static String factUpEarly() {
        return Tr.s("screen.dynamicvillages.diary.w.fact.up_early",
                "Up before the sun.\nStill dark out.\nThe day hadn't started yet.\nUp before the birds.\nUp earlier than usual.\nThe village was still dark.\nAwake before the sun had its boots on.\nI beat the sun today.");
    }

    static String factSleptIn() {
        return Tr.s("screen.dynamicvillages.diary.w.fact.slept_in",
                "Slept in a bit.\nLater than usual.\nOverslept a little.\nThe sun was well up.\nI stayed in bed a little too long.\nThe day had started without me.\nA late start today.\nMy pillow wouldn't let go of me."
                        + "\nI only meant to turn over once.\nMy bed wouldn't let go of me.\nA long sleep. I needed it.\nI'm behind already, and I feel great.");
    }

    static String factMealCount(int meals) {
        return Tr.s("screen.dynamicvillages.diary.w.fact.meal_count",
                "That's meal number %1$s today.\n%1$s meals today. Hungry work.\nMeal number %1$s. Who's counting?\n%1$s meals so far today.\n%1$s meals and counting.\nI've eaten %1$s times today.\nNumber %1$s. I'm a good eater.\nThat makes %1$s times today."
                        + "\nMeal number %1$s. I've got room.\n%1$s meals in one day. I'm not sorry.\nMy stomach has seen %1$s meals today."
                        + "\nMeal number %1$s, if I counted right.", meals);
    }

    static String factLateLunch() {
        return Tr.s("screen.dynamicvillages.diary.w.fact.late_lunch",
                "A late lunch.\nFirst food all day!\nFinally, some food.\nAte late today.\nI nearly forgot to eat today.\nIt took me half the day to get to food.\nA long wait for a first bite.\nMy stomach had given up on me."
                        + "\nMy stomach had been talking to itself.\nBetter late than hungry.\nI don't know how I lasted that long.\nThat was overdue.");
    }

    // ---------------------------------------------------------------------
    // Round 20: each villager's habits for life (one option kept per villager)
    // ---------------------------------------------------------------------

    /** A pet phrase it now and then adds. */
    static String pet() {
        return Tr.s("screen.dynamicvillages.diary.w.habit.pet",
                "Onwards.\nLovely stuff.\nSuch is life.\nRight then.\nNot bad, not bad.\nGood, good.\nOh well.\nFancy that.\nThere we are.\nAnd so it goes.\nMustn't grumble.\nSplendid.\nThat's that.\nWell, well.\nCan't complain.\nBless it.\nFair enough.\nOn we go.\nHow about that.\nAll good.\nTime will tell.\nSuch is the day.\nNothing beats it.\nYou live and learn.\nThat'll do.\nCould be worse.\nSmall steps.\nSteady on."
                        + "\nAs one does.\nImagine that.\nSo there.\nYou never know.\nAnd that's how it is.\nWell I never.\nWell, well, well."
                        + "\nOnwards and upwards.\nFine by me.\nWhat a thing.\nI'll say.\nSo far, so good.");
    }

    /** A morning greeting some villagers write before waking. */
    static String hello() {
        return Tr.s("screen.dynamicvillages.diary.w.habit.hello",
                "Morning, diary.\nRight, a new day.\nHello again, diary.\nWell, here we go.\nGood morning, me.\nAnother page, then.\nUp we get.\nAh, morning.\nHello, sunshine.\nGood morning, book.\nThere you are, diary.\nA fresh page. I like those.\nLet's see what today brings.\nMorning again.\nHello, day.\nNew day, new page."
                        + "\nHello, diary. It's me again.\nOh, hello, morning.\nA new page, and nothing spilled on it yet.\nWhere were we? Ah, yes. Today."
                        + "\nMorning, you old book.\nHere I am.\nHello, pen.\nSo. Today.\nPage open, eyes open.\nHello, whoever I am today."
                        + "\nFirst things first: hello.\nLet's begin.");
    }

    /** A bedtime sign-off after the last thought. */
    static String bye() {
        return Tr.s("screen.dynamicvillages.diary.w.habit.bye",
                "Night, diary.\nUntil tomorrow.\nSleep well, me.\nThat's all for today.\nMore tomorrow.\nGoodnight.\nTill the morning.\nRest now.\nEnough writing.\nSee you tomorrow, diary.\nThe end, for today.\nBedtime, diary.\nGoodnight, book.\nThat's my day.\nClosing the book now.\nCandle's nearly out.\nSo much for today.\nTill next time.\nMy eyes are closing.\nEnough for one day."
                        + "\nAnd that was that.\nPen down.\nSleep well, diary.\nNow sleep.\nOff you go, day.\nThe rest is dreams.\nPage full. Well, nearly."
                        + "\nYours, me.\nGoodnight, pen.\nTo be continued.\nThat'll do for today.\nShutting my eyes now.\nSame time tomorrow, diary."
                        + "\nOut like a candle.");
    }
}
