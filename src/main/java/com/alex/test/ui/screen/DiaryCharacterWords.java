package com.alex.test.ui.screen;

import com.alex.test.Tr;

/**
 * The eight characters' own words (diary characters rounds 4 and 8, docs/features/village-life/2026-12-21-diary-characters.plan.md).
 * A remark must fit every line of its kind and may hold an opinion, a joke or a worry, never something that happened.
 */
final class DiaryCharacterWords {

    private DiaryCharacterWords() {}

    /** Lines a character may write in full instead of the usual ones. */
    enum Own { WAKE, WORK, FREE, SLEEP, THOUGHT }

    /** What a line is about, for a remark after it. */
    enum Say { WORK, REST, FOOD, PEOPLE, DONE, WEATHER, MERCHANT, BUILDING, NEWCOMER, HOME }

    /** A whole line in its character. */
    static String own(DiaryCharacter who, Own kind) {
        return switch (who) {
            case FOODIE -> switch (kind) {
                case WAKE -> Tr.s("screen.dynamicvillages.diary.w.c.foodie.own_wake",
                        "Woke up thinking about breakfast.\nUp. Something smelled good, or I dreamed it.\n"
                                + "My stomach woke me before the sun did.\nWoke up hungry, as always.\nGood morning. What's to eat?\n"
                                + "Up, and straight to the important question: breakfast.");
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.c.foodie.own_work",
                        "Back to work. The next meal won't earn itself.\nBack to it. I work best between two meals.\n"
                                + "Work again. I hummed a song about pie.\nBack to work, with my mind on supper.\n"
                                + "Back at it. Every job is easier with a snack in the pocket.\n"
                                + "Back to work. I counted the hours to the next meal.");
                case FREE -> Tr.s("screen.dynamicvillages.diary.w.c.foodie.own_free",
                        "Went for a stroll past the kitchens. Just to smell.\nFree time. I planned my next three meals.\n"
                                + "A walk, to make some room.\nSome time off. I thought about soup.\nWandered about, nose first.\n"
                                + "Free for a while. I talked myself out of a snack. Nearly.");
                case SLEEP -> Tr.s("screen.dynamicvillages.diary.w.c.foodie.own_sleep",
                        "Off to sleep. Breakfast comes sooner that way.\nGoodnight. May I dream of pie.\n"
                                + "Time to sleep. The kitchen is closed anyway.\nSleep now. It's the only time I'm not eating.\n"
                                + "Goodnight, stomach. Behave.\nOff to sleep, still tasting supper in my mind.");
                case THOUGHT -> Tr.s("screen.dynamicvillages.diary.w.c.foodie.own_thought",
                        "I wonder what tomorrow tastes like.\nIs there anything better than fresh bread? I don't think so.\n"
                                + "If I ever get rich, I'll buy a bigger spoon.\nTomorrow I want something with gravy.\n"
                                + "A village is as good as its kitchen. Ours will do.\nI've been thinking about pie again.");
            };
            case WORRIER -> switch (kind) {
                case WAKE -> Tr.s("screen.dynamicvillages.diary.w.c.worrier.own_wake",
                        "Woke up and checked that everything was still there.\nUp. I lay awake a while, listening.\n"
                                + "Woke up. Was the door open all night? No. Good.\nAwake. Now what did I forget?\n"
                                + "Up already. I had a feeling I was late.\nWoke with a start. It was only morning.");
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.c.worrier.own_work",
                        "Back to work. I keep thinking I left something undone.\nBack to it. Carefully.\n"
                                + "Work again. One eye on the job, one on the road.\nBack to work. I hope I'm doing it right.\n"
                                + "Back at it. I checked everything twice.\nBack to work, before somebody asks where I am.");
                case FREE -> Tr.s("screen.dynamicvillages.diary.w.c.worrier.own_free",
                        "Had some time off. I spent it wondering what I'd forgotten.\nA stroll, not too far from the houses.\n"
                                + "Free time. I looked over my shoulder a few times.\nTook a walk. I know where every door is, just in case.\n"
                                + "A quiet while. Too quiet?\nSome time to myself. I used it to worry in peace.");
                case SLEEP -> Tr.s("screen.dynamicvillages.diary.w.c.worrier.own_sleep",
                        "Off to sleep, once I'd checked the door. Twice.\nSleep now. I counted the windows. All shut.\n"
                                + "Goodnight. I hope it stays quiet.\nTime to sleep. I'll listen for a bit first.\n"
                                + "Went to sleep with one ear open.\nOff to sleep. Everything's locked. I think.");
                case THOUGHT -> Tr.s("screen.dynamicvillages.diary.w.c.worrier.own_thought",
                        "Did I shut the gate? I'm sure I did. Nearly sure.\nI'm ready for anything. I hope nothing comes.\n"
                                + "I worry so that nobody else has to.\nI hope everyone got home all right.\nTomorrow I'll be braver. A bit.\n"
                                + "What if it's all fine? I hadn't thought of that.");
            };
            case GRUMBLER -> switch (kind) {
                case WAKE -> Tr.s("screen.dynamicvillages.diary.w.c.grumbler.own_wake",
                        "Morning. Again.\nUp. Who decided that mornings should be this early?\n"
                                + "Woke up. My back has opinions about it.\nGot up. Nobody asked me if I wanted to.\n"
                                + "Awake. The rooster and I need to have a talk.\nMorning already. I'd like a word with whoever makes them.");
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.c.grumbler.own_work",
                        "Back to work. Nobody else will do it.\nWork again. It's always me.\nBack to it, grumbling.\n"
                                + "Back to work. They'll thank me one day. They won't.\nBack at it. My knees had something to say about that.\n"
                                + "Work, work. And do you think anyone noticed?");
                case FREE -> Tr.s("screen.dynamicvillages.diary.w.c.grumbler.own_free",
                        "Some time off. About time.\nWent for a stroll. Everything's uphill these days.\n"
                                + "Free time. I spent it sitting and frowning.\nA walk. The path could do with some repairs.\n"
                                + "Time to myself. Nobody to complain to, sadly.\nSat down. The bench is too hard. It always was.");
                case SLEEP -> Tr.s("screen.dynamicvillages.diary.w.c.grumbler.own_sleep",
                        "Off to sleep. Don't wake me.\nGoodnight. If somebody sings, I'm coming out there.\n"
                                + "Sleep, at last. It took long enough.\nGoing to sleep. My pillow has gone flat again.\nThat's it. Goodnight.\n"
                                + "To sleep, before somebody wants something.");
                case THOUGHT -> Tr.s("screen.dynamicvillages.diary.w.c.grumbler.own_thought",
                        "It could have been worse. Don't tell anyone I said so.\n"
                                + "Things were better in the old days. I think. I forget.\nNobody's perfect. I keep a list.\n"
                                + "I'm not grumpy. I'm just always right.\nI suppose it was all right. I suppose.\n"
                                + "A day without a complaint is a day half lived.");
            };
            case DREAMER -> switch (kind) {
                case WAKE -> Tr.s("screen.dynamicvillages.diary.w.c.dreamer.own_wake",
                        "Woke up, still half in a dream.\nUp. The dream was better, but the morning's nice too.\n"
                                + "Woke slowly. I tried to go back for the ending.\nAwake. For a moment I didn't know which world this was.\n"
                                + "Woke up with a tune in my head from nowhere.\nUp. I left part of me on a cloud.");
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.c.dreamer.own_work",
                        "Back to work. My hands work, my head travels.\nBack to it, somewhere between here and the clouds.\n"
                                + "Work again. I made up a story while I did it.\nBack to work. I pretended I was on a ship.\n"
                                + "Back at it. Time goes softly when you daydream.\n"
                                + "Back to work. I forgot where I was for a moment. In a nice way.");
                case FREE -> Tr.s("screen.dynamicvillages.diary.w.c.dreamer.own_free",
                        "Sat down and watched the clouds go nowhere.\nWandered off, in my head mostly.\n"
                                + "Free time. I imagined the village seen from the moon.\nA stroll without a plan. Those are the best ones.\n"
                                + "Stood still for a while and thought of faraway places.\n"
                                + "Some time to myself. I wondered what's behind the hills.");
                case SLEEP -> Tr.s("screen.dynamicvillages.diary.w.c.dreamer.own_sleep",
                        "Off to sleep. Now the good part starts.\nGoodnight. I've got a dream to finish.\n"
                                + "Closed my eyes and off I sailed.\nTo sleep. I hope it's the flying one again.\n"
                                + "Goodnight, world. See you in a different one.\nOff to where the stars are. Goodnight.");
                case THOUGHT -> Tr.s("screen.dynamicvillages.diary.w.c.dreamer.own_thought",
                        "I wonder if the stars look back at us.\nOne day I'll see the sea. Or a bigger pond.\n"
                                + "What if we're all in somebody's story?\nI wonder where the wind goes when it's done here.\n"
                                + "Somewhere far away, somebody's writing a diary too.\nThe best things happen just before you fall asleep.");
            };
            case JOKER -> switch (kind) {
                case WAKE -> Tr.s("screen.dynamicvillages.diary.w.c.joker.own_wake",
                        "Woke up. Best thing I've done all day.\nGood morning! My pillow won, but I'm asking for a rematch.\n"
                                + "Up. My hair got up in all directions.\nWoke up. I'd like to thank my blanket for its support.\n"
                                + "Up already. My eyes will follow later.\nGot up on the right side. The left side is a wall.");
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.c.joker.own_work",
                        "Back to work. We were just getting to know each other.\nBack to it. Work and I are going steady.\n"
                                + "Back to work. I tried hiding, but it knew where I lived.\nWork again! It missed me, I could tell.\n"
                                + "Back at it. My tools were laughing. Or squeaking.\nBack to work. Somebody has to make this look easy.");
                case FREE -> Tr.s("screen.dynamicvillages.diary.w.c.joker.own_free",
                        "Free time. I practised looking busy.\nWent for a walk. The walk went well. I came along.\n"
                                + "Some time off. I did nothing, and did it very well.\n"
                                + "Strolled around. You can say anything to a sheep. It always gives the same answer.\n"
                                + "Took a break. Nothing broke.\nA little time off. I told myself a joke. I'd heard it before.");
                case SLEEP -> Tr.s("screen.dynamicvillages.diary.w.c.joker.own_sleep",
                        "Off to sleep. Wish me luck, I've never seen how it ends.\nGoodnight. If I snore, clap.\n"
                                + "Time to sleep. I do it with my eyes closed.\nSleep now. I'm very good at it. I could do it lying down.\n"
                                + "Goodnight, diary. Don't stay up reading yourself.\nOff to sleep. Tomorrow I'll do my best to wake up.");
                case THOUGHT -> Tr.s("screen.dynamicvillages.diary.w.c.joker.own_thought",
                        "I was going to write something clever here. Too late.\nIf laughing made you rich, I'd own the tavern.\n"
                                + "If nobody laughs at my jokes, the sheep will. They always do.\n"
                                + "Today I was the funniest person in my house. By one vote.\n"
                                + "I'd tell the one about the well, but it's too deep.\n"
                                + "I'm not lazy. I'm saving my best for a day with more people watching.");
            };
            case GOSSIP -> switch (kind) {
                case WAKE -> Tr.s("screen.dynamicvillages.diary.w.c.gossip.own_wake",
                        "Up and about. News doesn't wait.\nWoke up and listened. Who's up already?\n"
                                + "Good morning! I wonder what happened while I slept.\n"
                                + "Up. I looked out of the window first. You see a lot from my window.\nAwake, and curious.\n"
                                + "Woke up with a question for half the village.");
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.c.gossip.own_work",
                        "Back to work. You hear a lot if you stay quiet for a minute.\nBack to it, ears open.\n"
                                + "Back to work. I always know who's late. I'm not saying.\nWork again. I kept half an eye on the street.\n"
                                + "Back at it. I'll hear the rest of the story later.\nBack to work, with news I'm not supposed to have.");
                case FREE -> Tr.s("screen.dynamicvillages.diary.w.c.gossip.own_free",
                        "Took a stroll. You'd be amazed what people say near an open window.\n"
                                + "Free time. I went where the voices were.\nWandered about, just to see who's with whom.\n"
                                + "Some time off. Every story has another half, and I want it.\nA little walk past everyone's door. By chance.\n"
                                + "Time to myself. What a waste of good ears.");
                case SLEEP -> Tr.s("screen.dynamicvillages.diary.w.c.gossip.own_sleep",
                        "Off to sleep. Nothing more to hear tonight.\nGoodnight. Tell me everything tomorrow.\n"
                                + "Sleep now. I wonder whose light is still on.\nTime to sleep. My ears are tired.\n"
                                + "Goodnight. I'll dream up the parts I don't know yet.\nTo sleep, with three secrets and nobody to tell.");
                case THOUGHT -> Tr.s("screen.dynamicvillages.diary.w.c.gossip.own_thought",
                        "I can keep a secret. My lips are sealed. Mostly.\nPeople tell me things. I've got that sort of face.\n"
                                + "I'd never spread a rumour. I just pass it along once.\n"
                                + "Everyone in this village has a secret. I know most of them.\nSomething's going on. I can feel it.\n"
                                + "If walls could talk, I'd never leave the house.");
            };
            case NATURE -> switch (kind) {
                case WAKE -> Tr.s("screen.dynamicvillages.diary.w.c.nature.own_wake",
                        "Woke up and listened for the birds.\nUp. The grass was up before me.\nGood morning, trees. Good morning, me.\n"
                                + "Woke up. The air smelled green.\nAwake. I opened the window before I opened both eyes.\n"
                                + "Up with the light, like the flowers.");
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.c.nature.own_work",
                        "Back to work. I'd rather be under a tree, but still.\nBack to it. The beetles are busy too, I'm sure.\n"
                                + "Back to work, with some fresh air in my lungs.\nWork again. I said hello to the grass on the way.\n"
                                + "Back at it. The clouds were better company than most.\n"
                                + "Back to work. If there's a leaf in my hair, I'm leaving it there.");
                case FREE -> Tr.s("screen.dynamicvillages.diary.w.c.nature.own_free",
                        "Took a walk to see what's growing.\nSat under a tree and did what the tree did: nothing.\n"
                                + "Free time. I went to look at the grass. It's doing well.\nA stroll, looking at small things. Moss, mostly.\n"
                                + "Some time outside. That's where I'm happiest.\nWandered off to where the houses stop.");
                case SLEEP -> Tr.s("screen.dynamicvillages.diary.w.c.nature.own_sleep",
                        "Off to sleep, like the flowers. Petals shut.\nGoodnight, trees. Goodnight, moss.\n"
                                + "Sleep now. The owls can take over.\nTime to sleep. I listened to the wind first.\n"
                                + "Goodnight. The night animals have the village now.\nOff to sleep. I can hear the leaves from here.");
                case THOUGHT -> Tr.s("screen.dynamicvillages.diary.w.c.nature.own_thought",
                        "Trees never hurry, and look how tall they get.\nI like that the moon visits.\n"
                                + "There's always something growing somewhere. That helps.\n"
                                + "If you sit still long enough, the whole world comes by.\n"
                                + "I should plant something. One can always plant something.\nEvery seed is a small promise.");
            };
            case PROUD -> switch (kind) {
                case WAKE -> Tr.s("screen.dynamicvillages.diary.w.c.proud.own_wake",
                        "Up, and looking good, if I may say so.\nWoke up ready. I usually am.\nGood morning, village. I'm here now.\n"
                                + "Up at once. Somebody has to set an example.\nGot up. The day may begin.\n"
                                + "Woke up as fresh as ever. It's a gift.");
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.c.proud.own_work",
                        "Back to work. They'd be lost without me.\nBack to it, and done properly, the way I do it.\n"
                                + "Back to work. Watch and learn, everyone.\nWork again. Nobody does it quite like me.\n"
                                + "Back at it. I've got standards.\nBack to work. If you want it done well, ask me.");
                case FREE -> Tr.s("screen.dynamicvillages.diary.w.c.proud.own_free",
                        "Took a stroll, chin up. People noticed. I think.\nFree time. I've earned every minute.\n"
                                + "Walked through the village like I built it.\nSome time off. Even the best need a rest.\n"
                                + "A little walk, so that everyone could say hello to me.\nTime to myself. Good company, as always.");
                case SLEEP -> Tr.s("screen.dynamicvillages.diary.w.c.proud.own_sleep",
                        "Off to sleep. Being this good is tiring.\nGoodnight. Tomorrow I'll be even better.\n"
                                + "Sleep now. The village can manage without me till morning.\nTime to sleep. I do that well, too.\n"
                                + "Goodnight. Same time tomorrow, same high standard.\nOff to sleep, very pleased with myself.");
                case THOUGHT -> Tr.s("screen.dynamicvillages.diary.w.c.proud.own_thought",
                        "I did well today. I'd say so even if I wasn't me.\nSomebody should put up a statue. A small one's fine.\n"
                                + "I don't like to boast. But if I did, today would be a good day for it.\n"
                                + "Not everyone can be me. That's all right.\nI've looked back at the day and found very little to improve.\n"
                                + "One day they'll name a street after me. Or a goat.");
            };
        };
    }

    /** A remark after a line about {@code kind}: it fits any line of that kind and claims no event. */
    static String say(DiaryCharacter who, Say kind) {
        return switch (who) {
            case FOODIE -> switch (kind) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.c.foodie.say_work",
                        "It's hungry work.\nI'd do it faster for a pie.\nThere had better be something good for supper.\n"
                                + "My stomach keeps better time than any clock.\nI thought about lunch the whole time.");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.c.foodie.say_rest",
                        "Lovely, but a snack would make it better.\nNow if somebody brought biscuits...\nI could almost smell baking.\n"
                                + "The only thing missing was cake.\nA good time to think about supper.");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.c.foodie.say_food",
                        "I'd have had more if there was more.\nIt could do with a pinch of something. But still.\n"
                                + "I ate with my eyes closed. You taste more that way.\nChew slowly, that's my advice.\n"
                                + "I may have licked the spoon.\nFood is the best part of any day.");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.c.foodie.say_people",
                        "I'd rather have talked about food.\nNext time I'll ask what's for supper over there.\n"
                                + "Talk is nice. Talk with biscuits is nicer.\nAny talk goes better over bread.\nTalking makes me hungry.");
                case DONE -> Tr.s("screen.dynamicvillages.diary.w.c.foodie.say_done",
                        "Now, supper.\nI've earned a big plate.\nThat deserves a second helping of something.\n"
                                + "Time to find the kitchen.");
                case WEATHER -> Tr.s("screen.dynamicvillages.diary.w.c.foodie.say_weather",
                        "Soup weather.\nA good day to stay close to the oven.\nWeather like this calls for something hot in a bowl.\n"
                                + "I'd like a stew with this.");
                case MERCHANT -> Tr.s("screen.dynamicvillages.diary.w.c.foodie.say_merchant",
                        "I hope there's cake.\nI hope they brought spices.\nI could smell those bags from here.\n"
                                + "I'll trade anything for a good cheese.");
                case BUILDING -> Tr.s("screen.dynamicvillages.diary.w.c.foodie.say_building",
                        "I hope somebody thinks of snacks there.\nSomebody should cook a meal to celebrate.\n"
                                + "Anything new deserves a feast.\nIt would be even better with a pie in it.");
                case NEWCOMER -> Tr.s("screen.dynamicvillages.diary.w.c.foodie.say_newcomer",
                        "I wonder what they like to eat.\nI hope they can cook.\nSomebody should bring them some bread.\n"
                                + "New people, new recipes.");
                case HOME -> Tr.s("screen.dynamicvillages.diary.w.c.foodie.say_home",
                        "Straight past the kitchen. Well, nearly straight.\nMy feet took the way past the pantry.\n"
                                + "Home smells like supper, even when there isn't any.\nFirst thing I looked at was the cupboard.");
            };
            case WORRIER -> switch (kind) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.c.worrier.say_work",
                        "I hope I didn't miss anything.\nI checked it again, to be sure.\nWhat if it's not good enough?\n"
                                + "I kept looking over my shoulder.\nBetter careful than sorry.");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.c.worrier.say_rest",
                        "I kept near the houses, though.\nI couldn't quite sit still.\nI should be doing something. Shouldn't I?\n"
                                + "It was nice. That worries me.\nI kept an eye on the sun.");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.c.worrier.say_food",
                        "I hope there's enough for everyone.\nI sniffed it first. You never know.\nI checked it for bones.\n"
                                + "What if there's less tomorrow?\nI saved a crumb for later, just in case.");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.c.worrier.say_people",
                        "I hope I didn't say anything silly.\nI hope they're eating enough.\nI should have told them to be careful.\n"
                                + "I've been going over every word since.\nI hope they get home safe.");
                case DONE -> Tr.s("screen.dynamicvillages.diary.w.c.worrier.say_done",
                        "I think I did it all. I'd better count again.\nDone, unless I forgot something.\n"
                                + "I looked back three times to be sure.\nThat's one thing less to worry about.");
                case WEATHER -> Tr.s("screen.dynamicvillages.diary.w.c.worrier.say_weather",
                        "I hope the roof holds.\nWhat if it never stops?\nI should put a bucket out, just in case.\n"
                                + "I don't like that sky.");
                case MERCHANT -> Tr.s("screen.dynamicvillages.diary.w.c.worrier.say_merchant",
                        "Did anyone check who that is?\nI counted my emeralds, just in case.\n"
                                + "I hope that cart isn't blocking the way out.\nYou never know with strangers.");
                case BUILDING -> Tr.s("screen.dynamicvillages.diary.w.c.worrier.say_building",
                        "I hope it's safe.\nI'd look at it from a distance first, to be sure.\n"
                                + "Is there a second way out? There should be a second way out.\nI'll go in when somebody else has gone first.");
                case NEWCOMER -> Tr.s("screen.dynamicvillages.diary.w.c.worrier.say_newcomer",
                        "I hope they'll be safe here.\nI hope they like us.\nSomebody should show them where to hide.\n"
                                + "Did anyone tell them about the monsters?");
                case HOME -> Tr.s("screen.dynamicvillages.diary.w.c.worrier.say_home",
                        "I shut the door and tried it. Shut.\nHome before dark is best.\nI looked under the bed. Nothing.\n"
                                + "I counted everyone's lights on the way.");
            };
            case GRUMBLER -> switch (kind) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.c.grumbler.say_work",
                        "Nobody said thank you, of course.\nMy back will complain about it tomorrow.\nIn my day we did twice as much.\n"
                                + "I'd like to see somebody else do it.\nAnd who has to do it? Me.");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.c.grumbler.say_rest",
                        "My feet still hurt.\nIt won't last. It never does.\nIf anybody starts humming, I'm leaving.\n"
                                + "Over too soon, of course.\nNot bad. I've had better.");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.c.grumbler.say_food",
                        "The portion was small.\nI've had better. I've had worse, too.\n"
                                + "First too hot, then too cold. Always the same.\nI finished my plate. That's as nice as I'll put it.\n"
                                + "Nobody asked how I like it.");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.c.grumbler.say_people",
                        "They do go on.\nI had things to do, too.\nMy ears need a rest now.\nI nodded a lot. It's quicker.\n"
                                + "People. There's always more of them.");
                case DONE -> Tr.s("screen.dynamicvillages.diary.w.c.grumbler.say_done",
                        "Not that anyone will notice.\nAnd tomorrow it starts all over again.\nAbout time, too.\n"
                                + "You're welcome, everybody.");
                case WEATHER -> Tr.s("screen.dynamicvillages.diary.w.c.grumbler.say_weather",
                        "Typical.\nJust when my boots were dry.\nMy knees said so this morning.\n"
                                + "It's always me who gets wet.");
                case MERCHANT -> Tr.s("screen.dynamicvillages.diary.w.c.grumbler.say_merchant",
                        "There goes the quiet.\nI bet it's twice the price it was last time.\nButtons and nonsense, most of it.\n"
                                + "Now there'll be a queue.");
                case BUILDING -> Tr.s("screen.dynamicvillages.diary.w.c.grumbler.say_building",
                        "The hammering went on for ever.\nI liked the view before.\nIt's a bit big, isn't it?\n"
                                + "I give it one winter.");
                case NEWCOMER -> Tr.s("screen.dynamicvillages.diary.w.c.grumbler.say_newcomer",
                        "I hope they're not a singer.\nOne more in front of me at the well.\nThey'd better not take my bench.\n"
                                + "Somebody else to say good morning to. Every morning.");
                case HOME -> Tr.s("screen.dynamicvillages.diary.w.c.grumbler.say_home",
                        "Finally some peace.\nMy chair was cold.\nThe door squeaks. It's squeaked for years.\n"
                                + "Nobody had tidied up. Again.");
            };
            case DREAMER -> switch (kind) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.c.dreamer.say_work",
                        "My thoughts were miles away.\nI made up a song and lost it again.\nIn my head I was a captain of a ship.\n"
                                + "I forgot the time completely.\nIt looked almost like a painting.");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.c.dreamer.say_rest",
                        "I could have stayed there for ever.\nI thought about nothing, beautifully.\n"
                                + "For a moment I was somewhere else.\nI imagined it was summer, long ago.\nEverything felt slow and golden.");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.c.dreamer.say_food",
                        "I pretended it was a feast in a castle.\nI chewed and thought of faraway kitchens.\n"
                                + "Kings eat like this. I imagine.\nI was lost in thought and then my plate was empty.");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.c.dreamer.say_people",
                        "I wonder what they dream about.\nI drifted off a little in the middle. They didn't notice.\n"
                                + "Every person is a whole story.\nWe talked, and I imagined us as old friends in a book.\n"
                                + "I like how a voice stays with you afterwards.");
                case DONE -> Tr.s("screen.dynamicvillages.diary.w.c.dreamer.say_done",
                        "Now my head can go where it likes.\nI hardly noticed the hours.\nI was somewhere else for most of it.\n"
                                + "The rest of the day is for daydreams.");
                case WEATHER -> Tr.s("screen.dynamicvillages.diary.w.c.dreamer.say_weather",
                        "It sounded like somebody telling a story.\nI made up a tale for every drop.\n"
                                + "The world looked like a watercolour.\nI wonder what the clouds are trying to say.");
                case MERCHANT -> Tr.s("screen.dynamicvillages.diary.w.c.dreamer.say_merchant",
                        "I wonder what the sea smells like where they've been.\nI'd like to go along, one day. Maybe.\n"
                                + "I bet those bags hold a map of somewhere.\nHow many roads must that be?");
                case BUILDING -> Tr.s("screen.dynamicvillages.diary.w.c.dreamer.say_building",
                        "One day somebody will tell stories about it.\nI imagined a tower on top. With a flag.\n"
                                + "I wonder who'll be happiest there.\nIt looked like a castle, if you closed one eye.");
                case NEWCOMER -> Tr.s("screen.dynamicvillages.diary.w.c.dreamer.say_newcomer",
                        "I wonder which roads brought them here.\nEvery newcomer is the first page of a story.\n"
                                + "I wonder what they left behind.\nMaybe they've seen the sea.");
                case HOME -> Tr.s("screen.dynamicvillages.diary.w.c.dreamer.say_home",
                        "My thoughts were home long before me.\nI nearly walked past my own door.\n"
                                + "I looked up at the sky all the way. I found the door by luck.\n"
                                + "Home always looks smaller than in my head, and warmer.");
            };
            case JOKER -> switch (kind) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.c.joker.say_work",
                        "The job didn't laugh at my jokes. Not once.\nI'm told I'm paid by the smile. I'd like that in writing.\n"
                                + "I whistled. The work didn't whistle back.\nMy arms want a word with my mouth. It said yes to this.\n"
                                + "If anyone asks, it was much harder than it looked.");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.c.joker.say_rest",
                        "I'm a natural.\nI should give lessons.\nSomebody has to do nothing. I volunteer.\nI did nothing twice, to be sure.\n"
                                + "I'd do it again, if I weren't so busy resting.");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.c.joker.say_food",
                        "My plate was half full. Then I was.\nAn empty plate. Magic.\n"
                                + "I'm on a strict diet: whatever's in front of me.\nMy plate never stood a chance.\n"
                                + "I'd say more, but my mouth was full.");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.c.joker.say_people",
                        "I've got a joke ready for next time.\nI think I'm funny. That makes one of us.\n"
                                + "My jokes need a bigger crowd.\nIf they ever laugh, I'll write it down here.\n"
                                + "Next time I'll tell the one about the well.");
                case DONE -> Tr.s("screen.dynamicvillages.diary.w.c.joker.say_done",
                        "I'd take a bow, but my back says no.\nHold your applause. No, really, go ahead.\n"
                                + "I did it with one hand. The other one was helping.\nThe work asked me not to go. It was very sweet.");
                case WEATHER -> Tr.s("screen.dynamicvillages.diary.w.c.joker.say_weather",
                        "The sky sprang a leak.\nFree bath for everybody.\nThe ducks sent a thank you note.\nI'm not wet. I'm shiny.");
                case MERCHANT -> Tr.s("screen.dynamicvillages.diary.w.c.joker.say_merchant",
                        "My emeralds are hiding.\nI wonder if they take jokes as payment.\nMy purse is pretending to be asleep.\n"
                                + "I'm only looking. That's what I always say.");
                case BUILDING -> Tr.s("screen.dynamicvillages.diary.w.c.joker.say_building",
                        "If somebody has to keep it clean, I'm busy that day.\nI told it a joke. It didn't laugh.\n"
                                + "All it needs is a finishing touch. I'll go and touch it.\n"
                                + "It's got more corners than I expected. Four, at least.");
                case NEWCOMER -> Tr.s("screen.dynamicvillages.diary.w.c.joker.say_newcomer",
                        "Fresh ears for my old jokes!\nSomebody who hasn't heard the one about the well yet!\n"
                                + "I've got my best joke ready for them.\nI'll go easy on them. One joke a day.");
                case HOME -> Tr.s("screen.dynamicvillages.diary.w.c.joker.say_home",
                        "I knocked first. Nobody home. Lucky I had a key.\nThe door and I have an understanding. I push, it opens.\n"
                                + "My chair was still sitting there. Lazy thing.\nI came in and the crowd went mild.");
            };
            case GOSSIP -> switch (kind) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.c.gossip.say_work",
                        "I hear I'm not the only one who's behind.\nMy hands were busy. My ears were busier.\n"
                                + "You wouldn't believe what you overhear.\nI had an eye on the door the whole time.");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.c.gossip.say_rest",
                        "I kept my ears open, of course.\nYou see everyone go by, if you look.\nI like to know who sits with whom.\n"
                                + "If somebody walks past twice, I notice.");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.c.gossip.say_food",
                        "I like to see what everyone else is having, too.\nMeals are when you hear the best things.\n"
                                + "I always know who takes the last piece.\nI always sit near the door. You see more.");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.c.gossip.say_people",
                        "I can't write down what I heard. Ask me in person.\nNow I know something you don't.\n"
                                + "You didn't hear it from me.\nI promised not to tell. So I'll only tell one.\n"
                                + "There's more to that story, I'm sure of it.\nI nodded and remembered everything.");
                case DONE -> Tr.s("screen.dynamicvillages.diary.w.c.gossip.say_done",
                        "Now, where's everybody talking?\nI've got a whole evening of catching up to do.\nTime to hear what I missed.\n"
                                + "Work's over. Let the talking begin.");
                case WEATHER -> Tr.s("screen.dynamicvillages.diary.w.c.gossip.say_weather",
                        "Everyone's indoors, so everyone's talking.\nPeople tell you more when they're stuck inside with you.\n"
                                + "Now we'll all talk about the weather. I know better topics.\nI bet somebody left the washing out.");
                case MERCHANT -> Tr.s("screen.dynamicvillages.diary.w.c.gossip.say_merchant",
                        "They'll know what's going on in the other villages.\nI've got three questions ready already.\n"
                                + "I bet the prices are up. You didn't hear it from me.\nI'll find out where they've been. I always do.");
                case BUILDING -> Tr.s("screen.dynamicvillages.diary.w.c.gossip.say_building",
                        "I know who wanted it bigger.\nI've already heard two opinions about it.\n"
                                + "Everyone's got something to say about it.\nI'll be the first to have a look inside.");
                case NEWCOMER -> Tr.s("screen.dynamicvillages.diary.w.c.gossip.say_newcomer",
                        "I'll know their whole story by tomorrow.\nEveryone's asking me about them. I'm asking everyone else.\n"
                                + "There's a story there. There always is.\nI'd better be the first to say hello.");
                case HOME -> Tr.s("screen.dynamicvillages.diary.w.c.gossip.say_home",
                        "I left the window open a crack. For the air.\nI always look who else is out late.\n"
                                + "I took the way past the neighbours. It's hardly longer.\n"
                                + "I always check whose light is still on. I'm only saying.");
            };
            case NATURE -> switch (kind) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.c.nature.say_work",
                        "I listened for the birds.\nI stepped around the ants. They're working too.\n"
                                + "I'd do anything as long as there's a bit of sky.\nThe grass doesn't mind how fast I go.\n"
                                + "I'd rather be looking at nice stones.");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.c.nature.say_rest",
                        "The leaves were whispering again.\nI could look at one leaf for an hour.\n"
                                + "You can hear things grow, if you're patient.\nFresh air is better than any chair.\nI love the smell of moss.");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.c.nature.say_food",
                        "Everything good comes out of the ground.\nI left the crumbs for the birds.\nThank you, soil.\n"
                                + "I'd eat every meal outside if I could.\nMost food starts as a small green shoot. Think about that.");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.c.nature.say_people",
                        "Next time I'll show them a nice leaf.\nTalking goes better under a tree.\n"
                                + "I like people. They're almost as nice as trees.\nWhoever is kind to daisies is a friend of mine.\n"
                                + "I could talk about clouds all day.");
                case DONE -> Tr.s("screen.dynamicvillages.diary.w.c.nature.say_done",
                        "Now, outside.\nTime to see how the trees are doing.\nThe sun and I both had a long day.\n"
                                + "I'll go and sit in the grass.");
                case WEATHER -> Tr.s("screen.dynamicvillages.diary.w.c.nature.say_weather",
                        "The plants needed it.\nI could stand in it for hours.\nYou can smell the ground say thank you.\n"
                                + "The frogs will be pleased.");
                case MERCHANT -> Tr.s("screen.dynamicvillages.diary.w.c.nature.say_merchant",
                        "I hope they've got seeds.\nI hope they were kind to their animals on the way.\n"
                                + "I'd like to hear about the trees where they come from.\nI'd swap my boots for a rare flower.");
                case BUILDING -> Tr.s("screen.dynamicvillages.diary.w.c.nature.say_building",
                        "I hope they left the trees alone.\nIt needs some flowers around it.\n"
                                + "Give the ivy a few years. Then it'll be pretty.\nI hope the birds like it.");
                case NEWCOMER -> Tr.s("screen.dynamicvillages.diary.w.c.nature.say_newcomer",
                        "I'll show them the best trees.\nI hope they like the outdoors.\n"
                                + "I'd give them a flower, if I could stand to pick one.\nNew roots in the village. That's how I see it.");
                case HOME -> Tr.s("screen.dynamicvillages.diary.w.c.nature.say_home",
                        "I left the window open for the night air.\nI can hear the trees from my window.\n"
                                + "I brought some leaves in with me, on my boots.\nA house is nice. It could use more moss.");
            };
            case PROUD -> switch (kind) {
                case WORK -> Tr.s("screen.dynamicvillages.diary.w.c.proud.say_work",
                        "I made it look easy.\nNot everyone could do that.\nIf I may say so: very neat.\n"
                                + "I hope somebody was watching.\nAnother fine example of how it's done.");
                case REST -> Tr.s("screen.dynamicvillages.diary.w.c.proud.say_rest",
                        "Well earned.\nEven my resting is good.\nI looked rather fine doing it.\nA clear head makes good work.");
                case FOOD -> Tr.s("screen.dynamicvillages.diary.w.c.proud.say_food",
                        "Only the best for me.\nI eat with excellent manners.\nA worker like me needs good food.\n"
                                + "Even my plate looks good when I'm done with it.");
                case PEOPLE -> Tr.s("screen.dynamicvillages.diary.w.c.proud.say_people",
                        "I give good advice, if anybody asks.\nI think they look up to me.\nI mentioned my work once. Twice at most.\n"
                                + "Everyone's lucky to have me around.\nI let them talk, too. I'm generous like that.");
                case DONE -> Tr.s("screen.dynamicvillages.diary.w.c.proud.say_done",
                        "And done well, I should add.\nI'd like to see anyone do it better.\n"
                                + "I stood back and admired it for a moment.\nThat's what quality looks like.");
                case WEATHER -> Tr.s("screen.dynamicvillages.diary.w.c.proud.say_weather",
                        "It takes more than this to worry me.\nI look good in any weather.\nOthers fuss about it. I don't.\n"
                                + "A little weather never beat me yet.");
                case MERCHANT -> Tr.s("screen.dynamicvillages.diary.w.c.proud.say_merchant",
                        "They'll be impressed with me, I'm sure.\nI know quality when I see it.\nI drive a hard bargain. Ask anyone.\n"
                                + "They'll be talking about me in the next village.");
                case BUILDING -> Tr.s("screen.dynamicvillages.diary.w.c.proud.say_building",
                        "I gave some advice while they built it. In my head.\nA village worthy of me.\n"
                                + "I'd have made it a little grander.\nWe do things well here. I like to think that's my influence.");
                case NEWCOMER -> Tr.s("screen.dynamicvillages.diary.w.c.proud.say_newcomer",
                        "They've come to the right place. I'm here.\nI'll show them how things are done.\n"
                                + "A firm handshake, that's how you greet people.\nI'm sure they've already heard of me.");
                case HOME -> Tr.s("screen.dynamicvillages.diary.w.c.proud.say_home",
                        "I wiped my boots. Standards.\nMy house is the tidiest on the street, I'm sure of it.\n"
                                + "I nodded to everyone on the way. They like that.\nHome, with my head held high.");
            };
        };
    }

    /** Now and then one longer entry: a dream, a list, a joke, a rhyme (round 8). */
    static String special(DiaryCharacter who) {
        return switch (who) {
            case FOODIE -> Tr.s("screen.dynamicvillages.diary.w.c.foodie.special",
                    "P.S. A good soup needs time, salt and nobody shouting. I should write a cookbook.\n"
                            + "My plan for a perfect day: breakfast, second breakfast, lunch, a nap, supper.\n"
                            + "P.S. If this page has a stain on it, that's gravy.\n"
                            + "Things that go with bread: everything. Things that don't: nothing. End of list.\n"
                            + "Bread is round, stew is hot, I'd like to eat the whole big pot.\n"
                            + "P.S. Note to myself: never write in here while hungry. I nearly ate the corner.\n"
                            + "An idea for a new dish: potatoes on top of potatoes. Nobody's ready for it yet.\n"
                            + "The four seasons, as I see them: soup, berries, pie, more soup.\n"
                            + "P.S. I once heard that you can eat too much. I don't believe it.\n"
                            + "My three wishes: a bigger pot, a longer table, and somebody else to do the dishes.\n"
                            + "If I were a building, I'd be a kitchen. If I were an animal, I'd be a pig, and proud of it.\n"
                            + "A question I can't answer: is a pie still a pie if you've already eaten it?\n"
                            + "P.S. Tomorrow I'll eat less. That's a joke. It's my diary, I can joke.");
            case WORRIER -> Tr.s("screen.dynamicvillages.diary.w.c.worrier.special",
                    "Three worries tonight: the door, the dark, and whatever made that noise.\n"
                            + "Three worries: the roof, the well, and what I'll worry about when those two are fixed.\n"
                            + "A list of things that could go wrong tomorrow. I ran out of page.\n"
                            + "P.S. If somebody finds this diary, please check that my door is shut.\n"
                            + "I made a plan in case of trouble. Step one: run. There is no step two.\n"
                            + "Three worries for tomorrow: being late, being early, and being exactly on time but in the wrong place.\n"
                            + "What if the moon falls down? Nobody ever talks about that.\n"
                            + "P.S. I read this page back and found nothing to worry about. I'll read it again.\n"
                            + "Things I'm brave about: spoons, soup, most sheep. Not that one sheep.\n"
                            + "Three worries: running out of candles, running out of ink, and running.\n"
                            + "I tried not to worry for one whole hour. I worried about whether I was doing it right.\n"
                            + "Who watches the guards while the guards watch us? I'm only asking.\n"
                            + "P.S. Dear diary, you'd tell me if something was wrong, wouldn't you?");
            case GRUMBLER -> Tr.s("screen.dynamicvillages.diary.w.c.grumbler.special",
                    "Things that are too loud: roosters, bells, children, bards, and my own knees.\n"
                            + "A complaint, for the record: the days are too long and the nights are too short. Please fix it.\n"
                            + "P.S. I'm not grumpy today. I checked. It's everybody else.\n"
                            + "I made a list of what I like about mornings. The page is still empty.\n"
                            + "If anybody ever moves my bench a little to the left, I'll know. I always know.\n"
                            + "Three things wrong with today: it started, it went on, and tomorrow there's another one.\n"
                            + "P.S. Maybe I should smile more. I'm thinking about it. No.\n"
                            + "If grumbling was a job, I'd be the richest one here. And I'd still grumble about the hours.\n"
                            + "The sun is too bright, the moon is too dim. Is it so hard to find the middle?\n"
                            + "P.S. Fine. There was one nice moment today. I won't say which one.\n"
                            + "I'd write a letter to the Mayor, but I don't have that much paper.\n"
                            + "Everything squeaks: the door, the floor, the bed, me.\n"
                            + "Rules for a good village, by me. One: quiet. Two: see rule one.");
            case DREAMER -> Tr.s("screen.dynamicvillages.diary.w.c.dreamer.special",
                    "I dreamed I could fly, but only as high as the well.\n"
                            + "I dreamed the village was on the back of a big, slow turtle. Nobody minded.\n"
                            + "I dreamed of a door in a tree. I was just about to open it.\n"
                            + "I dreamed that everyone spoke in songs. Even the guards.\n"
                            + "I dreamed I found a town at the bottom of a lake, and the lights were on.\n"
                            + "I dreamed the moon came down to ask for a cup of tea. We only had water. It was polite about it.\n"
                            + "I dreamed I was a fish with a very good job.\n"
                            + "I dreamed of a staircase that went up for ever. My legs are tired from it.\n"
                            + "I dreamed that my shadow went for a walk without me and came back late.\n"
                            + "I dreamed the sheep held a meeting. I was asked to write it all down.\n"
                            + "I dreamed of a sea made of wheat, and I had a small boat.\n"
                            + "I dreamed there was a second village under ours, where everything is upside down. They wave.\n"
                            + "I dreamed that I read the last page of this diary. I forgot what it said.");
            case JOKER -> Tr.s("screen.dynamicvillages.diary.w.c.joker.special",
                    "Why did the chicken cross the village? To get to the farmer's side.\n"
                            + "What do you call a cow that plays the lute? A moosician. I'll see myself out.\n"
                            + "How is work in a mine? It has its ups and downs. Mostly downs.\n"
                            + "Why don't skeletons go to the tavern alone? They have no body to go with.\n"
                            + "What do you get if you cross a sheep and a spring? A woolly jumper.\n"
                            + "P.S. I wrote a joke about the well. It's a bit deep.\n"
                            + "What did the wall say to the other wall? Meet you at the corner.\n"
                            + "Why was the scarecrow made Mayor? Outstanding in his field.\n"
                            + "I'd tell a joke about bread, but it's a bit stale. I'll save it until it rises.\n"
                            + "What's brown and sticky? A stick. That one never gets old. The stick does.\n"
                            + "How do you know a creeper likes your party? It's a blast. All right, too soon.\n"
                            + "P.S. If you're reading this without asking, you owe me one laugh. I'll wait.\n"
                            + "Why did the baker stop baking? He couldn't make enough dough. I'm bowing.");
            case GOSSIP -> Tr.s("screen.dynamicvillages.diary.w.c.gossip.special",
                    "P.S. I know something. I'm not writing it down. You never know who reads these.\n"
                            + "P.S. I'm sure somebody in this village sings in the bath. I'll find out who.\n"
                            + "A tip for anybody with a secret: don't tell it next to a hedge. I'm often behind that hedge.\n"
                            + "P.S. If you're reading my diary: shame on you. Also, what did you hear?\n"
                            + "Things I've been told not to repeat this week: all of them. I only repeated some.\n"
                            + "P.S. I asked the well for its secrets. It only repeats what I say. We're very alike.\n"
                            + "If you ask me whether I can keep a secret, I'll say yes. That's my secret: I can't.\n"
                            + "I made a list of who talks the most around here. I crossed out my own name.\n"
                            + "P.S. I've got a theory about everybody. I only need more evidence.\n"
                            + "How to hear news, by me: sit still, look bored, and never ask twice.\n"
                            + "P.S. When people stop talking as I come in, I know it's good.\n"
                            + "I tried to go a whole day without passing something on. By lunch I had a headache.\n"
                            + "Dear diary, you're the only one I tell everything. You and four others.");
            case NATURE -> Tr.s("screen.dynamicvillages.diary.w.c.nature.special",
                    "The sun goes down, the moon comes up, the daisies close, and so do my eyes.\n"
                            + "A leaf fell down, I let it be. It's happier there than up in the tree.\n"
                            + "Green is the grass and brown is the tree, and somewhere between them you'll find me.\n"
                            + "P.S. I've named the big tree. I won't write the name down. It's between me and the tree.\n"
                            + "Slow is the snail and slow is the snow, and nobody tells the flowers to grow.\n"
                            + "My favourite greens, in order: moss, ferns, grass after rain. I could go on. I often do.\n"
                            + "The wind has a song, but it hasn't got words. It leaves all the singing to frogs and to birds.\n"
                            + "P.S. If a tree falls and I'm not there, I'd like to be told.\n"
                            + "Roots go down and leaves go up. All a tree wants is a cup and a cup and a cup.\n"
                            + "A bee flew by, busy and round. It carries the summer and makes hardly a sound.\n"
                            + "Things I'd ask a tree: doesn't it itch? Don't your arms get tired? What was it like before us?\n"
                            + "The night is a blanket, the hill is a bed, and the clouds are the thoughts in a mountain's head.\n"
                            + "P.S. I tried to walk like a deer today. I need more practice, and more legs.");
            case PROUD -> Tr.s("screen.dynamicvillages.diary.w.c.proud.special",
                    "For tomorrow: one, get up early. Two, do it well. Three, be modest about it. Two out of three is fine.\n"
                            + "For tomorrow: work, eat, be admired, sleep. In that order.\n"
                            + "My list for tomorrow: do what I did today, only better. If that's possible.\n"
                            + "P.S. When they write a book about this village, I'd like to be on the cover.\n"
                            + "For tomorrow: teach somebody something. It would be selfish not to.\n"
                            + "Three things I'm good at: my job, being on time, and stopping at three.\n"
                            + "P.S. I practised my signature today, for when people start asking for it.\n"
                            + "My list for tomorrow: comb hair, straighten collar, save the day. The last one only if there's time.\n"
                            + "People ask me how I do it. All right, nobody's asked yet. But I have an answer ready.\n"
                            + "For tomorrow: finish early, help the others, pretend it was nothing.\n"
                            + "P.S. I wrote this page in my best handwriting. In case it ends up in a museum.\n"
                            + "My list for tomorrow: one thing at a time, and every one of them perfect.\n"
                            + "I thought about my mistakes today. It was a short thought.");
        };
    }
}
