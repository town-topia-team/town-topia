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
                "Woke up.\nMorning already.\nOut of bed and ready.\nA new day.\nRubbed my eyes and got up.\nWoke to the birds.\nUp and about.\nAnother morning.\nOpened my eyes. Time to get going.\nStretched and got up.\nUp with the rooster.\nThe night went by fast.\nGot up and splashed my face.\nGood morning, world.\nAwake. The day's waiting."),
                Tr.s("screen.dynamicvillages.diary.w.wake.hard",
                        "Up early. Lots to do.\nAwake and ready to work.\nUp and at it.\nNo lying in today.\nUp first thing. Work's waiting.\nOut of bed. Plenty to get done.\nAwake. Let's get to it.\nUp, dressed, thinking about work already."),
                Tr.s("screen.dynamicvillages.diary.w.wake.easy",
                        "Woke up slowly. No rush.\nFive more minutes... then up.\nA slow, sleepy start.\nStretched, yawned, got up eventually.\nUp, but the bed was so warm.\nWoke up. Didn't want to.\nRolled out of bed. Eventually.\nA lazy yawn, then up."),
                Tr.s("screen.dynamicvillages.diary.w.wake.chatty",
                        "Up and ready to see everyone!\nGood morning, village!\nAwake! Who else is up?\nWoke up humming.\nUp! Lots of people to see today.\nMorning! I wonder what's new.\nUp! I hope someone's about for a chat.\nUp! I bet there's gossip already."),
                Tr.s("screen.dynamicvillages.diary.w.wake.quiet",
                        "Woke up to a quiet morning. Nice.\nUp before anyone else. Peaceful.\nA still, quiet morning.\nThe village is quiet this early. I like it.\nWoke up. Nobody about yet.\nA soft, quiet start.\nUp. Only the birds for company.\nWoke softly. Nobody to disturb me."),
                Tr.s("screen.dynamicvillages.diary.w.wake.quick",
                        "Out of bed in a flash.\nUp. Dressed. Out.\nAwake and moving.\nNo time to lie around.\nUp and off.\nEyes open. Feet moving.\nAwake. Moving. Go.\nUp before I knew it."),
                Tr.s("screen.dynamicvillages.diary.w.wake.steady",
                        "Woke up, stretched, took my time.\nUp with the sun, same as always.\nA calm start to the day.\nMorning. One thing at a time.\nUp at the usual hour.\nWoke slowly and made my bed.\nRose with the light, as usual.\nWoke at my usual time."),
                Tr.s("screen.dynamicvillages.diary.w.wake.child",
                        "Woke up! Is it school today?\nMorning! I'm hungry.\nUp! I want to play.\nWoke up early. Everyone was still asleep!\nI'm awake! Is it breakfast time?\nGood morning! I had a funny dream.\nUp! Today's going to be fun."));
    }

    /** Woken well after the usual hour, or by day after a night's work: nothing about the morning. */
    static String wakeLater() {
        return Tr.s("screen.dynamicvillages.diary.w.wake_later",
                "Awake. Time to get going.\nUp again.\nRested, and up.\nOpened my eyes and got up.\nWoke up.\nOut of bed and ready.\nStretched and got up.\nUp and about.\nSlept well. Up now.\nThat was a good sleep.\nSlept like a log.\nOne big yawn, and up.\nGot up and splashed my face.\nGot up and made my bed.\nEyes open, feet on the floor.\nUp, and ready for what comes.");
    }

    /** The same without a bed. */
    static String wakeLaterOutside() {
        return Tr.s("screen.dynamicvillages.diary.w.wake_later_out",
                "Woke up outside. Still no bed.\nSlept on the ground again.\nWoke up stiff and cold.\nWoke up on the hard ground.\nUp from the cold ground.\n"
                        + "Woke up with grass in my hair.\nWoke up outdoors. My back hurts.\nSlept outside. The sky was all the roof I had.\nWoke up with a stone in my back.\nSlept rough again.");
    }

    static W wakeOutside() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.wake_out",
                "Woke up outside. Still no bed.\nSlept on the ground again.\nWoke up stiff and cold.\nAnother night under the sky.\nWoke up with grass in my hair.\nThe ground was hard last night.\nCold morning, no bed.\nWoke up outdoors. My back hurts.\nSlept outside. The sky was all the roof I had.\nUp from the cold ground.\nAnother night with no bed under me.\nWoke up with a stone in my back.\nSlept rough again.\nMy blanket was the night air."),
                Tr.s("screen.dynamicvillages.diary.w.wake_out.hard",
                        "Stiff from the ground, but up early anyway.\nSlept outside. Still, work won't wait.\nCold night. Shook it off and got up.\nSlept on the ground. Up and working anyway.\nNo bed, but the day starts all the same.\nRough night. Brushed off the dirt and got going.\nSore all over. Work will loosen me up."),
                Tr.s("screen.dynamicvillages.diary.w.wake_out.easy",
                        "Woke up under the sky. Could be worse.\nSlept outside. The stars were pretty, at least.\nThe ground's not a bed, but I slept anyway.\nSlept outside. I'll nap later to make up for it.\nWoke up on the grass. Took a while to get up.\nNot much of a bed, the ground. I still slept in it.\nSlept outside. At least nobody woke me."),
                Tr.s("screen.dynamicvillages.diary.w.wake_out.chatty",
                        "Slept outside again. Everyone else has a bed!\nWoke up on the ground. Again!\nNo bed again. I'll be telling everyone.\nSlept outside. Ask me how that was!\nWoke up outside. I've got plenty to say about it.\nThe ground again! Who do I talk to about a bed?\nAnother night outside. Everyone will hear about it!"),
                Tr.s("screen.dynamicvillages.diary.w.wake_out.quiet",
                        "Slept outside again. I didn't complain.\nCold night outside. I kept it to myself.\nWoke up outside. Said nothing.\nWoke up outside. I got up and carried on.\nThe ground again. I'd rather not talk about it.\nSlept outside. Nobody noticed, I think.\nWoke up cold. Kept it to myself."),
                Tr.s("screen.dynamicvillages.diary.w.wake_out.quick",
                        "Off the ground and moving. It was cold.\nUp fast. The ground is no place to stay.\nSlept outside. Jumped up and shook the cold off.\nNo bed to make, so I was up at once."),
                Tr.s("screen.dynamicvillages.diary.w.wake_out.steady",
                        "Woke up outside. Stretched until my back agreed.\nThe ground again. I got up slowly.\nSlept outside, folded my coat, started the day.\nWoke under the sky. One day there'll be a bed."),
                Tr.s("screen.dynamicvillages.diary.w.wake_out.child",
                        "Slept outside. It was cold.\nI slept on the ground. I want a bed.\nI was cold all night.\nI woke up outside. My toes were cold.\nSlept outside like an adventurer. I still want a bed.\nThere was a bug on my nose when I woke up!\nThe ground is bumpy."));
    }

    /** It got up from its bed in the night and never lay down again. */
    static W wakeBroken() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.wake_broken",
                "A short night. I was up long before morning.\nGot up in the night and never got back to sleep.\nHalf a night's sleep. The rest I spent on my feet.\nSlept a little, then not at all.\nOut of bed in the night, and up ever since.\nMorning, and I never made it back to bed.\nA broken night. I'll feel it all day.\nMy bed was warm. I wasn't in it for long."),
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
                "Up again, and barely rested.\nHardly slept.\nNot much sleep in that.\nUp already? That wasn't enough sleep.\nToo little sleep. It'll have to do.");
    }

    /** Morning came before it lay down at all. */
    static W wakeNone() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.wake_none",
                "Morning came before I got to lie down.\nThe night was over before I could close my eyes.\nNo sleep. The sun was quicker than me.\nI was still on my feet when the sun came up.\nNever got to sleep last night.\nWhere did the night go? I never lay down.\nMorning already, and I haven't slept.\nThe night was gone before I got to sleep."),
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
                "Went to bed.\nOff to bed.\nTime for sleep.\nLights out.\nTucked in for the night.\nCalled it a night.\nInto bed.\nTime to rest.\nHead on the pillow.\nBedtime.\nBlew out the candle.\nUnder the covers.\nThat's the day done.\nOff to sleep."),
                Tr.s("screen.dynamicvillages.diary.w.sleep.hard",
                        "Bed at last. Earned it.\nOff to bed. Early start tomorrow.\nWorn out. Straight to bed.\nTo bed. More work tomorrow.\nBed. I'll be up early.\nSleep now, work again soon.\nBed. Tomorrow I'll do even more.\nPut my tools down and went to bed.\nInto bed. Rest is part of the job."),
                Tr.s("screen.dynamicvillages.diary.w.sleep.easy",
                        "Off to bed. What a day.\nSnuggled up in bed. Bliss.\nBedtime. My favourite time.\nCrawled into bed, happy.\nBed! The best part of the day.\nUnder a warm blanket. Lovely.\nSank into bed with a happy sigh.\nBed. I've been looking forward to it all day.\nWent to bed early in my head, now for real."),
                Tr.s("screen.dynamicvillages.diary.w.sleep.chatty",
                        "Said goodnight to everyone and went to bed.\nGoodnight, village!\nOff to bed. So much to tell tomorrow.\nBed. I'll catch up with everyone tomorrow.\nGoodnight to all my friends!\nBed, still thinking about all the chats.\nOff to bed. Goodnight, whoever's still up!\nBed. Nobody left to talk to but the pillow."),
                Tr.s("screen.dynamicvillages.diary.w.sleep.quiet",
                        "Went to bed. Peace and quiet.\nTo bed, away from the noise.\nQuietly off to bed.\nBed. The quiet hours, finally.\nSlipped off to bed.\nInto bed, in the hush of night.\nClosed the door on the day. Bed.\nBed. No more voices till morning."),
                Tr.s("screen.dynamicvillages.diary.w.sleep.quick",
                        "Bed. Out like a light.\nStraight to sleep.\nAsleep before my head hit the pillow.\nBed. Gone.\nLights out. Done.\nBed. Asleep in seconds.\nInto bed at a run.\nBed. No time to dream."),
                Tr.s("screen.dynamicvillages.diary.w.sleep.steady",
                        "Went to bed at the usual time.\nOff to bed. Tomorrow's another day.\nTo bed, nice and calm.\nFolded my clothes and went to bed.\nA slow walk to bed.\nBed at the proper hour.\nBed. Everything's where it should be.\nChecked the door, then went to bed."),
                Tr.s("screen.dynamicvillages.diary.w.sleep.child",
                        "Bedtime.\nBedtime already?\nWent to bed. I'm not tired! ...Maybe a little.\nTime for bed. One more story?\nBed. Night night!\nI'm in bed. I'm still a bit awake.\nBedtime! I counted sheep. I got to twelve.\nWent to bed. I hope I dream about dragons.\nUnder the blanket. It's a cave now."));
    }

    static String sleepGlum() {
        return Tr.s("screen.dynamicvillages.diary.w.sleep.glum",
                "Went to bed. Glad this day is over.\nTo bed. Tomorrow had better be better.\nCrawled into bed, worn down.\nBed. What a day.\nStraight to bed. Enough of today.\nTo bed. Let's forget today.\nBed. Hoping for a better one tomorrow.\nPulled the blanket over my head.\nWent to bed to be done with it.\nBed. I've had enough.\nTo bed, sighing.");
    }

    static String sleepBright() {
        return Tr.s("screen.dynamicvillages.diary.w.sleep.bright",
                "Went to bed smiling.\nOff to bed after a good day.\nTo bed, happy.\nBed, with a smile on my face.\nA good day. Off to bed.\nTo bed, feeling warm inside.\nBed. I could do today again.\nOff to bed, still humming.\nTo bed with a light heart.\nInto bed. What a nice day that was.\nBed. I fell asleep smiling.");
    }

    /** It got up in the night and tries again; whether it gets there, the waking line knows. */
    static String sleepAgain() {
        return Tr.s("screen.dynamicvillages.diary.w.sleep_again",
                "Off to bed again.\nTried for some more sleep.\nBack towards my bed.\nTime to try sleeping again.\nAnother try at sleeping.");
    }

    /** Someone who works at night goes to sleep by day. */
    static String sleepByDay() {
        return Tr.s("screen.dynamicvillages.diary.w.sleep_day",
                "Off to bed.\nTime for some sleep.\nTime to rest.\nTo bed. The day can do without me.\nBedtime, for me.\nOff to sleep while everyone else gets busy.\nMy turn to sleep.\nBed in the daylight. I'm used to it.\nPulled the blanket over my eyes. Too bright.\nInto bed, sun or no sun.\nShut the sun out and lay down.\nBed. Wake me when it's my turn.");
    }

    /** Going to sleep on a day without a bed: true whether it found one after all or not. */
    static String sleepNoBed() {
        return Tr.s("screen.dynamicvillages.diary.w.sleep_no_bed",
                "Time for sleep.\nThat's the day done.\nOff to sleep.\nCalled it a night.\nLooked for a place to lie down.\nTime to rest.\nTired. Time to close my eyes.\n"
                        + "Enough for today. Sleep now.\nMy legs have had enough. Time to lie down.\nWent to look for a quiet spot for the night.\nThe day's over, and so am I.\n"
                        + "Yawned three times, so off to sleep.\nLet's see where I sleep tonight.\nTime to lie down somewhere.\nMy eyes were heavy. Time to sleep.\n"
                        + "No more for today.\nOne last look at the sky, then sleep.\nOff to find somewhere to sleep.\nToo tired to stand, so I'll lie down.\nThe stars are out. My turn to stop.\n"
                        + "Put today behind me and lay down.\nTime to sleep, wherever that is.");
    }

    // ---------------------------------------------------------------------
    // Heading home, eating, free time, chats, evenings
    // ---------------------------------------------------------------------

    static W home() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.home",
                "Headed home.\nWent home.\nWalked home.\nBack home.\nHome again.\nMade my way home.\nOff home.\nHome for the evening.\nTook the long way home.\nHome, sweet home.\nBack to my own four walls.\nHome to rest.\nHeaded back home.\nHome, at last."),
                Tr.s("screen.dynamicvillages.diary.w.home.hard",
                        "Done for the day. Earned my rest.\nHome after a full day's work.\nHeaded home, tired but happy.\nHome. Good work today.\nWork's done. Home I go.\nHome. A good day's work behind me."),
                Tr.s("screen.dynamicvillages.diary.w.home.easy",
                        "Wandered home.\nStrolled home, nice and slow.\nHome. Finally.\nAmbled home in no hurry.\nHome at last. Feet up.\nHome, nice and easy."),
                Tr.s("screen.dynamicvillages.diary.w.home.chatty",
                        "Headed home, chatting all the way.\nHome, waving at everyone I passed.\nWalked home with a neighbour.\nHome, after a few goodbyes."),
                Tr.s("screen.dynamicvillages.diary.w.home.quiet",
                        "Slipped off home.\nHome, to my own quiet.\nWent home before the crowds.\nHome, where it's quiet."),
                Tr.s("screen.dynamicvillages.diary.w.home.quick",
                        "Home. Fast.\nHurried home.\nStraight home.\nHome in no time.\nHome, quick as anything."),
                Tr.s("screen.dynamicvillages.diary.w.home.steady",
                        "Walked home at my own pace.\nHome, same road as always.\nA calm walk home.\nHome, step by step."),
                Tr.s("screen.dynamicvillages.diary.w.home.child",
                        "Ran home.\nSkipped home!\nRaced home.\nRan home to see what's for dinner.\nHome! Is there pie?"));
    }

    static String homeGlum() {
        return Tr.s("screen.dynamicvillages.diary.w.home.glum",
                "Dragged myself home.\nHome. What a day.\nWent home, worn down.\nTrudged home.\nHome, glad to be off my feet.\nHome. Shut the door behind me.\nWalked home with my head down.\nHome. I didn't feel like company.\nHome, and not a moment too soon.");
    }

    static W eat() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.eat",
                "Had something to eat.\nStopped for a bite.\nSat down for a meal.\nGrabbed some food.\nTime to eat.\nA bite to eat.\nFound something to eat.\nStopped to eat.\nFood break.\nFilled my belly.\nTook a moment to eat.\nAte something good."),
                Tr.s("screen.dynamicvillages.diary.w.eat.hard",
                        "A quick bite, then back to it.\nAte standing up.\nWolfed down a meal.\nAte fast. Work's waiting.\nA bite between jobs."),
                Tr.s("screen.dynamicvillages.diary.w.eat.easy",
                        "Took a long lunch.\nTook my time over a meal.\nA slow, lazy meal.\nA long, happy meal.\nAte, then sat a while longer."),
                Tr.s("screen.dynamicvillages.diary.w.eat.chatty",
                        "Ate with whoever was around.\nA meal and a good chat.\nAte and talked and ate some more.\nA meal with good company."),
                Tr.s("screen.dynamicvillages.diary.w.eat.quiet",
                        "Ate on my own.\nA quiet meal by myself.\nAte somewhere quiet.\nAte by the window, alone."),
                Tr.s("screen.dynamicvillages.diary.w.eat.quick",
                        "Ate fast.\nA quick meal.\nFood. Gone.\nGrabbed a bite. Moved on."),
                Tr.s("screen.dynamicvillages.diary.w.eat.steady",
                        "Sat down for a proper meal.\nA slow, calm meal.\nAte slowly, as I like it.\nA proper sit-down meal."),
                Tr.s("screen.dynamicvillages.diary.w.eat.child",
                        "Snack time!\nLunch time!\nFood time!\nI ate everything!\nYum, food!\nAte all of it! Even the crusts."));
    }

    static W ate(String food) {
        return new W(Tr.s("screen.dynamicvillages.diary.w.ate",
                "Had some %1$s.\nAte some %1$s.\nHad %1$s today.\nSome %1$s to keep me going.\nStopped for some %1$s.\nFound some %1$s, and that was that.\nHad a bite: %1$s.\nSat down with some %1$s.\nHad %1$s for my meal.\nSome %1$s hit the spot.\nGrabbed some %1$s.\nA meal of %1$s.\nSaved some %1$s for later. Later came early.\nHad my %1$s.\n%1$s on my plate, then an empty plate.\nTreated myself to %1$s.\nI went for %1$s.\nAte my way through some %1$s.\n%1$s. That was the plan, and I stuck to it.\nA plate of %1$s, please and thank you.", food),
                Tr.s("screen.dynamicvillages.diary.w.ate.hard",
                        "Ate %1$s on the go.\nSome %1$s, then back to it.\n%1$s. Fuel for work.\nWolfed down some %1$s.\nQuick %1$s, no fuss.\nSome %1$s to keep the arms going.", food),
                Tr.s("screen.dynamicvillages.diary.w.ate.easy",
                        "Took my time over some %1$s.\nEnjoyed some %1$s. No rush.\nSome %1$s, sitting down. Lovely.\nSavoured some %1$s.\nA long, slow plate of %1$s.\nSome %1$s, then a little sit.", food),
                Tr.s("screen.dynamicvillages.diary.w.ate.chatty",
                        "Had some %1$s. Good food, good mood!\nHad some %1$s and told everyone it was good.\nSome %1$s! Yum!\nShared some %1$s with whoever was near.\nSome %1$s, and a chat while I ate.", food),
                Tr.s("screen.dynamicvillages.diary.w.ate.quiet",
                        "Ate %1$s alone. Nice and quiet.\nSome %1$s, in peace.\nA quiet meal of %1$s.\nSome %1$s, on my own.\nSome %1$s, all to myself.", food),
                Tr.s("screen.dynamicvillages.diary.w.ate.quick",
                        "Some %1$s. Gone in seconds.\n%1$s. Done.\n%1$s. Quick.\nWolfed some %1$s.\nSome %1$s, on the run.", food),
                Tr.s("screen.dynamicvillages.diary.w.ate.steady",
                        "Some %1$s, slowly.\nHad some %1$s, chewing every bite.\nSat down properly for some %1$s.\nA calm plate of %1$s.\nSome %1$s, nice and slow.", food),
                Tr.s("screen.dynamicvillages.diary.w.ate.child",
                        "Ate my %1$s. Yum!\nHad %1$s. Yummy!\nHad %1$s for a snack!\nI ate all my %1$s!\n%1$s! My tummy's happy.", food));
    }

    static String mealMany(String food, int count) {
        return Tr.s("screen.dynamicvillages.diary.w.meal.many",
                "Had some %1$s. %2$s helpings in all!\n%2$s helpings of %1$s. I was hungry!\n%1$s, then more, then more. %2$s in all.\nAte %2$s lots of %1$s. Stuffed.\n%2$s helpings of %1$s. No regrets.\n%2$s helpings of %1$s. I lost count, then I counted.\n%1$s. Again and again. %2$s times.\nI kept going back for %1$s. %2$s helpings.", food, count);
    }

    static W mealTwice(String food) {
        return new W(Tr.s("screen.dynamicvillages.diary.w.meal.twice",
                "Had some %1$s, then a second helping.\nSome %1$s. Then a bit more.\nTwo helpings of %1$s.\nHad %1$s, and went back for more.\nSome %1$s, then seconds.\n%1$s, twice. It was good.\n%1$s, and then some more %1$s.\nI had %1$s. Then I had the same again.", food),
                Tr.s("screen.dynamicvillages.diary.w.meal.twice.hard", "Two helpings of %1$s. Hungry work!\nSeconds of %1$s. Work makes me hungry.", food),
                Tr.s("screen.dynamicvillages.diary.w.meal.twice.easy", "Some %1$s, then more. Why not?", food),
                null, null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.meal.twice.child", "Had %1$s, and then more %1$s!\nTwo lots of %1$s! Yum!", food));
    }

    static W mealTwo(String first, String second) {
        return new W(Tr.s("screen.dynamicvillages.diary.w.meal.two",
                "Had some %1$s and some %2$s.\nSome %1$s, then some %2$s.\nA meal of %1$s and %2$s.\n%1$s first, then %2$s.\nHad %1$s with some %2$s.\nSome %1$s, and %2$s to finish.\n%1$s and %2$s on one plate.\nCouldn't choose between %1$s and %2$s, so I had both.\n%2$s after %1$s. A good order.", first, second),
                null, null, null, null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.meal.two.child", "Ate %1$s and %2$s. Yum!\n%1$s AND %2$s!", first, second));
    }

    static String mealMore(String first, String second) {
        return Tr.s("screen.dynamicvillages.diary.w.meal.more",
                "Had some %1$s, some %2$s and more.\nA big meal: %1$s, %2$s and more.\nA proper feast: %1$s, %2$s and more.\n%1$s, %2$s, and a bit of everything.\nAte %1$s, %2$s and whatever else was there.\n%1$s, %2$s, and then some.\nI started with %1$s and %2$s and kept going.", first, second);
    }

    static W free() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.free",
                "Took some free time.\nHad a little break.\nTook it easy for a bit.\nRested a while.\nStretched my legs.\nA bit of time to myself.\nWandered around a bit.\nTook a breather.\nSat down for a while.\nHad a look around the village.\nA short rest.\nEnjoyed a little break.\nLooked at the sky a while.\nHad a bit of a wander."),
                Tr.s("screen.dynamicvillages.diary.w.free.hard",
                        "A short break. Back to it soon.\nOnly a short break.\nStopped for a breather. Earned it.\nA quick rest, then more work.\nCaught my breath.\nFive minutes, no more.\nA rest. I'll make up for it.\nA short sit, then back to it."),
                Tr.s("screen.dynamicvillages.diary.w.free.easy",
                        "Took some free time. Lovely.\nLazed about for a while.\nA long, slow break. Perfect.\nSat about for a while.\nDid nothing at all. Wonderful.\nFound a comfy spot and stayed there.\nA nice long rest.\nLay in the grass a while."),
                Tr.s("screen.dynamicvillages.diary.w.free.chatty",
                        "Wandered around saying hello.\nWent looking for someone to talk to.\nStrolled around, waving at everyone.\nCaught up on the village news.\nWent to see who was around.\nPopped in on the neighbours.\nWent where the people were."),
                Tr.s("screen.dynamicvillages.diary.w.free.quiet",
                        "Found a quiet spot to sit.\nSlipped off somewhere quiet.\nSat alone for a while. Nice.\nA little time to myself.\nWatched the world go by, alone.\nFound a corner nobody uses.\nA quiet sit, all alone."),
                Tr.s("screen.dynamicvillages.diary.w.free.quick",
                        "Took a walk. Needed air.\nA quick stroll around the village.\nCouldn't sit still, so I went for a walk.\nA lap around the village.\nA brisk walk. Better.\nWalked off some energy.\nA quick wander."),
                Tr.s("screen.dynamicvillages.diary.w.free.steady",
                        "Sat a while and watched the village.\nRested my feet for a bit.\nWatched the clouds go by.\nSat and thought for a while.\nA slow walk around.\nTook my time, just sitting.\nSat on a bench and rested."),
                Tr.s("screen.dynamicvillages.diary.w.free.child",
                        "Played outside!\nPlayed tag!\nRan around with the other kids!\nPlayed hide and seek!\nPlayed and played!\nChased a chicken!\nFound a cool stick!"));
    }

    static W talk() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.talk",
                "Stopped for a chat.\nHad a little chat.\nTalked with a neighbour.\nA few words with someone.\nPassed the time with a neighbour.\nShared some news.\nHad a natter.\nCaught up with a neighbour."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.talk.chatty",
                        "Found someone to talk to!\nA good long chat!\nTalked and talked!\nCaught up on everything!\nChatted till my throat was dry!"),
                Tr.s("screen.dynamicvillages.diary.w.talk.quiet",
                        "Someone stopped me for a chat.\nA few words with a neighbour.\nSomeone talked. I listened.\nA short chat. Enough.\nSomebody wanted a chat. Fine."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.talk.child",
                        "Played with a friend!\nTold a friend a secret!\nPlayed a game with someone!"));
    }

    static W eveningHome() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.evening_home",
                "A quiet evening at home.\nSpent the evening at home.\nA calm evening indoors.\nAn evening by the window.\nStayed in and rested.\nA slow evening at home.\nPut my feet up at home.\nSpent the evening tidying up at home."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.evening_home.chatty",
                        "Home all evening. Too quiet.\nAn evening in. I missed the chatter.\nHome. Nobody to talk to."),
                Tr.s("screen.dynamicvillages.diary.w.evening_home.quiet",
                        "A quiet evening at home. Just how I like it.\nHome, and all to myself.\nA still evening in. Perfect."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.evening_home.child",
                        "Stayed home and played inside.\nPlayed with my toys at home.\nBuilt a fort at home!"));
    }

    static W eveningTavern() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.evening_tavern",
                "Off to the tavern for the evening.\nAn evening at the tavern.\nSpent the evening at the tavern.\nThe tavern for a while.\nA warm evening at the tavern.\nWent to the tavern after work.\nA cosy evening at the tavern."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.evening_tavern.chatty",
                        "Off to the tavern. Everyone will be there!\nThe tavern! Best place for news.\nTavern time! Can't wait."),
                Tr.s("screen.dynamicvillages.diary.w.evening_tavern.quiet",
                        "Went to the tavern. Too loud for me.\nThe tavern. I sat in the corner.\nA corner seat at the tavern."),
                null, null, null);
    }

    static W eveningVisit() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.evening_visit",
                "Spent the evening at a neighbour's.\nPaid a neighbour a visit.\nWent visiting for the evening.\nDropped by a neighbour's house.\nAn evening at a friend's place."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.evening_visit.chatty",
                        "Spent the evening at a neighbour's. So much to talk about!\nVisiting! We talked till late.\nA neighbour's house, full of stories."),
                Tr.s("screen.dynamicvillages.diary.w.evening_visit.quiet",
                        "Visited a neighbour. Just a short one.\nA quiet visit to a neighbour."),
                null, null, null);
    }

    static W campfire() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.campfire",
                "Sat by the campfire.\nWarmed up by the fire.\nWatched the campfire crackle.\nSat by the fire a while.\nThe campfire was nice and warm.\nWatched the sparks fly up.\nToasted my hands by the fire."),
                null,
                Tr.s("screen.dynamicvillages.diary.w.campfire.easy", "Dozed by the warm campfire.\nToasty by the fire. Bliss."),
                Tr.s("screen.dynamicvillages.diary.w.campfire.chatty", "Stories by the campfire!\nEveryone around the fire, talking.\nCampfire tales!"),
                Tr.s("screen.dynamicvillages.diary.w.campfire.quiet", "Sat at the edge of the firelight.\nWatched the fire, said nothing."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.campfire.child", "Campfire! So warm!\nI saw sparks!\nWe sat by the fire!"));
    }

    static W dance() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.dance",
                "Danced with a friend.\nHad a little dance.\nDanced a while.\nA dance, just for fun.\nSpun around with a friend."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.dance.chatty", "Danced the evening away!\nDanced with everyone!\nSo much dancing!"),
                Tr.s("screen.dynamicvillages.diary.w.dance.quiet", "Got pulled into a dance. Not bad, actually.\nOne dance. Only one.\nA shy little dance."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.dance.child", "We danced and danced!\nI spun round and round!\nDancing! I got dizzy!"));
    }

    static W toast() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.toast",
                "The whole tavern raised a toast to the music.\nWe drank to the bard.\nRaised my tankard with everyone after a song.\nA toast to the band, then a long drink."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.toast.chatty", "To the bard! To the band! To all of us!\nI cheered louder than anyone at the toast!\nWhat a song! The whole room drank to it!"),
                Tr.s("screen.dynamicvillages.diary.w.toast.quiet", "Everyone raised a tankard after the song. So did I.\nA toast to the music. I drank quietly.\nThe room drank to the bard."),
                null, null, null);
    }

    /** R7: an arm wrestle at the tavern; %s is the other guest's name. */
    static W wrestleWon() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.wrestle_won",
                "Beat %s at arm wrestling!\nArm wrestled %s at the tavern and won.\nPut %s's hand down on the table. Ha!"),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.wrestle_won.chatty", "Beat %s at arm wrestling, and the whole tavern saw it!\nArm wrestling champion of the tavern! Sorry, %s!"),
                Tr.s("screen.dynamicvillages.diary.w.wrestle_won.quiet", "%s wanted to arm wrestle. I won, somehow.\nWon an arm wrestle against %s. My arm aches."),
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
                "Won at dice tonight. %s could not believe it.\nPlayed dice with %s at the tavern and won.\nRolled better than %s. Lucky hand!"),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.dice_won.chatty", "I won at dice! You should have seen %s's face!\nNobody beats me at dice. Not even %s!"),
                Tr.s("screen.dynamicvillages.diary.w.dice_won.quiet", "Won a game of dice against %s. Just luck.\n%s asked me to play dice. I won."),
                null, null, null);
    }

    static W diceLost() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.dice_lost",
                "Lost at dice. %s had all the luck.\n%s won at dice tonight.\nPlayed dice with %s at the tavern. My numbers were awful."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.dice_lost.chatty", "%s won at dice! I want to see that die!\nLost at dice to %s, but we laughed a lot!"),
                Tr.s("screen.dynamicvillages.diary.w.dice_lost.quiet", "Played some dice. %s won.\nLost at dice to %s. It was still a nice evening."),
                null, null, null);
    }

    static W cheers() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.cheers",
                "Raised a tankard with a friend.\nCheers at the tavern.\nHad a toast with a neighbour.\nWe drank to the day.\nA toast, then a good long sip."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.cheers.chatty", "Cheers! And cheers again!\nToasted half the tavern tonight!\nWe drank to everything we could think of!"),
                Tr.s("screen.dynamicvillages.diary.w.cheers.quiet", "Somebody raised a tankard to me. I raised mine back.\nOne small toast. That was nice.\nA quiet cheers with a neighbour."),
                null, null, null);
    }

    static W library() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.library",
                "Spent some time in the library.\nRead for a while at the library.\nBrowsed the library shelves.\nFound a good book.\nSat with a book a while.\nTurned some pages at the library.\nRead a few chapters at the library."),
                null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.library.quiet", "Lost myself in a book at the library.\nThe library. Lovely and quiet.\nA book and a quiet corner."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.library.child", "Read a book with pictures!\nLooked at all the books!\nFound a book about dragons!"));
    }

    static W shelter() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.shelter",
                "Took shelter indoors.\nHurried inside.\nWent in to be safe.\nStayed indoors for a while.\nWaited it out inside.\nGot under a roof, quick."),
                Tr.s("screen.dynamicvillages.diary.w.shelter.hard", "Had to stop and get indoors.\nWork can wait. Inside, for now."),
                null, null, null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.shelter.child", "Hid inside. It was scary.\nI stayed inside like I was told.\nHid under the table."));
    }

    static W flee() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.flee",
                "Ran for safety!\nRan as fast as I could!\nGot away, fast!\nRan and didn't look back!\nFled to somewhere safe!\nHad to run for it!"),
                null, null, null, null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.flee.child", "Ran away as fast as I could!\nI ran so fast!\nRan and hid!"));
    }

    static W keptTrying() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.kept_trying",
                "Kept trying all day.\nTried again and again.\nTried all day long.\nKept at it all day.\nTried and tried."),
                Tr.s("screen.dynamicvillages.diary.w.kept_trying.hard", "Tried again and again, all day.\nWouldn't give up.\nKept going at it. Stubborn, me."),
                Tr.s("screen.dynamicvillages.diary.w.kept_trying.easy", "Tried now and then, all day.\nGave it another go now and then."),
                Tr.s("screen.dynamicvillages.diary.w.kept_trying.chatty", "Kept trying all day. I told everyone!\nTried all day. Everyone heard about it."),
                Tr.s("screen.dynamicvillages.diary.w.kept_trying.quiet", "Kept trying all day, quietly.\nTried again without a word."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.kept_trying.child", "I kept trying!\nI tried and tried!"));
    }

    // ---------------------------------------------------------------------
    // Work: the job's own words, going back to it
    // ---------------------------------------------------------------------

    static W work() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.work",
                "Back to work.\nBack at it.\nTime to get back to work.\nBack to the job.\nBack to it.\nWork again.\nPicked up where I left off.\nBack to my work.\nBack to the task at hand.\nRight, back to it.\nBack to where I was.\nWork, round two.\nBack to work after that."),
                Tr.s("screen.dynamicvillages.diary.w.work.hard",
                        "Back to work. Lots to do!\nRolled up my sleeves again.\nNo time to waste. Back at it.\nBack to it. Work doesn't do itself.\nRight back to work.\nMore to do. Back at it.\nNot done yet. Back at it.\nPlenty left. Back to work.\nBack to it. The day's not over yet.\nBack to work. I'd rather be busy."),
                Tr.s("screen.dynamicvillages.diary.w.work.easy",
                        "Got to work. No rush.\nBack to work, nice and slow.\nWandered back to work.\nI suppose I should work a bit.\nBack to it. Eventually.\nBack to work. Slowly does it.\nAmbled back to the job.\nBack to work, after one more yawn.\nBack to it. No sense in rushing.\nBack to work. It hadn't gone anywhere."),
                Tr.s("screen.dynamicvillages.diary.w.work.chatty",
                        "Back to work, after a chat or two.\nBack to work. Said hello to everyone on the way.\nBack to work, still talking.\nBack to work, still full of news.\nBack to work. I'll talk while I do it.\nBack to it, telling anyone who'd listen.\nBack to work. I wonder who'll stop by.\nBack to it. The talking has to wait.\nBack to work, and I'd only just started a story!\nBack at it. I work better with company."),
                Tr.s("screen.dynamicvillages.diary.w.work.quiet",
                        "Back to work, quietly.\nBack to work. Just me and the job.\nBack to it, nobody bothering me.\nBack to it. Nice and quiet.\nBack to work. My own thoughts for company.\nSlipped back to work.\nBack to it, head down.\nBack to work. No talking needed.\nBack at it, in my own little world.\nBack to work without a word."),
                Tr.s("screen.dynamicvillages.diary.w.work.quick",
                        "Straight back to work.\nBack at it in no time.\nOff to work again, quick as I can.\nWork. Go.\nBack. Faster this time.\nBack to it at a trot.\nBack to work before I'd sat down properly.\nWork again. Quick, quick.\nBack at it. Let's get this done.\nHurried back to work."),
                Tr.s("screen.dynamicvillages.diary.w.work.steady",
                        "Back to work, one step at a time.\nBack to work. Slow and sure.\nBack at it, steady as ever.\nBack to work at my own pace.\nBack at it, no hurry.\nBack to work. It gets done when it gets done.\nBack to it, same as every day.\nBack to work. No hurry, no worry.\nBack at it. A bit at a time adds up.\nTook up my work again, calmly."),
                Tr.s("screen.dynamicvillages.diary.w.work.child",
                        "Back to class.\nBack to my lessons.\nSchool again.\nBack to the teacher.\nMore lessons.\nBack to my reading and sums.\nBack to my desk.\nMore sums. So many sums.\nBack to school things.\nLessons again. I know this one!"));
    }

    static String workRain() {
        return Tr.s("screen.dynamicvillages.diary.w.work.rain",
                "Back to work, rain and all.\nWorked on in the rain.\nBack to work. Wet, but working.\nBack out in the rain.\nWorking in the drizzle.\nSoaked, but back at it.\nBack to work with wet boots.\nWork goes on, rain or not.\nBack to it with my hood up.\nBack to work. Everything drips.");
    }

    static String workGlum() {
        return Tr.s("screen.dynamicvillages.diary.w.work.glum",
                "Back to work. Again.\nBack to work. Not that it helps.\nWork. Sigh.\nBack at it, heavy-hearted.\nWork, because I must.\nBack to work, slowly.\nBack to work. It gives me something to do.\nWork again. My heart's not in it.\nBack to it. One thing, then the next.\nWork. Trying not to think.\nBack to work, not that I felt like it.\nKept working. It passes the time.");
    }

    static String workBright() {
        return Tr.s("screen.dynamicvillages.diary.w.work.bright",
                "Back to work, feeling good!\nBack at it with a smile.\nBack to work, humming.\nBack to work. Good mood today.\nBack at it, full of beans.\nBack to work with a spring in my step.\nBack to it. Today everything goes well.\nBack to work, whistling.\nBack at it. I like my work today.\nBack to work. It felt easy.");
    }

    /** The day's first work line, in the job's own words. */
    static String jobFirst(Profession job) {
        return switch (job) {
            case FARMER -> Tr.s("screen.dynamicvillages.diary.w.job.farmer",
                    "Out to the fields.\nOff to see to the crops.\nTo the fields again.\nWent out to check the crops.\nOut to the farm.\nFirst look at the crops today.\nBoots on, out to the fields.\nDown to the crops with my hoe.\nLet's see what's growing.");
            case LUMBERJACK -> Tr.s("screen.dynamicvillages.diary.w.job.lumberjack",
                    "Off to chop some trees.\nGrabbed my axe and headed out.\nOff to the woods.\nTime to fell some trees.\nOut to the trees.\nAxe on my shoulder, off I go.\nOut to look for a good tree.\nSharpened the axe and set off.\nThe trees won't fell themselves.");
            case GUARD -> Tr.s("screen.dynamicvillages.diary.w.job.guard",
                    "Took my post.\nOn watch.\nOff to guard the village.\nStarted my watch.\nOut to keep the village safe.\nSword on, off to my post.\nChecked the gate and began my rounds.\nEyes open, sword ready. Off I went.\nMy turn to watch over everyone.");
            case ARCHER -> Tr.s("screen.dynamicvillages.diary.w.job.archer",
                    "Up on watch with my bow.\nTook my bow and my post.\nOff to keep watch.\nBow ready. On watch.\nTo the lookout, bow in hand.\nArrows counted. On watch.\nStrung my bow and went to my post.\nOut to keep an eye on things from afar.\nQuiver full. Time for my watch.");
            case CAPTAIN -> Tr.s("screen.dynamicvillages.diary.w.job.captain",
                    "Went to lead the guard.\nChecked on the guards.\nOff to lead my guards.\nMade a round with my guards.\nTook command of the watch.\nWent to see that everyone was at their post.\nOut to make sure the watch was awake.\nBoots polished. Time to lead.");
            case RANCHER -> Tr.s("screen.dynamicvillages.diary.w.job.rancher",
                    "Went to see to the animals.\nOff to the pens.\nMade my rounds with the animals.\nOut to the animals.\nOff to count the herd.\nWent to say hello to the animals.\nOut to the pens with my boots on.\nWent to see who was hungry in the pens.");
            case COOK -> Tr.s("screen.dynamicvillages.diary.w.job.cook",
                    "Started cooking.\nFired up the stove.\nInto the kitchen.\nTime to cook.\nApron on. Kitchen time.\nOff to bake something good.\nLit the oven and looked at what we had.\nSleeves up, pots out.\nTime to see what's for dinner.");
            case BLACKSMITH -> Tr.s("screen.dynamicvillages.diary.w.job.blacksmith",
                    "Fired up the forge.\nOff to the forge.\nHammer in hand.\nTo the anvil.\nLit the forge.\nOff to bang some metal.\nGot the fire hot and the hammer out.\nWoke up the forge.\nDown to the forge. Iron waits for nobody.");
            case BUTCHER -> Tr.s("screen.dynamicvillages.diary.w.job.butcher",
                    "Off to the butchery.\nSharpened my knives.\nTo the butchery.\nApron on, off to the butchery.\nOff to the chopping block.\nKnives sharp, apron clean. Off I went.\nOff to my block and my knives.\nDown to the butchery, apron over my arm.");
            case MINER -> Tr.s("screen.dynamicvillages.diary.w.job.miner",
                    "Down into the mine.\nGrabbed my pickaxe.\nOff to dig.\nDown to the tunnels.\nInto the dark with my pickaxe.\nOff to find some ore.\nLamp lit, down I go.\nBack under the ground for the day.\nOff to see what the rock is hiding.");
            case BUILDER -> Tr.s("screen.dynamicvillages.diary.w.job.builder",
                    "Off to build.\nTo the building site.\nTools out. Time to build.\nOff to put up some walls.\nTo work on the new building.\nLooked at the plans and rolled up my sleeves.\nOff to put one block on top of another.\nOut to the site with my tools.");
            case BARD -> Tr.s("screen.dynamicvillages.diary.w.job.bard",
                    "Tuned my instrument.\nWarmed up my voice.\nPractised my tunes.\nOff to learn a new song.\nA few scales to start with.\nHummed the first tune of the day.\nStrings tuned, voice warm. Off I went.\nOff to give the village some music.");
            case CLERIC -> Tr.s("screen.dynamicvillages.diary.w.job.cleric",
                    "Went to look after people.\nOff to tend the sick.\nOut on my rounds.\nOff to see who needs help.\nTo work, caring for folk.\nOff to see how everyone was feeling.\nOut with a kind word and warm hands.\nWent to see who was hurting.");
            case DRUID -> Tr.s("screen.dynamicvillages.diary.w.job.druid",
                    "Off to tend the land.\nOut among the plants.\nWent to tend the land.\nOff to listen to the trees.\nOut to care for the green things.\nWent to ask the plants how they were.\nOut to give the green things a hand.\nOff barefoot to the fields.");
            case ENCHANTER -> Tr.s("screen.dynamicvillages.diary.w.job.enchanter",
                    "Sat down to enchant.\nOff to my enchanting table.\nBooks and lapis. Time to work.\nTo the table, to weave some magic.\nOff to make things glow.\nOpened my books. The letters danced already.\nOff to my table, sleeves full of lapis dust.\nTime to put some magic on paper.");
            case TEACHER -> Tr.s("screen.dynamicvillages.diary.w.job.teacher",
                    "Off to teach.\nTo the school.\nTime for class.\nLessons ready. Off to school.\nOff to teach the little ones.\nOff to school, chalk in my pocket.\nWiped the board and waited for the noise.\nOff to class with a new lesson.");
            case TRADESMAN -> Tr.s("screen.dynamicvillages.diary.w.job.tradesman",
                    "Opened my shop.\nOpened up for trade.\nShop's open!\nSet out my wares.\nOpen for business.\nDusted the counter. Ready for business.\nSorted my goods and opened up.\nOff to see what's worth selling.");
            case MAGE -> Tr.s("screen.dynamicvillages.diary.w.job.mage",
                    "Went to study my magic.\nOff to the tower.\nBack to my spellbooks.\nOff to practise a spell.\nUp the tower to study.\nOff to my spells at a trot.\nUp to my books and strange lights.\nRobe on, off to the tower.");
            case RELIC_HUNTER -> Tr.s("screen.dynamicvillages.diary.w.job.relic_hunter",
                    "Off to the dig.\nBrush in hand, off to the pit.\nWent to see what the earth kept.\nDown into the pit.\nOff to dig for old things.\nOff to brush the dirt off history.\nDown the pit with my brush.\nWent to see who lived here before us.");
            case CARTOGRAPHER -> Tr.s("screen.dynamicvillages.diary.w.job.cartographer",
                    "Rolled out my maps.\nPen sharp, ink full. Off to work.\nTo the map table.\nOff to see what changed since yesterday.\nWent to measure the village.\nOut to count the steps from here to there.\nOff to put this place on paper.\nBoots on, map under my arm.");
            case CHILD -> Tr.s("screen.dynamicvillages.diary.w.job.child",
                    "Off to school.\nSchool time.\nWent to school.\nRan to school.\nSchool! I hope we do drawing.\nSchool! I ran the whole way.\nOff to school with my friends.\nSchool today. I have a question ready.");
            default -> Tr.s("screen.dynamicvillages.diary.w.job.other",
                    "Got to work.\nOff to work.\nStarted work.\nTime to work.\nOff to do my job.\nWent to work.\nSet off for work.\nWork to do. Off I went.");
        };
    }

    /** Going back to the job later in the day, in the job's own words; null for a job without its own. */
    @Nullable
    static String jobBack(Profession job) {
        return switch (job) {
            case FARMER -> Tr.s("screen.dynamicvillages.diary.w.back.farmer",
                    "Back to the fields.\nBack among the crops.\nBack to the farm.\nBack to the furrows.\nBack out with the crops.\nBack to the crops.\nBack to the soil.");
            case LUMBERJACK -> Tr.s("screen.dynamicvillages.diary.w.back.lumberjack",
                    "Back to the trees.\nBack to chopping.\nBack to the woods.\nAxe in hand again.\nMore trees to fell.\nBack to the timber.\nBack to swinging the axe.");
            case GUARD -> Tr.s("screen.dynamicvillages.diary.w.back.guard",
                    "Back to my post.\nBack on watch.\nBack on guard.\nBack to keeping watch.\nOn patrol again.\nBack to keeping us safe.\nBack to the watch.");
            case ARCHER -> Tr.s("screen.dynamicvillages.diary.w.back.archer",
                    "Back on watch.\nBow back in hand.\nBack to my lookout.\nEyes on the horizon again.\nBack up on watch.\nBack to watching the fields.\nBow ready again.");
            case CAPTAIN -> Tr.s("screen.dynamicvillages.diary.w.back.captain",
                    "Back to the guards.\nBack to leading the watch.\nBack to my guards.\nAnother round with the guards.\nBack to my post as captain.\nBack to keeping the guards sharp.");
            case RANCHER -> Tr.s("screen.dynamicvillages.diary.w.back.rancher",
                    "Back to the animals.\nBack to the pens.\nBack with the herd.\nBack to the farm animals.\nBack to the herd.\nBack to feeding the animals.");
            case COOK -> Tr.s("screen.dynamicvillages.diary.w.back.cook",
                    "Back to the kitchen.\nBack to cooking.\nBack at the stove.\nBack to the pots and pans.\nMore cooking to do.\nBack to the oven.\nBack to stirring pots.");
            case BLACKSMITH -> Tr.s("screen.dynamicvillages.diary.w.back.blacksmith",
                    "Back to the forge.\nBack at the anvil.\nThe forge again.\nBack to hammering.\nBack to the fire and iron.\nBack to the hammer.\nBack to the anvil and sparks.");
            case BUTCHER -> Tr.s("screen.dynamicvillages.diary.w.back.butcher",
                    "Back to the butchery.\nBack to the chopping block.\nBack to my knives.\nMore work at the butchery.\nBack to the cutting.\nBack to the butcher's block.");
            case MINER -> Tr.s("screen.dynamicvillages.diary.w.back.miner",
                    "Back down the mine.\nBack to digging.\nBack to the tunnels.\nPickaxe out again.\nBack into the dark.\nBack to the rock.\nBack underground.");
            case BUILDER -> Tr.s("screen.dynamicvillages.diary.w.back.builder",
                    "Back to building.\nBack to the site.\nBack to the walls.\nMore blocks to place.\nBack to the scaffolding.\nBack to building things up.");
            case BARD -> Tr.s("screen.dynamicvillages.diary.w.back.bard",
                    "Back to my music.\nBack to practising.\nBack to my songs.\nA few more tunes.\nBack to the strings.\nBack to finding a tune.");
            case CLERIC -> Tr.s("screen.dynamicvillages.diary.w.back.cleric",
                    "Back to looking after people.\nBack to my rounds.\nBack to the sick and sore.\nMore people to help.\nBack to tending folk.\nBack to my patients.");
            case DRUID -> Tr.s("screen.dynamicvillages.diary.w.back.druid",
                    "Back to the land.\nBack among the plants.\nBack to the green things.\nBack out in nature.\nBack to the trees and flowers.\nBack to tending the land.");
            case ENCHANTER -> Tr.s("screen.dynamicvillages.diary.w.back.enchanter",
                    "Back to enchanting.\nBack at the table.\nBack to my glowing books.\nMore magic to weave.\nBack to the lapis and books.\nBack to my spells on paper.");
            case TEACHER -> Tr.s("screen.dynamicvillages.diary.w.back.teacher",
                    "Back to class.\nBack to teaching.\nBack to the children.\nMore lessons to give.\nBack to the lessons.\nBack to the classroom.");
            case TRADESMAN -> Tr.s("screen.dynamicvillages.diary.w.back.tradesman",
                    "Back to the shop.\nBack to trading.\nBack behind the counter.\nShop open again.\nBack to my customers.\nBack to the till.");
            case MAGE -> Tr.s("screen.dynamicvillages.diary.w.back.mage",
                    "Back to my studies.\nBack to my magic.\nBack up the tower.\nMore spells to learn.\nBack to the tower.\nBack to my spellbooks.");
            case RELIC_HUNTER -> Tr.s("screen.dynamicvillages.diary.w.back.relic_hunter",
                    "Back to the dig.\nBack down the pit.\nBack to brushing.\nBack to the old earth.\nMore soil to sift.\nBack to my finds.");
            case CARTOGRAPHER -> Tr.s("screen.dynamicvillages.diary.w.back.cartographer",
                    "Back to my map.\nBack to the map table.\nBack to measuring.\nMore lines to draw.\nBack to the ink and paper.\nBack to counting steps.");
            default -> null;
        };
    }

    // ---------------------------------------------------------------------
    // People
    // ---------------------------------------------------------------------

    static W friend(String name) {
        return new W(Tr.s("screen.dynamicvillages.diary.w.friend",
                "Chatted with %1$s again. Always good to see them.\nAnother good talk with %1$s.\n%1$s and I caught up again.\nGood to see %1$s again.\n%1$s stopped by. My good friend.\nTime with %1$s, as usual.\n%1$s and I had our usual chat.\nAlways nice, a chat with %1$s.\nSaw %1$s again. Always a pleasure.", name),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.friend.chatty",
                        "Talked %1$s's ear off again!\n%1$s and I talked for ages again.\nMy favourite person to talk to: %1$s!\n%1$s and I laughed so much!\nHours with %1$s. Not long enough!\n%1$s! We never run out of things to say!", name),
                Tr.s("screen.dynamicvillages.diary.w.friend.quiet",
                        "A chat with %1$s. One of the few I like talking to.\nTalked with %1$s. Easy company.\n%1$s again. I don't mind.\n%1$s gets me. Nice chat.\nSat quietly with %1$s. Good.\nSome quiet time with %1$s.", name),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.friend.child",
                        "Played with %1$s again!\n%1$s is my best friend!\n%1$s and I played all day!\n%1$s shared a secret with me!", name));
    }

    static W talked(String name) {
        return new W(Tr.s("screen.dynamicvillages.diary.w.talked",
                "Chatted with %1$s.\nHad a word with %1$s.\nStopped to talk with %1$s.\nA quick chat with %1$s.\nPassed the time with %1$s.\nTalked a while with %1$s.\n%1$s and I swapped news.\nSaid hello to %1$s.\nA few words with %1$s.\nRan into %1$s. We talked.\n%1$s had some news.\nShared a joke with %1$s.\nBumped into %1$s and stopped to chat.\n%1$s waved me over for a chat.", name),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.talked.chatty",
                        "Talked %1$s's ear off!\nCouldn't stop chatting with %1$s!\nCaught up on all the news with %1$s.\nHad a long, long talk with %1$s.\n%1$s and I talked and talked!\nTold %1$s everything!\n%1$s and I had SO much to say!", name),
                Tr.s("screen.dynamicvillages.diary.w.talked.quiet",
                        "A short chat with %1$s. Enough for today.\nSaid a few words to %1$s.\n%1$s talked, I listened.\nA few quiet words with %1$s.\nNodded along with %1$s.\n%1$s found me. A short chat.\n%1$s said hello. I said hello back.", name),
                Tr.s("screen.dynamicvillages.diary.w.talked.quick",
                        "A quick word with %1$s.\nSaid hi to %1$s on the go.\nQuick chat with %1$s. Moving on.\nTwo words with %1$s, then off.", name),
                null,
                Tr.s("screen.dynamicvillages.diary.w.talked.child",
                        "Played with %1$s.\nPlayed a game with %1$s.\nRan around with %1$s.\n%1$s and I played tag.\nShowed %1$s my best stick.", name));
    }

    static W met(String name) {
        return new W(Tr.s("screen.dynamicvillages.diary.w.met",
                "Met %1$s today. Seems nice.\nSaid hello to %1$s for the first time.\nMet someone new: %1$s.\nGot to know %1$s a little.\nFirst chat with %1$s.\nA new face: %1$s.\nIntroduced myself to %1$s.\nMet %1$s. We'll see.\nMet %1$s for the first time.\nGot talking to %1$s. Seems kind.", name),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.met.chatty",
                        "Met %1$s! We'll be good friends, I can tell.\nA new face: %1$s! We talked for ages.\nMet %1$s. Lovely! I asked a hundred questions.\nMet %1$s! Told them all about the village.\nNew friend: %1$s!\n%1$s is new! I said hello right away!", name),
                Tr.s("screen.dynamicvillages.diary.w.met.quiet",
                        "Met %1$s. Said hello, at least.\nMet %1$s. A short hello.\n%1$s said hello. I nodded.\nA new face, %1$s. I kept it short.\nSomeone new, %1$s. We nodded.", name),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.met.child",
                        "Made a new friend: %1$s!\nI met %1$s! We played.\n%1$s is new! I showed them around.", name));
    }

    static W met2(String a, String b) {
        return new W(Tr.s("screen.dynamicvillages.diary.w.met2",
                "Met %1$s and %2$s today. Both seem nice.\nTwo new faces: %1$s and %2$s.\nSaid hello to %1$s and %2$s for the first time.\nGot to know %1$s and %2$s a little.\nNew folk about: %1$s and %2$s.", a, b),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.met2.chatty", "Met %1$s and %2$s! So many new friends!\n%1$s and %2$s! I talked to both for ages!", a, b),
                Tr.s("screen.dynamicvillages.diary.w.met2.quiet", "Met %1$s and %2$s. That's a lot of new people.\n%1$s and %2$s said hello. I nodded.", a, b),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.met2.child", "Made two new friends: %1$s and %2$s!\n%1$s and %2$s played with me!", a, b));
    }

    static W met3(String a, String b) {
        return new W(Tr.s("screen.dynamicvillages.diary.w.met3",
                "Met lots of new faces: %1$s, %2$s and more.\nSo many new folk: %1$s, %2$s and others.\nA day of hellos: %1$s, %2$s and more.\nMet %1$s, %2$s and a few others.", a, b),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.met3.chatty", "Met so many people! %1$s, %2$s and more!\nNew friends everywhere! %1$s, %2$s, everyone!", a, b),
                Tr.s("screen.dynamicvillages.diary.w.met3.quiet", "Too many new faces: %1$s, %2$s and more.\nSo many hellos. %1$s, %2$s, others. Tiring.", a, b),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.met3.child", "So many new friends: %1$s, %2$s and more!\nI met %1$s, %2$s and lots more!", a, b));
    }

    static W chat2(String a, String b) {
        return new W(Tr.s("screen.dynamicvillages.diary.w.chat2",
                "Chatted with %1$s, then %2$s.\nTalked with %1$s and %2$s.\nA word with %1$s, then one with %2$s.\nCaught up with %1$s and %2$s.\nSaw %1$s and %2$s. Good chats.", a, b),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.chat2.chatty", "Chatted with %1$s, then %2$s. What a day for talking!\n%1$s, then %2$s! So much news!", a, b),
                Tr.s("screen.dynamicvillages.diary.w.chat2.quiet", "Talked with %1$s and %2$s. That's plenty.\n%1$s, then %2$s. Enough talking for one day.", a, b),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.chat2.child", "Played with %1$s and %2$s!\n%1$s and %2$s and me played tag!", a, b));
    }

    static W chat3(String a, String b) {
        return new W(Tr.s("screen.dynamicvillages.diary.w.chat3",
                "Chatted with %1$s, %2$s and others.\nTalked with %1$s, %2$s and a few more.\nA busy day for chats: %1$s, %2$s and more.\nCaught up with %1$s, %2$s and others.", a, b),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.chat3.chatty", "Talked with everyone: %1$s, %2$s and more!\nChats with %1$s, %2$s, everybody!", a, b),
                Tr.s("screen.dynamicvillages.diary.w.chat3.quiet", "Too much talking today: %1$s, %2$s and more.\n%1$s, %2$s, others. I need some quiet.", a, b),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.chat3.child", "Played with %1$s, %2$s and everyone!\nBig game with %1$s, %2$s and lots more!", a, b));
    }

    // ---------------------------------------------------------------------
    // Evening choices, with the brain's real reason
    // ---------------------------------------------------------------------

    static String chosePlaying() {
        return Tr.s("screen.dynamicvillages.diary.w.chose.playing",
                "Played at the tavern tonight. They clapped!\nPlayed for the tavern tonight.\nMy music filled the tavern tonight.\nPlayed my songs at the tavern.\nThe tavern sang along tonight!\nAn evening of music at the tavern.\nA full tavern, and me playing. What a night.\nPlayed till my fingers were sore.\nSongs at the tavern tonight, all of them mine to play.\nOff to the tavern, instrument under my arm.\nTonight I made the tavern sing.");
    }

    static String choseChild() {
        return Tr.s("screen.dynamicvillages.diary.w.chose.child",
                "Stayed home tonight. Homework, then bed.\nHome for the evening.\nAn evening at home. Bedtime soon.\nHome tonight. Mum said so.\nStayed in tonight and played.\nHome before dark, like I promised.\nPlayed inside till bedtime.\nHome tonight. I got to stay up a little.\nStayed in. I helped with dinner.");
    }

    static W choseEarly() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.chose.early",
                "Early night for me. I'm worn out.\nAn early night. I need the rest.\nStraight home for an early night.\nEarly to bed tonight.\nToo tired for anything. Early night.\nI could hardly keep my eyes open. Home to bed.\nNo evening out for me tonight. Sleep.\nYawned my way home.\nBed before everyone else tonight."),
                Tr.s("screen.dynamicvillages.diary.w.chose.early.hard", "Early night. Big day tomorrow.\nEarly to bed. I want to be fresh for work.\nEarly night. Up early again tomorrow."),
                Tr.s("screen.dynamicvillages.diary.w.chose.early.easy", "Early night. Bed is the best place.\nEarly to bed. Lovely.\nAn early night. Bliss."),
                null, null, null, null, null);
    }

    static String choseUnreachable(String plan) {
        return Tr.s("screen.dynamicvillages.diary.w.chose.unreachable",
                "Wanted to go out, but couldn't find the way. Did %1$s instead.\nCouldn't get where I wanted tonight, so: %1$s.\nThe way was blocked tonight. %1$s it was.\nCouldn't reach my spot. Settled for %1$s.\nI set out, turned back, and it became %1$s.\nNo way through tonight, so I settled for %1$s.", plan);
    }

    static String choseFullHome(String place) {
        return Tr.s("screen.dynamicvillages.diary.w.chose.full_home",
                "%1$s was packed, so I stayed home.\n%1$s was full tonight. Home it is.\nNo room at %1$s. Stayed in.\n%1$s was too busy. Home, then.\nNot a seat left at %1$s. I turned around and went home.\n%1$s had people in the doorway. Home was quieter.", place);
    }

    static String choseFull(String place, String plan) {
        return Tr.s("screen.dynamicvillages.diary.w.chose.full",
                "%1$s was packed, so I went to %2$s.\n%1$s was full tonight. Off to %2$s instead.\nNo room at %1$s. Tried %2$s.\n%1$s was too busy, so %2$s it was.\nNot a seat left at %1$s. I went to %2$s.\n%1$s had people in the doorway. I chose %2$s.", place, plan);
    }

    /** The evening was over and it had not been at the place it chose (on the way, no way in, or no room left there). */
    static String choseMissed(String place) {
        return Tr.s("screen.dynamicvillages.diary.w.chose.missed",
                "I wanted to go to %1$s tonight. It didn't happen.\nI meant to go to %1$s. Not tonight, in the end.\nNo evening at %1$s for me after all.\n%1$s will have to wait for another night.\nAn evening at %1$s was the plan. It stayed a plan.\nI had my mind on %1$s tonight, but it wasn't to be.", place);
    }

    /** The same for a visit: also when it knocked and nobody opened. */
    static String choseMissedVisit() {
        return Tr.s("screen.dynamicvillages.diary.w.chose.missed_visit",
                "I wanted to see a neighbour tonight. It didn't happen.\nI meant to go visiting. Not tonight, in the end.\nNo visit for me after all.\nMy visit will have to wait for another night.\nA visit was the plan. It stayed a plan.\nI had a visit in mind tonight, but it wasn't to be.");
    }

    /** The same for a bard who meant to play at the tavern. */
    static String choseMissedPlaying() {
        return Tr.s("screen.dynamicvillages.diary.w.chose.missed_playing",
                "I wanted to play at the tavern tonight. It didn't happen.\nI meant to play tonight. It never came to that.\nNo music from me at the tavern after all.\nMy songs will have to wait for another night.\nAn evening of music was the plan. It stayed a plan.\nI had my songs ready tonight, but it wasn't to be.");
    }

    /** ... and where it was that evening after all. */
    static String choseInstead(String place) {
        return Tr.s("screen.dynamicvillages.diary.w.chose.instead",
                "I went to %1$s instead.\nI ended up at %1$s.\nSo I tried %1$s.\nThe evening took me to %1$s.\nI spent some time at %1$s instead.", place);
    }

    /** An evening in for somebody who may have no home to spend it in. */
    static String choseNoHome() {
        return Tr.s("screen.dynamicvillages.diary.w.chose.no_home",
                "No evening out for me tonight.\nA quiet evening, all on my own.\nI kept to myself tonight.\nNothing planned tonight.\nThe others went out tonight. I didn't.\nAn evening of doing nothing much.\nNot out tonight. I didn't feel like it.\nA slow evening. I went nowhere special.\nNo tavern, no visits. Just a quiet evening.\nI sat down somewhere quiet and let the evening go by.");
    }

    static W choseHomebody() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.chose.homebody",
                "Stayed home again this week.\nHome again tonight. I like it there.\nAnother night in. My kind of week.\nHome again. It suits me.\nHome again. Out there can wait.\nAnother evening between my own four walls.\nI've been staying in a lot. It's nice.\nHome tonight. I'm in a stay at home sort of mood."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.chose.homebody.chatty", "Stayed in again. Not in the mood for people this week.\nHome again. Even I need a rest from talking.\nHome again. I'll go out soon, I promise myself.\nIn tonight. I talked to the furniture."),
                Tr.s("screen.dynamicvillages.diary.w.chose.homebody.quiet", "Stayed in again. I like my own company.\nHome again. Just me. Perfect.\nAnother night home. Lovely and quiet.\nHome once more. The best company I know.\nIn again. The door stays shut."),
                null, null, null);
    }

    static W choseFavTavern() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.chose.fav_tavern",
                "Off to the tavern, my usual.\nThe tavern, of course. My spot.\nWhere else? The tavern.\nMy usual seat at the tavern.\nThe tavern, like always.\nTavern tonight. As if I'd go anywhere else.\nThe tavern keeps a stool warm for me.\nMy feet know the way to the tavern.\nBack at the tavern, where I belong.\nAnother evening at my tavern."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.chose.fav_tavern.chatty", "The tavern again. It's my place!\nTavern! Everyone knows me there.\nThe tavern! I had three chats before I sat down.\nMy tavern, my people!\nOff to the tavern. They'd miss me otherwise!\nThe tavern, as always. I know everybody's story there."),
                Tr.s("screen.dynamicvillages.diary.w.chose.fav_tavern.quiet", "The tavern, my corner, my drink. That's all I need.\nThe tavern again. They know to leave me be.\nMy usual tavern evening. I sit, I sip, I listen.\nThe tavern. I like the noise when I'm not in it."),
                null, null, null);
    }

    static String choseFavLibrary() {
        return Tr.s("screen.dynamicvillages.diary.w.chose.fav_library",
                "The library, my favourite. I needed quiet.\nOff to the library, as always.\nMy evening at the library, as usual.\nThe library. My happy place.\nA book, a chair, the library. My kind of evening.\nThe library tonight. I've a chapter to finish.\nBack among the books, where I like it best.\nMy evening belongs to the library.\nThe shelves were waiting for me.");
    }

    static String choseFavVisit() {
        return Tr.s("screen.dynamicvillages.diary.w.chose.fav_visit",
                "Went visiting, as I like to.\nVisiting neighbours. My favourite kind of evening.\nOut visiting, like always.\nPopped round to a neighbour's, as usual.\nKnocked on a neighbour's door. I always do.\nMy evenings are for visiting.\nOff to see how the neighbours are.\nA visit tonight. I like other people's kitchens.\nI'd rather visit than sit at home.");
    }

    static String choseFavHome() {
        return Tr.s("screen.dynamicvillages.diary.w.chose.fav_home",
                "A night at home. My favourite kind.\nHome, my favourite place.\nHome. Nowhere better.\nA cosy night in, as I like it.\nMy own chair, my own fire. Home.\nStraight home. Best evening there is.\nHome tonight, by choice.\nI like my evenings at home.\nHome, slippers, quiet.");
    }

    static String choseTavernNight() {
        return Tr.s("screen.dynamicvillages.diary.w.chose.tavern_night",
                "Tavern night! Everyone was out.\nTavern night. The whole village came out.\nIt's tavern night! Off I went.\nTavern night. Couldn't miss it.\nTavern night! The whole street was on its way.\nTonight everyone goes to the tavern, so I went too.\nTavern night. I put on a clean shirt.\nTavern night, the best one of the week.");
    }

    static String choseQuietNight() {
        return Tr.s("screen.dynamicvillages.diary.w.chose.quiet_night",
                "A quiet night in the village. Stayed home.\nThe village was quiet tonight, so I stayed in.\nNothing on tonight. Home it was.\nA sleepy night in the village. Stayed in.\nHardly a soul outside tonight. I stayed in.\nA still evening. Home was the place for it.\nQuiet streets tonight. I kept to my chair.\nThe village went to bed early. So did my plans.\nA calm night all round. Stayed in.");
    }

    static W choseTavern() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.chose.tavern",
                "Felt like the tavern tonight.\nFancied the tavern tonight.\nThe tavern, for the evening.\nOff to the tavern tonight.\nA drink at the tavern, why not.\nI ended up at the tavern tonight.\nTonight called for a drink.\nThe tavern looked warm, so in I went.\nTavern tonight. It beats my own chair."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.chose.tavern.chatty", "Felt like company. Off to the tavern!\nTavern! I need people tonight.\nThe tavern, where all the talk is!\nTavern tonight! I had news to share.\nI could hear the tavern from my door. How could I not go?"),
                Tr.s("screen.dynamicvillages.diary.w.chose.tavern.quiet", "Went to the tavern. I found a corner.\nThe tavern tonight. Not too long.\nBraved the tavern tonight.\nThe tavern tonight. A small table for one.\nTavern tonight. I listened more than I talked."),
                null, null, null);
    }

    static W choseLibrary() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.chose.library",
                "Felt like reading tonight.\nAn evening with a book.\nOff to the library tonight.\nThe library, for some reading.\nWent to look for a good book tonight.\nA bit of reading before bed, at the library.\nThe library tonight. It smells of paper there.\nBooks tonight."),
                null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.chose.library.quiet", "Some quiet at the library. Just what I needed.\nThe library. Quiet at last.\nThe library tonight. Everyone whispers there. Perfect.\nBooks and silence. A good choice."),
                null, null, null);
    }

    static W choseVisit() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.chose.visit",
                "Went to see a neighbour.\nPaid a neighbour a visit.\nOff to a neighbour's tonight.\nVisited a neighbour for the evening.\nWent next door for the evening.\nSpent tonight in somebody else's best chair.\nThought I'd look in on a neighbour.\nA neighbour's tonight. It beats sitting alone."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.chose.visit.chatty", "Dropped in on the neighbours!\nVisiting! So much to catch up on.\nA neighbour's place, for a long chat.\nWent visiting. I brought plenty to talk about.\nKnock knock! I went to see the neighbours."),
                null, null, null, null);
    }

    static W choseHome() {
        return new W(Tr.s("screen.dynamicvillages.diary.w.chose.home",
                "Stayed home tonight.\nA night in.\nHome for the evening.\nAn evening at home tonight.\nStayed in tonight.\nHome tonight. Nothing special.\nStayed at home and pottered about.\nA plain evening in.\nHome tonight, and glad of it.\nKept to my own house tonight."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.chose.home.chatty", "Stayed home tonight. A bit dull.\nHome tonight. I'll miss the chatter.\nHome tonight. I nearly went out twice.\nA night in. I'm saving my stories for tomorrow."),
                Tr.s("screen.dynamicvillages.diary.w.chose.home.quiet", "Stayed home. Just how I like it.\nHome tonight. Peace.\nA night in, on my own. Good.\nHome tonight. The best sort of evening.\nIn tonight, with the door shut."),
                null, null, null);
    }
}
