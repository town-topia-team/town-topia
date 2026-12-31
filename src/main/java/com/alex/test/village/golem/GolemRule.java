package com.alex.test.village.golem;

import com.alex.test.Config;
import com.alex.test.Tr;
import com.alex.test.network.GolemRulePayload;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.golem.copper.CopperGolemEntity;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.golem.workshop.GolemWorkshops;
import com.alex.test.village.names.VillageNames;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * The village rule for golems of iron, snow and copper: inside a village's border the shape stays blocks. On the floor of a finished Golem
 * Workshop it is remembered as a statue ({@link GolemBook}) for the Golem Sculptor to have woken; anywhere else it is only blocks. Asked by {@code CarvedPumpkinGolemMixin} for every way of
 * finishing the shape. Outside villages, or with {@code golemsNeedSculptor} off, Minecraft makes its golem.
 */
public final class GolemRule {

    /** How far the player told of it may be away. */
    private static final double NEAR = 16.0;

    /** The last player who used a block, and in which server tick: that is who carved or placed the pumpkin. */
    @Nullable private static UUID user;
    private static int usedAt;

    private GolemRule() {}

    static void noteUse(ServerPlayer player) {
        user = player.getUUID();
        usedAt = player.server.getTickCount();
    }

    static void forgetUse() {
        user = null;
    }

    /** The golem that stands upright under a new pumpkin, whatever else Minecraft would find near it; null for none. A jack o'lantern on copper is a lamp. */
    @Nullable
    public static GolemKind kindUnder(ServerLevel level, BlockPos head) {
        for (GolemKind kind : GolemKind.values()) {
            if (kind == GolemKind.COPPER && !level.getBlockState(head).is(Blocks.CARVED_PUMPKIN)) continue;
            if (GolemStatue.frontUnder(level, kind, head) != null) return kind;
        }
        return null;
    }

    /**
     * Minecraft is about to make a golem. True when it must not: the blocks stay.
     *
     * @param kind   the kind Minecraft would make
     * @param placed the pumpkin that was just put down or carved
     * @param head   the pumpkin of the shape Minecraft found; it also looks two blocks round the new one
     * @param legs   the block that golem would stand in
     */
    public static boolean staysBlocks(ServerLevel level, GolemKind kind, BlockPos placed, BlockPos head, BlockPos legs) {
        GolemBook book = GolemBook.get(level.getServer());
        BlockPos base = placed.below(kind.head().up);
        Direction front = GolemStatue.frontUnder(level, kind, placed);
        GolemStatue known = book.statueAt(level, placed);

        if (known != null && known.base().equals(base)) {
            boolean wasFinished = known.finished();
            // The player has built on the other way round: the way it stands counts, not the way it was begun.
            if (!known.finished() && front != null && kind == known.kind()) known = GolemStatues.turn(level, known, withRoom(level, base, front));
            // Put down by the Sculptor just now (finished in the book already), or somebody else finished his statue.
            if (!wasFinished && known.missing(level) == null) {
                book.put(known.asFinished());
                tellOf(level, placed, known);
            }
            return true;
        }
        if (front != null) {
            VillageManager village = ruledBy(level, base);
            if (village != null) {
                ServerPlayer maker = whoDidIt(level, placed);
                if (!GolemWorkshops.isInOne(village, base)) {
                    if (maker != null) tell(maker, village, kind, false);
                    return true;
                }
                GolemStatue statue = GolemStatues.begun(level, book, new GolemStatue(UUID.randomUUID(), village.getVillageId(), level.dimension(),
                        base.immutable(), front, maker == null ? null : maker.getUUID(), true, GolemCarving.builtByHand(kind), kind),
                        kind == GolemKind.IRON ? book.nextHelper(village.getVillageId()) : GolemHelper.NONE);
                if (book.isTaken(statue)) {
                    say(maker, Tr.c("chat.dynamicvillages.golem.rule.shared",
                            "These blocks already belong to another golem statue."));
                } else {
                    book.put(statue);
                    GolemStatues.usedChoice(book, statue);
                    if (maker != null) tell(maker, village, kind, true);
                }
                return true;
            }
        }
        // Not a new upright statue: Minecraft found a shape lying down, on its head, or one that stood here before.
        if (book.statueAt(level, head) != null) return true;
        if (ruledBy(level, legs) == null) return false;
        if (head.equals(placed)) {
            say(whoDidIt(level, placed), Tr.c("chat.dynamicvillages.golem.rule.upright",
                    "In a village a golem has to stand upright to be woken."));
        }
        return true;
    }

    /** The village whose rule holds here, or null where Minecraft decides. */
    @Nullable
    private static VillageManager ruledBy(ServerLevel level, BlockPos pos) {
        return Config.golemsNeedSculptor() ? VillageManagerRegistry.get(level.getServer()).findVillageAt(level, pos) : null;
    }

    /** Whether nobody but the Golem Sculptor gives this golem its health back: no Cleric, no potion, no iron by hand. */
    public static boolean onlySculptorMends(AbstractGolem golem) {
        return (golem instanceof IronGolem iron && VillageGolem.isIronGolem(iron) || VillageSnowGolem.isOurs(golem) || golem instanceof CopperGolemEntity) && golem.level() instanceof ServerLevel level && ruledBy(level, golem.blockPosition()) != null;
    }

    /** The way its pumpkin looks, or the other way when only there is room to stand before it: nobody could wake it facing a wall. */
    private static Direction withRoom(ServerLevel level, BlockPos base, Direction front) {
        VillageManager village = ruledBy(level, base);
        if (village == null || hasRoomBefore(village, base, front)) return front;
        return hasRoomBefore(village, base, front.getOpposite()) ? front.getOpposite() : front;
    }

    private static boolean hasRoomBefore(VillageManager village, BlockPos base, Direction front) {
        for (int far = 1; far <= 2; far++) {
            BlockPos tile = base.relative(front, far);
            if (!com.alex.test.village.building.BuildingAccess.isUsableNode(village.getGraph().nodeAt(tile.getX(), tile.getY(), tile.getZ()))) return false;
        }
        return true;
    }

    public static void tellWhoMends(ServerPlayer player, AbstractGolem golem) {
        VillageManager village = ruledBy(player.serverLevel(), golem.blockPosition());
        if (village == null) return;
        GolemRuleSteps steps = stepsOf(village, GolemKind.IRON);
        say(player, steps.workshop() && steps.sculptor()
                ? Tr.c("chat.dynamicvillages.golem.rule.mends", "Your Golem Sculptor mends this golem in the workshop.")
                : workshopWaits(village) ? Tr.c("chat.dynamicvillages.golem.rule.mends_invite",
                        "Only a Golem Sculptor can mend this golem. Invite Magda on the Village Board.")
                : steps.workshop() ? Tr.c("chat.dynamicvillages.golem.rule.mends_hire", "Only a Golem Sculptor can mend this golem. Hire one for your Golem Workshop.")
                : Tr.c("chat.dynamicvillages.golem.rule.mends_none",
                        "Only a Golem Sculptor can mend this golem. Build a Golem Workshop and hire one."));
    }

    /** One line for whoever is near: it can come back, or what is missing for that. */
    static void tellItFell(ServerLevel level, AbstractGolem golem, @Nullable VillageManager village) {
        if (village == null) return;
        Component name = golem.getDisplayName();
        GolemRuleSteps steps = stepsOf(village, GolemKind.IRON);
        Component line = steps.sculptor() && steps.workshop()
                ? Tr.c("chat.dynamicvillages.golem.fell", "%s fell. Your Golem Sculptor can put it together again.", name)
                : Tr.c("chat.dynamicvillages.golem.fell_none", "%s fell. A Golem Sculptor could put it together again.", name);
        for (ServerPlayer player : level.players()) if (player.distanceToSqr(golem) < 64 * 64) player.displayClientMessage(line, false);
    }

    /** The player who used a block in this very tick, else (a dispenser, a piston, a command) the nearest one. */
    @Nullable
    private static ServerPlayer whoDidIt(ServerLevel level, BlockPos pos) {
        Vec3 here = Vec3.atCenterOf(pos);
        if (user != null && usedAt == level.getServer().getTickCount()) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(user);
            if (player != null && player.level() == level && player.position().closerThan(here, NEAR)) return player;
        }
        Player nearest = level.getNearestPlayer(here.x, here.y, here.z, NEAR, EntitySelector.NO_SPECTATORS);
        return nearest instanceof ServerPlayer player && !(player instanceof FakePlayer) ? player : null;
    }

    private static void tellOf(ServerLevel level, BlockPos pos, GolemStatue statue) {
        ServerPlayer player = whoDidIt(level, pos);
        VillageManager village = VillageManagerRegistry.get(level.getServer()).get(statue.village());
        if (player != null && village != null) tell(player, village, statue.kind(), statue.isReady() || GolemWorkshops.isInOne(village, statue.base()));
    }

    /**
     * Tells a player what the village needs for a golem: the window the first time ever, then one short line. Somebody who
     * only stands near a dispenser gets the line, never the window.
     */
    private static void tell(ServerPlayer player, VillageManager village, GolemKind kind, boolean inWorkshop) {
        GolemRuleSteps steps = stepsOf(village, kind);
        boolean invite = !steps.workshop() && workshopWaits(village);
        boolean didIt = player.getUUID().equals(user) && usedAt == player.server.getTickCount();
        if (didIt && GolemBook.get(player.server).firstTimeFor(player.getUUID())) {
            PacketDistributor.sendToPlayer(player, new GolemRulePayload(
                    VillageNames.get(village, VillageNames.Form.IN_SENTENCE), steps, inWorkshop, invite));
        } else {
            say(player, shortLine(steps, inWorkshop, invite));
        }
    }

    /** The Mayor does not sell a Golem Workshop here yet. */
    private static boolean workshopWaits(VillageManager village) {
        return com.alex.test.village.letters.BuildingSale.waitsFor(village, com.alex.test.village.tokens.ItemFrameTokenRegistry.TokenType.GOLEM_WORKSHOP) != null;
    }

    public static Component shortLine(GolemRuleSteps steps, boolean inWorkshop, boolean invite) {
        if (invite) return Tr.c("chat.dynamicvillages.golem.rule.invite", "Invite Magda on the Village Board to get a Golem Workshop.");
        if (!inWorkshop) return steps.workshop()
                ? Tr.c("chat.dynamicvillages.golem.rule.in_workshop", "In a village golems are built in the Golem Workshop.")
                : Tr.c("chat.dynamicvillages.golem.rule.no_workshop", "In a village golems are built in a Golem Workshop. Build one first.");
        return switch (steps.next()) {
            case WORKSHOP -> Tr.c("chat.dynamicvillages.golem.rule.need_workshop",
                    "The golem is still a statue. Build a Golem Workshop first.");
            case SCULPTOR -> Tr.c("chat.dynamicvillages.golem.rule.need_sculptor",
                    "The golem is still a statue. Hire a Golem Sculptor first.");
            case CASTER -> Tr.c("chat.dynamicvillages.golem.rule.need_caster",
                    "The golem is still a statue. A Druid or a Mage has to wake it.");
            case SKILL -> Tr.c("chat.dynamicvillages.golem.rule.need_skill",
                    "The golem is still a statue. Your Golem Sculptor can't look after more golems yet.");
            case NOTHING -> Tr.c("chat.dynamicvillages.golem.rule.ready",
                    "The golem is still a statue. Your Golem Sculptor will have it woken.");
        };
    }

    private static void say(@Nullable ServerPlayer player, Component line) {
        if (player != null) player.displayClientMessage(line, true);
    }

    public static GolemRuleSteps stepsOf(VillageManager village, GolemKind kind) {
        boolean sculptor = false, caster = false;
        int most = 0;
        for (VillagerModel villager : village.getVillagers()) {
            Profession job = villager.brain().profession();
            if (job == Profession.SCULPTOR) {
                sculptor = true;
                most = Math.max(most, SculptorBalance.golemLimit(villager.brain().sculptorSkillLevel()));
            }
            caster |= job == Profession.DRUID || job == Profession.MAGE;
        }
        return new GolemRuleSteps(sculptor, !GolemWorkshops.of(village).isEmpty(), caster, sculptor && GolemCount.living(village.getLevel(), village, kind) >= most);
    }
}
