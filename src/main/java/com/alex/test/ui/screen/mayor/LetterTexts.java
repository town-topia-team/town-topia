package com.alex.test.ui.screen.mayor;

import com.alex.test.Tr;
import com.alex.test.network.LettersPayloads.WishLine;
import com.alex.test.village.letters.Newcomer;
import com.alex.test.village.letters.VillageSize;
import com.alex.test.village.villagers.core.Profession;

/**
 * The words of the Village Board. A letter must fit four lines of 212 pixels and a card's line three of 108: that is all
 * the smallest screen has.
 */
final class LetterTexts {

    private LetterTexts() {}

    static String firstName(Newcomer who) {
        return switch (who) {
            case CLERIC -> "Aldous";
            case TEACHER -> "Edda";
            case CAPTAIN -> "Rook";
            case DRUID -> "Fennel";
            default -> who.fullName().split(" ")[0];
        };
    }

    /** On the card. */
    static String line(Newcomer who) {
        return switch (who) {
            case BLACKSMITH -> Tr.s("letter.dynamicvillages.blacksmith.line", "My forge burned down. I still have my hammer.");
            case BARD -> Tr.s("letter.dynamicvillages.bard.line", "Every town I play in is too quiet. Is yours?");
            case ARCHER -> Tr.s("letter.dynamicvillages.archer.line", "I never miss. Well, almost never.");
            case RANCHER -> Tr.s("letter.dynamicvillages.rancher.line", "Animals like me. People take longer.");
            case BUTCHER -> Tr.s("letter.dynamicvillages.butcher.line", "Good knives, clean apron, no village.");
            case CLERIC -> Tr.s("letter.dynamicvillages.cleric.line", "I mend others. Now I need mending myself.");
            case TEACHER -> Tr.s("letter.dynamicvillages.teacher.line", "I own a bell and forty years of patience.");
            case RELIC_HUNTER -> Tr.s("letter.dynamicvillages.relic_hunter.line", "I have half a pot. You have the other half.");
            case CAPTAIN -> Tr.s("letter.dynamicvillages.captain.line", "I heard you fight back. I like that.");
            case DRUID -> Tr.s("letter.dynamicvillages.druid.line", "The bees told me about your village.");
            case ENCHANTER -> Tr.s("letter.dynamicvillages.enchanter.line", "Your tools are asleep. I can wake them.");
            case MAGE -> Tr.s("letter.dynamicvillages.mage.line", "Look for me when the thunder comes.");
            case SCULPTOR -> Tr.s("letter.dynamicvillages.sculptor.line", "I make friends. Out of copper, mostly.");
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

    /** What the job does, in one line of the album's panel (138 pixels). */
    static String job(Profession job) {
        return switch (job) {
            case FARMER -> Tr.s("screen.dynamicvillages.board.job.farmer", "Plants and harvests.");
            case LUMBERJACK -> Tr.s("screen.dynamicvillages.board.job.lumberjack", "Cuts and replants trees.");
            case MINER -> Tr.s("screen.dynamicvillages.board.job.miner", "Digs stone and ore.");
            case BUILDER -> Tr.s("screen.dynamicvillages.board.job.builder", "Builds from your plans.");
            case COOK -> Tr.s("screen.dynamicvillages.board.job.cook", "Cooks for everyone.");
            case GUARD -> Tr.s("screen.dynamicvillages.board.job.guard", "Fights monsters.");
            case TRADESMAN -> Tr.s("screen.dynamicvillages.board.job.tradesman", "Sells to the merchant.");
            case RANCHER -> Tr.s("screen.dynamicvillages.board.job.rancher", "Looks after animals.");
            case BUTCHER -> Tr.s("screen.dynamicvillages.board.job.butcher", "Brings meat and leather.");
            case BLACKSMITH -> Tr.s("screen.dynamicvillages.board.job.blacksmith", "Forges tools and armor.");
            case BARD -> Tr.s("screen.dynamicvillages.board.job.bard", "Makes everyone happier.");
            case ARCHER -> Tr.s("screen.dynamicvillages.board.job.archer", "Shoots from far away.");
            case CLERIC -> Tr.s("screen.dynamicvillages.board.job.cleric", "Heals the hurt.");
            case TEACHER -> Tr.s("screen.dynamicvillages.board.job.teacher", "Teaches the children.");
            case RELIC_HUNTER -> Tr.s("screen.dynamicvillages.board.job.relic_hunter", "Digs up old treasure.");
            case CAPTAIN -> Tr.s("screen.dynamicvillages.board.job.captain", "Leads your guards.");
            case DRUID -> Tr.s("screen.dynamicvillages.board.job.druid", "Makes everything grow.");
            case ENCHANTER -> Tr.s("screen.dynamicvillages.board.job.enchanter", "Enchants tools and books.");
            case MAGE -> Tr.s("screen.dynamicvillages.board.job.mage", "Fights raids with magic.");
            case SCULPTOR -> Tr.s("screen.dynamicvillages.board.job.sculptor", "Makes golem helpers.");
            default -> "";
        };
    }

    static String wish(WishLine wish) {
        return switch (wish.kind()) {
            case BUILDING -> building(wish.what());
            case WORKERS -> switch (wish.what()) {
                case "COOK" -> Tr.s("screen.dynamicvillages.board.wish.cook", "A Cook in the village");
                case "GUARD" -> wish.need() > 1 ? Tr.s("screen.dynamicvillages.board.wish.guards", "%s Guards", wish.need())
                        : Tr.s("screen.dynamicvillages.board.wish.guard", "A Guard in the village");
                case "MINER" -> Tr.s("screen.dynamicvillages.board.wish.miner", "A Miner in the village");
                default -> Tr.s("screen.dynamicvillages.board.wish.farmers", "%s Farmers", wish.need());
            };
            case VILLAGERS -> Tr.s("screen.dynamicvillages.board.wish.villagers", "%s villagers", wish.need());
            case RAID_WON -> Tr.s("screen.dynamicvillages.board.wish.raid", "One raid won");
            case ANIMALS -> Tr.s("screen.dynamicvillages.board.wish.animals", "%s animals in it", wish.need());
            case FLOWERS -> Tr.s("screen.dynamicvillages.board.wish.flowers", "%s flowers", wish.need());
            case CHILD -> Tr.s("screen.dynamicvillages.board.wish.child", "A child in the village");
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

    /** Hover text: how to get there. */
    static String howTo(WishLine wish) {
        return switch (wish.kind()) {
            case BUILDING -> Tr.s("screen.dynamicvillages.board.how.building",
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

    static String size(int size) {
        return switch (VillageSize.values()[Math.clamp(size, 0, VillageSize.values().length - 1)]) {
            case HAMLET -> Tr.s("screen.dynamicvillages.board.size.hamlet", "Hamlet");
            case TOWN -> Tr.s("screen.dynamicvillages.board.size.town", "Town");
            case CITY -> Tr.s("screen.dynamicvillages.board.size.city", "City");
        };
    }
}
