package com.alex.test.village.letters;

import com.alex.test.ModSounds;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.visitor.NomadEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.town.MayorShop;
import com.alex.test.village.VillageManager;
import com.alex.test.village.building.ArcheryRangeBuilding;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.ButcheryBuilding;
import com.alex.test.village.building.DigSiteBuilding;
import com.alex.test.village.building.ForgeBuilding;
import com.alex.test.village.building.GolemWorkshopBuilding;
import com.alex.test.village.building.InfirmaryBuilding;
import com.alex.test.village.building.LibraryBuilding;
import com.alex.test.village.building.MageTowerBuilding;
import com.alex.test.village.building.RanchBuilding;
import com.alex.test.village.building.SchoolBuilding;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.building.TavernBuilding;
import com.alex.test.village.golem.copper.CopperGolemEntity;
import com.alex.test.village.tokens.ItemFrameTokenRegistry.TokenType;
import com.alex.test.village.villagers.butcher.behavior.ButcherMoves;
import com.alex.test.village.tokens.VillageItemOwnership;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.Predicate;
import javax.annotation.Nullable;

/**
 * What each newcomer shows, once, at the place they asked for: the clips the job really works with, one after the other,
 * and what comes of it. Only what the village has goes in and it stays there: iron from Storage becomes a sword in
 * Storage. With nothing there they only show the move.
 */
final class VisitScene {

    /** Where they stand and what they look at. */
    record Spot(BlockPos stand, @Nullable Vec3 face) {}

    /** One clip: how long, and what is in the right hand (nothing: the clip brings its own things). */
    record Beat(VillagerAnimationState clip, int ticks, ItemStack hand) {}

    private VisitScene() {}

    static List<Beat> beats(Newcomer who) {
        return switch (who) {
            case RANCHER -> List.of(beat(VillagerAnimationState.RANCH_FEED_TALL), beat(VillagerAnimationState.RANCH_BRUSH));
            case BUTCHER -> List.of(beat(VillagerAnimationState.BUTCHER_STEEL, Items.IRON_SWORD),
                    beat(VillagerAnimationState.BUTCHER_CUT_BIG, Items.IRON_SWORD),
                    beat(VillagerAnimationState.BUTCHER_CUT_BIG, Items.IRON_SWORD),
                    beat(VillagerAnimationState.BUTCHER_FINISH, Items.IRON_SWORD));
            case ARCHER -> List.of(beat(VillagerAnimationState.AIM, Items.BOW), beat(VillagerAnimationState.AIM, Items.BOW),
                    beat(VillagerAnimationState.AIM, Items.BOW), beat(VillagerAnimationState.TALK_PROUD));
            case BARD -> List.of(new Beat(VillagerAnimationState.VIOLIN_PLAY, 140, ItemStack.EMPTY),
                    new Beat(VillagerAnimationState.VIOLIN_DANCE, 140, ItemStack.EMPTY));
            case BLACKSMITH -> List.of(beat(VillagerAnimationState.SMITH_MAKE_2), beat(VillagerAnimationState.TALK_PROUD));
            case CLERIC -> List.of(beat(VillagerAnimationState.PATIENT_KNEEL),
                    new Beat(VillagerAnimationState.PATIENT_HOLD, 60, ItemStack.EMPTY),
                    beat(VillagerAnimationState.PATIENT_UP), beat(VillagerAnimationState.CLERIC_BLESSING));
            case TEACHER -> List.of(beat(VillagerAnimationState.TEACH_BELL), beat(VillagerAnimationState.TEACH_EXPLAIN),
                    beat(VillagerAnimationState.TEACH_POINT));
            case RELIC_HUNTER -> List.of(new Beat(VillagerAnimationState.RELIC_BRUSH_LOW, 88, new ItemStack(Items.BRUSH)),
                    beat(VillagerAnimationState.ADMIRE_NOD, Items.MINER_POTTERY_SHERD));
            case CAPTAIN -> List.of(beat(VillagerAnimationState.LOOK_AROUND, Items.IRON_SWORD),
                    beat(VillagerAnimationState.SALUTE, Items.IRON_SWORD));
            case DRUID -> List.of(beat(VillagerAnimationState.DRUID_TREE_BURST), beat(VillagerAnimationState.DRUID_TREE_PROUD));
            case ENCHANTER -> List.of(beat(VillagerAnimationState.ENCH_FIT), beat(VillagerAnimationState.TALK_PROUD));
            case MAGE -> List.of(beat(VillagerAnimationState.MAGE_WARD), beat(VillagerAnimationState.MAGE_STARFALL));
            case SCULPTOR -> List.of(beat(VillagerAnimationState.SCULPT_COPPER_KNOCK), beat(VillagerAnimationState.SCULPT_COPPER_KNOCK),
                    beat(VillagerAnimationState.SCULPT_COPPER_SCRAPE), beat(VillagerAnimationState.SCULPT_PROUD));
        };
    }

    private static Beat beat(VillagerAnimationState clip) {
        return new Beat(clip, VillagerAnimationState.WORK_BLEND_TICKS + VillagerAnimationState.cycleTicks(clip), ItemStack.EMPTY);
    }

    private static Beat beat(VillagerAnimationState clip, Item hand) {
        return new Beat(clip, beat(clip).ticks(), new ItemStack(hand));
    }

    // --- where ------------------------------------------------------------------------------------------------------

    /** The place they asked for; null when it is gone or nobody can stand there: they show it at the Town Hall. */
    @Nullable
    static Spot spot(Newcomer who, VillageManager village, ServerLevel level, NomadEntity npc) {
        NavGraph graph = village.getGraph();
        if (graph == null) return null;
        if (who == Newcomer.DRUID) return besideAFlower(village, level, npc);
        Building building = workplace(who, village, npc.blockPosition());
        if (building == null) return null;
        BlockPos from = npc.blockPosition();
        BlockPos at = switch (building) {
            case ForgeBuilding forge -> forge.getAnvilPos();
            // The butcher's own place, best first: another chopping block may stand against a wall.
            case ButcheryBuilding butchery -> butchery.getWorkSpots().isEmpty() ? butchery.firstChoppingBlock()
                    : butchery.getWorkSpots().getFirst().chop();
            case TavernBuilding tavern -> tavern.getStagePos();
            case SchoolBuilding school -> school.getLecternPos();
            case LibraryBuilding library -> library.getEnchantingTablePos();
            case InfirmaryBuilding infirmary -> infirmary.getBeds().isEmpty() ? null : infirmary.getBeds().getFirst();
            case MageTowerBuilding tower -> tower.getStudyStations().isEmpty() ? null : tower.getStudyStations().getFirst();
            case GolemWorkshopBuilding workshop -> workshop.stonecutter();
            case DigSiteBuilding dig -> dig.craftingTable();
            default -> null;
        };
        BlockPos stand = null;
        Vec3 face = at == null ? null : Vec3.atCenterOf(at);
        if (building instanceof ForgeBuilding forge && at != null) stand = forge.getStandBeside(level, at, graph, from);
        if (building instanceof ButcheryBuilding butchery && !butchery.getWorkSpots().isEmpty()) stand = butchery.getWorkSpots().getFirst().killSpot();
        if (building instanceof GolemWorkshopBuilding workshop && at != null) stand = workshop.standAtStonecutter(graph, from);
        if (building instanceof ArcheryRangeBuilding range && !range.getLanes().isEmpty()) {
            stand = range.getLanes().getFirst().stand();
            face = Vec3.atCenterOf(range.getLanes().getFirst().target());
        }
        if (stand == null && at != null) stand = building.getWalkTargetNear(at, graph, from, 3);
        if (stand == null) stand = middle(building, graph);
        return stand == null ? null : new Spot(stand, face);
    }

    /** The nearest standing building of the kind they asked for. */
    @Nullable
    static Building workplace(Newcomer who, VillageManager village, BlockPos from) {
        TokenType type = null;
        for (Wish wish : who.wishes()) if (wish.kind() == Wish.Kind.BUILDING) type = TokenType.valueOf(wish.what());
        if (type == null) return null;
        Building best = null;
        for (Building building : village.getBuildings()) {
            if (!building.isValid() || !MayorShop.isOfType(building, type)) continue;
            if (best == null || building.getDoorPos().distSqr(from) < best.getDoorPos().distSqr(from)) best = building;
        }
        return best;
    }

    /** The room's or the yard's floor tile nearest its middle that a walk can end on. */
    @Nullable
    private static BlockPos middle(Building building, NavGraph graph) {
        double x = 0, z = 0;
        var tiles = building.getNavMeshBlocks();
        for (BlockPos tile : tiles) {
            x += tile.getX();
            z += tile.getZ();
        }
        BlockPos best = null;
        double bestSqr = Double.MAX_VALUE;
        for (BlockPos tile : tiles) {
            var node = graph.nodeAt(tile.getX(), tile.getY(), tile.getZ());
            if (node == null || !node.isRoutable()) continue;
            double dx = tile.getX() - x / tiles.size(), dz = tile.getZ() - z / tiles.size();
            if (dx * dx + dz * dz >= bestSqr) continue;
            bestSqr = dx * dx + dz * dz;
            best = tile;
        }
        return best;
    }

    @Nullable
    private static Spot besideAFlower(VillageManager village, ServerLevel level, NomadEntity npc) {
        BlockPos flower = VillageLook.nearestFlower(village, level, npc.blockPosition());
        var node = flower == null ? null : village.getGraph().nearestRoutable(flower, 2, 3);
        return node == null ? null : new Spot(node.feetPos(), Vec3.atCenterOf(flower));
    }

    // --- what comes of it -------------------------------------------------------------------------------------------

    /** Every tick of a beat, counted from 0. */
    static void tick(Newcomer who, NomadEntity npc, ServerLevel level, VillageManager village, Beat beat, int index, int tick) {
        switch (who) {
            case RANCHER -> {
                if (tick == 0) callAnimals(npc, level);
                if (tick % 20 == 10) sparkle(level, ParticleTypes.HEART, npc.position().add(npc.getLookAngle()).add(0, 1.2, 0), 1);
            }
            case BUTCHER -> ButcherMoves.effects(level, NpcEntity.blockInFront(npc), npc, beat.clip(), tick + 1);
            case ARCHER -> { if (index < 3 && tick == 24) shoot(npc, level, village); }
            case BARD -> {
                if (tick != 0) return;
                SoundEvent piece = (index == 0 ? ModSounds.BARD_SHOWOFF_VIOLIN_2 : ModSounds.BARD_SHOWOFF_VIOLIN_3).get();
                level.playSound(null, npc, piece, SoundSource.RECORDS, 1F, 1F);
            }
            case CLERIC -> {
                if (index == 3 && tick == 30) {
                    npc.setHealth(npc.getMaxHealth());
                    level.playSound(null, npc, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1F, 1F);
                    sparkle(level, ParticleTypes.HAPPY_VILLAGER, npc.position().add(0, 1, 0), 12);
                }
            }
            case DRUID -> {
                if (index == 0 && tick % 6 == 0) {
                    for (BlockPos flower : VillageLook.flowersNear(level, npc.blockPosition(), 5)) {
                        sparkle(level, ParticleTypes.HAPPY_VILLAGER, Vec3.atCenterOf(flower), 2);
                    }
                }
                if (index == 0 && tick == 20) level.playSound(null, npc, SoundEvents.BONE_MEAL_USE, SoundSource.NEUTRAL, 1F, 0.9F);
            }
            case MAGE -> {
                if (tick == 0) level.playSound(null, npc, SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.NEUTRAL, 1F, index == 0 ? 1.2F : 0.6F);
                if (index == 1 && tick == 26) lightning(npc, level, village);
            }
            case SCULPTOR -> {
                hammer(npc, level, beat.clip(), tick);
                if (index == 2 && tick == 50) mendGolem(npc, level);
            }
            default -> { }
        }
    }

    /** After the last beat: what is left behind for the village, as an item for the chat line, or empty. */
    static ItemStack leaveBehind(Newcomer who, NomadEntity npc, ServerLevel level, VillageManager village) {
        return switch (who) {
            case BLACKSMITH -> makeSword(village, level);
            case ENCHANTER -> enchantTool(village, level);
            default -> ItemStack.EMPTY;
        };
    }

    /** Two iron and a stick out of Storage, a sword into it; nothing at all when one of them is missing. */
    private static ItemStack makeSword(VillageManager village, ServerLevel level) {
        ItemStack iron = VillageItemOwnership.produce(new ItemStack(Items.IRON_INGOT, 2), village);
        ItemStack stick = VillageItemOwnership.produce(new ItemStack(Items.STICK), village);
        if (stored(village, level, iron) < 2 || stored(village, level, stick) < 1) return ItemStack.EMPTY;
        take(village, level, iron);
        take(village, level, stick);
        // Stamped as made here, or Storage and the guards would refuse it.
        return putBack(village, level, VillageItemOwnership.produce(new ItemStack(Items.IRON_SWORD), village));
    }

    /** One plain tool of the village gets what a low enchanting table would give it. */
    private static ItemStack enchantTool(VillageManager village, ServerLevel level) {
        ItemStack tool = firstStored(village, level, stack -> stack.isEnchantable() && !stack.isEnchanted()
                && VillageItemOwnership.mayUseAsMaterial(stack, village)
                && (stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.AXES) || stack.is(ItemTags.SHOVELS)
                || stack.is(ItemTags.HOES) || stack.is(ItemTags.SWORDS)));
        if (tool.isEmpty()) return ItemStack.EMPTY;
        var table = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getTag(EnchantmentTags.IN_ENCHANTING_TABLE);
        ItemStack enchanted = EnchantmentHelper.enchantItem(level.random, tool.copyWithCount(1), 10, level.registryAccess(), table);
        if (!enchanted.isEnchanted() || take(village, level, tool.copyWithCount(1)) < 1) return ItemStack.EMPTY;
        return putBack(village, level, enchanted);
    }

    private static int stored(VillageManager village, ServerLevel level, ItemStack wanted) {
        int count = 0;
        for (Building building : village.getBuildings()) {
            if (building instanceof StorageBuilding storage && storage.isValid()) count += storage.countItem(level, wanted.getItem());
        }
        return count;
    }

    private static ItemStack firstStored(VillageManager village, ServerLevel level, Predicate<ItemStack> wanted) {
        for (Building building : village.getBuildings()) {
            if (!(building instanceof StorageBuilding storage) || !storage.isValid()) continue;
            for (BlockPos pos : storage.getFunctionalBlocks()) {
                if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof net.minecraft.world.Container chest)) continue;
                for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                    if (wanted.test(chest.getItem(slot))) return chest.getItem(slot).copy();
                }
            }
        }
        return ItemStack.EMPTY;
    }

    /** How many were taken. */
    private static int take(VillageManager village, ServerLevel level, ItemStack wanted) {
        int left = wanted.getCount();
        for (Building building : village.getBuildings()) {
            if (!(building instanceof StorageBuilding storage) || !storage.isValid()) continue;
            for (BlockPos pos : storage.findChestsWithItem(level, wanted)) {
                if (left > 0) left -= storage.takeExact(level, pos, wanted.copyWithCount(left), null);
            }
        }
        return wanted.getCount() - left;
    }

    /** Into Storage; a full one gets it on the floor beside the Town Hall's bell, never nowhere. */
    private static ItemStack putBack(VillageManager village, ServerLevel level, ItemStack made) {
        ItemStack left = made.copy();
        for (Building building : village.getBuildings()) {
            if (building instanceof StorageBuilding storage && storage.isValid() && storage.depositItems(level, left)) return made;
        }
        net.minecraft.world.level.block.Block.popResource(level, village.getBellPos().above(), left);
        return made;
    }

    /** The animals of the pen look up and come over. */
    private static void callAnimals(NomadEntity npc, ServerLevel level) {
        for (Animal animal : level.getEntitiesOfClass(Animal.class, npc.getBoundingBox().inflate(10, 3, 10))) {
            Vec3 to = npc.position().add(npc.getLookAngle().multiply(1.4, 0, 1.4));
            animal.getNavigation().moveTo(to.x, to.y, to.z, 1.0);
            animal.getLookControl().setLookAt(npc);
        }
    }

    /** An arrow for the eye only: no harm to anybody, nobody can pick it up. */
    private static void shoot(NomadEntity npc, ServerLevel level, VillageManager village) {
        Building range = workplace(Newcomer.ARCHER, village, npc.blockPosition());
        Vec3 eye = npc.getEyePosition();
        Vec3 aim = range instanceof ArcheryRangeBuilding yard && !yard.getLanes().isEmpty()
                ? Vec3.atCenterOf(yard.getLanes().getFirst().target()) : eye.add(npc.getLookAngle().scale(8)).add(0, -1, 0);
        Vec3 way = aim.subtract(eye);
        Arrow arrow = new Arrow(level, npc, new ItemStack(Items.ARROW), null);
        arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        arrow.setBaseDamage(0);
        arrow.shoot(way.x, way.y + way.horizontalDistance() * 0.07, way.z, 1.9F, 0.5F);
        level.addFreshEntity(arrow);
        level.playSound(null, npc, SoundEvents.ARROW_SHOOT, SoundSource.NEUTRAL, 1F, 1F);
    }

    /** Light and thunder on the roof, no fire and no harm. */
    private static void lightning(NomadEntity npc, ServerLevel level, VillageManager village) {
        BlockPos roof = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, npc.blockPosition());
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt == null) return;
        bolt.moveTo(Vec3.atBottomCenterOf(roof));
        bolt.setVisualOnly(true);
        level.addFreshEntity(bolt);
    }

    /** The seconds of the clip at which the hammer lands, as in the Sculptor's own SculptorMoves. */
    private static final double[] KNOCKS = {.3, .5, .7, 1.2, 1.4, 1.9}, SCRAPES = {.35, .9, 1.45, 2.15, 2.7};

    /** The Sculptor's own hammer and scraper on copper; the clip itself is silent. */
    private static void hammer(NomadEntity npc, ServerLevel level, VillagerAnimationState clip, int tick) {
        boolean scrapes = clip == VillagerAnimationState.SCULPT_COPPER_SCRAPE;
        if (!scrapes && clip != VillagerAnimationState.SCULPT_COPPER_KNOCK) return;
        for (double at : scrapes ? SCRAPES : KNOCKS) {
            if (tick != VillagerAnimationState.WORK_BLEND_TICKS + (int) Math.round(at * 20)) continue;
            level.playSound(null, npc, scrapes ? SoundEvents.GRINDSTONE_USE : SoundEvents.COPPER_HIT, SoundSource.NEUTRAL,
                    scrapes ? 0.15F : 0.7F, 1.3F + npc.getRandom().nextFloat() * 0.3F);
        }
    }

    /** A dented copper golem of the village that stands near is whole again. */
    private static void mendGolem(NomadEntity npc, ServerLevel level) {
        for (CopperGolemEntity golem : level.getEntitiesOfClass(CopperGolemEntity.class, new AABB(npc.blockPosition()).inflate(8))) {
            if (golem.getHealth() >= golem.getMaxHealth()) continue;
            golem.setHealth(golem.getMaxHealth());
            level.playSound(null, golem, SoundEvents.IRON_GOLEM_REPAIR, SoundSource.NEUTRAL, 0.8F, 1.4F);
            return;
        }
    }

    private static void sparkle(ServerLevel level, net.minecraft.core.particles.SimpleParticleType kind, Vec3 at, int count) {
        level.sendParticles(kind, at.x, at.y, at.z, count, 0.3, 0.3, 0.3, 0.02);
    }
}
