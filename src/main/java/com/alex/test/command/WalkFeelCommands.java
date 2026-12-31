package com.alex.test.command;

import com.alex.test.village.WalkFeel;
import com.alex.test.village.nav.StepPrice;
import com.alex.test.village.villagers.cartographer.CartographerSwitch;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * {@code /villager walkfeel}: turns each walking change of 2026-10-15 on or
 * off in game, so one that makes walking worse can be ruled out without a
 * rebuild. Not saved; a restart turns them all back on. The drawing-only
 * body turn is on the client's {@code /walkfeel}.
 *
 * <p>The old walker's switches (backward, routestart, airgap, stuckcheck,
 * cornertile, stephop, levelleg, lipstep, follower) went with it on 2026-10-18.
 *
 * <pre>
 *   /villager walkfeel                       which are on
 *   /villager walkfeel spylog on|off         the [WalkBack] lines in the log
 *   /villager walkfeel ease on|off           gentle start, slower sharp turns, slowing to a stop
 *   /villager walkfeel handover on|off       defenders keep running while a new chase route is planned
 *   /villager walkfeel guardspot on|off      guards strike from their own side, keep their spot
 *   /villager walkfeel guardmargin on|off    guards keep running straight at a mob a little longer
 *   /villager walkfeel ladderlog on|off      the [LadderLeg] lines in the log
 *   /villager walkfeel laddercross on|off    crossing a ladder sideways keeps the villager's height
 *   /villager walkfeel ladderside on|off     a step to the ladder beside it keeps the villager's height
 *   /villager walkfeel ladderlanding on|off  stepping off a ladder onto a bottom slab counts as arrived
 *   /villager walkfeel ladderperch on|off    a villager stood on a ladder's top is nudged off it
 *   /villager walkfeel ladderchain on|off    a ladder's top onto the floor-standing ladder beside it, a block up: climbs out first, then steps across
 *   /villager walkfeel ladderledge on|off    a ladder standing on a block one up from the floor beside it is jumped onto and walked off
 *   /villager walkfeel ladderslab on|off     a ladder standing on a bottom slab is reached and climbed from the slab
 *   /villager walkfeel ladderblame on|off    two ladder stucks in a row on one ladder step: that step marked failed for 10 min
 *   /villager walkfeel ladderface on|off     a climbing villager faces the ladder instead of spinning round
 *   /villager walkfeel ladderpace on|off     up a ladder at a player's pace; off: nearly twice that, as before
 *   /villager walkfeel ladderhold on|off     talked to on a ladder it stays where it is; off: it slides down meanwhile
 *   /villager walkfeel laddertop on|off      steps off the top a hair early; off: it could hang just under the floor
 *   /villager walkfeel ladderslide on|off    a villager nobody steers slides down a ladder; off: it drops
 *   /villager walkfeel stuckdetailed on|off  a second stuck on a smoothed route re-plans step by step
 *   /villager walkfeel produce on|off        no stepping up onto melons and pumpkins (needs a map rebuild)
 *   /villager walkfeel stickysteps on|off    a step that fails three times stays failed for the session
 *   /villager walkfeel bumplearn on|off      a block in the way the map missed: step marked failed / column kept off the line
 *   /villager walkfeel stuckloop on|off      three stucks on one tile in 30 s: step marked failed, rescues at most every 30 s
 *   /villager walkfeel cornerround on|off    the route follower curves through level corners with room
 *   /villager walkfeel vanillaclimb on|off   a walking villager climbs a full block at Minecraft's pace (off: quick hop)
 *   /villager walkfeel roadpace on|off       villagers walk 15% faster on the village's roads (off: normal pace)
 *   /villager walkfeel roadchoice on|off     villagers at a walk choose roads and stay on them round bends (off: planned as if there were none)
 *   /villager walkfeel roadcost <n>          price of a road tile, tenths of a tile (9; 10 = as any ground, 5 at least)
 *   /villager walkfeel roadlater <n>         how much later a road may bring them than the way across the ground, percent (10)
 *   /villager walkfeel wakespot on|off       a villager that stands up boxed in beside its bed goes back to the tile it lay down from
 *   /villager walkfeel wakecell on|off       the wake spot judges the villager's own tile; no tile there = boxed in (off: nearest tile)
 *   /villager walkfeel wakebedside on|off    no lie-down tile saved: a boxed-in waker goes beside its bed (off: Minecraft's spot)
 *   /villager walkfeel rescuenowall on|off   the trapped rescue only moves to a tile the map joins by its own steps, never through a wall (off: nearest)
 *   /villager walkfeel trapnotile on|off     a villager on a spot with no map tile can be rescued as trapped (off: log line only)
 *   /villager walkfeel tiebreak on|off       the route planner takes equal tiles nearest the goal first (off: the old order)
 *   /villager walkfeel climbcost on|off      routes priced by walking time: stairs beat blocks up and down (off: old 2/1 prices)
 *   /villager walkfeel airstart on|off       a walk asked for in mid-jump starts from the tile under the villager (off: the mid-air cell)
 *   /villager walkfeel jumpcost <n>          extra for a full-block climb, tenths of a tile (15)
 *   /villager walkfeel dropcost <n>          extra per block dropped off a ledge, tenths of a tile (15)
 *   /villager walkfeel travelgiveup on|off   a traveller's map walk gives up after 3 stucks (off: re-plans after every stuck)
 *   /villager walkfeel raidcampin on|off     raid camps go on ground the village map joins to a door when one is found (off: flat ground anywhere)
 *   /villager walkfeel raidjoinrules on|off  camp spots and ways out of water must join the village by raider rules, no ladders or ranch gates (off: villager rules)
 *   /villager walkfeel raidwayin on|off      raids come only from ground raiders can walk in from, at the edge of the simulation distance (off: random spots near the village)
 *   /villager walkfeel irondoors on|off      villagers never work iron doors and route through one only while open (off: opened like wood)
 *   /villager walkfeel tables on|off         routes walk round tables, counters and benches when they can (off: climbed like any block)
 *   /villager walkfeel warlordturn on|off    the Warlord's walking turns gently and slows while coming round (off: Minecraft's 90 a tick)
 *   /villager walkfeel warlordturndeg <n>    its most turn a tick while walking, degrees (20; 5 to 90)
 *   /villager walkfeel frozenground on|off   a walk on ground outside simulation distance waits instead of counting as stuck
 *   /villager walkfeel newtree on|off        a grown tree reaches the map in ~1 s and its druid waits for that (off: 10 s wait, no pause)
 *   /villager walkfeel doorfloor on|off      lines up only for a door on its own floor, 3 tiles ahead at most (off: any by flat distance)
 *   /villager walkfeel doorlane on|off       a door counts as passed only with the body in its lane (off: past its middle alone)
 *   /villager walkfeel playerflee on|off     a villager hit by a player in a building leaves it for another (off: stays, hit ignored)
 *   /villager walkfeel treeplain on|off      stripped logs and bark blocks are never part of a tree (off: counted as its wood)
 *   /villager walkfeel treepiles on|off      a log pile beside a tree is never taken into it (off: only the bottom row lies)
 *   /villager walkfeel treemarks on|off      logs with planks, glass, torches, stripped logs or placed leaves on or under them are builds (off: not looked at)
 *   /villager walkfeel treecrown on|off      a tree needs a trunk on natural ground and its own leaves round a top (off: any leaves within 2)
 *   /villager walkfeel treesplit on|off      OFF at start: touching trees and builds are shared out, one tree per trunk; a build resting on it keeps it (off: one group, one tree)
 *   /villager walkfeel tree2x2 on|off        a big 2x2 trunk is found at the base's own layer (off: only at the group's lowest layer)
 *   /villager walkfeel treekeep on|off       a tree stays on the village list until it falls (off: off the list at the first swing)
 *   /villager walkfeel treeresume on|off     a chop stopped by an emergency is resumed with its swings kept (off: tree and swings let go)
 *   /villager walkfeel growfoot on|off       a grown sapling is found from its own column, leaves are not ground (off: first log from the west/north corner)
 *   /villager walkfeel treeoneclaim on|off   a tree sharing logs with one another lumberjack holds is left alone (off: each base reserved on its own)
 *   /villager walkfeel growretry on|off      a grown tree partly in an unloaded chunk is tried again for 5 minutes (off: waits for the next village scan)
 *   /villager walkfeel replantall on|off     felling touching trees replants every trunk of them (off: only the felled base's spot)
 *   /villager walkfeel treefinish on|off     a chop stopped after the fall takes the rest of the logs down at once (off: left hanging)
 *   /villager walkfeel treesoil on|off       a trunk must stand on soil (tag tree_soil); stone, sand... under it leave it standing
 *   /villager walkfeel chopcheck on|off      the tree is judged again on arrival and when the ground under its trunk changes mid-chop
 *   /villager walkfeel treeleaves on|off     a felled tree takes only the leaves its logs are nearest (off: every leaf of its kind within 2)
 *   /villager walkfeel leafcap on|off        over 1024 leaves: the 1024 nearest fall, the tree is still cut (off: never cut)
 * </pre>
 */
public final class WalkFeelCommands {

    private WalkFeelCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> commandTree() {
        return Commands.literal("walkfeel")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> report(ctx.getSource()))
                .then(toggle("spylog", on -> WalkFeel.spyLog = on))
                .then(toggle("ease", on -> WalkFeel.ease = on))
                .then(toggle("handover", on -> WalkFeel.chaseHandover = on))
                .then(toggle("guardspot", on -> WalkFeel.steadySpot = on))
                .then(toggle("guardmargin", on -> WalkFeel.chaseMargin = on))
                .then(toggle("ladderlog", on -> WalkFeel.ladderLog = on))
                .then(toggle("laddercross", on -> WalkFeel.ladderCross = on))
                .then(toggle("ladderside", on -> WalkFeel.ladderSide = on))
                .then(toggle("ladderlanding", on -> WalkFeel.ladderLanding = on))
                .then(toggle("ladderperch", on -> WalkFeel.ladderPerch = on))
                .then(toggle("ladderchain", on -> WalkFeel.ladderChain = on))
                .then(toggle("ladderledge", on -> WalkFeel.ladderLedge = on))
                .then(toggle("hatches", on -> WalkFeel.hatches = on))
                .then(toggle("ladderslab", on -> WalkFeel.ladderSlab = on))
                .then(toggle("ladderblame", on -> WalkFeel.ladderBlame = on))
                .then(toggle("ladderface", on -> WalkFeel.ladderFace = on))
                .then(toggle("ladderpace", on -> WalkFeel.ladderPace = on))
                .then(toggle("ladderhold", on -> WalkFeel.ladderHold = on))
                .then(toggle("laddertop", on -> WalkFeel.ladderTop = on))
                .then(toggle("ladderslide", on -> WalkFeel.ladderSlide = on))
                .then(toggle("stuckdetailed", on -> WalkFeel.stuckDetailed = on))
                .then(toggle("produce", on -> WalkFeel.noProduceStep = on))
                .then(toggle("stickysteps", on -> WalkFeel.stickySteps = on))
                .then(toggle("bumplearn", on -> WalkFeel.bumpLearn = on))
                .then(toggle("stuckloop", on -> WalkFeel.stuckLoop = on))
                .then(toggle("cornerround", on -> WalkFeel.cornerRound = on))
                .then(toggle("aside", on -> WalkFeel.aside = on))
                .then(toggle("standback", on -> WalkFeel.standBack = on))
                .then(toggle("passby", on -> WalkFeel.passBy = on))
                .then(toggle("vanillaclimb", on -> WalkFeel.vanillaClimb = on))
                .then(toggle("roadpace", on -> WalkFeel.roadPace = on).requires(source -> CartographerSwitch.ON))
                .then(toggle("roadchoice", on -> WalkFeel.roadChoice = on).requires(source -> CartographerSwitch.ON))
                .then(toggle("travelgiveup", on -> WalkFeel.travelGiveUp = on))
                .then(toggle("golemchase", on -> WalkFeel.golemChase = on))
                .then(toggle("golemborder", on -> WalkFeel.golemBorder = on))
                .then(toggle("ancientgolem", on -> WalkFeel.ancientGolem = on))
                .then(toggle("golemlogs", on -> WalkFeel.golemLogs = on))
                .then(toggle("golemday", on -> WalkFeel.golemDay = on))
                .then(toggle("golemlunch", on -> WalkFeel.golemLunch = on))
                .then(toggle("golemcollect", on -> WalkFeel.golemCollect = on))
                .then(toggle("golemfire", on -> WalkFeel.golemFire = on))
                .then(toggle("golemrescue", on -> WalkFeel.golemRescue = on))
                .then(toggle("raidcampin", on -> WalkFeel.raidCampIn = on))
                .then(toggle("raidjoinrules", on -> WalkFeel.raidJoinRules = on))
                .then(toggle("raidwayin", on -> WalkFeel.raidWayIn = on))
                .then(toggle("irondoors", on -> WalkFeel.ironDoors = on))
                .then(toggle("tables", on -> WalkFeel.tables = on))
                .then(toggle("warlordturn", on -> WalkFeel.warlordTurn = on))
                .then(Commands.literal("warlordturndeg")
                        .then(Commands.argument("degrees", IntegerArgumentType.integer(5, 90)).executes(ctx -> {
                            WalkFeel.warlordTurnDegrees = IntegerArgumentType.getInteger(ctx, "degrees");
                            return report(ctx.getSource());
                        })))
                .then(toggle("frozenground", on -> WalkFeel.frozenGround = on))
                .then(toggle("newtree", on -> WalkFeel.newTree = on))
                .then(toggle("doorfloor", on -> WalkFeel.doorFloor = on))
                .then(toggle("doorlane", on -> WalkFeel.doorLane = on))
                .then(toggle("playerflee", on -> WalkFeel.playerFlee = on))
                .then(toggle("treeplain", on -> WalkFeel.treePlain = on))
                .then(toggle("treepiles", on -> WalkFeel.treePiles = on))
                .then(toggle("treemarks", on -> WalkFeel.treeMarks = on))
                .then(toggle("treecrown", on -> WalkFeel.treeCrown = on))
                .then(toggle("treesplit", on -> WalkFeel.treeSplit = on))
                .then(toggle("tree2x2", on -> WalkFeel.tree2x2 = on))
                .then(toggle("treekeep", on -> WalkFeel.treeKeep = on))
                .then(toggle("treeresume", on -> WalkFeel.treeResume = on))
                .then(toggle("growfoot", on -> WalkFeel.growFoot = on))
                .then(toggle("treeoneclaim", on -> WalkFeel.treeOneClaim = on))
                .then(toggle("growretry", on -> WalkFeel.growRetry = on))
                .then(toggle("replantall", on -> WalkFeel.replantAll = on))
                .then(toggle("treefinish", on -> WalkFeel.treeFinish = on))
                .then(toggle("treesoil", on -> WalkFeel.treeSoil = on))
                .then(toggle("chopcheck", on -> WalkFeel.chopCheck = on))
                .then(toggle("treeleaves", on -> WalkFeel.treeLeaves = on))
                .then(toggle("leafcap", on -> WalkFeel.leafCap = on))
                .then(toggle("copyland", on -> WalkFeel.copyLand = on))
                .then(toggle("copysoil", on -> WalkFeel.copySoil = on))
                .then(toggle("copytrust", on -> WalkFeel.copyTrust = on))
                .then(toggle("copylogs", on -> WalkFeel.copyLogs = on))
                .then(toggle("copymemory", on -> WalkFeel.copyMemory = on))
                .then(toggle("copylookalikes", on -> WalkFeel.copyLookalikes = on))
                .then(toggle("copyfooting", on -> WalkFeel.copyFooting = on))
                .then(toggle("buildlive", on -> WalkFeel.buildLive = on))
                .then(toggle("buildpairs", on -> WalkFeel.buildPairs = on))
                .then(toggle("buildpair", on -> WalkFeel.buildPair = on))
                .then(toggle("buildapart", on -> WalkFeel.buildApart = on))
                .then(toggle("builderrandstop", on -> WalkFeel.buildErrandStop = on))
                .then(toggle("buildoffstop", on -> WalkFeel.buildOffStop = on))
                .then(toggle("buildsafedata", on -> WalkFeel.buildSafeData = on))
                .then(toggle("builddirtgrass", on -> WalkFeel.buildDirtGrass = on))
                .then(toggle("buildstripmore", on -> WalkFeel.buildStripMore = on))
                .then(toggle("buildunloaded", on -> WalkFeel.buildUnloaded = on))
                .then(toggle("buildmoves", on -> WalkFeel.buildMoves = on))
                .then(toggle("buildclose", on -> WalkFeel.buildClose = on))
                .then(toggle("buildfar", on -> WalkFeel.buildFar = on))
                .then(toggle("buildstretch", on -> WalkFeel.buildStretch = on))
                .then(toggle("buildfree", on -> WalkFeel.buildFree = on))
                .then(toggle("buildground", on -> WalkFeel.buildGround = on))
                .then(toggle("buildgaps", on -> WalkFeel.buildGaps = on))
                .then(toggle("buildnudge", on -> WalkFeel.buildNudge = on))
                .then(toggle("wakespot", on -> WalkFeel.wakeSpot = on))
                .then(toggle("wakecell", on -> WalkFeel.wakeCell = on))
                .then(toggle("wakebedside", on -> WalkFeel.wakeBedside = on))
                .then(toggle("rescuenowall", on -> WalkFeel.rescueNoWall = on))
                .then(toggle("trapnotile", on -> WalkFeel.trapNoTile = on))
                .then(toggle("tiebreak", on -> WalkFeel.tieBreak = on))
                .then(toggle("climbcost", on -> WalkFeel.climbCost = on))
                .then(toggle("airstart", on -> WalkFeel.airStart = on))
                .then(price("jumpcost", n -> StepPrice.climbExtra = n))
                .then(price("dropcost", n -> StepPrice.dropExtraPerBlock = n))
                .then(price("roadcost", n -> StepPrice.road = Math.max(StepPrice.ROAD_LEAST, Math.min(StepPrice.FLAT, n)))
                        .requires(source -> CartographerSwitch.ON))
                .then(price("roadlater", n -> StepPrice.roadLater = n).requires(source -> CartographerSwitch.ON));
    }

    /** A live route price in tenths of a level tile (0 to 200); planned routes use it from the next search. */
    private static LiteralArgumentBuilder<CommandSourceStack> price(String name, IntConsumer set) {
        return Commands.literal(name)
                .then(Commands.argument("tenths", IntegerArgumentType.integer(0, 200)).executes(ctx -> {
                    set.accept(IntegerArgumentType.getInteger(ctx, "tenths"));
                    return report(ctx.getSource());
                }));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> toggle(String name, Consumer<Boolean> set) {
        return Commands.literal(name)
                .then(Commands.literal("on").executes(ctx -> {
                    set.accept(true);
                    return report(ctx.getSource());
                }))
                .then(Commands.literal("off").executes(ctx -> {
                    set.accept(false);
                    return report(ctx.getSource());
                }));
    }

    private static int report(CommandSourceStack source) {
        source.sendSuccess(() -> Component.literal("Walking: "
                + "spylog " + onOff(WalkFeel.spyLog)
                + ", ease " + onOff(WalkFeel.ease)
                + ", handover " + onOff(WalkFeel.chaseHandover)
                + ", guardspot " + onOff(WalkFeel.steadySpot)
                + ", guardmargin " + onOff(WalkFeel.chaseMargin)
                + ", ladderlog " + onOff(WalkFeel.ladderLog)
                + ", laddercross " + onOff(WalkFeel.ladderCross)
                + ", ladderside " + onOff(WalkFeel.ladderSide)
                + ", ladderlanding " + onOff(WalkFeel.ladderLanding)
                + ", ladderperch " + onOff(WalkFeel.ladderPerch)
                + ", ladderchain " + onOff(WalkFeel.ladderChain)
                + ", ladderledge " + onOff(WalkFeel.ladderLedge)
                + ", hatches " + onOff(WalkFeel.hatches)
                + ", ladderslab " + onOff(WalkFeel.ladderSlab)
                + ", ladderblame " + onOff(WalkFeel.ladderBlame)
                + ", ladderface " + onOff(WalkFeel.ladderFace)
                + ", ladderpace " + onOff(WalkFeel.ladderPace)
                + ", ladderhold " + onOff(WalkFeel.ladderHold)
                + ", laddertop " + onOff(WalkFeel.ladderTop)
                + ", ladderslide " + onOff(WalkFeel.ladderSlide)
                + ", stuckdetailed " + onOff(WalkFeel.stuckDetailed)
                + ", produce " + onOff(WalkFeel.noProduceStep)
                + ", stickysteps " + onOff(WalkFeel.stickySteps)
                + ", bumplearn " + onOff(WalkFeel.bumpLearn)
                + ", stuckloop " + onOff(WalkFeel.stuckLoop)
                + ", cornerround " + onOff(WalkFeel.cornerRound)
                + ", aside " + onOff(WalkFeel.aside)
                + ", standback " + onOff(WalkFeel.standBack)
                + ", passby " + onOff(WalkFeel.passBy)
                + ", vanillaclimb " + onOff(WalkFeel.vanillaClimb)
                + (!CartographerSwitch.ON ? "" : ", roadpace " + onOff(WalkFeel.roadPace)
                + ", roadchoice " + onOff(WalkFeel.roadChoice) + " (roadcost " + StepPrice.road + " tenths of a tile, roadlater "
                + StepPrice.roadLater + " percent)")
                + ", wakespot " + onOff(WalkFeel.wakeSpot)
                + ", wakecell " + onOff(WalkFeel.wakeCell)
                + ", wakebedside " + onOff(WalkFeel.wakeBedside)
                + ", rescuenowall " + onOff(WalkFeel.rescueNoWall)
                + ", trapnotile " + onOff(WalkFeel.trapNoTile)
                + ", tiebreak " + onOff(WalkFeel.tieBreak)
                + ", airstart " + onOff(WalkFeel.airStart)
                + ", climbcost " + onOff(WalkFeel.climbCost)
                + " (jumpcost " + StepPrice.climbExtra + ", dropcost " + StepPrice.dropExtraPerBlock
                + " tenths of a tile)"
                + ", travelgiveup " + onOff(WalkFeel.travelGiveUp)
                + ", golemchase " + onOff(WalkFeel.golemChase)
                + ", golemborder " + onOff(WalkFeel.golemBorder)
                + ", ancientgolem " + onOff(WalkFeel.ancientGolem)
                + ", golemlogs " + onOff(WalkFeel.golemLogs)
                + ", golemday " + onOff(WalkFeel.golemDay)
                + ", golemlunch " + onOff(WalkFeel.golemLunch)
                + ", golemcollect " + onOff(WalkFeel.golemCollect)
                + ", golemfire " + onOff(WalkFeel.golemFire)
                + ", golemrescue " + onOff(WalkFeel.golemRescue)
                + ", raidcampin " + onOff(WalkFeel.raidCampIn)
                + ", raidjoinrules " + onOff(WalkFeel.raidJoinRules)
                + ", raidwayin " + onOff(WalkFeel.raidWayIn)
                + ", irondoors " + onOff(WalkFeel.ironDoors)
                + ", tables " + onOff(WalkFeel.tables)
                + ", warlordturn " + onOff(WalkFeel.warlordTurn) + " (" + WalkFeel.warlordTurnDegrees + " a tick)"
                + ", frozenground " + onOff(WalkFeel.frozenGround)
                + ", newtree " + onOff(WalkFeel.newTree)
                + ", doorfloor " + onOff(WalkFeel.doorFloor)
                + ", doorlane " + onOff(WalkFeel.doorLane)
                + ", playerflee " + onOff(WalkFeel.playerFlee)
                + ", treeplain " + onOff(WalkFeel.treePlain)
                + ", treepiles " + onOff(WalkFeel.treePiles)
                + ", treemarks " + onOff(WalkFeel.treeMarks)
                + ", treecrown " + onOff(WalkFeel.treeCrown)
                + ", treesplit " + onOff(WalkFeel.treeSplit)
                + ", tree2x2 " + onOff(WalkFeel.tree2x2)
                + ", treekeep " + onOff(WalkFeel.treeKeep)
                + ", treeresume " + onOff(WalkFeel.treeResume)
                + ", growfoot " + onOff(WalkFeel.growFoot)
                + ", treeoneclaim " + onOff(WalkFeel.treeOneClaim)
                + ", growretry " + onOff(WalkFeel.growRetry)
                + ", replantall " + onOff(WalkFeel.replantAll)
                + ", treefinish " + onOff(WalkFeel.treeFinish)
                + ", treesoil " + onOff(WalkFeel.treeSoil)
                + ", chopcheck " + onOff(WalkFeel.chopCheck)
                + ", treeleaves " + onOff(WalkFeel.treeLeaves)
                + ", leafcap " + onOff(WalkFeel.leafCap)
                + ". Drawn body turn: /walkfeel"), false);
        return 1;
    }

    private static String onOff(boolean on) {
        return on ? "ON" : "off";
    }
}
