package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * The words for each {@link WorkReason}: a short title beside the job that says what it is for,
 * the fix in the hover box (the exact step, no dashes, a few short plain lines), and the
 * villager's own diary lines (first person, a bit of character, two or three to pick from by the
 * day so a diary does not repeat itself). A job may have its own words for a reason ("Needs an axe
 * for melons"); anything it has none for falls back to the shared words. Round W of
 * docs/features/village-life/2026-12-04-why-not-working-every-job.plan.md. Keys and English are
 * literals so tools/i18n/UpdateLang finds them. Client side only.
 */
final class WorkReasonText {

    static final int COL_DOING = 0xFFAAAAAA;
    static final int COL_WAITING = 0xFFE6C65A;
    static final int COL_STUCK = 0xFFFF6B5E;

    private WorkReasonText() {}

    /** The hover line that names the one item a reason is about (round E): "Needed: Carrot". */
    static Component needed(net.minecraft.world.item.Item item) {
        return Component.literal(Tr.s("screen.dynamicvillages.why.needed", "Needed: %s", item.getDescription().getString()))
                .withColor(COL_WAITING);
    }

    static int colour(WorkReason reason) {
        return switch (reason.tone()) {
            case DOING -> COL_DOING;
            case WAITING -> COL_WAITING;
            case STUCK -> COL_STUCK;
        };
    }

    /** The title beside the job: the job's own words if it has them, else the shared ones. */
    static String title(WorkReason reason, Profession job) {
        String own = switch (job) {
            case FARMER -> farmerTitle(reason);
            case LUMBERJACK -> lumberjackTitle(reason);
            default -> JobReasonText.title(reason, job);
        };
        return own != null ? own : title(reason);
    }

    /** The hover lines: the job's own fix if it has one, else the shared one. */
    static List<Component> fix(WorkReason reason, Profession job) {
        List<Component> own = switch (job) {
            case FARMER -> farmerFix(reason);
            case LUMBERJACK -> lumberjackFix(reason);
            default -> JobReasonText.fix(reason, job);
        };
        return own != null ? own : fix(reason);
    }

    /**
     * One diary line in the villager's own voice. {@code pick} chooses among the wordings (the
     * screen passes the day, the villager and the part of the day, so a line keeps its words).
     */
    static String diary(WorkReason reason, Profession job, int pick) {
        String[] own = switch (job) {
            case FARMER -> farmerDiary(reason);
            case LUMBERJACK -> lumberjackDiary(reason);
            case BUTCHER -> butcherDiary(reason);
            default -> JobReasonText.diary(reason, job);
        };
        String[] lines = own != null ? own : diary(reason);
        return lines.length == 0 ? "" : lines[Math.floorMod(pick, lines.length)];
    }

    // ------------------------------------------------------------------------------------
    // Shared words
    // ------------------------------------------------------------------------------------

    private static String title(WorkReason reason) {
        return switch (reason) {
            case NONE -> "";
            case STARVING -> Tr.s("screen.dynamicvillages.why.starving", "Starving, needs food now");
            case NO_FOOD -> Tr.s("screen.dynamicvillages.why.no_food", "No food in storage");
            case FOOD_UNREACHABLE -> Tr.s("screen.dynamicvillages.why.food_unreachable", "Can't reach the food");
            case HUNGRY -> Tr.s("screen.dynamicvillages.why.hungry", "Gone to eat");
            case NO_BED -> Tr.s("screen.dynamicvillages.why.no_bed", "Has no bed");
            case UNHAPPY -> Tr.s("screen.dynamicvillages.why.unhappy", "Too unhappy to work");
            case TIRED -> Tr.s("screen.dynamicvillages.why.tired", "Resting, worn out");
            case OFF_DUTY -> Tr.s("screen.dynamicvillages.why.off_duty", "Off duty for the day");
            case NO_WORK -> Tr.s("screen.dynamicvillages.why.no_work", "Nothing to do right now");
            case NO_TREES -> Tr.s("screen.dynamicvillages.why.no_trees", "No trees left to cut");
            case WEAK_AXE, WEAK_AXE_SWITCHED_OFF -> Tr.s("screen.dynamicvillages.why.weak_axe", "Axe too weak for big trees");
            case NEEDS_LEAD -> Tr.s("screen.dynamicvillages.why.needs_lead", "Needs a lead for animals");
            case NEEDS_SWORD -> Tr.s("screen.dynamicvillages.why.needs_sword", "Needs a sword to work");
            case NO_RANCH -> Tr.s("screen.dynamicvillages.why.no_ranch", "Needs a Ranch");
            case NO_BUTCHERY -> Tr.s("screen.dynamicvillages.why.no_butchery", "Needs a Butchery");
            case NO_CHOPPING_BLOCK -> Tr.s("screen.dynamicvillages.why.no_chopping_block", "Needs a chopping block");
            case BUTCHERY_TOO_FAR -> Tr.s("screen.dynamicvillages.why.butchery_too_far", "Butchery too far from pens");
            case BUTCHERY_PAUSED_SURVIVED -> Tr.s("screen.dynamicvillages.why.butchery_paused_survived", "Butchery paused today");
            case BUTCHERY_PAUSED -> Tr.s("screen.dynamicvillages.why.butchery_paused", "Butchery paused today");
            case STORAGE_FULL -> Tr.s("screen.dynamicvillages.why.storage_full", "Storage is full");
            case PACK_FULL -> Tr.s("screen.dynamicvillages.why.pack_full", "Pack is full");
            case NEEDS_AXE -> Tr.s("screen.dynamicvillages.why.needs_axe", "Needs an axe");
            case NEEDS_PICKAXE -> Tr.s("screen.dynamicvillages.why.needs_pickaxe", "Needs a pickaxe");
            case NEEDS_HOE -> Tr.s("screen.dynamicvillages.why.needs_hoe", "Needs a hoe");
            case NEEDS_SHOVEL -> Tr.s("screen.dynamicvillages.why.needs_shovel", "Needs a shovel");
            case WORK_SWITCHED_OFF -> Tr.s("screen.dynamicvillages.why.work_switched_off", "Work switched off");
            case NO_WORKPLACE -> Tr.s("screen.dynamicvillages.why.no_workplace", "No place to work");
            case WORK_UNREACHABLE -> Tr.s("screen.dynamicvillages.why.work_unreachable", "Can't reach its work");
            case NO_FARMLAND -> Tr.s("screen.dynamicvillages.why.no_farmland", "No farmland by water");
            case NEEDS_SEEDS -> Tr.s("screen.dynamicvillages.why.needs_seeds", "Needs seeds to plant");
            case CROPS_GROWING -> Tr.s("screen.dynamicvillages.why.crops_growing", "Crops are growing");
            case NEEDS_SHEARS -> Tr.s("screen.dynamicvillages.why.needs_shears", "Needs shears");
            case TASK_SWITCHED_OFF -> Tr.s("screen.dynamicvillages.why.task_switched_off", "A task is switched off");
            case NEEDS_BONE_MEAL -> Tr.s("screen.dynamicvillages.why.needs_bone_meal", "Needs bone meal");
            case WORK_TAKEN -> Tr.s("screen.dynamicvillages.why.work_taken", "Others have it covered");
            case MINE_PAUSED -> Tr.s("screen.dynamicvillages.why.mine_paused", "Mine is paused");
            case MINE_DUG_OUT -> Tr.s("screen.dynamicvillages.why.mine_dug_out", "Mine is dug out");
            case MINE_REGROWING -> Tr.s("screen.dynamicvillages.why.mine_regrowing", "Waiting for the druid");
            case NO_BUILD_ORDERS -> Tr.s("screen.dynamicvillages.why.no_build_orders", "No build orders");
            case NO_INGREDIENTS -> Tr.s("screen.dynamicvillages.why.no_ingredients", "No ingredients to cook");
            case NEEDS_BUCKET -> Tr.s("screen.dynamicvillages.why.needs_bucket", "Needs a bucket for milk");
            case NEEDS_ANIMAL_FEED -> Tr.s("screen.dynamicvillages.why.needs_animal_feed", "Needs feed to breed");
            case RANCH_FULL -> Tr.s("screen.dynamicvillages.why.ranch_full", "Ranch is full");
            case NO_ENCHANTING_TABLE -> Tr.s("screen.dynamicvillages.why.no_enchanting_table", "Needs an enchanting table");
            case STATION_BUSY -> Tr.s("screen.dynamicvillages.why.station_busy", "Its station is in use");
            case NEEDS_BOOKS -> Tr.s("screen.dynamicvillages.why.needs_books", "Needs books to enchant");
            case NEEDS_LAPIS -> Tr.s("screen.dynamicvillages.why.needs_lapis", "Needs lapis to enchant");
            case NEEDS_BOOKSHELVES -> Tr.s("screen.dynamicvillages.why.needs_bookshelves", "Needs stronger books");
            case DONE_FOR_TODAY -> Tr.s("screen.dynamicvillages.why.done_for_today", "Done for today");
            case ALL_WELL -> Tr.s("screen.dynamicvillages.why.all_well", "All is well, nothing needed");
            case NO_FREE_LECTERN -> Tr.s("screen.dynamicvillages.why.no_free_lectern", "Needs a free lectern");
            case NO_PUPILS -> Tr.s("screen.dynamicvillages.why.no_pupils", "No children to teach");
            case WAITING_FOR_MERCHANT -> Tr.s("screen.dynamicvillages.why.waiting_for_merchant", "Waiting for a merchant");
            case NEEDS_BRUSH -> Tr.s("screen.dynamicvillages.why.needs_brush", "Needs a brush");
            case NEEDS_LADDERS -> Tr.s("screen.dynamicvillages.why.needs_ladders", "Needs ladders");
            case DIG_SITE_DUG_OUT -> Tr.s("screen.dynamicvillages.why.dig_site_dug_out", "Dig Site is dug out");
            case DIG_SITE_LADDER_BLOCKED -> Tr.s("screen.dynamicvillages.why.dig_site_ladder_blocked", "Ladder spot is blocked");
            case DIG_SITE_REFILLING -> Tr.s("screen.dynamicvillages.why.dig_site_refilling", "Waiting for the druid");
            case NO_TREES_IN_AREA -> Tr.s("screen.dynamicvillages.why.no_trees_in_area", "No trees in the lumber areas");
            case NEEDS_IRON -> Tr.s("screen.dynamicvillages.why.needs_iron", "Needs iron for a golem");
            case NEEDS_PUMPKIN -> Tr.s("screen.dynamicvillages.why.needs_pumpkin", "Needs a pumpkin");
            case GOLEM_NEEDS_CASTER -> Tr.s("screen.dynamicvillages.why.golem_needs_caster", "Nobody to wake the golem");
            case GOLEM_MEND_NEEDS_IRON -> Tr.s("screen.dynamicvillages.why.golem_mend_needs_iron", "Needs iron to mend a golem");
            case NEEDS_COPPER -> Tr.s("screen.dynamicvillages.why.needs_copper", "Needs copper for a golem");
            case GOLEM_MEND_NEEDS_COPPER -> Tr.s("screen.dynamicvillages.why.golem_mend_needs_copper", "Needs copper to mend a golem");
            case GOLEM_NO_ROOM -> Tr.s("screen.dynamicvillages.why.golem_no_room", "No room to wake the golem");
            case GOLEMS_ENOUGH -> Tr.s("screen.dynamicvillages.why.golems_enough", "Can't look after more golems");
            case GOLEM_NEEDS_MAGIC -> Tr.s("screen.dynamicvillages.why.golem_needs_magic", "Too little to wake the golem");
            case GOLEM_NEEDS_HELPER -> Tr.s("screen.dynamicvillages.why.golem_needs_helper", "Waiting for a golem's helper");
            case NEEDS_SNOW -> Tr.s("screen.dynamicvillages.why.needs_snow", "Waiting for the Mage's snow");
            case GOLEM_UPGRADE_WAITS -> Tr.s("screen.dynamicvillages.why.golem_upgrade_waits", "An upgrade waits for something");
            case NEEDS_MATERIALS -> Tr.s("screen.dynamicvillages.why.needs_materials", "Needs more materials");
            case ORDER_WAITS -> Tr.s("screen.dynamicvillages.why.order_waits", "Your order has to wait");
            case BUILD_NEEDS_BLOCKS -> Tr.s("screen.dynamicvillages.why.build_needs_blocks", "Needs blocks to build");
            case BUILD_IN_THE_WAY -> Tr.s("screen.dynamicvillages.why.build_in_the_way", "Something is in the way");
            case BUILD_PAUSED -> Tr.s("screen.dynamicvillages.why.build_paused", "Order is paused");
            case BUILD_NO_STORAGE -> Tr.s("screen.dynamicvillages.why.build_no_storage", "No storage room");
            case BUILD_NO_FILE -> Tr.s("screen.dynamicvillages.why.build_no_file", "Can't read its blueprint");
            case BUILD_FAR -> Tr.s("screen.dynamicvillages.why.build_far", "Its site is too far away");
            case BUILD_LATER -> Tr.s("screen.dynamicvillages.why.build_later", "Waits to build on");
            case SNOW_NEEDS_MAGE -> Tr.s("screen.dynamicvillages.why.snow_needs_mage", "Needs a Mage for snow");
            case SNOW_NEEDS_MAGIC -> Tr.s("screen.dynamicvillages.why.snow_needs_magic", "Too little to make snow with");
            case GOLEM_NO_WAY_OUT -> Tr.s("screen.dynamicvillages.why.golem_no_way_out", "No way out for a golem");
            case GOLEM_PLINTH_TAKEN -> Tr.s("screen.dynamicvillages.why.golem_plinth_taken", "Block in the golem's place");
            case DIG_SITE_FULL -> Tr.s("screen.dynamicvillages.why.dig_site_full", "Dig Site is full");
            case NEEDS_FUEL -> Tr.s("screen.dynamicvillages.why.needs_fuel", "No fuel for the stove");
            case NO_COOK_STOVE -> Tr.s("screen.dynamicvillages.why.no_cook_stove", "No stove that cooks food");
            case PLAYERS_FOOD -> Tr.s("screen.dynamicvillages.why.players_food", "That food is yours");
        };
    }

    private static List<Component> fix(WorkReason reason) {
        return switch (reason) {
            case NONE -> List.of();
            case STARVING -> Tr.lines("screen.dynamicvillages.why.starving.fix",
                    "It has had no food for too long\nand is losing health. Put bread,\nmeat or crops in a storage room\nright away.");
            case NO_FOOD -> Tr.lines("screen.dynamicvillages.why.no_food.fix",
                    "No storage room has food it may\ntake. Put bread, meat or crops\nin one, or let a farmer or\ncook make more.");
            case FOOD_UNREACHABLE -> Tr.lines("screen.dynamicvillages.why.food_unreachable.fix",
                    "There is food in storage, but it\ncan't walk to those chests. Look\nfor a missing door, a hole or a\nfence on the way.");
            case HUNGRY -> Tr.lines("screen.dynamicvillages.why.hungry.fix",
                    "It stopped work for a meal and\ngoes back after. All is well\nwhile a storage room has food.");
            case NO_BED -> Tr.lines("screen.dynamicvillages.why.no_bed.fix",
                    "There is no free bed it can\nreach, so it sleeps outside.\nPut a bed in a house for it.");
            case UNHAPPY -> Tr.lines("screen.dynamicvillages.why.unhappy.fix",
                    "It feels too low to work well.\nGood food, its own bed, free\ntime and friends cheer it up.");
            case TIRED -> Tr.lines("screen.dynamicvillages.why.tired.fix",
                    "It worked hard today and rests\nuntil it feels better. Nothing\nto do, it goes back on its own.");
            case OFF_DUTY -> Tr.lines("screen.dynamicvillages.why.off_duty.fix",
                    "Work is over for today. It rests\nin the evening and at night,\nand starts again in the morning.");
            case NO_WORK -> Tr.lines("screen.dynamicvillages.why.no_work.fix",
                    "There is no work for its job\nright now. It looks again\nevery few seconds.");
            case NO_TREES -> Tr.lines("screen.dynamicvillages.why.no_trees.fix",
                    "No tree it may cut is in reach.\nPlant saplings in the village,\nor wait for them to grow.");
            case WEAK_AXE -> Tr.lines("screen.dynamicvillages.why.weak_axe.fix",
                    "Only big 2x2 trees are left,\nlike dark oak. They need an\niron axe or better. Put one\nin a storage room.");
            case WEAK_AXE_SWITCHED_OFF -> Tr.lines("screen.dynamicvillages.why.weak_axe_off.fix",
                    "Only big 2x2 trees are left,\nlike dark oak. Iron and better\naxes are switched off on\nits Equipment tab.");
            case NEEDS_LEAD -> Tr.lines("screen.dynamicvillages.why.needs_lead.fix",
                    "It walks animals to the Butchery on\na lead, and its own is gone. Put that\none back in storage. Another lead of\nyours doesn't count.");
            case NEEDS_SWORD -> Tr.lines("screen.dynamicvillages.why.needs_sword.fix",
                    "It needs a sword for its work.\nPut one in a storage room.");
            case NO_RANCH -> Tr.lines("screen.dynamicvillages.why.no_ranch.fix",
                    "It only takes animals from a\nRanch: a pen with a Ranch token.\nIf the Mayor sells none yet, invite\nNessa on the Village Board.");
            case NO_BUTCHERY -> Tr.lines("screen.dynamicvillages.why.no_butchery.fix",
                    "It needs a room to work in.\nBuild one and hang a Butchery\ntoken by its door.");
            case NO_CHOPPING_BLOCK -> Tr.lines("screen.dynamicvillages.why.no_chopping_block.fix",
                    "The Butchery needs a chopping\nblock inside it. Place one.");
            case BUTCHERY_TOO_FAR -> Tr.lines("screen.dynamicvillages.why.butchery_too_far.fix",
                    "The Butchery is too far from\nthe Ranch. Build one closer\nto the pens.");
            case BUTCHERY_PAUSED_SURVIVED -> Tr.lines("screen.dynamicvillages.why.butchery_paused_survived.fix",
                    "Animals kept surviving the blows,\nso none go until tomorrow.\nThe room is fine. To try sooner,\npress Try again now on the\nButchery token.");
            case BUTCHERY_PAUSED -> Tr.lines("screen.dynamicvillages.why.butchery_paused.fix",
                    "Animals kept getting stuck there,\nso none go until tomorrow.\nFix the room, then press Try\nagain now on the Butchery token.");
            case STORAGE_FULL -> Tr.lines("screen.dynamicvillages.why.storage_full.fix",
                    "No storage room will take what\nit carries. Add chests to a\nstorage room, or empty one.");
            case PACK_FULL -> Tr.lines("screen.dynamicvillages.why.pack_full.fix",
                    "Its pack is full of things it\nkeeps for work, so there is no\nroom for what it makes.");
            case NEEDS_AXE -> Tr.lines("screen.dynamicvillages.why.needs_axe.fix",
                    "It has no axe and can't get one.\nPut an axe in a storage room. It can\nmake one too, but only from village\nwood. Check its Settings page.");
            case NEEDS_PICKAXE -> Tr.lines("screen.dynamicvillages.why.needs_pickaxe.fix",
                    "It has no pickaxe and can't get\none. Put one in a storage room,\nand check the tools it may use\non its Settings page.");
            case NEEDS_HOE -> Tr.lines("screen.dynamicvillages.why.needs_hoe.fix",
                    "It has no hoe and can't get one.\nPut one in a storage room, and\ncheck the tools it may use on\nits Settings page.");
            case NEEDS_SHOVEL -> Tr.lines("screen.dynamicvillages.why.needs_shovel.fix",
                    "It has no shovel and can't get\none. Put one in a storage room,\nand check the tools it may use\non its Settings page.");
            case WORK_SWITCHED_OFF -> Tr.lines("screen.dynamicvillages.why.work_switched_off.fix",
                    "You switched its work off on its\nSettings page. Switch it on to\nsend it back to work.");
            case NO_WORKPLACE -> Tr.lines("screen.dynamicvillages.why.no_workplace.fix",
                    "Its job needs a room with the\nright token by the door. Build\none, or check that its token\nis still there.");
            case WORK_UNREACHABLE -> Tr.lines("screen.dynamicvillages.why.work_unreachable.fix",
                    "Its work is there, but it can't\nwalk to any of it. Look for a\nwall, water, a fence or a\nmissing door on the way.");
            case NO_FARMLAND -> Tr.lines("screen.dynamicvillages.why.no_farmland.fix",
                    "There is no field for it. Till\nsome dirt next to water inside\nthe village, and it will find\nthe field by itself.");
            case NEEDS_SEEDS -> Tr.lines("screen.dynamicvillages.why.needs_seeds.fix",
                    "It has no seeds, and your own don't\ncount. Plant some yourself: what it\nharvests belongs to the village. Check\nthe crops on its Settings page too.");
            case CROPS_GROWING -> Tr.lines("screen.dynamicvillages.why.crops_growing.fix",
                    "All is well. Its fields are\nplanted and it waits for the\ncrops to ripen.");
            case NEEDS_SHEARS -> Tr.lines("screen.dynamicvillages.why.needs_shears.fix",
                    "It has no shears and can't get\nany. Put shears in a storage\nroom, and check the tools it may\nuse on its Settings page.");
            case TASK_SWITCHED_OFF -> Tr.lines("screen.dynamicvillages.why.task_switched_off.fix",
                    "There is work for it, but you\nswitched that task off on its\nSettings page. Switch it on if\nyou want it done.");
            case NEEDS_BONE_MEAL -> Tr.lines("screen.dynamicvillages.why.needs_bone_meal.fix",
                    "It only spreads bone meal, and\nthere is none. Put bone meal or\nbones in a storage room.");
            case WORK_TAKEN -> Tr.lines("screen.dynamicvillages.why.work_taken.fix",
                    "All is well. Others of its job\nare doing all the work there is.\nMore work places would give it\nwork too.");
            case MINE_PAUSED -> Tr.lines("screen.dynamicvillages.why.mine_paused.fix",
                    "You paused every mine. Right\nclick a mine token and press\nResume this mine.");
            case MINE_DUG_OUT -> Tr.lines("screen.dynamicvillages.why.mine_dug_out.fix",
                    "Its mines have no rock left to\ndig. Make the mine deeper or\nwider in its window, set up a\nnew mine, or hire a druid.");
            case MINE_REGROWING -> Tr.lines("screen.dynamicvillages.why.mine_regrowing.fix",
                    "All is well. Its mines are dug\nout and a druid is growing the\nrock back. It goes down again\nonce there is rock.");
            case NO_BUILD_ORDERS -> Tr.lines("screen.dynamicvillages.why.no_build_orders.fix",
                    "Nothing to build or check. Open\nthe Builder's desk and press\nBuild to give it a building.");
            case NO_INGREDIENTS -> Tr.lines("screen.dynamicvillages.why.no_ingredients.fix",
                    "The village has grown nothing it\ncan cook yet. A Farmer brings\nwheat and potatoes, a Butcher\nmeat, a Rancher eggs and milk.");
            case NEEDS_BUCKET -> Tr.lines("screen.dynamicvillages.why.needs_bucket.fix",
                    "The cook wants milk and a cow is\nready, but it has no bucket. A\nBlacksmith makes one from village iron.\nYour own bucket doesn't count.");
            case NEEDS_ANIMAL_FEED -> Tr.lines("screen.dynamicvillages.why.needs_animal_feed.fix",
                    "Two animals are ready to breed, but it\nhas no food for them. A Farmer grows\nit. Wheat and seeds of your own\ndon't count.");
            case RANCH_FULL -> Tr.lines("screen.dynamicvillages.why.ranch_full.fix",
                    "All is well. Every pen has as\nmany animals as it holds. A\nbigger pen, or a butcher, makes\nroom for more.");
            case NO_ENCHANTING_TABLE -> Tr.lines("screen.dynamicvillages.why.no_enchanting_table.fix",
                    "Its library has no enchanting\ntable. Put one inside the\nlibrary room.");
            case STATION_BUSY -> Tr.lines("screen.dynamicvillages.why.station_busy.fix",
                    "Others of its job are using\nevery station. It waits its\nturn. One more station gives\nit work at once.");
            case NEEDS_BOOKS -> Tr.lines("screen.dynamicvillages.why.needs_books.fix",
                    "No blank books to write in. It makes\nthem from a Farmer's sugar cane and a\nButcher's leather. Things you put in\nstorage yourself don't count.");
            case NEEDS_LAPIS -> Tr.lines("screen.dynamicvillages.why.needs_lapis.fix",
                    "Not enough lapis for the next book.\nMiners dig it up. Lapis you put in\nstorage yourself doesn't count, nor\nwhat you told it to leave for you.");
            case NEEDS_BOOKSHELVES -> Tr.lines("screen.dynamicvillages.why.needs_bookshelves.fix",
                    "The tools want books stronger\nthan it can write. More\nbookshelves around the table, or\nmore skill, will let it.");
            case DONE_FOR_TODAY -> Tr.lines("screen.dynamicvillages.why.done_for_today.fix",
                    "All is well. It did all the\nwork it does in a day and\nstarts again tomorrow.");
            case ALL_WELL -> Tr.lines("screen.dynamicvillages.why.all_well.fix",
                    "All is well. Nothing in the\nvillage needs its work right\nnow. It looks again often.");
            case NO_FREE_LECTERN -> Tr.lines("screen.dynamicvillages.why.no_free_lectern.fix",
                    "Every lectern in the schools\nhas a teacher. Put one more\nlectern in a school room.");
            case NO_PUPILS -> Tr.lines("screen.dynamicvillages.why.no_pupils.fix",
                    "All is well. Its lessons are\nready, but no children are\nthere to learn. Children come\nwhen the village grows.");
            case WAITING_FOR_MERCHANT -> Tr.lines("screen.dynamicvillages.why.waiting_for_merchant.fix",
                    "All is well. No merchant is in\nthe village to trade with. It\ngoes to work when one comes.");
            case NEEDS_BRUSH -> Tr.lines("screen.dynamicvillages.why.needs_brush.fix",
                    "It has no brush. A Blacksmith makes\none from the village's copper, a\nfeather and a stick. Your own brush\ndoesn't count.");
            case NEEDS_LADDERS -> Tr.lines("screen.dynamicvillages.why.needs_ladders.fix",
                    "It needs a ladder to get into the pit.\nIt makes them at a crafting table at the\nDig Site, from sticks a Lumberjack finds.\nYour own ladders and sticks don't count.");
            case DIG_SITE_DUG_OUT -> Tr.lines("screen.dynamicvillages.why.dig_site_dug_out.fix",
                    "Nothing left it can dig safely:\nthe depth limit, a cave below, or\nstone with Cutting Stone off. A druid\ngrows the pit back, or fill it yourself.");
            case DIG_SITE_LADDER_BLOCKED -> Tr.lines("screen.dynamicvillages.why.dig_site_ladder_blocked.fix",
                    "The ground right beside the top of the\npit's ladder must be flat and empty.\nTake away the block that stands there,\nor fill the ground back in.");
            case DIG_SITE_REFILLING -> Tr.lines("screen.dynamicvillages.why.dig_site_refilling.fix",
                    "All is well. A druid is growing\nfresh earth back into the pit.\nIt goes down again once\nthere is something to dig.");
            case NO_TREES_IN_AREA -> Tr.lines("screen.dynamicvillages.why.no_trees_in_area.fix",
                    "No trees are left where the village\nmap lets it cut. Draw a new Cut here\narea, or erase one.");
            case NEEDS_IRON -> Tr.lines("screen.dynamicvillages.why.needs_iron.fix",
                    "A new golem takes 36 ingots above what\nyou told the village to leave, one that\nfell takes less. The Blacksmith may be\nsaving iron too. Or build it in the\nworkshop yourself: 4 iron blocks\nand a carved pumpkin.");
            case GOLEM_NEEDS_CASTER -> Tr.lines("screen.dynamicvillages.why.golem_needs_caster.fix",
                    "A golem statue is done. A Druid or a\nMage has to wake it. Hire one, or see\nin the settings whose magic it asks for.");
            case GOLEM_MEND_NEEDS_IRON -> Tr.lines("screen.dynamicvillages.why.golem_mend_needs_iron.fix",
                    "A hurt golem waits to be mended.\nOne iron ingot gives it 25 health.\nMiners dig iron for the village.");
            case NEEDS_COPPER -> Tr.lines("screen.dynamicvillages.why.needs_copper.fix",
                    "A copper golem takes 9 of the village's\nown copper ingots. The Miner digs raw\ncopper, the Blacksmith smelts it. Or set\nthe copper golems to 0 in the settings.");
            case GOLEM_MEND_NEEDS_COPPER -> Tr.lines("screen.dynamicvillages.why.golem_mend_needs_copper.fix",
                    "A hurt copper golem waits to be mended.\nOne copper ingot gives it 6 health.\nThe Blacksmith smelts them from raw\ncopper.");
            case GOLEM_NO_ROOM -> Tr.lines("screen.dynamicvillages.why.golem_no_room.fix",
                    "A golem statue is done, but two people\nhave to stand in front of it. Keep the\nfloor there free: 3 blocks wide, 2 deep.");
            case GOLEMS_ENOUGH -> Tr.lines("screen.dynamicvillages.why.golems_enough.fix",
                    "A golem statue waits. The Golem\nSculptor can't look after more golems\nyet. The more it works, the more it can.");
            case GOLEM_NEEDS_MAGIC -> Tr.lines("screen.dynamicvillages.why.golem_needs_magic.fix",
                    "A golem statue is done. To wake it a\nDruid needs 8 bone meal, a Mage needs\n4 amethyst shards or lapis. A copper\ngolem takes only 2. The village does\nnot have enough.");
            case GOLEM_NEEDS_HELPER -> Tr.lines("screen.dynamicvillages.why.golem_needs_helper.fix",
                    "A golem statue is done. The villager\nyou picked to help comes when there is\ntime. You can pick another one or nobody\nat the Golem Workshop.");
            case NEEDS_SNOW -> Tr.lines("screen.dynamicvillages.why.needs_snow.fix",
                    "All is well. A Mage conjures the snow\nwhen there is time for it. Each block\ncosts 1 amethyst shard or lapis.");
            case NEEDS_MATERIALS -> Tr.lines("screen.dynamicvillages.why.needs_materials.fix",
                    "There is work, but storage has too\nlittle to make it from. Miners bring\nstone and coal, Lumberjacks bring\nwood. Your own doesn't count.");
            case ORDER_WAITS -> Tr.lines("screen.dynamicvillages.why.order_waits.fix",
                    "What you asked for can't be made yet.\nThe Orders tab of a storage room says\nwhat it waits for.");
            case BUILD_NEEDS_BLOCKS -> Tr.lines("screen.dynamicvillages.why.build_needs_blocks.fix",
                    "An order needs blocks the village has\nnone of. The Projects tab of its desk\nlists them. Right click it with blocks\nof your own to give them.");
            case BUILD_IN_THE_WAY -> Tr.lines("screen.dynamicvillages.why.build_in_the_way.fix",
                    "A full chest or another building's room\nis where it has to build. The spot has\nan outline. Clear it, and it builds on.");
            case BUILD_PAUSED -> Tr.lines("screen.dynamicvillages.why.build_paused.fix",
                    "You paused its order. Press Resume on\nthe Projects tab of its desk to let it\nbuild on.");
            case BUILD_NO_STORAGE -> Tr.lines("screen.dynamicvillages.why.build_no_storage.fix",
                    "Its pack is full and the village has no\nstorage room to empty it into. Hang a\nStorage token next to the door of a\nroom with chests.");
            case BUILD_NO_FILE -> Tr.lines("screen.dynamicvillages.why.build_no_file.fix",
                    "The blueprint file of an order can't be\nread. If it stays that way, cancel the\norder on the Projects tab of its desk\nand order it again.");
            case BUILD_FAR -> Tr.lines("screen.dynamicvillages.why.build_far.fix",
                    "Part of the site is asleep while nobody\nis near it. Go there, and it builds on.");
            case BUILD_LATER -> Tr.lines("screen.dynamicvillages.why.build_later.fix",
                    "Some blocks of its order can't go in or\ncome out yet. It tries again by itself\nin a moment.");
            case GOLEM_UPGRADE_WAITS -> Tr.lines("screen.dynamicvillages.why.golem_upgrade_waits.fix",
                    "You chose an upgrade for a golem.\nIt lacks a villager, goods or a better\nGolem Sculptor. Right click the Golem\nWorkshop's token to see which.");
            case SNOW_NEEDS_MAGE -> Tr.lines("screen.dynamicvillages.why.snow_needs_mage.fix",
                    "Only a Mage makes snow in a village.\nHire one, or switch its work on again.\nOr set the snow golems to 0 in the\nGolem Sculptor's settings.");
            case SNOW_NEEDS_MAGIC -> Tr.lines("screen.dynamicvillages.why.snow_needs_magic.fix",
                    "The Mage pays 1 amethyst shard or lapis\nfor a block of snow. There is none in\nstorage it may use. A Miner digs lapis.\nThe Mage's settings say what it may take.");
            case GOLEM_PLINTH_TAKEN -> Tr.lines("screen.dynamicvillages.why.golem_plinth_taken.fix",
                    "A block stands in the middle of the\nworkshop, where the next golem goes.\nTake it away and the work goes on.");
            case GOLEM_NO_WAY_OUT -> Tr.lines("screen.dynamicvillages.why.golem_no_way_out.fix",
                    "A golem made in here could not get out.\nIt needs a wooden door and free floor,\n2 blocks wide and 3 high, right inside\nand right outside of it.");
            case NEEDS_PUMPKIN -> Tr.lines("screen.dynamicvillages.why.needs_pumpkin.fix",
                    "A golem needs a pumpkin for its head.\nLet a Farmer grow pumpkins, or build\nthe statue in the workshop yourself.");
            case DIG_SITE_FULL -> Tr.lines("screen.dynamicvillages.why.dig_site_full.fix",
                    "Every place at the Dig Site is\ntaken. Each 16 tiles of pit holds\none Delver. Make the pit\nbigger or build another Dig Site.");
            case NEEDS_FUEL -> Tr.lines("screen.dynamicvillages.why.needs_fuel.fix",
                    "Nothing to burn. It uses coal from a\nMiner, and logs from a Lumberjack\nif Burn wood is on, but not yours.\nA campfire needs no fuel at all.");
            case NO_COOK_STOVE -> Tr.lines("screen.dynamicvillages.why.no_cook_stove.fix",
                    "Nothing here can cook food.\nPut a campfire, a furnace or a\nsmoker in the kitchen.\nA blast furnace only melts ore.");
            case PLAYERS_FOOD -> Tr.lines("screen.dynamicvillages.why.players_food.fix",
                    "It only cooks what the village\ngrew itself, and fish, rabbit,\nmushrooms and kelp from you.\nHire a Farmer or a Rancher.");
        };
    }

    private static String[] diary(WorkReason reason) {
        return switch (reason) {
            case NONE -> new String[0];
            case STARVING -> new String[] {
                    Tr.s("screen.dynamicvillages.why.starving.diary", "I was so hungry I could hardly stand."),
                    Tr.s("screen.dynamicvillages.why.starving.diary2", "My belly ached all day. I need a proper meal."),
            };
            case NO_FOOD -> new String[] {
                    Tr.s("screen.dynamicvillages.why.no_food.diary", "I looked in every chest. Not a crumb to eat."),
                    Tr.s("screen.dynamicvillages.why.no_food.diary2", "The stores were bare. I hope someone brings food soon."),
            };
            case FOOD_UNREACHABLE -> new String[] {
                    Tr.s("screen.dynamicvillages.why.food_unreachable.diary", "I could see the food stores, but I found no way in."),
                    Tr.s("screen.dynamicvillages.why.food_unreachable.diary2", "The food was there, just out of my reach."),
            };
            case HUNGRY -> new String[] {
                    Tr.s("screen.dynamicvillages.why.hungry.diary", "I stopped for a bite to eat."),
                    Tr.s("screen.dynamicvillages.why.hungry.diary2", "My stomach was growling, so I went for a meal."),
                    Tr.s("screen.dynamicvillages.why.hungry.diary3", "Lunch first, then back to it."),
            };
            case NO_BED -> new String[] {
                    Tr.s("screen.dynamicvillages.why.no_bed.diary", "I had no bed of my own, so I slept outside."),
                    Tr.s("screen.dynamicvillages.why.no_bed.diary2", "Another night on the hard ground. I wish I had a bed."),
            };
            case UNHAPPY -> new String[] {
                    Tr.s("screen.dynamicvillages.why.unhappy.diary", "I felt too low to work today."),
                    Tr.s("screen.dynamicvillages.why.unhappy.diary2", "Nothing felt right. I could not bring myself to work."),
            };
            case TIRED -> new String[] {
                    Tr.s("screen.dynamicvillages.why.tired.diary", "I was worn out and had to rest."),
                    Tr.s("screen.dynamicvillages.why.tired.diary2", "My legs gave out. A short rest did me good."),
            };
            case OFF_DUTY -> new String[] {
                    Tr.s("screen.dynamicvillages.why.off_duty.diary", "Work was over, so I rested."),
                    Tr.s("screen.dynamicvillages.why.off_duty.diary2", "A good day's work done. Time to put my feet up."),
            };
            case NO_WORK -> new String[] {
                    Tr.s("screen.dynamicvillages.why.no_work.diary", "I had nothing to do."),
                    Tr.s("screen.dynamicvillages.why.no_work.diary2", "I looked for work but found none."),
            };
            case NO_TREES -> new String[] {
                    Tr.s("screen.dynamicvillages.why.no_trees.diary", "I found no trees left to cut."),
                    Tr.s("screen.dynamicvillages.why.no_trees.diary2", "Not a tree in reach. Someone should plant saplings."),
            };
            case WEAK_AXE -> new String[] {
                    Tr.s("screen.dynamicvillages.why.weak_axe.diary", "Only the big trees were left, and my axe was too weak for them."),
                    Tr.s("screen.dynamicvillages.why.weak_axe.diary2", "Those great dark oaks need an iron axe. Mine just bounces off."),
            };
            case WEAK_AXE_SWITCHED_OFF -> new String[] {
                    Tr.s("screen.dynamicvillages.why.weak_axe_off.diary", "Only big trees were left, and I am not allowed a better axe."),
            };
            case NEEDS_LEAD -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_lead.diary", "I had no lead to bring the animals over."),
            };
            case NEEDS_SWORD -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_sword.diary", "I had no sword to work with."),
            };
            case NO_RANCH -> new String[] {
                    Tr.s("screen.dynamicvillages.why.no_ranch.diary", "There was no Ranch to take animals from."),
            };
            case NO_BUTCHERY -> new String[] {
                    Tr.s("screen.dynamicvillages.why.no_butchery.diary", "There was no Butchery for me to work in."),
            };
            case NO_CHOPPING_BLOCK -> new String[] {
                    Tr.s("screen.dynamicvillages.why.no_chopping_block.diary", "The Butchery had no chopping block."),
            };
            case BUTCHERY_TOO_FAR -> new String[] {
                    Tr.s("screen.dynamicvillages.why.butchery_too_far.diary", "The Butchery was too far from the pens to walk the animals."),
            };
            case BUTCHERY_PAUSED_SURVIVED -> new String[] {
                    Tr.s("screen.dynamicvillages.why.butchery_paused_survived.diary", "The animals kept surviving my blows, so the Butchery rests until tomorrow."),
            };
            case BUTCHERY_PAUSED -> new String[] {
                    Tr.s("screen.dynamicvillages.why.butchery_paused.diary", "The animals kept getting stuck, so the Butchery rests until tomorrow."),
            };
            case STORAGE_FULL -> new String[] {
                    Tr.s("screen.dynamicvillages.why.storage_full.diary", "Every chest was full, so I kept my load."),
                    Tr.s("screen.dynamicvillages.why.storage_full.diary2", "No room in storage. My arms are getting tired of carrying this."),
            };
            case PACK_FULL -> new String[] {
                    Tr.s("screen.dynamicvillages.why.pack_full.diary", "My pack was full to the brim."),
            };
            case NEEDS_AXE -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_axe.diary", "I had no axe and could not find one."),
            };
            case NEEDS_PICKAXE -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_pickaxe.diary", "I had no pickaxe and could not find one."),
            };
            case NEEDS_HOE -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_hoe.diary", "I had no hoe and could not find one."),
            };
            case NEEDS_SHOVEL -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_shovel.diary", "I had no shovel and could not find one."),
            };
            case WORK_SWITCHED_OFF -> new String[] {
                    Tr.s("screen.dynamicvillages.why.work_switched_off.diary", "I was told to take the day off."),
                    Tr.s("screen.dynamicvillages.why.work_switched_off.diary2", "No work for me today, by order. I took it easy."),
            };
            case NO_WORKPLACE -> new String[] {
                    Tr.s("screen.dynamicvillages.why.no_workplace.diary", "I had no place to do my work."),
            };
            case WORK_UNREACHABLE -> new String[] {
                    Tr.s("screen.dynamicvillages.why.work_unreachable.diary", "My work was there, but I could not reach it."),
                    Tr.s("screen.dynamicvillages.why.work_unreachable.diary2", "I tried every way I knew and could not get to my work."),
            };
            case NO_FARMLAND -> new String[] {
                    Tr.s("screen.dynamicvillages.why.no_farmland.diary", "I found no farmland to work."),
            };
            case NEEDS_SEEDS -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_seeds.diary", "The farmland lay empty and I had no seeds."),
            };
            case CROPS_GROWING -> new String[] {
                    Tr.s("screen.dynamicvillages.why.crops_growing.diary", "The crops were still growing."),
            };
            case NEEDS_SHEARS -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_shears.diary", "I had no shears and could not find any."),
            };
            case TASK_SWITCHED_OFF -> new String[] {
                    Tr.s("screen.dynamicvillages.why.task_switched_off.diary", "There was work, but I was told to leave it be."),
            };
            case NEEDS_BONE_MEAL -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_bone_meal.diary", "I had no bone meal and found none."),
            };
            case WORK_TAKEN -> new String[] {
                    Tr.s("screen.dynamicvillages.why.work_taken.diary", "The others had all the work in hand, so I let them be."),
            };
            case MINE_PAUSED -> new String[] {
                    Tr.s("screen.dynamicvillages.why.mine_paused.diary", "The mines were closed, so I kept to the surface."),
                    Tr.s("screen.dynamicvillages.why.mine_paused.diary2", "No digging allowed today. My pickaxe had a rest."),
            };
            case MINE_DUG_OUT -> new String[] {
                    Tr.s("screen.dynamicvillages.why.mine_dug_out.diary", "I dug the mine right out. Not a stone left to take."),
                    Tr.s("screen.dynamicvillages.why.mine_dug_out.diary2", "Bare walls everywhere I looked. The mine is spent."),
            };
            case MINE_REGROWING -> new String[] {
                    Tr.s("screen.dynamicvillages.why.mine_regrowing.diary", "The druid is growing the rock back. I waited my turn."),
                    Tr.s("screen.dynamicvillages.why.mine_regrowing.diary2", "No rock yet. The druid says it will not be long."),
            };
            case NO_BUILD_ORDERS -> new String[] {
                    Tr.s("screen.dynamicvillages.why.no_build_orders.diary", "No plans on my desk today."),
                    Tr.s("screen.dynamicvillages.why.no_build_orders.diary2", "Nothing to build yet. My hammer is getting bored."),
            };
            case NO_INGREDIENTS -> new String[] {
                    Tr.s("screen.dynamicvillages.why.no_ingredients.diary", "The pantry was bare. Nothing to cook with."),
                    Tr.s("screen.dynamicvillages.why.no_ingredients.diary2", "Hungry mouths, and not a thing in the stores to cook."),
            };
            case NEEDS_BUCKET -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_bucket.diary", "The cows were ready, but I had no bucket for the milk."),
            };
            case NEEDS_ANIMAL_FEED -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_animal_feed.diary", "A pair was ready to breed, but I had nothing to feed them."),
                    Tr.s("screen.dynamicvillages.why.needs_animal_feed.diary2", "No wheat, no seeds, no carrots. The animals will have to wait."),
            };
            case RANCH_FULL -> new String[] {
                    Tr.s("screen.dynamicvillages.why.ranch_full.diary", "The pens are full. No room for little ones."),
                    Tr.s("screen.dynamicvillages.why.ranch_full.diary2", "Every pen is packed. I let the animals be."),
            };
            case NO_ENCHANTING_TABLE -> new String[] {
                    Tr.s("screen.dynamicvillages.why.no_enchanting_table.diary", "A library, but no enchanting table. I can't work like this."),
            };
            case STATION_BUSY -> new String[] {
                    Tr.s("screen.dynamicvillages.why.station_busy.diary", "Someone else was at my station, so I waited."),
                    Tr.s("screen.dynamicvillages.why.station_busy.diary2", "Every station was taken. I will go when one is free."),
            };
            case NEEDS_BOOKS -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_books.diary", "Not one blank book to write in."),
                    Tr.s("screen.dynamicvillages.why.needs_books.diary2", "I need books, or paper and leather to make them."),
            };
            case NEEDS_LAPIS -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_lapis.diary", "My lapis ran out before the book was done."),
                    Tr.s("screen.dynamicvillages.why.needs_lapis.diary2", "No lapis, no magic. I put my quill down."),
            };
            case NEEDS_BOOKSHELVES -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_bookshelves.diary", "The tools want stronger books than I can write yet."),
                    Tr.s("screen.dynamicvillages.why.needs_bookshelves.diary2", "More bookshelves would help me reach deeper magic."),
            };
            case DONE_FOR_TODAY -> new String[] {
                    Tr.s("screen.dynamicvillages.why.done_for_today.diary", "All my work for today is done."),
                    Tr.s("screen.dynamicvillages.why.done_for_today.diary2", "A full day's work behind me. Tomorrow, more."),
            };
            case ALL_WELL -> new String[] {
                    Tr.s("screen.dynamicvillages.why.all_well.diary", "Nothing needed doing. A quiet day."),
                    Tr.s("screen.dynamicvillages.why.all_well.diary2", "All was well, so I took my time."),
            };
            case NO_FREE_LECTERN -> new String[] {
                    Tr.s("screen.dynamicvillages.why.no_free_lectern.diary", "Every lectern had a teacher. None left for me."),
            };
            case NO_PUPILS -> new String[] {
                    Tr.s("screen.dynamicvillages.why.no_pupils.diary", "My lessons are ready. All I need is children."),
                    Tr.s("screen.dynamicvillages.why.no_pupils.diary2", "An empty classroom. A lesson needs somebody to listen."),
            };
            case WAITING_FOR_MERCHANT -> new String[] {
                    Tr.s("screen.dynamicvillages.why.waiting_for_merchant.diary", "No merchant to trade with right now. I kept the goods ready."),
                    Tr.s("screen.dynamicvillages.why.waiting_for_merchant.diary2", "No trader here right now. I'm ready when one comes."),
            };
            case NEEDS_BRUSH -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_brush.diary", "I have no brush, and there's none for me anywhere."),
            };
            case NEEDS_LADDERS -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_ladders.diary", "There's no ladder down into the pit. I'd need one to go on."),
            };
            case DIG_SITE_DUG_OUT -> new String[] {
                    Tr.s("screen.dynamicvillages.why.dig_site_dug_out.diary", "The pit is as deep as it goes. Nothing left to sift."),
            };
            case DIG_SITE_LADDER_BLOCKED -> new String[] {
                    Tr.s("screen.dynamicvillages.why.dig_site_ladder_blocked.diary", "I couldn't get onto my ladder. The spot beside it is no good any more."),
            };
            case DIG_SITE_REFILLING -> new String[] {
                    Tr.s("screen.dynamicvillages.why.dig_site_refilling.diary", "The pit has to fill up with earth first. That's druid's work."),
            };
            case NO_TREES_IN_AREA -> new String[] {
                    Tr.s("screen.dynamicvillages.why.no_trees_in_area.diary", "The trees I may cut are all gone. The others are not for my axe."),
                    Tr.s("screen.dynamicvillages.why.no_trees_in_area.diary2", "Good trees all round, but none inside the lines on the map."),
            };
            case NEEDS_IRON -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_iron.diary", "I have a golem in my head and no iron to build it with."),
                    Tr.s("screen.dynamicvillages.why.needs_iron.diary2", "I counted the iron. Not enough for even one leg and a half."),
            };
            case GOLEM_NEEDS_CASTER -> new String[] {
                    Tr.s("screen.dynamicvillages.why.golem_needs_caster.diary", "It is finished and it stands there like a statue. Which it is. I need somebody with magic."),
                    Tr.s("screen.dynamicvillages.why.golem_needs_caster.diary2", "I say good morning to the statue. One day it will answer, if somebody wakes it."),
            };
            case GOLEM_MEND_NEEDS_IRON -> new String[] {
                    Tr.s("screen.dynamicvillages.why.golem_mend_needs_iron.diary", "It sits there and looks at me. I have a hammer, a plan and no iron."),
            };
            case NEEDS_COPPER -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_copper.diary", "Nine ingots of copper, that is all I ask. It is only a small golem."),
            };
            case GOLEM_MEND_NEEDS_COPPER -> new String[] {
                    Tr.s("screen.dynamicvillages.why.golem_mend_needs_copper.diary", "The little one has a dent, and I have nothing to put on it."),
            };
            case GOLEM_NO_ROOM -> new String[] {
                    Tr.s("screen.dynamicvillages.why.golem_no_room.diary", "Somebody has to stand in front of the statue. There is no in front of the statue."),
            };
            case GOLEMS_ENOUGH -> new String[] {
                    Tr.s("screen.dynamicvillages.why.golems_enough.diary", "One more golem and I need a bigger notebook. This one has to wait."),
            };
            case GOLEM_NEEDS_MAGIC -> new String[] {
                    Tr.s("screen.dynamicvillages.why.golem_needs_magic.diary", "The statue is ready and the magic is out of stock. Nobody warned me about that in my training."),
            };
            case GOLEM_NEEDS_HELPER -> new String[] {
                    Tr.s("screen.dynamicvillages.why.golem_needs_helper.diary", "The statue is done, all but the one thing I can't do myself. I need a helping hand."),
            };
            case NEEDS_SNOW -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_snow.diary", "I need two blocks of snow from the Mage. They say it's an art. So is waiting."),
            };
            case SNOW_NEEDS_MAGIC -> new String[] {
                    Tr.s("screen.dynamicvillages.why.snow_needs_magic.diary", "Snow costs magic, magic costs stones, and we have no stones. Pebbles don't count."),
            };
            case NEEDS_MATERIALS -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_materials.diary", "Plenty to make, and nothing to make it from."),
            };
            case ORDER_WAITS -> new String[] {
                    Tr.s("screen.dynamicvillages.why.order_waits.diary", "There's an order on the wall I can't fill yet. It looks at me."),
            };
            case BUILD_NEEDS_BLOCKS -> new String[] {
                    Tr.s("screen.dynamicvillages.why.build_needs_blocks.diary", "The build stands still. The blocks for it aren't there."),
                    Tr.s("screen.dynamicvillages.why.build_needs_blocks.diary2", "No blocks, no walls. A builder can't build with good wishes."),
                    Tr.s("screen.dynamicvillages.why.build_needs_blocks.diary3", "I counted what the site still needs. Twice. Storage doesn't have it."),
            };
            case BUILD_IN_THE_WAY -> new String[] {
                    Tr.s("screen.dynamicvillages.why.build_in_the_way.diary", "Something stands right where I have to build, and it isn't mine to move."),
                    Tr.s("screen.dynamicvillages.why.build_in_the_way.diary2", "I could go on building, if somebody's things weren't in the way."),
            };
            case BUILD_PAUSED -> new String[] {
                    Tr.s("screen.dynamicvillages.why.build_paused.diary", "My build is on hold. My hammer keeps asking about it."),
                    Tr.s("screen.dynamicvillages.why.build_paused.diary2", "The plans are rolled up for now. They'll keep."),
            };
            case BUILD_NO_STORAGE -> new String[] {
                    Tr.s("screen.dynamicvillages.why.build_no_storage.diary", "My pack is full to the top, and this village has no storage room to empty it into."),
                    Tr.s("screen.dynamicvillages.why.build_no_storage.diary2", "I carry half a quarry on my back. A storage room would be a fine thing."),
            };
            case BUILD_NO_FILE -> new String[] {
                    Tr.s("screen.dynamicvillages.why.build_no_file.diary", "I unrolled the plan for my build and could not make out a single line of it."),
            };
            case BUILD_FAR -> new String[] {
                    Tr.s("screen.dynamicvillages.why.build_far.diary", "Half of my site lies too far off today. It has to wait for me."),
            };
            case BUILD_LATER -> new String[] {
                    Tr.s("screen.dynamicvillages.why.build_later.diary", "A few blocks would not go where they belong. I'll try them again."),
            };
            case GOLEM_UPGRADE_WAITS -> new String[] {
                    Tr.s("screen.dynamicvillages.why.golem_upgrade_waits.diary", "The drawing for the golem's new part hangs on the wall. We are not all there yet, it and I."),
            };
            case SNOW_NEEDS_MAGE -> new String[] {
                    Tr.s("screen.dynamicvillages.why.snow_needs_mage.diary", "A snow golem would be lovely. For that we'd need a Mage."),
            };
            case GOLEM_PLINTH_TAKEN -> new String[] {
                    Tr.s("screen.dynamicvillages.why.golem_plinth_taken.diary", "Somebody left a block right where my golem goes. I walked round it twice. It is still there."),
                    Tr.s("screen.dynamicvillages.why.golem_plinth_taken.diary2", "I can't build a golem round somebody else's block. I did think about it."),
            };
            case GOLEM_NO_WAY_OUT -> new String[] {
                    Tr.s("screen.dynamicvillages.why.golem_no_way_out.diary", "A golem won't fit through that door. I'm not starting something that can't come out."),
                    Tr.s("screen.dynamicvillages.why.golem_no_way_out.diary2", "I could make a golem in here. It would have to like it in here."),
            };
            case NEEDS_PUMPKIN -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_pumpkin.diary", "All that iron and no pumpkin. A golem without a head is only a heap."),
                    Tr.s("screen.dynamicvillages.why.needs_pumpkin.diary2", "I need a pumpkin. One with a kind face, if I may choose."),
            };
            case DIG_SITE_FULL -> new String[] {
                    Tr.s("screen.dynamicvillages.why.dig_site_full.diary", "Every spot at the dig was taken. No room for my brush."),
            };
            case NEEDS_FUEL -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_fuel.diary", "Plenty to cook, and nothing to light the stove with."),
                    Tr.s("screen.dynamicvillages.why.needs_fuel.diary2", "A cold stove all day. I need coal or logs."),
            };
            case NO_COOK_STOVE -> new String[] {
                    Tr.s("screen.dynamicvillages.why.no_cook_stove.diary", "No fire to cook on. A campfire would do."),
            };
            case PLAYERS_FOOD -> new String[] {
                    Tr.s("screen.dynamicvillages.why.players_food.diary", "There is food in the stores, but it is not mine to cook."),
            };
        };
    }

    // ------------------------------------------------------------------------------------
    // The farmer's own words
    // ------------------------------------------------------------------------------------

    private static String farmerTitle(WorkReason reason) {
        return switch (reason) {
            case NEEDS_AXE -> Tr.s("screen.dynamicvillages.why.needs_axe.farmer", "Needs an axe for melons");
            case NEEDS_SHEARS -> Tr.s("screen.dynamicvillages.why.needs_shears.farmer", "Needs shears for berries");
            case NEEDS_HOE -> Tr.s("screen.dynamicvillages.why.needs_hoe.farmer", "Needs a hoe to till");
            case WORK_UNREACHABLE -> Tr.s("screen.dynamicvillages.why.work_unreachable.farmer", "Can't reach the field");
            case WORK_TAKEN -> Tr.s("screen.dynamicvillages.why.work_taken.farmer", "Other farmers have it");
            default -> null;
        };
    }

    private static List<Component> farmerFix(WorkReason reason) {
        return switch (reason) {
            case NEEDS_AXE -> Tr.lines("screen.dynamicvillages.why.needs_axe.farmer.fix",
                    "Ripe melons or pumpkins wait, and only\nan axe cuts them. Put an axe in a\nstorage room. It can make one too, but\nonly from village wood.");
            case NEEDS_SHEARS -> Tr.lines("screen.dynamicvillages.why.needs_shears.farmer.fix",
                    "Ripe berries or glow berries wait,\nand only shears pick them. Put\nshears in a storage room, and\ncheck its Settings page.");
            case NEEDS_HOE -> Tr.lines("screen.dynamicvillages.why.needs_hoe.farmer.fix",
                    "Bare soil waits to be tilled and it has\nseeds, but no hoe. Put a hoe in a\nstorage room. It can make one too, but\nonly from village wood.");
            case WORK_UNREACHABLE -> Tr.lines("screen.dynamicvillages.why.work_unreachable.farmer.fix",
                    "Its field has work, but there is\nno spot it can stand by. Open a\ngate or a path into the field.\nIt looks again every minute.");
            case WORK_TAKEN -> Tr.lines("screen.dynamicvillages.why.work_taken.farmer.fix",
                    "All is well. Other farmers are\nworking every ripe crop. More\nfields would give it work too.");
            case TASK_SWITCHED_OFF -> Tr.lines("screen.dynamicvillages.why.task_switched_off.farmer.fix",
                    "Ripe crops wait but Harvesting is\noff, or empty farmland waits but\nPlanting is off. Both are on its\nSettings page.");
            default -> null;
        };
    }

    private static String[] farmerDiary(WorkReason reason) {
        return switch (reason) {
            case NEEDS_AXE -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_axe.farmer.diary", "The melons were ripe, but I had no axe to cut them."),
                    Tr.s("screen.dynamicvillages.why.needs_axe.farmer.diary2", "Pumpkins sat waiting in the field. I need an axe for those."),
            };
            case NEEDS_SHEARS -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_shears.farmer.diary", "The berries were ripe, but I had no shears to pick them."),
                    Tr.s("screen.dynamicvillages.why.needs_shears.farmer.diary2", "Berries going to waste on the bush. If only I had shears."),
            };
            case NEEDS_HOE -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_hoe.farmer.diary", "I had seeds and good soil, but no hoe to till it."),
            };
            case NEEDS_SEEDS -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_seeds.farmer.diary", "The farmland lay bare and I had not a seed to sow."),
                    Tr.s("screen.dynamicvillages.why.needs_seeds.farmer.diary2", "Empty rows and empty pockets. I need seeds."),
            };
            case NO_FARMLAND -> new String[] {
                    Tr.s("screen.dynamicvillages.why.no_farmland.farmer.diary", "A farmer with no field. I walked about and found no farmland."),
            };
            case CROPS_GROWING -> new String[] {
                    Tr.s("screen.dynamicvillages.why.crops_growing.farmer.diary", "The fields are sown. Now we wait for them to grow."),
                    Tr.s("screen.dynamicvillages.why.crops_growing.farmer.diary2", "Everything's planted. Now it's up to the crops."),
                    Tr.s("screen.dynamicvillages.why.crops_growing.farmer.diary3", "Nothing ripe yet. The field needs a little more sun."),
            };
            case WORK_UNREACHABLE -> new String[] {
                    Tr.s("screen.dynamicvillages.why.work_unreachable.farmer.diary", "I could see the crops, but I found no way into the field."),
                    Tr.s("screen.dynamicvillages.why.work_unreachable.farmer.diary2", "The field is shut tight. I will try again in a while."),
            };
            case WORK_TAKEN -> new String[] {
                    Tr.s("screen.dynamicvillages.why.work_taken.farmer.diary", "The other farmers had every crop in hand, so I let them be."),
            };
            case TASK_SWITCHED_OFF -> new String[] {
                    Tr.s("screen.dynamicvillages.why.task_switched_off.farmer.diary", "There was field work, but I was told to leave it."),
            };
            case NEEDS_BONE_MEAL -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_bone_meal.farmer.diary", "The crops could use a boost, but I had no bone meal."),
            };
            case OFF_DUTY -> new String[] {
                    Tr.s("screen.dynamicvillages.why.off_duty.farmer.diary", "I put the hoe down for the day."),
                    Tr.s("screen.dynamicvillages.why.off_duty.farmer.diary2", "Done in the field. Mud on my boots and a good day behind me."),
            };
            case STORAGE_FULL -> new String[] {
                    Tr.s("screen.dynamicvillages.why.storage_full.farmer.diary", "My arms were full of harvest and every chest was full."),
            };
            default -> null;
        };
    }

    // ------------------------------------------------------------------------------------
    // The lumberjack's own words
    // ------------------------------------------------------------------------------------

    private static String lumberjackTitle(WorkReason reason) {
        return switch (reason) {
            case NEEDS_AXE -> Tr.s("screen.dynamicvillages.why.needs_axe.lumberjack", "Needs an axe to chop");
            case WORK_UNREACHABLE -> Tr.s("screen.dynamicvillages.why.work_unreachable.lumberjack", "Can't reach the trees");
            default -> null;
        };
    }

    private static List<Component> lumberjackFix(WorkReason reason) {
        return switch (reason) {
            case NEEDS_AXE -> Tr.lines("screen.dynamicvillages.why.needs_axe.lumberjack.fix",
                    "It has no axe to chop with. Put an axe\nin a storage room. It can make one too,\nbut only from village wood.");
            case WORK_UNREACHABLE -> Tr.lines("screen.dynamicvillages.why.work_unreachable.lumberjack.fix",
                    "There are trees, but it can't\nwalk to any of them. Look for a\nwall, water or a fence in\nthe way.");
            default -> null;
        };
    }

    private static String[] lumberjackDiary(WorkReason reason) {
        return switch (reason) {
            case NEEDS_AXE -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_axe.lumberjack.diary", "A lumberjack with no axe. I could only look at the trees."),
            };
            case NO_TREES -> new String[] {
                    Tr.s("screen.dynamicvillages.why.no_trees.lumberjack.diary", "Not a tree left standing in reach."),
                    Tr.s("screen.dynamicvillages.why.no_trees.lumberjack.diary2", "I walked the woods and found only stumps."),
            };
            case WORK_UNREACHABLE -> new String[] {
                    Tr.s("screen.dynamicvillages.why.work_unreachable.lumberjack.diary", "I could see good trees, but I found no way to them."),
            };
            case STORAGE_FULL -> new String[] {
                    Tr.s("screen.dynamicvillages.why.storage_full.lumberjack.diary", "Logs piled high in my arms and nowhere to put them."),
            };
            case OFF_DUTY -> new String[] {
                    Tr.s("screen.dynamicvillages.why.off_duty.lumberjack.diary", "I hung up my axe for the day."),
                    Tr.s("screen.dynamicvillages.why.off_duty.lumberjack.diary2", "Sawdust in my hair and a sore back. Work is done."),
            };
            default -> null;
        };
    }

    // ------------------------------------------------------------------------------------
    // The butcher's own words (its reasons are its own already; only the diary differs)
    // ------------------------------------------------------------------------------------

    private static String[] butcherDiary(WorkReason reason) {
        return switch (reason) {
            case OFF_DUTY -> new String[] {
                    Tr.s("screen.dynamicvillages.why.off_duty.butcher.diary", "I cleaned my knives and closed up for the day."),
            };
            case NEEDS_LEAD -> new String[] {
                    Tr.s("screen.dynamicvillages.why.needs_lead.butcher.diary", "The animals will not follow me without a lead."),
            };
            default -> null;
        };
    }
}
