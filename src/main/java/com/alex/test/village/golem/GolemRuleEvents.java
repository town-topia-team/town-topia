package com.alex.test.village.golem;

import com.alex.test.village.VillageManagerRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import com.alex.test.village.golem.copper.errand.GolemErrands;
import com.alex.test.village.golem.copper.errand.GolemLoads;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.neoforged.bus.api.EventPriority;
import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.golem.waking.GolemWaking;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import java.util.UUID;

/** What the village rule for golems hears of: who used a block, a broken statue, a fallen golem. */
public final class GolemRuleEvents {

    private GolemRuleEvents() {}

    /** Last, so a click another mod or a claim refuses counts for nothing. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer)) GolemRule.noteUse(player);
    }

    /**
     * A block broken by hand ends its statue at once, so the same block put back does not quietly make it one again.
     * Blocks gone another way (an explosion, a piston) are noticed when the statue is next asked for.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        GolemBook book = GolemBook.get(level.getServer());
        GolemStatue statue = book.statueAt(level, event.getPos());
        // A spot the Sculptor has not come to yet is not one of the statue's blocks.
        if (statue != null && statue.isPartBlock(event.getState())) book.forgetStatue(statue.id());
    }

    /** A golem we woke fell: its village keeps its core, with what it liked. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (event.getSource().getEntity() instanceof AbstractGolem winner && event.getEntity() instanceof Enemy && winner.level() instanceof ServerLevel level) {
            GolemRecord record = GolemBook.get(level.getServer()).record(winner.getUUID());
            if (record != null) record.add(GolemRecord.Count.FIGHTS, 1);
        }
        if (!(event.getEntity() instanceof AbstractGolem golem) || !(golem.level() instanceof ServerLevel level)) return;
        GolemRecord record = GolemBook.get(level.getServer()).record(golem.getUUID());
        if (record == null) return;
        if (golem instanceof IronGolem iron) {
            VillageGolem self = VillageGolem.of(iron);
            record.setLikes(self.friend(), self.friendInVillage(), BuiltInRegistries.ITEM.getKey(self.flower()).toString());
            record.add(GolemRecord.Count.FLOWERS, self.flowersGiven());
        }
        if (golem.getCustomName() != null) record.setName(golem.getCustomName().getString());
        record.fell();
        // The village that made it has its pieces, wherever it lived since; with that one deleted nobody can put it together.
        UUID keeper = GolemBook.get(level.getServer()).villageOf(golem.getUUID());
        GolemRule.tellItFell(level, golem, keeper == null ? null : VillageManagerRegistry.get(level.getServer()).get(keeper));
    }

    /** A name tag on a statue: that is what the golem will be called. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onNameTag(PlayerInteractEvent.RightClickBlock event) {
        Component name = event.getItemStack().is(Items.NAME_TAG) ? event.getItemStack().get(DataComponents.CUSTOM_NAME) : null;
        // Somebody else's land: the land lock has said no already.
        if (event.getUseItem() == TriState.FALSE || event.getUseBlock() == TriState.FALSE) return;
        if (name == null || !(event.getEntity() instanceof ServerPlayer player) || !(event.getLevel() instanceof ServerLevel level)) return;
        GolemBook book = GolemBook.get(level.getServer());
        GolemStatue statue = book.statueAt(level, event.getPos());
        if (statue == null || !statue.isPartBlock(level.getBlockState(event.getPos())) || name.getString().equals(statue.name())) return;
        book.name(statue, name.getString());
        event.getItemStack().consume(1, player);
        player.displayClientMessage(Tr.c("chat.dynamicvillages.golem.named", "This golem will be called %s.", name.getString()), true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    /** While a golem is being woken a hit on the statue breaks nothing; at the right moment it is the last blow. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onHitBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getLevel() instanceof ServerLevel level
                && GolemWaking.isHit(level, event.getPos(), player)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof NpcEntity maker && event.getLevel() instanceof ServerLevel level
                && maker.getRemovalReason() != null && maker.getRemovalReason().shouldSave()) GolemBook.get(level.getServer()).makerLeft(maker.getNpcId());
        if (event.getEntity() instanceof AbstractGolem golem && event.getLevel() instanceof ServerLevel level) {
            GolemBook book = GolemBook.get(level.getServer());
            // Through a portal it is only in another part of the same world, which is not saved yet either.
            if (golem.getRemovalReason() != Entity.RemovalReason.CHANGED_DIMENSION) book.left(golem.getUUID());
            if (golem.getRemovalReason() == Entity.RemovalReason.KILLED && golem instanceof IronGolem iron) VillageGolem.of(iron).shutItsDoor(level);
            GolemRecord record = book.record(golem.getUUID());
            // Taken away by another mod, also without ever falling: it is nobody's to look after any more.
            if (record != null && (golem.getRemovalReason() == Entity.RemovalReason.DISCARDED
                    || golem.getRemovalReason() == Entity.RemovalReason.KILLED && record.state() == GolemRecord.State.ALIVE)) record.setAway(true);
        }
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof NpcEntity maker && event.getLevel() instanceof ServerLevel level) {
            GolemBook.get(level.getServer()).ledger().cameBack(maker);
            GolemLoads.get(level.getServer()).cameBack(maker);
        }
        if (!(event.getEntity() instanceof AbstractGolem golem) || !(event.getLevel() instanceof ServerLevel level)) return;
        GolemRecord record = GolemBook.get(level.getServer()).record(golem.getUUID());
        if (record == null) return;
        record.setAway(false);
        // The book is written at once when a golem wakes, the world later: after a crash it can know of a death that never was.
        if (golem.isAlive()) record.neverFell();
        if (golem.isAlive() && record.takeRenamed()) golem.setCustomName(record.name().isEmpty() ? null : Component.literal(record.name()));
        if (golem instanceof IronGolem iron && golem.isAlive() && VillageGolem.isIronGolem(iron)) VillageGolem.of(iron).setUpgrades(record.upgrades());
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        GolemStatues.afterCrash(event.getServer());
        GolemLoads.get(event.getServer()).afterCrash();
    }

    @SubscribeEvent
    public static void onWorldSave(net.neoforged.neoforge.event.level.LevelEvent.Save event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension() == net.minecraft.world.level.Level.OVERWORLD)
            GolemLoads.get(level.getServer()).worldSaved();
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        GolemLoads.get(event.getServer()).look();
        GolemErrands.tick(event.getServer());
        com.alex.test.village.golem.day.GolemDay.tick(event.getServer());
        if (event.getServer().getTickCount() % 40 != 0) return;
        GolemWaking.endForgotten();
        com.alex.test.village.golem.upgrade.GolemFitting.endForgotten();
        GolemBook.get(event.getServer()).tellPlayers();
        GolemBook.get(event.getServer()).forgetRests();
        GolemHelping.look(event.getServer());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        GolemRule.forgetUse();
        GolemErrands.forgetAll();
        GolemWaking.forgetAll();
        GolemHelping.forgetAll();
        com.alex.test.village.golem.upgrade.GolemFitting.forgetAll();
        com.alex.test.village.golem.day.GolemDay.forgetAll();
        GolemSeat.forgetAll();
        GolemLogs.clear();
        GolemRescueGoal.clearAll();
        VillageFires.clear();
        SnowDouseGoal.clear();
    }
}
