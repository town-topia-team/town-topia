package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * The own words of the jobs from rounds 7-16 of
 * docs/features/village-life/2026-12-04-why-not-working-every-job.plan.md, for the reasons they
 * share with other jobs ("No place to work" becomes "Needs a Kitchen"). Same rules as
 * {@link WorkReasonText}: null means "use the shared words"; titles say what it is for, the fix is
 * the exact step, the diary is the villager speaking. Keys: {@code why.<reason>.<job>}.
 */
final class JobReasonText {

    private JobReasonText() {}

    static String title(WorkReason reason, Profession job) {
        return switch (job) {
            case MINER -> switch (reason) {
                case NO_WORKPLACE -> Tr.s("screen.dynamicvillages.why.no_workplace.miner", "Needs a Mine");
                case NEEDS_PICKAXE -> Tr.s("screen.dynamicvillages.why.needs_pickaxe.miner", "Needs a pickaxe to dig");
                case WORK_TAKEN -> Tr.s("screen.dynamicvillages.why.work_taken.miner", "Every mine has a miner");
                default -> null;
            };
            case COOK -> switch (reason) {
                case NO_WORKPLACE -> Tr.s("screen.dynamicvillages.why.no_workplace.cook", "Needs a Kitchen");
                case ALL_WELL -> Tr.s("screen.dynamicvillages.why.all_well.cook", "Shelves are stocked");
                default -> null;
            };
            case BLACKSMITH -> switch (reason) {
                case NO_WORKPLACE -> Tr.s("screen.dynamicvillages.why.no_workplace.blacksmith", "Needs a Forge");
                case ALL_WELL -> Tr.s("screen.dynamicvillages.why.all_well.blacksmith", "Nothing to forge");
                case NEEDS_IRON -> Tr.s("screen.dynamicvillages.why.needs_iron.blacksmith", "Needs more iron");
                default -> null;
            };
            case RANCHER -> switch (reason) {
                case NEEDS_SHEARS -> Tr.s("screen.dynamicvillages.why.needs_shears.rancher", "Needs shears for wool");
                default -> null;
            };
            case ENCHANTER -> switch (reason) {
                case NO_WORKPLACE -> Tr.s("screen.dynamicvillages.why.no_workplace.enchanter", "Needs a Library");
                case ALL_WELL -> Tr.s("screen.dynamicvillages.why.all_well.enchanter", "Every tool is enchanted");
                case STATION_BUSY -> Tr.s("screen.dynamicvillages.why.station_busy.enchanter", "Every table is in use");
                default -> null;
            };
            case TEACHER -> switch (reason) {
                case WORK_UNREACHABLE -> Tr.s("screen.dynamicvillages.why.work_unreachable.teacher", "Can't reach its school");
                case DONE_FOR_TODAY -> Tr.s("screen.dynamicvillages.why.done_for_today.teacher", "Lessons are ready");
                case OFF_DUTY -> Tr.s("screen.dynamicvillages.why.off_duty.teacher", "Not school time");
                default -> null;
            };
            case CHILD -> switch (reason) {
                case NO_WORKPLACE -> Tr.s("screen.dynamicvillages.why.no_workplace.child", "No school to go to");
                default -> null;
            };
            case CLERIC -> switch (reason) {
                case ALL_WELL -> Tr.s("screen.dynamicvillages.why.all_well.cleric", "Everyone is well");
                default -> null;
            };
            case DRUID -> switch (reason) {
                case ALL_WELL -> Tr.s("screen.dynamicvillages.why.all_well.druid", "Nothing to grow");
                default -> null;
            };
            case RELIC_HUNTER -> switch (reason) {
                case NO_WORKPLACE -> Tr.s("screen.dynamicvillages.why.no_workplace.relic_hunter", "Needs a Dig Site");
                case NEEDS_PICKAXE -> Tr.s("screen.dynamicvillages.why.needs_pickaxe.relic_hunter", "Needs a pickaxe for stone");
                default -> null;
            };
            case CARTOGRAPHER -> switch (reason) {
                case NO_WORKPLACE -> Tr.s("screen.dynamicvillages.why.no_workplace.cartographer", "Needs a Map Room");
                case STATION_BUSY -> Tr.s("screen.dynamicvillages.why.station_busy.cartographer", "Every map table is in use");
                case WORK_UNREACHABLE -> Tr.s("screen.dynamicvillages.why.work_unreachable.cartographer", "Can't reach its map table");
                default -> null;
            };
            case SCULPTOR -> switch (reason) {
                case NO_WORKPLACE -> Tr.s("screen.dynamicvillages.why.no_workplace.sculptor", "Needs a Golem Workshop");
                case STATION_BUSY -> Tr.s("screen.dynamicvillages.why.station_busy.sculptor", "Golem Workshop is taken");
                case WORK_UNREACHABLE -> Tr.s("screen.dynamicvillages.why.work_unreachable.sculptor", "Can't reach its stonecutter");
                default -> null;
            };
            case BUILDER -> switch (reason) {
                case WORK_UNREACHABLE -> Tr.s("screen.dynamicvillages.why.work_unreachable.builder", "Can't reach the site");
                default -> null;
            };
            case GUARD, CAPTAIN, ARCHER, MAGE -> switch (reason) {
                case OFF_DUTY -> Tr.s("screen.dynamicvillages.why.off_duty.guard", "Off shift");
                default -> null;
            };
            default -> null;
        };
    }

    static List<Component> fix(WorkReason reason, Profession job) {
        return switch (job) {
            case MINER -> switch (reason) {
                case NO_WORKPLACE -> Tr.lines("screen.dynamicvillages.why.no_workplace.miner.fix",
                        "It digs only in a Mine. Dig a\nshaft entrance and hang a Mine\ntoken in a frame by it.");
                case NEEDS_PICKAXE -> Tr.lines("screen.dynamicvillages.why.needs_pickaxe.miner.fix",
                        "It has no pickaxe and none to fetch.\nPut a pickaxe in a storage room. It can\nmake one too, but only from village wood.");
                case WORK_TAKEN -> Tr.lines("screen.dynamicvillages.why.work_taken.miner.fix",
                        "All is well. Every mine has a\nminer in it already. A new\nmine gives this one work.");
                default -> null;
            };
            case COOK -> switch (reason) {
                case NO_WORKPLACE -> Tr.lines("screen.dynamicvillages.why.no_workplace.cook.fix",
                        "It cooks only in a Kitchen. Put\na crafting table and a furnace,\nsmoker or campfire in a room,\nand a Kitchen token by its door.");
                case ALL_WELL -> Tr.lines("screen.dynamicvillages.why.all_well.cook.fix",
                        "All is well. Storage has enough\nof every dish it makes. It\ncooks again when food is eaten.");
                default -> null;
            };
            case BLACKSMITH -> switch (reason) {
                case NO_WORKPLACE -> Tr.lines("screen.dynamicvillages.why.no_workplace.blacksmith.fix",
                        "It works only in a Forge. Put an\nanvil and a furnace in a room\nand hang a Forge token in a\nframe beside its door.");
                case ALL_WELL -> Tr.lines("screen.dynamicvillages.why.all_well.blacksmith.fix",
                        "All is well. Everyone has the\nbest it can make right now. It\nforges again when something wears\nout or better material comes in.");
                case NEEDS_IRON -> Tr.lines("screen.dynamicvillages.why.needs_iron.blacksmith.fix",
                        "Somebody still lacks a tool or armour,\nand it saves up iron for the next one.\nMiners dig more. Your own iron and what\nit leaves for you don't count.");
                default -> null;
            };
            case RANCHER -> switch (reason) {
                case NEEDS_SHEARS -> Tr.lines("screen.dynamicvillages.why.needs_shears.rancher.fix",
                        "Sheep are ready to shear, but\nit has no shears. Put shears in\nits pack, or ask the smith to\nmake a pair.");
                default -> null;
            };
            case ENCHANTER -> switch (reason) {
                case NO_WORKPLACE -> Tr.lines("screen.dynamicvillages.why.no_workplace.enchanter.fix",
                        "It writes only in a Library. Line\na room with bookshelves, add an\nenchanting table, and hang a\nLibrary token beside its door.");
                case ALL_WELL -> Tr.lines("screen.dynamicvillages.why.all_well.enchanter.fix",
                        "All is well. Every tool in the\nvillage has the books it wants,\nor there are no tools to\nenchant yet.");
                case TASK_SWITCHED_OFF -> Tr.lines("screen.dynamicvillages.why.task_switched_off.enchanter.fix",
                        "The books the tools want are\nswitched off on its Settings\npage. Switch them on there.");
                default -> null;
            };
            case TEACHER -> switch (reason) {
                case WORK_UNREACHABLE -> Tr.lines("screen.dynamicvillages.why.work_unreachable.teacher.fix",
                        "It has a lectern, but no path\nto its school. Open a door or\na path to the school room.");
                case DONE_FOR_TODAY -> Tr.lines("screen.dynamicvillages.why.done_for_today.teacher.fix",
                        "All is well. Today's lessons are\nprepared. It teaches when the\nchildren come to school.");
                case OFF_DUTY -> Tr.lines("screen.dynamicvillages.why.off_duty.teacher.fix",
                        "All is well. School has not\nstarted yet, or is over for\nthe day.");
                default -> null;
            };
            case CHILD -> switch (reason) {
                case NO_WORKPLACE -> Tr.lines("screen.dynamicvillages.why.no_workplace.child.fix",
                        "Children learn at a School: a room\nwith a lectern, chairs and a teacher.\nIf the Mayor sells no token yet,\ninvite Edda on the Village Board.");
                default -> null;
            };
            case CLERIC -> switch (reason) {
                case ALL_WELL -> Tr.lines("screen.dynamicvillages.why.all_well.cleric.fix",
                        "All is well. Nobody is hurt,\nhungry or sad right now. It\nkeeps an eye out.");
                default -> null;
            };
            case DRUID -> switch (reason) {
                case ALL_WELL -> Tr.lines("screen.dynamicvillages.why.all_well.druid.fix",
                        "No crop, sapling, mine or Dig\nSite needs its magic right now.\nPlant saplings or crops to give\nit work.");
                case TASK_SWITCHED_OFF -> Tr.lines("screen.dynamicvillages.why.task_switched_off.druid.fix",
                        "Crop Growing, Tree Growing,\nMine Refilling and Dig Site\nRefilling are all off on its\nSettings page. Switch one on.");
                default -> null;
            };
            case RELIC_HUNTER -> switch (reason) {
                case NO_WORKPLACE -> Tr.lines("screen.dynamicvillages.why.no_workplace.relic_hunter.fix",
                        "It digs only at a Dig Site. Dig\na pit at least 3 deep, wall it\nin with a door or a gate, and\nhang a Dig Site token by it.");
                case NEEDS_PICKAXE -> Tr.lines("screen.dynamicvillages.why.needs_pickaxe.relic_hunter.fix",
                        "Only stone is left in its pit. Put a\npickaxe in a storage room. It can make\none too, but only from village wood.\nMiners without one go first.");
                default -> null;
            };
            case CARTOGRAPHER -> switch (reason) {
                case NO_WORKPLACE -> Tr.lines("screen.dynamicvillages.why.no_workplace.cartographer.fix",
                        "It draws maps only in a Map Room.\nPut a cartography table in a room\nand hang a Map Room token in a\nframe beside its door.");
                case STATION_BUSY -> Tr.lines("screen.dynamicvillages.why.station_busy.cartographer.fix",
                        "One Cartographer works at each\ntable. Add another cartography\ntable to the Map Room.");
                case WORK_UNREACHABLE -> Tr.lines("screen.dynamicvillages.why.work_unreachable.cartographer.fix",
                        "It finds no floor to stand on\nbeside the cartography table, or\nno way into the room. Leave a free\nspot next to the table.");
                default -> null;
            };
            case SCULPTOR -> switch (reason) {
                case NO_WORKPLACE -> Tr.lines("screen.dynamicvillages.why.no_workplace.sculptor.fix",
                        "It works only in a finished Golem\nWorkshop. Hang a Golem Workshop token\nin a frame: the chat tells you what\nis still missing.");
                case STATION_BUSY -> Tr.lines("screen.dynamicvillages.why.station_busy.sculptor.fix",
                        "One Golem Sculptor works in each\nGolem Workshop. Build another one.");
                case WORK_UNREACHABLE -> Tr.lines("screen.dynamicvillages.why.work_unreachable.sculptor.fix",
                        "It finds no floor to stand on beside\nthe stonecutter, or no way there.\nLeave a free spot next to it.");
                default -> null;
            };
            case BUILDER -> switch (reason) {
                case WORK_UNREACHABLE -> Tr.lines("screen.dynamicvillages.why.work_unreachable.builder.fix",
                        "It finds no place to stand for the\nblocks that are left. Look for a wall,\nwater or a fence round the site. It\ntries again by itself.");
                default -> null;
            };
            case GUARD, CAPTAIN, ARCHER, MAGE -> switch (reason) {
                case OFF_DUTY -> Tr.lines("screen.dynamicvillages.why.off_duty.guard.fix",
                        "All is well. It is not its\nshift. It comes out at once\nwhen the village is attacked.");
                default -> null;
            };
            default -> null;
        };
    }

    static String[] diary(WorkReason reason, Profession job) {
        return switch (job) {
            case MINER -> switch (reason) {
                case NO_WORKPLACE -> new String[] {
                        Tr.s("screen.dynamicvillages.why.no_workplace.miner.diary", "No mine to go down. A miner with no mine is a sorry sight."),
                };
                case NEEDS_PICKAXE -> new String[] {
                        Tr.s("screen.dynamicvillages.why.needs_pickaxe.miner.diary", "My pickaxe is gone, and I found no other."),
                        Tr.s("screen.dynamicvillages.why.needs_pickaxe.miner.diary2", "Can't dig rock with my bare hands. I need a pickaxe."),
                };
                case WORK_TAKEN -> new String[] {
                        Tr.s("screen.dynamicvillages.why.work_taken.miner.diary", "Every mine had a miner in it. I kept out of their way."),
                };
                default -> null;
            };
            case BUILDER -> switch (reason) {
                case WORK_SWITCHED_OFF -> new String[] {
                        Tr.s("screen.dynamicvillages.why.work_switched_off.builder.diary", "Told to put my hammer down today."),
                };
                default -> null;
            };
            case COOK -> switch (reason) {
                case NO_WORKPLACE -> new String[] {
                        Tr.s("screen.dynamicvillages.why.no_workplace.cook.diary", "A cook with no kitchen. What a thing."),
                };
                case ALL_WELL -> new String[] {
                        Tr.s("screen.dynamicvillages.why.all_well.cook.diary", "The shelves are full of good food. I let the stove cool."),
                        Tr.s("screen.dynamicvillages.why.all_well.cook.diary2", "Plenty to eat for everyone. I tasted the soup and rested."),
                };
                default -> null;
            };
            case BLACKSMITH -> switch (reason) {
                case NO_WORKPLACE -> new String[] {
                        Tr.s("screen.dynamicvillages.why.no_workplace.blacksmith.diary", "No forge, no fire. My hammer sat idle."),
                };
                case ALL_WELL -> new String[] {
                        Tr.s("screen.dynamicvillages.why.all_well.blacksmith.diary", "Every tool in the village is in good shape. The anvil can rest."),
                        Tr.s("screen.dynamicvillages.why.all_well.blacksmith.diary2", "Nothing to forge today. I let the fire burn low."),
                };
                case NEEDS_IRON -> new String[] {
                        Tr.s("screen.dynamicvillages.why.needs_iron.blacksmith.diary", "A few more ingots, and I can start on something good."),
                        Tr.s("screen.dynamicvillages.why.needs_iron.blacksmith.diary2", "I could make something small. I'd rather wait and make something that lasts."),
                };
                default -> null;
            };
            case RANCHER -> switch (reason) {
                case NEEDS_SHEARS -> new String[] {
                        Tr.s("screen.dynamicvillages.why.needs_shears.rancher.diary", "The sheep are woolly as clouds, and I have no shears."),
                };
                case NO_RANCH -> new String[] {
                        Tr.s("screen.dynamicvillages.why.no_ranch.rancher.diary", "No pens to tend. A rancher needs a ranch."),
                };
                default -> null;
            };
            case ENCHANTER -> switch (reason) {
                case NO_WORKPLACE -> new String[] {
                        Tr.s("screen.dynamicvillages.why.no_workplace.enchanter.diary", "No library for my books and quills."),
                };
                case ALL_WELL -> new String[] {
                        Tr.s("screen.dynamicvillages.why.all_well.enchanter.diary", "Every tool has its magic. I read for pleasure."),
                        Tr.s("screen.dynamicvillages.why.all_well.enchanter.diary2", "Nothing left to enchant. The books can wait."),
                };
                default -> null;
            };
            case TEACHER -> switch (reason) {
                case DONE_FOR_TODAY -> new String[] {
                        Tr.s("screen.dynamicvillages.why.done_for_today.teacher.diary", "Lessons are planned. Now for the children."),
                };
                case OFF_DUTY -> new String[] {
                        Tr.s("screen.dynamicvillages.why.off_duty.teacher.diary", "Not school time yet. I marked some work."),
                        Tr.s("screen.dynamicvillages.why.off_duty.teacher.diary2", "School is out. The classroom is quiet."),
                };
                case WORK_UNREACHABLE -> new String[] {
                        Tr.s("screen.dynamicvillages.why.work_unreachable.teacher.diary", "I could not find a way to my school."),
                };
                default -> null;
            };
            case CHILD -> switch (reason) {
                case NO_WORKPLACE -> new String[] {
                        Tr.s("screen.dynamicvillages.why.no_workplace.child.diary", "No school here! I could play all day."),
                        Tr.s("screen.dynamicvillages.why.no_workplace.child.diary2", "I wish we had a school. I want to learn things."),
                };
                default -> null;
            };
            case CLERIC -> switch (reason) {
                case ALL_WELL -> new String[] {
                        Tr.s("screen.dynamicvillages.why.all_well.cleric.diary", "Nobody needed me today. A blessing in itself."),
                        Tr.s("screen.dynamicvillages.why.all_well.cleric.diary2", "Everyone is healthy and fed. I said a quiet prayer of thanks."),
                };
                default -> null;
            };
            case DRUID -> switch (reason) {
                case ALL_WELL -> new String[] {
                        Tr.s("screen.dynamicvillages.why.all_well.druid.diary", "Nothing needed my touch. The green things grow on their own."),
                        Tr.s("screen.dynamicvillages.why.all_well.druid.diary2", "I listened to the trees. They had nothing to ask."),
                };
                default -> null;
            };
            case TRADESMAN -> switch (reason) {
                case WORK_SWITCHED_OFF -> new String[] {
                        Tr.s("screen.dynamicvillages.why.work_switched_off.tradesman.diary", "The stall stays shut today, by order."),
                };
                default -> null;
            };
            case BARD -> switch (reason) {
                case WORK_SWITCHED_OFF -> new String[] {
                        Tr.s("screen.dynamicvillages.why.work_switched_off.bard.diary", "No songs from me today, by order."),
                };
                default -> null;
            };
            case RELIC_HUNTER -> switch (reason) {
                case NO_WORKPLACE -> new String[] {
                        Tr.s("screen.dynamicvillages.why.no_workplace.relic_hunter.diary", "No dig site here. My brush stayed in my pocket."),
                };
                case NEEDS_PICKAXE -> new String[] {
                        Tr.s("screen.dynamicvillages.why.needs_pickaxe.relic_hunter.diary", "Down to the stone, and no pickaxe to cut it with."),
                };
                default -> null;
            };
            case CARTOGRAPHER -> switch (reason) {
                case NO_WORKPLACE -> new String[] {
                        Tr.s("screen.dynamicvillages.why.no_workplace.cartographer.diary", "No map room. I drew a map in the dirt with a stick."),
                        Tr.s("screen.dynamicvillages.why.no_workplace.cartographer.diary2", "All these places to draw, and no table to draw them on."),
                };
                case STATION_BUSY -> new String[] {
                        Tr.s("screen.dynamicvillages.why.station_busy.cartographer.diary", "Someone else had the map table. Two pens, one table. It never works."),
                };
                case WORK_UNREACHABLE -> new String[] {
                        Tr.s("screen.dynamicvillages.why.work_unreachable.cartographer.diary", "I make maps for a living and could not find the way to my own table."),
                };
                default -> null;
            };
            case SCULPTOR -> switch (reason) {
                case NO_WORKPLACE -> new String[] {
                        Tr.s("screen.dynamicvillages.why.no_workplace.sculptor.diary", "No workshop. I carved a face into a carrot instead."),
                        Tr.s("screen.dynamicvillages.why.no_workplace.sculptor.diary2", "A golem needs a place to stand up for the first time. We have none."),
                };
                case STATION_BUSY -> new String[] {
                        Tr.s("screen.dynamicvillages.why.station_busy.sculptor.diary", "Someone else is at my stonecutter. Two chisels and one stone make a lot of dust."),
                };
                case WORK_UNREACHABLE -> new String[] {
                        Tr.s("screen.dynamicvillages.why.work_unreachable.sculptor.diary", "I could see my stonecutter and not get to it. I waved at it."),
                };
                default -> null;
            };
            case GUARD, CAPTAIN, ARCHER, MAGE -> switch (reason) {
                case OFF_DUTY -> new String[] {
                        Tr.s("screen.dynamicvillages.why.off_duty.guard.diary", "Off shift. Someone else has the watch."),
                        Tr.s("screen.dynamicvillages.why.off_duty.guard.diary2", "Quiet on the wall. I rested my feet."),
                };
                default -> null;
            };
            default -> null;
        };
    }
}
