package com.alex.test.ui.screen.mayor;

import com.alex.test.Tr;
import com.alex.test.network.LettersPayloads.WishLine;
import com.alex.test.village.letters.BoardPath;
import com.alex.test.village.letters.Newcomer;
import com.alex.test.village.letters.VillageSize;
import com.alex.test.village.villagers.core.Profession;

/**
 * The words of the Village Board. The panel has 106 pixels for a line on the smallest screen; a wish has 91.
 */
final class LetterTexts {

    private LetterTexts() {}

    /** Three jobs are only given where there is a place for one more of them. */
    static String noPlace(String job) {
        return switch (job) {
            case "CAPTAIN" -> Tr.s("screen.dynamicvillages.board.no_place.captain", "A captain needs a Barracks that has none yet.");
            case "MAGE" -> Tr.s("screen.dynamicvillages.board.no_place.mage", "A mage needs a Mage Tower or a Barracks first.");
            default -> Tr.s("screen.dynamicvillages.board.no_place.sculptor", "A sculptor needs a Golem Workshop first.");
        };
    }


    static String letter(Newcomer who) {
        return switch (who) {
            case BLACKSMITH -> Tr.s("letter.dynamicvillages.blacksmith", "My forge burned down, and half the street with it. I still have my hammer. Give me an anvil and somebody who digs iron, and I'll walk to you.");
            case BARD -> Tr.s("letter.dynamicvillages.bard", "I know two hundred songs and nobody to sing them to. Build me a tavern, fill it with people, and you will never have a quiet evening again.");
            case ARCHER -> Tr.s("letter.dynamicvillages.archer", "I can hit an apple at forty paces. The apple stall did not like it. Give me a range to practise and a guard to stand beside.");
            case RANCHER -> Tr.s("letter.dynamicvillages.rancher", "Sheep follow me, cows wait for me, and one goose hates me. Fence in a ranch with a few animals and I will look after them all.");
            case BUTCHER -> Tr.s("letter.dynamicvillages.butcher", "My father cut meat, and his father too. I have the knives. You need a butchery, and a cook who knows what to do with a good roast.");
            case CLERIC -> Tr.s("letter.dynamicvillages.cleric", "I walked into the wrong cave to help the wrong man. If you have an infirmary, I will come as a patient and stay to heal the rest of you.");
            case TEACHER -> Tr.s("letter.dynamicvillages.teacher", "Children learn whatever you let them see. Let them see a school. I bring the bell, the chalk, and a very strict look.");
            case RELIC_HUNTER -> Tr.s("letter.dynamicvillages.relic_hunter", "I found half a pot, painted with your hills. The other half must be under your feet. Mark out a dig site and I will prove it.");
            case CAPTAIN -> Tr.s("letter.dynamicvillages.captain", "Raiders ran from your village and the whole road talks about it. Give me a barracks and I will make sure they keep running.");
            case DRUID -> Tr.s("letter.dynamicvillages.druid", "I need no house of my own. Grow flowers, twelve or more, and let two farmers work the soil. When it smells right I will find you.");
            case ENCHANTER -> Tr.s("letter.dynamicvillages.enchanter", "Every blade dreams of being sharper. I can hear yours from here. Give me a library and a village big enough to need me.");
            case MAGE -> Tr.s("letter.dynamicvillages.mage", "I do not knock on small doors. Build a tower, win a raid, and be many. Then look up at night when the sky begins to growl.");
            case SCULPTOR -> Tr.s("letter.dynamicvillages.sculptor", "A golem is a promise with arms. I will make you some. I need a workshop, a miner for the copper, and a village worth guarding.");
        };
    }

    /** One line of their own over how an invitation works. No name in it: whoever never wrote is still a stranger here. */
    static String invite(Newcomer who) {
        return switch (who) {
            case RANCHER -> Tr.s("screen.dynamicvillages.board.invite.rancher", "They hope you have no geese.");
            case BUTCHER -> Tr.s("screen.dynamicvillages.board.invite.butcher", "They bring their own knives.");
            case ARCHER -> Tr.s("screen.dynamicvillages.board.invite.archer", "They promise to leave the apples alone.");
            case BARD -> Tr.s("screen.dynamicvillages.board.invite.bard", "They bring two hundred songs.");
            case BLACKSMITH -> Tr.s("screen.dynamicvillages.board.invite.blacksmith", "They still have their hammer.");
            case CLERIC -> Tr.s("screen.dynamicvillages.board.invite.cleric", "They come as a patient and stay to help.");
            case TEACHER -> Tr.s("screen.dynamicvillages.board.invite.teacher", "They bring the bell, the chalk and a strict look.");
            case RELIC_HUNTER -> Tr.s("screen.dynamicvillages.board.invite.relic_hunter", "They are sure something lies under your hills.");
            case CAPTAIN -> Tr.s("screen.dynamicvillages.board.invite.captain", "They want raiders to keep running.");
            case DRUID -> Tr.s("screen.dynamicvillages.board.invite.druid", "They will smell your flowers first.");
            case ENCHANTER -> Tr.s("screen.dynamicvillages.board.invite.enchanter", "They can hear your blades dreaming.");
            case MAGE -> Tr.s("screen.dynamicvillages.board.invite.mage", "They do not knock on small doors.");
            case SCULPTOR -> Tr.s("screen.dynamicvillages.board.invite.sculptor", "They want a village worth guarding.");
        };
    }

    /** What the job does, in at most two lines of the panel: about 105 pixels each on a small screen. */
    static String job(Profession job) {
        return switch (job) {
            case FARMER -> Tr.s("screen.dynamicvillages.board.job.farmer", "Plants and harvests.");
            case LUMBERJACK -> Tr.s("screen.dynamicvillages.board.job.lumberjack", "Cuts and replants trees.");
            case MINER -> Tr.s("screen.dynamicvillages.board.job.miner", "Digs stone and ore.");
            case BUILDER -> Tr.s("screen.dynamicvillages.board.job.builder", "Builds from your plans.");
            case COOK -> Tr.s("screen.dynamicvillages.board.job.cook", "Cooks for everyone.");
            case GUARD -> Tr.s("screen.dynamicvillages.board.job.guard", "Fights monsters.");
            case TRADESMAN -> Tr.s("screen.dynamicvillages.board.job.tradesman", "Sells to the merchant.");
            case RANCHER -> Tr.s("screen.dynamicvillages.board.job.rancher", "Knows every cow by name.");
            case BUTCHER -> Tr.s("screen.dynamicvillages.board.job.butcher", "Turns animals into meat and leather.");
            case BLACKSMITH -> Tr.s("screen.dynamicvillages.board.job.blacksmith", "Hammers iron into tools and armor.");
            case BARD -> Tr.s("screen.dynamicvillages.board.job.bard", "Turns a tired evening into a party.");
            case ARCHER -> Tr.s("screen.dynamicvillages.board.job.archer", "Stops trouble before it gets close.");
            case CLERIC -> Tr.s("screen.dynamicvillages.board.job.cleric", "Mends the hurt and saves the fallen.");
            case TEACHER -> Tr.s("screen.dynamicvillages.board.job.teacher", "Turns wild children into clever ones.");
            case RELIC_HUNTER -> Tr.s("screen.dynamicvillages.board.job.relic_hunter", "Digs up what people long ago lost.");
            case CAPTAIN -> Tr.s("screen.dynamicvillages.board.job.captain", "Turns a few guards into an army.");
            case DRUID -> Tr.s("screen.dynamicvillages.board.job.druid", "Whispers to crops until they grow.");
            case ENCHANTER -> Tr.s("screen.dynamicvillages.board.job.enchanter", "Makes a good blade glow.");
            case MAGE -> Tr.s("screen.dynamicvillages.board.job.mage", "Makes raiders fear the night sky.");
            case SCULPTOR -> Tr.s("screen.dynamicvillages.board.job.sculptor", "Builds golems that help and guard.");
            default -> "";
        };
    }

    static String wish(WishLine wish) {
        return switch (wish.kind()) {
            case BUILDING -> building(wish.what());
            case WORKERS -> switch (wish.what()) {
                case "COOK" -> Tr.s("screen.dynamicvillages.board.wish.cook", "A Cook");
                case "GUARD" -> wish.need() > 1 ? Tr.s("screen.dynamicvillages.board.wish.guards", "%s Guards", wish.need())
                        : Tr.s("screen.dynamicvillages.board.wish.guard", "A Guard");
                case "MINER" -> Tr.s("screen.dynamicvillages.board.wish.miner", "A Miner");
                default -> Tr.s("screen.dynamicvillages.board.wish.farmers", "%s Farmers", wish.need());
            };
            case VILLAGERS -> Tr.s("screen.dynamicvillages.board.wish.villagers", "%s villagers", wish.need());
            case RAID_WON -> Tr.s("screen.dynamicvillages.board.wish.raid", "One raid won");
            case ANIMALS -> Tr.s("screen.dynamicvillages.board.wish.animals", "%s animals in it", wish.need());
            case FLOWERS -> Tr.s("screen.dynamicvillages.board.wish.flowers", "%s flowers", wish.need());
            case CHILD -> Tr.s("screen.dynamicvillages.board.wish.child", "A child");
            case FREE_BED -> Tr.s("screen.dynamicvillages.board.wish.bed", "A free bed");
        };
    }

    private static String building(String type) {
        return switch (type) {
            case "RANCH" -> Tr.s("screen.dynamicvillages.board.wish.ranch", "A Ranch");
            case "BUTCHERY" -> Tr.s("screen.dynamicvillages.board.wish.butchery", "A Butchery");
            case "ARCHERY_RANGE" -> Tr.s("screen.dynamicvillages.board.wish.archery_range", "An Archery Range");
            case "TAVERN" -> Tr.s("screen.dynamicvillages.board.wish.tavern", "A Tavern");
            case "FORGE" -> Tr.s("screen.dynamicvillages.board.wish.forge", "A Forge");
            case "INFIRMARY" -> Tr.s("screen.dynamicvillages.board.wish.infirmary", "An Infirmary");
            case "SCHOOL" -> Tr.s("screen.dynamicvillages.board.wish.school", "A School");
            case "DIG_SITE" -> Tr.s("screen.dynamicvillages.board.wish.dig_site", "A Dig Site");
            case "BARRACKS" -> Tr.s("screen.dynamicvillages.board.wish.barracks", "A Barracks");
            case "LIBRARY" -> Tr.s("screen.dynamicvillages.board.wish.library", "A Library");
            case "MAGE_TOWER" -> Tr.s("screen.dynamicvillages.board.wish.mage_tower", "A Mage Tower");
            case "GOLEM_WORKSHOP" -> Tr.s("screen.dynamicvillages.board.wish.golem_workshop", "A Golem Workshop");
            default -> type;
        };
    }

    /** Hover text: how to get there. {@code brings}: the Mayor does not sell the building they ask for yet. */
    static String howTo(WishLine wish, boolean brings) {
        return switch (wish.kind()) {
            case BUILDING -> brings ? Tr.s("screen.dynamicvillages.board.how.building.waits",
                    "Invite them and the Mayor sells its token.\nHang it in an item frame next to the door.\nIt ticks itself once the room works.")
                    : Tr.s("screen.dynamicvillages.board.how.building",
                    "Buy its token from the Mayor.\nHang it in an item frame next to the door.\nIt ticks itself once the room works.");
            case WORKERS -> Tr.s("screen.dynamicvillages.board.how.workers",
                    "Buy the job's token from the Mayor.\nHold it and right click a villager or a nomad.");
            case VILLAGERS -> Tr.s("screen.dynamicvillages.board.how.villagers",
                    "Nomads who visit in the morning can be hired.\nFamilies with a free bed may have children.");
            case RAID_WON -> Tr.s("screen.dynamicvillages.board.how.raid",
                    "Raiders come to a grown village.\nHave a few Guards ready and fight beside them.");
            case ANIMALS -> Tr.s("screen.dynamicvillages.board.how.animals", "Lead or lure any farm animals into the Ranch.");
            case FLOWERS -> Tr.s("screen.dynamicvillages.board.how.flowers", "Flowers growing anywhere in the village count.");
            case CHILD -> Tr.s("screen.dynamicvillages.board.how.child", "A couple with a free bed may have a child.\nIt takes some days.");
            case FREE_BED -> Tr.s("screen.dynamicvillages.board.how.bed",
                    "A bed in a House that nobody sleeps in.\nIt must still be free when they come.");
        };
    }

    static String path(BoardPath path) {
        return switch (path) {
            case LAND -> Tr.s("screen.dynamicvillages.board.path.land", "Land");
            case CRAFT -> Tr.s("screen.dynamicvillages.board.path.craft", "Craft");
            case LIFE -> Tr.s("screen.dynamicvillages.board.path.life", "Life");
            case SAFETY -> Tr.s("screen.dynamicvillages.board.path.safety", "Safety");
        };
    }

    /** The colour key under the paths. */
    static String look(BoardPeople.Look look) {
        return switch (look) {
            case OPEN -> Tr.s("screen.dynamicvillages.board.look.open", "Open");
            case INVITED -> Tr.s("screen.dynamicvillages.board.state.invited", "Invited");
            case WROTE -> Tr.s("screen.dynamicvillages.board.state.letter", "Has written");
            case UNKNOWN -> Tr.s("screen.dynamicvillages.board.look.unknown", "Not met");
        };
    }

    static String size(int size) {
        return switch (VillageSize.values()[Math.clamp(size, 0, VillageSize.values().length - 1)]) {
            case HAMLET -> Tr.s("screen.dynamicvillages.board.size.hamlet", "Hamlet");
            case TOWN -> Tr.s("screen.dynamicvillages.board.size.town", "Town");
            case CITY -> Tr.s("screen.dynamicvillages.board.size.city", "City");
        };
    }
}
