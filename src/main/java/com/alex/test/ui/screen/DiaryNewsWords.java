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
                        "A merchant came to town.\nThere's a merchant in the village.\nA merchant set up shop today.\n"
                                + "A merchant's stall opened today.\nSaw a merchant unpacking.\nA merchant's here, with bags full of things.\n"
                                + "A merchant in town today.\nSomebody new behind the stall: a merchant."),
                Tr.s("screen.dynamicvillages.diary.w.news.merchant.hard",
                        "A merchant came. I'll look when the work's done.\nA merchant's in town. No time to browse.\n"
                                + "A merchant came by. I've got work to do first."),
                Tr.s("screen.dynamicvillages.diary.w.news.merchant.easy",
                        "A merchant came. A good excuse to wander over.\nA merchant! I'll stroll past later.\n"
                                + "A merchant's here. I'll just look. Slowly."),
                Tr.s("screen.dynamicvillages.diary.w.news.merchant.chatty",
                        "A merchant! They always have stories from far away!\nA merchant came! New face, new news!\n"
                                + "A merchant in town! I can't wait to hear where they've been."),
                Tr.s("screen.dynamicvillages.diary.w.news.merchant.quiet",
                        "A merchant came. I looked from a distance.\nA merchant's here. I'll go when it's less busy.\n"
                                + "A merchant came to town. I'll wait until the crowd's gone."),
                Tr.s("screen.dynamicvillages.diary.w.news.merchant.quick",
                        "A merchant! Better get there before it's all gone.\nA merchant came. In and out, that's how I shop.\n"
                                + "Merchant in town. A quick look, then on."),
                Tr.s("screen.dynamicvillages.diary.w.news.merchant.steady",
                        "A merchant came. They always do, sooner or later.\nA merchant's here. I'll think about what I need first.\n"
                                + "A merchant in town. I look twice and buy once."),
                Tr.s("screen.dynamicvillages.diary.w.news.merchant.child",
                        "A merchant came! I want to see everything!\nThere's a merchant! Do they have sweets?\n"
                                + "A merchant! With so many things!\nThe merchant's here! I want to touch it all!"));
    }

    /** The raid horn, for someone who hides. */
    static DiaryWords.W raidHide() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.raid_hide",
                        "The raid horn! Ran to hide.\nThe horn blew. I got inside and shut the door.\n"
                                + "Raiders! I hid and held my breath.\nThe raid horn. Everybody ran.\nThe horn! I've never run so fast.\n"
                                + "Raiders outside. I stayed low and kept quiet."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_hide.hard",
                        "The raid horn. I dropped my tools and ran.\nRaiders! Work stopped, and so did my heart."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_hide.easy",
                        "The raid horn! I can run after all.\nRaiders. I've never got up so fast."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_hide.chatty",
                        "The raid horn! For once nobody talked.\nRaiders! We all whispered at once."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_hide.quiet",
                        "The horn. I hid where nobody would look.\nRaiders. I sat still and listened."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_hide.quick",
                        "The horn! I was hidden before it stopped.\nRaiders! Ran. Hid. Didn't look back."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_hide.steady",
                        "The raid horn. I walked to safety, then I ran.\nRaiders. I breathed slowly and waited."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_hide.child",
                        "The horn was so loud! I hid!\nRaiders came! I hid under a table.\nI was scared. I held on tight."));
    }

    /** The raid horn, for a defender. */
    static DiaryWords.W raidFight() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.raid_fight",
                        "The raid horn! Grabbed my weapon.\nThe horn. Time to do what I trained for.\n"
                                + "Raiders! I took my place with the others.\nTo arms! Raiders at the village.\n"
                                + "The raid horn. I ran towards it, not away.\nRaiders. I stood between them and our doors."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_fight.hard",
                        "The horn! Let them come. I'm ready.\nRaiders. This is the work that counts."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_fight.easy",
                        "The horn. So much for a quiet day.\nRaiders! I was just about to sit down."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_fight.chatty",
                        "The horn! We shouted to each other and ran!\nRaiders! I told them what I thought of them!"),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_fight.quiet",
                        "The horn. I picked up my weapon and said nothing.\nRaiders. I nodded to the others and went."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_fight.quick",
                        "The horn! I was out of the door before it stopped.\nRaiders! No time to think. I went."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_fight.steady",
                        "The raid horn. One deep breath, then my weapon.\nRaiders. I held my ground."),
                null);
    }

    /** The raid was won, for someone who hid. */
    static DiaryWords.W wonHide() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.won_hide",
                        "The raiders are beaten. Safe again.\nIt's over. Our guards did it.\nThe raiders lost. I came out of hiding.\n"
                                + "We're safe. The raiders are beaten.\nThe noise stopped. The raiders are beaten."),
                Tr.s("screen.dynamicvillages.diary.w.news.won_hide.hard",
                        "The raiders are beaten. Back to work, then.\nSafe again. There's a day to catch up on."),
                Tr.s("screen.dynamicvillages.diary.w.news.won_hide.easy",
                        "The raiders are beaten. My heart can slow down now.\nIt's over. I need a long sit down."),
                Tr.s("screen.dynamicvillages.diary.w.news.won_hide.chatty",
                        "The raiders are beaten! Everyone's talking at once!\nWe won! I could hug the whole village!"),
                Tr.s("screen.dynamicvillages.diary.w.news.won_hide.quiet",
                        "The raiders are beaten. The quiet is back.\nIt's over. I came out slowly."),
                Tr.s("screen.dynamicvillages.diary.w.news.won_hide.quick",
                        "The raiders are beaten, and not a moment too soon!\nOver already! Well done, guards."),
                Tr.s("screen.dynamicvillages.diary.w.news.won_hide.steady",
                        "The raiders are beaten. We're still here, as always.\n"
                                + "It's over. I looked to see that everything was still standing."),
                Tr.s("screen.dynamicvillages.diary.w.news.won_hide.child",
                        "The guards won! They're heroes!\nThe raiders lost! I came out of my hiding spot!\n"
                                + "We won! I'm going to be a guard too!"));
    }

    /** The raid was won, for a defender. */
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
                        "We won. I cleaned my weapon and sat down.\nThe raiders are beaten. No speeches from me."),
                Tr.s("screen.dynamicvillages.diary.w.news.won_fight.quick",
                        "We beat them before they knew it!\nThe raiders are beaten. Fast and clean."),
                Tr.s("screen.dynamicvillages.diary.w.news.won_fight.steady",
                        "We stood our ground and the raiders broke.\nWe won. Shoulder to shoulder, step by step."),
                null);
    }

    /** The raid was lost: plain and serious for everyone. */
    static DiaryWords.W raidLost() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.raid_lost",
                        "The raiders won. A dark day for the village.\nWe lost to the raiders. I don't know what to write.\n"
                                + "The raiders beat us. Everything is quiet now.\nThey won. We'll have to put things back together.\n"
                                + "We couldn't stop the raiders today.\nThe raiders won today. I'm glad I can still write this."),
                null,
                null,
                null,
                null,
                null,
                null,
                Tr.s("screen.dynamicvillages.diary.w.news.raid_lost.child",
                        "The raiders won. I don't want to talk about it.\nThe raiders won. Everybody's sad.\n"
                                + "We lost. I stayed close to the grown ups."));
    }

    /** The raiders went away by themselves. */
    static DiaryWords.W raidLeft() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.raid_left",
                        "The raiders left at last.\nThe raiders are gone. I can hear the birds again.\n"
                                + "They've gone. I opened the door a crack to check.\nThe raiders gave up and left.\n"
                                + "Gone, finally. The raiders have left."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_left.hard",
                        "The raiders left. Back on our feet, everyone.\nThey're gone. There's a day's work to save."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_left.easy",
                        "The raiders left. I breathed out at last.\nGone. I'm staying in my chair now."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_left.chatty",
                        "The raiders left! Good riddance, I say!\nThey've gone! We all started talking at once!"),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_left.quiet",
                        "The raiders left. I listened a while to be sure.\nGone. It's quiet again."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_left.quick",
                        "The raiders left. Not fast enough for me.\nGone! About time."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_left.steady",
                        "The raiders left. Things will settle.\nThey've gone, as everything does in the end."),
                Tr.s("screen.dynamicvillages.diary.w.news.raid_left.child",
                        "The raiders went away! I made a face at them!\nThey're gone! I can play outside again!"));
    }

    /** Two others had a baby. */
    static DiaryWords.W birth(String a, String b) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.birth",
                        "%1$s and %2$s had a baby!\nA baby for %1$s and %2$s today.\nGood news: %1$s and %2$s have a little one.\n"
                                + "There's a new baby in the village. Well done, %1$s and %2$s.\n%1$s and %2$s are holding a baby. It's theirs!", a, b),
                Tr.s("screen.dynamicvillages.diary.w.news.birth.hard",
                        "%1$s and %2$s had a baby. One more pair of hands, one day.\nA baby for %1$s and %2$s. Now that's real work.", a, b),
                Tr.s("screen.dynamicvillages.diary.w.news.birth.easy",
                        "%1$s and %2$s had a baby. No more sleep for them.\nA baby for %1$s and %2$s. Babies nap all day. Wise.", a, b),
                Tr.s("screen.dynamicvillages.diary.w.news.birth.chatty",
                        "%1$s and %2$s had a baby! I had to tell everyone!\nA baby! %1$s and %2$s must be so proud! So am I!", a, b),
                Tr.s("screen.dynamicvillages.diary.w.news.birth.quiet",
                        "%1$s and %2$s had a baby. I smiled to myself.\nA baby for %1$s and %2$s. So small, so loud.", a, b),
                Tr.s("screen.dynamicvillages.diary.w.news.birth.quick",
                        "%1$s and %2$s had a baby. They grow up fast!\nA baby for %1$s and %2$s already!", a, b),
                Tr.s("screen.dynamicvillages.diary.w.news.birth.steady",
                        "%1$s and %2$s had a baby. That's how a village goes on.\n"
                                + "A baby for %1$s and %2$s. Good things take their time.", a, b),
                Tr.s("screen.dynamicvillages.diary.w.news.birth.child",
                        "%1$s and %2$s had a baby! Can it play yet?\nA baby! It's so tiny!\n"
                                + "%1$s and %2$s have a baby. I'm bigger than it!", a, b));
    }

    /** Its own baby. */
    static DiaryWords.W birthSelf() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.birth_self",
                        "We had a baby! Welcome, little one.\nOur baby is here. I can't stop looking.\n"
                                + "Our baby was born today. The best day.\nA little one of our own. Hello, you.\n"
                                + "I held our baby today. So small."),
                Tr.s("screen.dynamicvillages.diary.w.news.birth_self.hard",
                        "Our baby is here. Now I know what I'm working for.\nWe had a baby. I'll give that little one the best life."),
                Tr.s("screen.dynamicvillages.diary.w.news.birth_self.easy",
                        "We had a baby. Goodbye, sleep. It's worth it.\nOur baby is here. We both yawned at the same time."),
                Tr.s("screen.dynamicvillages.diary.w.news.birth_self.chatty",
                        "We had a baby! I've told everybody twice!\nOur baby is here! I haven't stopped talking to it!"),
                Tr.s("screen.dynamicvillages.diary.w.news.birth_self.quiet",
                        "We had a baby. I have no words, only a big smile.\nOur baby is here. I just sat and watched it breathe."),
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
                        "%1$s grew up today.\n%1$s isn't a child any more.\n%1$s is all grown up.\nNo more school for %1$s.\n"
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
                        "I grew up today. No more school!\nI'm grown up now. My clothes feel small.\nToday I'm not a child any more.\n"
                                + "Grown up! I wonder what I'll be.\nThis morning I was a child. Not any more."),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_self.hard",
                        "Grown up at last. Give me something to do!\nI grew up today. Time to show what I can do."),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_self.easy",
                        "I grew up today. Do I have to get up earlier now?\nGrown up. I'll miss the naps."),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_self.chatty",
                        "I'm grown up! I've told everyone!\nGrown up! Now they have to let me join in!"),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_self.quiet",
                        "I grew up today. I don't feel very different.\nGrown up. I kept my favourite toy, just in case."),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_self.quick",
                        "I grew up! Finally! What took so long?\nGrown up! Let's go!"),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_self.steady",
                        "I grew up today. One step, then another.\nGrown up. I'll take it as it comes."),
                Tr.s("screen.dynamicvillages.diary.w.news.grew_up_self.child",
                        "I'm grown up now! Look how tall I am!\nI grew up today! No more lessons!"));
    }

    /** Someone new came to live here. */
    static DiaryWords.W joined(String name) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.joined",
                        "Someone new moved in: %1$s.\n%1$s lives here now.\nA new neighbour: %1$s.\nWelcome to the village, %1$s.\n"
                                + "The village has one more: %1$s.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.joined.hard",
                        "%1$s moved in. Good, we can use the help.\nA new neighbour, %1$s. I hope they like work.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.joined.easy",
                        "%1$s moved in. I'll say hello when I get round to it.\nA new neighbour: %1$s. No need to rush the hello.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.joined.chatty",
                        "%1$s moved in! I'm going to find out everything!\nA new neighbour, %1$s! I've so many questions!", name),
                Tr.s("screen.dynamicvillages.diary.w.news.joined.quiet",
                        "%1$s moved in. I'll say hello one of these days.\nA new neighbour, %1$s. I hope they're the quiet sort.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.joined.quick",
                        "%1$s moved in! I'd better be the first to say hello.\nA new neighbour, %1$s. That was quick.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.joined.steady",
                        "%1$s moved in. People come, the village grows.\nA new neighbour, %1$s. We'll get to know each other.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.joined.child",
                        "%1$s moved in! Do they want to play?\nSomeone new! %1$s! I hope they know games!\n"
                                + "%1$s lives here now. I'll show them my best stick.", name));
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
                        "My first day here. I kept to the edges.\nI live here now. It seems calm. I hope so."),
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
                        "Kidnappers took %1$s! I hope they come home.\n%1$s was carried off today. We have to get them back.\n"
                                + "They took %1$s. I can't think about anything else.\n"
                                + "%1$s is gone, taken by kidnappers. Please, somebody help.\n"
                                + "I keep looking down the road for %1$s. Kidnappers took them.", name),
                null,
                null,
                null,
                null,
                null,
                null,
                Tr.s("screen.dynamicvillages.diary.w.news.taken.child",
                        "Kidnappers took %1$s. I want %1$s to come back.\nThey took %1$s. I'm scared.", name));
    }

    /** It was carried off itself. */
    static DiaryWords.W takenSelf() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.taken_self",
                        "Kidnappers carried me off!\nThey grabbed me and I couldn't get loose!\n"
                                + "I was kidnapped today. I thought of home the whole time.\n"
                                + "Taken by kidnappers! I shouted until I had no voice.\nKidnappers took me. I've never been so scared."),
                null,
                null,
                null,
                null,
                null,
                null,
                Tr.s("screen.dynamicvillages.diary.w.news.taken_self.child",
                        "Kidnappers carried me away! I kicked!\nThey took me. I wanted to go home."));
    }

    /** Someone died: plain and serious. */
    static DiaryWords.W death(String name) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.death",
                        "Sad news: %1$s died.\n%1$s died today. I can't believe it.\nWe lost %1$s today.\n"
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
                        "%1$s is ready now.\nNew in the village: %1$s.\nA new building: %1$s.\nSomething new to look at: %1$s.\n"
                                + "The village grew a little. New today: %1$s.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.building.hard",
                        "%1$s is ready. That's good, solid work.\nA new building: %1$s. Somebody worked hard on that.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.building.easy",
                        "%1$s is ready. I got tired just looking at it.\nNew in the village: %1$s. I'll go and see it. Later.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.building.chatty",
                        "%1$s is ready! Come and see!\nA new building, %1$s! I've told everyone to go and look!", name),
                Tr.s("screen.dynamicvillages.diary.w.news.building.quiet",
                        "%1$s is ready. I'll look when nobody's there.\nNew in the village: %1$s. I hope it's a quiet spot.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.building.quick",
                        "%1$s is ready already! That went up fast.\nA new building: %1$s. What's next?", name),
                Tr.s("screen.dynamicvillages.diary.w.news.building.steady",
                        "%1$s is ready. Block by block, that's how.\nNew in the village: %1$s. It'll stand a long time.", name),
                Tr.s("screen.dynamicvillages.diary.w.news.building.child",
                        "%1$s is ready! Can I go in?\nA new building! %1$s! I want to see it!\n"
                                + "%1$s is new! I'm going to run all the way round it!", name));
    }

    /** Storage is nearly full; the ask for a Discard Bin follows it. */
    static DiaryWords.W storageFull() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.storage_full",
                        "The storage room was so full today I could barely fit my things in.\n"
                                + "I had to squeeze my things into storage. It's full to the roof.\nThere's hardly a free spot left in storage.\n"
                                + "Storage is bursting. I had to push.\nI opened a chest in storage and things nearly fell out."),
                Tr.s("screen.dynamicvillages.diary.w.news.storage_full.hard",
                        "I work all day, and storage has no room for it.\nStorage is nearly full. That slows everyone down."),
                Tr.s("screen.dynamicvillages.diary.w.news.storage_full.easy",
                        "Storage is so full, even finding a spot is work.\nStacking things in storage took for ever. It's packed."),
                Tr.s("screen.dynamicvillages.diary.w.news.storage_full.chatty",
                        "Has anyone seen our storage? It's packed!\nYou should see our storage! Not a gap left!"),
                Tr.s("screen.dynamicvillages.diary.w.news.storage_full.quiet",
                        "Storage is very full. I thought somebody should know.\n"
                                + "I could hardly fit my things in storage. I don't like to complain."),
                Tr.s("screen.dynamicvillages.diary.w.news.storage_full.quick",
                        "Storage is so full it takes ages to put one thing down!\nNo quick stop at storage today. It's packed."),
                Tr.s("screen.dynamicvillages.diary.w.news.storage_full.steady",
                        "Storage is nearly full. It's been coming for a while.\nI looked for a gap in storage for a long time."),
                Tr.s("screen.dynamicvillages.diary.w.news.storage_full.child",
                        "Storage is SO full! It's like a wall of stuff!\nI couldn't even see over all the things in storage!"));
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
                        "Spotted a hooded stranger at the edge of town. Chased him off!\n"
                                + "A hooded stranger at the edge of town. Not on our watch!\nWe sent a hooded stranger packing last night.\n"
                                + "Somebody in a hood was up to no good. He's gone now.\nWe ran a hooded stranger out of town."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased_fight.hard",
                        "We chased off a hooded stranger. That's the job.\nA hooded stranger? Not while I'm on watch."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased_fight.easy",
                        "We had to chase off a hooded stranger. I'd just found a good spot to lean.\n"
                                + "Chased a hooded stranger. More running than I like."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased_fight.chatty",
                        "We chased off a hooded stranger! You should have seen it!\nA hooded stranger! We shouted, he ran!"),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased_fight.quiet",
                        "We chased off a hooded stranger. Nobody needed to say much.\nA hooded stranger. He's gone. It's quiet again."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased_fight.quick",
                        "We chased off a hooded stranger. He was fast. We were faster.\nA hooded stranger! Gone in seconds."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased_fight.steady",
                        "We saw a hooded stranger out of town. Firmly.\nA hooded stranger came. We stood there until he left."),
                null);
    }

    /** The Night Peddler was chased off, for the others. */
    static DiaryWords.W peddlerChased() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased",
                        "The guards chased a hooded stranger out of town.\nI heard the guards run. They were after a hooded stranger.\n"
                                + "There was a hooded stranger about. The guards saw to it.\n"
                                + "The guards sent somebody in a hood away last night.\n"
                                + "A hooded stranger, and then the guards. Then no stranger."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased.hard",
                        "The guards chased off a hooded stranger. They earn their keep.\n"
                                + "A hooded stranger got chased away. Good work, guards."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased.easy",
                        "The guards chased a hooded stranger. I'm glad it wasn't me running.\n"
                                + "Lots of running last night. The guards were after somebody in a hood."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased.chatty",
                        "The guards chased a hooded stranger! I want to know everything!\n"
                                + "Did you hear? The guards ran off somebody in a hood!"),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased.quiet",
                        "The guards chased somebody in a hood. I stayed out of it.\n"
                                + "A hooded stranger was sent away. It's quiet again."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased.quick",
                        "The guards chased a hooded stranger. It was over in no time.\n"
                                + "A hooded stranger, gone as fast as he could run."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased.steady",
                        "The guards saw off a hooded stranger. All in order again.\n"
                                + "A hooded stranger came and went, with a little help from the guards."),
                Tr.s("screen.dynamicvillages.diary.w.news.peddler_chased.child",
                        "The guards chased a man in a hood! It was like a story!\n"
                                + "There was a hooded man, and the guards went after him! So fast!"));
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
                        "Somebody bought something from a spooky man! What was it?\nA secret shop in the dark! I want to see it!"));
    }

    /** A lumberjack with no trees left. */
    static DiaryWords.W waitTrees() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.wait.no_trees",
                        "Not a tree left standing in reach.\nI walked the woods and found only stumps.\n"
                                + "No trees left to cut. Someone should plant saplings.\nStumps, stumps and more stumps.\n"
                                + "Nothing to chop. I'm waiting for saplings to grow.\nNothing for the axe to do. No trees left."),
                Tr.s("screen.dynamicvillages.diary.w.wait.no_trees.hard",
                        "No trees left! I could fell ten today if they were there.\n"
                                + "Nothing left to chop. I hate standing about with a clean axe.\n"
                                + "I've cut everything in reach. More saplings, please!"),
                Tr.s("screen.dynamicvillages.diary.w.wait.no_trees.easy",
                        "No trees left. I sat on a stump. It's a good stump.\nNothing to chop. The axe needs a rest too.\n"
                                + "No trees. I'll lean here until one grows."),
                Tr.s("screen.dynamicvillages.diary.w.wait.no_trees.chatty",
                        "No trees left! I tell everyone to plant some!\nNothing to chop, so I talked to the stumps."),
                Tr.s("screen.dynamicvillages.diary.w.wait.no_trees.quiet",
                        "No trees left. It's very still out there.\nNothing to chop. Just me and the stumps."),
                Tr.s("screen.dynamicvillages.diary.w.wait.no_trees.quick",
                        "No trees left! I was too fast for them.\nCut them all already. Grow faster, please."),
                Tr.s("screen.dynamicvillages.diary.w.wait.no_trees.steady",
                        "No trees left to cut. Trees take their time. So can I.\nNothing to chop. I'll wait for the saplings."),
                null);
    }

    /** A miner waiting for the druid. */
    static DiaryWords.W waitMine() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.wait.mine_regrowing",
                        "The druid is growing the rock back. I waited my turn.\nNo rock yet. The druid says it will not be long.\n"
                                + "Nothing to dig until the druid has grown the rock back.\nThe mine's growing back. I'm waiting for the druid.\n"
                                + "The rock isn't ready. The druid's working on it.\nMy pickaxe has to wait until the rock is back."),
                Tr.s("screen.dynamicvillages.diary.w.wait.mine_regrowing.hard",
                        "The rock's still growing back. I could be digging!\n"
                                + "Waiting for the druid to finish the mine. My pickaxe is getting bored.\n"
                                + "The mine's growing back. I can't stand still for long."),
                Tr.s("screen.dynamicvillages.diary.w.wait.mine_regrowing.easy",
                        "The mine's growing back. No hurry, druid.\n"
                                + "Waiting for the druid to grow the rock. I found a soft spot to wait.\n"
                                + "No rock yet. A rest in the cool. Not bad."),
                Tr.s("screen.dynamicvillages.diary.w.wait.mine_regrowing.chatty",
                        "The mine's growing back. I've got time for a chat!\nWaiting for rock to grow! Who wants to hear a story?"),
                Tr.s("screen.dynamicvillages.diary.w.wait.mine_regrowing.quiet",
                        "The mine's growing back. I listened to the rock.\nWaiting for the druid. It's nice and still down there."),
                Tr.s("screen.dynamicvillages.diary.w.wait.mine_regrowing.quick",
                        "The mine's growing back. Can't it grow faster?\nI dug it out too fast. Now I'm waiting for the druid."),
                Tr.s("screen.dynamicvillages.diary.w.wait.mine_regrowing.steady",
                        "The mine's growing back. Rock takes the time it takes.\nWaiting for the druid to finish. No hurry."),
                null);
    }

    /** A rancher with full pens. */
    static DiaryWords.W waitRanch() {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.wait.ranch_full",
                        "The pens are full. No room for little ones.\nEvery pen is packed. I let the animals be.\n"
                                + "No more animals for now. The pens are full.\nThe ranch is full. Not one more fits.\n"
                                + "The pens can't hold any more, so no little ones today.\nFull pens, and everybody's chewing."),
                Tr.s("screen.dynamicvillages.diary.w.wait.ranch_full.hard",
                        "The pens are full. I'd raise more if there was room.\nFull ranch. That's good work, but I want to do more.\n"
                                + "No room for more animals. A bigger pen would keep me busy."),
                Tr.s("screen.dynamicvillages.diary.w.wait.ranch_full.easy",
                        "The pens are full. The animals and I took it easy.\nFull pens. Nothing to do but lean on the fence.\n"
                                + "The ranch is full. Suits me."),
                Tr.s("screen.dynamicvillages.diary.w.wait.ranch_full.chatty",
                        "The pens are full! So many animals to talk to!\nFull ranch! I've got a name for every one of them!"),
                Tr.s("screen.dynamicvillages.diary.w.wait.ranch_full.quiet",
                        "The pens are full. The animals don't mind. Nor do I.\nFull pens. I stood with the animals for a while."),
                Tr.s("screen.dynamicvillages.diary.w.wait.ranch_full.quick",
                        "The pens filled up fast. No room left.\nFull already! I can't keep up with them."),
                Tr.s("screen.dynamicvillages.diary.w.wait.ranch_full.steady",
                        "The pens are full. That's enough for now.\nA full ranch. We'll wait until there's room."),
                null);
    }

    /** The clear ask after it, the same for everyone. */
    static String storageFullAsk() {
        return Tr.s("screen.dynamicvillages.diary.w.news.storage_full_ask",
                "Someone should put a Discard Bin in there.");
    }
}
