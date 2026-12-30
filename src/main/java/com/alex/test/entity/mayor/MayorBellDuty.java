package com.alex.test.entity.mayor;

import com.alex.test.entity.NpcUiInteractionHandler;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.TownHallBuilding;
import com.alex.test.village.raid.TollerRaid;
import com.alex.test.village.raid.VillageBell;
import com.alex.test.village.raid.toller.Toller;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * The Toller is here and the village has no bell: the Mayor stands before the Town Hall's door with one in hand, and rings it for whoever
 * asks. It counts as the village's bell. Never saved: a world loaded again finds out anew.
 */
final class MayorBellDuty {

    private static final int LOOKS_EVERY = 40, ASKS_EVERY = 30, RINGS_EVERY = 12;
    private static final double AT_POST = 1.8;
    private static final float WALK = 0.6F;

    private final MayorEntity mayor;
    private final VillagerModel movement;
    @Nullable private BlockPos post;
    private boolean on, told;
    private int looksIn, asksIn;
    private long rang = Long.MIN_VALUE / 2;

    MayorBellDuty(MayorEntity mayor, VillagerModel movement) {
        this.mayor = mayor;
        this.movement = movement;
    }

    boolean isOn() {
        return on;
    }

    /** Whether the Mayor is needed now; asked again every two seconds, for a bell can be placed or broken in the middle of it. */
    boolean isNeeded(ServerLevel level, VillageManager village) {
        if (!TollerRaid.isOn(village)) {
            looksIn = 0;
            return false;
        }
        if (--looksIn > 0) return on;
        looksIn = LOOKS_EVERY;
        return TollerRaid.needsHandBell(level, village);
    }

    void begin(ServerLevel level, VillageManager village) {
        on = true;
        post = null;
        asksIn = 0;
        movement.stopMoving();
        mayor.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BELL));
        if (!told) TollerRaid.tellsOfHandBell(level, village);
        told = true;
    }

    void end() {
        on = false;
        post = null;
        movement.stopMoving();
        if (mayor.getMainHandItem().is(Items.BELL)) mayor.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
    }

    /** Off duty: a world that was closed in the middle of it left the bell in that hand. */
    void rests() {
        told = false;
        if (mayor.getMainHandItem().is(Items.BELL)) mayor.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
    }

    void tick(ServerLevel level, VillageManager village, TownHallBuilding hall) {
        if (!isAtPost()) {
            if (movement.isMoving() || --asksIn > 0) return;
            asksIn = ASKS_EVERY;
            post = findPost(village, hall);
            if (post != null) movement.requestMoveTo(village.getGraph(), post, WALK);
            return;
        }
        if (movement.isMoving()) return;
        Toller toller = TollerRaid.tollerOf(village);
        if (toller != null && !toller.clip().isInGround()) NpcUiInteractionHandler.faceEntity(mayor, movement, toller, true);
    }

    boolean isAtPost() {
        return on && post != null && mayor.position().distanceTo(Vec3.atBottomCenterOf(post)) <= AT_POST;
    }

    /** Beside the way out, so that nobody is shut in; else before the door itself. */
    @Nullable
    private static BlockPos findPost(VillageManager village, TownHallBuilding hall) {
        NavGraph graph = village.getGraph();
        if (graph == null) return null;
        Direction out = hall.getInteriorDirection().getOpposite();
        BlockPos before = hall.getDoorPos().relative(out);
        for (BlockPos want : new BlockPos[] {before.relative(out.getClockWise()), before.relative(out.getCounterClockWise()), before}) {
            NavNode node = graph.nearestRoutable(want, 0, 1);
            if (node != null && !node.portal && !node.climb) return node.feetPos();
        }
        NavNode node = graph.nearestRoutable(before, 3, 2);
        return node == null ? null : node.feetPos();
    }

    /** {@code by}: the player who asked for it, or null when the Mayor does it unasked. False: the last ring still sounds. */
    boolean rings(ServerLevel level, @Nullable ServerPlayer by) {
        long now = level.getGameTime();
        if (!on || now - rang < RINGS_EVERY) return false;
        rang = now;
        mayor.swing(InteractionHand.MAIN_HAND);
        level.playSound(null, mayor.getX(), mayor.getY() + 1.2, mayor.getZ(), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2.0F, 1.2F);
        VillageBell.rung(level, mayor.blockPosition(), by);
        return true;
    }
}
