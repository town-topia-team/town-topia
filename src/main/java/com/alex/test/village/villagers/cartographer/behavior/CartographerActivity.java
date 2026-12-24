package com.alex.test.village.villagers.cartographer.behavior;

import com.alex.test.Tr;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.DepositActivity;
import com.alex.test.village.brain.DiaryWork;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.brain.WorkActivity;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.brain.WorkTrouble;
import com.alex.test.village.cartography.VillageMap;
import com.alex.test.village.cartography.VillageMaps;
import com.alex.test.village.cartography.VillageTrips;
import com.alex.test.village.log.VillageLog;
import com.alex.test.village.villagers.cartographer.CartographerBalance;
import com.alex.test.village.villagers.cartographer.MapRooms;
import com.alex.test.village.villagers.cartographer.SurveyPlan;
import com.alex.test.village.villagers.cartographer.SurveySight;
import com.alex.test.village.villagers.cartographer.settings.CartographerSettingsSchema;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;

/**
 * The Cartographer's working day. One session is one errand: he picks what
 * matters most now, does it and ends, and the brain asks again.
 *
 * <ol>
 *   <li>Mark the village's edge for a bigger border somebody paid for ({@link BorderWork}).</li>
 *   <li>Set out on a trip into the world somebody asked for ({@link TripWork}).</li>
 *   <li>Draw at the map table, when he has looked at enough land or it is midday or late.</li>
 *   <li>Walk to the part of the village nobody looked at for the longest and look round there; in turns with it, lay
 *       the roads drawn on the map ({@link RoadWork}).</li>
 *   <li>Nothing left to look at today: study the map at the table.</li>
 * </ol>
 *
 * <p>So there is always something to do while the village has a Map Room. At the map table he holds the table for
 * as long as he works there, so two Cartographers never crowd one. What he saw is in the village's notes at once:
 * an errand broken off loses nothing.
 */
public final class CartographerActivity extends WorkActivity {

    private static final String TAG_BAD_TABLE = "CartographerBadTable";
    private static final String TAG_BAD_TABLE_UNTIL = "CartographerBadTableUntil";
    /** His last errand outside was a road: the map gets its turn next. */
    private static final String TAG_LAID_ROAD = "CartographerLaidRoad";
    /** How long a thing stays shown in his hand after it was last asked for. */
    private static final int SHOWN_TICKS = 120;
    /** When the spyglass is at his eye in the look clip, and when it comes down again. */
    static final int SPYGLASS_UP_TICK = 20, SPYGLASS_DOWN_TICK = 128;

    private enum Errand { DRAW, SURVEY, STUDY }

    private enum Step { CHOOSE, WALK, STUDY, DRAW, ROLL, LOOK, NOTE, ROAD, BORDER, TRIP }

    private Step step = Step.CHOOSE;
    private Errand errand = Errand.STUDY;
    @Nullable private MapRooms.Desk desk;
    @Nullable private SurveyPlan.Stop stop;
    @Nullable private SurveySight sight;
    @Nullable private RoadWork road;
    @Nullable private BorderWork border;
    @Nullable private TripWork trip;
    @Nullable private MoveActivity move;
    @Nullable private Activity sub;
    @Nullable private WorkPose pose;
    /** Ticks at the table, and how often he went over the map or looked round. */
    private int timer, rounds;
    private float drawnPoints;

    // =========================================================================
    // Is there work
    // =========================================================================

    public static boolean hasWork(Context ctx) {
        if (!settings(ctx).getBool(CartographerSettingsSchema.WORK_ENABLED)) {
            // Switched off: what he carries still goes back to storage.
            return DepositActivity.countDepositable(ctx) > 0 || WorkTrouble.because(WorkReason.WORK_SWITCHED_OFF);
        }
        return switch (MapRooms.search(ctx, badTable(ctx)).trouble()) {
            case NONE -> true;
            case NO_ROOM -> WorkTrouble.because(WorkReason.NO_WORKPLACE);
            case ALL_TAKEN -> WorkTrouble.because(WorkReason.STATION_BUSY);
            case NO_WAY -> WorkTrouble.because(WorkReason.WORK_UNREACHABLE);
        };
    }

    // =========================================================================
    // The session
    // =========================================================================

    @Override
    protected Status doTick(Context ctx) {
        if (sub != null) {
            Status status = sub.tickOuter(ctx);
            if (status == Status.RUNNING) return Status.RUNNING;
            sub.stop(ctx);
            sub = null;
            return status;
        }
        return switch (step) {
            case CHOOSE -> choose(ctx);
            case WALK -> walk(ctx);
            case STUDY -> study(ctx);
            case DRAW -> draw(ctx);
            case ROLL -> roll(ctx);
            case LOOK -> lookRound(ctx);
            case NOTE -> note(ctx);
            case ROAD -> layRoad(ctx);
            case BORDER -> markBorder(ctx);
            case TRIP -> setOffOnTrip(ctx);
        };
    }

    private Status choose(Context ctx) {
        if (!settings(ctx).getBool(CartographerSettingsSchema.WORK_ENABLED)) return bank(ctx);
        if (ctx.npc().getBrainData().contains(VillageTrips.TAG_BACK)) {
            ctx.npc().getBrainData().remove(VillageTrips.TAG_BACK);
            ctx.brain().onCartographerWork(ctx, CartographerBalance.POINTS_TRIP);
        }
        // Somebody paid for it: before everything else.
        border = BorderWork.find(ctx);
        if (border != null) {
            step = Step.BORDER;
            return Status.RUNNING;
        }
        trip = TripWork.find(ctx);
        if (trip != null) {
            step = Step.TRIP;
            return Status.RUNNING;
        }
        VillageMap map = VillageMaps.findOrStart(ctx.mgr());
        if (map == null) return Status.FAILED;
        boolean noted = map.sheetsNoted() > 0;
        boolean drawNow = noted && (map.stopsNoted() >= CartographerBalance.DRAW_AFTER_STOPS
                || CartographerBalance.isDrawingTime(ctx.level().getOverworldClockTime() % 24_000L));
        if (!drawNow) {
            var data = ctx.npc().getBrainData();
            boolean roadFirst = !data.getBooleanOr(TAG_LAID_ROAD, false);
            data.remove(TAG_LAID_ROAD);
            if (roadFirst && beginRoad(ctx)) return Status.RUNNING;
            SurveyPlan.Stop next = SurveyPlan.next(ctx, map);
            if (next != null && ctx.mgr().getClaims().claim(SurveyPlan.claim(next.part()), ctx.model().npcId)) {
                stop = next;
                errand = Errand.SURVEY;
                return setOut(ctx, next.stand(), "survey");
            }
            if (!roadFirst && beginRoad(ctx)) return Status.RUNNING;
        }
        errand = noted ? Errand.DRAW : Errand.STUDY;
        MapRooms.Search search = MapRooms.search(ctx, badTable(ctx));
        if (search.desk() == null || !ctx.mgr().getClaims().claim(search.desk().table(), ctx.model().npcId)) {
            return Status.FAILED;
        }
        desk = search.desk();
        return setOut(ctx, desk.stand(), "work");
    }

    private Status setOut(Context ctx, BlockPos stand, String label) {
        ctx.npc().setActivityLabel(label);
        if (NavGraph.feetCell(ctx.npc()).equals(stand)) return arrive(ctx);
        move = new MoveActivity(stand, VillagerModel.WALK_SPEED, errand != Errand.SURVEY);
        step = Step.WALK;
        return Status.RUNNING;
    }

    private Status walk(Context ctx) {
        Status status = move.tickOuter(ctx);
        if (status == Status.RUNNING) return Status.RUNNING;
        move.stop(ctx);
        move = null;
        if (status == Status.FAILED && errand != Errand.SURVEY) {
            diary(ctx, "MAP could not reach the table " + desk.table().toShortString());
            rememberBadTable(ctx, desk.table());
            return Status.FAILED;
        }
        if (status == Status.FAILED) {
            // He looks from where the walk ended: the land is seen from a little further off.
            diary(ctx, "MAP could not get to " + stop.stand().toShortString() + ", looks from "
                    + ctx.npc().blockPosition().toShortString());
        }
        return arrive(ctx);
    }

    private Status arrive(Context ctx) {
        ctx.model().stopMoving();
        switch (errand) {
            case SURVEY -> beginLook(ctx);
            case DRAW -> beginDraw(ctx);
            case STUDY -> beginStudy(ctx);
        }
        return Status.RUNNING;
    }

    // =========================================================================
    // Out in the village: looking round, writing it down
    // =========================================================================

    private void beginLook(Context ctx) {
        step = Step.LOOK;
        rounds = 0;
        sight = new SurveySight(ctx.level(), stop.part());
        ctx.npc().setActivityLabel("survey");
        pose = new WorkPose(ctx.npc().blockPosition(), lookOut(ctx, rounds));
    }

    private Status lookRound(Context ctx) {
        VillageMap map = VillageMaps.findOrStart(ctx.mgr());
        if (map == null) return Status.FAILED;
        if (!pose.settle(ctx)) return Status.RUNNING;
        if (!pose.plays(VillagerAnimationState.CARTO_LOOK)) pose.play(ctx, VillagerAnimationState.CARTO_LOOK);
        pose.tick(ctx);
        pose.sound(ctx, SPYGLASS_UP_TICK, SoundEvents.SPYGLASS_USE, 0.6f, 1.0f);
        pose.sound(ctx, SPYGLASS_DOWN_TICK, SoundEvents.SPYGLASS_STOP_USING, 0.6f, 1.0f);
        BlockPos hall = ctx.mgr().getBellPos();
        boolean seen = sight.look(ctx.level(), map, hall == null ? ctx.npc().getBlockY() : hall.getY());
        if (!pose.roundOver()) return Status.RUNNING;
        if (!seen) {
            // Land that takes long to load: he looks to the next side meanwhile.
            pose = new WorkPose(ctx.npc().blockPosition(), lookOut(ctx, ++rounds));
            return Status.RUNNING;
        }
        step = Step.NOTE;
        pose.play(ctx, VillagerAnimationState.CARTO_NOTE);
        return Status.RUNNING;
    }

    private Status note(Context ctx) {
        pose.tick(ctx);
        pose.sound(ctx, 2, SoundEvents.BOOK_PAGE_TURN, 0.6f, 1.0f);
        // The land goes a few chunks at a time while he writes, never all in one tick.
        sight.letGo(ctx.level());
        if (!pose.roundOver()) return Status.RUNNING;
        VillageMap map = VillageMaps.findOrStart(ctx.mgr());
        if (map != null && sight.read() > 0) {
            map.noteStop();
            DiaryWork.count(ctx, "LOOKED", 1);
            ctx.brain().onCartographerWork(ctx, CartographerBalance.POINTS_STOP);
        }
        diary(ctx, String.format("MAP looked round at %s: %d of %d chunks noted, %d stops in the notes",
                ctx.npc().blockPosition().toShortString(), sight.read(), sight.chunks(),
                map == null ? 0 : map.stopsNoted()));
        return bank(ctx);
    }

    /** What he looks at: away from the Town Hall first, over the land, then a third of the way round each time. */
    private static BlockPos lookOut(Context ctx, int turn) {
        BlockPos feet = ctx.npc().blockPosition(), hall = ctx.mgr().getBellPos();
        double angle = hall == null || hall.distSqr(feet) < 9 ? Math.toRadians(ctx.npc().getId() * 37 % 360)
                : Math.atan2(feet.getZ() - hall.getZ(), feet.getX() - hall.getX());
        angle += turn * Math.PI * 2 / 3;
        return feet.offset((int) Math.round(Math.cos(angle) * 16), 1, (int) Math.round(Math.sin(angle) * 16));
    }

    // =========================================================================
    // Out in the village: roads
    // =========================================================================

    private boolean beginRoad(Context ctx) {
        road = RoadWork.find(ctx);
        if (road == null) return false;
        ctx.npc().getBrainData().putBoolean(TAG_LAID_ROAD, true);
        step = Step.ROAD;
        return true;
    }

    private Status layRoad(Context ctx) {
        if (road.tick(ctx) == Status.RUNNING) return Status.RUNNING;
        diary(ctx, String.format("ROAD worked on road %d (%s): %d blocks, %d still to lay", road.road().id(), road.road().kind(),
                road.blocksDone(), road.road().count(com.alex.test.village.cartography.MapRoads.State.OPEN)));
        return bank(ctx);
    }

    // =========================================================================
    // Out in the village: the edge
    // =========================================================================

    private Status markBorder(Context ctx) {
        if (border.tick(ctx) == Status.RUNNING) return Status.RUNNING;
        diary(ctx, String.format("BORDER marked the edge: %d posts, %s", border.postsDone(), ctx.mgr().mapOrders().border().stage()));
        return bank(ctx);
    }

    // =========================================================================
    // Out into the world
    // =========================================================================

    private Status setOffOnTrip(Context ctx) {
        // Once he is gone the village ends this errand itself; it only gets here when he stays.
        return trip.tick(ctx) == Status.RUNNING ? Status.RUNNING : bank(ctx);
    }

    // =========================================================================
    // At the table: drawing
    // =========================================================================

    private void beginDraw(Context ctx) {
        VillageMap map = VillageMaps.findOrStart(ctx.mgr());
        step = Step.DRAW;
        timer = 0;
        drawnPoints = map == null ? 0f : Math.min(CartographerBalance.POINTS_DRAW_MOST,
                Math.max(1, map.stopsNoted()) * CartographerBalance.POINTS_DRAW_PER_STOP);
        pose = new WorkPose(desk.stand(), desk.table());
        ctx.npc().setActivityLabel("draw map");
    }

    private Status draw(Context ctx) {
        VillageMap map = VillageMaps.findOrStart(ctx.mgr());
        if (map == null) return Status.FAILED;
        if (!pose.settle(ctx)) return Status.RUNNING;
        if (!pose.plays(VillagerAnimationState.CARTO_DRAW)) pose.play(ctx, VillagerAnimationState.CARTO_DRAW);
        pose.tick(ctx);
        pose.sound(ctx, VillagerAnimationState.CARTO_DRAW_PEN_TICKS, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 0.35f, 1.0f);
        pose.sound(ctx, VillagerAnimationState.CARTO_DRAW_DIP_TICKS, SoundEvents.INK_SAC_USE, 0.35f, 1.3f);
        pose.sound(ctx, 60, SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 0.35f, 1.15f);
        // Chunk by chunk, so a player who has the map open sees the land appear under his pen.
        if (++timer % CartographerBalance.DRAW_TICKS_PER_CHUNK == 0 && map.sheetsNoted() > 0) map.drawNext();
        // The last stroke is finished before he puts the pen down.
        if (map.sheetsNoted() > 0 || !pose.roundOver()) return Status.RUNNING;
        ctx.brain().onCartographerWork(ctx, drawnPoints);
        VillageMaps.Drawn drawn = VillageMaps.finishDrawing(ctx.mgr(), ctx.level());
        diary(ctx, "MAP drew his notes: " + drawn);
        if (drawn == VillageMaps.Drawn.FIRST_FULL_MAP) {
            VillageLog.record(ctx.mgr(), ctx.level(), VillageLog.Kind.MAP,
                    Tr.c("log.dynamicvillages.first_full_map", "%s drew the first full map of the village", ctx.npc().getName()),
                    null, desk.table());
        }
        step = Step.ROLL;
        pose.play(ctx, VillagerAnimationState.CARTO_ROLL);
        return Status.RUNNING;
    }

    /** The map is drawn: held up, rolled, and into the tube on his back. */
    private Status roll(Context ctx) {
        pose.tick(ctx);
        pose.sound(ctx, VillagerAnimationState.CARTO_ROLL_LIFT_TICKS, SoundEvents.BOOK_PAGE_TURN, 0.6f, 0.9f);
        pose.sound(ctx, VillagerAnimationState.CARTO_ROLL_UP_TICKS, SoundEvents.BOOK_PAGE_TURN, 0.6f, 1.2f);
        pose.sound(ctx, VillagerAnimationState.CARTO_ROLL_TAP_TICKS, SoundEvents.BOOK_PUT, 0.4f, 1.3f);
        pose.sound(ctx, VillagerAnimationState.CARTO_ROLL_TAP_2_TICKS, SoundEvents.BOOK_PUT, 0.4f, 1.4f);
        pose.sound(ctx, VillagerAnimationState.CARTO_ROLL_TUBE_TICKS, SoundEvents.BUNDLE_INSERT, 0.6f, 0.8f);
        return pose.roundOver() ? bank(ctx) : Status.RUNNING;
    }

    // =========================================================================
    // At the table: studying
    // =========================================================================

    private void beginStudy(Context ctx) {
        step = Step.STUDY;
        rounds = 0;
        pose = new WorkPose(desk.stand(), desk.table());
        ctx.npc().setActivityLabel("study map");
    }

    private Status study(Context ctx) {
        if (!pose.settle(ctx)) return Status.RUNNING;
        if (!pose.plays(VillagerAnimationState.CARTO_STUDY)) pose.play(ctx, VillagerAnimationState.CARTO_STUDY);
        pose.tick(ctx);
        pose.sound(ctx, 20, SoundEvents.BOOK_PAGE_TURN, 0.4f, 0.8f);
        if (!pose.roundOver() || ++rounds < CartographerBalance.STUDY_ROUNDS) return Status.RUNNING;
        ctx.brain().onCartographerWork(ctx, CartographerBalance.POINTS_STUDY);
        return bank(ctx);
    }

    // =========================================================================
    // Ending
    // =========================================================================

    /** Whatever is left in his pack goes back to storage before the session ends. */
    private Status bank(Context ctx) {
        putDown(ctx);
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        if (DepositActivity.countDepositable(ctx) <= 0) return Status.DONE;
        sub = new DepositActivity();
        return Status.RUNNING;
    }

    @Override
    protected void doStop(Context ctx) {
        if (sub != null) { sub.stop(ctx); sub = null; }
        if (move != null) { move.stop(ctx); move = null; }
        putDown(ctx);
        step = Step.CHOOSE;
        timer = 0;
        pose = null;
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        ctx.model().stopMoving();
    }

    @Override
    public boolean isMovingPhase() {
        return move != null || road != null && road.isWalking() || border != null && border.isWalking()
                || trip != null && trip.isWalking();
    }

    /** Lets go of everything he holds for this errand: the table, the part of the land, its chunks, what is in his hand. */
    private void putDown(Context ctx) {
        if (desk != null) {
            ctx.mgr().getClaims().release(desk.table(), ctx.model().npcId);
            desk = null;
        }
        if (stop != null) {
            ctx.mgr().getClaims().release(SurveyPlan.claim(stop.part()), ctx.model().npcId);
            stop = null;
        }
        if (sight != null) {
            sight.letAllGo(ctx.level());
            sight = null;
        }
        if (road != null) {
            road.stop(ctx);
            road = null;
        }
        if (border != null) {
            border.stop(ctx);
            border = null;
        }
        if (trip != null) {
            trip.stop(ctx);
            trip = null;
        }
        ctx.npc().clearDisplayItem();
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    /** Shows the thing in his hand, for the eye only; it is gone by itself a moment after he stops. */
    static void hold(Context ctx, net.minecraft.world.item.Item item) {
        long until = ctx.level().getGameTime() + SHOWN_TICKS;
        NpcEntity npc = ctx.npc();
        if (NpcEntity.isDisplayOnly(npc.getMainHandItem()) && npc.getMainHandItem().is(item)) npc.extendDisplayItem(until);
        else npc.holdDisplayItem(new ItemStack(item), until);
    }

    /** The table he found no way to, while that is fresh. */
    @Nullable
    private static BlockPos badTable(Context ctx) {
        var data = ctx.npc().getBrainData();
        if (!data.contains(TAG_BAD_TABLE)) return null;
        long until = data.getLongOr(TAG_BAD_TABLE_UNTIL, 0L);
        long now = ctx.level().getGameTime();
        // A world clock set back must not write a table off for ever.
        if (now >= until || until - now > CartographerBalance.TABLE_RETRY_TICKS) {
            data.remove(TAG_BAD_TABLE);
            data.remove(TAG_BAD_TABLE_UNTIL);
            return null;
        }
        return BlockPos.of(data.getLongOr(TAG_BAD_TABLE, 0L));
    }

    private static void rememberBadTable(Context ctx, BlockPos table) {
        var data = ctx.npc().getBrainData();
        data.putLong(TAG_BAD_TABLE, table.asLong());
        data.putLong(TAG_BAD_TABLE_UNTIL, ctx.level().getGameTime() + CartographerBalance.TABLE_RETRY_TICKS);
    }

    static ProfessionSettings settings(Context ctx) {
        return ProfessionSettings.of(ctx.npc(), CartographerSettingsSchema.SCHEMA);
    }

    private static void diary(Context ctx, String line) {
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " " + line);
    }
}
