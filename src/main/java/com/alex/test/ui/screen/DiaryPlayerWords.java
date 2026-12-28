package com.alex.test.ui.screen;

import com.alex.test.Tr;

/**
 * What a player did, in the villager's own way of talking (docs/features/village-life/2026-12-28-honest-diary.plan.md round 3).
 * One key a line, every wording on its own line of the text, as in {@link DiaryWords}. What each may claim stands on the sheet
 * in 2026-12-28-honest-diary.md: never why the player did it, that it happened before, or how good or new a thing is.
 * %1$s is always the player; a thing comes as "an iron axe", "iron boots" or "cookies", so never "it" or "them" after it.
 */
final class DiaryPlayerWords {

    private DiaryPlayerWords() {}

    /** The player untied it, or struck down the kidnapper that held it. */
    static DiaryWords.W freed(String name) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.player.freed",
                        "%1$s got me away from the kidnappers. I'll never forget that.\nI'm free, and that's thanks to %1$s.\n"
                                + "%1$s saved me from the kidnappers.\nThe kidnappers had me. Then %1$s was there.\n"
                                + "I owe %1$s my freedom.\nFree! Thank you, %1$s. A thousand times.\n"
                                + "I thought that was the end of me. Then came %1$s.\n%1$s, if you ever read this: thank you.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.freed.hard",
                        "%1$s got me out. I owe %1$s a good day's work.\nFree, thanks to %1$s. I pay my debts.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.freed.easy",
                        "%1$s saved me. I'd like to lie down for a week now.\nSaved by %1$s. No more adventures for me, please.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.freed.chatty",
                        "%1$s saved me! I'll tell that story for years!\nEverybody has to hear what %1$s did for me!", name),
                Tr.s("screen.dynamicvillages.diary.w.player.freed.quiet",
                        "%1$s got me back. I'm no good at saying it, so I write it here: thank you.\nThank you, %1$s. I mean it.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.freed.quick",
                        "Taken, then saved by %1$s. My head's still spinning.\n%1$s got me out of there. What a day.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.freed.steady",
                        "%1$s saved me. I'll remember that all my life.\nSafe, thanks to %1$s. One breath at a time.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.freed.child",
                        "%1$s saved me from the bad people!\n%1$s is my hero!\nI was so scared, and then %1$s saved me!", name));
    }

    /** The player hurt it: with a weapon, an arrow or anything else, on purpose or not. */
    static DiaryWords.W hit(String name) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.player.hit",
                        "%1$s hurt me today. I don't understand it.\nOw. That was %1$s.\n%1$s hurt me. What did I do?\n"
                                + "I got hurt, and it was %1$s.\n%1$s hurt me. An accident, I hope.\nThat hurt, %1$s.\n"
                                + "I thought %1$s was on our side.\nI'd like to keep a step away from %1$s for now.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.hit.hard",
                        "%1$s hurt me. I'd rather think about work than about that.\nHurt by %1$s. I'll live.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.hit.easy",
                        "%1$s hurt me. And all I wanted was a nice day.\n%1$s hurt me. That calls for a long rest.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.hit.chatty",
                        "%1$s hurt me! Can you believe it?\nI have a few words to say to %1$s!", name),
                Tr.s("screen.dynamicvillages.diary.w.player.hit.quiet",
                        "%1$s hurt me. I'd rather not talk about it.\nI'd like to stay out of %1$s's way.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.hit.quick",
                        "%1$s hurt me. I didn't see that coming.\nOuch, %1$s! Mind what you're doing!", name),
                Tr.s("screen.dynamicvillages.diary.w.player.hit.steady",
                        "%1$s hurt me. I'll give it time.\nIt hurt, what %1$s did. Trust grows slowly.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.hit.child",
                        "%1$s hurt me. That's mean!\nOw! %1$s did that!\nI don't like %1$s today.", name));
    }

    /** The player gave it this job. No "new" and no "first": it may have had it before. */
    static DiaryWords.W hired(String name, String job) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.player.hired",
                        "%1$s gave me a job: %2$s.\nMy job from now on: %2$s. That was %1$s's idea.\n"
                                + "%2$s. That's what I am now. %1$s decided it.\nSo, %2$s it is. I hope %1$s won't regret it.\n"
                                + "%1$s handed me the job. %2$s! I'd better do it well.\nMy job is %2$s now, says %1$s.\n"
                                + "%2$s! I like the sound of that. Thank you, %1$s.\nA note to myself: my job is %2$s now. %1$s said so.", name, job),
                Tr.s("screen.dynamicvillages.diary.w.player.hired.hard",
                        "%1$s gave me a job: %2$s. I'll give it everything.\n%2$s. Good, honest work. Thank you, %1$s.", name, job),
                Tr.s("screen.dynamicvillages.diary.w.player.hired.easy",
                        "%1$s gave me a job: %2$s. I hope there are breaks.\n%2$s, says %1$s. I'll start slowly.", name, job),
                Tr.s("screen.dynamicvillages.diary.w.player.hired.chatty",
                        "%1$s gave me a job! %2$s! I have to tell everybody!\nGuess what I am now: %2$s! Thank you, %1$s!", name, job),
                Tr.s("screen.dynamicvillages.diary.w.player.hired.quiet",
                        "%1$s gave me a job: %2$s. I hope nobody watches while I learn.\n%2$s. I can do that. I think. Thank you, %1$s.", name, job),
                Tr.s("screen.dynamicvillages.diary.w.player.hired.quick",
                        "%1$s gave me a job: %2$s. When do I start? Now?\nNo time to lose: my job is %2$s, says %1$s.", name, job),
                Tr.s("screen.dynamicvillages.diary.w.player.hired.steady",
                        "%1$s gave me a job: %2$s. One step at a time.\n%2$s. That takes patience, and I have some. Thank you, %1$s.", name, job),
                null);
    }

    /** The player renamed it. */
    static DiaryWords.W named(String name, String now, String before) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.player.named",
                        "%1$s gave me a new name: %2$s.\nFrom now on I'm %2$s. %1$s picked the name.\n"
                                + "I'm not %3$s any more. %1$s calls me %2$s now.\nGoodbye, %3$s. Hello, %2$s! That was %1$s's idea.\n"
                                + "%1$s named me %2$s. It'll take some getting used to.\n%2$s. It suits me, I think. %1$s chose it.\n"
                                + "Now I have to look up when somebody calls %2$s. Thank you, %1$s.", name, now, before),
                Tr.s("screen.dynamicvillages.diary.w.player.named.hard",
                        "%1$s named me %2$s. The work stays the same.\n%2$s now, not %3$s. Back to it.", name, now, before),
                Tr.s("screen.dynamicvillages.diary.w.player.named.easy",
                        "%2$s, says %1$s. Fine by me.\nI'm %2$s now. %1$s did the thinking. That suits me.", name, now, before),
                Tr.s("screen.dynamicvillages.diary.w.player.named.chatty",
                        "I'm %2$s now! %1$s named me! I have to tell everybody!\nEverybody, it's %2$s now, not %3$s!", name, now, before),
                Tr.s("screen.dynamicvillages.diary.w.player.named.quiet",
                        "%1$s named me %2$s. I like it more than I'd say.\n%2$s. I whispered it a few times. It fits.", name, now, before),
                Tr.s("screen.dynamicvillages.diary.w.player.named.quick",
                        "%1$s named me %2$s, just like that.\n%2$s now. That was quick, %1$s.", name, now, before),
                Tr.s("screen.dynamicvillages.diary.w.player.named.steady",
                        "%1$s named me %2$s. I'll grow into it.\n%3$s was a good name. %2$s is one, too.", name, now, before),
                Tr.s("screen.dynamicvillages.diary.w.player.named.child",
                        "I'm %2$s now! %1$s gave me that name!\nMy name is %2$s. %2$s! %2$s!\n%1$s named me! I'm %2$s!", name, now, before));
    }

    /** It took a tool or a piece of armour from storage that the player had put there. */
    static DiaryWords.W gear(String name, String thing) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.player.gear",
                        "%1$s put %2$s in storage. Mine now.\nThere was something from %1$s in storage: %2$s. Mine now.\n"
                                + "From %1$s, by way of storage: %2$s.\nA gift from %1$s: %2$s. I'll take good care of it.\n"
                                + "Look what %1$s put in storage: %2$s! I couldn't say no.\nI've got something from %1$s now: %2$s.\n"
                                + "%1$s put %2$s in storage, and I was the lucky one.", name, thing),
                Tr.s("screen.dynamicvillages.diary.w.player.gear.hard",
                        "%1$s put %2$s in storage. Nothing good goes to waste with me.\nI've got %2$s, thanks to %1$s. No excuses now.", name, thing),
                Tr.s("screen.dynamicvillages.diary.w.player.gear.easy",
                        "%1$s put %2$s in storage. That saves me some trouble.\nI've got %2$s from %1$s. Half the work, I hope.", name, thing),
                Tr.s("screen.dynamicvillages.diary.w.player.gear.chatty",
                        "%1$s put %2$s in storage, and guess who got lucky!\nI've got %2$s from %1$s! Everybody has to see!", name, thing),
                Tr.s("screen.dynamicvillages.diary.w.player.gear.quiet",
                        "%1$s put %2$s in storage. I said nothing, but I was glad.\nI got %2$s, from %1$s. That was kind.", name, thing),
                Tr.s("screen.dynamicvillages.diary.w.player.gear.quick",
                        "Found in storage: %2$s, from %1$s. Grabbed and gone.\n%1$s put %2$s in storage. In, out, mine.", name, thing),
                Tr.s("screen.dynamicvillages.diary.w.player.gear.steady",
                        "%1$s put %2$s in storage. A little care goes a long way.\nI got %2$s from %1$s. Good things should be looked after.", name, thing),
                null);
    }

    /** ... and this page says already that it had none and asked for one. */
    static DiaryWords.W gearNeeded(String name, String thing) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.player.gear_needed",
                        "%1$s put %2$s in storage. Just what I was missing!\nAnd there I found %2$s in storage. Thank you, %1$s!\n"
                                + "%1$s saved my day: %2$s, right there in storage.\nI'd asked for help on this page. %1$s brought %2$s.\n"
                                + "No more waiting: %1$s put %2$s in storage.\nSomebody does read these pages. %1$s brought %2$s.", name, thing),
                Tr.s("screen.dynamicvillages.diary.w.player.gear_needed.hard",
                        "%1$s put %2$s in storage. Now, to work!\nI got %2$s from %1$s! I was getting restless.", name, thing),
                Tr.s("screen.dynamicvillages.diary.w.player.gear_needed.easy",
                        "%1$s put %2$s in storage. There goes my excuse.\nI got %2$s, from %1$s. I'd almost got used to waiting.", name, thing),
                Tr.s("screen.dynamicvillages.diary.w.player.gear_needed.chatty",
                        "%1$s put %2$s in storage! I could hug somebody!\nI've got %2$s! From %1$s! I'm so happy!", name, thing),
                Tr.s("screen.dynamicvillages.diary.w.player.gear_needed.quiet",
                        "%1$s put %2$s in storage. I hardly dared to ask.\nI got %2$s, from %1$s. I'm more grateful than I look.", name, thing),
                Tr.s("screen.dynamicvillages.diary.w.player.gear_needed.quick",
                        "%1$s put %2$s in storage. Finally! Let's go.\nI've got %2$s from %1$s! Enough standing around.", name, thing),
                Tr.s("screen.dynamicvillages.diary.w.player.gear_needed.steady",
                        "%1$s put %2$s in storage. Good things come to those who wait.\nI waited, and %1$s brought %2$s.", name, thing),
                null);
    }

    /** It took food from storage that the player had put there; it may not have eaten yet. */
    static DiaryWords.W food(String name, String food) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.player.food",
                        "%1$s put %2$s in storage. I took some.\nI helped myself in storage: %2$s, from %1$s.\n"
                                + "%1$s shares with us: %2$s, in storage.\nI took some of %1$s's %2$s from storage.\n"
                                + "In my pack from storage: %2$s. Thank you, %1$s.\n%1$s thinks of our stomachs. I took %2$s from storage.", name, food),
                Tr.s("screen.dynamicvillages.diary.w.player.food.hard",
                        "I took some of %1$s's %2$s. Good fuel for work.", name, food),
                Tr.s("screen.dynamicvillages.diary.w.player.food.easy",
                        "%1$s put %2$s in storage. Food I didn't have to lift a finger for. The best kind.", name, food),
                Tr.s("screen.dynamicvillages.diary.w.player.food.chatty",
                        "%1$s put %2$s in storage! I have to say thank you!", name, food),
                Tr.s("screen.dynamicvillages.diary.w.player.food.quiet",
                        "%1$s put %2$s in storage. A quiet kindness.", name, food),
                Tr.s("screen.dynamicvillages.diary.w.player.food.quick",
                        "From %1$s: %2$s. Into the pack and off.", name, food),
                Tr.s("screen.dynamicvillages.diary.w.player.food.steady",
                        "%1$s put %2$s in storage. I'll save some for later.", name, food),
                Tr.s("screen.dynamicvillages.diary.w.player.food.child",
                        "%1$s put %2$s in storage! I took some!\nI got %2$s! From %1$s!", name, food));
    }

    /** ... and this page says already that there was nothing to eat. */
    static DiaryWords.W foodNeeded(String name, String food) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.player.food_needed",
                        "%1$s put %2$s in storage. I was so hungry!\nMy stomach says thank you, %1$s, for %2$s.\n"
                                + "I'd asked for food on this page. %1$s brought %2$s.\nFood at last: %2$s, from %1$s.\n"
                                + "There's food in storage, and it came from %1$s: %2$s.", name, food),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.player.food_needed.chatty",
                        "%1$s put %2$s in storage! Saved! I could've eaten the table!", name, food),
                Tr.s("screen.dynamicvillages.diary.w.player.food_needed.quiet",
                        "%1$s put %2$s in storage. My stomach had been louder than I ever am.", name, food),
                null, null,
                Tr.s("screen.dynamicvillages.diary.w.player.food_needed.child",
                        "I was so hungry, and %1$s brought %2$s!\nFood! From %1$s! My tummy says thank you!", name, food));
    }

    /** It lies in the bed the player gave it, and had none before. By day too: who keeps watch sleeps then. */
    static DiaryWords.W bed(String name) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.player.bed",
                        "I'm in the bed %1$s gave me. A bed of my own!\n%1$s gave me a bed. I could get used to this.\n"
                                + "A pillow, a blanket, and %1$s to thank for them.\nThank you for the bed, %1$s. I'll stop writing now and enjoy it.\n"
                                + "%1$s gave me a bed. The hard ground can do without me.\nMy own bed, thanks to %1$s. I keep patting the pillow.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.bed.hard",
                        "A bed, thanks to %1$s. Whoever sleeps well works well.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.bed.easy",
                        "%1$s gave me a bed! I may never get up.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.bed.chatty",
                        "%1$s gave me a bed! I'll tell everybody how soft it is!", name),
                Tr.s("screen.dynamicvillages.diary.w.player.bed.quiet",
                        "%1$s gave me a bed. My own corner of the world.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.bed.quick",
                        "A bed from %1$s. Shoes off, eyes shut.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.bed.steady",
                        "%1$s gave me a bed. It's good to know where I belong.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.bed.child",
                        "%1$s gave me a bed! It's mine!\nI have my own bed! %1$s gave it to me!", name));
    }

    /** ... and had another one before. */
    static DiaryWords.W otherBed(String name) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.player.other_bed",
                        "%1$s picked this bed for me.\nI have another bed now. That was %1$s's idea.\n"
                                + "Another bed, thanks to %1$s. Let's see what I dream in it.\n%1$s moved me to another bed. I'll give it a fair try.", name),
                null,
                Tr.s("screen.dynamicvillages.diary.w.player.other_bed.easy",
                        "%1$s gave me another bed. As long as it's soft.", name),
                null, null, null,
                Tr.s("screen.dynamicvillages.diary.w.player.other_bed.steady",
                        "Another bed, says %1$s. It takes me a while to get used to a ceiling.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.other_bed.child",
                        "I've got another bed! %1$s picked it!", name));
    }

    /** They met, and the last time the player was near was {@code days} days ago (three or more). Not "back": they may never have left the village. */
    static DiaryWords.W back(String name, String days) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.player.back",
                        "%1$s came by! The last time was %2$s days ago.\nI met %1$s, after %2$s days.\n"
                                + "%2$s days without %1$s. I'm glad that's over.\nLook who came by: %1$s! It's been %2$s days.\n"
                                + "I'd begun to wonder about %1$s. %2$s days is a long time.\nThere was %1$s. %2$s days, I counted them.", name, days),
                Tr.s("screen.dynamicvillages.diary.w.player.back.hard",
                        "%1$s came by after %2$s days. I hope the village looks well kept.", name, days),
                Tr.s("screen.dynamicvillages.diary.w.player.back.easy",
                        "%1$s came by after %2$s days. Some things are worth looking up for.", name, days),
                Tr.s("screen.dynamicvillages.diary.w.player.back.chatty",
                        "%1$s came by! %2$s days! I have so much to tell!", name, days),
                Tr.s("screen.dynamicvillages.diary.w.player.back.quiet",
                        "%1$s came by. I'd noticed every one of the %2$s days.", name, days),
                Tr.s("screen.dynamicvillages.diary.w.player.back.quick",
                        "%1$s came by! %2$s days felt like a whole season.", name, days),
                Tr.s("screen.dynamicvillages.diary.w.player.back.steady",
                        "%1$s came by after %2$s days. Everything in its own time.", name, days),
                Tr.s("screen.dynamicvillages.diary.w.player.back.child",
                        "%1$s came! I waited %2$s whole days!\n%1$s came by! It was %2$s days!", name, days));
    }

    /** The player put blocks for an order in the Builder's hands. */
    static DiaryWords.W blocks(String name, String blocks) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.player.blocks",
                        "%1$s brought me %2$s for an order.\nStraight from %1$s's hands into mine: %2$s. That helps.\n"
                                + "%1$s gave me %2$s for the building work.\nI've got %2$s from %1$s. One worry less.\n"
                                + "With %2$s from %1$s, an order gets closer to done.", name, blocks),
                Tr.s("screen.dynamicvillages.diary.w.player.blocks.hard",
                        "%1$s brought me %2$s. Good. There's building to do.", name, blocks),
                Tr.s("screen.dynamicvillages.diary.w.player.blocks.easy",
                        "%1$s brought me %2$s. Less to carry for me!", name, blocks),
                Tr.s("screen.dynamicvillages.diary.w.player.blocks.chatty",
                        "%1$s brought me %2$s! We make a good team!", name, blocks),
                null,
                null,
                Tr.s("screen.dynamicvillages.diary.w.player.blocks.steady",
                        "%1$s brought me %2$s. Block by block we'll get there.", name, blocks),
                null);
    }

    /** The player emptied a water bucket over it while it was dirty. */
    static DiaryWords.W rinsed(String name) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.player.rinsed",
                        "%1$s poured a bucket of water over me. I'm clean, and I'm wet.\nSplash! That was %1$s, with a bucket.\n"
                                + "%1$s washed the dirt off me with one bucket.\nI needed a wash. Not that suddenly, %1$s.\n"
                                + "Thank you for the wash, %1$s. Next time, warm water.\nThe dirt's gone. So is my dignity. Thank you, %1$s.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.rinsed.hard",
                        "%1$s emptied a bucket over me. Honest dirt, gone in one splash.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.rinsed.easy",
                        "%1$s gave me a wash, and I didn't lift a finger. Perfect.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.rinsed.chatty",
                        "%1$s emptied a whole bucket over me! What a story!", name),
                Tr.s("screen.dynamicvillages.diary.w.player.rinsed.quiet",
                        "%1$s poured water over me. I could've washed by myself.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.rinsed.quick",
                        "Clean in one splash. Thank you, %1$s.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.rinsed.steady",
                        "A bucket of water, from %1$s. I'll dry in good time.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.rinsed.child",
                        "%1$s splashed me! With a whole bucket!\nI got all wet! %1$s did it!", name));
    }

    /** It has had the player around on seven days: only what it feels, never since when. */
    static DiaryWords.W known(String name) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.player.known",
                        "I've got used to having %1$s around.\n%1$s feels like an old friend by now.\n%1$s is no stranger to me.\n"
                                + "It's good to have %1$s about.\nI can't picture this place without %1$s.\nI like seeing %1$s around here.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.known.hard",
                        "I respect %1$s. I don't say that lightly.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.known.easy",
                        "%1$s is good company. No effort at all.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.known.chatty",
                        "I could talk about %1$s for hours!", name),
                Tr.s("screen.dynamicvillages.diary.w.player.known.quiet",
                        "I'm at ease around %1$s. I can't say that of many.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.known.quick",
                        "Where does the time go? %1$s feels like an old friend.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.known.steady",
                        "Trust takes time. %1$s has mine.", name),
                Tr.s("screen.dynamicvillages.diary.w.player.known.child",
                        "%1$s is my friend!\nI like %1$s!", name));
    }
}
