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
import com.alex.test.village.building.TownHallBuilding;
import com.alex.test.village.villagers.builder.behavior.MakeBuildMaterialsActivity;
import com.alex.test.village.villagers.builder.blueprint.Blueprint;
import com.alex.test.village.villagers.builder.blueprint.BlueprintException;
import com.alex.test.village.villagers.builder.blueprint.BlueprintLimits;
import com.alex.test.village.villagers.builder.blueprint.BlueprintMaterials;
import com.alex.test.village.villagers.builder.blueprint.BlueprintReader;
import com.alex.test.village.villagers.builder.blueprint.BlueprintWriter;
import com.alex.test.village.villagers.builder.blueprint.Foundation;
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
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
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
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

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
    /** How many answers to {@link #materials} are being worked out for a player, and the most at once. */
    private static final Map<UUID, Integer> WORKING_OUT = new HashMap<>();
    private static final int MOST_WORKED_OUT = 8;
    /** The most cells of a finished order looked at each time its list is shown. */
    private static final int MOST_LOOKED_AT = 4096;

    /** The turned blueprint, its column heights and how many blocks it places. */
    private record Prepared(String name, int sizeX, int sizeY, int sizeZ, int[] low, int[] high, int blocks,
                            Map<Item, Integer> materials, Blueprint turned, byte[] bytes) {}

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
     * A building's blocks before it is ordered: how many of each the village storage would give the Builder for one more
     * order (after the player's reserves; what the orders already waiting need of it comes off), and how many of the
     * rest he could make. The making is planned off the server thread, so the answer may come a moment later. The blocks
     * that go under it on a slope count too, of what the order would take for them.
     */
    public static void materials(ServerPlayer player, BuildOrderPayloads.MaterialsRequest ask) {
        List<ResourceLocation> keys = ask.items();
        Target target = keys.size() != ask.needed().length ? null : targetFor(player, ask.villagerId());
        if (target == null) {
            PacketDistributor.sendToPlayer(player, new BuildOrderPayloads.MaterialsReply(ask.requestId(), new int[0], new int[0], false, 0));
            return;
        }
        ServerLevel level = player.serverLevel();
        Map<Item, Integer> before = neededBefore(player.server, target, null);
        int foundation = Mth.clamp(ask.foundation(), 0, BlueprintLimits.MAX_NON_VOID);
        int cobblestone = keys.indexOf(BuiltInRegistries.ITEM.getKey(Items.COBBLESTONE));
        Block fill = foundationBlock(level, target, before, cobblestone < 0 ? 0 : ask.needed()[cobblestone], foundation);
        boolean stone = fill == Blocks.COBBLESTONE;
        List<Item> items = new ArrayList<>(keys.size());
        Map<Item, Integer> needed = new HashMap<>(), lacking = new LinkedHashMap<>();
        int[] stored = new int[keys.size()];
        for (int i = 0; i < stored.length; i++) {
            Item item = BuiltInRegistries.ITEM.get(keys.get(i));
            items.add(item);
            stored[i] = left(target, level, item, before.getOrDefault(item, 0)).stored();
            int need = Math.max(0, ask.needed()[i]) + (item == fill.asItem() ? foundation : 0);
            if (need > 0) needed.put(item, need);
            if (need > stored[i]) lacking.put(item, need - stored[i]);
        }
        NpcEntity builder = target.villager();
        UUID playerId = player.getUUID();
        boolean free = builder != null && FreeBuild.owner(builder) != null;
        int other = 0;
        if (!free) {
            GiveOffer offer = GiveOffer.of(pack(player), allWith(player.server, target.village().getVillageId(), null, needed), needed,
                    goods(level, target.village(), builder, player.getUUID()));
            for (int n : offer.other().values()) other += n;
        }
        int instead = other;
        // With Free Building on he takes nothing, so there is nothing to make either.
        if (lacking.isEmpty() || builder == null || free
                || WORKING_OUT.getOrDefault(playerId, 0) >= MOST_WORKED_OUT) {
            PacketDistributor.sendToPlayer(player,
                    new BuildOrderPayloads.MaterialsReply(ask.requestId(), stored, new int[stored.length], stone, instead));
            return;
        }
        Supplier<Map<Item, Integer>> canMake = MakeBuildMaterialsActivity.canMake(level, target.village(), builder, needed,
                lackOf(target, level, before), lacking);
        MinecraftServer server = player.server;
        WORKING_OUT.merge(playerId, 1, Integer::sum);
        CompletableFuture.supplyAsync(canMake, Util.backgroundExecutor()).whenCompleteAsync((made, error) -> {
            WORKING_OUT.computeIfPresent(playerId, (id, n) -> n > 1 ? n - 1 : null);
            if (error != null) DynamicVillages.LOGGER.warn("[Builder] working out what can be made failed", error);
            ServerPlayer online = server.getPlayerList().getPlayer(playerId);
            if (online == null) return;
            int[] makes = new int[stored.length];
            if (made != null) for (int i = 0; i < makes.length; i++) makes[i] = made.getOrDefault(items.get(i), 0);
            PacketDistributor.sendToPlayer(online, new BuildOrderPayloads.MaterialsReply(ask.requestId(), stored, makes, stone, instead));
        }, server);
    }

    /** What isn't there of the blocks earlier orders still need. */
    private static Map<Item, Integer> lackOf(Target target, ServerLevel level, Map<Item, Integer> before) {
        Map<Item, Integer> out = new LinkedHashMap<>();
        before.forEach((item, need) -> {
            Left there = left(target, level, item, 0);
            int lack = need - there.stored() - there.carried() - there.given();
            if (lack > 0) out.put(item, lack);
        });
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
            if (tally != null) addKept(all, order, tally);
        }
        return all;
    }

    /** What is kept for this order: all it lacks, but for the blocks it goes on without. */
    private static void addKept(Map<Item, Integer> all, BuildProjects.Project order, SiteTally tally) {
        tally.missing().forEach((item, n) -> {
            if (!order.goesWithout(item)) all.merge(item, n, Integer::sum);
        });
    }

    /**
     * How many of {@code item} a Builder may take from the village's storage: the village's own
     * (a player's blocks in a chest don't count, nor the berries they put there to be eaten), less what the Stock tab holds back. Whatever does for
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
        return Math.max(0, Math.min(reserves.villageMaterial(village, level, item),
                reserves.free(village, level, item, Profession.BUILDER)));
    }

    /**
     * {@code give}: the order also takes the blocks it needs from the player's inventory once it is added.
     * {@code usesPlan}: the plan in hand it came from is put away then.
     */
    public static void order(ServerPlayer player, int villagerId, int uploadId, String name, BlockPos origin,
                             Rotation rotation, Mirror mirror, boolean give, boolean usesPlan) {
        Target target = targetFor(player, villagerId);
        if (target == null) {
            refuse(player, uploadId, Tr.c("chat.dynamicvillages.builder.open_first", "Open the Builder's desk, or hold the Builder's plan, to order a build."));
            return;
        }
        byte[] bytes = BlueprintUploads.take(player, uploadId);
        if (bytes == null) {
            refuse(player, uploadId, Tr.c("chat.dynamicvillages.builder.not_arrived", "The blueprint did not arrive. Try again."));
            return;
        }
        VillageManager village = target.village();
        if (village.borderBounds() == null) {
            refuse(player, uploadId, Tr.c("chat.dynamicvillages.builder.no_border", "This Builder has no village with a border."));
            return;
        }
        if (BuildProjects.get(player.server).forVillage(village.getVillageId()).size() >= BuildProjects.MAX_PER_VILLAGE) {
            refuse(player, uploadId, tooMany());
            return;
        }
        if (!PENDING.add(player.getUUID())) {
            refuse(player, uploadId, Tr.c("chat.dynamicvillages.builder.still_checking", "Your last order is still being checked."));
            return;
        }
        MinecraftServer server = player.server;
        UUID playerId = player.getUUID();
        BuilderPlans.Plan used = usesPlan ? planFor(player, villagerId) : null;
        CompletableFuture.supplyAsync(() -> prepare(bytes, name, rotation, mirror), Util.backgroundExecutor())
                .whenCompleteAsync((prepared, error) -> {
                    ServerPlayer online = server.getPlayerList().getPlayer(playerId);
                    if (error != null || online == null) {
                        PENDING.remove(playerId);
                        if (online != null) refuse(online, uploadId, failure(error));
                        return;
                    }
                    finish(online, uploadId, villagerId, origin, prepared, give, used);
                }, server);
    }

    private static Prepared prepare(byte[] bytes, String name, Rotation rotation, Mirror mirror) {
        try {
            return pack(BlueprintReader.read(bytes, name).transformed(rotation, mirror), name);
        } catch (BlueprintException e) {
            throw new CompletionException(e);
        }
    }

    private static Prepared pack(Blueprint turned, String name) {
        try {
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
                throw new BlueprintException(Tr.c("chat.dynamicvillages.builder.cant_be_saved", "This blueprint can't be saved with the world, so it can't be ordered."));
            }
            return new Prepared(shortName(name), sx, sy, sz, low, high, materials.total(), materials.items(), turned, saved);
        } catch (BlueprintException e) {
            throw new CompletionException(e);
        } catch (IOException e) {
            throw new CompletionException(e);
        }
    }

    /** Server thread: checks the spot again with the turned blueprint, then stores and adds it. */
    private static void finish(ServerPlayer player, int uploadId, int villagerId, BlockPos origin, Prepared prepared,
                               boolean give, @Nullable BuilderPlans.Plan used) {
        Target target = targetFor(player, villagerId);
        VillageManager village = target == null ? null : target.village();
        if (village == null) {
            PENDING.remove(player.getUUID());
            refuse(player, uploadId, Tr.c("chat.dynamicvillages.builder.cant_take_order", "The Builder can't take this order now. Open its desk and try again."));
            return;
        }
        ServerLevel level = player.serverLevel();
        BuildProjects projects = BuildProjects.get(player.server);
        Component refused = check(level, village, projects, origin, prepared);
        if (refused != null) {
            PENDING.remove(player.getUUID());
            refuse(player, uploadId, refused);
            return;
        }
        Foundation foundation = foundation(level, village, projects, origin, prepared.turned());
        if (foundation.blocks() == 0) {
            store(level, player, uploadId, target, origin, prepared, null, give, used);
            return;
        }
        // The blocks under it become part of the order's own blueprint: he builds them first, like its lowest rows.
        BlockState fill = foundationBlock(level, target, neededBefore(player.server, target, null),
                prepared.materials().getOrDefault(Items.COBBLESTONE, 0), foundation.blocks()).defaultBlockState();
        UUID playerId = player.getUUID();
        CompletableFuture.supplyAsync(() -> pack(foundation.under(fill), prepared.name()), Util.backgroundExecutor())
                .whenCompleteAsync((under, error) -> {
                    ServerPlayer online = player.server.getPlayerList().getPlayer(playerId);
                    if (online == null) {
                        PENDING.remove(playerId);
                        return;
                    }
                    if (error != null) DynamicVillages.LOGGER.warn("[Builder] {}: no foundation", prepared.name(), error);
                    boolean with = error == null;
                    store(level, online, uploadId, target, with ? origin.below(foundation.rows()) : origin,
                            with ? under : prepared, with ? prepared.bytes() : null, give, used);
                }, player.server);
    }

    /** The blocks between the building's floor and the ground there, by the same rule as the preview's. */
    private static Foundation foundation(ServerLevel level, VillageManager village, BuildProjects projects, BlockPos origin,
                                         Blueprint turned) {
        String dimension = level.dimension().location().toString();
        int lowest = Foundation.lowestY(level.getMinBuildHeight(), turned, origin,
                (min, max) -> projects.overlapping(dimension, min, max) != null);
        List<Building> near = near(village, origin, turned.sizeX(), turned.sizeZ());
        Foundation foundation = new Foundation(turned, origin, lowest, at -> {
            for (Building building : near) if (Foundation.within(at, building.shellMin(), building.shellMax())) return true;
            return false;
        });
        foundation.step(level, at -> true, Integer.MAX_VALUE);
        return foundation;
    }

    /** Cobblestone if the village has it to spare, else dirt. {@code before}: what the orders before it take; {@code needs}: cobblestone in the building itself. */
    private static Block foundationBlock(ServerLevel level, Target target, Map<Item, Integer> before, int needs, int blocks) {
        boolean free = target.villager() != null && FreeBuild.owner(target.villager()) != null;
        return Foundation.block(left(target, level, Items.COBBLESTONE, before.getOrDefault(Items.COBBLESTONE, 0)).stored(), needs,
                blocks, free);
    }

    /** The village's buildings that stand over or under some of this ground plan. */
    private static List<Building> near(VillageManager village, BlockPos origin, int sizeX, int sizeZ) {
        int ox = origin.getX(), oz = origin.getZ();
        List<Building> near = new ArrayList<>();
        for (Building building : village.getBuildings()) {
            BlockPos lo = building.shellMin(), hi = building.shellMax();
            if (hi.getX() >= ox && lo.getX() < ox + sizeX && hi.getZ() >= oz && lo.getZ() < oz + sizeZ) near.add(building);
        }
        return near;
    }

    /**
     * Server thread: writes the order's blueprint with the world, then adds the order. {@code level}: where it was ordered;
     * {@code alone}: the building without the blocks that went under it, if any did: kept as well, for "Build again";
     * {@code used}: the plan that goes with it. Any other plan the player holds by then stays.
     */
    private static void store(ServerLevel level, ServerPlayer player, int uploadId, Target target, BlockPos origin, Prepared prepared,
                              @Nullable byte[] alone, boolean give, @Nullable BuilderPlans.Plan used) {
        VillageManager village = target.village();
        BuildProjects projects = BuildProjects.get(player.server);
        UUID villageId = village.getVillageId();
        String dimension = level.dimension().location().toString();
        UUID playerId = player.getUUID();
        MinecraftServer server = player.server;
        // Without that second file the order is as good: built again, it brings those blocks along.
        CompletableFuture<String> plain = alone == null ? CompletableFuture.completedFuture("")
                : BlueprintStore.save(server, alone).exceptionally(error -> "");
        BlueprintStore.save(server, prepared.bytes()).thenCombine(plain, Stored::new).whenCompleteAsync((stored, error) -> {
            PENDING.remove(playerId);
            ServerPlayer online = server.getPlayerList().getPlayer(playerId);
            if (error != null) {
                if (online != null) refuse(online, uploadId, Tr.c("chat.dynamicvillages.builder.not_saved", "The blueprint could not be saved with the world."));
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
                    prepared.name(), stored.hash(), origin, prepared.sizeX(), prepared.sizeY(), prepared.sizeZ(),
                    prepared.blocks(), playerId, level.getGameTime());
            project.plain = stored.plain();
            for (Building building : village.getBuildings()) {
                if (building.hasShell() && project.overlaps(building.shellMin(), building.shellMax())) {
                    project.older.add(building.getItemFrameId());
                }
            }
            project.token.learn(prepared.turned());
            projects.add(project);
            // Read back from the saved file right away (not the copy in hand: the Builder must build what was saved).
            ProjectBlueprints.get(server, stored.hash());
            DynamicVillages.LOGGER.info("[Builder] {} ordered {} at {} ({} blocks)",
                    online != null ? online.getGameProfile().getName() : playerId, prepared.name(), origin.toShortString(),
                    prepared.blocks());
            if (online != null) {
                if (used != null && BuilderPlans.active(online) == used) BuilderPlans.end(online, null);
                Component answer = Tr.c("chat.dynamicvillages.builder.ordered", "Ordered: %s. It waits for the Builder.", prepared.name());
                // "Give my blocks" was ticked: only now, so a refused order takes nothing.
                if (give) {
                    // Only what is missing there: blocks that already stand right are not asked for.
                    Map<Item, Integer> needs = SiteTally.missingAt(level, origin, prepared.turned());
                    Gave gave = giveFromInventory(online, village, target.villager(), project, needs, needs);
                    answer = gave.total() > 0
                            ? Tr.c("chat.dynamicvillages.builder.ordered_with", "Ordered: %s, with %s of your blocks.", prepared.name(), number(gave.total()))
                            : gave.wanted() ? Tr.c("chat.dynamicvillages.builder.ordered_none", "Ordered: %s. You carry none of its blocks.", prepared.name())
                            : Tr.c("chat.dynamicvillages.builder.ordered_covered", "Ordered: %s. Blocks given before cover it.", prepared.name());
                }
                PacketDistributor.sendToPlayer(online, new BuildOrderPayloads.OrderResult(uploadId, true, answer, project.id));
            }
            changed(server, villageId);
        }, server);
    }

    /** The files an order was stored as: what he builds from, and the building alone ("" when that is the same). */
    private record Stored(String hash, String plain) {}

    /** Why the turned blueprint cannot go at {@code origin}, or null when it can. */
    @Nullable
    private static Component check(ServerLevel level, VillageManager village, BuildProjects projects, BlockPos origin,
                                Prepared prepared) {
        AABB border = village.borderBounds();
        if (border == null) return Tr.c("chat.dynamicvillages.builder.village_no_border", "This village has no border yet.");
        int ox = origin.getX(), oy = origin.getY(), oz = origin.getZ();
        int sx = prepared.sizeX(), sy = prepared.sizeY(), sz = prepared.sizeZ();
        if (oy < level.getMinBuildHeight() || oy + sy > level.getMaxBuildHeight()) {
            return Tr.c("chat.dynamicvillages.builder.out_of_world", "It would stick out of the world there (too high or too low).");
        }
        for (int cx = ox >> 4; cx <= (ox + sx - 1) >> 4; cx++) {
            for (int cz = oz >> 4; cz <= (oz + sz - 1) >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) return Tr.c("chat.dynamicvillages.builder.not_loaded", "Part of that spot is not loaded. Go closer and try again.");
            }
        }
        if (projects.forVillage(village.getVillageId()).size() >= BuildProjects.MAX_PER_VILLAGE) return tooMany();
        BuildProjects.Project clash = projects.overlapping(level.dimension().location().toString(), origin,
                origin.offset(sx - 1, sy - 1, sz - 1));
        if (clash != null) return overlaps(clash);
        int minX = (int) Math.floor(border.minX), maxX = (int) Math.floor(border.maxX);
        int minZ = (int) Math.floor(border.minZ), maxZ = (int) Math.floor(border.maxZ);
        List<Building> near = near(village, origin, sx, sz);
        for (int z = 0; z < sz; z++) {
            for (int x = 0; x < sx; x++) {
                int column = z * sx + x;
                if (prepared.low()[column] < 0) continue;
                int wx = ox + x, wz = oz + z;
                if (wx < minX || wx > maxX || wz < minZ || wz > maxZ) {
                    return Tr.c("chat.dynamicvillages.builder.outside", "Part of it is outside the village border. The village's owner can make that bigger: /village size");
                }
                int y0 = oy + prepared.low()[column], y1 = oy + prepared.high()[column];
                for (Building building : near) {
                    BlockPos lo = building.shellMin(), hi = building.shellMax();
                    if (wx < lo.getX() || wx > hi.getX() || wz < lo.getZ() || wz > hi.getZ()) continue;
                    if (Math.max(y0, lo.getY()) <= Math.min(y1, hi.getY())) {
                        return building instanceof TownHallBuilding
                                ? Tr.c("chat.dynamicvillages.builder.sits_on", "It sits on the %s.", BuildingNames.of(building))
                                : Tr.c("chat.dynamicvillages.builder.stands_there", "%s stands there. To build over it, take its token out of its item frame first.", BuildingNames.of(building));
                    }
                }
            }
        }
        return null;
    }

    /**
     * From the desk's Projects tab: pause or resume, move up or down, give the player's blocks, the token slot, or
     * go on without the blocks it waits for.
     */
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
        if (action == BuildOrderPayloads.TAKE_DOWN) {
            takeDown(player, villageId, project != null ? project : projects.finishedById(projectId));
            return;
        }
        if (action == BuildOrderPayloads.FILE) {
            BuildProjects.Project one = project != null ? project : projects.finishedById(projectId);
            if (one != null && one.villageId.equals(villageId)) BlueprintDownloads.start(player, one.plainFile());
            return;
        }
        if (project == null || villageId == null || !project.villageId.equals(villageId)) return;
        switch (action) {
            case BuildOrderPayloads.LIST -> {
                if (!project.takeDown && desk.mayTakeList(player.serverLevel().getGameTime())) takeList(player, villagerId, builder, project);
                return;
            }
            case BuildOrderPayloads.PAUSE, BuildOrderPayloads.RESUME -> {
                // What was meant, not a switch-over: a double click or two players at once don't undo each other.
                if (project.paused == (action == BuildOrderPayloads.PAUSE)) return;
                project.paused = !project.paused;
                project.waitUntil = 0;
                project.lookAgain();
                // Going on he takes it up anew and says again what is missing: only waiting, nobody would name it any more.
                if (!project.paused) project.outOf = false;
                project.status = project.paused ? BuildStatus.PAUSED : BuildStatus.WAITING;
                projects.touched();
            }
            case BuildOrderPayloads.UP -> projects.move(projectId, -1);
            case BuildOrderPayloads.DOWN -> projects.move(projectId, 1);
            case BuildOrderPayloads.FIRST -> projects.moveFirst(projectId);
            case BuildOrderPayloads.GIVE -> {
                if (!giveForOrder(player, builder, project)) return;
            }
            case BuildOrderPayloads.WITHOUT -> {
                if (project.takeDown || !project.goOnWithout()) return;
                projects.touched();
            }
            case BuildOrderPayloads.TOKEN_IN -> OrderTokens.putIn(player, project);
            case BuildOrderPayloads.TOKEN_OUT -> OrderTokens.takeOut(player, project);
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
        notice(player, true, done.takeDown ? Tr.c("chat.dynamicvillages.builder.try_left", "The Builder will try the blocks left of %s again.", done.name)
                : Tr.c("chat.dynamicvillages.builder.try_missing", "The Builder will try the missing blocks of %s again.", done.name));
        changed(player.server, villageId);
    }

    /**
     * The blocks he put there come out again: an order of its own, the village's first, in place of this one (open or
     * finished). Not while the building is one of the village's: somebody may live in it.
     */
    private static void takeDown(ServerPlayer player, @Nullable UUID villageId, @Nullable BuildProjects.Project project) {
        if (project == null || !project.villageId.equals(villageId) || project.takeDown) return;
        BuildProjects projects = BuildProjects.get(player.server);
        Component no = !project.placed.known() ? Tr.c("chat.dynamicvillages.builder.no_note", "The Builder has not kept note of which blocks of %s are its own.", project.name)
                : project.placed.isEmpty() ? Tr.c("chat.dynamicvillages.builder.none_its_own", "None of the blocks of %s are the Builder's.", project.name)
                : OrderTokens.inUse(player.server, project);
        if (no == null && projects.byId(project.id) == null) {
            // It takes a place and its spot again.
            BuildProjects.Project clash = projects.overlapping(project.dimension, project.origin, project.max());
            if (clash != null) no = overlaps(clash);
            else if (projects.forVillage(villageId).size() >= BuildProjects.MAX_PER_VILLAGE) no = tooMany();
        }
        if (no != null) {
            notice(player, false, no);
            return;
        }
        projects.takeDown(project, project.down(player.getUUID(), player.serverLevel().getGameTime()));
        OrderNews.ended(player, project, true);
        DynamicVillages.LOGGER.info("[Builder] {} has {} at {} taken down", player.getGameProfile().getName(), project.name,
                project.origin.toShortString());
        notice(player, true, Tr.c("chat.dynamicvillages.builder.takes_down", "The Builder takes %s down again. This is its first order now.", project.name));
        changed(player.server, villageId);
        OrderTokens.handOver(player);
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
        OrderNews.ended(player, project, false);
        OrderNews.leftOver(player.server, villageId);
        changed(player.server, villageId);
        // The token that lay in its slot; somebody else's reaches them in a moment (OrderTokens.onTick).
        OrderTokens.handOver(player);
    }

    /**
     * An operator deletes the village: its orders go as if cancelled, so no outline and no taken spot stays behind, and the
     * tokens in their slots go back. Finished ones and given blocks stay noted, for when the village is put back; whoever
     * gave blocks hears of them then.
     */
    public static void villageEnds(MinecraftServer server, UUID villageId) {
        BuildProjects projects = BuildProjects.get(server);
        List<BuildProjects.Project> orders = List.copyOf(projects.forVillage(villageId));
        if (orders.isEmpty()) return;
        for (BuildProjects.Project order : orders) projects.remove(order.id);
        OrderNews.leftOver(server, villageId);
        DynamicVillages.LOGGER.info("[Builder] {} orders cancelled: their village is deleted", orders.size());
        changed(server, villageId);
    }

    // =========================================================================
    // Blocks players give
    // =========================================================================

    /**
     * A player right-clicks the Builder holding blocks an order of its village still needs, or what it makes such blocks
     * from ({@link GiveOffer}: logs and planks, the block of other stairs and slabs): the Builder takes what is still
     * missing into the village's {@link GivenBlocks} (they stay the player's) and makes the rest itself. False when it
     * takes nothing; the villager screen opens as usual then.
     */
    public static boolean giveFromHand(NpcEntity builder, ServerPlayer player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        VillageManager village = held.isEmpty() ? null : TradesmanSalePolicy.villageOf(builder);
        if (village == null) return false;
        MinecraftServer server = player.server;
        Item item = held.getItem(), counted = BuildItems.counted(item);
        Component name = held.getHoverName();
        List<BuildProjects.Project> orders = BuildProjects.get(server).forVillage(village.getVillageId());
        boolean counting = false;
        BuildProjects.Project first = null;
        for (BuildProjects.Project project : orders) {
            SiteTally tally = SiteTally.ready(server, project);
            if (tally == null) counting |= !ProjectBlueprints.failed(project.fileHash);
            int still = tally == null ? 0 : tally.missing(counted);
            if (still > 0 && first == null) first = project;
        }
        ServerLevel level = player.serverLevel();
        Map<Item, Integer> all = orders.isEmpty() || first == null && !(item instanceof BlockItem) ? Map.of()
                : ordersStillNeed(server, village.getVillageId(), null);
        GiveOffer.Village goods = goods(level, village, builder, player.getUUID());
        int missing = GiveOffer.most(item, all, goods);
        if (first == null && missing <= 0 && GiveOffer.most(item, all, goods.bare()) <= 0) {
            // Only a block gets an answer: with a sword or bread in hand the screen just opens.
            if (!orders.isEmpty() && item instanceof BlockItem) {
                say(player, counting ? Tr.c("chat.dynamicvillages.builder.still_counting", "The Builder is still counting what it needs. Try again in a moment.")
                        : !goods.stations().table() && GiveOffer.most(item, all, goods.bare().withTable()) > 0
                        ? Tr.c("chat.dynamicvillages.builder.no_table", "The Builder could make blocks from %s, but no storage room has a crafting table", name)
                        : Tr.c("chat.dynamicvillages.builder.not_needed", "The Builder doesn't need %s for any order", name));
            }
            return false;
        }
        if (com.alex.test.village.tokens.VillageTokenBinding.isBound(held)) {
            say(player, Tr.c("chat.dynamicvillages.builder.villages_own", "These are the village's %s: put them in storage and the Builder fetches them", name));
            return false;
        }
        if (!held.getComponentsPatch().isEmpty() || held.isDamageableItem()) {
            say(player, Tr.c("chat.dynamicvillages.builder.only_plain", "The Builder takes only plain blocks, nothing named or marked"));
            return false;
        }
        if (missing <= 0) {
            say(player, Tr.c("chat.dynamicvillages.builder.has_enough", "The Builder already has enough %s for its orders", name));
            return false;
        }
        int amount = Math.min(missing, held.getCount());
        // How many of them go in as they are, and what becomes of the others.
        int placed = Math.max(0, all.getOrDefault(counted, 0) - goods.there(counted));
        Map<Item, Integer> makes = amount <= placed ? Map.of() : GiveOffer.becomes(item, amount, missing, all, goods);
        held.shrink(amount);
        GivenBlocks.get(server).add(village.getVillageId(), player.getUUID(), item, amount);
        com.alex.test.village.brain.DiaryPlayer.blocks(builder, player, item);
        MutableComponent line = makes.isEmpty() && first != null ? Tr.c("chat.dynamicvillages.builder.took", "The Builder took %s %s for %s", amount, name, first.name)
                : placed > 0 && first != null ? Tr.c("chat.dynamicvillages.builder.took_and_make", "The Builder took %1$s %2$s for %3$s, some to make %4$s",
                        amount, name, first.name, kinds(makes))
                : Tr.c("chat.dynamicvillages.builder.took_to_make", "The Builder took %1$s %2$s to make %3$s", amount, name, kinds(makes));
        if (missing > amount) line.append(Tr.c("chat.dynamicvillages.builder.needs_more", " (needs %s more)", missing - amount));
        say(player, line);
        OrderNews.gave(player, village);
        player.level().playSound(null, builder.getX(), builder.getY(), builder.getZ(), SoundEvents.ITEM_PICKUP,
                SoundSource.NEUTRAL, 0.4F, 1.2F);
        DynamicVillages.LOGGER.info("[Builder] {} gave {} {} for {}", player.getGameProfile().getName(), amount,
                name.getString(), makes.isEmpty() && first != null ? first.name : "making " + makes);
        changed(server, village.getVillageId());
        return true;
    }

    // =========================================================================
    // Blocks to make others from
    // =========================================================================

    /**
     * What the village has and what its Builder makes with, for {@link GiveOffer}. A Builder out of sight counts as one
     * that makes; one that builds for free makes nothing. {@code asking}: the player who would give.
     */
    private static GiveOffer.Village goods(ServerLevel level, VillageManager village, @Nullable NpcEntity builder, @Nullable UUID asking) {
        GivenBlocks given = GivenBlocks.get(level.getServer());
        UUID villageId = village.getVillageId();
        List<Map<Item, Integer>> piles = new ArrayList<>();
        for (UUID giver : given.givers(villageId, null)) {
            if (!giver.equals(asking)) piles.add(pileOf(given, villageId, giver));
        }
        piles.add(asking == null ? Map.of() : pileOf(given, villageId, asking));
        return new GiveOffer.Village(once(item -> given.count(villageId, item)),
                once(item -> builder == null ? 0 : carried(builder, item)), once(item -> stored(village, level, item)),
                RecipeBook.get(level.getServer()), RecipeBook.stations(village),
                builder == null || MakeBuildMaterialsActivity.on(builder) && FreeBuild.owner(builder) == null, piles);
    }

    /** What one player gave, by item. */
    private static Map<Item, Integer> pileOf(GivenBlocks given, UUID villageId, UUID giver) {
        Map<Item, Integer> out = new LinkedHashMap<>();
        for (GivenBlocks.Pile pile : given.byGiver(villageId, giver)) if (pile.count > 0) out.merge(pile.item, pile.count, Integer::sum);
        return out;
    }

    /** Each item counted once: a long list asks for the same ones over and over. */
    private static ToIntFunction<Item> once(ToIntFunction<Item> count) {
        Map<Item, Integer> known = new HashMap<>();
        return item -> known.computeIfAbsent(item, count::applyAsInt);
    }

    /** What the player carries that the Builder would take, by item. */
    private static Map<Item, Integer> pack(ServerPlayer player) {
        Map<Item, Integer> pack = new HashMap<>();
        for (List<ItemStack> list : List.of(player.getInventory().items, player.getInventory().offhand)) {
            for (ItemStack stack : list) if (!stack.isEmpty() && plain(stack, stack.getItem())) pack.merge(stack.getItem(), stack.getCount(), Integer::sum);
        }
        return pack;
    }

    /** What a give took, per item, and whether the orders still lacked any of those blocks at all. */
    private record Gave(Map<Item, Integer> items, int total, boolean wanted) {
        Component list() {
            return listed(items);
        }
    }

    /** "64 Stone Bricks, 32 Glass and 2 more", most first. */
    public static Component listed(Map<Item, Integer> items) {
        return listed(items, true);
    }

    /** "Oak Planks, Oak Stairs and Oak Door": the same without how many. */
    private static Component kinds(Map<Item, Integer> items) {
        return listed(items, false);
    }

    private static Component listed(Map<Item, Integer> items, boolean counted) {
        List<Map.Entry<Item, Integer>> sorted = new ArrayList<>(items.entrySet());
        sorted.sort(Map.Entry.<Item, Integer>comparingByValue().reversed());
        MutableComponent out = Component.empty();
        int named = Math.min(3, sorted.size());
        for (int i = 0; i < named; i++) {
            Component what = new ItemStack(sorted.get(i).getKey()).getHoverName();
            Component one = counted ? Tr.c("chat.dynamicvillages.builder.list_item", "%s %s", sorted.get(i).getValue(), what) : what;
            out = i == 0 ? Component.empty().append(one)
                    : i == sorted.size() - 1 ? Tr.c("chat.dynamicvillages.builder.list_and", "%s and %s", out, one) : Tr.c("chat.dynamicvillages.builder.list_comma", "%s, %s", out, one);
        }
        return sorted.size() > named ? Tr.c("chat.dynamicvillages.builder.list_more", "%s and %s more", out, sorted.size() - named) : out;
    }

    /**
     * What of this player's given blocks no order of the village can use any more, by item; null while one is still being
     * counted. An order whose file can't be read uses none.
     */
    @Nullable
    static Map<Item, Integer> spare(VillageManager village, UUID giver) {
        ServerLevel level = village.getLevel();
        MinecraftServer server = level.getServer();
        Map<Item, Integer> pile = pileOf(GivenBlocks.get(server), village.getVillageId(), giver);
        if (pile.isEmpty()) return pile;
        for (BuildProjects.Project order : BuildProjects.get(server).forVillage(village.getVillageId())) {
            if (SiteTally.ready(server, order) == null && !ProjectBlueprints.failed(order.fileHash)) return null;
        }
        return GiveOffer.spare(pile, ordersStillNeed(server, village.getVillageId(), null), goods(level, village, null, null));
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
        Gave gave = giveFromInventory(player, village, builder, project, tally.missing(), tally.missing());
        if (gave.total() > 0) {
            notice(player, true, Tr.c("chat.dynamicvillages.builder.gave_blocks", "Gave the Builder %s blocks for %s: %s", number(gave.total()), project.name, gave.list()));
            player.level().playSound(null, builder.getX(), builder.getY(), builder.getZ(), SoundEvents.ITEM_PICKUP,
                    SoundSource.NEUTRAL, 0.4F, 1.2F);
            return true;
        }
        notice(player, !gave.wanted(), gave.wanted() ? Tr.c("chat.dynamicvillages.builder.carry_none", "You carry none of the blocks %s still needs", project.name)
                : Tr.c("chat.dynamicvillages.builder.has_blocks", "The Builder already has the blocks %s still needs", project.name));
        return false;
    }

    /** "Take the list": what this order is short of and he can't make, in a book ({@link OrderList}). The desk's own numbers. */
    private static void takeList(ServerPlayer player, int villagerId, NpcEntity builder, BuildProjects.Project project) {
        Target target = targetFor(player, villagerId);
        SiteTally tally = SiteTally.ready(player.server, project);
        if (target == null || !project.villageId.equals(target.village().getVillageId())) return;
        List<OrderList.Lack> lacks = tally == null ? List.of()
                : OrderList.lacks(blocksOf(player, target, villagerId, project, tally, false));
        // Without knowing what he can make, the list would ask for too much.
        CanMake make = CAN_MAKE.get(project.id);
        if (tally == null || !lacks.isEmpty() && (make == null || make.busy())) {
            notice(player, false, notCounted(project));
            return;
        }
        OrderList.give(player, builder, project, lacks);
    }

    /** Why nothing can be given for this order yet. */
    private static Component notCounted(BuildProjects.Project project) {
        return ProjectBlueprints.failed(project.fileHash) ? Tr.c("chat.dynamicvillages.builder.order_unreadable", "This order's blueprint can't be read")
                : Tr.c("chat.dynamicvillages.builder.being_counted", "The blocks are still being counted. Try again in a moment.");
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
        Component name = new ItemStack(item).getHoverName();
        int still = tally.missing(item);
        if (still <= 0) {
            notice(player, false, Tr.c("chat.dynamicvillages.builder.needs_no_more", "%s needs no more %s", project.name, name));
            return;
        }
        Gave gave = giveFromInventory(player, village, builder, project, tally.missing(), Map.of(item, Math.min(still, amount)));
        if (gave.total() > 0) {
            boolean asItIs = gave.items().size() == 1 && gave.items().containsKey(item);
            boolean doesForIt = gave.items().keySet().stream().allMatch(kind -> BuildItems.does(kind, item));
            notice(player, true, asItIs ? Tr.c("chat.dynamicvillages.builder.gave_kind", "Gave the Builder %s %s for %s", number(gave.total()), name, project.name)
                    : doesForIt ? Tr.c("chat.dynamicvillages.builder.gave_list", "Gave the Builder %s for %s", gave.list(), project.name)
                    : Tr.c("screen.dynamicvillages.builder.gave_to_make", "Gave the Builder %1$s for %2$s, to make %3$s",
                            gave.list(), project.name, name));
            player.level().playSound(null, builder.getX(), builder.getY(), builder.getZ(), SoundEvents.ITEM_PICKUP,
                    SoundSource.NEUTRAL, 0.4F, 1.2F);
            changed(player.server, villageId);
            return;
        }
        notice(player, !gave.wanted(), gave.wanted() ? Tr.c("chat.dynamicvillages.builder.carry_no_plain", "You carry no plain %s", name)
                : Tr.c("chat.dynamicvillages.builder.has_all", "The Builder already has all the %s its orders need", name));
    }

    /**
     * Takes from the player's inventory what {@link GiveOffer} finds for {@code needs} (one order's): blocks that the
     * village's orders together still lack, so never more than they can use, and what he makes others from. Plain stacks
     * only, from the main inventory and the off hand (never armour). They go in the village's {@link GivenBlocks} and stay
     * the player's.
     *
     * @param all   what the order still needs altogether
     * @param needs what of it to give now
     */
    private static Gave giveFromInventory(ServerPlayer player, VillageManager village, @Nullable NpcEntity builder,
                                          BuildProjects.Project order, Map<Item, Integer> all, Map<Item, Integer> needs) {
        MinecraftServer server = player.server;
        UUID villageId = village.getVillageId();
        Map<Item, Integer> first = new HashMap<>();
        for (BuildProjects.Project one : BuildProjects.get(server).forVillage(villageId)) {
            if (one.id.equals(order.id)) break;
            SiteTally tally = one.paused ? null : SiteTally.ready(server, one);
            if (tally != null) addKept(first, one, tally);
        }
        GiveOffer offer = GiveOffer.of(pack(player), allWith(server, villageId, order.id, all), needs, withOwn(first, order, all),
                goods(player.serverLevel(), village, builder, player.getUUID()));
        GivenBlocks given = GivenBlocks.get(server);
        List<ItemStack> before = inventoryCopy(player);
        Map<Item, Integer> took = new LinkedHashMap<>();
        int total = 0;
        for (Map.Entry<Item, Integer> each : offer.takes().entrySet()) {
            int amount = takePlain(player, each.getKey(), each.getValue());
            if (amount <= 0) continue;
            given.add(villageId, player.getUUID(), each.getKey(), amount);
            took.put(each.getKey(), amount);
            total += amount;
        }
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
        return new Gave(took, total, offer.wanted());
    }

    /** What {@code order} and those before it still need ({@code before}), as {@link #neededUpTo} has it. */
    private static Map<Item, Integer> withOwn(Map<Item, Integer> before, BuildProjects.Project order, Map<Item, Integer> own) {
        Map<Item, Integer> out = new HashMap<>(before);
        own.forEach((item, n) -> {
            if (!order.goesWithout(item)) out.merge(item, n, Integer::sum);
        });
        return out;
    }

    /** What the village's orders still need, with {@code needs} for the order {@code id} (new, or not all counted). */
    private static Map<Item, Integer> allWith(MinecraftServer server, UUID villageId, @Nullable UUID id, Map<Item, Integer> needs) {
        Map<Item, Integer> all = ordersStillNeed(server, villageId, id);
        needs.forEach((item, n) -> all.merge(item, n, Integer::sum));
        return all;
    }

    static List<ItemStack> inventoryCopy(ServerPlayer player) {
        List<ItemStack> copy = new ArrayList<>();
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) copy.add(player.getInventory().getItem(i).copy());
        return copy;
    }

    /**
     * With the desk open (a menu without the player's slots) Minecraft sends inventory changes
     * only once it closes, so the screens would still count the blocks as carried: send the
     * changed slots now.
     */
    static void sendChangedSlots(ServerPlayer player, List<ItemStack> before) {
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
        Map<Item, Integer> all = new LinkedHashMap<>();
        for (BuildProjects.Project order : BuildProjects.get(server).forVillage(villageId)) {
            if (order.id.equals(skip)) continue;
            SiteTally tally = SiteTally.ready(server, order);
            if (tally != null) tally.missing().forEach((item, n) -> all.merge(item, n, Integer::sum));
        }
        return all;
    }

    /**
     * What is kept for {@code order} while something is made for it: what it and the orders before it that aren't paused
     * still need as that item, of those counted so far. {@code order} null: all that aren't paused.
     */
    public static Map<Item, Integer> neededUpTo(MinecraftServer server, UUID villageId, @Nullable BuildProjects.Project order) {
        Map<Item, Integer> all = new HashMap<>();
        for (BuildProjects.Project one : BuildProjects.get(server).forVillage(villageId)) {
            boolean last = order != null && one.id.equals(order.id);
            if (one.paused && !last) continue;
            SiteTally tally = SiteTally.ready(server, one);
            if (tally != null) addKept(all, one, tally);
            if (last) break;
        }
        return all;
    }

    /**
     * What storage keeps from sale for the orders that aren't paused: what they need as that item, less what players gave
     * and what the Builders carry. Nothing while no Builder is there to use it, or all of them build for free.
     */
    public static Map<Item, Integer> keptForOrders(VillageManager village, ServerLevel level) {
        List<NpcEntity> builders = new ArrayList<>();
        for (com.alex.test.village.VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc != null && npc.getProfession() == Profession.BUILDER && FreeBuild.owner(npc) == null) builders.add(npc);
        }
        if (builders.isEmpty()) return Map.of();
        GivenBlocks given = GivenBlocks.get(level.getServer());
        Map<Item, Integer> out = new HashMap<>();
        neededUpTo(level.getServer(), village.getVillageId(), null).forEach((item, need) -> {
            int left = need - given.count(village.getVillageId(), item);
            for (NpcEntity builder : builders) left -= carried(builder, item);
            if (left > 0) out.put(item, left);
        });
        return out;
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

    /** What lies in the village's storage that players put there: theirs, so the Builder takes none of it. Only what he would take from a hand. */
    private static Map<Item, Integer> playersOwn(VillageManager village, ServerLevel level) {
        Map<Item, Integer> out = new HashMap<>();
        for (Building building : village.getBuildings()) {
            if (!(building instanceof StorageBuilding storage) || !storage.isValid()) continue;
            for (StorageInventory chest : storage.inventories(level)) {
                for (int i = 0; i < chest.size(); i++) {
                    ItemStack stack = chest.peek(i);
                    if (stack.isEmpty() || !plain(stack, stack.getItem()) || storage.mayUseAsMaterial(level, stack)) continue;
                    out.merge(stack.getItem(), stack.getCount(), Integer::sum);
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
        List<ItemStack> before = inventoryCopy(player);
        int moved = intoPack(player, villageId, item, have);
        if (moved <= 0) {
            notice(player, false, have > 0 ? noRoom() : Tr.c("chat.dynamicvillages.builder.nothing_back", "Nothing to take back"));
            return;
        }
        sendChangedSlots(player, before);
        Component name = new ItemStack(item).getHoverName();
        notice(player, true, moved < have ? Tr.c("chat.dynamicvillages.builder.took_back_some", "Took back %s %s (no room for the rest)", moved, name)
                : Tr.c("chat.dynamicvillages.builder.took_back", "Took back %s %s", moved, name));
        changed(player.server, villageId);
    }

    /** Up to {@code most} of this player's own given {@code item} go into their pack, as many as fit. How many did. */
    static int intoPack(ServerPlayer player, UUID villageId, Item item, int most) {
        GivenBlocks given = GivenBlocks.get(player.server);
        int have = Math.min(most, given.count(villageId, player.getUUID(), item)), moved = 0;
        while (moved < have) {
            ItemStack stack = new ItemStack(item);
            // In Creative whatever has no room is gone, so there one at a time, and only with room for it.
            stack.setCount(player.hasInfiniteMaterials() ? 1 : Math.min(have - moved, stack.getMaxStackSize()));
            if (!OrderTokens.hasRoom(player, stack)) break;
            int offered = stack.getCount();
            player.getInventory().add(stack);
            moved += offered - stack.getCount();
            if (!stack.isEmpty()) break;
        }
        if (moved > 0) given.takeBack(villageId, player.getUUID(), item, moved);
        return moved;
    }

    static Component noRoom() {
        return Tr.c("chat.dynamicvillages.builder.no_room", "No room in your inventory");
    }

    static String number(int count) {
        return String.format(java.util.Locale.ROOT, "%,d", count);
    }

    private static void say(ServerPlayer player, Component text) {
        player.displayClientMessage(text, true);
    }

    // =========================================================================
    // Telling clients
    // =========================================================================

    /** Why the order with this number (the client's {@code uploadId}) was refused. */
    private static void refuse(ServerPlayer player, int uploadId, Component why) {
        PacketDistributor.sendToPlayer(player, new BuildOrderPayloads.OrderResult(uploadId, false, why, null));
    }

    /** An answer to a desk button: shown on the open desk (the action bar is hidden behind it). */
    public static void notice(ServerPlayer player, boolean ok, Component message) {
        PacketDistributor.sendToPlayer(player, new BuildOrderPayloads.Notice(ok, message));
    }

    /** After an order or a cancel: outlines for everyone, the list for open desks of this village. */
    public static void changed(MinecraftServer server, UUID villageId) {
        // Somebody may have given blocks to make others from: what he can make counts as old.
        CAN_MAKE.replaceAll((id, last) -> new CanMake(last.made(), last.lacking(), server.getTickCount() - CAN_MAKE_TICKS, last.busy()));
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            sendSites(player);
            if (player.containerMenu instanceof BuilderDeskMenu desk && villageId.equals(desk.snapshot().villageId())) {
                sendProjects(player, desk);
            }
        }
    }

    /** What whoever ordered it is told when it is done, and what it still lacks to count; {@code away}: at the next login. */
    public static Component finishedMessage(MinecraftServer server, BuildProjects.Project project, boolean away) {
        int missed = project.missed.length;
        String name = project.name;
        MutableComponent line = project.takeDown ? downMessage(name, missed, away) : builtMessage(name, missed, away);
        Component token = project.takeDown ? null : OrderTokens.line(server, project);
        return token == null ? line : line.append(" ").append(token);
    }

    private static MutableComponent builtMessage(String name, int missed, boolean away) {
        if (missed == 0) {
            return away ? Tr.c("chat.dynamicvillages.builder.finished_away", "While you were away, the Builder finished %s.", name) : Tr.c("chat.dynamicvillages.builder.finished", "The Builder finished %s.", name);
        }
        if (missed == 1) {
            return away ? Tr.c("chat.dynamicvillages.builder.finished_away_one", "While you were away, the Builder finished %s, except 1 block. The Projects tab of the Builder's desk says which and why.", name)
                    : Tr.c("chat.dynamicvillages.builder.finished_one", "The Builder finished %s, except 1 block. The Projects tab of the Builder's desk says which and why.", name);
        }
        return away ? Tr.c("chat.dynamicvillages.builder.finished_away_some", "While you were away, the Builder finished %s, except %s blocks. The Projects tab of the Builder's desk says which and why.", name, missed)
                : Tr.c("chat.dynamicvillages.builder.finished_some", "The Builder finished %s, except %s blocks. The Projects tab of the Builder's desk says which and why.", name, missed);
    }

    private static MutableComponent downMessage(String name, int missed, boolean away) {
        if (missed == 0) {
            return away ? Tr.c("chat.dynamicvillages.builder.down_away", "While you were away, the Builder took down %s.", name) : Tr.c("chat.dynamicvillages.builder.down", "The Builder took down %s.", name);
        }
        if (missed == 1) {
            return away ? Tr.c("chat.dynamicvillages.builder.down_away_one", "While you were away, the Builder took down %s, except 1 block. The Projects tab of the Builder's desk says which and why.", name)
                    : Tr.c("chat.dynamicvillages.builder.down_one", "The Builder took down %s, except 1 block. The Projects tab of the Builder's desk says which and why.", name);
        }
        return away ? Tr.c("chat.dynamicvillages.builder.down_away_some", "While you were away, the Builder took down %s, except %s blocks. The Projects tab of the Builder's desk says which and why.", name, missed)
                : Tr.c("chat.dynamicvillages.builder.down_some", "The Builder took down %s, except %s blocks. The Projects tab of the Builder's desk says which and why.", name, missed);
    }

    /** The outlines of every order in the player's world. */
    public static void sendSites(ServerPlayer player) {
        String dimension = player.serverLevel().dimension().location().toString();
        List<BuildOrderPayloads.SiteRow> rows = new ArrayList<>();
        for (BuildProjects.Project project : BuildProjects.get(player.server).all()) {
            if (!project.dimension.equals(dimension)) continue;
            List<BlockPos> spots = java.util.Arrays.stream(project.askedCells()).limit(BuildOrderPayloads.MAX_SPOTS)
                    .mapToObj(project::pos).toList();
            // No file, no see-through building: it is not to stand there.
            rows.add(new BuildOrderPayloads.SiteRow(project.id, project.name, project.takeDown ? "" : project.fileHash, project.origin,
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
        if (project == null || project.takeDown || !project.dimension.equals(player.serverLevel().dimension().location().toString())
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
                rows.add(row(player, project, false));
            }
            for (BuildProjects.Project project : BuildProjects.get(player.server).finishedOf(villageId)) {
                rows.add(row(player, project, true));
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

    private static BuildOrderPayloads.ProjectRow row(ServerPlayer player, BuildProjects.Project project, boolean finished) {
        // Its file can't be read: said at once, not only when a Builder comes to it.
        BuildStatus status = finished || project.status.broken() || !ProjectBlueprints.failed(project.fileHash) ? project.status
                : BuildStatus.of(BuildStatus.Kind.UNREADABLE);
        return new BuildOrderPayloads.ProjectRow(project.id, project.name, project.origin, project.sizeX, project.sizeY,
                project.sizeZ, project.blocks, status, playerName(player.server, project.orderedBy), project.progress,
                project.paused, finished, finished ? project.missed.length : 0, OrderTokens.row(player, project, finished),
                project.takeDown ? BuildOrderPayloads.Down.IS : !project.placed.known() ? BuildOrderPayloads.Down.NOT_KNOWN
                        : project.placed.isEmpty() ? BuildOrderPayloads.Down.NOTHING : BuildOrderPayloads.Down.CAN,
                project.plainFile());
    }

    /**
     * What a finished order left out (or left standing), one row each. Looked at anew each time: what a player has put in
     * since is no gap any more. With more than {@link #MOST_LOOKED_AT} it stays as it was when he finished.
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
            PutOff stand = project.stands.why(cell);
            if (stand != null) {
                rows.add(new BuildOrderPayloads.GapRow(BuiltInRegistries.ITEM.getKey(OrderStands.ITEM), pos, stand, project.takeDown));
                continue;
            }
            BlockState wanted = blueprint == null ? Blocks.AIR.defaultBlockState()
                    : blueprint.palette().get(blueprint.paletteIndex(cell));
            // Where the blueprint has nothing, or he took it down, something is left standing.
            boolean clear = project.takeDown || blueprint != null && wanted.isAir();
            Block block = clear && level != null && level.hasChunkAt(pos) ? level.getBlockState(pos).getBlock() : wanted.getBlock();
            rows.add(new BuildOrderPayloads.GapRow(BuiltInRegistries.BLOCK.getKey(block), pos, project.reason(cell), clear));
        }
        PacketDistributor.sendToPlayer(player, new BuildOrderPayloads.OrderBlocksReply(project.id, ready, List.of(), rows));
    }

    /**
     * The Projects tab's Blocks list: what one order still places, per item (counted on the site,
     * {@link SiteTally}), with what the village has of it, what players gave, what the Builder can make of the rest and
     * what this player could give for it. For a finished one: what it left out.
     */
    public static void sendOrderBlocks(ServerPlayer player, int villagerId, UUID projectId) {
        if (!(player.containerMenu instanceof BuilderDeskMenu desk) || desk.villagerId() != villagerId
                || !desk.mayAnswerBlocks(player.serverLevel().getGameTime())) {
            return;
        }
        answerBlocks(player, villagerId, projectId, true);
    }

    /** {@code workOut}: what he can make is worked out anew when the last answer to it is old; the list goes out again then. */
    private static void answerBlocks(ServerPlayer player, int villagerId, UUID projectId, boolean workOut) {
        Target target = targetFor(player, villagerId);
        BuildProjects.Project project = BuildProjects.get(player.server).byId(projectId);
        BuildProjects.Project done = project != null ? null : BuildProjects.get(player.server).finishedById(projectId);
        if (target != null && done != null && done.villageId.equals(target.village().getVillageId())) sendGaps(player, done);
        if (target == null || project == null || !project.villageId.equals(target.village().getVillageId())) return;
        SiteTally tally = SiteTally.ready(player.server, project);
        PacketDistributor.sendToPlayer(player, new BuildOrderPayloads.OrderBlocksReply(projectId, tally != null,
                tally == null ? List.of() : blocksOf(player, target, villagerId, project, tally, workOut), List.of()));
    }

    /** The Blocks list of an order whose blocks are counted. */
    private static List<BuildOrderPayloads.BlockNeed> blocksOf(ServerPlayer player, Target target, int villagerId,
                                                               BuildProjects.Project project, SiteTally tally, boolean workOut) {
        List<BuildOrderPayloads.BlockNeed> rows = new ArrayList<>();
        ServerLevel level = player.serverLevel();
        Map<Item, Integer> before = neededBefore(player.server, target, project), missing = tally.missing();
        Map<Item, Left> there = new HashMap<>();
        Map<Item, Integer> few = new LinkedHashMap<>();
        missing.forEach((item, need) -> {
            // What the Builder already fetched is in its pack, no longer in storage. The orders before this one come first.
            Left left = left(target, level, item, before.getOrDefault(item, 0));
            there.put(item, left);
            int lack = need - left.stored() - left.carried() - left.given();
            if (lack > 0) few.put(item, lack);
        });
        Map<Item, Integer> own = few.isEmpty() ? Map.of() : playersOwn(target.village(), level), makes = Map.of(), other = Map.of(), ownMakes = Map.of();
        GiveOffer.Village goods = null;
        Map<Item, Integer> first = withOwn(before, project, missing);
        // With Free Building on he takes nothing, so there is nothing to make and nothing to give.
        if (!few.isEmpty() && (target.villager() == null || FreeBuild.owner(target.villager()) == null)) {
            goods = goods(level, target.village(), target.villager(), player.getUUID());
            makes = canMake(player, target, villagerId, project, before, few, workOut);
            Map<Item, Integer> all = allWith(player.server, project.villageId, project.id, missing);
            other = GiveOffer.each(pack(player), all, missing, first, goods);
            ownMakes = GiveOffer.each(own, all, missing, first, goods);
        }
        for (Map.Entry<Item, Integer> each : missing.entrySet()) {
            Item item = each.getKey();
            Left left = there.get(item);
            int lack = few.getOrDefault(item, 0), made = Math.min(lack, makes.getOrDefault(item, 0));
            Map.Entry<Item, Integer> bring = goods == null ? null : GiveOffer.instead(goods, item, lack - made, first, few);
            int theirs = 0;
            if (lack > 0) for (Item kind : BuildItems.all(item)) theirs += own.getOrDefault(kind, 0);
            rows.add(new BuildOrderPayloads.BlockNeed(BuiltInRegistries.ITEM.getKey(item), each.getValue(),
                    left.stored() + left.carried(), left.given(), theirs, Math.min(lack, ownMakes.getOrDefault(item, 0)),
                    project.goesWithout(item), made, Math.min(lack, other.getOrDefault(item, 0)),
                    bring == null ? null : BuiltInRegistries.ITEM.getKey(bring.getKey()), bring == null ? 0 : bring.getValue()));
        }
        return rows;
    }

    /** What the Builder can make of what one order lacks, as last worked out: when, and for what. {@code busy}: being worked out. */
    private record CanMake(Map<Item, Integer> made, Map<Item, Integer> lacking, int at, boolean busy) {}

    /** By order, for its list on the desk. Every open desk asks each two seconds, so an answer does for a few. */
    private static final Map<UUID, CanMake> CAN_MAKE = new HashMap<>();
    private static final int CAN_MAKE_TICKS = 100;

    /**
     * How many of {@code lacking} he can make for {@code project}, once the orders before it have theirs: the last answer,
     * right away. An old one is worked out anew off the server thread, and the player's list sent again when it is there.
     */
    private static Map<Item, Integer> canMake(ServerPlayer player, Target target, int villagerId, BuildProjects.Project project,
                                              Map<Item, Integer> before, Map<Item, Integer> lacking, boolean workOut) {
        CanMake last = CAN_MAKE.get(project.id);
        Map<Item, Integer> made = last == null ? Map.of() : last.made();
        int now = player.server.getTickCount();
        if (!workOut || target.villager() == null || last != null
                && (last.busy() || last.lacking().equals(lacking) && now - last.at() < CAN_MAKE_TICKS)) {
            return made;
        }
        if (CAN_MAKE.size() > 64) CAN_MAKE.values().removeIf(old -> !old.busy());
        CAN_MAKE.put(project.id, new CanMake(made, Map.copyOf(lacking), now, true));
        MinecraftServer server = player.server;
        UUID playerId = player.getUUID(), id = project.id;
        Supplier<Map<Item, Integer>> work = MakeBuildMaterialsActivity.canMake(player.serverLevel(), target.village(), target.villager(),
                project, lackOf(target, player.serverLevel(), before), new LinkedHashMap<>(lacking));
        CompletableFuture.supplyAsync(work, Util.backgroundExecutor()).whenCompleteAsync((fresh, error) -> {
            if (error != null) DynamicVillages.LOGGER.warn("[Builder] working out what can be made failed", error);
            CAN_MAKE.computeIfPresent(id, (key, old) -> new CanMake(fresh == null ? Map.of() : fresh, old.lacking(), old.at(), false));
            ServerPlayer online = server.getPlayerList().getPlayer(playerId);
            if (online != null && online.containerMenu instanceof BuilderDeskMenu desk && desk.villagerId() == villagerId) {
                answerBlocks(online, villagerId, id, false);
            }
        }, server);
        return made;
    }

    /** A player whose name this server doesn't know; sent as it is and said by {@link #someone}. */
    public static final String SOMEONE = "a player";

    public static Component someone() {
        return Tr.c("chat.dynamicvillages.builder.someone", "a player");
    }

    static String playerName(MinecraftServer server, @Nullable UUID id) {
        if (id == null) return "";
        ServerPlayer online = server.getPlayerList().getPlayer(id);
        if (online != null) return online.getGameProfile().getName();
        var cache = server.getProfileCache();
        if (cache != null) {
            var profile = cache.get(id);
            if (profile.isPresent()) return profile.get().getName();
        }
        return SOMEONE;
    }

    private static Component tooMany() {
        return Tr.c("chat.dynamicvillages.builder.too_many", "This village already has %s builds waiting. Cancel one on the desk's Projects tab.", BuildProjects.MAX_PER_VILLAGE);
    }

    private static Component overlaps(BuildProjects.Project clash) {
        return Tr.c("chat.dynamicvillages.builder.overlaps", "It overlaps the %s already ordered there.", clash.name);
    }

    private static Component failure(@Nullable Throwable error) {
        Throwable cause = error;
        while (cause instanceof CompletionException && cause.getCause() != null) cause = cause.getCause();
        if (cause instanceof BlueprintException wrong) return wrong.text();
        DynamicVillages.LOGGER.warn("[Builder] Order failed: {}", String.valueOf(cause));
        return Tr.c("chat.dynamicvillages.builder.unreadable", "The blueprint could not be read.");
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
            player.displayClientMessage(finishedMessage(player.server, project, true), false);
        }
        OrderTokens.handOver(player);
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
        WORKING_OUT.clear();
        CAN_MAKE.clear();
    }
}
