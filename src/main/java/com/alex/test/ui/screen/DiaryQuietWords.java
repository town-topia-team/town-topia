package com.alex.test.ui.screen;

import com.alex.test.Tr;

import javax.annotation.Nullable;

/**
 * The days after somebody close died or was carried off, and while the kidnappers still have somebody close
 * (docs/features/village-life/2026-12-28-diary-polish-review.plan.md round 3): one line that names them, and everyday lines
 * without a joke. The day somebody close is free again. One key a line, every wording on its own line of the text, as in
 * {@link DiaryWords}. What each may claim stands on the sheet in 2026-12-28-honest-diary.md. How long ago it was is never
 * said: the news may have come a morning late.
 */
final class DiaryQuietWords {

    private DiaryQuietWords() {}

    /** Plain wordings, and a child's. */
    private static DiaryWords.W plain(String plain, @Nullable String child) {
        return new DiaryWords.W(plain, null, null, null, null, null, null, child);
    }

    // ---------------------------------------------------------------------
    // The one line a day that names them
    // ---------------------------------------------------------------------

    /** Somebody close died in the last days ({@code who}: CHILD, PARENT, HOUSEMATE, FRIEND). */
    static DiaryWords.W lost(String who, String name) {
        return switch (who) {
            case "CHILD" -> plain(Tr.s("screen.dynamicvillages.diary.w.quiet.lost_child",
                    "I said %1$s's name out loud, just to hear it.\nMy %1$s. I'd give anything for one more day.\n%1$s should be here. I can't think past that.\n"
                            + "I keep listening for %1$s.\nNobody should have to write this about their own child. I miss %1$s.", name), null);
            case "PARENT" -> plain(Tr.s("screen.dynamicvillages.diary.w.quiet.lost_parent",
                    "I miss %1$s. I keep wanting to ask what they would do.\nThere's so much I still wanted to ask %1$s.\n"
                            + "I try to think of what %1$s would say to me now.\n%1$s is in everything I know how to do.", name),
                    Tr.s("screen.dynamicvillages.diary.w.quiet.lost_parent.child",
                            "I miss %1$s. I want them back.\nI talk to %1$s in my head. That helps a bit.\nI want to tell %1$s everything, and I can't.\n"
                                    + "I'm trying to be brave. %1$s would like that.", name));
            case "HOUSEMATE" -> plain(Tr.s("screen.dynamicvillages.diary.w.quiet.lost_home",
                    "Home is too quiet without %1$s.\nI keep expecting %1$s to come in.\nI nearly said hello to %1$s. Then I remembered.\n"
                            + "%1$s was part of every day. I'm not used to this yet.\nIt's the small things. All of them remind me of %1$s.", name),
                    Tr.s("screen.dynamicvillages.diary.w.quiet.lost_home.child",
                            "It's so quiet without %1$s.\nI keep thinking %1$s will come back. But that's not how it works.\nI miss %1$s. A lot.", name));
            default -> plain(Tr.s("screen.dynamicvillages.diary.w.quiet.lost_friend",
                    "I had something to tell %1$s. Then I remembered.\nI miss talking with %1$s.\nThere are things only %1$s would understand. I'm keeping them for now.\n"
                            + "A friend like %1$s doesn't come along every day.\nI keep looking for %1$s when I'm out and about.", name),
                    Tr.s("screen.dynamicvillages.diary.w.quiet.lost_friend.child",
                            "I miss my friend %1$s.\nI still have things to tell %1$s.\nI don't want another friend. I want %1$s.", name));
        };
    }

    /** Somebody close was carried off for good in the last days: gone, and nobody can fetch them back. */
    static DiaryWords.W away(String who, String name) {
        return switch (who) {
            case "CHILD" -> plain(Tr.s("screen.dynamicvillages.diary.w.quiet.away_child",
                    "Where is my %1$s now? I can't stop asking myself.\nI hope somebody is kind to %1$s, wherever that is.\n"
                            + "They took my %1$s. I don't know how to write about anything else.\nI still listen for %1$s.", name), null);
            case "PARENT" -> plain(Tr.s("screen.dynamicvillages.diary.w.quiet.away_parent",
                    "I wonder if %1$s is thinking of me, too.\nThey took %1$s from me. I'm still angry about it.\n"
                            + "I keep going, the way %1$s would want me to.\nI hope %1$s knows how much I miss them.", name),
                    Tr.s("screen.dynamicvillages.diary.w.quiet.away_parent.child",
                            "I want %1$s to come back.\nI hope %1$s isn't scared.\nI'm going to be brave, for %1$s.", name));
            case "HOUSEMATE" -> plain(Tr.s("screen.dynamicvillages.diary.w.quiet.away_home",
                    "It's too quiet at home without %1$s.\nI wonder where %1$s is now.\nThe kidnappers took a piece of home with them when they took %1$s.\n"
                            + "I keep expecting %1$s to come in.", name),
                    Tr.s("screen.dynamicvillages.diary.w.quiet.away_home.child",
                            "Home is too quiet. I miss %1$s.\nI hope %1$s has somewhere warm to sleep.\nThe kidnappers took %1$s. That's not fair.", name));
            default -> plain(Tr.s("screen.dynamicvillages.diary.w.quiet.away_friend",
                    "I wonder where %1$s is now. I hope there's somebody to talk to.\nI keep saving things up to tell %1$s.\n"
                            + "The kidnappers took my friend. I can't get used to the village without %1$s.\nI miss %1$s. I hope they're all right, wherever that is.", name),
                    Tr.s("screen.dynamicvillages.diary.w.quiet.away_friend.child",
                            "The kidnappers took my friend %1$s. That's so mean.\nI hope %1$s still thinks of me.\nI miss %1$s. So, so much.", name));
        };
    }

    /** The kidnappers caught somebody close the day before and still have them: it can still end well. */
    static DiaryWords.W held(String name) {
        return plain(Tr.s("screen.dynamicvillages.diary.w.quiet.held",
                "%1$s is still with the kidnappers. I can't think straight.\nStill no %1$s. Please, somebody go and get them back.\n"
                        + "The kidnappers still have %1$s. How am I supposed to do anything today?\nMy first thought was %1$s. Somebody has to bring them back.\n"
                        + "Every time somebody comes by I hope it's %1$s.", name),
                Tr.s("screen.dynamicvillages.diary.w.quiet.held.child",
                        "The kidnappers still have %1$s. I want somebody brave to go there.\n%1$s still isn't back. I'm scared.\nI don't want to do anything. I want %1$s back.", name));
    }

    // ---------------------------------------------------------------------
    // Everyday lines on such a day
    // ---------------------------------------------------------------------

    /** Waking, at any hour and anywhere. */
    static DiaryWords.W wake() {
        return plain(Tr.s("screen.dynamicvillages.diary.w.quiet.wake",
                "Up. I didn't feel like it.\nAwake. It took a moment, and then I remembered.\nGot up, because that's what you do.\nUp. One foot, then the other.\n"
                        + "Awake, and heavy-hearted.\nGot up. It's a quiet sort of waking.\nAwake. My head was full of thoughts already.\nUp. I'd rather have gone on sleeping."),
                Tr.s("screen.dynamicvillages.diary.w.quiet.wake.child",
                        "I'm awake. I'm still sad.\nGot up. My tummy feels funny.\nI'm up. I want a hug.\nAwake. I didn't want to be."));
    }

    /** To work, or back to it; {@code watch}: a guard's, archer's or mage's. */
    static DiaryWords.W work(boolean watch) {
        return watch ? plain(Tr.s("screen.dynamicvillages.diary.w.quiet.watch",
                "On watch. That leaves a lot of room for thinking.\nTook my post. Somebody has to keep the others safe.\n"
                        + "On watch. I'd rather be out here than alone with my thoughts.\nMy watch. I didn't feel like it, and I went anyway.\n"
                        + "Out on watch. One look, then the next."), null)
                : plain(Tr.s("screen.dynamicvillages.diary.w.quiet.work",
                "To work. It gives my hands something to do.\nWent to work. It's better than sitting still.\nWork, because the day doesn't wait.\n"
                        + "To work. My heart wasn't in it.\nWork. One thing, then the next.\nI didn't feel like working. I went anyway.\n"
                        + "Work again. It keeps my thoughts in one place."),
                Tr.s("screen.dynamicvillages.diary.w.quiet.work.child",
                        "School. I was quiet.\nOff to school. I didn't feel like it.\nSchool. My head was somewhere else.\nTo school. It's better than being sad all alone."));
    }

    static DiaryWords.W workDone() {
        return plain(Tr.s("screen.dynamicvillages.diary.w.quiet.work_done",
                "One job done. It kept my hands busy.\nGot something done. That's something.\nOne thing done. I'll take it.\nOne job finished. Now the next one."), null);
    }

    /** Better at its work; {@code skill} = "cooking", null when it has no name. */
    static DiaryWords.W better(@Nullable String skill) {
        return skill == null ? plain(Tr.s("screen.dynamicvillages.diary.w.quiet.better",
                "I'm getting better at my work. On another day I'd be glad about it.\nBetter at my work now. I'll be pleased about that later.\n"
                        + "Got a little better at my work. I noticed, that's all."), null)
                : plain(Tr.s("screen.dynamicvillages.diary.w.quiet.better_at",
                "I'm getting better at %1$s. On another day I'd be glad about it.\nI'm better at %1$s now. I'll be pleased about that later.\n"
                        + "Got a little better at %1$s. I noticed, that's all.", skill), null);
    }

    /** What it put away: "40 loaves of bread". */
    static DiaryWords.W haul(String things) {
        return plain(Tr.s("screen.dynamicvillages.diary.w.quiet.haul",
                "Put away %1$s.\n%1$s in storage today.\nBrought in %1$s.\n%1$s, put away. That's done, at least.\n%1$s today. The work doesn't stop.", things), null);
    }

    static DiaryWords.W rain() {
        return plain(Tr.s("screen.dynamicvillages.diary.w.quiet.rain",
                "Rain. It suits the day.\nIt rained. I let it.\nRain. I hardly looked up.\nIt rained. The sky looks the way I feel.\nRain. It made everything quieter."),
                Tr.s("screen.dynamicvillages.diary.w.quiet.rain.child", "It rained. I think the sky is sad, too.\nRain. I didn't want to jump in the puddles."));
    }

    static DiaryWords.W storm() {
        return plain(Tr.s("screen.dynamicvillages.diary.w.quiet.storm",
                "A storm. I hardly looked up.\nThunder. For once I don't mind the noise.\nA storm. It goes with the day.\nA storm. Let it be loud. I'm not."),
                Tr.s("screen.dynamicvillages.diary.w.quiet.storm.child", "There was a storm. I didn't like it.\nThunder. I wanted somebody to hold my hand."));
    }

    static DiaryWords.W met(String name) {
        return plain(Tr.s("screen.dynamicvillages.diary.w.quiet.met",
                "First talk with %1$s. I wasn't at my best.\nTalked with %1$s for the first time. On another day I'd have said more.\n"
                        + "%1$s and I talked for the first time. I was glad of the company.\nA first talk with %1$s. It took my mind off things for a while.", name),
                Tr.s("screen.dynamicvillages.diary.w.quiet.met.child",
                        "Talked with %1$s for the first time. I was a bit quiet.\n%1$s and I talked for the first time. That was nice.", name));
    }

    /** Told {@code child} the story of {@code about} at bedtime. */
    static DiaryWords.W story(String child, String about) {
        return plain(Tr.s("screen.dynamicvillages.diary.w.quiet.story",
                "Told %1$s the story of %2$s. It did me good, too.\nTold %1$s about %2$s. My voice held up.\nTold %1$s about %2$s. The short version.", child, about), null);
    }

    /** Awake in the night, and trying again; there may be no bed. */
    static DiaryWords.W sleepAgain() {
        return plain(Tr.s("screen.dynamicvillages.diary.w.quiet.sleep_again",
                "Lay down again. Sleep took its time.\nTried to sleep some more.\nBack to sleep, or nearly.\nClosed my eyes again. My thoughts stayed open."),
                Tr.s("screen.dynamicvillages.diary.w.quiet.sleep_again.child", "Tried to sleep again. I thought of nice things.\nClosed my eyes again. Tight."));
    }

    /** Where it spends the evening ({@code CHOSE plan}). */
    static DiaryWords.W evening(String plan) {
        return switch (plan) {
            case "TAVERN" -> plain(Tr.s("screen.dynamicvillages.diary.w.quiet.tavern",
                    "The tavern tonight. I didn't feel like staying in.\nAn evening at the tavern. I wasn't much company.\nWent to the tavern. I didn't want to be alone.\n"
                            + "The tavern tonight. I hoped it would take my mind off things.\nTo the tavern. Not for the drink. Just to be somewhere."), null);
            case "LIBRARY" -> plain(Tr.s("screen.dynamicvillages.diary.w.quiet.library",
                    "The library tonight. It's quiet there, and so am I.\nTo the library. Other people's words, instead of mine.\nThe library tonight. I hoped it would take my mind off things.\n"
                            + "An evening at the library. My thoughts kept wandering off."), null);
            case "VISIT" -> plain(Tr.s("screen.dynamicvillages.diary.w.quiet.visit",
                    "Went to see a neighbour. I didn't want to be alone.\nA neighbour's tonight. It's good to be somewhere else for a while.\nVisited a neighbour. I didn't have much to say."), null);
            default -> plain(Tr.s("screen.dynamicvillages.diary.w.quiet.evening_home",
                    "Home tonight. I didn't feel like company.\nStayed in. I wanted it quiet.\nAn evening in, with my thoughts.\nHome tonight. I don't want to be anywhere else.\nStayed in tonight. Going out can wait."),
                    Tr.s("screen.dynamicvillages.diary.w.quiet.evening_home.child", "Home tonight. I want a hug.\nStayed home. I was quiet.\nHome for the evening. I didn't want to play."));
        };
    }

    /** An early night; somebody without a bed gets those without the word. */
    static DiaryWords.W early() {
        return plain(Tr.s("screen.dynamicvillages.diary.w.quiet.early",
                "Early night. I'm tired of today.\nAn early night. There was nothing left in me.\nEarly to bed. I didn't want to see anybody.\nEarly night. The sooner it's tomorrow, the better."), null);
    }

    static DiaryWords.W free() {
        return plain(Tr.s("screen.dynamicvillages.diary.w.quiet.free",
                "Some time to myself. My thoughts went where they wanted.\nHad a break. I didn't do anything with it.\nA little rest. It was quiet, and so was I.\n"
                        + "Some free time. I don't know what to do with it right now.\nTook a while to breathe.\nA pause. I needed one."),
                Tr.s("screen.dynamicvillages.diary.w.quiet.free.child",
                        "Free time. It wasn't as much fun as it used to be.\nHad free time. I thought about things.\nI tried to have fun. It worked a little."));
    }

    static DiaryWords.W ate(String food) {
        return plain(Tr.s("screen.dynamicvillages.diary.w.quiet.ate",
                "Ate some %1$s. I hardly noticed.\nSome %1$s. You have to eat.\nHad some %1$s and went on.\nSome %1$s. My head was somewhere else.\nAte some %1$s, because it was time to eat.", food),
                Tr.s("screen.dynamicvillages.diary.w.quiet.ate.child",
                        "I ate some %1$s. I didn't really taste it.\nI ate my %1$s. It helped a little.\nHad some %1$s. I was quiet the whole time.", food));
    }

    /** Every meal of the day in one line. */
    static DiaryWords.W mealDay(String times, String foods) {
        return plain(Tr.s("screen.dynamicvillages.diary.w.quiet.meal_day",
                "Ate %1$s: %2$s. I couldn't tell you how it was.\nAte %1$s, because you have to: %2$s.\nMy meals: %2$s. My thoughts were elsewhere.\n"
                        + "I ate: %2$s. That's all there is to say.\nAte %1$s and hardly noticed: %2$s.", times, foods),
                Tr.s("screen.dynamicvillages.diary.w.quiet.meal_day.child",
                        "I ate %1$s: %2$s. I tried to eat it all.\nI had %2$s. It tasted a bit sad.", times, foods));
    }

    static DiaryWords.W talked(String name) {
        return plain(Tr.s("screen.dynamicvillages.diary.w.quiet.talked",
                "Talked with %1$s. It helped a little.\nA few words with %1$s. I wasn't much company.\nTalked with %1$s. For a while I thought of something else.\n"
                        + "Stopped for a word with %1$s. I was glad of it.\nA chat with %1$s. It was good not to be alone with my thoughts.", name),
                Tr.s("screen.dynamicvillages.diary.w.quiet.talked.child",
                        "Talked with %1$s. That was nice.\nTalked with %1$s. I felt a bit better after.\nI talked with %1$s, but not much.", name));
    }

    static DiaryWords.W friend(String name) {
        return plain(Tr.s("screen.dynamicvillages.diary.w.quiet.friend",
                "Talked with %1$s. I'm so glad we have each other.\n%1$s and I talked. It's good to have a friend right now.\nA talk with %1$s. It was just what I needed.\n"
                        + "With %1$s I don't have to pretend I'm fine.", name),
                Tr.s("screen.dynamicvillages.diary.w.quiet.friend.child",
                        "%1$s is my friend. That helps.\nTalked with %1$s. I'm glad I've got a friend.", name));
    }

    static DiaryWords.W night() {
        return plain(Tr.s("screen.dynamicvillages.diary.w.quiet.night",
                "One day at a time.\nThat was today. Now for the next one.\nI got through the day. That's enough.\nIt's quiet. I'll let it be quiet.\nI'll try to do better tomorrow.\n"
                        + "Some days you just get through.\nI'm tired in a way that sleep doesn't help.\nI did what I had to do. My heart wasn't in it.\n"
                        + "I'll keep going. That's all I know for now.\nNot much to write. A lot to think about."),
                Tr.s("screen.dynamicvillages.diary.w.quiet.night.child",
                        "I want to dream of something nice.\nI'm still a bit sad.\nTomorrow will be better. I think.\nI want an extra blanket and no bad dreams.\nI was brave today. A bit."));
    }

    static DiaryWords.W title() {
        return plain(Tr.s("screen.dynamicvillages.diary.w.quiet.title",
                "A quiet day\nOne day at a time\nA day of few words\nNot much to say\nA day for thinking\nGetting through the day\nA slow, heavy day\nOne foot, then the other\nMissing somebody"),
                Tr.s("screen.dynamicvillages.diary.w.quiet.title.child",
                        "A quiet day\nI want a hug\nNot a fun day\nMissing somebody\nA day for being brave"));
    }

    // ---------------------------------------------------------------------
    // Somebody close is free again (it may not be home yet)
    // ---------------------------------------------------------------------

    static String titleBack() {
        return Tr.s("screen.dynamicvillages.diary.w.title.back",
                "The best news\nGood news at last\nWhat a relief\nA weight off my heart\nAll that worry, over\nThe day I could breathe");
    }

    static String titleBackOf(String name) {
        return Tr.s("screen.dynamicvillages.diary.w.title.back_of",
                "%1$s is free\nGood news about %1$s\nThank goodness, %1$s\nSafe from them: %1$s\nThey don't have %1$s", name);
    }

    static DiaryWords.W nightBack(String name) {
        return plain(Tr.s("screen.dynamicvillages.diary.w.night.back",
                "%1$s is free. I'll sleep well on that.\nThe kidnappers don't have %1$s any more. I couldn't ask for more.\nI was so worried about %1$s. Now I can breathe.\n"
                        + "%1$s is free. Everything else can wait.\nThis page is one to keep. %1$s got away.\nWhat would I do without %1$s? Good thing I don't have to find out.\n"
                        + "It was a bad dream with a good end. %1$s is free.", name),
                Tr.s("screen.dynamicvillages.diary.w.night.back.child",
                        "%1$s is free! I knew it!\nThe kidnappers lost! %1$s is free!\nI'm so happy that %1$s is free.", name));
    }

    // ---------------------------------------------------------------------
    // Knocked down and saved
    // ---------------------------------------------------------------------

    /** It lay on the ground and could not get up; the Cleric {@code name} got it back on its feet. */
    static DiaryWords.W saved(String name) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.moment.saved",
                        "I was down on the ground and couldn't get up. %1$s got me back on my feet.\nI went down. Then %1$s was there and helped me up.\n"
                                + "That was close. Without %1$s I wouldn't be writing this.\nI thought that was it. %1$s didn't think so.\n"
                                + "%1$s saved my life. I don't know how to write that any bigger.\nI owe %1$s my life. I won't forget it.", name),
                Tr.s("screen.dynamicvillages.diary.w.moment.saved.hard",
                        "Knocked off my feet, and back on them, thanks to %1$s. I've still got things to do.", name),
                Tr.s("screen.dynamicvillages.diary.w.moment.saved.easy",
                        "I was lying on the ground, and for once I didn't like lying down. %1$s got me up.", name),
                Tr.s("screen.dynamicvillages.diary.w.moment.saved.chatty",
                        "%1$s saved my life! I'm going to tell everybody, and then tell them all over!", name),
                Tr.s("screen.dynamicvillages.diary.w.moment.saved.quiet",
                        "%1$s got me back on my feet. I said thank you. It didn't feel like enough.", name),
                Tr.s("screen.dynamicvillages.diary.w.moment.saved.quick",
                        "Down, and up again, all thanks to %1$s. My heart's still racing.", name),
                Tr.s("screen.dynamicvillages.diary.w.moment.saved.steady",
                        "I was down. %1$s helped me up. One breath, then the next.", name),
                Tr.s("screen.dynamicvillages.diary.w.moment.saved.child",
                        "I fell down and couldn't get up! %1$s saved me!\n%1$s got me up again! My hero!", name));
    }
}
