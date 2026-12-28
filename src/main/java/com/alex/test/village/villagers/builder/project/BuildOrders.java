package com.alex.test.village.villagers.builder.project;

import com.alex.test.DynamicVillages;
import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.network.BuildOrderPayloads;
import com.alex.test.ui.BuilderDeskMenu;
import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.building.StorageInventory;
import com.alex.test.village.villagers.builder.blueprint.Blueprint;
import com.alex.test.village.villagers.builder.blueprint.BlueprintException;
import com.alex.test.village.villagers.builder.blueprint.BlueprintMaterials;
import com.alex.test.village.villagers.builder.blueprint.BlueprintReader;
import com.alex.test.village.villagers.builder.blueprint.BlueprintWriter;
import com.alex.test.village.villagers.builder.craft.MaterialPlanner;
import com.alex.test.village.villagers.builder.craft.RecipeBook;
import com.alex.test.village.villagers.builder.plan.BuilderPlans;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.tradesman.settings.TradesmanSalePolicy;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Ordering a build: the player sent a blueprint file ({@link BlueprintUploads}) and the
 * spot. The file is read, turned and written again off the server thread; the spot is
 * checked on it (border, height, buildings, other orders, loaded chunks, at most
 * {@link BuildProjects#MAX_PER_VILLAGE}); then the file is stored and the project added.
 * Nobody builds projects yet: they wait and show as outlines.
 */
public final class BuildOrders {
    private BuildOrders() {}

    /** Players with an order on its way; one at a time. */
    private static final Set<UUID> PENDING = new HashSet<>();
    /** The most cells of a finished order looked at each time its list is shown. */
    private static final int MOST_LOOKED_AT = 4096;

    /** The turned blueprint, its column heights and how many blocks it places. */
    private record Prepared(String name, int sizeX, int sizeY, int sizeZ, int[] low, int[] high, int blocks,
                            Blueprint turned, byte[] bytes) {}

    /**
     * May this player order for this Builder: the Builder is loaded and still a Builder, the
     * player may use its settings, and either its desk is open or the player holds a plan for it.
     */
    @Nullable
    public static NpcEntity builderFor(ServerPlayer player, int villagerId) {
        BuilderPlans.Plan plan = planFor(player, villagerId);
        if (!(entityOf(player, villagerId, plan) instanceof NpcEntity npc) || !npc.isAlive()
                || npc.getProfession() != Profession.BUILDER || !npc.canPlayerAccessSettings(player)) {
            return null;
        }
        if (plan != null) return npc;
        return player.containerMenu instanceof BuilderDeskMenu desk && desk.villagerId() == villagerId ? npc : null;
    }

    /** The player's plan for placing, when it was handed out for this Builder; else null. */
    @Nullable
    private static BuilderPlans.Plan planFor(ServerPlayer player, int villagerId) {
        BuilderPlans.Plan plan = BuilderPlans.active(player);
        return plan != null && !plan.copy && plan.villagerId == villagerId ? plan : null;
    }

    /** The Builder a plan or an open desk names. A plan outlives his entity number: he gets a new one each time he is loaded. */
    @Nullable
    private static net.minecraft.world.entity.Entity entityOf(ServerPlayer player, int villagerId, @Nullable BuilderPlans.Plan plan) {
        return plan != null ? player.serverLevel().getEntity(plan.villagerUuid) : player.serverLevel().getEntity(villagerId);
    }

    /** The Builder (null when it is out of sight) and its village, for an order or a storage count. */
    public record Target(@Nullable NpcEntity villager, VillageManager village) {}

    /**
     * Whose village an order goes to. A loaded Builder is checked as in {@link #builderFor}.
     * A Builder out of sight still works for a player holding its plan: the plan keeps the
     * village it was handed out in.
     */
    @Nullable
    public static Target targetFor(ServerPlayer player, int villagerId) {
        BuilderPlans.Plan plan = planFor(player, villagerId);
        if (entityOf(player, villagerId, plan) instanceof NpcEntity) {
            NpcEntity villager = builderFor(player, villagerId);
            VillageManager village = villager == null ? null : TradesmanSalePolicy.villageOf(villager);
            return village == null ? null : new Target(villager, village);
        }
        if (plan == null || plan.villageId == null) return null;
        VillageManager village = com.alex.test.village.VillageManagerRegistry.get(player.server).get(plan.villageId);
        // Village claims round 7c: as builderFor, only the owner and their Officers order (the plan may predate a rank change).
        if (village == null || !com.alex.test.village.claims.ClaimLock.mayIn(player, village,
                com.alex.test.village.claims.ClaimLock.Act.MANAGE)) return null;
        return new Target(null, village);
    }

    /**
     * How many of each item the village storage would give the Builder for one more order (after the player's
     * reserves): what the orders already waiting need of it comes off.
     */
    public static int[] storageCounts(ServerPlayer player, int villagerId, List<net.minecraft.world.item.Item> items) {
        Target target = targetFor(player, villagerId);
        if (target == null) return new int[0];
        Map<Item, Integer> before = neededBefore(player.server, target, null);
        int[] out = new int[items.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = left(target, player.serverLevel(), items.get(i), before.getOrDefault(items.get(i), 0)).stored();
        }
        return out;
    }

    /** What is there of one block for an order: in storage, in the Builder's pack, and given by players. */
    private record Left(int stored, int carried, int given) {}

    /** What is there of {@code item} once {@code before} of it went into other orders: he uses his pack first, then given ones, then storage. */
    private static Left left(Target target, ServerLevel level, Item item, int before) {
        int carried = target.villager() == null ? 0 : carried(target.villager(), item);
        int given = GivenBlocks.get(level.getServer()).count(target.village().getVillageId(), item);
        int stored = stored(target.village(), level, item);
        int off = Math.min(before, carried);
        carried -= off;
        before -= off;
        off = Math.min(before, given);
        given -= off;
        before -= off;
        return new Left(Math.max(0, stored - before), carried, given);
    }

    /**
     * What the orders that come before {@code project} still need, by item (null: all of them, for one more order).
     * Not those that are paused, and none with Free Building on: he takes nothing for them.
     */
    private static Map<Item, Integer> neededBefore(MinecraftServer server, Target target, @Nullable BuildProjects.Project project) {
        Map<Item, Integer> all = new HashMap<>();
        if (target.villager() != null && FreeBuild.owner(target.villager()) != null) return all;
        for (BuildProjects.Project order : BuildProjects.get(server).forVillage(target.village().getVillageId())) {
            if (order == project) break;
            if (order.paused) continue;
            // Its site not counted yet: all its cells count as missing until they were looked at, which is right for a new one.
            SiteTally tally = SiteTally.of(server, order);
            if (tally != null) tally.missing().forEach((item, n) -> all.merge(item, n, Integer::sum));
        }
        return all;
    }

    /**
     * How many of {@code item} a Builder may take from the village's storage: the village's own
     * (a player's blocks in a chest don't count), less what the Stock tab holds back. Whatever does for
     * it counts too ({@link BuildItems#all}).
     */
    public static int stored(VillageManager village, ServerLevel level, net.minecraft.world.item.Item item) {
        int total = 0;
        for (Item one : BuildItems.all(item)) total += storedOf(village, level, one);
        return total;
    }

    /** {@link #stored} of exactly this item. */
    public static int storedOf(VillageManager village, ServerLevel level, net.minecraft.world.item.Item item) {
        com.alex.test.village.economy.StockReserves reserves = com.alex.test.village.economy.StockReserves.get(level.getServer());
        // free() is "no limit" when nothing is held back, so the real count caps it.
        return Math.max(0, Math.min(reserves.villageTotal(village, level, item),
                reserves.free(village, level, item, Profession.BUILDER)));
    }

    /** {@code give}: the order also takes the blocks it needs from the player's inventory once it is added. */
    public static void order(ServerPlayer player, int villagerId, int uploadId, String name, BlockPos origin,
                             Rotation rotation, Mirror mirror, boolean give) {
        Target target = targetFor(player, villagerId);
        if (target == null) {
            refuse(player, uploadId, "Open the Builder's desk, or hold the Builder's plan, to order a build.");
            return;
        }
        byte[] bytes = BlueprintUploads.take(player, uploadId);
        if (bytes == null) {
            refuse(player, uploadId, "The blueprint did not arrive. Try again.");
            return;
        }
        VillageManager village = target.village();
        if (village.borderBounds() == null) {
            refuse(player, uploadId, "This Builder has no village with a border.");
            return;
        }
        if (BuildProjects.get(player.server).forVillage(village.getVillageId()).size() >= BuildProjects.MAX_PER_VILLAGE) {
            refuse(player, uploadId, tooMany());
            return;
        }
        if (!PENDING.add(player.getUUID())) {
            refuse(player, uploadId, "Your last order is still being checked.");
            return;
        }
        MinecraftServer server = player.server;
        UUID playerId = player.getUUID();
        CompletableFuture.supplyAsync(() -> prepare(bytes, name, rotation, mirror), Util.backgroundExecutor())
                .whenCompleteAsync((prepared, error) -> {
                    ServerPlayer online = server.getPlayerList().getPlayer(playerId);
                    if (error != null || online == null) {
                        PENDING.remove(playerId);
                        if (online != null) refuse(online, uploadId, failure(error));
                        return;
                    }
                    finish(online, uploadId, villagerId, origin, prepared, give);
                }, server);
    }

    private static Prepared prepare(byte[] bytes, String name, Rotation rotation, Mirror mirror) {
        try {
            Blueprint turned = BlueprintReader.read(bytes, name).transformed(rotation, mirror);
            int sx = turned.sizeX(), sy = turned.sizeY(), sz = turned.sizeZ();
            int[] low = new int[sx * sz], high = new int[sx * sz];
            java.util.Arrays.fill(low, -1);
            for (int y = 0; y < sy; y++) {
                for (int z = 0; z < sz; z++) {
                    for (int x = 0; x < sx; x++) {
                        if (turned.paletteIndexAt(x, y, z) == Blueprint.VOID) continue;
                        int column = z * sx + x;
                        if (low[column] < 0) low[column] = y;
                        high[column] = y;
                    }
                }
            }
            BlueprintMaterials.Result materials = BlueprintMaterials.count(turned);
            byte[] saved = BlueprintWriter.toBytes(turned);
            // Read back before the order is taken: one the Builder can't read would only stand on the desk.
            if (!BlueprintMaterials.count(BlueprintReader.read(saved, name)).items().equals(materials.items())) {
                throw new BlueprintException("This blueprint can't be saved with the world, so it can't be ordered.");
            }
            return new Prepared(shortName(name), sx, sy, sz, low, high, materials.total(), turned, saved);
        } catch (BlueprintException e) {
            throw new CompletionException(e);
        } catch (IOException e) {
            throw new CompletionException(e);
        }
    }

    /** Server thread: checks the spot again with the turned blueprint, then stores and adds it. */
    private static void finish(ServerPlayer player, int uploadId, int villagerId, BlockPos origin, Prepared prepared,
                               boolean give) {
        Target target = targetFor(player, villagerId);
        VillageManager village = target == null ? null : target.village();
        if (village == null) {
            PENDING.remove(player.getUUID());
            refuse(player, uploadId, "The Builder can't take this order now. Open its desk and try again.");
            return;
        }
        ServerLevel level = player.serverLevel();
        BuildProjects projects = BuildProjects.get(player.server);
        String refused = check(level, village, projects, origin, prepared);
        if (refused != null) {
            PENDING.remove(player.getUUID());
            refuse(player, uploadId, refused);
            return;
        }
        UUID villageId = village.getVillageId();
        String dimension = level.dimension().location().toString();
        UUID playerId = player.getUUID();
        MinecraftServer server = player.server;
        BlueprintStore.save(server, prepared.bytes()).whenCompleteAsync((hash, error) -> {
            PENDING.remove(playerId);
            ServerPlayer online = server.getPlayerList().getPlayer(playerId);
            if (error != null) {
                if (online != null) refuse(online, uploadId, "The blueprint could not be saved with the world.");
                return;
            }
            // Checked again: another order may have landed while the file was written.
            BlockPos max = origin.offset(prepared.sizeX() - 1, prepared.sizeY() - 1, prepared.sizeZ() - 1);
            BuildProjects.Project clash = projects.overlapping(dimension, origin, max);
            if (clash != null || projects.forVillage(villageId).size() >= BuildProjects.MAX_PER_VILLAGE) {
                if (online != null) refuse(online, uploadId, clash != null ? overlaps(clash) : tooMany());
                return;
            }
            BuildProjects.Project project = new BuildProjects.Project(UUID.randomUUID(), villageId, dimension,
                    prepared.name(), hash, origin, prepared.sizeX(), prepared.sizeY(), prepared.sizeZ(),
                    prepared.blocks(), playerId, level.getGameTime());
            for (Building building : village.getBuildings()) {
                if (building.hasShell() && project.overlaps(building.shellMin(), building.shellMax())) {
                    project.older.add(building.getItemFrameId());
                }
            }
            projects.add(project);
            // Read back from the saved file right away (not the copy in hand: the Builder must build what was saved).
            ProjectBlueprints.get(server, hash);
            DynamicVillages.LOGGER.info("[Builder] {} ordered {} at {} ({} blocks)",
                    online != null ? online.getGameProfile().getName() : playerId, prepared.name(), origin.toShortString(),
                    prepared.blocks());
            if (online != null) {
                BuilderPlans.Plan plan = BuilderPlans.active(online);
                if (plan != null && !plan.copy) BuilderPlans.end(online, null);
                String answer = "Ordered: " + prepared.name() + ". It waits for the Builder.";
                // "Give my blocks" was ticked: only now, so a refused order takes nothing.
                if (give) {
                    // Only what is missing there: blocks that already stand right are not asked for.
                    Gave gave = giveFromInventory(online, village, target.villager(), project,
                            SiteTally.missingAt(level, origin, prepared.turned()));
                    answer = gave.total() > 0
                            ? String.format(java.util.Locale.ROOT, "Ordered: %s, with %,d of your blocks.",
                                    prepared.name(), gave.total())
                            : "Ordered: " + prepared.name() + (gave.wanted() ? ". You carry none of its blocks."
                                    : ". Blocks given before cover it.");
                }
                PacketDistributor.sendToPlayer(online, new BuildOrderPayloads.OrderResult(uploadId, true, answer, project.id));
            }
            changed(server, villageId);
        }, server);
    }

    /** Why the turned blueprint cannot go at {@code origin}, or null when it can. */
    @Nullable
    private static String check(ServerLevel level, VillageManager village, BuildProjects projects, BlockPos origin,
                                Prepared prepared) {
        AABB border = village.borderBounds();
        if (border == null) return "This village has no border yet.";
        int ox = origin.getX(), oy = origin.getY(), oz = origin.getZ();
        int sx = prepared.sizeX(), sy = prepared.sizeY(), sz = prepared.sizeZ();
        if (oy < level.getMinBuildHeight() || oy + sy > level.getMaxBuildHeight()) {
            return "It would stick out of the world there (too high or too low).";
        }
        for (int cx = ox >> 4; cx <= (ox + sx - 1) >> 4; cx++) {
            for (int cz = oz >> 4; cz <= (oz + sz - 1) >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) return "Part of that spot is not loaded. Go closer and try again.";
            }
        }
        if (projects.forVillage(village.getVillageId()).size() >= BuildProjects.MAX_PER_VILLAGE) return tooMany();
        BuildProjects.Project clash = projects.overlapping(level.dimension().location().toString(), origin,
                origin.offset(sx - 1, sy - 1, sz - 1));
        if (clash != null) return overlaps(clash);
        int minX = (int) Math.floor(border.minX), maxX = (int) Math.floor(border.maxX);
        int minZ = (int) Math.floor(border.minZ), maxZ = (int) Math.floor(border.maxZ);
        List<Building> near = new ArrayList<>();
        for (Building building : village.getBuildings()) {
            BlockPos lo = building.shellMin(), hi = building.shellMax();
            if (hi.getX() >= ox && lo.getX() < ox + sx && hi.getZ() >= oz && lo.getZ() < oz + sz) near.add(building);
        }
        for (int z = 0; z < sz; z++) {
            for (int x = 0; x < sx; x++) {
                int column = z * sx + x;
                if (prepared.low()[column] < 0) continue;
                int wx = ox + x, wz = oz + z;
                if (wx < minX || wx > maxX || wz < minZ || wz > maxZ) return "Part of it is outside the village border.";
                int y0 = oy + prepared.low()[column], y1 = oy + prepared.high()[column];
                for (Building building : near) {
                    BlockPos lo = building.shellMin(), hi = building.shellMax();
                    if (wx < lo.getX() || wx > hi.getX() || wz < lo.getZ() || wz > hi.getZ()) continue;
                    if (Math.max(y0, lo.getY()) <= Math.min(y1, hi.getY())) {
                        return "It sits on the " + building.getDisplayName() + ".";
                    }
                }
            }
        }
        return null;
    }

    /** From the desk's Projects tab: pause or resume (toggle), move up or down, or give the player's blocks. */
    public static void act(ServerPlayer player, int villagerId, UUID projectId, int action) {
        NpcEntity builder = builderFor(player, villagerId);
        if (!(player.containerMenu instanceof BuilderDeskMenu desk) || desk.villagerId() != villagerId
                || builder == null) {
            return;
        }
        UUID villageId = desk.snapshot().villageId();
        BuildProjects projects = BuildProjects.get(player.server);
        if (action == BuildOrderPayloads.RETRY) {
            tryAgain(player, villageId, projects.finishedById(projectId));
            return;
        }
        BuildProjects.Project project = projects.byId(projectId);
        if (project == null || villageId == null || !project.villageId.equals(villageId)) return;
        switch (action) {
            case BuildOrderPayloads.PAUSE -> {
                project.paused = !project.paused;
                project.waitUntil = 0;
                project.lookAgain();
                project.status = project.paused ? BuildStatus.PAUSED : BuildStatus.WAITING;
                projects.touched();
            }
            case BuildOrderPayloads.UP -> projects.move(projectId, -1);
            case BuildOrderPayloads.DOWN -> projects.move(projectId, 1);
            case BuildOrderPayloads.GIVE -> {
                if (!giveForOrder(player, builder, project)) return;
            }
            default -> { return; }
        }
        changed(player.server, villageId);
    }

    /** A finished order's blocks that were left out once more; the order takes a place and its spot again. */
    private static void tryAgain(ServerPlayer player, @Nullable UUID villageId, @Nullable BuildProjects.Project done) {
        if (done == null || !done.villageId.equals(villageId) || done.missed.length == 0) return;
        BuildProjects projects = BuildProjects.get(player.server);
        BuildProjects.Project clash = projects.overlapping(done.dimension, done.origin, done.max());
        if (clash != null || projects.forVillage(villageId).size() >= BuildProjects.MAX_PER_VILLAGE) {
            notice(player, false, clash != null ? overlaps(clash) : tooMany());
            return;
        }
        projects.reopen(done);
        notice(player, true, "The Builder will try the missing blocks of " + done.name + " again.");
        changed(player.server, villageId);
    }

    /** From the desk's Projects tab: cancel one of this village's orders, or take a finished one off the list. */
    public static void cancel(ServerPlayer player, int villagerId, UUID projectId) {
        if (!(player.containerMenu instanceof BuilderDeskMenu desk) || desk.villagerId() != villagerId
                || builderFor(player, villagerId) == null) {
            return;
        }
        UUID villageId = desk.snapshot().villageId();
        BuildProjects projects = BuildProjects.get(player.server);
        BuildProjects.Project project = null;
        for (BuildProjects.Project p : projects.forVillage(villageId == null ? new UUID(0, 0) : villageId)) {
            if (p.id.equals(projectId)) project = p;
        }
        if (project == null) {
            BuildProjects.Project done = projects.finishedById(projectId);
            if (done == null || !done.villageId.equals(villageId)) return;
            projects.close(done);
            if (!projects.fileUsed(done.fileHash)) ProjectBlueprints.forget(done.fileHash);
            changed(player.server, villageId);
            return;
        }
        projects.remove(projectId);
        DynamicVillages.LOGGER.info("[Builder] {} cancelled {} at {}", player.getGameProfile().getName(), project.name,
                project.origin.toShortString());
        changed(player.server, villageId);
    }

    // =========================================================================
    // Blocks players give
    // =========================================================================

    /**
     * A player right-clicks the Builder holding blocks an order of its village still needs, or the
     * block of stairs or slabs an order still lacks: the Builder takes what is still missing into
     * the village's {@link GivenBlocks} (they stay the player's) and makes the stairs from them
     * itself. False when it takes nothing; the villager screen opens as usual then.
     */
    public static boolean giveFromHand(NpcEntity builder, ServerPlayer player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        VillageManager village = held.isEmpty() ? null : TradesmanSalePolicy.villageOf(builder);
        if (village == null) return false;
        MinecraftServer server = player.server;
        Item item = held.getItem(), counted = BuildItems.counted(item);
        String name = held.getHoverName().getString();
        List<BuildProjects.Project> orders = BuildProjects.get(server).forVillage(village.getVillageId());
        int needed = 0;
        boolean counting = false;
        BuildProjects.Project first = null;
        for (BuildProjects.Project project : orders) {
            SiteTally tally = SiteTally.ready(server, project);
            if (tally == null) counting |= !ProjectBlueprints.failed(project.fileHash);
            int still = tally == null ? 0 : tally.missing(counted);
            if (still > 0 && first == null) first = project;
            needed += still;
        }
        // Also as the block of stairs or slabs the orders lack: the Builder makes those from it.
        ServerLevel level = player.serverLevel();
        Map<Item, Integer> all = orders.isEmpty() || !(item instanceof BlockItem) ? Map.of()
                : ordersStillNeed(server, village.getVillageId(), null);
        int forMaking = forMaking(level, village, builder, all, item);
        Item makes = forMaking > 0 ? madeFrom(level, village, builder, all, item) : null;
        if (first == null && makes == null) {
            // Only a block gets an answer: with a sword or bread in hand the screen just opens.
            if (!orders.isEmpty() && item instanceof BlockItem) {
                say(player, counting ? "The Builder is still counting what it needs. Try again in a moment."
                        : "The Builder doesn't need " + name + " for any order");
            }
            return false;
        }
        if (com.alex.test.village.tokens.VillageTokenBinding.isBound(held)) {
            say(player, "These are the village's " + name + ": put them in storage and the Builder fetches them");
            return false;
        }
        if (!held.getComponentsPatch().isEmpty() || held.isDamageableItem()) {
            say(player, "The Builder takes only plain blocks, nothing named or marked");
            return false;
        }
        GivenBlocks given = GivenBlocks.get(server);
        int missing = needed + forMaking - given.count(village.getVillageId(), counted) - carried(builder, counted);
        if (missing <= 0) {
            say(player, "The Builder already has enough " + name + " for its orders");
            return false;
        }
        int amount = Math.min(missing, held.getCount());
        held.shrink(amount);
        given.add(village.getVillageId(), player.getUUID(), item, amount);
        com.alex.test.village.brain.DiaryPlayer.blocks(builder, player, item);
        if (first != null) {
            say(player, "The Builder took " + amount + " " + name + " for " + first.name
                    + (missing > amount ? " (needs " + (missing - amount) + " more)" : ""));
        } else {
            MutableComponent line = Tr.c("chat.dynamicvillages.builder.took_to_make", "The Builder took %1$s %2$s to make %3$s",
                    amount, name, new ItemStack(makes).getHoverName());
            if (missing > amount) {
                line.append(Tr.c("chat.dynamicvillages.builder.needs_more", " (needs %s more)", missing - amount));
            }
            player.displayClientMessage(line, true);
        }
        player.level().playSound(null, builder.getX(), builder.getY(), builder.getZ(), SoundEvents.ITEM_PICKUP,
                SoundSource.NEUTRAL, 0.4F, 1.2F);
        DynamicVillages.LOGGER.info("[Builder] {} gave {} {} for {}", player.getGameProfile().getName(), amount,
                name, first != null ? first.name : "making " + RecipeBook.id(makes));
        changed(server, village.getVillageId());
        return true;
    }

    // =========================================================================
    // The block of stairs and slabs
    // =========================================================================

    /** Stairs and slabs: a player may give their block instead, and the Builder makes them from it. */
    private static boolean madeOfOneBlock(Item item) {
        ItemStack stack = new ItemStack(item);
        return stack.is(ItemTags.STAIRS) || stack.is(ItemTags.SLABS);
    }

    /**
     * Of stairs or slab {@code item}, what the orders ({@code all}, still needed by item) lack that
     * nobody gave, the Builder doesn't carry and storage doesn't hold: what it would make from a
     * player's given blocks (BuildSiteWork makes from given blocks before the village's goods).
     */
    private static int lacking(ServerLevel level, VillageManager village, @Nullable NpcEntity builder,
                               Map<Item, Integer> all, Item item) {
        return all.getOrDefault(item, 0) - GivenBlocks.get(level.getServer()).count(village.getVillageId(), item)
                - (builder == null ? 0 : carried(builder, item)) - stored(village, level, item);
    }

    /**
     * How many of {@code base} would make the stairs and slabs the orders lack, at vanilla ratios
     * by the storage rooms' stations (6 for 4 stairs at the table, 1 for 1 at a stonecutter; slabs
     * 3 for 6, 1 for 2). Not counted: what is needed as {@code base} itself, nor what was given.
     * None of what the Builder never makes blocks from (food, valuables, the mod's items).
     */
    private static int forMaking(ServerLevel level, VillageManager village, @Nullable NpcEntity builder,
                                 Map<Item, Integer> all, Item base) {
        if (all.isEmpty() || RecipeBook.never(base) || RecipeBook.valuable(base)) return 0;
        MaterialPlanner.Book book = RecipeBook.withoutSmelting(level.getServer());
        MaterialPlanner.Stations stations = RecipeBook.stations(village);
        String baseId = RecipeBook.id(base);
        int total = 0;
        for (Item item : all.keySet()) {
            if (!madeOfOneBlock(item)) continue;
            total += MaterialPlanner.baseFor(book, stations, RecipeBook.id(item), baseId,
                    lacking(level, village, builder, all, item));
        }
        return total;
    }

    /** The first stairs or slab the orders lack that {@code base} makes, for the player's message; or null. */
    @Nullable
    private static Item madeFrom(ServerLevel level, VillageManager village, @Nullable NpcEntity builder,
                                 Map<Item, Integer> all, Item base) {
        MaterialPlanner.Book book = RecipeBook.withoutSmelting(level.getServer());
        MaterialPlanner.Stations stations = RecipeBook.stations(village);
        for (Item item : all.keySet()) {
            if (madeOfOneBlock(item) && MaterialPlanner.baseFor(book, stations, RecipeBook.id(item), RecipeBook.id(base),
                    lacking(level, village, builder, all, item)) > 0) {
                return item;
            }
        }
        return null;
    }

    /** What a give took, per item, and whether the orders still lacked any of those blocks at all. */
    private record Gave(Map<Item, Integer> items, int total, boolean wanted) {
        /** "64 Stone Bricks, 32 Glass and 2 more", most first. */
        String list() {
            List<Map.Entry<Item, Integer>> sorted = new ArrayList<>(items.entrySet());
            sorted.sort(Map.Entry.<Item, Integer>comparingByValue().reversed());
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < Math.min(3, sorted.size()); i++) {
                if (i > 0) out.append(i == sorted.size() - 1 ? " and " : ", ");
                out.append(sorted.get(i).getValue()).append(' ')
                        .append(new ItemStack(sorted.get(i).getKey()).getHoverName().getString());
            }
            if (sorted.size() > 3) out.append(" and ").append(sorted.size() - 3).append(" more");
            return out.toString();
        }
    }

    /** The Projects tab's Give: what this order still needs, out of the player's inventory. True when it took any. */
    private static boolean giveForOrder(ServerPlayer player, NpcEntity builder, BuildProjects.Project project) {
        SiteTally tally = SiteTally.ready(player.server, project);
        if (tally == null) {
            notice(player, false, notCounted(project));
            return false;
        }
        VillageManager village = TradesmanSalePolicy.villageOf(builder);
        if (village == null || !village.getVillageId().equals(project.villageId)) return false;
        Gave gave = giveFromInventory(player, village, builder, project, tally.missing());
        if (gave.total() > 0) {
            notice(player, true, String.format(java.util.Locale.ROOT, "Gave the Builder %,d blocks for %s: %s",
                    gave.total(), project.name, gave.list()));
            player.level().playSound(null, builder.getX(), builder.getY(), builder.getZ(), SoundEvents.ITEM_PICKUP,
                    SoundSource.NEUTRAL, 0.4F, 1.2F);
            return true;
        }
        notice(player, !gave.wanted(), gave.wanted() ? "You carry none of the blocks " + project.name + " still needs"
                : "The Builder already has the blocks " + project.name + " still needs");
        return false;
    }

    /** Why nothing can be given for this order yet. */
    private static String notCounted(BuildProjects.Project project) {
        return ProjectBlueprints.failed(project.fileHash) ? "This order's blueprint can't be read"
                : "The blocks are still being counted. Try again in a moment.";
    }

    /**
     * From the Projects tab's give bar: up to {@code amount} of one block for this order. The same
     * caps as Give (never more than the village's orders still lack after what was given and what
     * the Builder carries, plain stacks only); the amount the desk sent is only the most to take.
     */
    public static void giveItem(ServerPlayer player, int villagerId, UUID projectId, Item item, int amount) {
        NpcEntity builder = builderFor(player, villagerId);
        if (!(player.containerMenu instanceof BuilderDeskMenu desk) || desk.villagerId() != villagerId
                || builder == null || amount <= 0) {
            return;
        }
        UUID villageId = desk.snapshot().villageId();
        BuildProjects.Project project = BuildProjects.get(player.server).byId(projectId);
        if (project == null || villageId == null || !project.villageId.equals(villageId)) return;
        SiteTally tally = SiteTally.ready(player.server, project);
        if (tally == null) {
            notice(player, false, notCounted(project));
            return;
        }
        VillageManager village = TradesmanSalePolicy.villageOf(builder);
        if (village == null || !village.getVillageId().equals(project.villageId)) return;
        String name = new ItemStack(item).getHoverName().getString();
        int still = tally.missing(item);
        if (still <= 0) {
            notice(player, false, project.name + " needs no more " + name);
            return;
        }
        Gave gave = giveFromInventory(player, village, builder, project, Map.of(item, Math.min(still, amount)));
        if (gave.total() > 0) {
            boolean asItIs = gave.items().size() == 1 && gave.items().containsKey(item);
            boolean doesForIt = gave.items().keySet().stream().allMatch(kind -> BuildItems.does(kind, item));
            notice(player, true, asItIs ? String.format(java.util.Locale.ROOT, "Gave the Builder %,d %s for %s",
                    gave.total(), name, project.name)
                    : doesForIt ? "Gave the Builder " + gave.list() + " for " + project.name
                    : Tr.s("screen.dynamicvillages.builder.gave_to_make", "Gave the Builder %1$s for %2$s, to make %3$s",
                            gave.list(), project.name, name));
            player.level().playSound(null, builder.getX(), builder.getY(), builder.getZ(), SoundEvents.ITEM_PICKUP,
                    SoundSource.NEUTRAL, 0.4F, 1.2F);
            changed(player.server, villageId);
            return;
        }
        notice(player, !gave.wanted(), gave.wanted() ? "You carry no plain " + name
                : "The Builder already has all the " + name + " its orders need");
    }

    /**
     * Takes from the player's inventory the blocks of {@code needs} (one order's) that the village's
     * paid orders together still lack after what players gave and what the Builder carries, so
     * never more than the orders can use. Plain stacks only, from the main inventory and the off
     * hand (never armour). They go in the village's {@link GivenBlocks} and stay the player's.
     */
    private static Gave giveFromInventory(ServerPlayer player, VillageManager village, @Nullable NpcEntity builder,
                                          BuildProjects.Project order, Map<Item, Integer> needs) {
        MinecraftServer server = player.server;
        UUID villageId = village.getVillageId();
        Map<Item, Integer> all = ordersStillNeed(server, villageId, order.id);
        needs.forEach((item, n) -> all.merge(item, n, Integer::sum));
        GivenBlocks given = GivenBlocks.get(server);
        List<ItemStack> before = inventoryCopy(player);
        Map<Item, Integer> took = new LinkedHashMap<>();
        int total = 0;
        boolean wanted = false;
        for (Map.Entry<Item, Integer> need : needs.entrySet()) {
            Item item = need.getKey();
            int missing = Math.min(need.getValue(), all.getOrDefault(item, 0) - given.count(villageId, item)
                    - (builder == null ? 0 : carried(builder, item)));
            if (missing <= 0) continue;
            wanted = true;
            for (Item kind : BuildItems.all(item)) {
                int amount = takePlain(player, kind, missing);
                if (amount <= 0) continue;
                given.add(villageId, player.getUUID(), kind, amount);
                took.put(kind, amount);
                total += amount;
                missing -= amount;
            }
        }
        total += giveBlocksToMakeFrom(player, village, builder, all, needs, took);
        if (total > 0) {
            player.getInventory().setChanged();
            sendChangedSlots(player, before);
            if (builder != null && builder.distanceToSqr(player) <= 64) {
                took.entrySet().stream().max(Map.Entry.comparingByValue())
                        .ifPresent(most -> com.alex.test.village.brain.DiaryPlayer.blocks(builder, player, most.getKey()));
            }
            DynamicVillages.LOGGER.info("[Builder] {} gave {} blocks from the inventory for {}",
                    player.getGameProfile().getName(), total, order.name);
        }
        return new Gave(took, total, wanted);
    }

    /**
     * After {@link #giveFromInventory} took what the player carries as it is: for the stairs and
     * slabs of {@code needs} still lacking, their block, as much as the orders can use of it
     * ({@link #forMaking}, plus its own need, less what was given). Into {@code took}; how many.
     */
    private static int giveBlocksToMakeFrom(ServerPlayer player, VillageManager village, @Nullable NpcEntity builder,
                                            Map<Item, Integer> all, Map<Item, Integer> needs, Map<Item, Integer> took) {
        ServerLevel level = player.serverLevel();
        GivenBlocks given = GivenBlocks.get(player.server);
        UUID villageId = village.getVillageId();
        MaterialPlanner.Book book = RecipeBook.withoutSmelting(player.server);
        MaterialPlanner.Stations stations = RecipeBook.stations(village);
        Map<Item, Integer> room = new HashMap<>();
        int total = 0;
        for (Map.Entry<Item, Integer> need : needs.entrySet()) {
            Item item = need.getKey();
            if (!madeOfOneBlock(item)) continue;
            int lack = Math.min(need.getValue(), lacking(level, village, builder, all, item));
            for (String baseId : MaterialPlanner.bases(book, stations, RecipeBook.id(item))) {
                if (lack <= 0) break;
                Item base = RecipeBook.item(baseId);
                MaterialPlanner.Recipe way = MaterialPlanner.baseWay(book, stations, RecipeBook.id(item), baseId);
                if (way == null || RecipeBook.never(base) || RecipeBook.valuable(base)) continue;
                int left = room.computeIfAbsent(base, b -> all.getOrDefault(b, 0) + forMaking(level, village, builder, all, b)
                        - given.count(villageId, b) - (builder == null ? 0 : carried(builder, b)));
                int amount = takePlain(player, base,
                        Math.min(left, MaterialPlanner.baseFor(book, stations, RecipeBook.id(item), baseId, lack)));
                if (amount <= 0) continue;
                given.add(villageId, player.getUUID(), base, amount);
                took.merge(base, amount, Integer::sum);
                total += amount;
                room.put(base, left - amount);
                lack -= amount / way.slots().size() * way.count();
            }
        }
        return total;
    }

    private static List<ItemStack> inventoryCopy(ServerPlayer player) {
        List<ItemStack> copy = new ArrayList<>();
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) copy.add(player.getInventory().getItem(i).copy());
        return copy;
    }

    /**
     * With the desk open (a menu without the player's slots) Minecraft sends inventory changes
     * only once it closes, so the screens would still count the blocks as carried: send the
     * changed slots now.
     */
    private static void sendChangedSlots(ServerPlayer player, List<ItemStack> before) {
        if (player.containerMenu == player.inventoryMenu) return;
        for (int i = 0; i < before.size() && i < player.getInventory().getContainerSize(); i++) {
            ItemStack now = player.getInventory().getItem(i);
            if (ItemStack.matches(before.get(i), now)) continue;
            player.connection.send(new net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket(
                    net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket.PLAYER_INVENTORY, 0, i,
                    now.copy()));
        }
    }

    /**
     * What the village's orders still need, by item, of those counted so far (one not counted yet
     * adds nothing and starts being counted). {@code skip}: an order left out, or null.
     */
    public static Map<Item, Integer> ordersStillNeed(MinecraftServer server, UUID villageId, @Nullable UUID skip) {
        Map<Item, Integer> all = new HashMap<>();
        for (BuildProjects.Project order : BuildProjects.get(server).forVillage(villageId)) {
            if (order.id.equals(skip)) continue;
            SiteTally tally = SiteTally.ready(server, order);
            if (tally != null) tally.missing().forEach((item, n) -> all.merge(item, n, Integer::sum));
        }
        return all;
    }

    /** Takes up to {@code max} plain {@code item} from the player's main inventory, then the off hand. */
    private static int takePlain(ServerPlayer player, Item item, int max) {
        int taken = 0;
        for (List<ItemStack> list : List.of(player.getInventory().items, player.getInventory().offhand)) {
            for (ItemStack stack : list) {
                if (taken >= max) return taken;
                if (!plain(stack, item)) continue;
                int amount = Math.min(max - taken, stack.getCount());
                stack.shrink(amount);
                taken += amount;
            }
        }
        return taken;
    }

    /** A stack the Builder takes from a player: this item, nothing named or marked, not the village's own. */
    public static boolean plain(ItemStack stack, Item item) {
        return stack.is(item) && stack.getComponentsPatch().isEmpty() && !stack.isDamageableItem()
                && !com.alex.test.village.tokens.VillageTokenBinding.isBound(stack);
    }

    /** How many of {@code kinds} lie in the village's storage that players put there: theirs, so the Builder takes none of them. */
    private static Map<Item, Integer> playersOwn(VillageManager village, ServerLevel level, Set<Item> kinds) {
        Map<Item, Integer> out = new HashMap<>();
        if (kinds.isEmpty()) return out;
        for (Building building : village.getBuildings()) {
            if (!(building instanceof StorageBuilding storage) || !storage.isValid()) continue;
            for (StorageInventory chest : storage.inventories(level)) {
                for (int i = 0; i < chest.size(); i++) {
                    ItemStack stack = chest.peek(i);
                    // Only what he would take from a player's hand.
                    if (stack.isEmpty() || !plain(stack, stack.getItem()) || storage.mayUseAsMaterial(level, stack)) continue;
                    for (Item kind : kinds) if (BuildItems.does(stack.getItem(), kind)) out.merge(kind, stack.getCount(), Integer::sum);
                }
            }
        }
        return out;
    }

    /** The village's blocks the Builder carries that do for {@code item} (they go in before given ones). */
    private static int carried(NpcEntity builder, Item item) {
        int count = 0;
        for (ItemStack stack : builder.getInventory().getSlots()) {
            if (BuildItems.does(stack.getItem(), item) && builder.getInventory().mayUseAsMaterial(stack)) count += stack.getCount();
        }
        return count;
    }

    /** From the desk's Projects tab: the player's own given {@code item} back, as much as fits. */
    public static void takeBack(ServerPlayer player, int villagerId, Item item) {
        if (!(player.containerMenu instanceof BuilderDeskMenu desk) || desk.villagerId() != villagerId) return;
        UUID villageId = desk.snapshot().villageId();
        if (villageId == null) return;
        GivenBlocks given = GivenBlocks.get(player.server);
        int have = 0;
        for (GivenBlocks.Pile pile : given.byGiver(villageId, player.getUUID())) {
            if (pile.item == item) have = pile.count;
        }
        int moved = 0;
        List<ItemStack> before = inventoryCopy(player);
        while (moved < have) {
            ItemStack stack = new ItemStack(item);
            stack.setCount(Math.min(have - moved, stack.getMaxStackSize()));
            int offered = stack.getCount();
            player.getInventory().add(stack);
            moved += offered - stack.getCount();
            if (!stack.isEmpty()) break;
        }
        if (moved <= 0) {
            notice(player, false, have > 0 ? "No room in your inventory" : "Nothing to take back");
            return;
        }
        given.takeBack(villageId, player.getUUID(), item, moved);
        sendChangedSlots(player, before);
        notice(player, true, "Took back " + moved + " " + new ItemStack(item).getHoverName().getString()
                + (moved < have ? " (no room for the rest)" : ""));
        changed(player.server, villageId);
    }

    private static void say(ServerPlayer player, String text) {
        player.displayClientMessage(Component.literal(text), true);
    }

    // =========================================================================
    // Telling clients
    // =========================================================================

    /** Why the order with this number (the client's {@code uploadId}) was refused. */
    private static void refuse(ServerPlayer player, int uploadId, String why) {
        PacketDistributor.sendToPlayer(player, new BuildOrderPayloads.OrderResult(uploadId, false, why, null));
    }

    /** An answer to a desk button: shown on the open desk (the action bar is hidden behind it). */
    public static void notice(ServerPlayer player, boolean ok, String message) {
        PacketDistributor.sendToPlayer(player, new BuildOrderPayloads.Notice(ok, message));
    }

    /** After an order or a cancel: outlines for everyone, the list for open desks of this village. */
    public static void changed(MinecraftServer server, UUID villageId) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sendSites(player);
            if (player.containerMenu instanceof BuilderDeskMenu desk && villageId.equals(desk.snapshot().villageId())) {
                sendProjects(player, desk);
            }
        }
    }

    /** What whoever ordered it is told when it is done; {@code away}: at the next login. */
    public static String finishedMessage(BuildProjects.Project project, boolean away) {
        int missed = project.missed.length;
        return (away ? "While you were away, the Builder finished " : "The Builder finished ") + project.name
                + (missed == 0 ? "." : ", except " + missed + (missed == 1 ? " block" : " blocks")
                + ". The Projects tab of the Builder's desk says which and why.");
    }

    /** The outlines of every order in the player's world. */
    public static void sendSites(ServerPlayer player) {
        String dimension = player.serverLevel().dimension().location().toString();
        List<BuildOrderPayloads.SiteRow> rows = new ArrayList<>();
        for (BuildProjects.Project project : BuildProjects.get(player.server).all()) {
            if (!project.dimension.equals(dimension)) continue;
            List<BlockPos> spots = java.util.Arrays.stream(project.askedCells()).limit(BuildOrderPayloads.MAX_SPOTS)
                    .mapToObj(project::pos).toList();
            rows.add(new BuildOrderPayloads.SiteRow(project.id, project.name, project.fileHash, project.origin,
                    project.sizeX, project.sizeY, project.sizeZ, spots));
        }
        PacketDistributor.sendToPlayer(player, new BuildOrderPayloads.Sites(rows));
    }

    /**
     * A player near a site draws the building see-through there: what to mark on it, when that is not what they know
     * already, and its blueprint if they want it. Nothing for a site far off or in another world.
     */
    public static void ghost(ServerPlayer player, UUID projectId, boolean file, int known) {
        BuildProjects.Project project = BuildProjects.get(player.server).byId(projectId);
        if (project == null || !project.dimension.equals(player.serverLevel().dimension().location().toString())
                || net.minecraft.world.phys.AABB.encapsulatingFullBlocks(project.origin, project.max())
                        .distanceToSqr(player.position()) > BuildOrderPayloads.GHOST_ANSWER * BuildOrderPayloads.GHOST_ANSWER) return;
        List<ResourceLocation> shortOf = project.shortOf.keySet().stream().limit(BuildOrderPayloads.MAX_GHOST_KINDS)
                .map(net.minecraft.core.registries.BuiltInRegistries.ITEM::getKey).toList();
        int[] putOff = project.putOff.keySet().intStream().sorted().limit(BuildOrderPayloads.MAX_GHOST_OFF).toArray();
        int[] only = project.only.intStream().sorted().limit(BuildOrderPayloads.MAX_GHOST_ONLY).toArray();
        int stamp = 31 * (31 * shortOf.hashCode() + java.util.Arrays.hashCode(putOff)) + java.util.Arrays.hashCode(only);
        if (stamp == 0) stamp = 1;
        if (stamp != known) {
            PacketDistributor.sendToPlayer(player, new BuildOrderPayloads.GhostMarks(project.id, stamp, shortOf, putOff, only));
        }
        if (file) BlueprintDownloads.start(player, project.fileHash);
    }

    /** The desk's Projects tab: this village's orders. */
    public static void sendProjects(ServerPlayer player, BuilderDeskMenu desk) {
        UUID villageId = desk.snapshot().villageId();
        List<BuildOrderPayloads.ProjectRow> rows = new ArrayList<>();
        List<BuildOrderPayloads.GivenRow> given = new ArrayList<>();
        if (villageId != null) {
            for (BuildProjects.Project project : BuildProjects.get(player.server).forVillage(villageId)) {
                // Starts reading the order's file and counting its site now, so its Blocks list is ready when asked.
                SiteTally.of(player.server, project);
                rows.add(row(player.server, project, false));
            }
            for (BuildProjects.Project project : BuildProjects.get(player.server).finishedOf(villageId)) {
                rows.add(row(player.server, project, true));
            }
            // Only the viewer's own given blocks: those are the ones they can take back.
            for (GivenBlocks.Pile pile : GivenBlocks.get(player.server).byGiver(villageId, player.getUUID())) {
                given.add(new BuildOrderPayloads.GivenRow(
                        net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(pile.item), pile.count));
            }
        }
        ServerPlayer freeBy = desk.villager() == null ? null : FreeBuild.owner(desk.villager());
        PacketDistributor.sendToPlayer(player, new BuildOrderPayloads.ProjectsSync(desk.containerId, rows, given,
                freeBy == null ? "" : freeBy.getGameProfile().getName()));
    }

    private static BuildOrderPayloads.ProjectRow row(MinecraftServer server, BuildProjects.Project project, boolean finished) {
        return new BuildOrderPayloads.ProjectRow(project.id, project.name, project.origin, project.sizeX, project.sizeY,
                project.sizeZ, project.blocks, project.status, playerName(server, project.orderedBy), project.progress,
                project.paused, finished, finished ? project.missed.length : 0);
    }

    /**
     * What a finished order left out, one row each. Looked at anew each time: what a player has put in since is no gap
     * any more. With more than {@link #MOST_LOOKED_AT} it stays as it was when he finished.
     */
    private static void sendGaps(ServerPlayer player, BuildProjects.Project project) {
        MinecraftServer server = player.server;
        Blueprint blueprint = project.missed.length == 0 ? null : ProjectBlueprints.get(server, project.fileHash);
        List<BuildOrderPayloads.GapRow> rows = new ArrayList<>();
        // No file, no names, but the places and reasons are still known.
        boolean ready = project.missed.length == 0 || blueprint != null || ProjectBlueprints.failed(project.fileHash);
        ResourceLocation world = ResourceLocation.tryParse(project.dimension);
        ServerLevel level = world == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, world));
        if (blueprint != null && level != null && project.missed.length <= MOST_LOOKED_AT) {
            int[] still = SiteTally.stillWrong(level, project, blueprint);
            if (still.length < project.missed.length) {
                BuildProjects.get(server).missing(project, still);
                changed(server, project.villageId);
            }
        }
        for (int cell : project.missed) {
            if (!ready || rows.size() == BuildOrderPayloads.MAX_GAPS) break;
            BlockPos pos = project.pos(cell);
            BlockState wanted = blueprint == null ? Blocks.AIR.defaultBlockState()
                    : blueprint.palette().get(blueprint.paletteIndex(cell));
            // Where the blueprint has nothing, something is left standing.
            boolean clear = blueprint != null && wanted.isAir();
            Block block = clear && level != null && level.hasChunkAt(pos) ? level.getBlockState(pos).getBlock() : wanted.getBlock();
            rows.add(new BuildOrderPayloads.GapRow(BuiltInRegistries.BLOCK.getKey(block), pos, project.reason(cell), clear));
        }
        PacketDistributor.sendToPlayer(player, new BuildOrderPayloads.OrderBlocksReply(project.id, ready, List.of(), rows));
    }

    /**
     * The Projects tab's Blocks list: what one order still places, per item (counted on the site,
     * {@link SiteTally}), with what the village has of it and what players gave. For a finished one: what it left out.
     */
    public static void sendOrderBlocks(ServerPlayer player, int villagerId, UUID projectId) {
        if (!(player.containerMenu instanceof BuilderDeskMenu desk) || desk.villagerId() != villagerId
                || !desk.mayAnswerBlocks(player.serverLevel().getGameTime())) {
            return;
        }
        Target target = targetFor(player, villagerId);
        BuildProjects.Project project = BuildProjects.get(player.server).byId(projectId);
        BuildProjects.Project done = project != null ? null : BuildProjects.get(player.server).finishedById(projectId);
        if (target != null && done != null && done.villageId.equals(target.village().getVillageId())) sendGaps(player, done);
        if (target == null || project == null || !project.villageId.equals(target.village().getVillageId())) return;
        SiteTally tally = SiteTally.ready(player.server, project);
        List<BuildOrderPayloads.BlockNeed> rows = new ArrayList<>();
        if (tally != null) {
            Map<Item, Integer> before = neededBefore(player.server, target, project), missing = tally.missing();
            Map<Item, Left> there = new HashMap<>();
            Set<Item> few = new HashSet<>();
            missing.forEach((item, need) -> {
                // What the Builder already fetched is in its pack, no longer in storage. The orders before this one come first.
                Left left = left(target, player.serverLevel(), item, before.getOrDefault(item, 0));
                there.put(item, left);
                if (left.stored() + left.carried() + left.given() < need) few.add(item);
            });
            Map<Item, Integer> own = playersOwn(target.village(), player.serverLevel(), few);
            missing.forEach((item, need) -> {
                Left left = there.get(item);
                rows.add(new BuildOrderPayloads.BlockNeed(BuiltInRegistries.ITEM.getKey(item), need,
                        left.stored() + left.carried(), left.given(), own.getOrDefault(item, 0)));
            });
        }
        PacketDistributor.sendToPlayer(player, new BuildOrderPayloads.OrderBlocksReply(projectId, tally != null, rows, List.of()));
    }

    private static String playerName(MinecraftServer server, @Nullable UUID id) {
        if (id == null) return "";
        ServerPlayer online = server.getPlayerList().getPlayer(id);
        if (online != null) return online.getGameProfile().getName();
        var cache = server.getProfileCache();
        if (cache != null) {
            var profile = cache.get(id);
            if (profile.isPresent()) return profile.get().getName();
        }
        return "a player";
    }

    private static String tooMany() {
        return "This village already has " + BuildProjects.MAX_PER_VILLAGE
                + " builds waiting. Cancel one on the desk's Projects tab.";
    }

    private static String overlaps(BuildProjects.Project clash) {
        return "It overlaps the " + clash.name + " already ordered there.";
    }

    private static String failure(@Nullable Throwable error) {
        Throwable cause = error;
        while (cause instanceof CompletionException && cause.getCause() != null) cause = cause.getCause();
        if (cause instanceof BlueprintException) return cause.getMessage();
        DynamicVillages.LOGGER.warn("[Builder] Order failed: {}", String.valueOf(cause));
        return "The blueprint could not be read.";
    }

    /** "house_small.litematic" -> "house_small", at most 40 letters. */
    private static String shortName(String name) {
        String out = name;
        int dot = out.lastIndexOf('.');
        if (dot > 0) out = out.substring(0, dot);
        out = out.strip();
        if (out.isEmpty()) out = "Blueprint";
        return out.length() > 40 ? out.substring(0, 40) : out;
    }

    // =========================================================================
    // Events
    // =========================================================================

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        sendSites(player);
        for (BuildProjects.Project project : BuildProjects.get(player.server).tell(player.getUUID())) {
            player.displayClientMessage(Component.literal(finishedMessage(project, true)), false);
        }
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        BlueprintDownloads.clear(player);
        sendSites(player);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sendSites(player);
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            BlueprintUploads.clear(player);
            BlueprintDownloads.clear(player);
            PENDING.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        Set<String> used = BuildProjects.get(event.getServer()).files();
        if (used != null) BlueprintStore.sweep(BlueprintStore.folder(event.getServer()), used);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        BlueprintUploads.clearAll();
        BlueprintDownloads.clearAll();
        PENDING.clear();
    }
}
