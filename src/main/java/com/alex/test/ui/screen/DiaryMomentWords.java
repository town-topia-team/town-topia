package com.alex.test.ui.screen;

import com.alex.test.Tr;

import javax.annotation.Nullable;

/**
 * Small moments, the people it lives with, and news about somebody close, in the villager's own way of talking
 * (docs/features/village-life/2026-12-28-honest-diary.plan.md round 4). One key a line, every wording on its own line of the
 * text, as in {@link DiaryWords}. What each may claim stands on the sheet in 2026-12-28-honest-diary.md. Sad and frightening
 * news has plain wordings only, a child's its own. %1$s is always the one it is about; villagers are "they" or their name,
 * never "he" or "she".
 */
final class DiaryMomentWords {

    private DiaryMomentWords() {}

    /** Plain wordings, and a child's. */
    private static DiaryWords.W plain(String plain, @Nullable String child) {
        return new DiaryWords.W(plain, null, null, null, null, null, null, child);
    }

    // ---------------------------------------------------------------------
    // Up in the night
    // ---------------------------------------------------------------------

    /** Got up and drank a bottle of water. Only grown-ups do. */
    static DiaryWords.W drink() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.moment.drink",
                        "Got up in the night for some water.\nWoke up thirsty. A little water helped.\nUp in the dark for a drink. Shh.\n"
                                + "Water in the middle of the night. Nothing tastes better."),
                Tr.s("screen.dynamicvillages.diary.w.moment.drink.hard",
                        "Up for some water. Even my sleep keeps busy.\nThirsty in the middle of the night. Fixed that."),
                Tr.s("screen.dynamicvillages.diary.w.moment.drink.easy",
                        "Got up for some water. It took a while to talk myself into it.\nWater in the night. That's enough exercise for today."),
                Tr.s("screen.dynamicvillages.diary.w.moment.drink.chatty",
                        "Up for some water. I'd have loved a chat, but I kept it down.\nThirsty in the night. I told the bottle all about it."),
                Tr.s("screen.dynamicvillages.diary.w.moment.drink.quiet",
                        "Water in the dark, without a sound.\nGot up for some water. I like a house at night."),
                Tr.s("screen.dynamicvillages.diary.w.moment.drink.quick",
                        "Up, some water, done.\nThirsty in the night. I didn't even bother to wake up properly."),
                Tr.s("screen.dynamicvillages.diary.w.moment.drink.steady",
                        "Got up for some water. Slowly, one step at a time in the dark.\nA little water in the night. No hurry about it."),
                null);
    }

    /** Sat on a chair in the dark for a while. */
    static DiaryWords.W sitUp() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.moment.sit",
                        "Couldn't sleep. Sat up for a while.\nSat in the dark and let my thoughts wander.\nMy head was too full to sleep, so I got up and sat down.\n"
                                + "Awake in the middle of the night. I sat and waited for sleep to come back."),
                Tr.s("screen.dynamicvillages.diary.w.moment.sit.hard",
                        "Couldn't sleep. I sat there and planned the work for tomorrow.\nUp in the night. If I could work in the dark, I would."),
                Tr.s("screen.dynamicvillages.diary.w.moment.sit.easy",
                        "Couldn't sleep. Me! I sat down and wondered about it.\nSat up in the night. I'll need a nap to make up for this."),
                Tr.s("screen.dynamicvillages.diary.w.moment.sit.chatty",
                        "Couldn't sleep. So many things to say, and it's the middle of the night!\nSat in the dark and talked to myself. I'm good company."),
                Tr.s("screen.dynamicvillages.diary.w.moment.sit.quiet",
                        "Sat in the dark for a while. I don't mind the dark.\nCouldn't sleep. Sitting still is almost as good."),
                Tr.s("screen.dynamicvillages.diary.w.moment.sit.quick",
                        "Couldn't sleep. The night is taking far too long.\nSat up in the night. Lying still isn't for me."),
                Tr.s("screen.dynamicvillages.diary.w.moment.sit.steady",
                        "Couldn't sleep. I sat down and let it pass.\nSat in the dark for a while. Sleep comes when it comes."),
                null);
    }

    /** Looked out of the window at night; nothing about what was out there. */
    static DiaryWords.W window() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.moment.window",
                        "Couldn't sleep. Looked out of the window for a while.\nThe village looks different at night.\n"
                                + "Got up and looked out into the night.\nA look out of the window in the dark. It helps me think."),
                Tr.s("screen.dynamicvillages.diary.w.moment.window.hard",
                        "Looked out of the window in the night. Is it morning yet? There's work to do.\nCouldn't sleep. Looked out and thought about tomorrow's work."),
                Tr.s("screen.dynamicvillages.diary.w.moment.window.easy",
                        "Looked out of the window in the night. I could do that for hours.\nUp in the night, just looking out. Doing nothing, but at the window."),
                Tr.s("screen.dynamicvillages.diary.w.moment.window.chatty",
                        "Looked out of the window in the night. Hoping for somebody to wave at.\nCouldn't sleep, so I looked out. You never know what you'll see!"),
                Tr.s("screen.dynamicvillages.diary.w.moment.window.quiet",
                        "Stood at the window in the dark. I like the village best at night.\nLooked out into the night. No words needed."),
                Tr.s("screen.dynamicvillages.diary.w.moment.window.quick",
                        "Up in the night. One look out of the window. All still there.\nCouldn't lie still. Looked out of the window instead."),
                Tr.s("screen.dynamicvillages.diary.w.moment.window.steady",
                        "Stood at the window for a while in the night. It settles me.\nLooked out into the night. Everything in its place."),
                null);
    }

    /** Its bed is in another house now; not that the house is new, nor why. */
    static DiaryWords.W movedHouse() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.house.moved",
                        "I sleep in another house now. My feet still want to walk to the old one.\nI moved to another house. A different ceiling to look at.\n"
                                + "Another house, another bed. I'll have to learn where the floor creaks.\nI moved house. It will feel like home soon, I hope.\n"
                                + "My bed is in another house now. Moving is a strange feeling."),
                Tr.s("screen.dynamicvillages.diary.w.house.moved.hard",
                        "I moved to another house. No fuss. Work is work, wherever I sleep."),
                Tr.s("screen.dynamicvillages.diary.w.house.moved.easy",
                        "I moved to another house. All that moving about has made me tired."),
                Tr.s("screen.dynamicvillages.diary.w.house.moved.chatty",
                        "I live in another house now! I have to tell everybody where to find me."),
                Tr.s("screen.dynamicvillages.diary.w.house.moved.quiet",
                        "I sleep in another house now. I'm listening to how it sounds at night."),
                Tr.s("screen.dynamicvillages.diary.w.house.moved.quick",
                        "Moved house. Done. Next."),
                Tr.s("screen.dynamicvillages.diary.w.house.moved.steady",
                        "I moved to another house. I'll need a while to get used to it. I need a while for most things."),
                Tr.s("screen.dynamicvillages.diary.w.house.moved.child",
                        "I sleep in another house now! I have to find all the hiding places.\nI have a different bed now, in a different house. It smells different."));
    }

    /** Got up and went to a child of the house that had a bad dream. */
    static DiaryWords.W comfort(String child) {
        return plain(Tr.s("screen.dynamicvillages.diary.w.moment.comfort",
                "%1$s had a bad dream. I got up and went over.\nUp in the night for %1$s. A bad dream. We all have them.\n"
                        + "%1$s dreamed something bad. I told them that dreams can't bite.\n%1$s had a nightmare. I went over to help.\n"
                        + "%1$s had a bad dream, and that woke me, too. That's all right.", child), null);
    }

    /** Somebody without a name: books keep one nearly always. */
    static String comfortSomebody() {
        return Tr.s("screen.dynamicvillages.diary.w.moment.comfort_somebody",
                "The little one had a bad dream. I got up and went over.\nUp in the night. A child of ours had dreamed badly.");
    }

    /** A child dreamed badly. */
    static String dream() {
        return Tr.s("screen.dynamicvillages.diary.w.moment.dream",
                "I had a bad dream!\nBad dream. I don't want to write what was in it.\nI dreamed something scary. It wasn't real. I think.\n"
                        + "I had a nightmare. A big one. With teeth.\nI dreamed that I was all alone. I didn't like it.\n"
                        + "Bad dream! I'm going to dream about cake instead.\nI had a scary dream. I was very brave. Mostly.");
    }

    // ---------------------------------------------------------------------
    // Evenings with the children
    // ---------------------------------------------------------------------

    /** What the story was about, the same one in both books ({@code DiaryMoments.STORIES} of them); null past the end. */
    @Nullable
    static String storyAbout(int story) {
        String[] all = Tr.s("screen.dynamicvillages.diary.w.moment.stories",
                "the dragon who was afraid of chickens\nthe knight who lost one boot\nthe pumpkin that wanted to be king\n"
                        + "the creeper who only wanted a hug\nthe miner who dug all the way to the sky\nthe cow that jumped over the well\n"
                        + "the ghost who was scared of the dark\nthe baker who baked a whole house\nthe witch who forgot her own name\n"
                        + "the smallest golem in the world\nthe sheep that woke up blue\nthe skeleton who couldn't stop dancing\n"
                        + "the fisherman who caught the moon\nthe wolf who only ate carrots\nthe enderman who collected flowers\n"
                        + "the pig that learned to fly").split("\n");
        return story >= 0 && story < all.length ? all[story] : null;
    }

    /** Told a child of the house a story. */
    static DiaryWords.W story(String child, String about) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.moment.story",
                        "Told %1$s a story: the one about %2$s.\nStory time with %1$s. This time: %2$s.\nTold %1$s about %2$s. I do all the voices.\n"
                                + "Told %1$s the story of %2$s. I made up half of it.\n%1$s got the story about %2$s tonight.", child, about),
                Tr.s("screen.dynamicvillages.diary.w.moment.story.hard",
                        "Told %1$s about %2$s. That's work, too, if you do it right.\nTold %1$s the story of %2$s. I practised the ending.", child, about),
                Tr.s("screen.dynamicvillages.diary.w.moment.story.easy",
                        "Told %1$s about %2$s. I nearly put myself to sleep.\nTold %1$s the story of %2$s. The best kind of work: sitting down.", child, about),
                Tr.s("screen.dynamicvillages.diary.w.moment.story.chatty",
                        "Told %1$s about %2$s! I could've gone on all night!\nTold %1$s the story of %2$s. I added a few parts. Quite a few.", child, about),
                Tr.s("screen.dynamicvillages.diary.w.moment.story.quiet",
                        "Told %1$s about %2$s. I don't talk much, but I know a few stories.\nTold %1$s the story of %2$s. Softly. It's better that way.", child, about),
                Tr.s("screen.dynamicvillages.diary.w.moment.story.quick",
                        "Told %1$s about %2$s. The short version.\nTold %1$s the story of %2$s. I may have rushed the middle.", child, about),
                Tr.s("screen.dynamicvillages.diary.w.moment.story.steady",
                        "Told %1$s about %2$s. A good story needs its time.\nTold %1$s the story of %2$s. I know it by heart.", child, about),
                null);
    }

    /** A child was told a story. */
    static String heard(String teller, String about) {
        return Tr.s("screen.dynamicvillages.diary.w.moment.heard",
                "%1$s told me about %2$s! Best story ever!\n%1$s told me a story about %2$s. I think it's true.\n"
                        + "Story time! %1$s told me about %2$s.\n%1$s knows a story about %2$s. Now I know it too!\n"
                        + "%1$s told me about %2$s. I have so many questions.\nToday's story was about %2$s. %1$s does funny voices.", teller, about);
    }

    /** Stood at a child's bed at bedtime. */
    static DiaryWords.W tucked(String child) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.moment.tucked",
                        "Tucked %1$s in.\n%1$s is tucked in. Sleep well, little one.\nSaid goodnight to %1$s and pulled the blanket up.\nTucked %1$s in. Sweet dreams, small one.", child),
                Tr.s("screen.dynamicvillages.diary.w.moment.tucked.hard",
                        "Tucked %1$s in. The nicest job of the day.\n%1$s is in bed. That's one thing done properly.", child),
                Tr.s("screen.dynamicvillages.diary.w.moment.tucked.easy",
                        "Tucked %1$s in. I'm a little jealous of that bed.\nTucked %1$s in. That blanket looks so soft.", child),
                Tr.s("screen.dynamicvillages.diary.w.moment.tucked.chatty",
                        "Tucked %1$s in, with a whole speech of goodnights.\nTucked %1$s in. Goodnight, sleep tight, and all the rest of it!", child),
                Tr.s("screen.dynamicvillages.diary.w.moment.tucked.quiet",
                        "Tucked %1$s in. On tiptoe.\nTucked %1$s in. A whisper is enough.", child),
                Tr.s("screen.dynamicvillages.diary.w.moment.tucked.quick",
                        "Tucked %1$s in. Blanket, goodnight, done.\nTucked %1$s in, quick as a wink.", child),
                Tr.s("screen.dynamicvillages.diary.w.moment.tucked.steady",
                        "Tucked %1$s in. A day should end like that.\nTucked %1$s in, corners and all.", child),
                null);
    }

    // ---------------------------------------------------------------------
    // Beside a golem; mourning
    // ---------------------------------------------------------------------

    /** Lent the Golem Sculptor a hand: with a statue, or with a new part for a golem. Written when it is done. */
    static String golemHelp() {
        return Tr.s("screen.dynamicvillages.diary.w.moment.golem_help",
                "Lent the Golem Sculptor a hand today.\nHelped with a golem. Two hands more, and they were mine.\nGave the Golem Sculptor a hand. Golems don't make themselves."
                        + "\nHelped to work on a golem. I patted it when I was done.\nHelped the Golem Sculptor with a golem. I did the bit I'm good at."
                        + "\nLent a hand with a golem. Now I look at golems differently.");
    }

    /** Woke a golem with its magic. */
    static String golemWoke() {
        return Tr.s("screen.dynamicvillages.diary.w.moment.golem_woke",
                "Woke a golem with my magic today.\nThere's one golem more in the world, and I woke it.\nI woke a golem. My hands are still tingling."
                        + "\nCast my magic on a statue, and it isn't a statue any more.\nWoke a golem. Good morning, big one.\nWoke a golem today. I hope it remembers me kindly.");
    }

    /** Pulled a rope against an iron golem on a golem day. Said the same whoever won. */
    static String tug() {
        return Tr.s("screen.dynamicvillages.diary.w.moment.tug",
                "Pulled a rope against our golem today. My arms are twice as long now.\nTug of war with the golem! My hands are still burning.\nStood on the rope against the iron golem. I pulled as hard as I could."
                        + "\nWe all pulled against the golem. It wasn't even out of breath.\nTug of war today. I dug my heels in and held on.\nPulled the rope with the others. The golem is stronger than it looks, and it looks strong.");
    }

    /** Looked on at a game of a golem day. */
    static String golemWatched() {
        return Tr.s("screen.dynamicvillages.diary.w.moment.golem_watched",
                "Went to see the golem game. I shouted myself hoarse.\nWatched the game on golem day. What a sight!\nClapped until my hands hurt. I love golem day."
                        + "\nSaw the others play with the golem. Next time I want to join in.\nGolem day! I found a good spot and cheered.\nWatched the golem game with half the village.");
    }

    /** A child in the snowball contest against a snow golem. Said the same whoever won. */
    static String snowballs() {
        return Tr.s("screen.dynamicvillages.diary.w.moment.snowballs",
                "Snowball contest with the snow golem! I got it right in the belly.\nThrew snowballs at the target today, and then at the golem.\nI ducked and the ball went right over me. Ha!"
                        + "\nThe snow golem throws hard. I throw better.\nGot a snowball in the face. It was the best day ever.\nPlayed snowballs with the golem while everybody watched.");
    }

    /** An iron golem took it up and carried it: out of a fight, or to the Infirmary. */
    static String carried() {
        return Tr.s("screen.dynamicvillages.diary.w.moment.carried",
                "Our golem picked me up and carried me out of the fight. It was very careful.\nI couldn't walk, so the golem carried me.\nThe golem held me in both arms. For a moment I felt safe.\nCarried by the iron golem today. Its arms are cold, but I didn't mind.\nI looked up and there was the golem. Then I was in the air.\nThe golem brought me away from the monsters. I must be heavy, but it didn't say.");
    }

    /** A copper golem brought its lunch to where it works. */
    static String golemLunch() {
        return Tr.s("screen.dynamicvillages.diary.w.moment.golem_lunch",
                "The copper golem brought me lunch right where I work!\nLunch came on two little copper legs today.\nI was hungry, and there stood the copper golem with something to eat.\nNo walk home for lunch. The copper golem had it with it.\nThe little golem held up my lunch and waited until I took it.\nThe copper golem doesn't eat, but it knew that I was hungry.");
    }

    /** A Bard played beside a game of a golem day. */
    static String golemMusic() {
        return Tr.s("screen.dynamicvillages.diary.w.moment.golem_music",
                "Played beside the golem game. I kept one eye on the golem.\nMade music for golem day. Nobody could stand still.\nPlayed for the golem game. The crowd was louder than I was."
                        + "\nMusic for the golem game today. I missed two notes for laughing.\nGolem day needs a tune, so I played one.\nPlayed while they had their game. I think the golem liked it.");
    }

    /** The Mage called down snow blocks for the Golem Sculptor. */
    static String madeSnow() {
        return Tr.s("screen.dynamicvillages.diary.w.moment.snow",
                "Made some snow for the Golem Sculptor.\nCalled down some snow. Only where I wanted it, too.\nConjured snow for a golem. My fingers are cold."
                        + "\nMade snow for the Golem Sculptor. I didn't ask what for.\nSnow, made by me. I'm quite pleased with it.\nConjured some snow. I kept my sleeves dry.");
    }

    /** Sat down beside a golem that was hurt; {@code name}: from its name tag. */
    static DiaryWords.W golem(@Nullable String name) {
        String it = name != null ? name : Tr.s("screen.dynamicvillages.diary.our_golem", "our golem");
        return plain(Tr.s("screen.dynamicvillages.diary.w.moment.golem",
                "Sat down beside %1$s for a while. Even iron needs a friend.\nKept %1$s company. Being hurt is worse when you're alone.\n"
                        + "%1$s was hurt, so I sat down with it.\nSat with %1$s. It doesn't say much, but it's good company.\n"
                        + "%1$s looks after us. When it's hurt, I sit with it.\nGet well soon, %1$s. I sat with it for a bit.", it),
                Tr.s("screen.dynamicvillages.diary.w.moment.golem.child",
                        "%1$s was hurt. I sat with it so it wasn't sad.\nI sat next to %1$s. We're best friends.", it));
    }

    /** Bowed its head for somebody who died. */
    static DiaryWords.W mourn(String name) {
        return plain(Tr.s("screen.dynamicvillages.diary.w.moment.mourn",
                "I bowed my head for %1$s.\nI stood still for a moment, for %1$s.\nA moment of silence for %1$s.\nFarewell, %1$s.", name),
                Tr.s("screen.dynamicvillages.diary.w.moment.mourn.child",
                        "I was very quiet for a moment, for %1$s.\nBye, %1$s.", name));
    }

    /** Bowed its head after a raid that was won and cost much; who or what it cost is not said. */
    static DiaryWords.W mournRaid() {
        return plain(Tr.s("screen.dynamicvillages.diary.w.moment.mourn_raid",
                "We won, but it cost us. I bowed my head for a moment.\nWinning shouldn't feel like this. I stood still for a while.\n"
                        + "The raid's over, but it cost us too much. A moment of silence."),
                Tr.s("screen.dynamicvillages.diary.w.moment.mourn_raid.child",
                        "I did not feel like cheering. I was quiet for a moment."));
    }

    /** Sat alone at the table, the day after somebody of the house died. */
    static String alone(String name) {
        return Tr.s("screen.dynamicvillages.diary.w.moment.alone",
                "Sat at the table and thought of %1$s.\nSat at the table and looked at the empty place. I miss %1$s.\n"
                        + "%1$s should be sitting here, too.\nThe table is too big without %1$s.", name);
    }

    static String aloneNobody() {
        return Tr.s("screen.dynamicvillages.diary.w.moment.alone_nobody",
                "Sat at the table and looked at the empty place.\nSat there and thought of who's missing.");
    }

    /** A week after a friend, or somebody of its house or family, died. */
    static String pastGrief(String name) {
        return Tr.s("screen.dynamicvillages.diary.w.past.grief",
                "A week without %1$s. I still look up when a door opens.\nIt's been a week since we lost %1$s. I think about them every day.\n"
                        + "A week ago %1$s died. It hasn't got easier yet.\nSeven days without %1$s. I keep wanting to tell them things.", name);
    }

    /** ... or was carried off for good. */
    static String pastGone(String name) {
        return Tr.s("screen.dynamicvillages.diary.w.past.gone",
                "The kidnappers took %1$s a week ago. Wherever you are, I hope you're all right.\nA week without %1$s. It still feels wrong.\n"
                        + "It's been a week since they took %1$s. I still think about it every night.", name);
    }

    // ---------------------------------------------------------------------
    // Its house
    // ---------------------------------------------------------------------

    /** Who else has a bed in its house: one other, two, or two and {@code more} others. */
    static String share(String a, @Nullable String b, @Nullable String more) {
        if (b == null) {
            return Tr.s("screen.dynamicvillages.diary.w.house.share",
                    "%1$s and I share a house.\nI live under one roof with %1$s.\nThere are two of us in this house: %1$s and me.\n"
                            + "This house is home to %1$s and me.", a);
        }
        if (more == null) {
            return Tr.s("screen.dynamicvillages.diary.w.house.share2",
                    "I share a house with %1$s and %2$s.\n%1$s, %2$s and me, all under one roof.\n"
                            + "There are three of us in this house: %1$s, %2$s and me.", a, b);
        }
        return Tr.s("screen.dynamicvillages.diary.w.house.share3",
                "I share a house with %1$s, %2$s and %3$s more.\n%1$s, %2$s, %3$s more, and me. That's a full house.\n"
                        + "Under our roof: %1$s, %2$s, %3$s more, and me.", a, b, more);
    }

    /** Somebody new has a bed in its house. */
    static String joined(String a, @Nullable String b, @Nullable String more) {
        if (b == null) {
            return Tr.s("screen.dynamicvillages.diary.w.house.joined",
                    "%1$s lives in our house now.\nOne more of us at home: %1$s.\n%1$s has a bed in our house now. Welcome!\n"
                            + "Our house has a new face: %1$s.", a);
        }
        if (more == null) {
            return Tr.s("screen.dynamicvillages.diary.w.house.joined2",
                    "%1$s and %2$s live in our house now.\nTwo more of us at home: %1$s and %2$s.\nOur house has new faces: %1$s and %2$s.", a, b);
        }
        return Tr.s("screen.dynamicvillages.diary.w.house.joined3",
                "%1$s, %2$s and %3$s more live in our house now.\nOur house is filling up: %1$s, %2$s and %3$s more.", a, b, more);
    }

    /** What it thinks of living together. */
    static DiaryWords.W houseRemark() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.house.remark",
                        "It's good not to be alone.\nThere's always room for good company.\nHome is better with somebody in it.\nI like that.\nWe'll get along."),
                Tr.s("screen.dynamicvillages.diary.w.house.remark.hard",
                        "I hope nobody minds an early riser.\nEverybody does their share, that's my rule."),
                Tr.s("screen.dynamicvillages.diary.w.house.remark.easy",
                        "I hope nobody minds a late sleeper.\nAs long as I get to lie in."),
                Tr.s("screen.dynamicvillages.diary.w.house.remark.chatty",
                        "Always somebody to talk to!\nThe evenings will never be boring!"),
                Tr.s("screen.dynamicvillages.diary.w.house.remark.quiet",
                        "I hope they like quiet evenings.\nThere's always a corner for me somewhere."),
                Tr.s("screen.dynamicvillages.diary.w.house.remark.quick",
                        "First one up gets the best chair.\nI'll race anybody to the table."),
                Tr.s("screen.dynamicvillages.diary.w.house.remark.steady",
                        "A house needs people in it.\nBit by bit it becomes a home."),
                Tr.s("screen.dynamicvillages.diary.w.house.remark.child",
                        "We're like a gang!\nI know where all the good hiding places are.\nIt's never boring at home!"));
    }

    // ---------------------------------------------------------------------
    // Kidnapped, and free again
    // ---------------------------------------------------------------------

    /** The kidnappers have somebody; it can still end well. */
    static DiaryWords.W caught(String name) {
        return plain(Tr.s("screen.dynamicvillages.diary.w.news.caught",
                "The kidnappers have got %1$s! Somebody has to do something.\nThey took %1$s. I keep looking over my shoulder.\n"
                        + "Kidnappers caught %1$s. Please, somebody help.\nThe kidnappers have %1$s. Everybody should be home at night.\n"
                        + "%1$s was caught by the kidnappers. We can't just leave it at that.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.caught.child",
                        "The kidnappers have got %1$s! I'm scared.\nThey took %1$s. That's not fair!", name));
    }

    /** ... somebody close: its child, a parent, somebody of its house, or one of its best friends ({@code who}). */
    static DiaryWords.W caughtClose(String who, String name) {
        return switch (who) {
            case "CHILD" -> plain(Tr.s("screen.dynamicvillages.diary.w.news.caught_child",
                    "The kidnappers have got %1$s. My own child.\nNot %1$s. Anybody but %1$s.\nThey took %1$s from us. Please, somebody bring my child home.", name), null);
            case "PARENT" -> plain(Tr.s("screen.dynamicvillages.diary.w.news.caught_parent",
                    "The kidnappers have got %1$s! That's my family!\nThey took %1$s. Somebody go after them. Please. Please.", name),
                    Tr.s("screen.dynamicvillages.diary.w.news.caught_parent.child",
                            "The kidnappers have got %1$s! I want to go and get them back!\nThey took %1$s. I can't stop crying.", name));
            case "FRIEND" -> plain(Tr.s("screen.dynamicvillages.diary.w.news.caught_friend",
                    "The kidnappers have got %1$s! That's my friend!\nThey took %1$s. Please, somebody get my friend back.\nNot %1$s! Anybody who can, please help my friend.", name),
                    Tr.s("screen.dynamicvillages.diary.w.news.caught_friend.child",
                            "The kidnappers have got my friend %1$s! Somebody help!\nThey took %1$s. I want my friend back.", name));
            default -> plain(Tr.s("screen.dynamicvillages.diary.w.news.caught_home",
                    "The kidnappers have got %1$s. We live under the same roof.\nThey took %1$s. I don't want to think about that empty bed at home.\n"
                            + "Not %1$s! Somebody has to bring them home.", name),
                    Tr.s("screen.dynamicvillages.diary.w.news.caught_home.child",
                            "The kidnappers have got somebody from our house! It's %1$s!\nThey took %1$s. Home isn't home like this.", name));
        };
    }

    /** Somebody got away from the kidnappers. */
    static DiaryWords.W freed(String name) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.freed",
                        "%1$s got away from the kidnappers!\nThe kidnappers had %1$s. Not any more!\n%1$s is free. What a relief.\n"
                                + "Good news: the kidnappers don't have %1$s any more.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.freed.hard",
                        "%1$s got away from the kidnappers. Now I can think about work again.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.freed.easy",
                        "%1$s got away from the kidnappers. I can stop worrying. I'm not made for it.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.freed.chatty",
                        "%1$s got away from the kidnappers! I want to hear the whole story!", name),
                Tr.s("screen.dynamicvillages.diary.w.news.freed.quiet",
                        "%1$s got away from the kidnappers. I was more worried than I showed.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.freed.quick",
                        "%1$s got away from the kidnappers! It felt like forever.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.freed.steady",
                        "%1$s got away from the kidnappers. I never gave up hope.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.freed.child",
                        "%1$s got away from the kidnappers! Hooray!\nThe kidnappers don't have %1$s any more! Ha!", name));
    }

    /** ... with a player's help. */
    static DiaryWords.W freedBy(String name, String player) {
        return plain(Tr.s("screen.dynamicvillages.diary.w.news.freed_by",
                "%2$s got %1$s away from the kidnappers!\n%1$s is free, and that's thanks to %2$s.\nThe kidnappers had %1$s. Then came %2$s.\n"
                        + "We owe %2$s a lot. %1$s is free again.", name, player),
                Tr.s("screen.dynamicvillages.diary.w.news.freed_by.child",
                        "%2$s saved %1$s from the kidnappers! So brave!\n%1$s is free! %2$s did it!", name, player));
    }

    /** ... somebody close to it; whoever helped is thanked after it. */
    static DiaryWords.W freedClose(String who, String name) {
        return switch (who) {
            case "CHILD" -> plain(Tr.s("screen.dynamicvillages.diary.w.news.freed_child",
                    "%1$s is free. My child is safe!\nThe kidnappers don't have %1$s any more. I can breathe again.\n%1$s got away. I'm never letting go again.", name), null);
            case "PARENT" -> plain(Tr.s("screen.dynamicvillages.diary.w.news.freed_parent",
                    "%1$s got away from the kidnappers. I've got my family back.\n%1$s is free! Nothing else matters.", name),
                    Tr.s("screen.dynamicvillages.diary.w.news.freed_parent.child",
                            "%1$s got away from the kidnappers! I want a hug!\n%1$s is free! I knew it! I knew it!", name));
            case "FRIEND" -> plain(Tr.s("screen.dynamicvillages.diary.w.news.freed_friend",
                    "%1$s got away from the kidnappers! I've got my friend back.\n%1$s is free! I've got so much to tell my friend.\n"
                            + "The kidnappers don't have %1$s any more. I was so worried about my friend.", name),
                    Tr.s("screen.dynamicvillages.diary.w.news.freed_friend.child",
                            "%1$s is free! My friend is free!\n%1$s got away from the kidnappers! That's one very big hug from me!", name));
            default -> plain(Tr.s("screen.dynamicvillages.diary.w.news.freed_home",
                    "%1$s got away from the kidnappers. Come home soon, you.\n%1$s is free! We'll all be under one roof again.\n"
                            + "Home wasn't the same without %1$s. And now, free again!", name),
                    Tr.s("screen.dynamicvillages.diary.w.news.freed_home.child",
                            "%1$s got away from the kidnappers! Soon we'll all be home again!\n%1$s is free! Hooray!", name));
        };
    }

    static String thanksTo(String player) {
        return Tr.s("screen.dynamicvillages.diary.w.news.freed_thanks",
                "Thank you, %1$s.\nThat was %1$s. I won't forget it.\n%1$s did that. I don't know how to say thank you.", player);
    }

    /** It got away itself, and no player had a hand in it. Nothing about how. */
    static DiaryWords.W freedSelf() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.freed_self",
                        "The kidnappers had me. I'm free again, and I still can't believe it.\nI'm free! I thought I'd never see home again.\n"
                                + "Kidnappers carried me off, but I got away.\nI was the kidnappers' prisoner. Not any more."),
                Tr.s("screen.dynamicvillages.diary.w.news.freed_self.hard",
                        "The kidnappers had me. I'm free, and I've never looked forward to work so much."),
                Tr.s("screen.dynamicvillages.diary.w.news.freed_self.easy",
                        "Caught by kidnappers, and free again. I think I've earned a very long rest."),
                Tr.s("screen.dynamicvillages.diary.w.news.freed_self.chatty",
                        "The kidnappers had me, and I got away! Wait till everybody hears this!"),
                Tr.s("screen.dynamicvillages.diary.w.news.freed_self.quiet",
                        "The kidnappers had me. I'm free now. I'd rather not talk about it yet."),
                Tr.s("screen.dynamicvillages.diary.w.news.freed_self.quick",
                        "Caught, and free again. My head's still spinning."),
                Tr.s("screen.dynamicvillages.diary.w.news.freed_self.steady",
                        "The kidnappers had me. I tried to stay calm, and now I'm free."),
                Tr.s("screen.dynamicvillages.diary.w.news.freed_self.child",
                        "The kidnappers caught me! But I got away!\nI was so scared. I'm free now. I want to go home."));
    }

    /** Somebody close was carried off for good. */
    static DiaryWords.W takenClose(String who, String name) {
        return switch (who) {
            case "CHILD" -> plain(Tr.s("screen.dynamicvillages.diary.w.news.taken_child",
                    "The kidnappers are gone, and our %1$s with them. There's nothing worse than this.\n%1$s is gone. My child is gone.\n"
                            + "I'd give everything I have to get %1$s back.", name), null);
            case "PARENT" -> plain(Tr.s("screen.dynamicvillages.diary.w.news.taken_parent",
                    "The kidnappers took %1$s away. That was my family.\n%1$s is gone. I'll never stop hoping.", name),
                    Tr.s("screen.dynamicvillages.diary.w.news.taken_parent.child",
                            "The kidnappers took %1$s away. I want everybody home. That's all I want.\n%1$s is gone. I cried and cried.", name));
            case "FRIEND" -> plain(Tr.s("screen.dynamicvillages.diary.w.news.taken_friend",
                    "The kidnappers took %1$s away. My friend is gone.\n%1$s is gone. I didn't even get to say goodbye.\nMy friend %1$s was carried off. I'll keep a place for them in my heart.", name),
                    Tr.s("screen.dynamicvillages.diary.w.news.taken_friend.child",
                            "The kidnappers took my friend %1$s away. That's so unfair.\n%1$s is gone. We were friends.", name));
            default -> plain(Tr.s("screen.dynamicvillages.diary.w.news.taken_home",
                    "The kidnappers took %1$s away. The house feels too big now.\n%1$s is gone. There's an empty bed at home.\n"
                            + "No more %1$s at home. I can't get used to that.", name),
                    Tr.s("screen.dynamicvillages.diary.w.news.taken_home.child",
                            "The kidnappers took %1$s away. We lived in the same house.\n%1$s is gone. It's too quiet at home.", name));
        };
    }

    // ---------------------------------------------------------------------
    // Family
    // ---------------------------------------------------------------------

    /** Somebody close died. */
    static DiaryWords.W deathClose(String who, String name) {
        return switch (who) {
            case "CHILD" -> plain(Tr.s("screen.dynamicvillages.diary.w.news.death_child",
                    "%1$s died. My child. I have no words.\nWe lost our %1$s. Nothing is right any more.\n%1$s is gone. I'll carry them in my heart, always.", name), null);
            case "PARENT" -> plain(Tr.s("screen.dynamicvillages.diary.w.news.death_parent",
                    "%1$s died. That was my family. I don't know what to do.\nI lost %1$s. I wasn't ready for that.\n%1$s is gone. I'll try to make them proud.", name),
                    Tr.s("screen.dynamicvillages.diary.w.news.death_parent.child",
                            "%1$s died. I want them back.\n%1$s is gone. I can't stop crying.", name));
            case "FRIEND" -> plain(Tr.s("screen.dynamicvillages.diary.w.news.death_friend",
                    "%1$s died. We were friends. I don't know what to say.\nI've lost a good friend. Goodbye, %1$s.\n%1$s is gone. I still had so much to tell them.\n"
                            + "Not %1$s. Who am I going to talk to now?", name),
                    Tr.s("screen.dynamicvillages.diary.w.news.death_friend.child",
                            "%1$s died. We were friends.\n%1$s is gone. I want my friend back.", name));
            default -> plain(Tr.s("screen.dynamicvillages.diary.w.news.death_home",
                    "%1$s died. We shared a house. I can't believe it.\n%1$s is gone. It'll be so quiet at home.\nWe lost %1$s. There's an empty bed at home now.", name),
                    Tr.s("screen.dynamicvillages.diary.w.news.death_home.child",
                            "%1$s died. We lived in the same house. I'm so sad.\n%1$s is gone. Who's going to sleep in that bed now?", name));
        };
    }

    /** Its own child grew up. */
    static DiaryWords.W grewUpChild(String name) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_child",
                        "Our %1$s is grown up. Where did the time go?\nMy little one isn't little any more. %1$s is grown up.\n%1$s is grown up. I'm so proud.\n"
                                + "%1$s grew up. To me they'll always be my little one.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_child.hard",
                        "Our %1$s is grown up. I've done something right.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_child.easy",
                        "Our %1$s is grown up. Now I can finally put my feet up.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_child.chatty",
                        "Our %1$s is grown up! I've got a hundred stories from when they were small!", name),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_child.quiet",
                        "Our %1$s is grown up. I wiped away a tear when nobody was looking.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_child.quick",
                        "Our %1$s is grown up already! That was much too fast!", name),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_child.steady",
                        "Our %1$s is grown up. Day by day, and then all at once.", name),
                null);
    }

    /** After the line about its own baby. */
    static String babyName(String name) {
        return Tr.s("screen.dynamicvillages.diary.w.news.baby_name",
                "The little one is called %1$s.\n%1$s. That's the name.\nHello, %1$s.\nWelcome to the world, %1$s.\n%1$s. It suits the little one.", name);
    }

    /** The first line of a newborn's own book. */
    static String bornSelf(String a, String b) {
        return Tr.s("screen.dynamicvillages.diary.w.news.born_self",
                "My very first page! I'm new here. %1$s and %2$s are my family.\nHello, world! I'm here! And there are %1$s and %2$s!\n"
                        + "I was born! Everything is so big. Good thing I've got %1$s and %2$s.\nI'm brand new! So is this book. %1$s and %2$s are my family.", a, b);
    }

    // ---------------------------------------------------------------------
    // The last thought and the title of such a day
    // ---------------------------------------------------------------------

    /** Somebody is still with the kidnappers when it goes to bed. */
    static String nightCaught(String name) {
        return Tr.s("screen.dynamicvillages.diary.w.night.caught",
                "%1$s is still with the kidnappers. I can't stop thinking about it.\nI hope somebody brings %1$s home tonight.\n"
                        + "Hold on, %1$s. Somebody has to come for you.\nHow can I sleep while they have %1$s?"
                        + "\nWhere is %1$s tonight? I don't want to think about it, and I do.\nPlease let %1$s be all right.\nI'll leave a light on in my head for %1$s.", name);
    }

    /** It was with the kidnappers itself, and is free. */
    static String nightFree() {
        return Tr.s("screen.dynamicvillages.diary.w.night.free",
                "I'm free. That's all I need tonight.\nWhat a day. I keep telling myself that it's over.\nI never want to see a kidnapper again.\n"
                        + "I'll never complain about an ordinary day again."
                        + "\nMy own thoughts, my own time. Nobody at the door.\nI keep looking at the sky. It's so big.\nFree. I like that word. I'll write it once more: free.");
    }

    static String titleCaught() { return Tr.s("screen.dynamicvillages.diary.w.title.caught", "A day of worry\nAn anxious day\nA day of waiting"
            + "\nSomebody is missing\nNo peace today\nA day of looking at the road\nHolding my breath\nA day of bad news"); }
    static String titleFree() { return Tr.s("screen.dynamicvillages.diary.w.title.free", "A day I won't forget\nFree again\nThe day I got away"
            + "\nOut of there\nMy own two feet\nThe best kind of ending\nNo more waiting"); }
}
