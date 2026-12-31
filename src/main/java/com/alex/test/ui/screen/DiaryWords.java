package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.village.villagers.core.Profession;

import javax.annotation.Nullable;

/**
 * The diary's words for the day, jobs, meals, people and evening choices (docs/features/village-life/
 * 2026-12-04-diary-polish.plan.md round 18). One key a line; every wording on its own line of the text ("a\nb\nc"),
 * so a translation may have more or fewer. Args reused across wordings are {@code %1$s} / {@code %2$s}: Tr formats
 * the whole text once. {@link DiaryVoice} picks the wording.
 */
final class DiaryWords {

    private DiaryWords() {}

    /** One line's wordings: the plain ones, then each lean's own (null = none, the plain ones serve). */
    record W(String plain, @Nullable String hard, @Nullable String easy, @Nullable String chatty, @Nullable String quiet,
             @Nullable String quick, @Nullable String steady, @Nullable String child) {
        @Nullable
        String of(DiaryVoice.Lean lean) {
            return switch (lean) {
                case HARD -> hard;
                case EASY -> easy;
                case CHATTY -> chatty;
                case QUIET -> quiet;
                case QUICK -> quick;
                case STEADY -> steady;
                case CHILD -> child;
                case PLAIN -> null;
            };
        }
    }

    // ---------------------------------------------------------------------
    // Waking and bed
    // ---------------------------------------------------------------------

    static W wake() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.wake",
                "Woke up.\nMorning already.\nOut of bed and ready.\nA new day.\nRubbed my eyes and got up.\nWoke up and yawned.\nUp and about.\nAnother morning.\nOpened my eyes. Time to get going.\nStretched and got up.\nEyes open. Here we go.\nThe night went by fast.\nGot up and splashed my face.\nGood morning, world.\nAwake. The day's waiting."
                        + "\nUp. Where did I leave my shoes?\nAwake, more or less.\nOne eye open, then the other.\nGot up. My hair had plans of its own."
                        + "\nWoke up. Lay there a moment and then got up.\nA yawn, a stretch, and up.\nUp. I feel like I slept in one piece."
                        + "\nMorning. My feet found the floor.\nWoke up before I was ready. Got up anyway.\nGood morning to me.\nUp, and curious what comes."
                        + "\nUp. I must have slept with my mouth open.\nAwake. My left foot wasn't yet.\nUp and washed. Well, up.\nMorning came, and so did I."
                        + "\nSat up, remembered who I am, got up."),
                Tr.s("screen.dynamicvillages.diary.w.wake.hard",
                        "Up early. Lots to do.\nAwake and ready to work.\nUp and at it.\nNo lying in today.\nUp first thing. Work's waiting.\nOut of bed. Plenty to get done.\nAwake. Let's get to it.\nUp, dressed, thinking about work already."
                        + "\nUp. The list in my head is long.\nAwake. My hands want something to do.\nUp. I went through my plans before I found my socks."
                        + "\nOut of bed. A day is only as long as you make it.\nMorning. Sleeves up.\nUp. Resting time is over."),
                Tr.s("screen.dynamicvillages.diary.w.wake.easy",
                        "Woke up slowly. No rush.\nFive more minutes... then up.\nA slow, sleepy start.\nStretched, yawned, got up eventually.\nUp, but the bed was so warm.\nWoke up. Didn't want to.\nRolled out of bed. Eventually.\nA lazy yawn, then up."
                        + "\nAwake. My pillow didn't want me to go.\nUp. I'd call that brave.\nWoke up, turned over, thought about it, got up."
                        + "\nOne leg out of bed, then a rest, then the other.\nUp. Let's not do anything too fast.\nAwake. The bed won for a while."),
                Tr.s("screen.dynamicvillages.diary.w.wake.chatty",
                        "Up and ready to see everyone!\nGood morning, village!\nAwake! Who else is up?\nWoke up humming.\nUp! Lots of people to see today.\nMorning! I wonder what's new.\nUp! I hope someone's about for a chat.\nUp! I bet there's gossip already."
                        + "\nUp! I've been saving things to say all night.\nMorning! I said good morning to my shoes, too.\nAwake, and I've got a story already. It was a dream."
                        + "\nUp! Let's see who wants to hear about my dream.\nGood morning, everybody! Even if nobody heard it.\nUp! A new day, new faces, new talk."),
                Tr.s("screen.dynamicvillages.diary.w.wake.quiet",
                        "Woke up to a quiet morning. Nice.\nUp, without a word.\nA quiet morning, I hope.\nMornings are best when nobody talks.\nAwake. I'll keep that to myself for a minute.\nA soft, quiet start.\nUp. No talking before I'm properly awake.\nWoke softly. Nobody to disturb me."
                        + "\nAwake. I listened for a while before I got up.\nUp. The best part of the day is before the first word.\nMorning. I nodded at it."
                        + "\nGot up quietly. I do most things quietly.\nAwake. A few minutes that are only mine.\nUp. Not a sound from me."),
                Tr.s("screen.dynamicvillages.diary.w.wake.quick",
                        "Out of bed in a flash.\nUp. Dressed. Out.\nAwake and moving.\nNo time to lie around.\nUp and off.\nEyes open. Feet moving.\nAwake. Moving. Go.\nUp before I knew it."
                        + "\nUp! What did I miss?\nAwake and dressed in one go.\nOne jump and I was up.\nUp. Shoes on the wrong feet. Fixed that on the way."
                        + "\nAwake. Yawned while walking to save time.\nMorning. Go, go, go."),
                Tr.s("screen.dynamicvillages.diary.w.wake.steady",
                        "Woke up, stretched, took my time.\nUp with the sun, same as always.\nA calm start to the day.\nMorning. One thing at a time.\nUp at the usual hour.\nWoke slowly and made my bed.\nRose with the light, as usual.\nWoke at my usual time."
                        + "\nMorning. First the left shoe, then the right.\nUp. I like to begin a day properly.\nWoke up, sat a moment, then began."
                        + "\nA deep breath, and up.\nUp. No need to run at the day.\nAwake. I folded my blanket and got going."),
                Tr.s("screen.dynamicvillages.diary.w.wake.child",
                        "Woke up! Is it school today?\nMorning! I'm hungry.\nUp! I want to play.\nI'm up! I did it all by myself!\nI'm awake! Is it breakfast time?\nGood morning! I had a funny dream.\nUp! Today's going to be fun."
                        + "\nI'm up! I jumped out of bed!\nMorning! I dreamed I was as tall as a house.\nUp! I put on my shoes all by myself. They're on the wrong feet."
                        + "\nI'm awake! Is anybody else awake?\nI woke up and my hair was funny.\nUp! I'm going to be good today. Maybe.\nGood morning! I'm a bit bigger than yesterday, I think."
                        + "\nI'm awake! I was asleep and now I'm not!"));
    }

    /** Woken well after the usual hour, or by day after a night's work: nothing about the morning. */
    static String wakeLater() {
        return Tr.s("screen.dynamicvillages.diary.w.wake_later",
                "Awake. Time to get going.\nUp again.\nRested, and up.\nOpened my eyes and got up.\nWoke up.\nOut of bed and ready.\nStretched and got up.\nUp and about.\nSlept well. Up now.\nThat was a good sleep.\nSlept like a log.\nOne big yawn, and up.\nGot up and splashed my face.\nGot up and made my bed.\nEyes open, feet on the floor.\nUp, and ready for what comes."
                        + "\nUp. My turn now.\nAwake. Now for something to eat, I hope.\nOpened my eyes and needed a moment to know where I was."
                        + "\nUp, one sleeve in, one sleeve out.\nThat did me good. Up now.\nAwake, and in a better mood than when I lay down."
                        + "\nSat up, yawned, stood up.\nUp. My pillow left a mark on my cheek.\nRested. Ready. Nearly.\nUp. I slept like a stone, only warmer.");
    }

    /** The same without a bed. */
    static String wakeLaterOutside() {
        return Tr.s("screen.dynamicvillages.diary.w.wake_later_out",
                "Woke up outside. No bed.\nSlept on the ground.\nWoke up stiff and cold.\nWoke up on the hard ground.\nUp from the cold ground.\nWoke up with grass in my hair.\nWoke up outdoors. My back hurts.\nSlept outside. The sky was all the roof I had.\nWoke up with a stone in my back."
                        + "\nUp from the ground. My back isn't talking to me.\nWoke up outside, with the ground printed on my cheek.\nSlept on the ground. It works. It isn't nice."
                        + "\nWoke up outdoors. I brushed myself off.\nUp. The ground is no pillow.\nSlept outside. My neck has opinions about that."
                        + "\nWoke up on the ground. A bed would be something.");
    }

    static W wakeOutside() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.wake_out",
                "Woke up stiff and cold.\nA night under the sky.\nWoke up with dirt on my sleeves.\nThe ground was hard last night.\nCold morning, no bed.\nWoke up outdoors. My back hurts.\nSlept outside. The sky was all the roof I had.\nUp from the cold ground.\nA night with no bed under me.\nWoke up with a stone in my back.\nSlept rough.\nMy blanket was the night air."
                        + "\nWoke up on the ground. My arm was the pillow.\nUp. My back needed longer than I did.\nSlept outside. Brushed off the night and got up."
                        + "\nA night on the ground. I know every stone by name now.\nWoke up outside. I dreamed of a bed.\nUp from the ground, one bone at a time."
                        + "\nSlept outside. I counted sheep until I ran out of numbers.\nWoke up with one stiff side and one very stiff side."
                        + "\nSlept on the ground. The ground didn't seem to mind.\nMorning, and I'm outside. That's not how I'd choose it."),
                Tr.s("screen.dynamicvillages.diary.w.wake_out.hard",
                        "Stiff from the ground, but up early anyway.\nSlept outside. Still, work won't wait.\nCold night. Shook it off and got up.\nSlept on the ground. Up and working anyway.\nNo bed, but the day starts all the same.\nRough night. Brushed off the dirt and got going.\nSore all over. Work will loosen me up."
                        + "\nSlept on the ground. My back can complain while I work.\nUp from the ground. A bed would make me twice as good at my job."
                        + "\nHard ground, stiff legs. Moving helps."),
                Tr.s("screen.dynamicvillages.diary.w.wake_out.easy",
                        "Woke up under the sky. Could be worse.\nSlept outside. The stars were pretty, at least.\nThe ground's not a bed, but I slept anyway.\nSlept outside. I'll nap later to make up for it.\nWoke up on the ground. Took a while to get up.\nNot much of a bed, the ground. I still slept in it.\nSlept outside. At least nobody woke me."
                        + "\nSlept outside. I've had softer. Everything is softer.\nWoke up on the ground. Getting up from down there takes time."
                        + "\nA night outside. I'd like to have a word with that stone."),
                Tr.s("screen.dynamicvillages.diary.w.wake_out.chatty",
                        "Slept outside. I want a bed, and I'll say so!\nWoke up on the ground. The ground!\nNo bed. I'll be telling everyone.\nSlept outside. Ask me how that was!\nWoke up outside. I've got plenty to say about it.\nThe ground! Who do I talk to about a bed?\nA night outside. Everyone will hear about it!"
                        + "\nSlept outside! I talked to the ground. It doesn't say much.\nA night on the ground! Wait till I tell somebody!"
                        + "\nWoke up outside! Does anybody know a bed for me?"),
                Tr.s("screen.dynamicvillages.diary.w.wake_out.quiet",
                        "Slept outside. I didn't complain.\nCold night outside. I kept it to myself.\nWoke up outside. Said nothing.\nWoke up outside. I got up and carried on.\nThe ground. I'd rather not talk about it.\nSlept outside. Nobody noticed, I think.\nWoke up cold. Kept it to myself."
                        + "\nA night outside. It's quiet out there, at least.\nSlept on the ground. I'd like a door to close.\nWoke up outside. I looked at the sky for a while and got up."),
                Tr.s("screen.dynamicvillages.diary.w.wake_out.quick",
                        "Off the ground and moving. It was cold.\nUp fast. The ground is no place to stay.\nSlept outside. Jumped up and shook the cold off.\nNo bed to make, so I was up at once."
                        + "\nSlept outside. Up, shaken off, gone.\nWoke up on the ground. No reason to stay lying there.\nCold ground, quick feet. Up."),
                Tr.s("screen.dynamicvillages.diary.w.wake_out.steady",
                        "Woke up outside. Stretched until my back agreed.\nThe ground. I got up slowly.\nSlept outside, folded my coat, started the day.\nWoke under the sky. One day there'll be a bed."
                        + "\nA night on the ground. I stretched one leg, then the other.\nSlept outside. I'm not made for that, but I'm patient."
                        + "\nWoke up outside. I got up slowly and in the right order."),
                Tr.s("screen.dynamicvillages.diary.w.wake_out.child",
                        "Slept outside. It was cold.\nI slept on the ground. I want a bed.\nI was cold all night.\nI woke up outside. My toes were cold.\nSlept outside like an adventurer. I still want a bed.\nMy nose was cold when I woke up!\nThe ground is bumpy."
                        + "\nI slept outside and now there is dirt in my ears!\nI slept on the ground. My back has a dent now.\nI pretended the ground was a bed. It didn't work."));
    }

    /** It got up from its bed in the night and never lay down again. */
    static W wakeBroken() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.wake_broken",
                "A short night. I was up long before morning.\nGot up in the night and never got back to sleep.\nHalf a night's sleep. The rest I spent on my feet.\nSlept a little, then not at all.\nOut of bed in the night, and up ever since.\nMorning, and I never made it back to bed.\nA broken night. I'll feel it all day.\nMy bed was warm. I wasn't in it for long."
                        + "\nI saw more of this night than I wanted to.\nMy sleep has a hole in it."
                        + "\nI'm up, but only the front half of me.\nA short night. My eyes feel full of sand.\nSlept a bit, stood about a lot. Morning now."),
                Tr.s("screen.dynamicvillages.diary.w.wake_broken.hard",
                        "Barely slept. Work won't wait for that.\nHalf a night's sleep. It'll have to do."),
                Tr.s("screen.dynamicvillages.diary.w.wake_broken.easy",
                        "Half my sleep is missing. I want it back.\nUp in the night, and no more sleep after. Cruel."),
                Tr.s("screen.dynamicvillages.diary.w.wake_broken.chatty",
                        "What a night! I'll tell everyone how little I slept.\nHardly slept. Somebody's going to hear about it."),
                Tr.s("screen.dynamicvillages.diary.w.wake_broken.quiet",
                        "A short night. I didn't tell anyone.\nUp in the dark, and no more sleep. I'll manage."),
                Tr.s("screen.dynamicvillages.diary.w.wake_broken.quick",
                        "Into bed, out of bed, morning.\nSlept fast. Had to."),
                Tr.s("screen.dynamicvillages.diary.w.wake_broken.steady",
                        "A night in pieces. I'll take today slowly.\nNot my usual night. I was up for part of it."),
                Tr.s("screen.dynamicvillages.diary.w.wake_broken.child",
                        "I was up in the night! I'm so tired.\nI got out of bed in the night, and then it was morning."));
    }

    /** Hardly any sleep, for who sleeps by day. */
    static String wakeShort() {
        return Tr.s("screen.dynamicvillages.diary.w.wake_short",
                "Up again, and barely rested.\nHardly slept.\nNot much sleep in that.\nUp already? That wasn't enough sleep.\nToo little sleep. It'll have to do."
                        + "\nUp again. My eyes didn't agree.\nThat was a nap at best.\nAwake. My head is still lying down.\nShort sleep. Long yawn."
                        + "\nUp. I'd have liked a bit more of that.");
    }

    /** Morning came before it lay down at all. */
    static W wakeNone() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.wake_none",
                "Morning came before I got to lie down.\nThe night was over before I could close my eyes.\nNo sleep. The sun was quicker than me.\nI was still on my feet when the sun came up.\nNever got to sleep last night.\nWhere did the night go? I never lay down.\nMorning already, and I haven't slept.\nThe night was gone before I got to sleep."
                        + "\nMorning. I've been awake for all of it.\nI can't even complain about my dreams. I had none.\nNo sleep. Yesterday just kept going."
                        + "\nThe night went by without me lying in it.\nI'm starting today with what was left of yesterday.\nNo sleep. I'll yawn my way through this one."),
                Tr.s("screen.dynamicvillages.diary.w.wake_none.hard",
                        "No sleep, but the day starts anyway.\nMorning before I lay down. Straight on, then."),
                Tr.s("screen.dynamicvillages.diary.w.wake_none.easy",
                        "The night ended without me. I wasn't done with it!\nNo sleep at all. That's the worst kind of morning."),
                Tr.s("screen.dynamicvillages.diary.w.wake_none.chatty",
                        "Morning already! I haven't slept, and I'll say so.\nThe night just vanished! Did anyone else notice?"),
                Tr.s("screen.dynamicvillages.diary.w.wake_none.quiet",
                        "No sleep. I kept that to myself.\nThe night was gone before I lay down. I said nothing."),
                Tr.s("screen.dynamicvillages.diary.w.wake_none.quick",
                        "The night was faster than me. That's new.\nToo slow for bed, for once."),
                Tr.s("screen.dynamicvillages.diary.w.wake_none.steady",
                        "I like a full night. This wasn't one.\nNo sleep. I'll go slowly today."),
                Tr.s("screen.dynamicvillages.diary.w.wake_none.child",
                        "It's morning and I didn't even sleep!\nI stayed up all night! By accident."));
    }

    static W sleep() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.sleep",
                "Went to bed.\nOff to bed.\nTime for sleep.\nLights out.\nTucked in for the night.\nCalled it a night.\nInto bed.\nTime to rest.\nHead on the pillow.\nBedtime.\nBlew out the candle.\nUnder the covers.\nThat's the day done.\nOff to sleep."
                        + "\nBed. My shoes are where they fell.\nLay down and let the day go.\nOff to bed. The rest of today can wait.\nInto bed, and glad of it."
                        + "\nPut today away and lay down.\nBed. My pillow and I have an agreement.\nShoes off, blanket up.\nTo bed, one yawn ahead of myself."
                        + "\nBed. Now for the good part.\nI've closed the book on today. Nearly.\nLay down. My head was heavy enough.\nTo bed. My feet had been asking."
                        + "\nBed. I'll think about the rest tomorrow.\nOff to sleep, before I start another thought."),
                Tr.s("screen.dynamicvillages.diary.w.sleep.hard",
                        "Bed at last. Earned it.\nOff to bed. Early start tomorrow.\nWorn out. Straight to bed.\nTo bed. More work tomorrow.\nBed. I'll be up early.\nSleep now, work again soon.\nBed. Tomorrow I'll do even more.\nBed. Tools can wait till morning.\nInto bed. Rest is part of the job."
                        + "\nBed. My arms can have the night off.\nLay down. My head went on working for a while.\nTo bed. I'd do one more thing, but it's bedtime."
                        + "\nBed. I only stop because I have to.\nInto bed. Tomorrow's list is ready.\nLay down tired. That's how it should be."),
                Tr.s("screen.dynamicvillages.diary.w.sleep.easy",
                        "Off to bed. What a day.\nSnuggled up in bed. Bliss.\nBedtime. My favourite time.\nCrawled into bed, happy.\nBed! The best part of the day.\nUnder a warm blanket. Lovely.\nSank into bed with a happy sigh.\nBed. I've been looking forward to it all day.\nWent to bed early in my head, now for real."
                        + "\nBed. I've been practising for this all day.\nLay down. Nobody does it better.\nTo bed. I'd marry this pillow."
                        + "\nBed. At last something I'm really good at.\nInto bed, and I'm staying there.\nLay down and sighed. The happy kind."),
                Tr.s("screen.dynamicvillages.diary.w.sleep.chatty",
                        "Goodnight, everyone, wherever you are!\nGoodnight, village!\nOff to bed. So much to tell tomorrow.\nBed. I'll catch up with everyone tomorrow.\nGoodnight to all my friends!\nBed. My mouth needs a rest, too.\nOff to bed. Goodnight, whoever's still up!\nBed. Nobody left to talk to but the pillow."
                        + "\nBed. I'll tell my pillow the rest.\nGoodnight! I had one more story, but it can wait.\nOff to bed. Even my tongue is tired."
                        + "\nBed. Did I tell you the one about... no, tomorrow.\nGoodnight, goodnight, goodnight. One for everybody.\nTo bed. I may talk in my sleep. I bet it's interesting."),
                Tr.s("screen.dynamicvillages.diary.w.sleep.quiet",
                        "Went to bed. Peace and quiet.\nTo bed, away from the noise.\nQuietly off to bed.\nBed. The quiet hours, finally.\nSlipped off to bed.\nInto bed, in the hush of night.\nClosed the door on the day. Bed.\nBed. No more voices till morning."
                        + "\nBed. Nobody needs me now.\nLay down and listened to nothing.\nTo bed. The dark is good company.\nBed. That's enough of everybody."
                        + "\nUnder the blanket, where it's only me.\nGoodnight. That's all I have to say."),
                Tr.s("screen.dynamicvillages.diary.w.sleep.quick",
                        "Bed. Out like a light.\nStraight to sleep.\nAsleep before my head hit the pillow.\nBed. Gone.\nLights out. Done.\nBed. Asleep in seconds.\nInto bed at a run.\nBed. No time to dream."
                        + "\nBed. See you in a blink.\nLay down. Sleep, hurry up.\nTo bed. The faster I sleep, the sooner it's morning.\nInto bed, eyes shut, go."
                        + "\nBed. I kicked my shoes off on the way.\nLay down. One, two, gone."),
                Tr.s("screen.dynamicvillages.diary.w.sleep.steady",
                        "Went to bed at the usual time.\nOff to bed. Tomorrow's another day.\nTo bed, nice and calm.\nFolded my clothes and went to bed.\nA slow walk to bed.\nBed at the proper hour.\nBed. Everything's where it should be.\nChecked the door, then went to bed."
                        + "\nPut my shoes side by side and went to bed.\nBed. The day is in order.\nLay down, breathed out, closed my eyes."
                        + "\nTo bed. First the left side, then the right.\nBed. I thought the day over once and let it be.\nInto bed, without any hurry."),
                Tr.s("screen.dynamicvillages.diary.w.sleep.child",
                        "Bedtime.\nBedtime already?\nWent to bed. I'm not tired! ...Maybe a little.\nTime for bed. One more story?\nBed. Night night!\nI'm in bed. I'm still a bit awake.\nBedtime! I counted sheep. I got to twelve.\nWent to bed. I hope I dream about dragons.\nUnder the blanket. It's a cave now."
                        + "\nI'm in bed. I'm only closing my eyes to test them.\nBed! My blanket is a boat tonight.\nI have to sleep now. My shoes are sleeping already."
                        + "\nBedtime. I wasn't yawning, I was just opening my mouth.\nI'm in bed. If I lie very still, I'm a log.\nBed. I'm going to stay awake all n..."
                        + "\nGoodnight, bed. Goodnight, feet. Goodnight, me.\nI checked under my bed. Only dust."));
    }

    static String sleepGlum() {
        return Tr.s("screen.dynamicvillages.diary.w.sleep.glum",
                "Went to bed. Glad this day is over.\nTo bed. Tomorrow had better be better.\nCrawled into bed, worn down.\nBed. What a day.\nStraight to bed. Enough of today.\nTo bed. Let's forget today.\nBed. Hoping for a better one tomorrow.\nPulled the blanket over my head.\nWent to bed to be done with it.\nBed. I've had enough.\nTo bed, sighing."
                        + "\nBed. I don't want to write about it.\nLay down and looked at the wall.\nTo bed. I'd like to skip to tomorrow."
                        + "\nBed. The pillow doesn't ask questions.\nLay down with a heavy head.\nTo bed. Sleep would be nice, if it comes."
                        + "\nBed. This day can go.\nOff to bed. I've nothing left for today.");
    }

    static String sleepBright() {
        return Tr.s("screen.dynamicvillages.diary.w.sleep.bright",
                "Went to bed smiling.\nOff to bed after a good day.\nTo bed, happy.\nBed, with a smile on my face.\nA good day. Off to bed.\nTo bed, feeling warm inside.\nBed. I could do today again.\nOff to bed, still humming.\nTo bed with a light heart.\nInto bed. What a nice day that was.\nBed. I fell asleep smiling."
                        + "\nBed. I went through the good bits once more.\nLay down and grinned at the ceiling.\nTo bed. I'd nearly forgotten that days can be like this."
                        + "\nBed. If I dream, let it be about today.\nOff to bed, and I'm not even cross that it's over.\nLay down happy. That's worth writing down."
                        + "\nBed. My face hurts a bit from smiling.");
    }

    /** It got up in the night and tries again; whether it gets there, the waking line knows. */
    static String sleepAgain() {
        return Tr.s("screen.dynamicvillages.diary.w.sleep_again",
                "Off to bed again.\nTried for some more sleep.\nBack towards my bed.\nTime to try sleeping again.\nAnother try at sleeping."
                        + "\nBack to bed. We weren't finished, the bed and I.\nLay down once more. Let's try that again.\nMore sleep. I had some left over."
                        + "\nBack to lying down. It went well last time.\nAnother go at sleep. This time for real.");
    }

    /** Someone who works at night goes to sleep by day. */
    static String sleepByDay() {
        return Tr.s("screen.dynamicvillages.diary.w.sleep_day",
                "Off to bed.\nTime for some sleep.\nTime to rest.\nTo bed. The day can do without me.\nBedtime, for me.\nOff to sleep while everyone else gets busy.\nMy turn to sleep.\nBed in the daylight. I'm used to it.\nPulled the blanket over my eyes. Too bright.\nInto bed, sun or no sun.\nShut the sun out and lay down.\nBed. Wake me when it's my turn."
                        + "\nBed. I sleep when the others don't.\nLay down. It's my night now, whatever the sky says.\nTo bed. Please be quiet out there."
                        + "\nBed. I put a sock over my eyes. It works.\nMy working day is over. The others are welcome to theirs.\nOff to bed. It's the right time for me."
                        + "\nLay down with the light on. The big one, up there.\nSleep. It tastes the same by day.");
    }

    /** Going to sleep on a day without a bed: true whether it found one after all or not. */
    static String sleepNoBed() {
        return Tr.s("screen.dynamicvillages.diary.w.sleep_no_bed",
                "Time for sleep.\nThat's the day done.\nOff to sleep.\nCalled it a night.\nLooked for a place to lie down.\nTime to rest.\nTired. Time to close my eyes.\n"
                        + "Enough for today. Sleep now.\nMy legs have had enough. Time to lie down.\nWent to look for a quiet spot for the night.\nThe day's over, and so am I.\n"
                        + "Yawned three times, so off to sleep.\nLet's see where I sleep tonight.\nTime to lie down somewhere.\nMy eyes were heavy. Time to sleep.\n"
                        + "No more for today.\nOne last look at the sky, then sleep.\nOff to find somewhere to sleep.\nToo tired to stand, so I'll lie down.\nThe stars are out. My turn to stop.\n"
                        + "Put today behind me and lay down.\nTime to sleep, wherever that is."
                        + "\nLay down where I was. It'll have to do.\nSleep, bed or no bed.\nGoing to sleep. My arm will be the pillow.\nTonight's bed is whatever's under me."
                        + "\nTime to lie down. My coat will have to do as a blanket.\nClosed my eyes and pretended I had a roof.\nI'm tired enough to sleep on anything. Good thing, too."
                        + "\nSleep. I won't be picky about where.");
    }

    // ---------------------------------------------------------------------
    // Heading home, eating, free time, chats, evenings
    // ---------------------------------------------------------------------

    static W home() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.home",
                "Headed home.\nWent home.\nWalked home.\nBack home.\nHome again.\nMade my way home.\nOff home.\nHome for the evening.\nThere's my door. Good.\nHome, sweet home.\nBack to my own four walls.\nHome to rest.\nHeaded back home.\nHome, at last."
                        + "\nHome. My feet found the way without me.\nOff home. The day can stay outside.\nHome. I'd know that door anywhere."
                        + "\nWent home. That's enough of out there.\nHome. Everything's where I left it.\nTurned my toes towards home.\nHome. First thing: nothing at all."
                        + "\nHome again, all of me.\nOn my way home. I hummed a little.\nHome. The nicest word of the day.\nOff home. My chair is waiting."),
                Tr.s("screen.dynamicvillages.diary.w.home.hard",
                        "Done for the day. Earned my rest.\nHome. I still have work on my mind.\nHeaded home, tired but happy.\nHome. More tomorrow.\nThat's enough. Home I go.\nHome. Feet up, but only for a bit."
                        + "\nHome. I carried the day in with me.\nOff home. There's always something left for tomorrow.\nHome. My legs say that's enough for one day."
                        + "\nWent home. I counted what I got done on the way."),
                Tr.s("screen.dynamicvillages.diary.w.home.easy",
                        "Wandered home.\nStrolled home, nice and slow.\nHome. Finally.\nAmbled home in no hurry.\nHome at last. Feet up.\nHome, nice and easy."
                        + "\nHome. I took the slow way. They're all slow, with me.\nOff home. My best walk of the day.\nHome. Shoes off, that's the main thing."
                        + "\nWent home at the speed of a tired sheep."),
                Tr.s("screen.dynamicvillages.diary.w.home.chatty",
                        "Home! I'll save the rest of my stories for tomorrow.\nHome. I'd have stayed out for one more chat.\nHome! Who do I tell about my day now?\nHome. It's a bit quiet in here for me."
                        + "\nHome. I said good evening to the door.\nOff home. I told myself a story on the way.\nHome! Now I have to talk to myself again."
                        + "\nWent home. I took all the news with me."),
                Tr.s("screen.dynamicvillages.diary.w.home.quiet",
                        "Slipped off home.\nHome, to my own quiet.\nHome. The door shuts, and that's that.\nHome, where it's quiet."
                        + "\nHome. The best part is closing the door.\nOff home, looking at my feet.\nHome. Nobody asks me anything here.\nWent home without a word. That's how I like to walk."),
                Tr.s("screen.dynamicvillages.diary.w.home.quick",
                        "Home. Fast.\nHurried home.\nStraight home.\nHome in no time.\nHome, quick as anything."
                        + "\nHome! I beat yesterday, I think.\nOff home at a trot.\nHome. The way gets shorter every day.\nWent home. My shadow is still on the way."),
                Tr.s("screen.dynamicvillages.diary.w.home.steady",
                        "Walked home at my own pace.\nHome, same road as always.\nA calm walk home.\nHome, step by step."
                        + "\nOff home. I know every step.\nHome. I wiped my feet, as one should.\nWent home, one foot and then the other.\nHome. A day needs a proper end."),
                Tr.s("screen.dynamicvillages.diary.w.home.child",
                        "Home! I know the way all by myself.\nSkipped home!\nRaced home.\nHome! What's for dinner?\nHome! Is there pie?"
                        + "\nHome! In my head I hopped all the way.\nI'm home! I walked like a giant. In my head.\nHome! I counted my steps. I got to a lot."
                        + "\nHome. One day I'll walk home backwards. That's harder.\nHome! Shoes off! Socks off!"));
    }

    static String homeGlum() {
        return Tr.s("screen.dynamicvillages.diary.w.home.glum",
                "Dragged myself home.\nHome. What a day.\nWent home, worn down.\nTrudged home.\nHome, glad to be off my feet.\nHome. Shut the door behind me.\nWalked home with my head down.\nHome. I didn't feel like company.\nHome, and not a moment too soon."
                        + "\nHome. I don't want to see anybody.\nOff home. The way felt long.\nHome. I shut the door on the day.\nWent home. There wasn't much else to do with this day."
                        + "\nHome. At least the walls are friendly.\nOff home, hands in my pockets.");
    }

    static W eat() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.eat",
                "Had something to eat.\nStopped for a bite.\nHad a meal.\nGrabbed some food.\nTime to eat.\nA bite to eat.\nFound something to eat.\nStopped to eat.\nFood break.\nFilled my belly.\nTook a moment to eat.\nAte something good."
                        + "\nA meal, and the world looks rounder.\nAte. My stomach says thank you.\nSomething to eat. That helps.\nAte till I was full."
                        + "\nHad a bite, then another.\nAte, and brushed the crumbs away."),
                Tr.s("screen.dynamicvillages.diary.w.eat.hard",
                        "A quick bite, then back to it.\nAte, and thought about work.\nWolfed down a meal.\nAte fast. Work's waiting.\nA bite, and on again."),
                Tr.s("screen.dynamicvillages.diary.w.eat.easy",
                        "A meal, and no hurry about it.\nTook my time over a meal.\nA slow, lazy meal.\nA long, happy meal.\nAte, and wished for a nap."),
                Tr.s("screen.dynamicvillages.diary.w.eat.chatty",
                        "Ate! I can't talk while I chew. Nearly.\nA meal! Better with a story, if somebody has one.\nAte something. I'll tell you all about it.\nFood! Now there's something to talk about."),
                Tr.s("screen.dynamicvillages.diary.w.eat.quiet",
                        "Ate, and said nothing.\nA meal, without fuss.\nAte something. Enough said.\nA simple meal. That's all I need."),
                Tr.s("screen.dynamicvillages.diary.w.eat.quick",
                        "Ate fast.\nA quick meal.\nFood. Gone.\nGrabbed a bite. Moved on."),
                Tr.s("screen.dynamicvillages.diary.w.eat.steady",
                        "A proper meal.\nA slow, calm meal.\nAte slowly, as I like it.\nA meal, chewed properly."),
                Tr.s("screen.dynamicvillages.diary.w.eat.child",
                        "Snack time!\nYum time!\nFood time!\nI ate everything!\nYum, food!\nAte all of it! Even the crusts."));
    }

    static W ate(String food) {
        return new W(Tr.s("screen.dynamicvillages.diary.w.ate",
                "Had some %1$s.\nAte some %1$s.\nHad %1$s today.\nSome %1$s to keep me going.\nStopped for some %1$s.\nFound some %1$s, and that was that.\nHad a bite: %1$s.\nHelped myself to some %1$s.\nHad %1$s for my meal.\nSome %1$s hit the spot.\nGrabbed some %1$s.\nA meal of %1$s.\nSaved some %1$s for later. Later came early.\nHad my %1$s.\n%1$s on my plate, then an empty plate.\nTreated myself to %1$s.\nI went for %1$s.\nAte my way through some %1$s.\n%1$s. That was the plan, and I stuck to it.\nA plate of %1$s, please and thank you."
                        + "\nA while with some %1$s.\n%1$s, and a moment for myself.\nHad some %1$s. My stomach stopped asking.\nSome %1$s, straight into the hungry part of me."
                        + "\nHad %1$s. One less thing to think about.\nAte some %1$s and wiped my chin.\nSome %1$s for me.\nHad some %1$s and licked my lips."
                        + "\nMy stomach asked, and the answer was %1$s.\nSome %1$s. I had room for that.\nHad some %1$s. Now I can think again."
                        + "\nReached for some %1$s.\n%1$s, and not a bite left over.\nHad some %1$s between one thing and the next.", food),
                Tr.s("screen.dynamicvillages.diary.w.ate.hard",
                        "%1$s, and no time wasted.\nSome %1$s, then back to it.\n%1$s. Fuel for work.\nWolfed down some %1$s.\nQuick %1$s, no fuss.\nSome %1$s to keep the arms going."
                        + "\n%1$s. I ate and thought about the next job.\nSome %1$s. I'll be working that off.\nHad some %1$s. Empty hands don't suit me, so I hurried."
                        + "\n%1$s, eaten like somebody with plans.", food),
                Tr.s("screen.dynamicvillages.diary.w.ate.easy",
                        "Took my time over some %1$s.\nEnjoyed some %1$s. No rush.\nSome %1$s. Lovely.\nSavoured some %1$s.\nA long, slow plate of %1$s.\nSome %1$s, and a happy sigh."
                        + "\nSome %1$s. My stomach is in no hurry, and nor am I.\nHad some %1$s. The stopping for it was half the fun.\n%1$s. I looked at every bite before I ate it."
                        + "\nSome %1$s. I wasn't going to hurry that.", food),
                Tr.s("screen.dynamicvillages.diary.w.ate.chatty",
                        "Had some %1$s. Good food, good mood!\nHad some %1$s! Ask me how it was!\nSome %1$s! Yum!\nSome %1$s! I could talk about it for hours.\nSome %1$s! I nearly forgot to talk."
                        + "\nSome %1$s! I told it all about my day.\nHad some %1$s! I hummed while I chewed.\n%1$s! If you want to know what it's like, just ask me."
                        + "\nHad some %1$s. I had a lot to say with my mouth full.", food),
                Tr.s("screen.dynamicvillages.diary.w.ate.quiet",
                        "Some %1$s, and not a word.\nSome %1$s, in peace.\nA quiet meal of %1$s.\nSome %1$s. No fuss.\nSome %1$s, all mine."
                        + "\nHad some %1$s. Chewing is a kind of peace.\n%1$s. I ate and looked at nothing.\nSome %1$s. Nobody had to know."
                        + "\nHad some %1$s and kept my thoughts to myself.", food),
                Tr.s("screen.dynamicvillages.diary.w.ate.quick",
                        "Some %1$s. Gone in seconds.\n%1$s. Done.\n%1$s. Quick.\nWolfed some %1$s.\nSome %1$s, quick as a wink."
                        + "\n%1$s. I was done before I'd really begun.\nSome %1$s. It didn't last long.\nHad some %1$s at full speed."
                        + "\n%1$s, and my head was at the next thing already.", food),
                Tr.s("screen.dynamicvillages.diary.w.ate.steady",
                        "Some %1$s, slowly.\nHad some %1$s, chewing every bite.\nAte some %1$s, bite by bite.\nA calm plate of %1$s.\nSome %1$s, nice and slow."
                        + "\n%1$s. First one bite, then the next.\nSome %1$s, without looking up once.\nHad some %1$s, from the first bite to the last."
                        + "\nSome %1$s. I don't talk to myself while I chew.", food),
                Tr.s("screen.dynamicvillages.diary.w.ate.child",
                        "Ate my %1$s. Yum!\nHad %1$s. Yummy!\nHad %1$s for a snack!\nI ate all my %1$s!\n%1$s! My tummy's happy."
                        + "\nI had %1$s! I ate the biggest bit first.\n%1$s! I got some on my nose.\nI ate %1$s and didn't drop any. Nearly."
                        + "\nI had some %1$s and then I was full up to here.", food));
    }

    static String mealMany(String food, int count) {
        return Tr.s("screen.dynamicvillages.diary.w.meal.many",
                "Had some %1$s. %2$s helpings in all!\n%2$s helpings of %1$s. I was hungry!\n%1$s, then more, then more. %2$s in all.\nAte %2$s lots of %1$s. Stuffed.\n%2$s helpings of %1$s. No regrets.\n%2$s helpings of %1$s. I lost count, then I counted.\n%1$s. Again and again. %2$s times.\nI kept going back for %1$s. %2$s helpings."
                        + "\n%2$s helpings of %1$s. Nobody stopped me.\nI only wanted a bite of %1$s. It turned into %2$s helpings.\n%2$s helpings of %1$s. I have some explaining to do to my belt."
                        + "\n%1$s, and more %1$s, until I'd had %2$s helpings.\n%2$s helpings of %1$s. My stomach is very quiet now.\nAte %1$s as if somebody was counting. Somebody was: %2$s helpings."
                        + "\n%2$s helpings of %1$s. It was that kind of hunger.\nStarted on the %1$s and stopped at %2$s helpings.", food, count);
    }

    static W mealTwice(String food) {
        return new W(Tr.s("screen.dynamicvillages.diary.w.meal.twice",
                "Had some %1$s, then a second helping.\nSome %1$s. Then a bit more.\nTwo helpings of %1$s.\nHad %1$s, and went back for more.\nSome %1$s, then seconds.\n%1$s, twice. It was good.\n%1$s, and then some more %1$s.\nI had %1$s. Then I had the same again."
                        + "\n%1$s, and then %1$s once more.\nHad some %1$s. My hand went back for more on its own.\nTwo rounds of %1$s.\nOne lot of %1$s wasn't enough."
                        + "\nSome %1$s. Then I looked at what was left and had that too.\nHad some %1$s and stayed hungry, so I had more.\nSecond helping of %1$s. The first one was only a start."
                        + "\nSome %1$s, and a bit more to be sure.\n%1$s to begin with, and %1$s to finish.\nI thought one helping of %1$s would do. It didn't."
                        + "\nHad two lots of %1$s. I counted.\nA first helping of %1$s, then its little brother.", food),
                Tr.s("screen.dynamicvillages.diary.w.meal.twice.hard", "Two helpings of %1$s. Hungry work!\nSeconds of %1$s. Work makes me hungry."
                        + "\n%1$s, twice. My arms asked for it.\nTwo lots of %1$s. That should carry me a while.\nHad some %1$s, then some for later. Later was now.", food),
                Tr.s("screen.dynamicvillages.diary.w.meal.twice.easy", "Some %1$s, then more. Why not?"
                        + "\nTwo helpings of %1$s. Stopping was the hard part.\nSome %1$s. Then a rest, and more.\n%1$s, and then more. I had nowhere to be.", food),
                null, null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.meal.twice.child", "Had %1$s, and then more %1$s!\nTwo lots of %1$s! Yum!"
                        + "\nI had %1$s two times!\n%1$s, and then more, because I wanted more!\nTwo helpings of %1$s! I'm growing, you know!"
                        + "\nSome %1$s for me and some for my tummy!", food));
    }

    static W mealTwo(String first, String second) {
        return new W(Tr.s("screen.dynamicvillages.diary.w.meal.two",
                "Had some %1$s and some %2$s.\nSome %1$s, then some %2$s.\nA meal of %1$s and %2$s.\n%1$s first, then %2$s.\nHad %1$s with some %2$s.\nSome %1$s, and %2$s to finish.\n%1$s and %2$s on one plate.\nCouldn't choose between %1$s and %2$s, so I had both.\n%2$s after %1$s. A good order."
                        + "\n%1$s and %2$s. My stomach made room for both.\nHad some %1$s. Then I spotted some %2$s.\n%1$s, then %2$s, in that order."
                        + "\nFirst %1$s. Then %2$s, because I could.\nSome %1$s with some %2$s on the side.\nA bit of %1$s, a bit of %2$s."
                        + "\nHad %1$s and %2$s, one after the other.\n%1$s and %2$s for me.\nI began with %1$s and ended with %2$s.\n%1$s went down first, then %2$s.", first, second),
                null, null, null, null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.meal.two.child", "Ate %1$s and %2$s. Yum!\n%1$s AND %2$s!"
                        + "\nI had %1$s and then %2$s! Two things!\nFirst %1$s, then %2$s! I mixed them in my tummy!\n%1$s and %2$s! I ate the %2$s last!", first, second));
    }

    static String mealMore(String first, String second) {
        return Tr.s("screen.dynamicvillages.diary.w.meal.more",
                "Had some %1$s, some %2$s and more.\nA big meal: %1$s, %2$s and more.\nA proper feast: %1$s, %2$s and more.\n%1$s, %2$s, and a bit of everything.\nAte %1$s, %2$s and whatever else was there.\n%1$s, %2$s, and then some.\nI started with %1$s and %2$s and kept going."
                        + "\n%1$s, %2$s, and I didn't stop there.\nA little of everything: %1$s, %2$s and more.\n%1$s, then %2$s, then whatever came next."
                        + "\nI was hungry enough for %1$s, %2$s and more.\n%1$s and %2$s were only the beginning.", first, second);
    }

    static W free() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.free",
                "Took some free time.\nHad a little break.\nTook it easy for a bit.\nRested a while.\nStretched my legs.\nA bit of time to myself.\nA while with nothing to do. Good.\nTook a breather.\nDid nothing much for a while.\nLet the world go by for a bit.\nA short rest.\nEnjoyed a little break.\nLooked at the sky a while.\nNobody needed me for a while."),
                Tr.s("screen.dynamicvillages.diary.w.free.hard",
                        "A short break. Back to it soon.\nOnly a short break.\nStopped for a breather. Earned it.\nA quick rest, then more work.\nCaught my breath.\nA little break, no more.\nA rest. I'll make up for it.\nA pause, then back to it."),
                Tr.s("screen.dynamicvillages.diary.w.free.easy",
                        "Took some free time. Lovely.\nLazed about for a while.\nA slow break. Perfect.\nDid as little as I could.\nDid nothing at all. Wonderful.\nIf resting was a job, I'd never be late.\nA nice rest.\nLet my thoughts go for a walk without me."),
                Tr.s("screen.dynamicvillages.diary.w.free.chatty",
                        "Free time! I hoped somebody would come by.\nSome time off. I'd rather have had a chat.\nFree for a bit. I thought up three things to say.\nA break! I like them best with company.\nTime off. My mouth got a rest, too.\nSome free time. I wondered what's new with everyone.\nA little break. Breaks are for talking, if you ask me."),
                Tr.s("screen.dynamicvillages.diary.w.free.quiet",
                        "A little time for just my thoughts.\nSome peace. I like it when nothing happens.\nA break from talking. Nice.\nA little time to myself.\nLet the world go by without me.\nSome time off. I told nobody.\nA pause. Just what I needed."),
                Tr.s("screen.dynamicvillages.diary.w.free.quick",
                        "A break. I counted to ten and was done with it.\nTime off. My feet didn't agree.\nA rest. Resting is hard work for me.\nA quick break. Very quick.\nSome free time. What do people do with it?\nStopped for a moment. It felt like an hour.\nA breather. Ready to go again."),
                Tr.s("screen.dynamicvillages.diary.w.free.steady",
                        "Took a while to just look around.\nRested my feet for a bit.\nA calm while. I needed that.\nThought about things for a while.\nA slow, easy while.\nTook my time doing nothing.\nA rest. Work goes better after one."),
                Tr.s("screen.dynamicvillages.diary.w.free.child",
                        "Free time! The best time!\nNothing I had to do! Yay!\nFree time! I was a knight in my head.\nI made up a game. I won!\nI pretended I was a dragon!\nHad time to play!\nI thought about being very tall."));
    }

    static W talk() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.talk",
                "Stopped for a chat.\nHad a little chat.\nTalked with a neighbour.\nA few words with someone.\nPassed the time with a neighbour.\nHad a natter.\nCaught up with a neighbour."
                        + "\nA word with somebody. It passed the time.\nHad a chat. I needed that.\nTalked a while. Nothing special, and that was nice."
                        + "\nSomebody and I had a good chat.\nA chat. The day felt shorter after it."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.talk.chatty",
                        "Found someone to talk to!\nA good chat!\nTalked and talked!\nI talked, they talked, lovely!"
                        + "\nA chat! That's what days are for!\nTalked with somebody! I feel much better!\nI had a chat! It could have been longer. It always could."),
                Tr.s("screen.dynamicvillages.diary.w.talk.quiet",
                        "A few words. That's plenty for me.\nA few words with a neighbour.\nSomeone talked. I listened.\nA short chat. Enough.\nA chat. It wasn't so bad."
                        + "\nHad a few words with somebody. It didn't hurt.\nTalked a little. I even smiled."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.talk.child",
                        "I talked to somebody!\nHad a chat like a grown up!\nI talked and talked! I know a lot of words!"
                        + "\nSomebody talked to me! I talked back!\nI had a chat! I said please and thank you!"));
    }

    /** It went looking for company ({@code DO TALK}); whether it found any is told by {@code TALKED} lines only. */
    static W lookedForCompany() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.talk_look",
                "Went looking for a chat.\nFelt like a bit of company.\nLooked round for somebody to talk to.\nI was in the mood for a chat.\nWent to see who was about.\nTime to see some faces.\nWent where people usually are.\nI felt like hearing a voice that isn't mine."
                        + "\nA bit of company would be nice, I thought.\nWent to see if anybody had something to tell.\nI'd had enough of my own thoughts and went to look for others."
                        + "\nLooked for a friendly face.\nI fancied a chat, so I went looking."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.talk_look.chatty",
                        "Off to find somebody to talk to!\nI need a chat! Who's about?\nWent looking for company. The more, the better!\nI had things to say and went looking for ears."
                        + "\nMy mouth was bored, so I went looking for people!\nI went to see who'd listen. Somebody has to!\nOff to find a chat! A small one will do. A big one is better."),
                Tr.s("screen.dynamicvillages.diary.w.talk_look.quiet",
                        "Went to see people. A little of that goes a long way.\nI thought some company wouldn't hurt.\nWent where the people are. I mostly watch."
                        + "\nThought I'd go near people for a while. Near is enough.\nI went to look for company. The quiet kind."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.talk_look.child",
                        "I went to see who's there!\nI wanted to talk to somebody!\nWho wants to talk to me?"
                        + "\nI went to look for somebody to play or talk with!\nIs anybody there? I went to look!"));
    }

    static W eveningHome() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.evening_home",
                "A quiet evening at home.\nSpent the evening at home.\nA calm evening indoors.\nAn evening in my own four walls.\nStayed in and rested.\nA slow evening at home.\nPut my feet up at home.\nNowhere to be but home tonight."
                        + "\nAn evening at home. Nothing much happened, and it took its time.\nAt home tonight. I let the day settle.\nHome all evening. It's nice when nobody wants anything."
                        + "\nA soft evening at home.\nAt home. I thought about this and that, mostly that."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.evening_home.chatty",
                        "Home all evening. Too quiet.\nAn evening in. I missed the chatter.\nHome tonight. I'd rather have company."),
                Tr.s("screen.dynamicvillages.diary.w.evening_home.quiet",
                        "A quiet evening at home. Just how I like it.\nHome for the evening. No plans, no fuss.\nA still evening in. Perfect."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.evening_home.child",
                        "Home tonight. I'm not sleepy yet!\nAn evening at home! One more story, please.\nHome for the evening. My blanket is a cape."));
    }

    static W eveningTavern() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.evening_tavern",
                "Off to the tavern for the evening.\nAn evening at the tavern.\nSpent the evening at the tavern.\nThe tavern for a while.\nA warm evening at the tavern.\nWent to the tavern after work.\nA cosy evening at the tavern."
                        + "\nAn evening at the tavern. Good for the heart.\nAt the tavern for a while. I like the noise of it.\nThe tavern tonight. Time goes faster there."
                        + "\nSpent my evening at the tavern, and I don't regret it."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.evening_tavern.chatty",
                        "Off to the tavern. Everyone will be there!\nThe tavern! Best place for news.\nTavern time! Can't wait."),
                Tr.s("screen.dynamicvillages.diary.w.evening_tavern.quiet",
                        "Went to the tavern. Too loud for me.\nThe tavern. It's a lot of people for me.\nAn evening at the tavern. I mostly listened."),
                null, null, null);
    }

    static W eveningVisit() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.evening_visit",
                "Spent the evening at a neighbour's.\nPaid a neighbour a visit.\nWent visiting for the evening.\nDropped by a neighbour's house.\nAn evening at somebody else's place."
                        + "\nAn evening under somebody else's roof.\nWent to see a neighbour. It's nice to be let in.\nAt a neighbour's for the evening. I wiped my feet."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.evening_visit.chatty",
                        "Spent the evening at a neighbour's. So much to talk about!\nVisiting! I love seeing other people's houses.\nA neighbour's house! I'm always glad to visit."),
                Tr.s("screen.dynamicvillages.diary.w.evening_visit.quiet",
                        "Visited a neighbour. It was nice enough.\nA quiet visit to a neighbour."),
                null, null, null);
    }

    static W campfire() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.campfire",
                "Sat by the campfire.\nWarmed up by the fire.\nWatched the campfire crackle.\nSat by the fire a while.\nThe campfire was nice and warm.\nWatched the sparks fly up.\nToasted my hands by the fire."
                        + "\nThe fire talked, and I listened.\nSat by the fire until my face was warm.\nA campfire makes every evening better."
                        + "\nSat and looked into the fire. It's never the same twice.\nMy front was hot, my back was cold. That's a campfire."),
                null,
                Tr.s("screen.dynamicvillages.diary.w.campfire.easy", "Dozed by the warm campfire.\nToasty by the fire. Bliss."),
                Tr.s("screen.dynamicvillages.diary.w.campfire.chatty", "The campfire! It makes me want to tell stories.\nA fire like that loosens the tongue.\nI know a good campfire tale. Anyone?"),
                Tr.s("screen.dynamicvillages.diary.w.campfire.quiet", "The fire did all the talking.\nWatched the fire, said nothing."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.campfire.child", "Campfire! So warm!\nI saw sparks!\nI sat by the fire!"));
    }

    static W dance() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.dance",
                "Danced with somebody.\nHad a little dance.\nDanced a while.\nA dance, just for fun.\nSpun round and round."
                        + "\nDanced till my feet lost count.\nA dance with somebody. We only trod on two toes.\nMy feet had a good time without asking me."
                        + "\nA turn, a hop, and another turn.\nDanced. I'll feel that tomorrow."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.dance.chatty", "Danced! My feet are still going!\nDancing! I could have gone on for ever!\nSo much dancing!"
                        + "\nA dance! I talked the whole way through it!\nWe danced! And I taught my feet some manners!"),
                Tr.s("screen.dynamicvillages.diary.w.dance.quiet", "I danced. Not bad, actually.\nA dance. That was enough for me.\nA shy little dance."
                        + "\nDanced a little. I looked at my feet the whole time.\nDanced with somebody. We didn't need to talk."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.dance.child", "We danced and danced!\nI spun round and round!\nDancing! I got dizzy!"
                        + "\nI jumped and jumped! That's dancing!\nWe danced! My feet are faster than I am!"));
    }

    static W toast() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.toast",
                "A toast to the music!\nWe drank to the bard.\nRaised my tankard after a good song.\nA toast to the bard, then a long drink."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.toast.chatty", "To the bard! To the band! To all of us!\nI cheered as loud as I could at the toast!\nWhat a song! I drank to it!"),
                Tr.s("screen.dynamicvillages.diary.w.toast.quiet", "Raised my tankard after the song. Not too high.\nA toast to the music. I drank quietly.\nOne small toast to the bard."),
                null, null, null);
    }

    /** R7: an arm wrestle at the tavern; %s is the other guest's name. */
    static W wrestleWon() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.wrestle_won",
                "Beat %s at arm wrestling!\nArm wrestled %s at the tavern and won.\nPut %s's hand down on the table. Ha!"),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.wrestle_won.chatty", "Beat %s at arm wrestling! I hope somebody saw it!\nArm wrestling champion of the tavern! Sorry, %s!"),
                Tr.s("screen.dynamicvillages.diary.w.wrestle_won.quiet", "Arm wrestled %s. I won, somehow.\nWon an arm wrestle against %s. My arm aches."),
                null, null, null);
    }

    static W wrestleLost() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.wrestle_lost",
                "Lost an arm wrestle to %s.\n%s beat me at arm wrestling. Next time!\nArm wrestled %s. My hand went down first."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.wrestle_lost.chatty", "%s won the arm wrestle. I want a rematch!\nLost to %s, but what a fight!"),
                Tr.s("screen.dynamicvillages.diary.w.wrestle_lost.quiet", "Lost an arm wrestle to %s. Fair enough.\n%s is stronger than they look."),
                null, null, null);
    }

    /** R8: a dice game at the tavern; %s is the winner (lost) or one of those it beat (won). */
    static W diceWon() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.dice_won",
                "Won at dice tonight. Sorry, %s.\nPlayed dice with %s at the tavern and won.\nRolled better than %s. Lucky hand!"),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.dice_won.chatty", "I won at dice! %s will want to play again!\nNobody beats me at dice. Not even %s!"),
                Tr.s("screen.dynamicvillages.diary.w.dice_won.quiet", "Won a game of dice against %s. Just luck.\nPlayed dice with %s. I won. Fancy that."),
                null, null, null);
    }

    static W diceLost() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.dice_lost",
                "Lost at dice. %s had all the luck.\n%s won at dice tonight.\nPlayed dice with %s at the tavern. My numbers were awful."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.dice_lost.chatty", "%s won at dice! I want to see that die!\nLost at dice to %s! One more game, I say!"),
                Tr.s("screen.dynamicvillages.diary.w.dice_lost.quiet", "Played some dice. %s won.\nLost at dice to %s. It was still a nice evening."),
                null, null, null);
    }

    static W cheers() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.cheers",
                "Raised a tankard in good company.\nCheers at the tavern.\nHad a toast with a neighbour.\nWe drank to the day.\nA toast, then a good long sip."
                        + "\nTo the day! And to whoever invented mugs.\nWe raised our mugs. Nobody said what for.\nClink! A good sound.\nDrank to good health and dry roofs."
                        + "\nA toast with a neighbour. Down it went."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.cheers.chatty", "Cheers! And cheers again!\nA toast! I've got ten more where that came from!\nI could drink to anything tonight!"
                        + "\nI gave a toast! It was short. For me.\nCheers! To you, to me, to everybody!"),
                Tr.s("screen.dynamicvillages.diary.w.cheers.quiet", "Raised my tankard. No speech from me.\nOne small toast. That was nice.\nA quiet cheers with a neighbour."
                        + "\nClink. That said it all.\nLifted my mug with somebody. It felt warm. Not only the mug."),
                null, null, null);
    }

    static W library() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.library",
                "Spent some time in the library.\nRead for a while at the library.\nBrowsed the library shelves.\nWent looking for a good book.\nSpent a while with a book.\nTurned some pages at the library.\nRead a few chapters at the library."
                        + "\nRead a bit. Then a bit more.\nA book at the library. I nearly forgot the time.\nRead at the library until the letters began to swim."
                        + "\nSat with a book. I didn't want to stop at the good part.\nA while among the shelves."),
                null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.library.quiet", "Lost myself in a book at the library.\nThe library. Lovely and quiet.\nA book, and no talking. Perfect."
                        + "\nRead. Nobody spoke. That's how I like people.\nA book at the library. I turned the pages very softly."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.library.child", "Read a book with pictures!\nLooked at all the books!\nSo many books! I want to read them all!"
                        + "\nI read three words all by myself! Three!\nI found a book with a dragon in it!"));
    }

    static W shelter() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.shelter",
                "Took shelter indoors.\nHurried inside.\nWent in to be safe.\nStayed indoors for a while.\nBetter inside than out there.\nGot under a roof, quick."
                        + "\nUnder a roof. I can breathe again.\nWent inside and stood away from the windows.\nIn here till it's safe.\nBehind a door is a good place to be."
                        + "\nA roof, four walls, and me in the middle."),
                Tr.s("screen.dynamicvillages.diary.w.shelter.hard", "Had to stop and get indoors.\nWork can wait. Inside, for now."
                        + "\nIndoors for now. My work's still out there.\nI went inside. I don't like it, but I'm not silly."),
                null, null, null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.shelter.child", "Hid inside. It was scary.\nI went inside super fast.\nI hid inside and stayed very quiet."
                        + "\nI hid. I was as small as a mouse.\nI went inside. I held my breath. Nobody found me."));
    }

    static W sickBed() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.sick_bed",
                "Lay down in the Infirmary to get better.\nThe cleric has good beds. I needed one.\nHurt, so off to a sick bed.\nRested my sore bones at the Infirmary.\nStared at the Infirmary ceiling for a while."),
                Tr.s("screen.dynamicvillages.diary.w.sick_bed.hard", "Had to lie down at the Infirmary. Work can wait.\nLost some time in a sick bed. It had to be."),
                null, null, null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.sick_bed.child", "I got to lie in a sick bed. I was brave.\nLay in the big bed so the hurt goes away."));
    }

    static W flee() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.flee",
                "Ran for safety!\nRan as fast as I could!\nGot away, fast!\nRan and didn't look back!\nFled to somewhere safe!\nHad to run for it!"
                        + "\nMy legs decided before I did!\nDropped everything and ran!\nI ran, and I'm not ashamed of it!\nOff, out, away!"
                        + "\nI didn't know I could run like that!"),
                null, null, null, null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.flee.child", "Ran away as fast as I could!\nI ran so fast!\nRan and hid!"
                        + "\nI ran and ran and ran!\nMy feet went so fast I couldn't see them!"));
    }

    /** The same trouble from morning to evening, now and then or all the time. */
    static W keptTryingAllDay() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.kept_trying_day",
                "On and off, it went on all day.\nTried all day.\nAll day long I kept trying.\nThe same thing all day.\nIt kept coming back all day."
                        + "\nAll day long. I know it by heart now.\nIt started, and it went on for hours.\nThe whole day went into this.\nIt went on and on."
                        + "\nHours and hours of it.\nEvery time I looked, it was still so.\nI gave it all day. It gave me nothing.\nI went at it all day, in every mood I have."),
                Tr.s("screen.dynamicvillages.diary.w.kept_trying_day.hard", "All day, and I didn't give up.\nI tried all day. Stubborn, me."
                        + "\nThe whole day, and I'm not finished with it.\nAll day. I don't lose easily."),
                Tr.s("screen.dynamicvillages.diary.w.kept_trying_day.easy", "On and off, all day long.\nAll day. I took breaks from it."
                        + "\nAll day. I sighed at it from time to time.\nAll day, with long pauses in between."),
                Tr.s("screen.dynamicvillages.diary.w.kept_trying_day.chatty", "All day! You'll hear about it!\nAll day long! Ask me about it!"
                        + "\nThe whole day! I told myself about it over and over!\nAll day! I could write a song about it! A sad one!"),
                Tr.s("screen.dynamicvillages.diary.w.kept_trying_day.quiet", "All day. I didn't make a fuss.\nIt went on all day. I said little."
                        + "\nAll day. I said nothing, but I thought it loudly.\nThe whole day. I kept my face still."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.kept_trying_day.child", "All day long!\nIt was like that all day!"
                        + "\nAll day! That's for ever!\nIt took so long! For ever and ever!"));
    }

    static W keptTrying() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.kept_trying",
                "Kept trying.\nTried again and again.\nTried once more. And once more.\nKept at it.\nTried and tried."
                        + "\nHad another go. And another.\nI tried, waited, and tried.\nOnce more. No luck.\nA few more tries, just to be sure."
                        + "\nTried it again later. The same.\nI went back to it. It hadn't changed its mind."),
                Tr.s("screen.dynamicvillages.diary.w.kept_trying.hard", "Tried again and again. And again.\nWouldn't give up.\nKept going at it. Stubborn, me."
                        + "\nTried until I ran out of ways to try.\nWent back to it. I don't let go of things."),
                Tr.s("screen.dynamicvillages.diary.w.kept_trying.easy", "Tried now and then.\nGave it another go now and then."
                        + "\nTried again, after a think.\nTried once more. No harm in it."),
                Tr.s("screen.dynamicvillages.diary.w.kept_trying.chatty", "Kept trying. You'll hear about it!\nTried again and again. Ask me about it!"
                        + "\nTried again! And I said a few words to it!\nAgain and again! I'll be telling this one for a while!"),
                Tr.s("screen.dynamicvillages.diary.w.kept_trying.quiet", "Kept trying, quietly.\nTried again without a word."
                        + "\nAnother try. I didn't sigh out loud.\nTried a few more times, just me and it."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.kept_trying.child", "I kept trying!\nI tried and tried!"
                        + "\nI tried a hundred times! Nearly!\nAgain and again and again!"));
    }

    // ---------------------------------------------------------------------
    // Work: the job's own words, going back to it
    // ---------------------------------------------------------------------

    static W work() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.work",
                "Back to work.\nBack at it.\nTime to get back to work.\nBack to the job.\nBack to it.\nWork again.\nPicked up where I left off.\nBack to my work.\nBack to the task at hand.\nRight, back to it.\nBack to where I was.\nWork, round two.\nBack to work after that."
                        + "\nBack to it. Where did I put everything?\nWork again. It waited for me.\nBack to work, with a clear head.\nBack at it. It's the middle bit that counts."
                        + "\nBack to work. One more go.\nOn with it.\nBack to what I was doing."),
                Tr.s("screen.dynamicvillages.diary.w.work.hard",
                        "Back to work. Lots to do!\nRolled up my sleeves again.\nNo time to waste. Back at it.\nBack to it. Work doesn't do itself.\nRight back to work.\nMore to do. Back at it.\nNot done yet. Back at it.\nPlenty left. Back to work.\nBack to it. The day's not over yet.\nBack to work. I'd rather be busy."
                        + "\nBack to work. It won't wait, and neither will I.\nBack at it. It won't do itself.\nBack to work. I feel better with something in my hands."
                        + "\nBack to it. I had it in my head the whole time."),
                Tr.s("screen.dynamicvillages.diary.w.work.easy",
                        "Got to work. No rush.\nBack to work, nice and slow.\nWandered back to work.\nI suppose I should work a bit.\nBack to it. Eventually.\nBack to work. Slowly does it.\nAmbled back to the job.\nBack to work, after one more yawn.\nBack to it. No sense in rushing.\nBack to work. It hadn't gone anywhere."
                        + "\nBack to work. We'll be gentle with each other.\nBack to it. We both sighed.\nWork again. I'll begin with the easy bit."
                        + "\nBack to work. If I go slowly enough, it might finish itself."),
                Tr.s("screen.dynamicvillages.diary.w.work.chatty",
                        "Back to work. I'd rather be chatting.\nBack to work. Say hello if you're passing!\nBack to work. My mouth wants a job, too.\nBack to work, still full of news.\nBack to work. I'll talk while I do it.\nBack to it. Who wants to hear how it goes?\nBack to work. I wonder who'll stop by.\nBack to it. The talking has to wait.\nBack to work. My best story will have to wait.\nBack at it. I work better with company."
                        + "\nBack to work. If anyone needs me, I'll be talking to myself.\nBack to it. I left the best part of my story for later."
                        + "\nWork again. I'll tell you how it went. At length.\nBack to work, humming, whistling, and then talking."),
                Tr.s("screen.dynamicvillages.diary.w.work.quiet",
                        "Back to work, quietly.\nBack to work. The job doesn't talk. I like that.\nBack to it. No chatter, just the job.\nBack to it. Nice and quiet.\nBack to work. My own thoughts for company.\nSlipped back to work.\nBack to it, head down.\nBack to work. No talking needed.\nBack at it, in my own little world.\nBack to work without a word."
                        + "\nBack to work. It knows what I mean without words.\nBack to it. That's where my thoughts are quietest.\nWork again. Just my hands and me."
                        + "\nBack at it. I like how the noise falls away."),
                Tr.s("screen.dynamicvillages.diary.w.work.quick",
                        "Straight back to work.\nBack at it in no time.\nOff to work again, quick as I can.\nWork. Go.\nBack. Faster this time.\nBack to it at a trot.\nBack to work. Sitting still never suited me.\nWork again. Quick, quick.\nBack at it. Let's get this done.\nHurried back to work."
                        + "\nBack at it. I walked there so fast that I had to wait for my thoughts.\nBack to work. I've got catching up to do."
                        + "\nWork again. On your marks.\nBack to it. If I hurry, there's time for more."),
                Tr.s("screen.dynamicvillages.diary.w.work.steady",
                        "Back to work, one step at a time.\nBack to work. Slow and sure.\nBack at it, steady as ever.\nBack to work at my own pace.\nBack at it, no hurry.\nBack to work. It gets done when it gets done.\nBack to it, same as every day.\nBack to work. No hurry, no worry.\nBack at it. A bit at a time adds up.\nTook up my work again, calmly."
                        + "\nBack to work. Where I stopped, there I start.\nBack to it. Neither fast nor slow, only on.\nWork again. It's good to know what comes next."
                        + "\nBack to work. I do it the way I always do it."),
                Tr.s("screen.dynamicvillages.diary.w.work.child",
                        "Back to class.\nBack to my lessons.\nSchool again.\nBack to the teacher.\nMore lessons.\nBack to my reading and sums.\nBack to my desk.\nMore sums. So many sums.\nBack to school things.\nLessons again. I know this one!"
                        + "\nBack to school. I know where my seat is.\nMore school. My head is getting heavier. That's the knowing.\nBack to my letters. Some of them are backwards."
                        + "\nLessons again. I'm going to put my hand up this time.\nBack to learning. I had so many questions I forgot them."));
    }

    static String workRain() {
        return Tr.s("screen.dynamicvillages.diary.w.work.rain",
                "Back to work, rain and all.\nRain or not, back to work.\nWork goes on, rain or not.\nBack to it. Let it rain.\nBack to work. A bit of rain never stopped a job.\nBack to it. Rain makes a good song to work to."
                        + "\nBack to work, with the rain for company.\nBack to it. I'm not made of sugar.\nWork again. The rain keeps time for me."
                        + "\nBack to work. The rain can do what it likes.");
    }

    static String workGlum() {
        return Tr.s("screen.dynamicvillages.diary.w.work.glum",
                "Back to work. Again.\nBack to work. Not that it helps.\nWork. Sigh.\nBack at it, heavy-hearted.\nWork, because I must.\nBack to work, slowly.\nBack to work. It gives me something to do.\nWork again. My heart's not in it.\nBack to it. One thing, then the next.\nWork. Trying not to think.\nBack to work, not that I felt like it.\nKept working. It passes the time."
                        + "\nBack to work. My hands went. The rest of me followed.\nBack to it. At least it doesn't ask how I am.\nWork. One foot, the other foot."
                        + "\nBack to work. It's easier than thinking.\nBack at it. I'll be better company tomorrow.\nWork again. The day won't get any shorter by itself.");
    }

    static String workBright() {
        return Tr.s("screen.dynamicvillages.diary.w.work.bright",
                "Back to work, feeling good!\nBack at it with a smile.\nBack to work, humming.\nBack to work. Good mood today.\nBack at it, full of beans.\nBack to work with a spring in my step.\nBack to it. Today everything goes well.\nBack to work, whistling.\nBack at it. I like my work today.\nBack to work. It felt easy."
                        + "\nBack to work, and I even look forward to it.\nBack at it. Everything weighs half as much today.\nBack to work. I caught myself smiling at a wall."
                        + "\nBack to it, with a tune on my lips.\nWork again! Today I could do it backwards.\nBack to work. Some days carry you.");
    }

    /** The day's first work line, in the job's own words. */
    static String jobFirst(Profession job) {
        return switch (job) {
            case FARMER -> Tr.s("screen.dynamicvillages.diary.w.job.farmer",
                    "Out to the fields.\nOff to see to the crops.\nTo the fields again.\nWent out to check the crops.\nOut to the farm.\nFirst look at the crops today.\nBoots on, out to the fields.\nDown to the crops, sleeves up.\nLet's see what's growing."
                            + "\nDirt under my nails, and glad of it. To the fields.\nOff to see what grew overnight.\nTo the fields. The soil doesn't ask how I slept."
                            + "\nOff to the farm with my sleeves up.\nOff to the rows. Somebody has to talk to the crops.\nTo the fields. A seed can't plant itself."
                            + "\nOut to the green and the brown.\nTo work. Everybody's dinner starts with me.\nOff to the crops. They never complain.");
            case LUMBERJACK -> Tr.s("screen.dynamicvillages.diary.w.job.lumberjack",
                    "Off to chop some trees.\nGrabbed my axe and headed out.\nOff to the woods.\nTime to fell some trees.\nOut to the trees.\nAxe on my shoulder, off I go.\nOut to look for a good tree.\nSharp axe, strong arms. Off I went.\nThe trees won't fell themselves."
                            + "\nOff to work. I smell of sap already.\nTo the trees. They were here first, so I'm polite.\nOff to swing the axe."
                            + "\nTo the woods, for logs and quiet.\nRolled my shoulders and went to find a tree.\nOff to work. Every plank starts with me."
                            + "\nTo the trees. I said sorry to the first one.\nOut with my axe. Look up, stand back.\nOff to turn trees into houses. Well, into logs.");
            case GUARD -> Tr.s("screen.dynamicvillages.diary.w.job.guard",
                    "Took my post.\nOn watch.\nOff to guard the village.\nStarted my watch.\nOut to keep the village safe.\nSword on, off to my post.\nBoots laced. Time for my rounds.\nEyes open, sword ready. Off I went.\nMy turn to watch over everyone."
                            + "\nOn duty. My sword knows the way.\nTo my post. If nothing happens, I did it well.\nOff on my watch. Nobody gets past me. I hope nobody tries."
                            + "\nWatch begins. Shoulders back, chin up.\nOff to walk my rounds and look serious.\nMy watch. I like a boring one best."
                            + "\nOn guard. I practised my stern look.\nOff to stand between the village and the rest of the world.\nTo my post. Everyone can stop worrying now.");
            case ARCHER -> Tr.s("screen.dynamicvillages.diary.w.job.archer",
                    "Up on watch with my bow.\nTook my bow and my post.\nOff to keep watch.\nBow ready. On watch.\nTo the lookout, bow in hand.\nArrows counted. On watch.\nStrung my bow and went to my post.\nOut to keep an eye on things from afar.\nSharp eyes, steady hands. Time for my watch."
                            + "\nOff to my post. One eye closed, one eye open.\nOn watch. From far away everybody looks small.\nQuiver on, off to work."
                            + "\nTo my post. I like my trouble far away.\nBow in hand, off to look at the edge of the world.\nMy watch. My arrows and I are ready."
                            + "\nOn watch. I count shadows for a living.\nOff with my bow. If it moves strangely, I'll see it.\nTo my post. Breathe in, breathe out, look.");
            case CAPTAIN -> Tr.s("screen.dynamicvillages.diary.w.job.captain",
                    "Went to lead the guard.\nOff to check on the guards.\nOff to lead my guards.\nTime for a round with my guards.\nTook command of the watch.\nWent to see that everyone was at their post.\nOut to make sure the watch was awake.\nBoots polished. Time to lead."
                            + "\nOn duty. Somebody has to know where everybody should be.\nOff to the guards. I shouldn't have to raise my voice today."
                            + "\nTo work. A good captain worries first, so the others needn't.\nOff to lead. I practised looking calm.\nOn duty. The guards look at me, and I look at everything else."
                            + "\nTo my guards. I'm proud of them. I don't tell them enough.\nOff to work, with my captain's face on.\nTime to lead the watch. Straight back, clear head."
                            + "\nOff to see to the watch. A village sleeps better behind good guards.");
            case RANCHER -> Tr.s("screen.dynamicvillages.diary.w.job.rancher",
                    "Went to see to the animals.\nOff to the pens.\nTime for my rounds with the animals.\nOut to the animals.\nOff to count the herd.\nWent to say hello to the animals.\nOut to the pens with my boots on.\nWent to see who was hungry in the pens."
                            + "\nTo the pens. I smell of hay, and I like it.\nTo the pens. I like it there, smell and all.\nTo the pens. Everybody's happy to see me when I bring food."
                            + "\nTo work. Mind your step in there.\nOff to the pens. My boots know what's coming."
                            + "\nTo the animals. They don't care what my hair looks like.\nTo the pens, with a pocket full of patience.");
            case COOK -> Tr.s("screen.dynamicvillages.diary.w.job.cook",
                    "Started cooking.\nFired up the stove.\nInto the kitchen.\nTime to cook.\nApron on. Kitchen time.\nOff to bake something good.\nLet's see what the pantry has today.\nSleeves up, pots out.\nTime to see what's for dinner."
                            + "\nTo the kitchen. My nose goes first.\nOff to cook. A hungry village is a grumpy village.\nInto the kitchen. The pots have missed me."
                            + "\nTo the stove. I'll taste everything, that's my job.\nOff to cook. Salt first, questions later.\nKitchen. I talk to the soup. It helps."
                            + "\nTo my pots and pans. My favourite noise.\nWashed my hands and went to the kitchen.\nOff to make somebody's day, one plate at a time.");
            case BLACKSMITH -> Tr.s("screen.dynamicvillages.diary.w.job.blacksmith",
                    "Fired up the forge.\nOff to the forge.\nHammer in hand.\nTo the anvil.\nLit the forge.\nOff to bang some metal.\nGot the fire hot and the hammer out.\nWoke up the forge.\nDown to the forge. Iron waits for nobody."
                            + "\nTo the forge. I like my work hot.\nOff to the anvil. It takes a beating and never complains.\nTo the forge, to argue with some iron."
                            + "\nRolled up my sleeves and went to the fire.\nOff to work. My ears are ringing already.\nTo the anvil. Every good sword started as a lump."
                            + "\nTo the forge, soot and all.\nOff to hammer something straight.\nDown to the fire. It's warm there, I'll say that.");
            case BUTCHER -> Tr.s("screen.dynamicvillages.diary.w.job.butcher",
                    "Off to the butchery.\nSharpened my knives.\nTo the butchery.\nApron on, off to the butchery.\nOff to the chopping block.\nKnives sharp, apron clean. Off I went.\nOff to my block and my knives.\nDown to the butchery, apron over my arm."
                            + "\nTo the butchery. It isn't pretty, but it's honest.\nOff to work. Somebody has to put the meat on the table.\nTo my knives. I keep them sharper than my jokes."
                            + "\nApron on. It was clean once.\nOff to the butchery. I have a steady hand.\nTo the block. A good cut is half the dinner."
                            + "\nOff to work. I'll wash my hands twice after.\nTo the butchery, sleeves rolled up to the elbow.\nOff to work. The sausages won't make themselves.");
            case MINER -> Tr.s("screen.dynamicvillages.diary.w.job.miner",
                    "Down into the mine.\nGrabbed my pickaxe.\nOff to dig.\nDown to the tunnels.\nInto the dark with my pickaxe.\nOff to find some ore.\nLamp lit, down I go.\nBack under the ground for the day.\nOff to see what the rock is hiding."
                            + "\nDown I go. The rock is as patient as I am.\nInto the mine. My head is full of plans.\nOff to work. I say hello to the rock first."
                            + "\nTo the mine. It's always the same weather down there.\nPickaxe over my shoulder, off to the dark.\nDown to work. I like it when it echoes."
                            + "\nOff to dig. There's always one more block.\nInto the mine. If I sing, the walls sing along.\nTo the rock. One of us has to give in.");
            case BUILDER -> Tr.s("screen.dynamicvillages.diary.w.job.builder",
                    "Off to build.\nTo the building site.\nTools out. Time to build.\nOff to put up some walls.\nTo work on the new building.\nLooked at the plans and rolled up my sleeves.\nOff to put one block on top of another.\nOut to the site with my tools."
                            + "\nOff to build. I've measured it twice in my head.\nTo the site. Every house was only an idea once.\nOff to work. I hope nobody moved my plans."
                            + "\nTo the site. A wall is only a pile that listens.\nPencil behind my ear, off to build.\nOff to build something that will stand longer than me."
                            + "\nTo work. First the bottom, then the top. That's the secret.\nOff to the site, sleeves up and plans under my arm."
                            + "\nTo the site. I love the smell of fresh planks.");
            case BARD -> Tr.s("screen.dynamicvillages.diary.w.job.bard",
                    "Tuned my instrument.\nWarmed up my voice.\nPractised my tunes.\nOff to learn a new song.\nA few scales to start with.\nHummed the first tune of the day.\nStrings tuned, voice warm. Off I went.\nOff to give the village some music."
                            + "\nOff to work, if you can call it that. I do.\nCleared my throat. Time for music.\nOff with my songs. Somebody's feet will tap, I'm sure of it."
                            + "\nA song to start with. The rest of the day can follow.\nOff to play. A quiet village is only a village waiting for a tune."
                            + "\nTo my music. The first note is the hardest.\nOff to work. My fingers were humming already.\nOut with the instrument. Let's wake up some smiles."
                            + "\nOff to play. I still have that one tune in my head.");
            case CLERIC -> Tr.s("screen.dynamicvillages.diary.w.job.cleric",
                    "Went to look after people.\nOff to tend the sick.\nOff to brew something for the sore ones.\nOff to see who needs help.\nTo work, caring for folk.\nOff to see how everyone was feeling.\nOut with a kind word and warm hands.\nWent to see who was hurting."
                            + "\nTo work. A warm word first, then the bottles.\nOff to look after everybody. Even the ones who say they're fine."
                            + "\nClean hands, off to work.\nTo the sick and the sore. I hope there are none.\nOff to work. My sleeves smell of herbs already."
                            + "\nTo work. The best days are the ones when nobody needs me.\nOff with my bottles. They clink when I walk.\nTo work. Most things get better with time and soup."
                            + "\nOff to see who's hiding a cough.");
            case DRUID -> Tr.s("screen.dynamicvillages.diary.w.job.druid",
                    "Off to tend the land.\nOut among the plants.\nWent to tend the land.\nOff to listen to the trees.\nOut to care for the green things.\nWent to ask the plants how they were.\nOut to give the green things a hand.\nOff to see what wants to grow."
                            + "\nOff to the green. It tells me more than people do.\nTo the land. I walk softly there.\nOff to work. Moss doesn't mind waiting, but I do."
                            + "\nOut to the plants. I greet the small ones first.\nTo the green things. They grow, I help.\nOff to put my hands in the earth."
                            + "\nTo work. The land gives, so I give back.\nOff to the flowers. Somebody should tell them they look nice.\nOut to the land, barefoot in my heart.");
            case ENCHANTER -> Tr.s("screen.dynamicvillages.diary.w.job.enchanter",
                    "Time to enchant.\nOff to my enchanting table.\nBooks and lapis. Time to work.\nTo the table, to weave some magic.\nOff to make things glow.\nOpened my books. The letters danced already.\nOff to my table, sleeves full of lapis dust.\nTime to put some magic on paper."
                            + "\nTo my table. The letters never stand still.\nOff to work. My fingers tingle already.\nTo the books. I read them, and they read me."
                            + "\nOff to enchant. Please nobody sneeze.\nTo the table. Lapis under my nails, as it should be.\nOff to work. Magic is mostly patience."
                            + "\nTo my books. They whisper when they think I'm not listening.\nOff to work with a head full of strange letters."
                            + "\nTo the enchanting table. I wonder what it wants to say.");
            case TEACHER -> Tr.s("screen.dynamicvillages.diary.w.job.teacher",
                    "Off to teach.\nTo the school.\nTime for class.\nLessons ready. Off to school.\nOff to teach the little ones.\nOff to school, chalk in my pocket.\nWiped the board and waited for the noise.\nOff to class with a new lesson."
                            + "\nOff to school. I've got a question they won't expect.\nTo class. I learn as much as they do. Don't tell them."
                            + "\nOff to teach. Deep breath first.\nTo school. Small chairs, big questions.\nOff to class, with my patient face on."
                            + "\nTo school. Somebody will ask why the sky is blue. I'm ready.\nOff to teach. Today we'll get to the end of the lesson. Maybe."
                            + "\nTo school. I hope somebody brought a pencil.\nOff to class. They're loud, and I love it.");
            case TRADESMAN -> Tr.s("screen.dynamicvillages.diary.w.job.tradesman",
                    "Opened my shop.\nOpened up for trade.\nShop's open!\nSet out my wares.\nOpen for business.\nDusted the counter. Ready for business.\nSorted my goods and opened up.\nOff to see what's worth selling."
                            + "\nOff to the shop. Smile first, price second.\nTo my counter. I counted my emeralds twice.\nOff to work. Everything has a price, except my good mood."
                            + "\nTo the shop. I can smell a good deal.\nStraightened the shelf and opened up.\nOff to trade. Nobody leaves without a nice word."
                            + "\nTo my shop. Buy low, sell friendly.\nOpen! Look all you like. Touching costs extra. I'm joking.\nOff to the counter, where I do my best thinking.");
            case MAGE -> Tr.s("screen.dynamicvillages.diary.w.job.mage",
                    "Off to keep watch, my spells ready.\nOn duty. No sword, no bow. Just me and my magic.\nRobe on, off to guard the village.\nMy watch. If you see sparks, that's on purpose.\nOff to keep us safe, the magic way.\nOn watch. I warmed my fingers up first."
                            + "\nTo my watch. I tied my sleeves up. They catch fire otherwise.\nOut to look after the village, muttering.\nOn duty. I went over my spells, the loud ones last.\nOff on my watch. Few people argue with a mage."
                            + "\nMy turn to guard the village. I like my eyebrows, so I'm careful.\nOn guard, with a spell up each sleeve.\nOn watch. A village feels safer with a little magic in it.\nOn duty. I practised looking mysterious."
                            + "\nTo my post. I hope the only thing I have to light up is the dark.\nOff to keep an eye out, with a spell to spare.");
            case RELIC_HUNTER -> Tr.s("screen.dynamicvillages.diary.w.job.relic_hunter",
                    "Off to the dig.\nBrush in hand, off to the pit.\nWent to see what the earth kept.\nDown into the pit.\nOff to dig for old things.\nOff to brush the dirt off history.\nDown the pit with my brush.\nWent to see who lived here before us."
                            + "\nOff to the pit. Somebody dropped something there, long ago.\nTo the dig. I'll be brown from head to toe by tonight."
                            + "\nOff to work. The past is just under our feet.\nTo the pit. Slow hands find the best things.\nOff with my brush. I tickle the ground for a living."
                            + "\nTo the dig. Every speck of dirt is a maybe.\nOff to the site. I keep dreaming of a pot. A whole one.\nDown to the old layers. They have better manners than the new ones."
                            + "\nTo the pit. If I find a crown, I'm trying it on.");
            case CARTOGRAPHER -> Tr.s("screen.dynamicvillages.diary.w.job.cartographer",
                    "Rolled out my maps.\nPen sharp, ink full. Off to work.\nTo the map table.\nOff to see what changed since yesterday.\nWent to measure the village.\nOut to count the steps from here to there.\nOff to put this place on paper.\nBoots on, map under my arm."
                            + "\nOff to work. The world won't draw itself.\nTo my maps. There's always a corner that isn't right yet.\nInk on my fingers already. Off to work."
                            + "\nOff to draw. I know this village better than my own hand.\nTo the map table. North is up. Usually.\nOff to work. I count steps in my sleep, too."
                            + "\nTo work with a sharp pen and a clean page.\nOff to my maps. A good line is worth a long walk.\nOut with the spyglass. I love a good view.");
            case SCULPTOR -> Tr.s("screen.dynamicvillages.diary.w.job.sculptor",
                    "Chisel sharp, sleeves up. Off to work.\nTo the workshop, to wake up some stone.\nOff to my golems.\nTied on my apron and went to the workshop.\nWent to see how big a golem's nose should be.\nTo the stonecutter, to make some dust.\nHammer in one hand, chisel in the other. Off I went.\nOff to make something that will not fall over."
                            + "\nTo the workshop. The stone has had time to think, and so have I.\nOff to work. There's a face in every block."
                            + "\nTo my chisel. One wrong tap and it's gravel.\nOff to the workshop. I sneeze stone.\nTo work. Golems are easy to talk to. They never interrupt."
                            + "\nOff to the dust. My apron is more grey than apron.\nTo the workshop. I start with the feet. Everything needs feet."
                            + "\nOff to cut stone. I'll measure first. This time.\nTo my workshop, with an idea for a chin.");
            case CHILD -> Tr.s("screen.dynamicvillages.diary.w.job.child",
                    "Off to school.\nSchool time.\nWent to school.\nOff to learn something.\nSchool! I hope we do drawing.\nSchool! I know the way by heart.\nSchool! I hope it's a fun lesson.\nSchool today. I have a question ready."
                            + "\nSchool! I've sharpened my pencil three times.\nOff to school. I want to sit by the window.\nSchool! I learned a new word and I'm going to use it."
                            + "\nOff to school. I can count to a very high number now.\nSchool. I hope nobody asks me the hard one.\nOff to school! I drew on my hand so I don't forget."
                            + "\nSchool! I know the answer. I just need the question.\nOff to school. My shoes are too fast for me.\nSchool today. I'm going to be the quiet one. For a bit."
                            + "\nOff to learn things. My head still has room.");
            default -> Tr.s("screen.dynamicvillages.diary.w.job.other",
                    "Got to work.\nOff to work.\nStarted work.\nTime to work.\nOff to do my job.\nWent to work.\nSet off for work.\nWork to do. Off I went."
                            + "\nOff to work. My hands know what to do.\nTo work. A day needs a middle.\nOff to be useful.\nTo work, with a yawn and a good will."
                            + "\nOff to work. Let's see how it goes.\nTo my work. It isn't going to do itself.\nWork time. Sleeves up.\nOff to work, whistling something.");
        };
    }

    /** Going back to the job later in the day, in the job's own words; null for a job without its own. */
    @Nullable
    static String jobBack(Profession job) {
        return switch (job) {
            case CHILD -> Tr.s("screen.dynamicvillages.diary.w.back.child",
                    "Back to school.\nBack to class.\nSchool again!\nBack to my lessons.\nBack to learning things.\nBack to school. Where was I?"
                            + "\nMore school. I still have questions.\nBack to class, on my best behaviour.\nBack to school. It was still there.\nSchool again. My head has room for a bit more."
                            + "\nBack to school. I remembered one more question.\nBack to my seat.");
            case FARMER -> Tr.s("screen.dynamicvillages.diary.w.back.farmer",
                    "Back to the fields.\nBack among the crops.\nBack to the farm.\nBack to the furrows.\nBack out with the crops.\nBack to the crops.\nBack to the soil."
                            + "\nBack to the rows.\nBack to my green friends.\nMore weeds, more work.\nBack to getting my hands dirty.\nBack to the fields. They were still there."
                            + "\nBack to growing dinner.");
            case LUMBERJACK -> Tr.s("screen.dynamicvillages.diary.w.back.lumberjack",
                    "Back to the trees.\nBack to chopping.\nBack to the woods.\nAxe in hand again.\nMore trees to fell.\nBack to the timber.\nBack to swinging the axe."
                            + "\nBack to logs and splinters.\nBack to where the chips fly.\nBack to the axe. My arms had just forgotten.\nBack to looking for a good trunk."
                            + "\nBack to the bark and the sap.");
            case GUARD -> Tr.s("screen.dynamicvillages.diary.w.back.guard",
                    "Back to my post.\nBack on watch.\nBack on guard.\nBack to keeping watch.\nOn patrol again.\nBack to keeping us safe.\nBack to the watch."
                            + "\nBack to looking stern.\nBack to my rounds.\nSword straight, back to it.\nBack to keeping an eye open.\nWatch goes on, and so do I.");
            case ARCHER -> Tr.s("screen.dynamicvillages.diary.w.back.archer",
                    "Back on watch.\nBow back in hand.\nBack to my lookout.\nEyes on the horizon again.\nBack up on watch.\nBack to watching the fields.\nBow ready again."
                            + "\nBack to my post, bow and all.\nBack to watching what moves.\nBack to squinting into the distance.\nBack to counting shadows."
                            + "\nArrows ready, back on duty.");
            case CAPTAIN -> Tr.s("screen.dynamicvillages.diary.w.back.captain",
                    "Back to the guards.\nBack to leading the watch.\nBack to my guards.\nTime for one more round.\nBack to my post as captain.\nBack to keeping the guards sharp."
                            + "\nBack to my guards and my worries.\nBack to giving orders. Nice ones.\nBack to seeing that all is well.\nBack to being captain, chin up."
                            + "\nBack to duty.");
            case RANCHER -> Tr.s("screen.dynamicvillages.diary.w.back.rancher",
                    "Back to the animals.\nBack to the pens.\nBack with the herd.\nBack to the farm animals.\nBack to the herd.\nBack to feeding the animals."
                            + "\nBack to the hooves and the hay.\nBack to being followed about for food.\nBack to my friends at the pen.\nBack to the pens. Mind your step."
                            + "\nBack to the noise and the straw.");
            case COOK -> Tr.s("screen.dynamicvillages.diary.w.back.cook",
                    "Back to the kitchen.\nBack to cooking.\nBack at the stove.\nBack to the pots and pans.\nMore cooking to do.\nBack to the oven.\nBack to stirring pots."
                            + "\nBack to the kitchen. I missed the smell.\nBack to tasting things.\nBack to the stove, spoon in hand.\nBack to chopping and stirring."
                            + "\nBack to my pots. They get lonely.");
            case BLACKSMITH -> Tr.s("screen.dynamicvillages.diary.w.back.blacksmith",
                    "Back to the forge.\nBack at the anvil.\nThe forge again.\nBack to hammering.\nBack to the fire and iron.\nBack to the hammer.\nBack to the anvil and sparks."
                            + "\nBack to the heat.\nBack to bending iron.\nBack to making noise.\nBack to the soot.\nBack to teaching iron some manners.");
            case BUTCHER -> Tr.s("screen.dynamicvillages.diary.w.back.butcher",
                    "Back to the butchery.\nBack to the chopping block.\nBack to my knives.\nMore work at the butchery.\nBack to the cutting.\nBack to the butcher's block."
                            + "\nBack to the butchery, apron on.\nBack to the meat.\nBack to a steady hand and a sharp knife."
                            + "\nBack to chops and sausages.\nBack to my trade.");
            case MINER -> Tr.s("screen.dynamicvillages.diary.w.back.miner",
                    "Back down the mine.\nBack to digging.\nBack to the tunnels.\nPickaxe out again.\nBack into the dark.\nBack to the rock.\nBack underground."
                            + "\nBack to the stone. It waited.\nBack down. Mind your head.\nBack to where it's cool and dark.\nBack to knocking on rock."
                            + "\nBack to digging. There's more down there.");
            case BUILDER -> Tr.s("screen.dynamicvillages.diary.w.back.builder",
                    "Back to building.\nBack to the site.\nBack to the walls.\nMore blocks to place.\nBack to the scaffolding.\nBack to building things up."
                            + "\nBack to the plans.\nBack to one block and then another.\nBack to making it stand straight.\nBack to hammer and planks."
                            + "\nBack to the building. It didn't finish itself.\nBack to my tools.");
            case BARD -> Tr.s("screen.dynamicvillages.diary.w.back.bard",
                    "Back to my music.\nBack to practising.\nBack to my songs.\nA few more tunes.\nBack to the strings.\nBack to finding a tune."
                            + "\nBack to that one hard bit.\nBack to making some noise. The nice kind.\nBack to my tunes.\nBack to the music. Where was I? Ah, yes. La."
                            + "\nBack to humming for a living.\nBack to playing.");
            case CLERIC -> Tr.s("screen.dynamicvillages.diary.w.back.cleric",
                    "Back to looking after people.\nBack to my bottles.\nBack to the sick and sore.\nMore people to help.\nBack to tending folk.\nBack to my patients."
                            + "\nBack to warm words and herbs.\nBack to the clinking bottles.\nBack to seeing how everybody is.\nBack to my healing work."
                            + "\nBack to being gentle for a living.\nBack to work, with clean hands.");
            case DRUID -> Tr.s("screen.dynamicvillages.diary.w.back.druid",
                    "Back to the land.\nBack among the plants.\nBack to the green things.\nBack out in nature.\nBack to the trees and flowers.\nBack to tending the land."
                            + "\nBack to the moss and the mud.\nBack to where things grow.\nBack to the leaves. They had news.\nBack to my roots."
                            + "\nBack to helping the green along.\nBack to my green work, where I make sense.");
            case ENCHANTER -> Tr.s("screen.dynamicvillages.diary.w.back.enchanter",
                    "Back to enchanting.\nBack at the table.\nBack to my glowing books.\nMore magic to weave.\nBack to the lapis and books.\nBack to my spells on paper."
                            + "\nBack to the whispering books.\nBack to the strange letters.\nBack to blue fingers.\nBack to coaxing a bit of magic out."
                            + "\nBack to things that glow.");
            case TEACHER -> Tr.s("screen.dynamicvillages.diary.w.back.teacher",
                    "Back to class.\nBack to teaching.\nBack to the children.\nMore lessons to give.\nBack to the lessons.\nBack to the classroom."
                            + "\nBack to the big questions.\nBack to chalk and noise.\nBack to class. Settle down, me included.\nBack to explaining it one more time."
                            + "\nBack to my pupils.\nBack to school.");
            case TRADESMAN -> Tr.s("screen.dynamicvillages.diary.w.back.tradesman",
                    "Back to the shop.\nBack to trading.\nBack behind the counter.\nShop open again.\nBack to my customers.\nBack to the till."
                            + "\nBack to prices and good manners.\nBack to my wares.\nBack to smiling at people for a living.\nBack to the shop. Who's next?"
                            + "\nBack to business.\nBack to my shelves.");
            case MAGE -> Tr.s("screen.dynamicvillages.diary.w.back.mage",
                    "Back on watch, spells ready.\nBack on guard.\nBack to my watch.\nBack to keeping us safe.\nMagic ready, back on duty.\nBack to my post, robe and all."
                            + "\nBack to looking out and muttering.\nBack on duty. Stand clear.\nBack to being mysterious.\nBack to looking out for trouble."
                            + "\nBack to one eye open and one spell handy.\nOn duty again, sparks and all.");
            case RELIC_HUNTER -> Tr.s("screen.dynamicvillages.diary.w.back.relic_hunter",
                    "Back to the dig.\nBack down the pit.\nBack to brushing.\nBack to the old earth.\nMore soil to sift.\nBack to my finds."
                            + "\nBack to the dirt and the maybes.\nBack to the site.\nBack to tickling the ground.\nBack to the pit, knees and all."
                            + "\nBack to looking for yesterday.\nBack to my brush.");
            case CARTOGRAPHER -> Tr.s("screen.dynamicvillages.diary.w.back.cartographer",
                    "Back to my map.\nBack to the map table.\nBack to measuring.\nMore lines to draw.\nBack to the ink and paper.\nBack to counting steps."
                            + "\nBack to my lines.\nBack to the corner that isn't right yet.\nBack to pen and spyglass.\nBack to drawing the world smaller."
                            + "\nBack to north, south and the rest.");
            case SCULPTOR -> Tr.s("screen.dynamicvillages.diary.w.back.sculptor",
                    "Back to the workshop.\nBack to my chisel.\nBack to the dust.\nMore stone to cut.\nBack to my golems.\nBack to hammer and chisel."
                            + "\nBack to the stone and its secrets.\nBack to noses and chins.\nBack to tapping, gently.\nBack to sneezing dust."
                            + "\nBack to my workshop, chisel first.\nBack to making something out of something hard.");
            default -> null;
        };
    }

    // ---------------------------------------------------------------------
    // People
    // ---------------------------------------------------------------------

    static W friend(String name) {
        return new W(Tr.s("screen.dynamicvillages.diary.w.friend",
                "Chatted with %1$s again. Always good to see them.\nAnother good talk with %1$s.\n%1$s and I caught up again.\nGood to see %1$s again.\n%1$s and I talked. My good friend.\nTime with %1$s, as usual.\n%1$s and I had our usual chat.\nAlways nice, a chat with %1$s.\nSaw %1$s again. Always a pleasure."
                        + "\n%1$s and I talked. It never gets old.\nA chat with %1$s. We could finish each other's sentences.\nTalked with %1$s. Some people you just like."
                        + "\n%1$s again. My day needed that.\nGood old %1$s. We talked a while.\nTalked with %1$s. We always find something."
                        + "\nTalked things over with %1$s. I trust that head more than mine.\n%1$s and I talked about the same things as always. I like the same things."
                        + "\nHad a talk with my friend %1$s.\n%1$s and I hardly need words any more. We used some anyway.", name),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.friend.chatty",
                        "Talked %1$s's ear off again!\n%1$s and I talked again. I could have gone on for ages!\nMy favourite person to talk to: %1$s!\n%1$s again! The day's better already!\nAnother chat with %1$s. Not long enough!\n%1$s! We never run out of things to say!"
                        + "\n%1$s and me! If you hear laughing, that's us!\nTold %1$s everything! Twice!\n%1$s again! We start in the middle now, we know the beginnings."
                        + "\nTalked with %1$s! We interrupt each other all the time. It's wonderful.\nAnother good talk with %1$s! We solved nothing!", name),
                Tr.s("screen.dynamicvillages.diary.w.friend.quiet",
                        "A chat with %1$s. One of the few I like talking to.\nTalked with %1$s. Easy company.\n%1$s again. I don't mind.\n%1$s gets me. Nice chat.\nTalked a little with %1$s. Good.\nA few words with %1$s. It never needs more."
                        + "\n%1$s and I talked. It's easy, with some people.\nTalked with %1$s. I even said something first.\nA chat with %1$s. I don't have to be anybody else for that."
                        + "\n%1$s again. With some people silence is part of the talk.\nI say more to %1$s than to most. Still not much.", name),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.friend.child",
                        "Talked with %1$s again!\n%1$s is my best friend!\n%1$s and I have so much to talk about!\n%1$s can keep a secret. I think."
                        + "\n%1$s and I have a secret handshake. In my head.\nI told %1$s a joke! I laughed the most.\n%1$s is my friend and I am %1$s's friend!"
                        + "\nTalked with %1$s! We're going to be friends until we're a hundred!\nMe and %1$s talked about everything!", name));
    }

    static W talked(String name) {
        return new W(Tr.s("screen.dynamicvillages.diary.w.talked",
                "Chatted with %1$s.\nHad a word with %1$s.\nStopped to talk with %1$s.\nA quick chat with %1$s.\nPassed the time with %1$s.\nTalked a while with %1$s.\nA chat with %1$s. It did me good.\nSaid hello to %1$s.\nA few words with %1$s.\nRan into %1$s. We talked.\nTalked with %1$s about this and that.\nHad a chat with %1$s. Good company.\nBumped into %1$s and stopped to chat.\n%1$s and I stopped for a chat."
                        + "\n%1$s and I had a word.\nTalked with %1$s. It passed the time nicely.\nChatted with %1$s about nothing much. The best sort of chat."
                        + "\nTalked with %1$s. I'd forgotten half of it by the end.\n%1$s and I put the world to rights."
                        + "\nHad a talk with %1$s. It was a good one.\n%1$s and I had a bit of a chinwag.\nTraded news with %1$s.\nTalked with %1$s. The words came easily."
                        + "\nA chat with %1$s, and then on with the day.\nTalked with %1$s about whatever came along.", name),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.talked.chatty",
                        "Talked %1$s's ear off!\nCouldn't stop chatting with %1$s!\nA chat with %1$s! Just what I wanted!\nHad a talk with %1$s. I could have gone on!\n%1$s and I talked and talked!\nTold %1$s a thing or two!\n%1$s and I had SO much to say!"
                        + "\n%1$s and I got talking. You know how I am.\nChatted with %1$s! I had three stories ready and told four.\nTalked with %1$s! I only stopped to breathe."
                        + "\nA good natter with %1$s!\nA word with %1$s! It turned into a lot of words!\nI was only going to say hello to %1$s. Ha!", name),
                Tr.s("screen.dynamicvillages.diary.w.talked.quiet",
                        "A short chat with %1$s. Enough for today.\nSaid a few words to %1$s.\n%1$s talked, I listened.\nA few quiet words with %1$s.\nNodded along with %1$s.\nA chat with %1$s. A short one.\n%1$s said hello. I said hello back."
                        + "\nTalked with %1$s. More nods than words.\n%1$s and I had a few words. The right number.\nTalked with %1$s. It went better than I feared."
                        + "\nSaid hello to %1$s and a bit more.\n%1$s and I talked a little. The gaps were nice, too.\nHad a word with %1$s. One or two of them were mine.", name),
                Tr.s("screen.dynamicvillages.diary.w.talked.quick",
                        "A quick word with %1$s.\nSaid hi to %1$s. On we go.\nQuick chat with %1$s. Moving on.\nTwo words with %1$s, then off."
                        + "\nChatted with %1$s. Short and to the point.\n%1$s and I had a word. A fast one.\nA fast word with %1$s.\nTalked with %1$s, the short version."
                        + "\nSaid what I had to say to %1$s. Done.", name),
                null,
                Tr.s("screen.dynamicvillages.diary.w.talked.child",
                        "Talked with %1$s.\nHad a chat with %1$s.\nTold %1$s what I think.\n%1$s is nice to talk to.\n%1$s talked to me!"
                        + "\n%1$s and I talked! I did most of it.\nI asked %1$s a lot of questions!\nI told %1$s about my dream!\nTalked with %1$s. I used a long word!"
                        + "\nI talked with %1$s like I'm big!\nI talked with %1$s. I forgot what about.", name));
    }

    static W met(String name) {
        return new W(Tr.s("screen.dynamicvillages.diary.w.met",
                "First real talk with %1$s. Seems nice.\nHad my first proper chat with %1$s.\nGot talking with %1$s for the first time.\nGot to know %1$s a little.\nFirst real chat with %1$s.\n%1$s and I finally had a chat.\nTalked with %1$s. I'd like to do that more often.\nFirst real talk with %1$s. We'll see.\nI never really talked with %1$s before. Now I have.\nGot talking to %1$s. Seems kind."
                        + "\nTalked with %1$s properly for once. High time.\nSo that's %1$s. We had a good first talk.\nI knew the face. Now I know %1$s a bit, too."
                        + "\nFirst real talk with %1$s. I asked the wrong questions, I think. It went well anyway.\nUntil now %1$s and I never got past hello. That has changed."
                        + "\nHad a first chat with %1$s. I hope I made sense.\nA first talk with %1$s. One more person to say hello to.\nGot talking with %1$s. Funny that we never did that before."
                        + "\nFirst proper words with %1$s. I'd say we got on.\n%1$s is no stranger to me any more.", name),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.met.chatty",
                        "First real talk with %1$s! We'll be good friends, I can tell.\nFinally a chat with %1$s! About time!\nGot talking with %1$s. Lovely! I had a hundred questions.\n%1$s and I had our first good chat!\nNew friend, I hope: %1$s!\nI never really talked with %1$s before. What was I waiting for?"
                        + "\nFirst talk with %1$s! I wanted to say everything at once!\n%1$s and I had never really talked! We've got so much to make up for!"
                        + "\nA new pair of ears! First real talk with %1$s!\nMet %1$s properly at last! I like them already!", name),
                Tr.s("screen.dynamicvillages.diary.w.met.quiet",
                        "First words with %1$s. That went all right.\nA first chat with %1$s. A short one.\nTalked with %1$s for once. Not bad.\n%1$s and I said a few words. A start.\nFirst real talk with %1$s. I kept it short."
                        + "\nFirst talk with %1$s. I'd been practising in my head.\n%1$s and I talked. I found the first word, that's the hard one."
                        + "\nA first chat with %1$s. I didn't run away.\nGot talking with %1$s. It took me long enough.\nFirst words with %1$s. There may be more, one day.", name),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.met.child",
                        "I talked with %1$s for the first time!\n%1$s is nice! I want to be friends.\nI said hello to %1$s all by myself!"
                        + "\nI talked to %1$s! I was only a bit shy.\nMe and %1$s talked for the first time! Are we friends now?\nI know %1$s now! And %1$s knows me!"
                        + "\n%1$s talked with me! We never did that before!", name));
    }

    static W met2(String a, String b) {
        return new W(Tr.s("screen.dynamicvillages.diary.w.met2",
                "First real talks with %1$s and %2$s. Both seem nice.\nTwo first chats: %1$s and %2$s.\nTalked with %1$s and %2$s for the first time.\nGot to know %1$s and %2$s a little.\n%1$s and %2$s: two people I know better now."
                        + "\n%1$s and %2$s. Two people I'd only ever nodded to.\nFirst chats with %1$s and with %2$s. I'm getting around.\nGot talking with %1$s, and with %2$s as well. High time."
                        + "\n%1$s and %2$s: I can put a voice to the face now.\nA first talk with %1$s, and one with %2$s. That went well twice.", a, b),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.met2.chatty", "First chats with %1$s and %2$s! I'll have so many friends!\n%1$s and %2$s! Two first talks, and I could have had ten!"
                        + "\n%1$s and %2$s! Where have we all been hiding?\nFirst talks with %1$s and %2$s! Now I know who to visit!\nTwo new people to talk to! %1$s and %2$s!", a, b),
                Tr.s("screen.dynamicvillages.diary.w.met2.quiet", "First words with %1$s and %2$s. That's a lot for one day.\n%1$s and %2$s. Two first chats. Enough."
                        + "\n%1$s and %2$s. I was brave twice.\nA first chat with %1$s, and one with %2$s. I need to lie down.", a, b),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.met2.child", "I talked with %1$s and %2$s for the first time!\n%1$s and %2$s are nice! I hope we'll be friends!"
                        + "\n%1$s and %2$s! That's two new friends! Maybe!\nI talked with %1$s, and with %2$s, and I wasn't shy at all! Nearly.", a, b));
    }

    static W met3(String a, String b) {
        return new W(Tr.s("screen.dynamicvillages.diary.w.met3",
                "First real talks with %1$s, %2$s and more.\nSo many first chats: %1$s, %2$s and others.\nA day of first chats: %1$s, %2$s and more.\nGot talking with %1$s, %2$s and a few others."
                        + "\n%1$s, %2$s, others: I put a lot of names to faces.\nFirst chats with %1$s, %2$s and more. I hope I remember all of it."
                        + "\nGot to know %1$s, %2$s and some others. A village is full of people.\nI said more first hellos than I can count: %1$s, %2$s and more.", a, b),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.met3.chatty", "First chats with so many people! %1$s, %2$s and more!\nI'm getting to know everybody! %1$s, %2$s, everyone!"
                        + "\n%1$s! %2$s! And more! So many new people who don't know my stories yet!\nFirst talks all over the place! %1$s, %2$s and more!", a, b),
                Tr.s("screen.dynamicvillages.diary.w.met3.quiet", "So many first chats: %1$s, %2$s and more. Tiring.\n%1$s, %2$s, others. A lot of first words for one day."
                        + "\nFirst chats with %1$s, %2$s and more. I'm good for a month now.\n%1$s, %2$s and more. I ran out of things to say halfway.", a, b),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.met3.child", "I talked with %1$s, %2$s and lots more for the first time!\nSo many people to know: %1$s, %2$s and more!"
                        + "\n%1$s and %2$s and more! I said my name so many times!\nI know so many people now! %1$s, %2$s and more!", a, b));
    }

    static W chat2(String a, String b) {
        return new W(Tr.s("screen.dynamicvillages.diary.w.chat2",
                "Chatted with %1$s, then %2$s.\nTalked with %1$s and %2$s.\nA word with %1$s, then one with %2$s.\nCaught up with %1$s and %2$s.\nSaw %1$s and %2$s. Good chats."
                        + "\n%1$s and %2$s: two chats, two stories.\nHad a word with %1$s and one with %2$s.\nTalked with %1$s, and later with %2$s."
                        + "\n%1$s first, then %2$s. Good company, both of them.\nPassed the time with %1$s, then with %2$s.", a, b),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.chat2.chatty", "Chatted with %1$s, then %2$s. What a day for talking!\n%1$s, then %2$s! So much to say!"
                        + "\nTalked with %1$s AND %2$s! My ears are happy!\n%1$s, then %2$s! I told them both the same story. It got better."
                        + "\nTwo good chats: %1$s and %2$s! I had room for a third!", a, b),
                Tr.s("screen.dynamicvillages.diary.w.chat2.quiet", "Talked with %1$s and %2$s. That's plenty.\n%1$s, then %2$s. Enough talking for one day."
                        + "\nA few words with %1$s, a few with %2$s. I'm all out of words.\n%1$s and %2$s. I've used up my talking.\nTalked with %1$s and with %2$s. Both were kind about it.", a, b),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.chat2.child", "Talked with %1$s and %2$s!\nFirst %1$s, then %2$s! I talked a lot!"
                        + "\nI talked with %1$s, and then with %2$s, too!\n%1$s and %2$s both talked to me!\nTwo chats! %1$s and %2$s!", a, b));
    }

    static W chat3(String a, String b) {
        return new W(Tr.s("screen.dynamicvillages.diary.w.chat3",
                "Chatted with %1$s, %2$s and others.\nTalked with %1$s, %2$s and a few more.\nA busy day for chats: %1$s, %2$s and more.\nCaught up with %1$s, %2$s and others."
                        + "\nStopped to talk with %1$s, %2$s and more.\nA lot of talking today: %1$s, %2$s and more.\nA lot of chats: %1$s, %2$s and then some."
                        + "\nA word here, a word there: %1$s, %2$s and more.\nHad a word with %1$s, with %2$s, and with somebody else, too.", a, b),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.chat3.chatty", "Talked with everyone: %1$s, %2$s and more!\nChats with %1$s, %2$s, everybody!"
                        + "\n%1$s, %2$s and more! I've never been so happy to be hoarse!\nSo many chats! %1$s, %2$s, and I'm still not done!"
                        + "\n%1$s! %2$s! And more! What a good bit of talking!", a, b),
                Tr.s("screen.dynamicvillages.diary.w.chat3.quiet", "Too much talking today: %1$s, %2$s and more.\n%1$s, %2$s, others. I need some quiet."
                        + "\n%1$s, %2$s, and then some. I nodded until my neck hurt.\n%1$s, %2$s and more. People are nice. They are also many.", a, b),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.chat3.child", "Talked with %1$s, %2$s and lots more!\n%1$s, %2$s and more! I know so many people!"
                        + "\n%1$s and %2$s and more! I talked so much my mouth is tired!\nI talked with %1$s and %2$s and more! I'm out of breath!", a, b));
    }

    // ---------------------------------------------------------------------
    // Evening choices, with the brain's real reason
    // ---------------------------------------------------------------------

    static String chosePlaying() {
        return Tr.s("screen.dynamicvillages.diary.w.chose.playing",
                "Played at the tavern tonight. I think they liked it.\nPlayed for the tavern tonight.\nMy music filled the tavern tonight.\nPlayed my songs at the tavern.\nI hope somebody hums my tune tomorrow.\nAn evening of music at the tavern.\nAn evening at the tavern, with me playing. What a night.\nPlayed at the tavern. My fingers know the way by now.\nSongs at the tavern tonight.\nOff to the tavern, instrument under my arm.\nTonight I gave the tavern my best tune."
                        + "\nMusic at the tavern tonight. That's what my hands are for.\nPlayed at the tavern. My heart keeps the beat.\nAn evening of playing at the tavern. I'd do it for nothing. Don't tell them."
                        + "\nThe tavern had my songs tonight.\nTavern tonight, and I brought the music.\nPlayed at the tavern. I gave the slow song to whoever needed it.");
    }

    static String choseChild() {
        return Tr.s("screen.dynamicvillages.diary.w.chose.child",
                "Stayed home tonight.\nHome for the evening.\nAn evening at home. Bedtime soon.\nHome tonight. That's the rule for small people.\nStayed in tonight. I'm not even tired!\nHome tonight. When I'm big I'll go to the tavern.\nIn tonight, and then to bed.\nStayed in. I wonder what the grown ups do."
                        + "\nHome. Grown ups get to stay up. It isn't fair.\nHome for the evening. My toys missed me.\nStayed home. I practised staying up late. I'm good at it."
                        + "\nHome tonight. I built something out of nothing. It's a ship.\nIn for the evening. I asked if I could stay up. I asked myself. I said yes."
                        + "\nHome. Tomorrow I'm going to be a whole day older.");
    }

    static W choseEarly() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.chose.early",
                "Early night for me. I'm worn out.\nAn early night. I need the rest.\nStraight home for an early night.\nEarly to bed tonight.\nToo tired for anything. Early night.\nI could hardly keep my eyes open. Home to bed.\nNo evening out for me tonight. Sleep.\nYawned my way home.\nBed, and no arguments tonight."
                        + "\nEarly night. My yawns had yawns.\nI'm done for today. Early night.\nAn early night. Whatever I'm missing, I'll miss it asleep."
                        + "\nToo tired to be good company. Early night.\nMy legs voted for an early night. I didn't argue.\nEarly night. I was asleep on my feet."
                        + "\nNothing could keep me up tonight. I didn't let it try."),
                Tr.s("screen.dynamicvillages.diary.w.chose.early.hard", "Early night. Big day tomorrow.\nEarly to bed. I want to be fresh for work.\nEarly night. Up early again tomorrow."
                        + "\nEarly night. A good day starts the evening before.\nAn early night. My tools won't mind either.\nEarly to sleep. I've got things to do tomorrow."),
                Tr.s("screen.dynamicvillages.diary.w.chose.early.easy", "Early night. Bed is the best place.\nEarly to bed. Lovely.\nAn early night. Bliss."
                        + "\nEarly night. I'd been looking forward to it since I got up.\nAn early night. If only every day ended this early."
                        + "\nEarly to sleep, and in no hurry to be up again."),
                null, null, null, null, null);
    }

    static String choseUnreachable(String plan) {
        return Tr.s("screen.dynamicvillages.diary.w.chose.unreachable",
                "I couldn't get where I wanted tonight, so: %1$s.\nThe way was blocked tonight. %1$s it was.\nMy first choice was out of reach. I settled for %1$s.\nI know where I'd like to be, just not how to get there. So: %1$s.\nNo way through tonight, so I settled for %1$s.\nThere was no path to where I wanted to go. %1$s, then."
                        + "\nI looked for a way to where I wanted to be, and ended up with this: %1$s.\nSome evenings pick you. I couldn't get where I wanted, so %1$s."
                        + "", plan);
    }

    static String choseFullHome(String place) {
        return Tr.s("screen.dynamicvillages.diary.w.chose.full_home",
                "%1$s was packed, so I stayed home.\n%1$s was full tonight. Home it is.\nNo room at %1$s. Stayed in.\n%1$s was too busy. Home, then.\nNot a seat left at %1$s tonight. Home, then.\n%1$s had no place for me tonight. Home has one."
                        + "\nThe evening at %1$s was full without me. I turned my toes towards home.\nToo late for %1$s tonight. Well, home is nice, too."
                        + "\nThey had enough company at %1$s. Home, then, and no hard feelings.", place);
    }

    static String choseFull(String place, String plan) {
        return Tr.s("screen.dynamicvillages.diary.w.chose.full",
                "%1$s was packed, so I went to %2$s.\n%1$s was full tonight. Off to %2$s instead.\nNo room at %1$s. Tried %2$s.\n%1$s was too busy, so %2$s it was.\nNot a seat left at %1$s. I went to %2$s.\n%1$s had no place for me tonight. %2$s, then."
                        + "\nNo space for me at %1$s, so I tried %2$s.\nThe evening at %1$s was full without me. %2$s, then.\nToo late for %1$s. %2$s it is."
                        + "\nThey had enough company at %1$s. I made it %2$s.", place, plan);
    }

    /** The evening was over and it had not been at the place it chose (on the way, no way in, or no room left there). */
    static String choseMissed(String place) {
        return Tr.s("screen.dynamicvillages.diary.w.chose.missed",
                "%1$s, I'd said this evening. It didn't happen.\nI meant it to be %1$s. Not tonight, in the end.\nIt wasn't %1$s after all.\n%1$s will have to wait for another night.\nI had my mind on %1$s tonight, but it wasn't to be."
                        + "\nI'd set my heart on %1$s tonight. Another time.\n%1$s tonight, I thought. The evening thought otherwise.\n%1$s tonight? That's what I thought, too."
                        + "\nThe plan was %1$s. Plans are only plans.", place);
    }

    /** The same for a visit: also when it knocked and nobody opened. */
    static String choseMissedVisit() {
        return Tr.s("screen.dynamicvillages.diary.w.chose.missed_visit",
                "I wanted to see a neighbour tonight. It didn't happen.\nI meant to go visiting. Not tonight, in the end.\nNo visit for me after all.\nMy visit will have to wait for another night.\nA visit was the plan. It stayed a plan.\nI had a visit in mind tonight, but it wasn't to be."
                        + "\nI'd planned a visit. My evening had other ideas.\nI never got round to that visit.\nI was going to drop in on somebody. Another time."
                        + "\nSomebody nearly had a guest tonight.\nI thought about a visit. Thinking is as far as I got.");
    }

    /** The same for a bard who meant to play at the tavern. */
    static String choseMissedPlaying() {
        return Tr.s("screen.dynamicvillages.diary.w.chose.missed_playing",
                "I wanted to play at the tavern tonight. It didn't happen.\nI meant to play tonight. It never came to that.\nNo music from me at the tavern after all.\nMy songs will have to wait for another night.\nAn evening of music was the plan. It stayed a plan.\nI had my songs ready tonight, but it wasn't to be."
                        + "\nThe tavern had to do without my songs.\nI'd tuned up for tonight. Another time.\nA song in my head, and that's where it stayed.");
    }

    /** ... and where it was that evening after all. */
    static String choseInstead(String place) {
        return Tr.s("screen.dynamicvillages.diary.w.chose.instead",
                "It ended up being %1$s instead.\nThe evening had its own idea: %1$s.\nSo I tried %1$s.\nI made do with %1$s."
                        + "\nIn the end it was %1$s.\nIt turned out to be %1$s.\n%1$s it was, then.", place);
    }

    // What it means to do tonight, until it is there (honest diary round 2): nothing here has happened yet.

    static W goingTavern() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.going.tavern",
                "The tavern tonight, I think.\nI feel like the tavern tonight.\nMy plan for tonight: the tavern.\nI'd like to sit in the tavern tonight.\nThinking of the tavern this evening.\nThe tavern tonight, if my feet agree.\nI want to be at the tavern tonight."
                        + "\nI can hear the tavern in my head already.\nTonight I want a drink and a seat, in that order. The tavern, then."
                        + "\nI've made up my mind: the tavern tonight.\nIf nothing gets in the way, I'll be at the tavern tonight.\nThe tavern has been on my mind."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.going.tavern.chatty",
                        "The tavern tonight! I need people.\nI can't wait to get to the tavern!\nTavern tonight, I hope! I've things to say."),
                Tr.s("screen.dynamicvillages.diary.w.going.tavern.quiet",
                        "The tavern tonight, maybe. Not too long.\nI might look in at the tavern. Just for a bit.\nThe tavern tonight, if it isn't too loud."),
                null, null, null);
    }

    static String goingTavernNight() {
        return Tr.s("screen.dynamicvillages.diary.w.going.tavern_night",
                "It's tavern night! I want to go.\nTavern night. I don't want to miss it.\nTavern night tonight! I know where I want to be.\nTavern night! I've been looking forward to it.\nTonight is tavern night. That settles my plans."
                        + "\nTavern night! I can hardly keep still.\nIt's tavern night, and I mean to be there.\nTavern night. If anybody asks, I'm busy.");
    }

    static W goingLibrary() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.going.library",
                "The library tonight, I think.\nI feel like a book tonight.\nI'd like to read a little at the library tonight.\nMy plan for tonight: a good book.\nThinking of the library this evening.\nSome reading tonight would be nice."
                        + "\nI've got a book in mind for tonight. The library should have it.\nThe library tonight, if nothing comes up.\nI want to turn some pages tonight."),
                null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.going.library.quiet",
                        "The library tonight, I hope. I could use the quiet.\nBooks tonight, and no talking. That's the plan."),
                null, null, null);
    }

    static W goingVisit() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.going.visit",
                "I'd like to see a neighbour tonight.\nThinking of a visit tonight.\nI feel like knocking on a neighbour's door tonight.\nA visit to a neighbour tonight, I think.\nMaybe I'll look in on a neighbour tonight.\nMy plan for tonight: a visit."
                        + "\nI'd like to sit in somebody else's kitchen tonight.\nA visit would be nice tonight. I wonder who's home.\nTonight I'd like to see a neighbour."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.going.visit.chatty",
                        "I want to go visiting tonight! I've so much to say.\nWho shall I visit tonight? I can't wait!"),
                null, null, null, null);
    }

    static String goingPlaying() {
        return Tr.s("screen.dynamicvillages.diary.w.going.playing",
                "I want to play at the tavern tonight.\nMy songs are ready for the tavern tonight.\nI hope they like my songs tonight.\nTonight I'd like to make some music at the tavern.\nMusic at the tavern tonight, if all goes well.\nI know what I want to play at the tavern tonight.");
    }

    static W goingHome() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.going.home",
                "Home tonight, I think.\nI feel like a night in.\nI'll stay in tonight.\nHome for me this evening.\nNo plans for tonight but home.\nI don't want to go out tonight."
                        + "\nHome tonight. My mind's made up.\nI'd like nothing better than an evening in.\nTonight I want my own four walls."
                        + "\nI'm not going out tonight. Nobody can make me."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.going.home.chatty",
                        "Home tonight, I think. Even I need a rest.\nI'll stay in tonight. My stories can wait."),
                Tr.s("screen.dynamicvillages.diary.w.going.home.quiet",
                        "Home tonight. I look forward to the quiet.\nI'll stay in tonight. Good."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.going.home.child",
                        "I have to go home now. I'm not tired!\nHome tonight. I want to stay up late!\nHome now. Bedtime soon, they'll say."));
    }

    static String goingNoHome() {
        return Tr.s("screen.dynamicvillages.diary.w.going.no_home",
                "No plans for tonight.\nI don't want to go out tonight.\nNothing planned for this evening.\nNo tavern for me tonight, I think.");
    }

    static String goingUnreachable(String plan) {
        return Tr.s("screen.dynamicvillages.diary.w.going.unreachable",
                "I can't get where I wanted tonight. I'll settle for %1$s.\nMy first choice is out of reach tonight. %1$s, then.\nThere's no path to where I wanted to go. I'll make it %1$s.\nNo way through to where I'd like to be. So: %1$s.", plan);
    }

    static String goingFull(String place, String plan) {
        return Tr.s("screen.dynamicvillages.diary.w.going.full",
                "%1$s is full tonight. I'll make it %2$s.\nNo room at %1$s tonight. %2$s, then.\nNot a seat left for me at %1$s tonight. So: %2$s.\n%1$s has no place for me tonight. I'll settle for %2$s.", place, plan);
    }

    /** An evening in for somebody who may have no home to spend it in. */
    static String choseNoHome() {
        return Tr.s("screen.dynamicvillages.diary.w.chose.no_home",
                "No evening out for me tonight.\nAn evening with no plans at all.\nI kept to myself tonight.\nNothing planned tonight.\nGoing out wasn't for me tonight.\nAn evening of doing nothing much.\nNot out tonight. I didn't feel like it.\nA slow evening. I went nowhere special.\nNo tavern, no visits. Just a quiet evening.\nI let the evening go by."
                        + "\nAn evening like a long breath out.\nI watched the evening turn into night.\nNowhere I had to be tonight."
                        + "\nKept things simple tonight.\nAn evening off from everything.\nI didn't go anywhere tonight. The evening came to me."
                        + "\nAn evening without any plans, start to finish.\nToo tired for company, too awake for sleep.\nI counted my thoughts tonight. There weren't many."
                        + "\nTonight I let the others have the fun.");
    }

    static W choseHomebody() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.chose.homebody",
                "Home tonight. I think I'll make a habit of it.\nHome tonight. I like it there.\nA night in. My kind of week.\nHome. It suits me.\nHome. Out there can wait.\nAn evening between my own four walls.\nI feel like staying in these days. It's nice.\nHome tonight. I'm in a stay at home sort of mood."
                        + "\nHome. I'm on good terms with my chair these days.\nHome tonight. The world can come to me.\nA night in. I could get good at this."
                        + "\nHome. My slippers and I are in a good patch.\nStayed in. I've got nothing against going out. I just don't.\nHome tonight. I like hearing my own floor creak."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.chose.homebody.chatty", "Stayed in. Not in the mood for people this week.\nHome. Even I need a rest from talking.\nHome tonight. I'll go out soon, I promise myself.\nIn tonight. I talked to the furniture."
                        + "\nHome. I'm saving up my words for next week.\nA night in. I had a good long talk with myself."),
                Tr.s("screen.dynamicvillages.diary.w.chose.homebody.quiet", "Stayed in. I like my own company.\nHome tonight. Perfect.\nA night at home. Lovely and quiet.\nHome. The best company I know.\nIn tonight. The door stays shut."
                        + "\nHome. No need to be anybody tonight.\nAn evening in. I could get used to so much quiet."),
                null, null, null);
    }

    static W choseFavTavern() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.chose.fav_tavern",
                "Off to the tavern, my kind of place.\nThe tavern, of course. My spot.\nWhere else? The tavern.\nThe tavern. My kind of evening.\nThe tavern, before any other place.\nTavern tonight. As if I'd go anywhere else.\nThe tavern keeps a stool warm for me.\nMy feet know the way to the tavern.\nAt the tavern, where I belong.\nAn evening at my tavern."
                        + "\nThe tavern. The warmest place I know.\nTavern, of course. I don't know why I even think about it.\nTo the tavern. Some habits are good ones."
                        + "\nThe tavern. I only have to think of it and my feet go.\nAn evening at my favourite place, the tavern.\nI had other plans. Then I remembered the tavern."
                        + "\nThe tavern. If you're looking for me, look there.\nThe tavern. I'd move in if they let me.\nTo my tavern. It isn't mine, but tell that to my heart."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.chose.fav_tavern.chatty", "The tavern. It's my place!\nTavern! Everyone knows me there.\nThe tavern! I hope it's loud in there!\nMy tavern, my people!\nOff to the tavern. They'd miss me otherwise!\nThe tavern! I want to know everybody's story there!"
                        + "\nThe tavern! Half my best stories began there!\nTavern! I had a story ready before I was through the door!\nTo the tavern, where nobody ever says I talk too much! Hardly ever."),
                Tr.s("screen.dynamicvillages.diary.w.chose.fav_tavern.quiet", "The tavern, a drink, and no speeches. That's all I need.\nThe tavern. They know to leave me be.\nA tavern evening. I sit, I sip, I listen.\nThe tavern. I like the noise when I'm not in it."
                        + "\nThe tavern. I like to be alone among people.\nTo the tavern. A corner, a mug, no questions.\nThe tavern. You can be quiet there, and nobody minds."),
                null, null, null);
    }

    static String choseFavLibrary() {
        return Tr.s("screen.dynamicvillages.diary.w.chose.fav_library",
                "The library, my favourite. I needed quiet.\nOff to the library. I can smell the paper from here.\nMy evening is a library evening.\nThe library. My happy place.\nA book and the library. My kind of evening.\nThe library tonight. I've a chapter to finish.\nBack among the books, where I like it best.\nMy evening belongs to the library.\nThe shelves were waiting for me."
                        + "\nThe library. I know which shelf I'm going to.\nTo the library. The books and I go back a long way.\nThe library. So many books, so few evenings."
                        + "\nOff to the library. I'd like a book with a good ending.\nThe library, my favourite place under any roof.\nTo the library. I promised a book I'd come back.");
    }

    static String choseFavVisit() {
        return Tr.s("screen.dynamicvillages.diary.w.chose.fav_visit",
                "Went visiting, as I like to.\nVisiting neighbours. My favourite kind of evening.\nOut visiting. That's how I like my evenings.\nPopped round to a neighbour's. I like to.\nKnocked on a neighbour's door. My favourite sound.\nMy evenings are for visiting.\nOff to see how the neighbours are.\nA visit tonight. I like other people's kitchens.\nI'd rather visit than sit at home."
                        + "\nA visit tonight. Other people's homes are full of surprises.\nOff to a neighbour's. That's my kind of evening.\nVisiting. It's the best thing about having neighbours."
                        + "\nTo a neighbour's. I knock three times, then they know it's me.\nA visit, my favourite way to end a day.\nAn evening on somebody else's doorstep. I love it.");
    }

    static String choseFavHome() {
        return Tr.s("screen.dynamicvillages.diary.w.chose.fav_home",
                "A night at home. My favourite kind.\nHome, my favourite place.\nHome. Nowhere better.\nA cosy night in, as I like it.\nMy own roof, my own rules. Home.\nStraight home. Best evening there is.\nHome tonight, by choice.\nI like my evenings at home.\nHome, and nobody to please."
                        + "\nHome. I've been looking forward to it since breakfast.\nHome for the evening. I've got everything I want there."
                        + "\nMy favourite place has a door, and I'm behind it.\nHome tonight. I couldn't think of anywhere nicer.\nHome, where the evenings are long and soft."
                        + "\nA night in, just as I like it.");
    }

    static String choseTavernNight() {
        return Tr.s("screen.dynamicvillages.diary.w.chose.tavern_night",
                "Tavern night! I've been waiting for it.\nTavern night. That's the night to go.\nIt's tavern night! Off I went.\nTavern night. Couldn't miss it.\nTavern night! Of course I went.\nTavern night, so the tavern it was.\nTavern night. No other plan stood a chance.\nTavern night, the best one of the week."
                        + "\nTavern night. My feet knew before I did.\nIt's tavern night, and I'm not made of stone.\nTavern night! I'd have dropped anything for it."
                        + "\nTavern night. The week has earned it.\nTavern night, and I put on my good face.\nIt's tavern night, so I went. Easy."
                        + "\nTavern night. I'd have gone in my socks.\nTavern night. A village that drinks together stays together.\nTavern night. I practised saying cheers on the way."
                        + "\nOf all the nights in the week, I like this one: tavern night.\nTavern night. Work can wait until tomorrow.");
    }

    static String choseQuietNight() {
        return Tr.s("screen.dynamicvillages.diary.w.chose.quiet_night",
                "It's the quiet night of the week, so I stayed in.\nNothing on tonight. Home it was.\nA night for staying in. So I did.\nSome nights are made for home. This is one.\nA slow evening. Home was the place for it.\nThe quiet night of the week. I like it.\nNot a night for going out. Home, then.\nA calm night. Stayed in."
                        + "\nA quiet night. The whole week needs one of those.\nQuiet night. Home, and an early yawn.\nIt's the night for doing nothing. I like nothing."
                        + "\nA soft, slow night. I stayed in.\nQuiet night of the week. Even my shoes had the evening off.\nNothing on, nowhere to be. Home.");
    }

    static W choseTavern() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.chose.tavern",
                "Felt like the tavern tonight.\nFancied the tavern tonight.\nThe tavern, for the evening.\nOff to the tavern tonight.\nA drink at the tavern, why not.\nI ended up at the tavern tonight.\nTonight called for a drink.\nThe tavern looked warm, so in I went.\nTavern tonight. It beats my own chair."
                        + "\nThe tavern tonight. I felt like it.\nOff to the tavern. I had a thirst and a free evening."
                        + "\nTo the tavern tonight. I'll see who's there.\nThought I'd let the tavern cheer me up. Not that I needed it."
                        + "\nAn evening at the tavern. I even combed my hair.\nI heard the tavern calling. It sounds a lot like my stomach."
                        + "\nThe tavern tonight. One drink, or two. We'll see."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.chose.tavern.chatty", "Felt like company. Off to the tavern!\nTavern! I need people tonight.\nThe tavern, where all the talk is!\nTavern tonight! I've things to say.\nThe tavern was calling. How could I not go?"
                        + "\nOff to the tavern! I've got a story that needs a table!\nThe tavern! Somebody there is waiting for my advice. They don't know it yet."
                        + "\nTavern tonight! It's no fun talking to myself."),
                Tr.s("screen.dynamicvillages.diary.w.chose.tavern.quiet", "Went to the tavern. I'll keep to myself.\nThe tavern tonight. Not too long.\nBraved the tavern tonight.\nThe tavern tonight. One drink, few words.\nTavern tonight. I'd rather listen than talk."
                        + "\nThe tavern tonight. I found my courage and my shoes.\nTo the tavern. I'll sit near the wall.\nTavern tonight. I can always leave."),
                null, null, null);
    }

    static W choseLibrary() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.chose.library",
                "Felt like reading tonight.\nAn evening with a book.\nOff to the library tonight.\nThe library, for some reading.\nWent to look for a good book tonight.\nA bit of reading before bed, at the library.\nThe library tonight. It smells of paper there.\nBooks tonight."
                        + "\nThe library tonight. I wanted to know something new.\nTo the library. A book asks for so little.\nOff to the library. I've run out of my own thoughts."
                        + "\nThe library. I like how the pages sound.\nBooks tonight. I'll see which one picks me.\nTo the library tonight. My eyes are still awake."),
                null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.chose.library.quiet", "Some quiet at the library. Just what I needed.\nThe library. Quiet at last.\nThe library tonight. Everyone whispers there. Perfect.\nBooks and silence. A good choice."
                        + "\nThe library. Finally a place with rules I like.\nTo the library. A whole room full of people not talking.\nBooks tonight. They wait until you're ready."),
                null, null, null);
    }

    static W choseVisit() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.chose.visit",
                "Went to see a neighbour.\nPaid a neighbour a visit.\nOff to a neighbour's tonight.\nVisited a neighbour for the evening.\nWent round to a neighbour's for the evening.\nSpent tonight under somebody else's roof.\nThought I'd look in on a neighbour.\nA neighbour's tonight. It beats sitting alone."
                        + "\nTo a neighbour's tonight. I washed my hands for it.\nA visit. I wanted to hear how others live.\nOff to see how the others live."
                        + "\nA visit to a neighbour. I'll try not to stay too long.\nWent to a neighbour's. My own thoughts have heard enough of me."
                        + "\nA neighbour's tonight, for a bit of company."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.chose.visit.chatty", "Dropped in on the neighbours!\nVisiting! So much to catch up on.\nA neighbour's place! I like a house with somebody in it.\nWent visiting. I brought plenty to talk about.\nKnock knock! I went to see the neighbours."
                        + "\nA visit! I'll only stay for a minute. Or for all of them.\nTo a neighbour's! I've got news, and it won't keep!"),
                null, null, null, null);
    }

    static W choseHome() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.chose.home",
                "Stayed home tonight.\nA night in.\nHome for the evening.\nAn evening at home tonight.\nStayed in tonight.\nHome tonight. Nothing special.\nStayed at home and took it easy.\nA plain evening in.\nHome tonight, and glad of it.\nKept to my own house tonight."
                        + "\nHome tonight. The door's shut, the day's done.\nStayed in. Sometimes that's enough.\nHome. I thought about going out, and then I didn't."
                        + "\nA night at home. My shoes were glad.\nHome tonight. I listened to the house for a while.\nStayed in and let the evening do what it wanted."
                        + "\nHome for tonight. Tomorrow I might be braver.\nAn evening in. Cheap, warm and quick to get to.\nHome. I've had enough of the day, and it's had enough of me."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.chose.home.chatty", "Stayed home tonight. A bit dull.\nHome tonight. I'll miss the chatter.\nHome tonight. I nearly went out twice.\nA night in. I'm saving my stories for tomorrow."
                        + "\nStayed in. If anybody has news, they know where I live!\nHome. I told the wall about my day. It's a good listener."
                        + "\nAn evening in! I hope somebody comes by. Anybody?"),
                Tr.s("screen.dynamicvillages.diary.w.chose.home.quiet", "Stayed home. Just how I like it.\nHome tonight. Peace.\nA night in, with no plans. Good.\nHome tonight. The best sort of evening.\nIn tonight, with the door shut."
                        + "\nHome. I closed the door softly behind me.\nStayed in. Nobody expected me anywhere. Lovely.\nHome tonight. My thoughts and I had the place to ourselves."),
                null, null, null);
    }
}
