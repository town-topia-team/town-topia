package com.alex.test.ui.screen;

import com.alex.test.Tr;

/**
 * Village news and the three common waits in the villager's own way of talking (diary characters round 3,
 * docs/features/village-life/2026-12-21-diary-characters.plan.md). Sad news (a death, a kidnapping, a lost raid) has
 * plain wordings only. One key a line, every wording on its own line of the text, as in {@link DiaryWords}.
 */
final class DiaryNewsWords {

    private DiaryNewsWords() {}

    /** A merchant opened its stall. */
    static DiaryWords.W merchant() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.merchant",
                        "A merchant came to town.\nThere's a merchant in the village.\nA merchant set up shop today.\nA merchant's stall opened today.\nA merchant's come to do business.\nA merchant's here, with bags full of things.\nA merchant in town today.\nSomebody's behind the stall: a merchant."
                        + "\nThere's a merchant about. I like to look, even if I don't buy.\nA merchant's here. Something always smells of far away."
                        + "\nA merchant. I counted my emeralds. It didn't take long.\nThe merchant's stall is open. I wonder what the road brought us."
                        + "\nSomebody with things to sell came to the village today.\nA merchant's here today. A bit of the big world.\nThe merchant is in. Prices, too."
                        + "\nA merchant came by. The village feels bigger on such days."),
                Tr.s("screen.dynamicvillages.diary.w.news.merchant.hard",
                        "A merchant came. I'll look when the work's done.\nA merchant's in town. No time to browse.\n"
                                + "A merchant came by. I've got work to do first."
                        + "\nThe merchant's in town. I might need a thing or two for work.\nA merchant. Looking costs time. I'll look fast."),
                Tr.s("screen.dynamicvillages.diary.w.news.merchant.easy",
                        "A merchant came. A good excuse to wander over.\nA merchant! I'll stroll past later.\n"
                                + "A merchant's here. I'll just look. Slowly."
                        + "\nA merchant! Shopping is just walking slowly.\nThe merchant's here. They'll still be here in a bit, I hope."),
                Tr.s("screen.dynamicvillages.diary.w.news.merchant.chatty",
                        "A merchant! They always have stories from far away!\nA merchant came! New goods, new news!\nA merchant in town! I can't wait to hear where they've been."
                        + "\nThe merchant's here! I've got more questions than emeralds!\nA merchant! I want to hear about every village they've been to!"),
                Tr.s("screen.dynamicvillages.diary.w.news.merchant.quiet",
                        "A merchant came. I'll look from a distance first.\nA merchant's here. I'll go when it's less busy.\nA merchant came to town. I'm not one for crowds."
                        + "\nA merchant. I'll nod, I'll look, I'll go.\nThe merchant's here. All that calling and pointing. I'll go later."),
                Tr.s("screen.dynamicvillages.diary.w.news.merchant.quick",
                        "A merchant! Better get there before it's all gone.\nA merchant came. In and out, that's how I shop.\n"
                                + "Merchant in town. A quick look, then on."
                        + "\nThe merchant's here! First come, first served!\nA merchant. I know what I want, or I will in a minute."),
                Tr.s("screen.dynamicvillages.diary.w.news.merchant.steady",
                        "A merchant came. They always do, sooner or later.\nA merchant's here. I'll think about what I need first.\n"
                                + "A merchant in town. I look twice and buy once."
                        + "\nA merchant came. I don't need much, but I like to compare.\nThe merchant's here. I'll sleep on it before I buy anything."),
                Tr.s("screen.dynamicvillages.diary.w.news.merchant.child",
                        "A merchant came! I want to see everything!\nThere's a merchant! Do they have sweets?\n"
                                + "A merchant! With so many things!\nThe merchant's here! I want to touch it all!"
                        + "\nThe merchant has everything! I have one button!\nA merchant! I'm only going to look! And touch! A bit!"));
    }

    /** Raiders came, for somebody who was doing anything else at that moment, or whose book does not say what. */
    static DiaryWords.W raidSeen() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.raid_seen",
                        "The raid horn! Raiders at the village.\nRaiders came to the village.\nRaiders! I hope we're ready for them.\n"
                                + "The horn blew. Raiders.\nRaiders at the village. I hope everybody stays safe.\nA raid. My heart sank."),
                null,
                null,
                Tr.s("screen.dynamicvillages.diary.w.news.raid_seen.chatty",
                        "Raiders! Of all the visitors we could get!\nThe raid horn! That's a sound nobody likes."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_seen.quiet",
                        "Raiders. I'd rather not write much about it.\nThe raid horn. I don't like that sound."),
                null,
                null,
                Tr.s("screen.dynamicvillages.diary.w.news.raid_seen.child",
                        "Raiders came! I was scared.\nThe raid horn! It's so loud!\nRaiders! I want them to go away."));
    }

    /** ... for somebody asleep at that moment. */
    static DiaryWords.W raidAsleep() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.raid_asleep",
                        "Raiders came while I was asleep.\nThe raiders came in the middle of my sleep.\nI was asleep when the raiders came.\nFast asleep, and then: raiders.\nRaiders, just when I was sleeping."),
                null, null, null, null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.news.raid_asleep.child",
                        "I was asleep when the raiders came!\nRaiders came when I was sleeping. That's mean."));
    }

    /** ... for somebody running to safety, or there already. */
    static DiaryWords.W raidHide() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.raid_hide",
                        "The raid horn! Somewhere safe, and fast.\nThe horn blew. All I wanted was thick walls around me.\nRaiders! I held my breath.\nThe raid horn. I'm no fighter. I hid.\nThe horn! My legs knew what to do before I did.\nRaiders. I'm staying out of sight."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_hide.hard",
                        "The raid horn. Work can wait. Hiding can't.\nRaiders! My heart nearly stopped."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_hide.easy",
                        "The raid horn! I can hurry after all.\nRaiders. For once I didn't take my time."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_hide.chatty",
                        "The raid horn! For once I kept my mouth shut.\nRaiders! I only dared to whisper."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_hide.quiet",
                        "The horn. Hiding is something I'm good at.\nRaiders. I listened, and hoped."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_hide.quick",
                        "The horn! I didn't wait for a second one.\nRaiders! Hide first, think later."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_hide.steady",
                        "The raid horn. To safety, one step at a time.\nRaiders. I breathed slowly and waited."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_hide.child",
                        "The horn was so loud! I hid!\nRaiders came! I hid really well.\nI was so scared of the raiders. I hid."));
    }

    /** ... for a defender on alert. */
    static DiaryWords.W raidFight() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.raid_fight",
                        "The raid horn! Time to earn my keep.\nThe horn. This is what I'm here for.\nRaiders! My place is out there.\nTo arms! Raiders at the village.\nThe raid horn. Hiding is not my job.\nRaiders. They'll have to get past me first."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_fight.hard",
                        "The horn! Let them come. I'm ready.\nRaiders. This is the work that counts."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_fight.easy",
                        "The horn. So much for some peace and quiet.\nRaiders! They never come when I'm rested."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_fight.chatty",
                        "The horn! I've got a few words ready for them!\nRaiders! They'll hear what I think of them!"),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_fight.quiet",
                        "The horn. I said nothing and got ready.\nRaiders. No words needed."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_fight.quick",
                        "The horn! I was ready before it stopped.\nRaiders! No time to think."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_fight.steady",
                        "The raid horn. One deep breath, then to work.\nRaiders. I'll hold my ground."),
                null);
    }

    /** The raid was won, for somebody hiding until then. */
    static DiaryWords.W wonHiding() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.won_hiding",
                        "The raiders are beaten. I can come out again.\nIt's over. I kept out of sight, and I'm not ashamed of it.\nThe raiders lost. No more hiding.\nWe're safe. I can stop hiding.\nThe raiders are beaten, and I'm in one piece."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.news.won_hiding.chatty",
                        "The raiders are beaten! Now I can talk out loud again!"),
                Tr.s("screen.dynamicvillages.diary.w.news.won_hiding.quiet",
                        "The raiders are beaten. I waited a little longer, to be sure."),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.news.won_hiding.child",
                        "The raiders lost! I can come out now!\nWe won! I hid really well!"));
    }

    /** ... for somebody who slept through the end of it. */
    static DiaryWords.W wonAsleep() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.won_asleep",
                        "The raiders were beaten while I was asleep.\nThe raiders lost, and I was asleep for it.\nThe raid was won. I was in the middle of a dream.\nI slept, and the raiders lost. Good."),
                null, null, null, null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.news.won_asleep.child",
                        "The raiders lost, and I was asleep! I missed it!"));
    }

    /** ... for anybody else: nothing about what it did meanwhile. */
    static DiaryWords.W won() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.won_hide",
                        "The raiders are beaten. Safe again.\nIt's over. We're still here.\nThe raiders lost. I can breathe again.\nWe're safe. The raiders are beaten.\nThe raiders are beaten. What a relief."),
                Tr.s("screen.dynamicvillages.diary.w.news.won_hide.hard",
                        "The raiders are beaten. Back to work, then.\nSafe again. There's a day to catch up on."),
                Tr.s("screen.dynamicvillages.diary.w.news.won_hide.easy",
                        "The raiders are beaten. My heart can slow down now.\nIt's over. I need a long sit down."),
                Tr.s("screen.dynamicvillages.diary.w.news.won_hide.chatty",
                        "The raiders are beaten! I have to tell somebody!\nWe won! I could hug the whole village!"),
                Tr.s("screen.dynamicvillages.diary.w.news.won_hide.quiet",
                        "The raiders are beaten. The quiet is back.\nIt's over. I'm still listening, though."),
                Tr.s("screen.dynamicvillages.diary.w.news.won_hide.quick",
                        "The raiders are beaten, and not a moment too soon!\nIt's over! Good. On with things."),
                Tr.s("screen.dynamicvillages.diary.w.news.won_hide.steady",
                        "The raiders are beaten. We're still here, as always.\nIt's over. One thing at a time now."),
                Tr.s("screen.dynamicvillages.diary.w.news.won_hide.child",
                        "The raiders are gone! I was very brave!\nThe raiders lost! Ha!\nWe won! I'm going to be a guard too!"));
    }

    /** ... for a defender still on alert. */
    static DiaryWords.W wonFight() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.won_fight",
                        "We fought off the raiders!\nThe raiders are beaten. We held.\nThey came, they fought, they lost.\n"
                                + "We won. My arms are shaking.\nThe village is safe. We did that."),
                Tr.s("screen.dynamicvillages.diary.w.news.won_fight.hard",
                        "We beat the raiders. That's what the training is for.\nThe raiders are beaten. I gave it all I had."),
                Tr.s("screen.dynamicvillages.diary.w.news.won_fight.easy",
                        "We won! Now I'm lying down for a week.\nThe raiders are beaten. I'd like a quiet day next."),
                Tr.s("screen.dynamicvillages.diary.w.news.won_fight.chatty",
                        "We beat the raiders! Wait till you hear how!\nWe won! I'll be telling this one for years!"),
                Tr.s("screen.dynamicvillages.diary.w.news.won_fight.quiet",
                        "We won. I breathed out.\nThe raiders are beaten. No speeches from me."),
                Tr.s("screen.dynamicvillages.diary.w.news.won_fight.quick",
                        "We won! They should have run while they could.\nThe raiders are beaten. Next!"),
                Tr.s("screen.dynamicvillages.diary.w.news.won_fight.steady",
                        "We won. Step by step, as always.\nThe raiders are beaten. Patience and a firm stand."),
                null);
    }

    /** The raid was lost: plain and serious for everyone. */
    static DiaryWords.W raidLost() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.raid_lost",
                        "The raiders won. A dark day for the village.\nWe lost to the raiders. I don't know what to write.\nThe raiders beat us. I feel empty.\nThey won. We'll have to pick ourselves up.\nWe couldn't stop the raiders today.\nThe raiders won today. I'm glad I can still write this."),
                null,
                null,
                null,
                null,
                null,
                null,
                Tr.s("screen.dynamicvillages.diary.w.news.raid_lost.child",
                        "The raiders won. I don't want to talk about it.\nThe raiders won. I'm sad.\nWe lost. I want it to be yesterday again."));
    }

    /** ... while it was asleep. */
    static DiaryWords.W lostAsleep() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.lost_asleep",
                        "The raiders won while I was asleep.\nWe lost to the raiders. I was asleep.\nThe raiders beat us, and I was sleeping."),
                null, null, null, null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.news.lost_asleep.child",
                        "The raiders won when I was asleep. I'm sad."));
    }

    /** The raiders went away while it was asleep. */
    static DiaryWords.W leftAsleep() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.left_asleep",
                        "The raiders left while I was asleep.\nThe raiders are gone. I was asleep when they went.\nI slept, and the raiders left."),
                null, null, null, null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.news.left_asleep.child",
                        "The raiders went away when I was asleep! Good!"));
    }

    /** The raiders went away by themselves. */
    static DiaryWords.W raidLeft() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.raid_left",
                        "The raiders left at last.\nThe raiders are gone. I can think again.\nThey've gone. I hope they stay gone.\nThe raiders went away again.\nGone, finally. The raiders have left."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_left.hard",
                        "The raiders left. Back on our feet, everyone.\nThey're gone. There's a day's work to save."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_left.easy",
                        "The raiders left. I breathed out at last.\nGone. I need a rest after that."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_left.chatty",
                        "The raiders left! Good riddance, I say!\nThey've gone! What a story to tell!"),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_left.quiet",
                        "The raiders left. I listened a while to be sure.\nGone. It's quiet again."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_left.quick",
                        "The raiders left. Not fast enough for me.\nGone! About time."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_left.steady",
                        "The raiders left. Things will settle.\nThey've gone, as everything does in the end."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_left.child",
                        "The raiders went away! Good!\nThey're gone! I can play outside again!"));
    }

    /** Two others had a baby. */
    static DiaryWords.W birth(String a, String b) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.birth",
                        "%1$s and %2$s had a baby!\nA baby for %1$s and %2$s!\nGood news: %1$s and %2$s have a little one.\nThere's a new baby in the village. Well done, %1$s and %2$s.\nA little one for %1$s and %2$s. Lovely!"
                        + "\n%1$s and %2$s have a baby! We're one more.\nWelcome to the world, little one. %1$s and %2$s must be so happy."
                        + "\n%1$s and %2$s have somebody small to look after!\nSweet news from %1$s and %2$s: a baby!\nA new voice in the village: %1$s and %2$s had a baby.", a, b),
                Tr.s("screen.dynamicvillages.diary.w.news.birth.hard",
                        "%1$s and %2$s had a baby. One more pair of hands, one day.\nA baby for %1$s and %2$s. Now that's real work.", a, b),
                Tr.s("screen.dynamicvillages.diary.w.news.birth.easy",
                        "%1$s and %2$s had a baby. No more sleep for them.\nA baby for %1$s and %2$s. Babies nap all day. Wise.", a, b),
                Tr.s("screen.dynamicvillages.diary.w.news.birth.chatty",
                        "%1$s and %2$s had a baby! I can't wait to see it!\nA baby! %1$s and %2$s must be so proud! So am I!"
                        + "\nA baby for %1$s and %2$s! Everybody will be talking about it! I'll start!\n%1$s and %2$s had a baby! Who does it look like? I need to know!", a, b),
                Tr.s("screen.dynamicvillages.diary.w.news.birth.quiet",
                        "%1$s and %2$s had a baby. I smiled to myself.\nA baby for %1$s and %2$s. Small and new. Good.", a, b),
                Tr.s("screen.dynamicvillages.diary.w.news.birth.quick",
                        "%1$s and %2$s had a baby. They grow up fast!\nA baby for %1$s and %2$s already!", a, b),
                Tr.s("screen.dynamicvillages.diary.w.news.birth.steady",
                        "%1$s and %2$s had a baby. That's how a village goes on.\n"
                                + "A baby for %1$s and %2$s. Good things take their time.", a, b),
                Tr.s("screen.dynamicvillages.diary.w.news.birth.child",
                        "%1$s and %2$s had a baby! Can it play yet?\nA baby! It's so tiny!\n"
                                + "%1$s and %2$s have a baby. I'm bigger than it!"
                        + "\n%1$s and %2$s have a baby! I can teach it everything!\nA baby! I was one once, too!", a, b));
    }

    /** Its own baby. */
    static DiaryWords.W birthSelf() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.birth_self",
                        "We had a baby! Welcome, little one.\nOur baby is here. I can't stop looking.\nWe're parents! Nothing was ever this good.\nA little one of our own. Hello, you.\nOur little one is here. So small."),
                Tr.s("screen.dynamicvillages.diary.w.news.birth_self.hard",
                        "Our baby is here. Now I know what I'm working for.\nWe had a baby. I'll give that little one the best life."),
                Tr.s("screen.dynamicvillages.diary.w.news.birth_self.easy",
                        "We had a baby. Goodbye, sleep. It's worth it.\nOur baby is here. Somebody in this family naps as much as I do."),
                Tr.s("screen.dynamicvillages.diary.w.news.birth_self.chatty",
                        "We had a baby! Everybody has to hear about it!\nOur baby is here! I've so much to tell it!"),
                Tr.s("screen.dynamicvillages.diary.w.news.birth_self.quiet",
                        "We had a baby. I have no words, only a big smile.\nOur baby is here. I could look at it for hours."),
                Tr.s("screen.dynamicvillages.diary.w.news.birth_self.quick",
                        "We had a baby! It all went so fast!\nOur baby is here! Everything changed in a day."),
                Tr.s("screen.dynamicvillages.diary.w.news.birth_self.steady",
                        "We had a baby. One day at a time now.\nOur baby is here. The house feels full."),
                null);
    }

    /** Someone else grew up. */
    static DiaryWords.W grewUp(String name) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up",
                        "%1$s grew up today.\n%1$s isn't a child any more.\n%1$s is all grown up.\nSmall no longer: %1$s is grown up.\n"
                                + "%1$s is one of the grown ups now.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up.hard",
                        "%1$s grew up. Time to learn some real work.\n%1$s is grown up. Another good pair of hands.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up.easy",
                        "%1$s grew up. Where does the time go?\n%1$s is grown up now. I feel old.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up.chatty",
                        "%1$s grew up! I remember when they were this high!\n%1$s is all grown up! We'll have so much to talk about!", name),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up.quiet",
                        "%1$s grew up today. I'd seen it coming.\n%1$s is grown up. It happened so quietly.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up.quick",
                        "%1$s grew up! That was fast!\n%1$s is grown up already. Blink and you miss it.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up.steady",
                        "%1$s grew up today. All in good time.\n%1$s is grown up now. Day by day, that's how it goes.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up.child",
                        "%1$s grew up! No fair! I want to be big too!\n%1$s is a grown up now. Will they still play with me?\n"
                                + "%1$s got big today!", name));
    }

    /** It grew up itself. */
    static DiaryWords.W grewUpSelf() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_self",
                        "I grew up today. Nobody can call me little now!\nI'm grown up now. My clothes feel small.\nToday I'm not a child any more.\n"
                                + "Grown up! I wonder what I'll be.\nI was a child, and now I'm not. How strange."),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_self.hard",
                        "Grown up at last. Give me something to do!\nI grew up today. Time to show what I can do."),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_self.easy",
                        "I grew up today. Do I have to get up earlier now?\nGrown up. I'll miss the naps."),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_self.chatty",
                        "I'm grown up! Everyone has to know!\nGrown up! Now they have to let me join in!"),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_self.quiet",
                        "I grew up today. I don't feel very different.\nGrown up. I kept my favourite toy, just in case."),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_self.quick",
                        "I grew up! Finally! What took so long?\nGrown up! Let's go!"),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_self.steady",
                        "I grew up today. One step, then another.\nGrown up. I'll take it as it comes."),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_self.child",
                        "I'm grown up now! Look how tall I am!\nI grew up today! I'm not small any more!"));
    }

    /** Someone new came to live here. */
    static DiaryWords.W joined(String name) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.joined",
                        "Someone new moved in: %1$s.\n%1$s lives here now.\nA new neighbour: %1$s.\nWelcome to the village, %1$s.\n"
                                + "The village has one more: %1$s."
                        + "\n%1$s is one of us now.\nThere's a new name to learn: %1$s.\n%1$s came to live here. I hope they'll like it.\nA new face in the village: %1$s."
                        + "\nAnother pair of boots on our paths: %1$s.\nGood to see somebody choose this place: %1$s.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.joined.hard",
                        "%1$s moved in. Good, we can use the help.\nA new neighbour, %1$s. I hope they like work.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.joined.easy",
                        "%1$s moved in. I'll say hello when I get round to it.\nA new neighbour: %1$s. No need to rush the hello.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.joined.chatty",
                        "%1$s moved in! I'm going to find out everything!\nA new neighbour, %1$s! I've so many questions!"
                        + "\n%1$s lives here now! I've got so much to show them!\nSomebody new, %1$s! And they haven't heard any of my stories!", name),
                Tr.s("screen.dynamicvillages.diary.w.news.joined.quiet",
                        "%1$s moved in. I'll say hello one of these days.\nA new neighbour, %1$s. I hope they're the quiet sort."
                        + "\n%1$s lives here now. We'll nod at each other, to begin with.\nSomebody new: %1$s. I'll get used to it.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.joined.quick",
                        "%1$s moved in! I'd better be the first to say hello.\nA new neighbour, %1$s. That was quick.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.joined.steady",
                        "%1$s moved in. People come, the village grows.\nA new neighbour, %1$s. We'll get to know each other.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.joined.child",
                        "%1$s moved in! Do they want to play?\nSomeone new! %1$s! I hope they know games!\n"
                                + "%1$s lives here now. I'll show them my best stick."
                        + "\n%1$s! A new person! I wonder if they can whistle!\n%1$s is new here! I was here first!", name));
    }

    /** Its own first day here. */
    static DiaryWords.W joinedSelf() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.joined_self",
                        "Arrived in the village. A new home!\nMy first day in this village.\n"
                                + "I live here now. It feels good to write that.\nPut my bag down. This is home now.\nNew village, new page."),
                Tr.s("screen.dynamicvillages.diary.w.news.joined_self.hard",
                        "My first day here. Show me where the work is.\nI live here now. I'll earn my place."),
                Tr.s("screen.dynamicvillages.diary.w.news.joined_self.easy",
                        "My first day here. It looks like a nice place to sit.\n"
                                + "I live here now. The air's good, and nobody's in a hurry."),
                Tr.s("screen.dynamicvillages.diary.w.news.joined_self.chatty",
                        "My first day here! So many people to meet!\nI live here now! I'll say hello to the whole village!"),
                Tr.s("screen.dynamicvillages.diary.w.news.joined_self.quiet",
                        "My first day here. I'll keep to the edges for now.\nI live here now. It seems calm. I hope so."),
                Tr.s("screen.dynamicvillages.diary.w.news.joined_self.quick",
                        "My first day here. Unpacked in a minute.\nI live here now! What shall I do first?"),
                Tr.s("screen.dynamicvillages.diary.w.news.joined_self.steady",
                        "My first day here. I'll find my way, bit by bit.\nI live here now. Time to put down roots."),
                Tr.s("screen.dynamicvillages.diary.w.news.joined_self.child",
                        "We live here now! I want to see everything!\nNew village! Are there other children?"));
    }

    /** Kidnappers took someone: plain and serious. */
    static DiaryWords.W taken(String name) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.taken",
                        "The kidnappers took %1$s away. Nobody knows where to.\n%1$s was carried off for good. I don't know what to write.\n"
                                + "The kidnappers got away, and %1$s with them.\n"
                                + "%1$s is gone, carried off by kidnappers. We couldn't stop it.\n"
                                + "We lost %1$s to the kidnappers. I still can't believe it.", name),
                null,
                null,
                null,
                null,
                null,
                null,
                Tr.s("screen.dynamicvillages.diary.w.news.taken.child",
                        "The kidnappers took %1$s away. I'm so sad.\n%1$s is gone. The kidnappers are the worst.", name));
    }

    /** It was carried off itself. */
    static DiaryWords.W takenSelf() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.taken_self",
                        "Kidnappers carried me off!\nThey grabbed me and I couldn't get loose!\nI was kidnapped today. I thought of home the whole time.\nTaken by kidnappers! I want to go home.\nKidnappers took me. I've never been so scared."),
                null,
                null,
                null,
                null,
                null,
                null,
                Tr.s("screen.dynamicvillages.diary.w.news.taken_self.child",
                        "Kidnappers carried me away! It was awful!\nThey took me. I wanted to go home."));
    }

    /** Someone died: plain and serious. */
    static DiaryWords.W death(String name) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.death",
                        "Sad news: %1$s died.\n%1$s died. I can't believe it.\nWe lost %1$s.\n"
                                + "%1$s died. The village is quieter for it.\n%1$s died. I don't know what else to write.\n"
                                + "%1$s is gone. I'll remember them.", name),
                null,
                null,
                null,
                null,
                null,
                null,
                Tr.s("screen.dynamicvillages.diary.w.news.death.child",
                        "%1$s died. I'm very sad.\n%1$s died. They're not coming back. I cried.", name));
    }

    /** A new building is ready. */
    static DiaryWords.W building(String name) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.building",
                        "The %1$s is ready now.\nNew in the village: %1$s.\nSomething new to look at: %1$s.\n"
                                + "The village grew a little: %1$s."
                        + "\n%1$s! I like seeing the village grow."
                        + "\nOne more for the village: %1$s.\nThe news of the day: %1$s.\nThe map of the village needs one more word: %1$s.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.building.hard",
                        "The %1$s is ready. That's good, solid work.\nA new building: %1$s. Somebody worked hard on that.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.building.easy",
                        "The %1$s is ready. Building sounds like a lot of work.\nNew in the village: %1$s. I'll go and see it. Later.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.building.chatty",
                        "The %1$s is ready! Come and see!\nA new building, %1$s! Everyone has to go and look!"
                        + "\n%1$s! I'll tell everybody, in case they haven't seen it!\nNew: %1$s! I've got a lot to say about it already!", name),
                Tr.s("screen.dynamicvillages.diary.w.news.building.quiet",
                        "The %1$s is ready. I'll look when nobody's there.\nNew in the village: %1$s. I hope it's a quiet spot.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.building.quick",
                        "The %1$s is ready! I want to see it now.\nA new building: %1$s. What's next?", name),
                Tr.s("screen.dynamicvillages.diary.w.news.building.steady",
                        "The %1$s is ready. Block by block, that's how.\nNew in the village: %1$s. It'll stand a long time.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.building.child",
                        "The %1$s is ready! Can I go in?\nA new building! %1$s! I want to see it!\n"
                                + "%1$s is new! I'm going to run all the way round it!"
                        + "\n%1$s! I'm going to look at every bit of it!\nLook, %1$s! I want to be the first to see it!", name));
    }

    /** One that is ready for use, be it for the first time or again after a fault. */
    static DiaryWords.W buildingReady(String name) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.building_ready",
                        "The %1$s is ready now.\nReady for use: %1$s.\n%1$s: open and ready. Good for us.\nGood news: the %1$s is ready.\n"
                                + "The %1$s is ready. One thing less to wait for.\nReady when we are: %1$s.\nAll set: %1$s.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.building_ready.hard",
                        "The %1$s is ready. That's good, solid work.\nThe %1$s is ready. Now it can earn its keep.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.building_ready.easy",
                        "The %1$s is ready. Building sounds like a lot of work.\nThe %1$s is ready. I'll go and see it. Later.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.building_ready.chatty",
                        "The %1$s is ready! Come and see!\nThe %1$s is ready! I'll tell everybody, in case they haven't heard!", name),
                Tr.s("screen.dynamicvillages.diary.w.news.building_ready.quiet",
                        "The %1$s is ready. I'll look when nobody's there.\nThe %1$s is ready. I nodded at the news.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.building_ready.quick",
                        "The %1$s is ready! I want to see it now.\nReady: %1$s. What's next?", name),
                Tr.s("screen.dynamicvillages.diary.w.news.building_ready.steady",
                        "The %1$s is ready. Block by block, that's how.\nThe %1$s is ready. Everything in its time.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.building_ready.child",
                        "The %1$s is ready! Can I go and look?\nThe %1$s is ready! Hooray!", name));
    }

    /** Storage is nearly full; the ask for a Discard Bin follows it. */
    static DiaryWords.W storageFull() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.storage_full",
                        "The storage room is very full. Hardly room for anything more.\nStorage is nearly full. It can't take much more.\nThere's hardly a free spot left in storage.\nStorage is bursting.\nOur chests are packed to the lid."
                        + "\nYou can't close the chests without sitting on them. Not that I tried.\nStorage has eaten too much.\nWe've got more things than places for things."
                        + "\nStorage is close to full. I had a look and shook my head."),
                Tr.s("screen.dynamicvillages.diary.w.news.storage_full.hard",
                        "What good is hard work if storage has no room for it?\nStorage is nearly full. That slows everyone down."),
                Tr.s("screen.dynamicvillages.diary.w.news.storage_full.easy",
                        "Storage is so full, even finding a spot is work.\nStorage is packed. Somebody should do something. Not me, somebody."),
                Tr.s("screen.dynamicvillages.diary.w.news.storage_full.chatty",
                        "Has anyone seen our storage? It's packed!\nYou should see our storage! Not a gap left!"),
                Tr.s("screen.dynamicvillages.diary.w.news.storage_full.quiet",
                        "Storage is very full. I thought somebody should know.\nThere's hardly room in storage. I don't like to complain."),
                Tr.s("screen.dynamicvillages.diary.w.news.storage_full.quick",
                        "Storage is so full it takes ages to put one thing down!\nStorage is packed. It filled up faster than I can run."),
                Tr.s("screen.dynamicvillages.diary.w.news.storage_full.steady",
                        "Storage is nearly full. It's been coming for a while.\nThere's hardly a gap left in storage. It all adds up."),
                Tr.s("screen.dynamicvillages.diary.w.news.storage_full.child",
                        "Storage is SO full! It's like a wall of stuff!\nStorage is full up to the top! Where does it all go?"));
    }

    /** The Night Peddler was seen. */
    static DiaryWords.W peddlerSeen() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_seen",
                        "A shadowy figure sat by the edge of the village last night. Gone by morning.\n"
                                + "I saw a hooded stranger at the edge of town. Then I didn't.\nSomebody in a hood sat out there in the dark.\n"
                                + "There was a stranger in a hood at the edge of the village. I kept my distance.\n"
                                + "A hooded stranger passed through in the night."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_seen.hard",
                        "A hooded stranger at the edge of town. I had work to do, so I let it be.\n"
                                + "Somebody in a hood sat out there in the dark. Don't they have a job?"),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_seen.easy",
                        "A hooded stranger sat out there in the dark. It looked comfy, to be fair.\n"
                                + "I saw somebody in a hood last night. I was too tired to ask."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_seen.chatty",
                        "A hooded stranger! Who was it? Nobody knows!\n"
                                + "Somebody in a hood sat at the edge of town! I've got ten ideas who it was!"),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_seen.quiet",
                        "A hooded stranger sat in the dark and said nothing. I understood that.\n"
                                + "Somebody in a hood was out there. I told no one. Until now."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_seen.quick",
                        "A hooded stranger! One blink, and gone.\nSaw somebody in a hood. Gone before I could wave."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_seen.steady",
                        "A hooded stranger came in the night and left in the night.\n"
                                + "Somebody in a hood sat out there. I kept an eye on it."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_seen.child",
                        "I saw somebody in a hood! Really!\nThere was a spooky person outside! Nobody believes me!"));
    }

    /** The Night Peddler was chased off, for a defender. */
    static DiaryWords.W peddlerChasedFight() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased_fight",
                        "Spotted a hooded stranger at the edge of town. Chased them off!\n"
                                + "A hooded stranger at the edge of town. Not on our watch!\nWe sent a hooded stranger packing last night.\n"
                                + "Somebody in a hood was up to no good. Not any more.\nWe ran a hooded stranger out of town."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased_fight.hard",
                        "We chased off a hooded stranger. That's the job.\nA hooded stranger? Not while I'm on watch."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased_fight.easy",
                        "We had to chase off a hooded stranger. I'd just found a good spot to lean.\nChased a hooded stranger off. I'd rather have had a quiet night."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased_fight.chatty",
                        "We chased off a hooded stranger! You should have seen it!\nA hooded stranger! And now there isn't one!"),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased_fight.quiet",
                        "We chased off a hooded stranger. Nobody needed to say much.\nA hooded stranger. Gone now. It's quiet again."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased_fight.quick",
                        "We chased off a hooded stranger. That was quick work.\nA hooded stranger! Gone in seconds."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased_fight.steady",
                        "We saw a hooded stranger out of town. Firmly.\nA hooded stranger came. They won't hurry back."),
                null);
    }

    /** The Night Peddler was chased off, for the others. */
    static DiaryWords.W peddlerChased() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased",
                        "The guards chased a hooded stranger out of town.\nThe guards were after a hooded stranger. Gone now.\nThere was a hooded stranger about. The guards saw to it.\nThe guards sent somebody in a hood away last night.\nA hooded stranger, and then the guards. Then no stranger."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased.hard",
                        "The guards chased off a hooded stranger. They earn their keep.\n"
                                + "A hooded stranger got chased away. Good work, guards."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased.easy",
                        "The guards chased a hooded stranger. I'm glad it wasn't me running.\nThe guards were after somebody in a hood. I'm glad it wasn't my job."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased.chatty",
                        "The guards chased a hooded stranger! I want to know everything!\n"
                                + "Did you hear? The guards ran off somebody in a hood!"),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased.quiet",
                        "The guards chased somebody in a hood. I stayed out of it.\n"
                                + "A hooded stranger was sent away. It's quiet again."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased.quick",
                        "The guards chased a hooded stranger. It was over in no time.\nA hooded stranger, gone in no time."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased.steady",
                        "The guards saw off a hooded stranger. All in order again.\n"
                                + "A hooded stranger came and went, with a little help from the guards."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased.child",
                        "The guards chased somebody in a hood! It was like a story!\nThere was somebody in a hood, and the guards sent them away!"));
    }

    /** Someone bought from the Night Peddler. */
    static DiaryWords.W peddlerTraded() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_traded",
                        "Someone traded with that hooded stranger last night. I don't like it.\n"
                                + "I saw someone buy from a stranger in a hood. In the dark!\n"
                                + "That hooded stranger sold something to one of us. I wonder what.\n"
                                + "Somebody made a deal with the hooded stranger.\n"
                                + "Trading in the dark with a stranger in a hood. That's not how I do it."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_traded.hard",
                        "Someone bought from that hooded stranger. Honest work is better.\n"
                                + "A deal in the dark with a hooded stranger. I'd rather earn mine."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_traded.easy",
                        "Someone traded with a hooded stranger. Too much sneaking about for me.\n"
                                + "Somebody did a deal in the dark. I'd rather be asleep."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_traded.chatty",
                        "Someone traded with that hooded stranger! Who? I'm going to find out!\n"
                                + "A secret deal in the dark! Not so secret now!"),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_traded.quiet",
                        "Someone traded with the hooded stranger. I saw it and walked on.\n"
                                + "A deal in the dark. I'll say no more about it."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_traded.quick",
                        "Someone traded with a hooded stranger. It was over before I looked twice.\n"
                                + "A deal in the dark, done in a moment."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_traded.steady",
                        "Someone traded with that hooded stranger. I'd sleep on it first.\n"
                                + "A deal in the dark. Good trades don't hide."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_traded.child",
                        "Somebody bought something from a spooky stranger! What was it?\nA secret shop in the dark! I want to see it!"));
    }

    /** A lumberjack with no trees left. */
    static DiaryWords.W waitTrees() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.wait.no_trees",
                        "Not a tree left standing in reach.\nI've looked, and there's nothing left to cut.\nNo trees left to cut. Someone should plant saplings.\nSaplings take their time. I wish they didn't.\nNothing to chop. I'm waiting for saplings to grow.\nNothing for the axe to do. No trees left."
                        + "\nI came with an axe and found an empty sky.\nGrass, and me, and no trees.\nEvery tree I could reach is down. Now they need time."
                        + "\nA lumberjack without trees is only somebody with an axe.\nMy axe is sharp and has nowhere to go."
                        + "\nNo tree, no work. It's a simple trade.\nI'd cut a tree if there was one. There isn't.\nThe forest and I need a break from each other."
                        + "\nLittle saplings, please hurry up and be big.\nSomebody has to plant before I can chop.\nI know how long a tree takes. I'd rather not think about it."),
                Tr.s("screen.dynamicvillages.diary.w.wait.no_trees.hard",
                        "No trees left! I could fell ten today if they were there.\n"
                                + "Nothing left to chop. I hate standing about with a clean axe.\n"
                                + "I've cut everything in reach. More saplings, please!"),
                Tr.s("screen.dynamicvillages.diary.w.wait.no_trees.easy",
                        "No trees left. I'm not crying about it.\nNothing to chop. The axe needs a rest too.\nNo trees. I'll lean here until one grows."),
                Tr.s("screen.dynamicvillages.diary.w.wait.no_trees.chatty",
                        "No trees left! I tell everyone to plant some!\nNothing to chop. Who wants to hear about my axe?"),
                Tr.s("screen.dynamicvillages.diary.w.wait.no_trees.quiet",
                        "No trees left. It's very still out there.\nNothing to chop. Just me and a clean axe."),
                Tr.s("screen.dynamicvillages.diary.w.wait.no_trees.quick",
                        "No trees left! I was too fast for them.\nCut them all already. Grow faster, please.\nTrees grow slowly. I don't do anything slowly."),
                Tr.s("screen.dynamicvillages.diary.w.wait.no_trees.steady",
                        "No trees left to cut. Trees take their time. So can I.\nNothing to chop. I'll wait for the saplings.\nFirst the sapling, then the tree, then me."),
                null);
    }

    /** A miner waiting for the druid. */
    static DiaryWords.W waitMine() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.wait.mine_regrowing",
                        "The druid is growing the rock back. I waited my turn.\nNo rock yet. The druid will see to it.\nNothing to dig until the druid has grown the rock back.\nThe mine's growing back. I'm waiting for the druid.\nThe rock isn't ready. The druid's working on it.\nMy pickaxe has to wait until the rock is back."
                        + "\nI dug it all out, and now it needs time to come back.\nThe druid makes rock out of nothing. I make nothing out of rock. We're a good team."
                        + "\nI'm waiting for the rock. I've never written that before.\nGive it time, I tell myself. I'm giving it time.\nNothing to hit until the mine has grown back."
                        + "\nMy pickaxe and I are waiting for the druid's work."
                        + "\nThe rock is coming back. It's taking the long way.\nThe mine's growing back. I'd help, but I only know how to take rock away."
                        + "\nNobody told me a miner waits this much.\nYou can't hurry rock. I tried being cross with it.\nDig, wait, dig, wait. Right now it's wait."
                        + "\nAn empty mine is only a very big hole. It needs its rock back.\nThe druid grows it, I break it. Right now it's the druid's turn."
                        + "\nI never thought I'd miss a wall of stone.\nRock takes longer to grow than to break. I noticed.\nUntil the rock is back, I'm a miner without a mine."
                        + "\nBetween one rock and the next there's a lot of waiting.\nThe mine needs a while to be a mine again."),
                Tr.s("screen.dynamicvillages.diary.w.wait.mine_regrowing.hard",
                        "The rock's still growing back. I could be digging!\n"
                                + "Waiting for the druid to finish the mine. My pickaxe is getting bored.\n"
                                + "The mine's growing back. I can't stand still for long."
                        + "\nI'd dig with a spoon if there was anything to dig!\nNo rock! I sharpened my pickaxe until there was hardly any left."
                        + "\nThe druid's turn. I can't wait until it's mine!\nNothing to dig! What am I to do with two good arms?"),
                Tr.s("screen.dynamicvillages.diary.w.wait.mine_regrowing.easy",
                        "The mine's growing back. No hurry, druid.\nWaiting for the druid to grow the rock. I don't mind.\nNo rock yet. A rest, then. Not bad."
                        + "\nThe rock's growing. I'm not going to hurry it.\nThe mine needs a rest. So do I, as it happens."
                        + "\nThe rock's growing back. I'm keeping an eye on it. A closed one.\nNo rock, no digging. I didn't make the rules."),
                Tr.s("screen.dynamicvillages.diary.w.wait.mine_regrowing.chatty",
                        "The mine's growing back. I've got time for a chat!\nWaiting for rock to grow! Who wants to hear a story?"
                        + "\nThe mine's growing back! Ask me how rock grows! I've got no idea!\nI told the rock to hurry up! It doesn't say much!"),
                Tr.s("screen.dynamicvillages.diary.w.wait.mine_regrowing.quiet",
                        "The mine's growing back. I listened to the rock.\nWaiting for the druid. It's nice and still down there."
                        + "\nThe mine is growing back. You can nearly hear it.\nI'm waiting for the rock. We're both quiet about it."),
                Tr.s("screen.dynamicvillages.diary.w.wait.mine_regrowing.quick",
                        "The mine's growing back. Can't it grow faster?\nI dug it out too fast. Now I'm waiting for the druid."
                        + "\nNothing is slower than rock that has to grow.\nWaiting for rock. I wasn't built for it."),
                Tr.s("screen.dynamicvillages.diary.w.wait.mine_regrowing.steady",
                        "The mine's growing back. Rock takes the time it takes.\nWaiting for the druid to finish. No hurry."
                        + "\nFirst the rock, then the pickaxe. In that order.\nIt took the mountain a long time, too. I can wait."),
                null);
    }

    /** A rancher with full pens. */
    static DiaryWords.W waitRanch() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.wait.ranch_full",
                        "The pens are full. No room for little ones.\nEvery pen is packed. I let the animals be.\nNo more animals for now. The pens are full.\nThe ranch is full. Not one more fits.\nThe pens can't hold any more, so no little ones today.\nFull pens. That's a good thing, mostly."
                        + "\nNot even room for a small one. The pens are full.\nI counted noses. It's full in there.\nA full pen is a warm pen."
                        + "\nNo little ones for now. They'd have to stand on each other.\nThe pens are as full as they get. I'm a bit proud."
                        + "\nThe pens are full to the gate.\nIf one more moved in, I'd have to move out.\nFull is full. The pens said no before I did."
                        + "\nWhile the pens are full, nobody new gets in.\nThere's a limit to every pen, and we're at it.\nMore animals than gaps between them. The pens are full."
                        + "\nI could do with a bigger ranch. This one's full.\nA full ranch is a problem I like having.\nThere's no room in there for anybody, not even for a small idea."
                        + "\nThe pens are full. The little ones will have to wait for a place.\nEvery place in the pens is taken."),
                Tr.s("screen.dynamicvillages.diary.w.wait.ranch_full.hard",
                        "The pens are full. I'd raise more if there was room.\nFull ranch. That's good work, but I want to do more.\n"
                                + "No room for more animals. A bigger pen would keep me busy."
                        + "\nThe pens are full, and I still have two free hands!\nI could raise twice as many, if I had the pens for it."),
                Tr.s("screen.dynamicvillages.diary.w.wait.ranch_full.easy",
                        "The pens are full. The animals and I took it easy.\nFull pens. Nothing to do but lean on the fence.\n"
                                + "The ranch is full. Suits me."
                        + "\nThe pens are full, so nobody can ask me for more.\nFull is good. Full means finished."),
                Tr.s("screen.dynamicvillages.diary.w.wait.ranch_full.chatty",
                        "The pens are full! So many animals to talk to!\nFull ranch! I've got a name for every one of them!"
                        + "\nThe pens are full! It's like a party in there, and I wasn't asked!"),
                Tr.s("screen.dynamicvillages.diary.w.wait.ranch_full.quiet",
                        "The pens are full. The animals don't mind. Nor do I.\nFull pens. The animals are good company."
                        + "\nThe pens are full. I like them full. They ask for so little."),
                Tr.s("screen.dynamicvillages.diary.w.wait.ranch_full.quick",
                        "The pens filled up fast. No room left.\nThe pens are full already! I can't keep up with them."
                        + "\nThe pens are full! And I was just getting going!"),
                Tr.s("screen.dynamicvillages.diary.w.wait.ranch_full.steady",
                        "The pens are full. That's enough for now.\nA full ranch. We'll wait until there's room."
                        + "\nOne out, one in. That's how it goes with full pens."),
                null);
    }

    /** The clear ask after it, the same for everyone. */
    static String storageFullAsk() {
        return Tr.s("screen.dynamicvillages.diary.w.news.storage_full_ask",
                "Someone should put a Discard Bin in there.");
    }
}
