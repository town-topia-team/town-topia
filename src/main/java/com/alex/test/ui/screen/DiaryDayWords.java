package com.alex.test.ui.screen;

import com.alex.test.Tr;

/**
 * Words for the whole day: its meals in one line (diary characters round 5), what the villager did at work (round 6)
 * and what it remembers of earlier days (round 7). docs/features/village-life/2026-12-21-diary-characters.plan.md
 */
final class DiaryDayWords {

    private DiaryDayWords() {}

    // ---------------------------------------------------------------------
    // What a guard, an archer or a mage does off duty (diary polish round 2)
    // ---------------------------------------------------------------------

    /** Drill at the Barracks: at a stand, with another one or alone, so none of these. */
    static DiaryWords.W drill() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.drill",
                        "Drill at the barracks. My arms know the moves by now.\nWent through my moves at the barracks.\nDrill. I counted my swings until I lost count.\nTrained at the barracks for a bit."
                                + "\nDrill. Feet first, then the arms. I used to forget the feet.\nPractised at the barracks. If I'm lucky, I'll never need it.\nDrill. One move, until it's boring. Then once more."
                                + "\nSome drill, to keep my arms awake.\nDrill time. My shoulders have opinions about it.\nPractised at the barracks. Swing, breathe, swing."),
                Tr.s("screen.dynamicvillages.diary.w.drill.hard",
                        "Drill! One more set, and one after that.\nTrained hard at the barracks. It has to hurt a little.\nDrill at the barracks. Nobody gets better by sitting."),
                Tr.s("screen.dynamicvillages.diary.w.drill.easy",
                        "Drill. I took the breaks seriously.\nTrained a little at the barracks. Standing still is also a move.\nDrill. My arms went, I followed."),
                Tr.s("screen.dynamicvillages.diary.w.drill.chatty",
                        "Drill at the barracks! I'd tell you every move, but there's no room on the page!\nDrill! I shout the moves out loud. It helps. Me, at least."),
                Tr.s("screen.dynamicvillages.diary.w.drill.quiet",
                        "Drill. Only my breath and my feet.\nPractised at the barracks. No words needed."),
                null, null, null);
    }

    /** An archer at the Archery Range. How well it shot, the book does not know. */
    static DiaryWords.W range() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.range",
                        "Practised at the range. Breathe in, breathe out, let go.\nTime at the archery range, me and my bow.\nTarget practice. The target never complains.\nAt the range with my bow. One arrow, then the next."
                                + "\nPractised my aim. I'm not saying how it went.\nTarget practice. I talk to the arrows. They don't listen.\nBow practice. Slow hands, quick eyes.\nWent to the range to keep my aim awake."
                                + "\nAt the range. My fingers will feel it tomorrow.\nTarget practice. It's a long way to such a small circle."),
                Tr.s("screen.dynamicvillages.diary.w.range.hard",
                        "At the range. Again, and again, and again.\nTarget practice. Good enough isn't."),
                Tr.s("screen.dynamicvillages.diary.w.range.easy",
                        "At the range. No hurry. The target isn't going anywhere.\nSome target practice, with long looks in between."),
                Tr.s("screen.dynamicvillages.diary.w.range.chatty",
                        "Target practice! Ask me about it! Really, ask me!"),
                Tr.s("screen.dynamicvillages.diary.w.range.quiet",
                        "At the range. It's quiet there between two arrows."),
                null, null, null);
    }

    /** A mage studies at a table, a lectern or a bookshelf: standing, with nothing in its hands. */
    static DiaryWords.W study() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.study",
                        "Studied my magic for a while.\nStudied. I nearly understood something.\nTime to study. The more I learn, the less I know.\nSome study. My head hums a little.\nStudied my spells. One of them is only pretending to be easy."
                                + "\nStudy time. There's a lot of standing in magic.\nStudied, and still have my eyebrows. A good sign.\nA while with my magic, just thinking.\nStudied one tricky spell. We're not friends yet.\nWent over my spells, the hard ones first."),
                Tr.s("screen.dynamicvillages.diary.w.study.hard",
                        "Studied until my head was full, and then a bit more.\nStudy. That spell will do as it's told one day."),
                Tr.s("screen.dynamicvillages.diary.w.study.easy",
                        "Studied a little. Magic can't be rushed. Luckily.\nSome study, with my eyes half closed. It counts."),
                Tr.s("screen.dynamicvillages.diary.w.study.chatty",
                        "Studied! I said the spells out loud, all the voices, too!"),
                Tr.s("screen.dynamicvillages.diary.w.study.quiet",
                        "Studied. Quiet, light, and my own thoughts."),
                null, null, null);
    }

    /** A mage casts practice bolts at a target. */
    static DiaryWords.W spells() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.spells",
                        "Practised my spells on a target. It was a brave target.\nSpell practice. One bolt, then the next.\nThrew a few spells at a target.\nTarget practice, with magic. My fingers tingle."
                                + "\nPractised my casting. It's all in the wrists.\nSpell practice. Bright, and nobody gets hurt.\nPractice makes a mage. So I practised.\nCast at a target for a while. It didn't say how I did."),
                Tr.s("screen.dynamicvillages.diary.w.spells.hard",
                        "Spell practice. Again, until my hands glow by themselves.\nPractised my bolts. And then practised them again."),
                Tr.s("screen.dynamicvillages.diary.w.spells.easy",
                        "Spell practice. The bolts do the running, not me."),
                null, null, null, null, null);
    }

    /** The day's meals in one line: times = "twice", "four times"; foods = "cookies, carrots and bread". */
    static DiaryWords.W mealDay(String times, String foods) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.meal.day",
                        "Ate %1$s: %2$s.\nAte %1$s today. %2$s.\nToday's meals: %2$s.\nWhat I ate today: %2$s.\n%2$s today. I ate %1$s.\nMy meals today: %2$s.\nOn my plate today: %2$s.\nI ate %1$s today: %2$s.\nFood today: %2$s.\nFed myself %1$s. %2$s."
                        + "\nThis is what went into me today: %2$s.\n%2$s. That was my eating for today.\nStopped to eat %1$s today: %2$s."
                        + "\nAte %1$s, and here's the list: %2$s.\n%2$s. My stomach has had an interesting day.\nFor the record, today I ate %2$s."
                        + "\nKept myself fed today: %2$s.\nAte %1$s today. In order of appearance: %2$s.\nIf anybody asks what I ate today: %2$s."
                        + "\n%2$s, all in one day.", times, foods),
                Tr.s("screen.dynamicvillages.diary.w.meal.day.hard",
                        "Stopped to eat %1$s: %2$s. No longer than I had to.\nAte %1$s, then on again: %2$s.\nFuel for today: %2$s.\nAte %1$s and worked it off again: %2$s."
                        + "\nAte %1$s so my arms wouldn't complain: %2$s.\n%2$s today. That's what my work runs on.\nAte %1$s and got on with it: %2$s."
                        + "\nMeals are breaks with a purpose. Today: %2$s.", times, foods),
                Tr.s("screen.dynamicvillages.diary.w.meal.day.easy",
                        "Ate %1$s, slowly: %2$s.\n%2$s today, and a happy sigh after each.\nTook my time over my meals: %2$s.\nAte %1$s. No rush, no crumbs left: %2$s."
                        + "\n%2$s today. Eating is my favourite kind of work.\nAte %1$s, and would have stayed longer: %2$s.\nToday's best ideas: %2$s."
                        + "", times, foods),
                Tr.s("screen.dynamicvillages.diary.w.meal.day.chatty",
                        "Ate %1$s today, and I'll tell you all about it: %2$s!\n%2$s! I talked with my mouth full, sorry.\nGuess what I ate today! %2$s!\nAte %1$s today: %2$s. Ask me which was best!"
                        + "\nToday's menu, for anybody who wants to hear it: %2$s!\n%2$s today! And I have an opinion on every bite.\nAte %1$s, and talked about it more often than that: %2$s!"
                        + "\nYou won't guess what I had today. All right: %2$s!", times, foods),
                Tr.s("screen.dynamicvillages.diary.w.meal.day.quiet",
                        "Ate %1$s and said little about it: %2$s.\n%2$s today. That's all.\nA few quiet meals: %2$s.\nAte %1$s, without fuss: %2$s."
                        + "\n%2$s today. I ate, I nodded, I went on.\nAte %1$s: %2$s. There isn't more to say.\nToday: %2$s. Quiet chewing."
                        + "\n%2$s. Enough for me.", times, foods),
                Tr.s("screen.dynamicvillages.diary.w.meal.day.quick",
                        "Ate %1$s, fast: %2$s.\n%2$s today. All gone.\nQuick bites today: %2$s.\nAte %1$s in no time: %2$s."
                        + "\n%2$s. None of it saw me coming.\nAte %1$s and hardly noticed: %2$s.\n%2$s today, quick as I could.\nToday's record eating: %2$s.", times, foods),
                Tr.s("screen.dynamicvillages.diary.w.meal.day.steady",
                        "Ate %1$s, as one should: %2$s.\n%2$s today. Proper meals, all of them.\nRegular meals today: %2$s.\nAte %1$s and chewed well: %2$s."
                        + "\nAte %1$s, one meal at a time: %2$s.\n%2$s today, each in its turn.\nA day is held up by its meals. Today: %2$s."
                        + "\nAte %1$s, and never in a hurry: %2$s.", times, foods),
                Tr.s("screen.dynamicvillages.diary.w.meal.day.child",
                        "I ate %1$s! %2$s!\nToday I ate %2$s. I'm getting big!\nI had %2$s! My tummy is round!\n"
                                + "I ate %1$s: %2$s. I want more tomorrow!"
                        + "\nToday my tummy got %2$s!\nI ate %1$s! I can remember all of it: %2$s!\n%2$s! I ate like a grown up!\nGuess what's inside me! %2$s!", times, foods));
    }

    /** The day's meals when they were all the same food. */
    static DiaryWords.W mealDaySame(String times, String food) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.meal.day_same",
                        "Ate %1$s, and every time it was %2$s.\n%2$s, %1$s today.\nNothing but %2$s today. Ate %1$s.\n"
                                + "%2$s all day. I ate %1$s.\nAte %1$s today: %2$s, and only %2$s.\nToday's menu: %2$s."
                        + "\n%2$s to start with, %2$s to end with. Ate %1$s.\n%2$s, whichever way I looked. Ate %1$s.\nAte %1$s. The answer was %2$s every time."
                        + "\n%2$s today, %1$s. My plate knows only one word.\nIf I'm made of what I eat, today I'm made of %2$s.\nA day of %2$s. Ate %1$s."
                        + "\nAte %1$s, and I could have written %2$s each time without looking.\n%2$s for this meal, %2$s for that one. Ate %1$s."
                        + "\nToday I had %2$s with nothing on the side. Ate %1$s.\n%2$s, %1$s. At least it was easy to remember.", times, food),
                Tr.s("screen.dynamicvillages.diary.w.meal.day_same.hard",
                        "%2$s, %1$s. It keeps me working.\nAte %1$s, always %2$s. No time to be picky."
                        + "\n%2$s, %1$s. Work doesn't ask what's for lunch.\nAte %1$s, all %2$s. It fills me up and I go on.", times, food),
                Tr.s("screen.dynamicvillages.diary.w.meal.day_same.easy",
                        "%2$s, %1$s. Why look for anything else?\n%2$s all day. Less to decide."
                        + "\n%2$s, %1$s. I didn't have to think once.\nAte %1$s, all %2$s. Choosing is tiring anyway.", times, food),
                Tr.s("screen.dynamicvillages.diary.w.meal.day_same.chatty",
                        "%2$s, %1$s today! I'm turning into %2$s!\nAte %1$s, and guess what? All of it %2$s!"
                        + "\nAte %1$s, and I can say it in one word: %2$s!\n%2$s and %2$s! I ran out of new ways to talk about %2$s!", times, food),
                Tr.s("screen.dynamicvillages.diary.w.meal.day_same.quiet",
                        "%2$s, %1$s today. I don't mind.\nAte %1$s, always %2$s. Simple."
                        + "\n%2$s, %1$s. No surprises.\nNothing but %2$s. That was all.", times, food),
                Tr.s("screen.dynamicvillages.diary.w.meal.day_same.quick",
                        "%2$s, %1$s. Quick and easy.\nGrabbed %2$s, %1$s today."
                        + "\n%2$s, %1$s. No time lost on choosing.\nAte %1$s: %2$s, go. %2$s, go.", times, food),
                Tr.s("screen.dynamicvillages.diary.w.meal.day_same.steady",
                        "%2$s, %1$s today. You know what you get.\nAte %1$s, always %2$s. I like things to stay the same."
                        + "\n%2$s, %1$s. I knew what was coming.\nA day with %2$s from end to end.", times, food),
                Tr.s("screen.dynamicvillages.diary.w.meal.day_same.child",
                        "I ate %2$s and %2$s and %2$s!\n%2$s, %1$s! I'm made of %2$s now!"
                        + "\nI had %2$s every single time!\n%2$s, %1$s! Tomorrow I'll look like %2$s!", times, food));
    }

    /** The day's favourite among its meals. */
    static String mealFavourite(String food) {
        return Tr.s("screen.dynamicvillages.diary.w.meal.day_favourite",
                "Best of all: %1$s, my favourite!\n%1$s, my favourite! That made my day.\n"
                        + "And one of them was my favourite: %1$s!\nI got my favourite, too: %1$s.\n"
                        + "Nothing beats %1$s, so that was a good one.\nMy favourite today: %1$s, as always.\n"
                        + "%1$s! My favourite. I ate that one slowly.\nThe best bite was the %1$s. My favourite!"
                        + "\nAnd the %1$s? My favourite!\nI had %1$s, too, and I love %1$s.\nI'd have walked a long way for the %1$s. My favourite."
                        + "\nI saved my biggest smile for the %1$s. My favourite!\nI hummed all through the %1$s. My favourite!\nOne word: %1$s. My favourite!"
                        + "\nGuess which one I liked best. %1$s, my favourite.\nMy favourite was there: %1$s. The rest was only food.", food);
    }

    /** Its favourite, on a day it ate nothing else. */
    static String mealFavouriteOnly() {
        return Tr.s("screen.dynamicvillages.diary.w.meal.day_favourite_only",
                "My favourite, so I'm not complaining.\nMy favourite. I could eat it every day.\nMy favourite, every time.\nIt's my favourite. Lucky me.\nMy favourite. I'd have had it again."
                        + "\nAnd I'd do it again. It's my favourite.\nMy favourite. Nobody heard me complain.\nLucky that it's my favourite."
                        + "\nA whole day of my favourite.\nGood thing I love it.");
    }

    /** The same food again, and what it would love instead: its favourite, which the kitchen has not made for a while. */
    static String mealWish(String food) {
        return Tr.s("screen.dynamicvillages.diary.w.meal.wish",
                "I would love some %1$s.\nIf only there were %1$s.\nI keep dreaming of %1$s.\nWhat I would give for %1$s!\n"
                        + "Is it too much to ask for %1$s?\nWe could do with some %1$s here."
                        + "\nI'd swap my shoes for some %1$s.\nA little %1$s would do wonders.\nMy stomach says %1$s whenever I ask it.\nI closed my eyes and pretended it was %1$s."
                        + "\nIf anybody has %1$s, I'm here.\nAll I can think of is %1$s.\nTomorrow, maybe, some %1$s.", food);
    }

    /** One of the day's foods was off. */
    static String mealBoring(String food) {
        return Tr.s("screen.dynamicvillages.diary.w.meal.day_boring",
                "I've had %1$s too often lately.\n%1$s again, though. My plate could do with something new.\nI know %1$s by heart by now.\n"
                        + "I could do without %1$s for a while.\nI wouldn't mind a week without %1$s.\nThe rest was fine. But %1$s, again?\n"
                        + "My tongue falls asleep at %1$s by now.", food);
    }

    static String mealBoringChild(String food) {
        return Tr.s("screen.dynamicvillages.diary.w.meal.day_boring.child",
                "%1$s again? Yuck.\nI don't want %1$s any more this week.\nNot %1$s again...\nI pushed the %1$s round my plate.", food);
    }

    static String mealSpoiled(String food) {
        return Tr.s("screen.dynamicvillages.diary.w.meal.day_spoiled",
                "The %1$s had gone off, though. Yuck.\nI shouldn't have eaten the %1$s. Spoiled.\n"
                        + "One bite too many: the %1$s had turned.\nThe %1$s tasted off. My stomach agrees.\n"
                        + "Something was wrong with the %1$s. Ugh."
                        + "\nThe %1$s had seen better days. So have I, now.\nI didn't look at the %1$s before I bit. I should have.\nThe %1$s tasted wrong. My stomach noticed first."
                        + "\nNever trust old %1$s.", food);
    }

    /** How often, from once up to twelve times; one a line, in order. */
    static String times() {
        return Tr.s("screen.dynamicvillages.diary.w.meal.times",
                "once\ntwice\nthree times\nfour times\nfive times\nsix times\nseven times\neight times\nnine times\nten times\n"
                        + "eleven times\ntwelve times\nmany, many times");
    }

    /** Numbers in words, from one to twelve; one a line, in order. */
    static String numbers() {
        return Tr.s("screen.dynamicvillages.diary.w.number",
                "one\ntwo\nthree\nfour\nfive\nsix\nseven\neight\nnine\nten\neleven\ntwelve");
    }

    /** Lumberjack: trees felled. */
    static String trees(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.trees",
                "%1$s trees down today.\nFelled %1$s trees today.\nThat's %1$s trees today. My arms know it.\n%1$s trees, one after another.\n%1$s trees came down today. Timber!\nI counted them: %1$s trees today.", n);
    }

    /** Lumberjack: one tree. */
    static String trees1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.trees1",
                "One tree down today.\nJust the one tree today, but a good one.\nA single tree today. It took its time.");
    }

    /** Farmer: crops picked. */
    static String harvest(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.harvest",
                "Brought in %1$s crops today.\n%1$s crops, ripe and picked.\n"
                        + "Picked %1$s crops today. My back knows every one.\nThe fields gave us %1$s crops today.\n"
                        + "%1$s plants harvested today.\nMud on my boots and %1$s crops picked.", n);
    }

    /** Farmer: one crop. */
    static String harvest1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.harvest1",
                "One ripe crop today. The rest is still growing.\nPicked a single crop today. It's a start.\n"
                        + "One crop ready today. Patience.");
    }

    /** Farmer: planted, nothing harvested. */
    static String planted(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.planted",
                "%1$s new plants in the soil today. Now we wait.\n%1$s new plants in the ground today.\n"
                        + "Put %1$s plants in the soil today. Grow well.\n%1$s new plants are in. Now they need time.", n);
    }

    /** Farmer: planted one. */
    static String planted1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.planted1",
                "One new plant in the ground today.\nPlanted just one today. Grow well, little one.");
    }

    /** Defenders: monsters stopped. */
    static String kills(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.kills",
                "%1$s monsters fewer out there.\nDealt with %1$s monsters.\n%1$s monsters won't be back.\n"
                        + "Stopped %1$s monsters on my watch.\nThat's %1$s monsters nobody has to worry about now.\n"
                        + "%1$s monsters met me. That was their mistake.", n);
    }

    /** Defenders: one monster. */
    static String kills1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.kills1",
                "One monster fewer out there.\nDealt with one monster.\nOne monster on my watch. It picked the wrong village.");
    }

    /** Cook: the dish made most, with its number ("24 steaks"). */
    static String dish(String amount) {
        return Tr.s("screen.dynamicvillages.diary.w.work.dish",
                "Made %1$s today.\n%1$s out of my kitchen today.\nToday's pots gave us %1$s.\n"
                        + "I cooked and cooked. %1$s today.\n%1$s today, all made by me.\nThe kitchen was busy: %1$s today.", amount);
    }

    /** Cook: only a few of it. */
    static String dishFew(String amount) {
        return Tr.s("screen.dynamicvillages.diary.w.work.dish_few",
                "Made %1$s today.\n%1$s from my kitchen today.\nCooked today: %1$s.", amount);
    }

    /** Blacksmith: things made. */
    static String forge(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.forge",
                "%1$s new pieces off the anvil today.\nMade %1$s things at the forge today.\nHammered out %1$s pieces today.\nSparks everywhere, and %1$s new pieces to show for it.\nMy ears are ringing. %1$s pieces done today.", n);
    }

    /** Blacksmith: one thing. */
    static String forge1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.forge1",
                "One new piece off the anvil today.\nMade one thing at the forge today. A good one.\n"
                        + "Just one piece today, but I'd put my name on it.");
    }

    /** Butcher: animals. */
    static String butchered(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.butchered",
                "%1$s animals for the butchery today.\nMeat from %1$s animals today.\n"
                        + "%1$s animals today. Nothing goes to waste.\nBusy knives: %1$s animals today.", n);
    }

    /** Butcher: one animal. */
    static String butchered1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.butchered1",
                "One animal for the butchery today.\nMeat from one animal today. Nothing goes to waste.\n"
                        + "Just one animal today. The knives had an easy day.");
    }

    /** Rancher: sheep (one or more). */
    static String sheared(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.sheared",
                "Sheared %1$s sheep today.\nWool off %1$s sheep today.\n%1$s sheep had a haircut today.\n"
                        + "Took the wool off %1$s sheep. They looked surprised.", n);
    }

    /** Rancher: buckets of milk. */
    static String milked(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.milked",
                "Filled %1$s buckets with milk today.\n%1$s buckets of milk today.\nThe cows gave %1$s buckets of milk today.\n"
                        + "Milking today: %1$s full buckets.", n);
    }

    /** Rancher: one bucket. */
    static String milked1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.milked1",
                "Filled one bucket with milk today.\nOne bucket of milk today.");
    }

    /** Rancher: eggs. */
    static String eggs(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.eggs",
                "Gathered %1$s eggs today.\nFound %1$s eggs today. The hens weren't pleased.\n%1$s eggs in my basket today.\n"
                        + "The hens gave us %1$s eggs today.", n);
    }

    /** Rancher: one egg. */
    static String eggs1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.eggs1",
                "One egg today. Come on, hens.\nFound one egg today.");
    }

    /** Rancher: how often it combed cows for leather ("twice"). */
    static String hides(String times) {
        return Tr.s("screen.dynamicvillages.diary.w.work.hides",
                "Combed the cows for leather %1$s today.\nGot leather from combing the cows, %1$s today.", times);
    }

    /** Rancher: combed once. */
    static String hides1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.hides1",
                "Combed a cow for leather today.");
    }

    /** Rancher: times it fed an animal (the same one counts again). */
    static String fed(String n, String times) {
        return Tr.s("screen.dynamicvillages.diary.w.work.fed",
                "Fed the animals %2$s today.\nThe animals got %1$s treats from me today.\n"
                        + "Gave out %1$s treats at the pen today.", n, times);
    }

    /** Rancher: one animal fed. */
    static String fed1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.fed1",
                "Fed one animal today.\nOne animal got an extra bite from me today.");
    }

    /** Rancher and butcher: runaways brought home. */
    static String strays(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.strays",
                "Brought %1$s runaways back to the pen.\n%1$s animals had wandered off. They're home now.\n"
                        + "Led %1$s runaways home.", n);
    }

    /** One runaway. */
    static String strays1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.strays1",
                "Brought one runaway back to the pen.\nOne animal had wandered off. It's home now.");
    }

    /** Miner: blocks dug. */
    static String dug(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.dug",
                "Dug out %1$s blocks today.\n%1$s blocks of rock moved today.\n%1$s blocks today, and dust everywhere.\n"
                        + "Swung the pickaxe through %1$s blocks today.\nThe tunnel is %1$s blocks emptier.", n);
    }

    /** Miner: one block. */
    static String dug1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.dug1",
                "Dug out a single block today.");
    }

    /** Miner: pieces of ore. */
    static String ore(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.ore",
                "Found %1$s bits of ore today.\nThe rock gave up %1$s bits of ore today.\n"
                        + "%1$s bits of ore today. They shine even in the dark.\n%1$s bits of ore came up with me today.\n"
                        + "Good digging: %1$s bits of ore today.", n);
    }

    /** Miner: one piece of ore. */
    static String ore1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.ore1",
                "Found one bit of ore today.\nOne bit of ore today. It winked at me.");
    }

    /** Builder: blocks placed. */
    static String built(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.built",
                "Placed %1$s blocks today.\n%1$s blocks today, every one where it should be.\n"
                        + "The building grew by %1$s blocks today.\n%1$s blocks in place. It's starting to look like something.\n"
                        + "One block at a time. %1$s today.", n);
    }

    /** Builder: one block. */
    static String built1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.built1",
                "Placed one block today. It's a good block.");
    }

    /** Builder: orders he finished, every block of them in place. */
    static String raised(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.raised",
                "%1$s builds done in one day. My arms have opinions about that.\nFinished %1$s builds today, down to the last block.", n);
    }

    /** Builder: one order finished. */
    static String raised1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.raised1",
                "The last block went in today. I took a step back and looked at it for a while.\nFinished a build today. There was nothing there when I began.\n"
                        + "It's done. Every block is where the plan wants it.\nPut the last block in today and rolled up the plan.");
    }

    /** Cartographer: places it looked round from for the map. */
    static String looked(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.looked",
                "Stood in %1$s places today and wrote down what I saw.\n%1$s corners of the village went into my notes today.\n"
                        + "Looked round from %1$s places today. The map is getting better.\n%1$s stops with the spyglass today. My eye still sees a circle.", n);
    }

    /** Cartographer: one place. */
    static String looked1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.looked1",
                "Got to one corner of the village today, and wrote it all down.");
    }

    /** Cartographer: blocks of road. */
    static String paved(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.paved",
                "Laid %1$s blocks of road today.\nThe road is %1$s blocks further than this morning.\n%1$s blocks of road today. Walk on them all you like.\n%1$s blocks of road. My boots are cleaner already.", n);
    }

    /** Cartographer: one block. */
    static String paved1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.paved1",
                "Laid one block of road today. Every road starts somewhere.");
    }

    /** Cartographer: marker posts at the village's edge. */
    static String posts(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.posts",
                "Put up %1$s posts at the edge of the village today.\n%1$s posts today, all along the border. My arms know every one.\n"
                        + "Marked the edge of the village with %1$s posts today.\n%1$s posts stand at the border now. Past them the world begins.", n);
    }

    /** Cartographer: one post. */
    static String posts1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.posts1",
                "Put up a post at the edge of the village today.");
    }

    /** Cartographer: home from a trip, by what it found out there. */
    static String tripVillage() {
        return Tr.s("screen.dynamicvillages.diary.w.work.trip_village",
                "Home again. There's smoke on the horizon out there, and under it a whole village. It's on the map now.\nI found a village out there! I drew every roof.\nBack from the road. There are people living out there, with bells and beds like ours.");
    }

    static String tripOutpost() {
        return Tr.s("screen.dynamicvillages.diary.w.work.trip_outpost",
                "Home again. A dark tower with banners stands out there. It's on the map now. Nobody go alone.\nFound the pillagers' tower. I drew it, and then I counted my steps, quickly, the other way.\nBack in one piece. There's an outpost out there, and I drew it with a very shaky hand.");
    }

    static String tripPortal() {
        return Tr.s("screen.dynamicvillages.diary.w.work.trip_portal",
                "Home again. I found a broken gate of black stone, with red rock all round it. I didn't touch it.\nThere's a ruined portal out there. Somebody walked through it once and never swept up.\nBack from the road. I saw black glass that looked older than anything here. I drew it and left.");
    }

    static String tripShipwreck() {
        return Tr.s("screen.dynamicvillages.diary.w.work.trip_shipwreck",
                "Home again, with sand in both boots. A ship lies out there, on its side, as if it went to sleep.\nFound a shipwreck! I still wonder who steered.\nBack from the water. There's a wreck out there. I expect the fish have moved in.");
    }

    static String tripDesertTemple() {
        return Tr.s("screen.dynamicvillages.diary.w.work.trip_desert_temple",
                "Home again. Sand, more sand, then two towers and a face of orange stone. I didn't go in. The floor looked too neat.\nFound a temple in the desert. I drank all my water just looking at it.\nBack from the sand. There's a temple out there older than any map. Now it's on mine.");
    }

    static String tripJungleTemple() {
        return Tr.s("screen.dynamicvillages.diary.w.work.trip_jungle_temple",
                "Home again, with leaves in my hair. A temple stands in the jungle, so green I nearly missed it.\nFound a jungle temple. Everything about it said: leave. I drew it first.\nBack from the jungle. Mossy steps, old levers, and vines on everything. I touched nothing.");
    }

    static String tripTownSpot() {
        return Tr.s("screen.dynamicvillages.diary.w.work.trip_town_spot",
                "Home again. I found flat land with nobody on it, and I could already see the houses.\nOut there is room for a second town. I could picture every house.\nBack from the road. Good ground, level as a table. Somebody should ring a bell there.");
    }

    static String tripNothing() {
        return Tr.s("screen.dynamicvillages.diary.w.work.trip_nothing",
                "Home again with an empty page. I still liked the walk.\nWalked a long way and found nothing I was sent for. That's a map for you.\nBack from the road. Nothing to mark this time. My feet say it was further than the map does.");
    }

    /** Bard: hours of music. */
    static String played(String hours) {
        return Tr.s("screen.dynamicvillages.diary.w.work.played",
                "Played for %1$s hours today.\n%1$s hours of music today. My fingers tingle.\n"
                        + "The village had %1$s hours of music from me today.\n%1$s hours of tunes today, and I'd do it again.", hours);
    }

    /** Bard: about an hour or less. */
    static String playedShort() {
        return Tr.s("screen.dynamicvillages.diary.w.work.played_short",
                "Played a few tunes today.\nA little music today, not much.\n"
                        + "A short bit of music today. My strings had a rest.");
    }

    /** Cleric: different people healed. */
    static String healed(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.healed",
                "Patched up %1$s neighbours today.\n%1$s people feel better now.\nHealed %1$s people today.\n"
                        + "%1$s sore neighbours, all mended.\nMy hands are still warm. I healed %1$s people today.", n);
    }

    /** Cleric: one person healed. */
    static String healed1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.healed1",
                "Patched up one neighbour today.\nOne person feels better now. That's enough for me.\n"
                        + "Healed one neighbour today.");
    }

    /** Cleric: food or a kind word brought to people (a number, and "three times"). */
    static String cared(String n, String times) {
        return Tr.s("screen.dynamicvillages.diary.w.work.cared",
                "Brought food or a kind word to people %2$s today.\n%1$s visits with food or a kind word today.\n"
                        + "Looked after people %2$s today.", n, times);
    }

    /** Cleric: once. */
    static String cared1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.cared1",
                "Brought someone food or a kind word today.\nLooked in on someone who needed it today.");
    }

    /** Cleric: bottles brewed, always three or more. */
    static String brewed(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.brewed",
                "Brewed %1$s bottles today.\n%1$s fresh bottles today. My sleeves smell of herbs.\n"
                        + "Filled %1$s bottles today and spilled hardly any.\n%1$s bottles brewed today. May nobody need them.", n);
    }

    /** Guard: drank the cleric's potion of strength before a raid. */
    static String strong() {
        return Tr.s("screen.dynamicvillages.diary.w.work.strong",
                "The cleric gave me something strong before the raid. My sword felt light.\n"
                        + "Drank the cleric's potion before the raid. It tasted awful and it worked.\n"
                        + "Had a potion of strength before the raid. I hit like an iron golem.");
    }

    /** Druid: dances for the land. */
    static String dances(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.dances",
                "Danced %1$s dances for the land today.\n%1$s dances today. The ground listened.\n"
                        + "My feet did %1$s dances today.\n%1$s dances for the green things today.", n);
    }

    /** Druid: one dance. */
    static String dances1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.dances1",
                "One dance for the land today.\nA single dance today. The ground listened.");
    }

    /** Enchanter: books enchanted. */
    static String books(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.books",
                "Enchanted %1$s books today.\n%1$s books glow because of me today.\nPut magic into %1$s books today.\n"
                        + "%1$s books done today. There's lapis on my sleeves.", n);
    }

    /** Enchanter: one book. */
    static String books1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.books1",
                "Enchanted one book today.\nOne book glows because of me today.\nPut all my magic into one book today.");
    }

    /** Teacher: children in class. */
    static String taught(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.taught",
                "Taught %1$s children today.\n%1$s children in class today.\n%1$s little heads, all a bit fuller now.\n"
                        + "A class of %1$s today. Nobody fell asleep. I think.", n);
    }

    /** Teacher: one child. */
    static String taught1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.taught1",
                "Taught one child today. We had time for every question.\nA class of one today. The best listener I've had.");
    }

    /** Trader: emeralds earned. */
    static String earned(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.earned",
                "Sold goods for %1$s emeralds today.\n%1$s emeralds in the till today.\nA good day's trade: %1$s emeralds.\n"
                        + "Sold a few things today. %1$s emeralds.", n);
    }

    /** Trader: one emerald. */
    static String earned1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.earned1",
                "Sold something for one emerald today. It's a start.\nOne emerald in the till today.");
    }

    /** Delver: things found. */
    static String finds(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.finds",
                "Found %1$s things in the ground today.\n%1$s finds today. Each one has a story.\n"
                        + "The earth gave back %1$s things today.\n%1$s things came up into the light today.", n);
    }

    /** Delver: one find. */
    static String finds1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.finds1",
                "Found one thing in the ground today.\nOne find today. I looked at it for a long time.\n"
                        + "The earth gave back one thing today.");
    }

    /** Delver: blocks brushed, nothing found. */
    static String brushed(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.brushed",
                "Worked through %1$s blocks at the site today. No finds.\n"
                        + "%1$s blocks of the site done today, and nothing in them.\n%1$s blocks today. The good things are hiding.", n);
    }

    /** Delver: one block brushed. */
    static String brushed1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.brushed1",
                "One block at the site today. No finds.");
    }

    /** Golem Sculptor: golems finished. */
    static String golems(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.golems",
                "Finished %1$s golems today. My arms are made of iron too now.\n%1$s golems done. They all look at me as if I had said something.", n);
    }

    static String golems1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.golems1",
                "I finished a golem today. It looked at me, and I forgot how tired I was.\nCarved the last line of the face, and there it stood. A whole golem.");
    }

    /** Golem Sculptor: times he hammered iron or copper into a golem, or scraped one. */
    static String mended(String n, String times) {
        return Tr.s("screen.dynamicvillages.diary.w.work.mended",
                "Saw to a hurt golem %2$s today. It sat very still for me.\n%1$s mends, and hardly a mark left to see.", n, times);
    }

    static String mended1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.mended1",
                "Set one small thing right on a golem today. Good as new.");
    }

    /** Golem Sculptor: practice stones cut while there is no golem to make. */
    static String carved(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.carved",
                "Cut %1$s practice stones today. The noses are getting better.\n%1$s stones carved, and dust in both my ears.\nPractised on %1$s stones. One of them looks like the mayor.", n);
    }

    static String carved1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.carved1",
                "Cut one practice stone today. It has a good chin.\nOne practice stone carved today. I took my time with it.");
    }

    /** Delver: things made in the workshop. */
    static String pots(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.pots",
                "%1$s jobs done in the workshop today.\nFinished %1$s jobs in the workshop today.", n);
    }

    /** Delver: one thing made. */
    static String pots1() {
        return Tr.s("screen.dynamicvillages.diary.w.work.pots1",
                "Did one job in the workshop today.");
    }

    /** Its best day for one thing so far, after the haul. */
    static String pastBest(String item) {
        return Tr.s("screen.dynamicvillages.diary.w.past.best",
                "My best haul of %1$s yet.\nNever more %1$s in one day.\nA new record for %1$s.\n"
                        + "More %1$s than on any day before.\nMy best day for %1$s so far."
                        + "\nMy biggest pile of %1$s in one day so far.\nThat beats all my other days of %1$s.\nMy best day yet, if you ask the %1$s."
                        + "\nMore %1$s than I've ever had in one day. I had to write that down.\nMy old record for %1$s is gone. I broke it myself.", item);
    }

    /** A week since the last raid. */
    static String pastRaid() {
        return Tr.s("screen.dynamicvillages.diary.w.past.raid",
                "It's been a week since the raid.\nA week ago the raiders came. I still listen for the horn.\n"
                        + "A week since the raid. We're still here.\nSeven days ago the horn blew. Today it's quiet."
                        + "\nOne week since the raid. I notice doors more than I used to.\nIt's a week since the raiders were here. The nights are getting easier."
                        + "\nA week ago we had a raid. It feels longer. It feels like yesterday.\nA week since the horn. I'm glad of every quiet day.");
    }

    /** First rain in a while, after the rain line. */
    static String pastRain(String days) {
        return Tr.s("screen.dynamicvillages.diary.w.past.rain",
                "First rain I've noticed in %1$s days.\nI haven't written about rain for %1$s days.\n"
                        + "The last rain I remember was %1$s days ago.\nI hadn't noticed any rain for %1$s days."
                        + "\nRain, after %1$s days without a drop in this diary.\n%1$s days since I last wrote the word rain.\nI looked back: no rain on these pages for %1$s days."
                        + "\nSo that's what rain is like. It's been %1$s days, if I noticed right."
                        + "\nI'd nearly forgotten the sound of rain. %1$s days.\n%1$s days without rain in this book. Now there's some.", days);
    }

    /** A friend it has not talked with for days. */
    static String pastMissed(String name, String days) {
        return Tr.s("screen.dynamicvillages.diary.w.past.missed",
                "I haven't talked to %1$s in %2$s days.\n%2$s days without a chat with %1$s. I should stop by.\n"
                        + "I miss my chats with %1$s. It's been %2$s days.\nNote to self: find %1$s. It's been %2$s days."
                        + "\nI wonder how %1$s is. We haven't talked in %2$s days.\nIt's been %2$s days since I talked with %1$s. Too long."
                        + "\n%2$s days without a word with %1$s. That's not like us.\nI've got %2$s days of news for %1$s.", name, days);
    }

    /** The only food, days in a row. */
    static String pastFood(String food, String days) {
        return Tr.s("screen.dynamicvillages.diary.w.past.food",
                "%1$s again. That's %2$s days in a row.\nThat makes %2$s days of %1$s.\n%2$s days now, and nothing but %1$s.\n"
                        + "%2$s days in a row: %1$s."
                        + "\n%2$s days of %1$s. I'll be dreaming about food.\n%2$s days, and %1$s on every one of them."
                        + "\nI've had %1$s for %2$s days running.\n%1$s. %2$s days. I'm only writing down the facts.", food, days);
    }

    // ---------------------------------------------------------------------
    // The book it read at the library (village/brain/LibraryMoves.Kind)
    // ---------------------------------------------------------------------

    /** Null for a kind of book it has no words for. */
    @javax.annotation.Nullable
    static DiaryWords.W read(String kind) {
        return switch (kind) {
            case "FUNNY" -> words(
                    Tr.s("screen.dynamicvillages.diary.w.read.funny",
                            "Laughed out loud in the library. Oops.\nMy book was so funny that I forgot to whisper.\n"
                                    + "Read a funny book. My sides still hurt.\nI laughed so hard I nearly dropped the book.\n"
                                    + "A whole book of jokes, and some of them were good!\nTried not to laugh at the library. Failed."),
                    Tr.s("screen.dynamicvillages.diary.w.read.funny.chatty",
                            "My book was so funny! I'll tell everyone the one about the chicken.\nLaughed out loud at the library, and I'm not even sorry!"),
                    Tr.s("screen.dynamicvillages.diary.w.read.funny.quiet",
                            "A funny book. I laughed, and then I looked round to see who heard.\nI laughed out loud. Me, of all people."));
            case "SCARY" -> words(
                    Tr.s("screen.dynamicvillages.diary.w.read.scary",
                            "Read a ghost story. Every creak makes me jump now.\nThat ghost story will keep me up tonight.\n"
                                    + "My book was scary. I looked over my shoulder all the way through.\nA ghost story! Who puts that on a shelf?\n"
                                    + "I read about something that lives under the stairs. I wish I hadn't.\nMy book gave me goosebumps. I'll leave a torch burning."),
                    Tr.s("screen.dynamicvillages.diary.w.read.scary.chatty",
                            "Read a ghost story, and now I have to tell somebody or I'll burst!\nThe ghost in my book was right behind the door! I gasped out loud!"),
                    Tr.s("screen.dynamicvillages.diary.w.read.scary.quiet",
                            "A ghost story. Quiet rooms are not the same after that.\nRead something scary. I kept my back to the wall."));
            case "ADVENTURE" -> words(
                    Tr.s("screen.dynamicvillages.diary.w.read.adventure",
                            "Read about a hero with a sword. I could do that. Probably.\nMy book was full of sword fights. I may have joined in.\n"
                                    + "An adventure story! For a while I wasn't in the library at all.\nRead about pirates and a treasure map. I forgot the time.\n"
                                    + "The hero in my book fought a dragon. I held my breath.\nWhat an adventure, and I never left the library."),
                    Tr.s("screen.dynamicvillages.diary.w.read.adventure.chatty",
                            "You should have seen me fight that dragon! In my book, I mean.\nMy book had pirates! And a storm! And more pirates!"),
                    Tr.s("screen.dynamicvillages.diary.w.read.adventure.quiet",
                            "Sailed round the world tonight, in a book.\nA story of far places. That's far enough for me."));
            case "SAD" -> words(
                    Tr.s("screen.dynamicvillages.diary.w.read.sad",
                            "Cried over a book. The dog didn't make it.\nMy book was so sad that I needed my sleeve.\n"
                                    + "Read a sad story. I hope nobody saw my face.\nA lovely book, but oh, that ending.\n"
                                    + "I had something in my eye at the library. It was the story.\nWho writes a book that sad? I read all of it."),
                    Tr.s("screen.dynamicvillages.diary.w.read.sad.chatty",
                            "Cried at the library, and I'd tell you why, but then I'd start again!\nOh, that poor dog in my book! I have to tell somebody."),
                    Tr.s("screen.dynamicvillages.diary.w.read.sad.quiet",
                            "A sad book. I sat with it for a while.\nThe story made me cry a little. That's all right."));
            case "CLEVER" -> words(
                    Tr.s("screen.dynamicvillages.diary.w.read.clever",
                            "Read a clever book. Suddenly it all made sense!\nLearned something at the library today. Now I want to try it out.\n"
                                    + "Aha! So that's how it works. Good book.\nMy book was hard, but I got it in the end.\n"
                                    + "I feel cleverer than this morning. It was a good book.\nRead about how things work. Now I look at everything twice."),
                    Tr.s("screen.dynamicvillages.diary.w.read.clever.chatty",
                            "Ask me anything! I read a very clever book.\nI learned something and now everybody has to hear it!"),
                    Tr.s("screen.dynamicvillages.diary.w.read.clever.quiet",
                            "Thought about one page for a long time. Then I had it.\nA clever book. It gave me something to think about."));
            case "DULL" -> words(
                    Tr.s("screen.dynamicvillages.diary.w.read.dull",
                            "Nearly fell asleep over my book.\nRead a book about gravel. All about gravel.\n"
                                    + "My book was so dull that I read one line four times.\nNodded off at the library. I blame the book.\n"
                                    + "The most boring book on the shelf, and I found it.\nI yawned more than I read tonight."),
                    Tr.s("screen.dynamicvillages.diary.w.read.dull.chatty",
                            "Don't read the book about gravel. I did it for all of us!\nMy book was so boring! I can't even tell you what it was about!"),
                    Tr.s("screen.dynamicvillages.diary.w.read.dull.quiet",
                            "A dull book, but a nice quiet nap.\nMy eyes closed on page three. Nobody noticed, I think."));
            default -> null;
        };
    }

    private static DiaryWords.W words(String plain, String chatty, String quiet) {
        return new DiaryWords.W(plain, null, null, chatty, quiet, null, null, null);
    }

    /** A round number of pages. */
    static String pastPages(String pages) {
        return Tr.s("screen.dynamicvillages.diary.w.past.pages",
                "This is page %1$s of my diary.\nPage %1$s! I never thought I'd write this much.\n"
                        + "%1$s pages. I'd better look after this book.\n%1$s days written down. Where did they go?"
                        + "\nPage %1$s. My hand writes by itself by now.\n%1$s pages of me.\nThis book is %1$s pages old today.\n%1$s pages, and I still don't know what to write first."
                        + "\nI turned to page %1$s today. It looked very empty.", pages);
    }
}
