package com.alex.test.village.building;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.network.GolemWorkshopPayloads;
import com.alex.test.network.GolemWorkshopPayloads.Entry;
import com.alex.test.network.GolemWorkshopPayloads.State;
import com.alex.test.ui.GolemWorkshopMenu;
import com.alex.test.village.VillageDays;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.claims.ClaimLock;
import com.alex.test.village.villagers.builder.project.BuildingNames;
import com.alex.test.village.golem.AncientFinds;
import com.alex.test.village.golem.GolemBook;
import com.alex.test.village.golem.GolemCount;
import com.alex.test.village.golem.GolemCarving;
import com.alex.test.village.golem.GolemHelper;
import com.alex.test.village.golem.GolemHelping;
import com.alex.test.village.golem.GolemKind;
import com.alex.test.village.golem.SmallGolem;
import com.alex.test.village.golem.copper.CopperGolemEntity;
import com.alex.test.village.golem.GolemProject;
import com.alex.test.village.golem.GolemRecord;
import com.alex.test.village.golem.GolemUpgrade;
import com.alex.test.village.golem.upgrade.GolemFitting;
import com.alex.test.village.golem.upgrade.UpgradeWork;
import com.alex.test.village.golem.GolemStatue;
import com.alex.test.village.golem.GolemWaker;
import com.alex.test.village.golem.MendPlace;
import com.alex.test.village.golem.SculptorBalance;
import com.alex.test.village.golem.VillageGolem;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.decoration.ItemFrame;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Opens the Golem Workshop's window, from its token or from the Mayor (12-28), and does what a player asks for in it. */
public final class GolemWorkshopAccess {

    private GolemWorkshopAccess() {}

    /** False when the frame is not the token of a Golem Workshop. */
    public static boolean openFromFrame(ServerPlayer player, ItemFrame frame) {
        if (player.distanceToSqr(frame) >= 64.0) return false;
        VillageManager village = villageOf(player.serverLevel(), frame.getUUID());
        if (village == null) return false;
        open(player, village, (GolemWorkshopBuilding) village.getBuilding(frame.getUUID()), null);
        return true;
    }

    /** Opens it; {@code mayor} is the Mayor it was opened through, wherever the workshop is, or null. */
    public static void open(ServerPlayer player, VillageManager village, GolemWorkshopBuilding workshop, @Nullable MayorEntity mayor) {
        GolemWorkshopMenu.Snapshot snapshot = GolemWorkshopMenu.look(player, village, workshop);
        player.openMenu(new SimpleMenuProvider((id, inventory, ignored) -> new GolemWorkshopMenu(id, inventory, village, workshop, snapshot, mayor), BuildingNames.of(workshop)),
                buffer -> GolemWorkshopMenu.writeOpeningData(buffer, village, workshop, snapshot, mayor));
    }

    @Nullable
    private static VillageManager villageOf(ServerLevel level, UUID frame) {
        for (VillageManager village : VillageManagerRegistry.get(level.getServer()).all()) {
            if (village.getLevel() == level && village.getBuilding(frame) instanceof GolemWorkshopBuilding) return village;
        }
        return null;
    }

    /** Only from the window itself: it knows whether the player still stands at the token or at the Mayor. */
    public static void answer(ServerPlayer player, GolemWorkshopPayloads.Ask ask) {
        if (!(player.containerMenu instanceof GolemWorkshopMenu menu) || !menu.frameId().equals(ask.frame()) || !menu.stillValid(player)) return;
        ServerLevel level = player.serverLevel();
        VillageManager village = menu.village();
        if (village == null) return;
        if (ClaimLock.mayIn(player, village, ClaimLock.Act.MANAGE)) {
            GolemBook book = GolemBook.get(level.getServer());
            AbstractGolem golem = level.getEntity(ask.golem()) instanceof AbstractGolem one && one.isAlive() && villageOf(one) == village ? one : null;
            if (ask.wish() == GolemWorkshopPayloads.Wish.CALL_HOME) {
                if (golem != null && golem.getHealth() < golem.getMaxHealth()) {
                    if (golem instanceof IronGolem iron) VillageGolem.of(iron).wish(VillageGolem.Wish.MEND);
                    else if (SmallGolem.of(golem) instanceof SmallGolem small) small.callHome(true);
                }
            } else if (ask.wish() == GolemWorkshopPayloads.Wish.HELPER) {
                GolemHelper helper = GolemHelper.byName(ask.name());
                if (helper != GolemHelper.NONE && !GolemHelping.livesHere(village, helper)) helper = null;
                GolemStatue statue = book.statue(ask.golem());
                if (helper != null && ask.golem().equals(GolemWorkshopPayloads.NEXT_GOLEM)) book.setNextHelper(village.getVillageId(), helper);
                else if (helper != null && statue != null && statue.village().equals(village.getVillageId()) && statue.kind() == GolemKind.IRON && statue.helper() != helper) {
                    book.askFor(statue, helper);
                    GolemHelping.askedAnew(statue.id());
                }
            } else if (ask.wish() == GolemWorkshopPayloads.Wish.UPGRADE) {
                GolemUpgrade upgrade = GolemUpgrade.byName(ask.name());
                if (upgrade != null && GolemFitting.mayBegin(book, village.getVillageId(), ask.golem(), upgrade)) {
                    // One that was a Colossus before it fell only needs the ceremony again.
                    boolean again = upgrade == GolemUpgrade.COLOSSUS && book.record(village.getVillageId(), ask.golem()).wasColossus();
                    book.setProject(village.getVillageId(), new GolemProject(ask.golem(), upgrade, again ? upgrade.sittings() : 0, -1));
                }
            } else if (ask.wish() == GolemWorkshopPayloads.Wish.STOP_UPGRADE) {
                GolemProject project = book.project(village.getVillageId());
                if (project != null && project.golem().equals(ask.golem())) {
                    book.setProject(village.getVillageId(), null);
                    GolemFitting.cancel(village.getVillageId());
                }
            } else {
                String name = StringUtil.filterText(ask.name()).strip();
                GolemStatue statue = book.statue(ask.golem());
                GolemRecord record = book.record(village.getVillageId(), ask.golem());
                if (statue != null && statue.village().equals(village.getVillageId())) book.name(statue, name);
                // It may live in another village by now, or be in another dimension: still this village's golem.
                AbstractGolem there = golem != null || record == null ? golem : inAnyLevel(level.getServer(), ask.golem());
                if (record != null && there == null && record.state() == GolemRecord.State.ALIVE) record.renameLater(name);
                else if (record != null) record.setName(name);
                if (there != null) there.setCustomName(name.isEmpty() ? null : Component.literal(name));
            }
        }
        menu.refresh(player);
    }

    @Nullable
    private static AbstractGolem inAnyLevel(net.minecraft.server.MinecraftServer server, java.util.UUID id) {
        for (ServerLevel level : server.getAllLevels()) if (level.getEntity(id) instanceof AbstractGolem golem && golem.isAlive()) return golem;
        return null;
    }

    /** The village's golems as this player may see and change them. */
    public static GolemWorkshopPayloads.Show golems(ServerPlayer player, VillageManager village) {
        ServerLevel level = player.serverLevel();
        GolemBook book = GolemBook.get(level.getServer());
        List<Entry> all = new ArrayList<>();
        Set<UUID> known = new HashSet<>();
        int living = 0, snow = 0, copper = 0;
        all.add(new Entry(GolemWorkshopPayloads.NEXT_GOLEM, State.NEXT, "", -1, 0, 0, 0, (byte) 0, (byte) book.nextHelper(village.getVillageId()).ordinal(), false, false,
                0, -1, List.of(), "", "", 0, 0, 0, false, (byte) 0, 0, false, false, (byte) 0, false, (byte) 0));
        int pieces = book.ancientPieces(village.getVillageId());
        if (pieces != 0 && pieces != AncientFinds.ALL) all.add(new Entry(GolemWorkshopPayloads.OLD_GOLEM, State.PIECES, "", -1, 0, 0, 0, (byte) 0, (byte) 0, false, false,
                0, -1, List.of(), "", "", 0, 0, 0, false, (byte) 0, 0, false, false, (byte) 0, true, (byte) 0));
        for (GolemRecord record : book.records(village.getVillageId())) {
            known.add(record.golem());
            if (record.isAway()) {
                // The one they work on stays in the list: only there the player can stop the work.
                GolemProject project = book.project(village.getVillageId());
                if (project != null && project.golem().equals(record.golem())) all.add(entry(level, village, record, null));
                continue;
            }
            if (record.state() == GolemRecord.State.ALIVE) {
                switch (record.kind()) {
                    case IRON -> living += record.isAncient() ? 0 : 1;
                    case SNOW -> snow++;
                    case COPPER -> copper++;
                }
            }
            all.add(entry(level, village, record, level.getEntity(record.golem()) instanceof AbstractGolem golem && golem.isAlive() ? golem : null));
        }
        for (IronGolem golem : level.getEntities(EntityType.IRON_GOLEM, IronGolem::isAlive)) {
            if (known.contains(golem.getUUID()) || VillageGolem.of(golem).village() != village || !village.contains(golem.blockPosition())) continue;
            // One another village has made and still has a place for does not take one here (GolemCount).
            if (!GolemCount.isAnothers(level, village, golem.getUUID())) living++;
            all.add(entry(level, village, null, golem));
        }
        for (GolemStatue statue : book.statues(village.getVillageId())) {
            // Nobody works on one outside a workshop.
            if (!statue.isReady() && !com.alex.test.village.golem.workshop.GolemWorkshops.isInOne(village, statue.base())) continue;
            GolemRecord fallen = statue.core() == null ? null : book.record(village.getVillageId(), statue.core());
            // It is in the list already, as the one that fell.
            String name = statue.name().isEmpty() && fallen != null ? fallen.name() : statue.name();
            if (fallen != null) all.removeIf(e -> e.id().equals(fallen.golem()));
            // Without a new helper one that fell stays what it was (GolemStatues.wake).
            GolemHelper helper = statue.helper() == GolemHelper.NONE && fallen != null ? fallen.helper() : statue.helper();
            all.add(new Entry(statue.id(), State.STATUE, name, -1, 0, 0, statue.shaped() * 100 / GolemCarving.WHOLE, (byte) GolemWaker.NONE.ordinal(), (byte) helper.ordinal(), statue.helps() > 0,
                    statue.isReady() && GolemHelping.waitsForHelper(village, statue),
                    fallen == null ? 0 : fallen.seams(), -1, List.of(), "", "", 0, 0, 0, false, (byte) statue.kind().ordinal(), fallen == null ? 0 : fallen.upgrades(), false, false, (byte) 0, fallen != null && fallen.isAncient(), (byte) 0));
        }
        int jobs = 0;
        for (GolemHelper helper : GolemHelper.values()) if (GolemHelping.livesHere(village, helper)) jobs |= 1 << helper.ordinal();
        int limit = 0;
        for (VillagerModel villager : village.getVillagers()) {
            if (villager.brain().profession() != Profession.SCULPTOR) continue;
            limit = Math.max(limit, SculptorBalance.golemLimit(villager.brain().sculptorSkillLevel()));
        }
        return new GolemWorkshopPayloads.Show(limit, living, snow, copper, ClaimLock.mayIn(player, village, ClaimLock.Act.MANAGE), MendPlace.hasMender(village), jobs, level(village), pieces, project(village, level), means(village, level), all);
    }

    private static int level(VillageManager village) {
        return GolemFitting.bestSculptor(village);
    }

    private static GolemWorkshopPayloads.Project project(VillageManager village, ServerLevel level) {
        GolemProject project = GolemBook.get(level.getServer()).project(village.getVillageId());
        if (project == null) return new GolemWorkshopPayloads.Project(GolemWorkshopPayloads.NEXT_GOLEM, (byte) -1, 0, false, (byte) 0);
        return new GolemWorkshopPayloads.Project(project.golem(), (byte) project.upgrade().ordinal(), project.sittings(), GolemFitting.isOn(village.getVillageId()),
                (byte) GolemFitting.trouble(village, level, project, null, level(village)).ordinal());
    }

    private static List<GolemWorkshopPayloads.Means> means(VillageManager village, ServerLevel level) {
        List<GolemWorkshopPayloads.Means> all = new ArrayList<>();
        for (GolemUpgrade upgrade : GolemUpgrade.values()) {
            List<Integer> have = new ArrayList<>();
            for (UpgradeWork.Cost cost : UpgradeWork.whole(upgrade, false)) have.add(UpgradeWork.have(cost, village, level));
            all.add(new GolemWorkshopPayloads.Means(GolemFitting.missing(village, upgrade), have));
        }
        return all;
    }

    /** The village one of our golems lives in, or null. */
    @Nullable
    private static VillageManager villageOf(AbstractGolem golem) {
        return golem instanceof IronGolem iron && VillageGolem.isIronGolem(iron) ? VillageGolem.of(iron).village()
                : SmallGolem.of(golem) instanceof SmallGolem small ? small.village() : null;
    }

    private static Entry entry(ServerLevel level, VillageManager village, @Nullable GolemRecord record, @Nullable AbstractGolem golem) {
        VillageGolem own = golem instanceof IronGolem iron ? VillageGolem.of(iron) : null;
        GolemKind kind = record != null ? record.kind() : GolemKind.IRON;
        boolean fell = record != null && record.state() == GolemRecord.State.CORE;
        String name = golem != null && golem.getCustomName() != null ? golem.getCustomName().getString() : record != null ? record.name() : "";
        UUID friendId = own != null ? own.friend() : record.friend();
        String friend = friendId != null && level.getEntity(friendId) instanceof NpcEntity npc && npc.givenName() != null ? npc.givenName() : "";
        String flower = own != null ? BuiltInRegistries.ITEM.getKey(own.flower()).toString() : record.flower();
        return new Entry(record != null ? record.golem() : golem.getUUID(), fell ? State.CORE : golem == null ? State.FAR : State.ALIVE, name,
                golem == null ? -1 : golem.getId(), golem == null ? 0 : golem.getHealth(), golem != null ? golem.getMaxHealth() : kind == GolemKind.SNOW ? (float) SculptorBalance.SNOW_HEALTH : kind == GolemKind.COPPER ? SculptorBalance.COPPER_HEALTH : (record.helper() == GolemHelper.BLACKSMITH ? 130 : 100)
                        + ((record.upgrades() & GolemUpgrade.COLOSSUS.bit()) != 0 ? (float) SculptorBalance.COLOSSUS_HEALTH : 0), 0,
                (byte) (record != null ? record.waker() : own.waker()).ordinal(), (byte) (record != null ? record.helper() : own.helper()).ordinal(), false, false, record != null ? record.seams() : own.seams(),
                record == null || record.isUnearthed() ? -1 : (int) Math.max(0, VillageDays.dayIndex(level.getDayTime()) - record.madeDay()),
                record == null ? List.of() : record.madeBy(), friend, flower,
                (record == null ? 0 : record.count(GolemRecord.Count.FLOWERS)) + (own == null ? 0 : own.flowersGiven()),
                record == null ? 0 : record.count(GolemRecord.Count.FIGHTS), record == null ? 0 : record.count(GolemRecord.Count.MENDED),
                golem != null && MendPlace.of(golem) != null && !(golem instanceof CopperGolemEntity here && here.isSeenToOnTheSpot()), (byte) kind.ordinal(), record != null ? record.upgrades() : 0, record != null && kind == GolemKind.IRON,
                record != null && record.wasColossus(), golem instanceof CopperGolemEntity one ? (byte) (one.isFrozenStiff() ? one.isWaxed() ? 9 : 8 : one.age().ordinal() + (one.isWaxed() ? 4 : 0)) : 0,
                record != null && record.isAncient(), (byte) com.alex.test.village.golem.GolemDoing.of(golem).ordinal());
    }
}
