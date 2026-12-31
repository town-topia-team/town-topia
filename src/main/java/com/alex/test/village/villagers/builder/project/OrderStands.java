package com.alex.test.village.villagers.builder.project;

import com.alex.test.village.villagers.builder.blueprint.Blueprint;
import com.alex.test.village.villagers.builder.blueprint.BlueprintKind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * An order's armour stands (round 20 of the 12-28 plan). They are no blocks, so no cell of the blueprint and no step on the
 * bar knows them. Each goes by its place in {@link BlueprintKind#stands}: which are seen to, which he put up himself, and who
 * paid for those. Saved, not looked up in the world: where that is not loaded he would find none and put up a second.
 */
public final class OrderStands {
    public static final Item ITEM = Items.ARMOR_STAND;

    /** One he put up. */
    private record Own(UUID stand, int cell, PlacedCells.Payer payer) {}

    private final BitSet done = new BitSet();
    private final Map<Integer, Own> own = new TreeMap<>();
    /** Cells of those he could not put up, or not take away again, with why; until "Try again". */
    private final Map<Integer, PutOff> left = new TreeMap<>();
    /** Not saved: the Builder who is at them. */
    @Nullable public UUID setter;

    // =========================================================================
    // What there is to do
    // =========================================================================

    /** The next one to put up, or to take away again; -1 when there is none. */
    public int next(BuildProjects.Project project, Blueprint blueprint) {
        if (project.takeDown) {
            for (Map.Entry<Integer, Own> each : own.entrySet()) if (!left.containsKey(each.getValue().cell())) return each.getKey();
            return -1;
        }
        List<BlueprintKind.Stand> stands = blueprint.kind().stands();
        for (int i = 0; i < stands.size(); i++) if (!done.get(i) && !left.containsKey(cell(blueprint, i))) return i;
        return -1;
    }

    /** How many are still to be put up, those he could not put up too. */
    int open(BuildProjects.Project project, Blueprint blueprint) {
        int stands = blueprint.kind().stands().size();
        return project.takeDown ? 0 : stands - done.get(0, stands).cardinality();
    }

    public static int cell(Blueprint blueprint, int index) {
        BlockPos at = blueprint.kind().stands().get(index).at();
        return blueprint.index(at.getX(), at.getY(), at.getZ());
    }

    /** It stands: a player was quicker. */
    public void seen(int index) {
        done.set(index);
    }

    /** He put it up. */
    public void up(int index, int cell, ArmorStand stand, PlacedCells.Payer payer) {
        done.set(index);
        own.put(index, new Own(stand.getUUID(), cell, payer));
    }

    /** The one he put up, still in the world and nobody else's since; null else. */
    @Nullable
    public ArmorStand own(ServerLevel level, int index) {
        Own one = own.get(index);
        return one != null && level.getEntity(one.stand()) instanceof ArmorStand stand && stand.isAlive() && !stand.hasCustomName()
                ? stand : null;
    }

    public int ownCell(int index) {
        return own.get(index).cell();
    }

    public PlacedCells.Payer payer(int index) {
        return own.get(index).payer();
    }

    /** Not his any more: taken away, or gone. */
    public void gone(int index) {
        own.remove(index);
    }

    // =========================================================================
    // Those he could not do
    // =========================================================================

    public void leave(int cell, PutOff why) {
        left.put(cell, why);
    }

    /** Why the armour stand of this cell was left; null when none was. */
    @Nullable
    PutOff why(int cell) {
        return left.get(cell);
    }

    /** He looks at all of them again. */
    public void tryAgain() {
        left.clear();
    }

    /** {@code missed} with their cells, lowest first. */
    public int[] with(int[] missed) {
        return left.isEmpty() ? missed
                : IntStream.concat(IntStream.of(missed), left.keySet().stream().mapToInt(cell -> cell)).sorted().distinct().toArray();
    }

    /** Only the cells of {@code missed} are still left out. */
    void keepLeft(int[] missed) {
        left.keySet().removeIf(cell -> IntStream.of(missed).noneMatch(one -> one == cell));
    }

    /** What he left is as it was: none stands there, or the one that was to go does. Not loaded: as it was. */
    boolean stillLeft(Level level, BuildProjects.Project project, int cell) {
        BlockPos pos = project.pos(cell);
        if (!(level instanceof ServerLevel server) || !server.areEntitiesLoaded(ChunkPos.asLong(pos))) return true;
        if (!project.takeDown) return !there(level, pos);
        return own.entrySet().stream().anyMatch(each -> each.getValue().cell() == cell && own(server, each.getKey()) != null);
    }

    // =========================================================================
    // In the world
    // =========================================================================

    /** An armour stand stands in this cell already, whoever's. */
    public static boolean there(Level level, BlockPos pos) {
        return !level.getEntitiesOfClass(ArmorStand.class, new AABB(pos),
                stand -> stand.isAlive() && !stand.isMarker() && stand.blockPosition().equals(pos)).isEmpty();
    }

    /** Nothing is on it, so nothing of a player's goes with it. */
    public static boolean bare(ArmorStand stand) {
        for (ItemStack item : stand.getAllSlots()) if (!item.isEmpty()) return false;
        return true;
    }

    /** What would keep one from standing here, bodies aside; null when it can. */
    @Nullable
    public static PutOff keptOut(Level level, BlockPos pos) {
        double floor = BlueprintKind.standsAt(level.getBlockState(pos));
        if (floor < 0 || !level.noBlockCollision(null, box(pos, floor))) return PutOff.NO_ROOM;
        return floor == 0 && level.getBlockState(pos.below()).getCollisionShape(level, pos.below()).isEmpty() ? PutOff.NO_HOLD : null;
    }

    /** Who stands where it goes. */
    public static List<LivingEntity> bodies(Level level, BlockPos pos) {
        return level.getEntitiesOfClass(LivingEntity.class, box(pos, 0), body -> !body.isSpectator() && !(body instanceof ArmorStand));
    }

    private static AABB box(BlockPos pos, double floor) {
        return EntityType.ARMOR_STAND.getDimensions().makeBoundingBox(foot(pos, floor));
    }

    private static Vec3 foot(BlockPos pos, double floor) {
        return new Vec3(pos.getX() + 0.5, pos.getY() + floor, pos.getZ() + 0.5);
    }

    /** Puts up a bare one, as a player's hand does; null when another mod forbids it. */
    @Nullable
    public static ArmorStand put(ServerLevel level, BlockPos pos, Direction facing) {
        Vec3 foot = foot(pos, Math.max(0, BlueprintKind.standsAt(level.getBlockState(pos))));
        ArmorStand stand = new ArmorStand(level, foot.x, foot.y, foot.z);
        stand.moveTo(foot.x, foot.y, foot.z, facing.toYRot(), 0.0F);
        return level.addFreshEntity(stand) ? stand : null;
    }

    // =========================================================================
    // Saving
    // =========================================================================

    /** The order that takes the building down again knows the ones that are his. */
    void copy(OrderStands from) {
        own.clear();
        own.putAll(from.own);
    }

    boolean isEmpty() {
        return done.isEmpty() && own.isEmpty() && left.isEmpty();
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLongArray("done", done.toLongArray());
        ListTag list = new ListTag();
        own.forEach((index, each) -> {
            CompoundTag one = new CompoundTag();
            one.putInt("index", index);
            one.putInt("cell", each.cell());
            one.putUUID("stand", each.stand());
            if (each.payer().free()) one.putBoolean("free", true);
            if (each.payer().giver() != null) one.putUUID("giver", each.payer().giver());
            list.add(one);
        });
        tag.put("own", list);
        int[] cells = new int[left.size() * 2];
        int i = 0;
        for (Map.Entry<Integer, PutOff> each : left.entrySet()) {
            cells[i++] = each.getKey();
            cells[i++] = each.getValue().save(false);
        }
        tag.putIntArray("left", cells);
        return tag;
    }

    void load(CompoundTag tag) {
        done.clear();
        done.or(BitSet.valueOf(tag.getLongArray("done")));
        own.clear();
        for (Tag each : tag.getList("own", Tag.TAG_COMPOUND)) {
            CompoundTag one = (CompoundTag) each;
            if (!one.hasUUID("stand")) continue;
            PlacedCells.Payer payer = one.getBoolean("free") ? PlacedCells.Payer.NOBODY
                    : PlacedCells.Payer.of(one.hasUUID("giver") ? one.getUUID("giver") : null);
            own.put(one.getInt("index"), new Own(one.getUUID("stand"), one.getInt("cell"), payer));
        }
        left.clear();
        int[] cells = tag.getIntArray("left");
        for (int i = 0; i + 1 < cells.length; i += 2) left.put(cells[i], PutOff.of((byte) cells[i + 1]));
    }
}
