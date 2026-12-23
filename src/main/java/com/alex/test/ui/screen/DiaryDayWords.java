package com.alex.test.ui.screen;

import com.alex.test.Tr;

/**
 * Words for the whole day: its meals in one line (diary characters round 5), what the villager did at work (round 6)
 * and what it remembers of earlier days (round 7). docs/features/village-life/2026-12-21-diary-characters.plan.md
 */
final class DiaryDayWords {

    private DiaryDayWords() {}

    /** The day's meals in one line: times = "twice", "four times"; foods = "cookies, carrots and bread". */
    static DiaryWords.W mealDay(String times, String foods) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.meal.day",
                        "Ate %1$s: %2$s.\nAte %1$s today. %2$s.\nToday's meals: %2$s.\nWhat I ate today: %2$s.\n"
                                + "%2$s today. I ate %1$s.\nSat down to eat %1$s: %2$s.\nOn my plate today: %2$s.\nI ate %1$s today: %2$s.\n"
                                + "Food today: %2$s.\nFed myself %1$s. %2$s.", times, foods),
                Tr.s("screen.dynamicvillages.diary.w.meal.day.hard",
                        "Stopped to eat %1$s: %2$s. No longer than I had to.\nAte %1$s between jobs: %2$s.\nFuel for today: %2$s.\n"
                                + "Ate %1$s and worked it off again: %2$s.", times, foods),
                Tr.s("screen.dynamicvillages.diary.w.meal.day.easy",
                        "Ate %1$s, slowly: %2$s.\n%2$s today, and a sit down after each.\nTook my time over my meals: %2$s.\n"
                                + "Ate %1$s. No rush, no crumbs left: %2$s.", times, foods),
                Tr.s("screen.dynamicvillages.diary.w.meal.day.chatty",
                        "Ate %1$s and told people about it: %2$s!\n%2$s! I talked with my mouth full, sorry.\n"
                                + "Guess what I ate today! %2$s!\nAte %1$s today: %2$s. Ask me which was best!", times, foods),
                Tr.s("screen.dynamicvillages.diary.w.meal.day.quiet",
                        "Ate %1$s, mostly by myself: %2$s.\n%2$s today, in peace.\nA few quiet meals: %2$s.\n"
                                + "Ate %1$s, without fuss: %2$s.", times, foods),
                Tr.s("screen.dynamicvillages.diary.w.meal.day.quick",
                        "Ate %1$s, fast: %2$s.\n%2$s today. All gone.\nQuick bites today: %2$s.\nAte %1$s on the move: %2$s.", times, foods),
                Tr.s("screen.dynamicvillages.diary.w.meal.day.steady",
                        "Ate %1$s, at the proper times: %2$s.\n%2$s today. Proper meals, all of them.\nRegular meals today: %2$s.\n"
                                + "Ate %1$s and chewed well: %2$s.", times, foods),
                Tr.s("screen.dynamicvillages.diary.w.meal.day.child",
                        "I ate %1$s! %2$s!\nToday I ate %2$s. I'm getting big!\nI had %2$s! My tummy is round!\n"
                                + "I ate %1$s: %2$s. I want more tomorrow!", times, foods));
    }

    /** The day's meals when they were all the same food. */
    static DiaryWords.W mealDaySame(String times, String food) {
        return new DiaryWords.W(
                Tr.s("screen.dynamicvillages.diary.w.meal.day_same",
                        "Ate %1$s, and every time it was %2$s.\n%2$s, %1$s today.\nNothing but %2$s today. Ate %1$s.\n"
                                + "%2$s all day. I ate %1$s.\nAte %1$s today: %2$s, and only %2$s.\nToday's menu: %2$s.", times, food),
                Tr.s("screen.dynamicvillages.diary.w.meal.day_same.hard",
                        "%2$s, %1$s. It keeps me working.\nAte %1$s, always %2$s. No time to be picky.", times, food),
                Tr.s("screen.dynamicvillages.diary.w.meal.day_same.easy",
                        "%2$s, %1$s. Why look for anything else?\n%2$s all day. Less to decide.", times, food),
                Tr.s("screen.dynamicvillages.diary.w.meal.day_same.chatty",
                        "%2$s, %1$s today! I'm turning into %2$s!\nAte %1$s, and guess what? All of it %2$s!", times, food),
                Tr.s("screen.dynamicvillages.diary.w.meal.day_same.quiet",
                        "%2$s, %1$s today. I don't mind.\nAte %1$s, always %2$s. Simple.", times, food),
                Tr.s("screen.dynamicvillages.diary.w.meal.day_same.quick",
                        "%2$s, %1$s. Quick and easy.\nGrabbed %2$s, %1$s today.", times, food),
                Tr.s("screen.dynamicvillages.diary.w.meal.day_same.steady",
                        "%2$s, %1$s today. You know what you get.\nAte %1$s, always %2$s. I like things to stay the same.", times, food),
                Tr.s("screen.dynamicvillages.diary.w.meal.day_same.child",
                        "I ate %2$s and %2$s and %2$s!\n%2$s, %1$s! I'm made of %2$s now!", times, food));
    }

    /** The day's favourite among its meals. */
    static String mealFavourite(String food) {
        return Tr.s("screen.dynamicvillages.diary.w.meal.day_favourite",
                "Best of all: %1$s, my favourite!\n%1$s, my favourite! That made my day.\n"
                        + "And one of them was my favourite: %1$s!\nI got my favourite, too: %1$s.\n"
                        + "Nothing beats %1$s, so that was a good one.\nMy favourite today: %1$s, as always.\n"
                        + "%1$s! My favourite. I ate that one slowly.\nThe best bite was the %1$s. My favourite!", food);
    }

    /** Its favourite, on a day it ate nothing else. */
    static String mealFavouriteOnly() {
        return Tr.s("screen.dynamicvillages.diary.w.meal.day_favourite_only",
                "My favourite, so I'm not complaining.\nMy favourite. I could eat it every day.\nMy favourite, every time.\nIt's my favourite. Lucky me.\nMy favourite. I'd have had it again.");
    }

    /** One of the day's foods was off. */
    static String mealSpoiled(String food) {
        return Tr.s("screen.dynamicvillages.diary.w.meal.day_spoiled",
                "The %1$s had gone off, though. Yuck.\nI shouldn't have eaten the %1$s. Spoiled.\n"
                        + "One bite too many: the %1$s had turned.\nThe %1$s tasted off. My stomach agrees.\n"
                        + "Something was wrong with the %1$s. Ugh.", food);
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
                "%1$s trees down today.\nFelled %1$s trees today.\nThat's %1$s trees today. My arms know it.\n"
                        + "%1$s trees, one after another.\n%1$s trees came down today. Timber!\nI counted the stumps: %1$s today.", n);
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
                "%1$s new pieces off the anvil today.\nMade %1$s things at the forge today.\nHammered out %1$s pieces today.\n"
                        + "Sparks all day, and %1$s new pieces to show for it.\nMy ears are ringing. %1$s pieces done today.", n);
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
    static String fed(String n) {
        return Tr.s("screen.dynamicvillages.diary.w.work.fed",
                "Fed the animals %1$s times today.\nThe animals got %1$s treats from me today.\n"
                        + "Gave out %1$s treats at the pen today.", n);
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
                "Laid %1$s blocks of road today.\nThe road is %1$s blocks further than this morning.\n"
                        + "%1$s blocks of road today, and I walked home on them.\n%1$s blocks of road. My boots are cleaner already.", n);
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
                "Home again. Smoke on the horizon on the second day, and under it a whole village. They gave me soup and asked where I'm from.\n"
                        + "I found a village out there! Strangers waved at me from their fields. I drew every roof.\n"
                        + "Back from the road. There are people living out there, with bells and beds and bread like ours.");
    }

    static String tripOutpost() {
        return Tr.s("screen.dynamicvillages.diary.w.work.trip_outpost",
                "Home again. I saw a dark tower and banners, and lay in the grass until night came. It's on the map now. Nobody go alone.\n"
                        + "Found the pillagers' tower. I counted crossbows, then I counted my steps, quickly, the other way.\n"
                        + "Back in one piece. There's an outpost out there, and I drew it with a very shaky hand.");
    }

    static String tripPortal() {
        return Tr.s("screen.dynamicvillages.diary.w.work.trip_portal",
                "Home again. I found a broken gate of black stone, with grass gone red all round it. It hummed at me. I hummed back.\n"
                        + "There's a ruined portal out there. Somebody walked through it once and never swept up.\n"
                        + "Back from the road. I touched black glass that was warm in the rain. I drew it and left.");
    }

    static String tripShipwreck() {
        return Tr.s("screen.dynamicvillages.diary.w.work.trip_shipwreck",
                "Home again, with sand in both boots. A ship lies out there, on its side, as if it went to sleep.\n"
                        + "Found a shipwreck! I sat across from it all evening and wondered who steered.\n"
                        + "Back from the water. A wreck, its mast still up. The fish have moved in.");
    }

    static String tripDesertTemple() {
        return Tr.s("screen.dynamicvillages.diary.w.work.trip_desert_temple",
                "Home again. Nothing but sand for a day, then two towers and a face of orange stone. I didn't go in. The floor looked too neat.\n"
                        + "Found a temple in the desert. I drank all my water just looking at it.\n"
                        + "Back from the sand. There's a temple out there older than any map. Now it's on mine.");
    }

    static String tripJungleTemple() {
        return Tr.s("screen.dynamicvillages.diary.w.work.trip_jungle_temple",
                "Home again, with leaves in my hair. A temple stands in the jungle, so green I walked past it twice.\n"
                        + "Found a jungle temple. A parrot told me to leave. I drew it first.\n"
                        + "Back from the jungle. Mossy steps, old levers, and vines on everything. I touched nothing.");
    }

    static String tripTownSpot() {
        return Tr.s("screen.dynamicvillages.diary.w.work.trip_town_spot",
                "Home again. I found flat land with nobody on it, and I could already see the houses.\n"
                        + "Out there is room for a second town. I paced it out twice and slept in the middle of it.\n"
                        + "Back from the road. Good ground, level as a table. Somebody should ring a bell there.");
    }

    static String tripNothing() {
        return Tr.s("screen.dynamicvillages.diary.w.work.trip_nothing",
                "Home again with an empty page. Hills, then more hills. I still liked every one of them.\n"
                        + "Walked for days and found nothing I was sent for. The bread came home with me.\n"
                        + "Back from the road. Nothing to mark this time. My feet say it was further than the map does.");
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
                        + "More %1$s than on any day before.\nMy best day for %1$s so far.", item);
    }

    /** A week since the last raid. */
    static String pastRaid() {
        return Tr.s("screen.dynamicvillages.diary.w.past.raid",
                "It's been a week since the raid.\nA week ago the raiders came. I still listen for the horn.\n"
                        + "A week since the raid. We're still here.\nSeven days ago the horn blew. Today it's quiet.");
    }

    /** First rain in a while, after the rain line. */
    static String pastRain(String days) {
        return Tr.s("screen.dynamicvillages.diary.w.past.rain",
                "First rain I've noticed in %1$s days.\nI haven't written about rain for %1$s days.\n"
                        + "The last rain I remember was %1$s days ago.\nI hadn't noticed any rain for %1$s days.", days);
    }

    /** A friend it has not talked with for days. */
    static String pastMissed(String name, String days) {
        return Tr.s("screen.dynamicvillages.diary.w.past.missed",
                "I haven't talked to %1$s in %2$s days.\n%2$s days without a chat with %1$s. I should stop by.\n"
                        + "I miss my chats with %1$s. It's been %2$s days.\nNote to self: find %1$s. It's been %2$s days.", name, days);
    }

    /** The only food, days in a row. */
    static String pastFood(String food, String days) {
        return Tr.s("screen.dynamicvillages.diary.w.past.food",
                "%1$s again. That's %2$s days in a row.\nThat makes %2$s days of %1$s.\n%2$s days now, and nothing but %1$s.\n"
                        + "%2$s days in a row: %1$s.", food, days);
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
                            "A funny book. I laughed, and then everybody looked at me.\nI laughed out loud. Me, of all people."));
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
                        + "%1$s pages. I'd better look after this book.\n%1$s days written down. Where did they go?", pages);
    }
}
