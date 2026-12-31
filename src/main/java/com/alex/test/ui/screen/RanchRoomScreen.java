package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.ui.RanchRoomMenu;
import com.alex.test.ui.RanchRoomMenu.Beast;
import com.alex.test.ui.RanchRoomMenu.Snapshot;
import com.alex.test.village.villagers.butcher.behavior.ButcherActivity;
import com.alex.test.village.villagers.rancher.RanchAnimals;
import com.alex.test.village.villagers.rancher.RanchChecks;
import com.alex.test.village.villagers.rancher.RanchHappenings;
import com.alex.test.village.villagers.rancher.RanchKeepers;
import com.alex.test.village.villagers.rancher.RanchOutside;
import com.alex.test.village.villagers.rancher.RanchRoundUp;
import com.alex.test.village.villagers.rancher.RanchStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A Ranch (10-24; since 12-29 as {@link WorkRoomScreen} shows a place): the pen with its fence, gate and pond, and the animals
 * where they are, the game's own when it has them, else small coloured figures. Its tabs: each kind and why it is bred or not,
 * what would help the pen, the Ranchers and what happened lately, and the animals outside the fence. Look only.
 */
public final class RanchRoomScreen extends WorkRoomScreen<RanchRoomMenu> {
    private static final int TAB_ANIMALS = 0, TAB_TIPS = 1, TAB_RANCHER = 2;
    /** Over this many floor tiles the pen is drawn plain, without the world's blocks: recording them is slow. */
    private static final int MAX_REAL_TILES = 1500;
    /** Tiles a pen needs to work (RanchBuilding.REQUIRED_TILES). */
    private static final int RECOMMENDED_TILES = 24;

    private static final int WATER = 0xFF3F76E4, TOKEN_BOX = 0xFFE6D49A, OTHER = 0xFF8C8C8C, MOOSHROOM = 0xFFA52A1E;
    /** Marks under an animal: something to collect now (egg, hide, wool), or in love. */
    private static final int READY = 0xFFE6D49A, IN_LOVE = 0xFFE889B0;
    /** A sheared sheep's bare skin. */
    private static final int SHEARED = 0xFFD9C7B0;
    /** Marks under animals outside the fence: one of this pen's that got out, a loose one of no pen. */
    private static final int STRAY = 0xFFE05A4E, LOOSE = 0xFF9A9A9A;
    private static final int CHIP_H = 11, TEXT_X = 34;

    /** What this game shows at the pen: whether it has it, the gate, stairs or slabs at it, grass and tiles a mob could spawn on. */
    private record BlockScan(boolean seen, boolean gate, boolean open, int snags, int grass, int dark) {
        static final BlockScan UNSEEN = new BlockScan(false, false, false, 0, 0, 0);
    }

    /** The four kinds the Rancher keeps, in the order they are listed, with their figure's colours. */
    private record Kind(EntityType<?> type, Item egg, int body, int head) {}
    private static final List<Kind> KINDS = List.of(
            new Kind(EntityType.COW, Items.COW_SPAWN_EGG, 0xFF4B3621, 0xFF5E4630),
            new Kind(EntityType.SHEEP, Items.SHEEP_SPAWN_EGG, 0xFFEDEDED, 0xFFD9C7B0),
            new Kind(EntityType.PIG, Items.PIG_SPAWN_EGG, 0xFFF0A5A2, 0xFFF0A5A2),
            new Kind(EntityType.CHICKEN, Items.CHICKEN_SPAWN_EGG, 0xFFF5D547, 0xFFF5D547));

    /** A figure's size in blocks, adult: body length and width, leg height, back height, head size. */
    private record Figure(double length, double width, double legs, double top, double head) {}
    private static final Figure COW_FIGURE = new Figure(1.0, 0.62, 0.5, 1.2, 0.45);
    private static final Figure SHEEP_FIGURE = new Figure(0.9, 0.62, 0.45, 1.1, 0.4);
    private static final Figure PIG_FIGURE = new Figure(0.85, 0.6, 0.3, 0.8, 0.45);
    private static final Figure CHICKEN_FIGURE = new Figure(0.4, 0.3, 0.3, 0.6, 0.25);

    /** An on/off chip on a Rancher's card (look only) and its hover text. */
    private record Chip(String label, boolean on, List<Component> tip) {}

    private BlockScan scan = BlockScan.UNSEEN;

    public RanchRoomScreen(RanchRoomMenu menu, Inventory inventory, Component title) { super(menu, inventory, title); }

    private Snapshot pen() { return menu.snapshot(); }

    private boolean seen() { return real() && hasPlace(Minecraft.getInstance().level, pen().floor()); }

    // =========================================================================
    // The pen
    // =========================================================================

    @Override Item token() { return ModItems.RANCH.get(); }
    @Override Item jobToken() { return ModItems.RANCHER_TOKEN.get(); }

    @Override void drawWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        RoomWalls.ranch(graphics, x, y, width, height, headH);
    }

    @Override String placeName() { return ""; }

    @Override List<Key> keys() {
        List<Key> keys = new ArrayList<>(List.of(new Key(IN_LOVE, Tr.s("screen.dynamicvillages.ranch.key.in_love", "In love")),
                new Key(READY, Tr.s("screen.dynamicvillages.ranch.key.ready", "Collect"))));
        List<RanchOutside.Outsider> outside = pen().outside().listed();
        if (outside.stream().anyMatch(RanchOutside.Outsider::stray)) keys.add(new Key(STRAY, Tr.s("screen.dynamicvillages.ranch.key.stray", "Got out")));
        if (outside.stream().anyMatch(out -> !out.stray())) keys.add(new Key(LOOSE, Tr.s("screen.dynamicvillages.ranch.key.loose", "Loose")));
        return keys;
    }

    @Override Model model() { return new Model(pen().floor(), List.of(), Set.of()); }
    @Override Set<BlockPos> used() { return Set.of(); }
    @Override Set<BlockPos> inside() { return new LinkedHashSet<>(pen().water()); }
    @Override List<Worker> workers() { return List.of(); }
    @Override boolean real() { return pen().floor().size() <= MAX_REAL_TILES; }
    /** A pen this game does not have, or that is drawn plain, gets low walls in place of its fence. */
    @Override boolean walled() { return !seen(); }

    private Set<BlockPos> cells() {
        Set<BlockPos> cells = new LinkedHashSet<>(pen().floor());
        cells.addAll(pen().water());
        return cells;
    }

    /** The fence, the gate and the framed token. */
    @Override void addOutside(RoomSchematicView view, ClientLevel world, Set<BlockPos> drawn) {
        if (walled()) return;
        BlockPos gate = menu.gatePos();
        Set<BlockPos> done = new HashSet<>(drawn), pen = cells();
        // The block under each tile and piece is drawn as its floor.
        for (BlockPos pos : drawn) done.add(pos.below());
        for (int up = -1; up <= 1; up++) {
            BlockPos pos = gate.above(up);
            if (up >= 0 && !(world.getBlockState(pos).getBlock() instanceof FenceGateBlock)) continue;
            // The gate may stand on a tile of the floor, where nothing of it is drawn yet.
            if (up >= 0 ? view.addDraw(world, pos, 0, gate) : done.add(pos) && view.addDraw(world, pos, 0, null)) {
                view.addBlockBox(pos, 0, 1, up >= 0 ? gate : null, null);
            }
            done.add(pos);
        }
        for (BlockPos post : fenceCells(world, pen, Set.of(gate, gate.above()), pen().frame())) {
            addWhole(view, world, post, done);
            if (!pen.contains(post.below())) addWhole(view, world, post.below(), done);
            // A torch or a lantern on the fence.
            BlockPos top = post.above();
            VoxelShape shape = world.getBlockState(top).getCollisionShape(world, top);
            if ((shape.isEmpty() || shape.max(Direction.Axis.Y) < 0.95) && done.add(top)) view.addDraw(world, top, 0, null);
        }
        addToken(view, world, pen().frame(), pen().frame());
    }

    /** The pond and the animals; those outside only as far as the pen's own circle, or the view would zoom out for them. */
    @Override void addMarks(RoomSchematicView view, @Nullable ClientLevel world) {
        for (BlockPos spot : pen().water()) {
            view.addBox(spot.getX(), spot.getY() - 0.18, spot.getZ(), spot.getX() + 1, spot.getY() + 0.8, spot.getZ() + 1, WATER, spot, null, 0, true);
        }
        BlockPos frame = pen().frame();
        if (world == null) {
            view.addBox(frame.getX() + 0.34, frame.getY() + 0.34, frame.getZ() + 0.34, frame.getX() + 0.66, frame.getY() + 0.66, frame.getZ() + 0.66,
                    TOKEN_BOX, frame, null, 0, true);
        }
        long now = gameTime();
        for (Beast beast : pen().animals()) addAnimal(view, beast, now, 0);
        for (RanchOutside.Outsider out : nearby()) addAnimal(view, beastOf(out), 0, out.stray() ? STRAY : LOOSE);
    }

    /** The animals outside the fence that stand within the circle the view fits round the pen. */
    private List<RanchOutside.Outsider> nearby() {
        Set<BlockPos> outline = cells();
        outline.add(menu.gatePos());
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        int lowY = Integer.MAX_VALUE, highY = Integer.MIN_VALUE;
        for (BlockPos pos : outline) {
            minX = Math.min(minX, pos.getX() - 1); maxX = Math.max(maxX, pos.getX() + 1);
            minZ = Math.min(minZ, pos.getZ() - 1); maxZ = Math.max(maxZ, pos.getZ() + 1);
            lowY = Math.min(lowY, pos.getY()); highY = Math.max(highY, pos.getY());
        }
        double cx = (minX + maxX + 1) / 2.0, cz = (minZ + maxZ + 1) / 2.0;
        double reach = Math.hypot((maxX + 1 - minX) / 2.0, (maxZ + 1 - minZ) / 2.0);
        List<RanchOutside.Outsider> near = new ArrayList<>();
        for (RanchOutside.Outsider out : pen().outside().listed()) {
            if (Math.hypot(out.x() - cx, out.z() - cz) + 0.7 <= reach && out.y() >= lowY - 3 && out.y() <= highY + 4) near.add(out);
        }
        return near;
    }

    private static Beast beastOf(RanchOutside.Outsider out) {
        return new Beast(out.type(), out.x(), out.y(), out.z(), out.facing(), out.baby(), 0, 0, 0, 0, out.wool(),
                "", "", "", false, out.entityId());
    }

    private static long gameTime() {
        ClientLevel world = Minecraft.getInstance().level;
        return world == null ? 0 : world.getGameTime();
    }

    private static boolean hasProduct(Beast beast) {
        if (beast.baby()) return false;
        EntityType<?> type = typeOf(beast);
        return type == EntityType.CHICKEN || type == EntityType.COW || type == EntityType.MOOSHROOM;
    }

    @Nullable private static EntityType<?> typeOf(Beast beast) {
        return EntityType.byString(beast.type()).orElse(null);
    }

    private static boolean readyToCollect(Beast beast, long now) {
        if (beast.baby()) return false;
        if (typeOf(beast) == EntityType.SHEEP) return beast.wool() >= 0;
        return hasProduct(beast) && beast.productAt() <= now;
    }

    /**
     * The fence round the pen: next to each floor or pond cell (corners too), the fence, wall or bars
     * standing there or one block up or down, else the block that closes the pen at that height (a
     * house wall, a hill). The gate and the token's cell are left out. The Dig Site screen uses it too.
     */
    static List<BlockPos> fenceCells(ClientLevel world, Set<BlockPos> pen, Set<BlockPos> gateCells,
                                             BlockPos frame) {
        Set<BlockPos> found = new LinkedHashSet<>();
        for (BlockPos cell : pen) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    BlockPos next = cell.offset(dx, 0, dz);
                    if (RoomSchematicView.isInside(pen, next) || next.equals(frame)) continue;
                    BlockPos post = null;
                    for (int dy : new int[] {0, 1, -1}) {
                        BlockPos at = next.above(dy);
                        if (isFence(world.getBlockState(at))) {
                            post = at;
                            break;
                        }
                    }
                    if (post == null && !world.getBlockState(next).getCollisionShape(world, next).isEmpty()) post = next;
                    if (post == null || gateCells.contains(post)) continue;
                    found.add(post.immutable());
                    BlockPos up = post.above();
                    if (!gateCells.contains(up) && isFence(world.getBlockState(up))) found.add(up.immutable());
                }
            }
        }
        return new ArrayList<>(found);
    }

    private static boolean isFence(BlockState state) {
        return state.getBlock() instanceof FenceBlock || state.getBlock() instanceof FenceGateBlock
                || state.getBlock() instanceof WallBlock || state.getBlock() instanceof IronBarsBlock;
    }

    static List<BlockPos> coverings(ClientLevel world, Set<BlockPos> floor) {
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos tile : floor) {
            BlockState state = world.getBlockState(tile);
            if (state.isAir() || !state.getFluidState().isEmpty() || isFence(state)) continue;
            VoxelShape shape = state.getCollisionShape(world, tile);
            if (shape.isEmpty() || shape.max(Direction.Axis.Y) <= 0.25) found.add(tile);
        }
        return found;
    }

    /**
     * One animal: the game's own, live, when it has it; else a small figure: legs, body and a head on the side it looks to.
     * Babies are smaller; a sheep is its wool's colour, bare when sheared. The mark under it is {@code markColor} when not 0
     * (an animal outside), else pink in love, else gold when there is something to collect now.
     */
    private static void addAnimal(RoomSchematicView view, Beast beast, long now, int markColor) {
        EntityType<?> type = typeOf(beast);
        Kind kind = kindOf(type);
        Figure figure = figureOf(type);
        double x = beast.x(), y = beast.y(), z = beast.z();
        BlockPos target = targetOf(beast.entityId());
        int mark = markColor != 0 ? markColor
                : beast.loveUntil() > now ? IN_LOVE : readyToCollect(beast, now) ? READY : 0;
        if (type != null && view.addEntity(beast.entityId(), type, target, mark)) return;
        if (figure == null) {
            // Not one of the Rancher's kinds: a plain grey block its size.
            EntityDimensions size = type != null ? type.getDimensions() : EntityDimensions.scalable(0.6f, 0.8f);
            double half = size.width() * 0.4 * (beast.baby() ? 0.55 : 1);
            double tall = size.height() * 0.85 * (beast.baby() ? 0.55 : 1);
            view.addBox(x - half, y, z - half, x + half, y + tall, z + half, OTHER, target, null, 0, true);
            view.addShadowFootprint(x - half, y, z - half, x + half, z + half);
            return;
        }
        double scale = beast.baby() ? 0.55 : 1;
        double head = figure.head() * (beast.baby() ? 0.75 : 1);
        double length = figure.length() * scale, width = figure.width() * scale;
        double legs = figure.legs() * scale, top = figure.top() * scale;
        Direction facing = Direction.from2DDataValue(beast.facing());
        boolean alongX = facing.getAxis() == Direction.Axis.X;
        double halfX = (alongX ? length : width) / 2, halfZ = (alongX ? width : length) / 2;
        int body = type == EntityType.MOOSHROOM ? MOOSHROOM
                : type == EntityType.SHEEP ? woolColor(beast.wool()) : kind.body();
        if (mark != 0) {
            double edge = 0.12;
            view.addBox(x - halfX - edge, y + 0.01, z - halfZ - edge, x + halfX + edge, y + 0.05, z + halfZ + edge,
                    mark, target, null, 0, true);
        }
        view.addBox(x - halfX * 0.8, y, z - halfZ * 0.8, x + halfX * 0.8, y + legs, z + halfZ * 0.8,
                dim(body), target, null, 0, true);
        view.addBox(x - halfX, y + legs, z - halfZ, x + halfX, y + top, z + halfZ, body, target, null, 0, true);
        double reach = length / 2 + head * 0.2;
        double hx = x + facing.getStepX() * reach, hz = z + facing.getStepZ() * reach;
        view.addBox(hx - head / 2, y + top - head * 0.75, hz - head / 2, hx + head / 2, y + top + head * 0.25,
                hz + head / 2, kind.head(), target, null, 0, true);
        view.addShadowFootprint(x - halfX, y, z - halfZ, x + halfX, z + halfZ);
    }

    @Nullable private static Kind kindOf(@Nullable EntityType<?> type) {
        EntityType<?> as = type == EntityType.MOOSHROOM ? EntityType.COW : type;
        for (Kind kind : KINDS) if (kind.type() == as) return kind;
        return null;
    }

    @Nullable private static Figure figureOf(@Nullable EntityType<?> type) {
        if (type == EntityType.COW || type == EntityType.MOOSHROOM) return COW_FIGURE;
        if (type == EntityType.SHEEP) return SHEEP_FIGURE;
        if (type == EntityType.PIG) return PIG_FIGURE;
        if (type == EntityType.CHICKEN) return CHICKEN_FIGURE;
        return null;
    }

    private static int woolColor(int dyeId) {
        if (dyeId < 0) return SHEARED;
        return 0xFF000000 | DyeColor.byId(dyeId).getTextureDiffuseColor();
    }

    private static int dim(int color) {
        int r = (int) (((color >> 16) & 0xFF) * 0.72), g = (int) (((color >> 8) & 0xFF) * 0.72);
        int b = (int) ((color & 0xFF) * 0.72);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /** The Ranchers that are in the pen now. */
    @Override Map<Integer, List<Component>> others() {
        Map<Integer, List<Component>> here = new LinkedHashMap<>();
        for (RanchKeepers.Keeper keeper : pen().keepers()) if (isHere(keeper)) here.put(keeper.entityId(), wordsOf(keeper));
        return here;
    }

    private boolean isHere(RanchKeepers.Keeper keeper) {
        ClientLevel world = Minecraft.getInstance().level;
        Entity entity = world == null ? null : world.getEntity(keeper.entityId());
        return entity != null && (pen().floor().contains(entity.blockPosition()) || pen().floor().contains(entity.blockPosition().above()));
    }

    private static List<Component> wordsOf(RanchKeepers.Keeper keeper) {
        return List.of(Component.literal(keeper.name()), RanchKeepers.text(keeper).withColor(StorageUi.MUTED));
    }

    // =========================================================================
    // Hover texts of the pen
    // =========================================================================

    @Override List<Component> doorWords() {
        return List.of(Tr.c("screen.dynamicvillages.ranch.tip.gate", "Gate"),
                Tr.c("screen.dynamicvillages.ranch.tip.gate.desc", "The Rancher and the animals go in and out here").withColor(StorageUi.MUTED));
    }

    @Override void describe(@Nullable ClientLevel world) {
        scan = scanBlocks();
        tip(pen().frame(), List.of(Tr.c("screen.dynamicvillages.ranch.tip.token", "Ranch token"),
                Tr.c("screen.dynamicvillages.ranch.tip.token.desc", "Right click it to open this window").withColor(StorageUi.MUTED)));
        for (BlockPos spot : pen().water()) {
            tip(spot, List.of(Tr.c("screen.dynamicvillages.ranch.tip.water", "Water"),
                    Tr.c("screen.dynamicvillages.ranch.tip.water.desc", "Part of the pen: an animal swimming here still counts as inside").withColor(StorageUi.MUTED)));
        }
        long now = gameTime();
        for (Beast beast : pen().animals()) tip(targetOf(beast.entityId()), wordsOf(beast, now));
        for (RanchOutside.Outsider out : nearby()) tip(targetOf(out.entityId()), wordsOf(out));
        describeShared(Map.of(), List.of());
    }

    private List<Component> wordsOf(Beast beast, long now) {
        EntityType<?> type = typeOf(beast);
        MutableComponent name = type != null ? type.getDescription().copy() : Component.literal(beast.type());
        List<Component> lines = new ArrayList<>();
        lines.add(name.append(Component.literal(", ").append(beast.baby() ? Tr.c("screen.dynamicvillages.ranch.tip.baby", "baby")
                : Tr.c("screen.dynamicvillages.ranch.tip.adult", "adult")).withColor(StorageUi.MUTED)));
        for (String detail : details(beast, type, now)) lines.add(Component.literal(detail).withColor(StorageUi.MUTED));
        if (type == EntityType.MOOSHROOM) {
            lines.add(Tr.c("screen.dynamicvillages.ranch.tip.mooshroom", "The Rancher combs its hide and milks it, but never breeds it").withColor(StorageUi.MUTED));
        } else if (kindOf(type) == null) {
            lines.add(Tr.c("screen.dynamicvillages.ranch.tip.other", "The Rancher leaves this animal alone").withColor(StorageUi.MUTED));
        }
        if (!beast.baby() && (type == EntityType.COW || type == EntityType.MOOSHROOM)) {
            lines.add((pen().milkWanted() > 0 ? Tr.c("screen.dynamicvillages.ranch.tip.milk_now", "The Cook wants milk for a cake, so cows are milked now")
                    : Tr.c("screen.dynamicvillages.ranch.tip.milk_later", "Cows are milked only when the Cook wants milk for a cake")).withColor(StorageUi.MUTED));
        }
        return lines;
    }

    /**
     * One animal's grey hover lines: a player's pet or ride, who leads or tends it, then for the
     * Rancher's kinds what it gives (wool, egg, hide) and where it stands with breeding or growing up.
     */
    private static List<String> details(Beast beast, @Nullable EntityType<?> type, long now) {
        List<String> out = new ArrayList<>();
        if (!beast.name().isEmpty()) {
            out.add(Tr.s("screen.dynamicvillages.ranch.tip.named", "Named %s: a player's pet, the Butcher never takes it", beast.name()));
        } else if (beast.saddled()) {
            out.add(Tr.s("screen.dynamicvillages.ranch.tip.saddled", "Saddled: a player's ride, the Butcher never takes it"));
        }
        if (RanchRoomMenu.FENCE_POST.equals(beast.leader())) {
            out.add(Tr.s("screen.dynamicvillages.ranch.tip.tied", "Tied to a fence post"));
        } else if (!beast.leader().isEmpty()) {
            out.add(Tr.s("screen.dynamicvillages.ranch.tip.led", "Being led by %s", who(beast.leader())));
        } else if (!beast.tender().isEmpty()) {
            out.add(Tr.s("screen.dynamicvillages.ranch.tip.tended", "%s is working on it", who(beast.tender())));
        }
        if (kindOf(type) == null) return out;
        if (!beast.baby()) {
            if (type == EntityType.SHEEP) {
                out.add(beast.wool() >= 0 ? Tr.s("screen.dynamicvillages.ranch.tip.woolly", "Woolly: ready to shear")
                        : Tr.s("screen.dynamicvillages.ranch.tip.sheared", "Sheared: it eats grass to grow its wool back"));
            } else if (type == EntityType.CHICKEN) {
                out.add(beast.productAt() <= now ? Tr.s("screen.dynamicvillages.ranch.tip.egg_ready", "Egg ready to collect")
                        : Tr.s("screen.dynamicvillages.ranch.tip.egg_in", "Next egg %s", in(beast.productAt() - now)));
            } else {
                out.add(beast.productAt() <= now ? Tr.s("screen.dynamicvillages.ranch.tip.hide_ready", "Hide ready to comb off")
                        : Tr.s("screen.dynamicvillages.ranch.tip.hide_in", "Next hide %s", in(beast.productAt() - now)));
            }
        }
        if (type == EntityType.MOOSHROOM) return out;
        if (beast.baby()) {
            out.add(beast.grownAt() > now ? Tr.s("screen.dynamicvillages.ranch.tip.grows", "Grows up %s", in(beast.grownAt() - now))
                    : Tr.s("screen.dynamicvillages.ranch.tip.grows_soon", "Grows up any moment now"));
        } else if (beast.loveUntil() > now) {
            out.add(Tr.s("screen.dynamicvillages.ranch.tip.in_love", "In love: looking for a mate"));
        } else if (beast.breedAt() > now) {
            out.add(Tr.s("screen.dynamicvillages.ranch.tip.rest", "Can breed again %s", in(beast.breedAt() - now)));
        } else {
            out.add(Tr.s("screen.dynamicvillages.ranch.tip.can_breed", "Ready to breed"));
        }
        return out;
    }

    private static String in(long ticks) {
        return RanchStatus.in(ticks).getString();
    }

    private static String who(String name) {
        return "?".equals(name) ? Tr.s("screen.dynamicvillages.ranch.tip.someone", "someone") : name;
    }

    private static String outsiderTitle(RanchOutside.Outsider out, @Nullable EntityType<?> type) {
        String name = type != null ? type.getDescription().getString() : out.type();
        String what = out.stray() ? Tr.s("screen.dynamicvillages.ranch.outside.stray", "got out")
                : Tr.s("screen.dynamicvillages.ranch.outside.loose", "loose");
        String title = Tr.s("screen.dynamicvillages.ranch.herd.both", "%s, %s", name, what);
        return out.baby() ? Tr.s("screen.dynamicvillages.ranch.herd.both", "%s, %s", title,
                Tr.s("screen.dynamicvillages.ranch.tip.baby", "baby")) : title;
    }

    /** An animal outside: why it is or is not led in, who leads it, where it stands. */
    private static List<Component> wordsOf(RanchOutside.Outsider out) {
        EntityType<?> type = EntityType.byString(out.type()).orElse(null);
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(outsiderTitle(out, type)));
        lines.add(RanchRoundUp.text(out.why()).withColor(toneColor(RanchRoundUp.tone(out.why().reason()))));
        if (!out.leader().isEmpty()) lines.add(Tr.c("screen.dynamicvillages.ranch.tip.led", "Being led by %s", who(out.leader())).withColor(StorageUi.MUTED));
        lines.add((out.stray()
                ? Tr.c("screen.dynamicvillages.ranch.outside.stray_desc", "One of this pen's animals: a Rancher, or an idle Butcher, leads it back in")
                : Tr.c("screen.dynamicvillages.ranch.outside.loose_desc", "Belongs to no pen: with Rounding Up on, a Rancher leads it in while there is room"))
                .withColor(StorageUi.MUTED));
        if (out.letGo()) lines.add(Tr.c("screen.dynamicvillages.ranch.outside.let_go", "A villager gave up leading it and let it go here").withColor(StorageUi.MUTED));
        lines.add(Tr.c("screen.dynamicvillages.ranch.outside.where", "%s blocks from the gate, at %s %s %s", out.distance(),
                (int) Math.floor(out.x()), (int) Math.floor(out.y()), (int) Math.floor(out.z())).withColor(StorageUi.MUTED));
        return lines;
    }

    private static int toneColor(RanchStatus.Tone tone) {
        return switch (tone) {
            case GOOD -> StorageUi.ACCENT;
            case WAIT -> StorageUi.GOLD;
            case BLOCKED -> StorageUi.DENIED;
        };
    }

    // =========================================================================
    // Counting
    // =========================================================================

    private int[] herd(EntityType<?> type) {
        String id = EntityType.getKey(type).toString();
        int[] count = new int[2];
        for (Beast beast : pen().animals()) {
            if (beast.type().equals(id)) count[beast.baby() ? 1 : 0]++;
        }
        return count;
    }

    /** Animals in the pen that are none of the four kinds, by name, in the order first seen. */
    private Map<String, Integer> strangers() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Beast beast : pen().animals()) {
            EntityType<?> type = typeOf(beast);
            if (type != null && type != EntityType.MOOSHROOM && kindOf(type) != null) continue;
            counts.merge(type != null ? type.getDescription().getString() : beast.type(), 1, Integer::sum);
        }
        return counts;
    }

    private static String kindName(EntityType<?> type) {
        if (type == EntityType.COW) return Tr.s("screen.dynamicvillages.ranch.kind.cows", "Cows");
        if (type == EntityType.SHEEP) return Tr.s("screen.dynamicvillages.ranch.kind.sheep", "Sheep");
        if (type == EntityType.PIG) return Tr.s("screen.dynamicvillages.ranch.kind.pigs", "Pigs");
        return Tr.s("screen.dynamicvillages.ranch.kind.chickens", "Chickens");
    }

    private static String herdText(int adults, int babies) {
        if (adults + babies == 0) return Tr.s("screen.dynamicvillages.ranch.herd.none", "None yet");
        String grown = adults == 1 ? Tr.s("screen.dynamicvillages.ranch.herd.adult", "1 adult")
                : Tr.s("screen.dynamicvillages.ranch.herd.adults", "%s adults", adults);
        if (babies == 0) return grown;
        String young = babies == 1 ? Tr.s("screen.dynamicvillages.ranch.herd.baby", "1 baby")
                : Tr.s("screen.dynamicvillages.ranch.herd.babies", "%s babies", babies);
        return adults == 0 ? young : Tr.s("screen.dynamicvillages.ranch.herd.both", "%s, %s", grown, young);
    }

    /** "3 eggs, 2 sheep to shear", or empty when there is nothing to collect. */
    private String readyNow(long now) {
        int eggs = 0, sheep = 0, hides = 0;
        for (Beast beast : pen().animals()) {
            if (!readyToCollect(beast, now)) continue;
            EntityType<?> type = typeOf(beast);
            if (type == EntityType.CHICKEN) eggs++;
            else if (type == EntityType.SHEEP) sheep++;
            else hides++;
        }
        List<String> parts = new ArrayList<>();
        if (eggs > 0) parts.add(eggs == 1 ? Tr.s("screen.dynamicvillages.ranch.ready.egg", "1 egg") : Tr.s("screen.dynamicvillages.ranch.ready.eggs", "%s eggs", eggs));
        if (hides > 0) parts.add(hides == 1 ? Tr.s("screen.dynamicvillages.ranch.ready.hide", "1 hide") : Tr.s("screen.dynamicvillages.ranch.ready.hides", "%s hides", hides));
        if (sheep > 0) parts.add(sheep == 1 ? Tr.s("screen.dynamicvillages.ranch.ready.sheep_one", "1 sheep to shear")
                : Tr.s("screen.dynamicvillages.ranch.ready.sheep", "%s sheep to shear", sheep));
        return String.join(", ", parts);
    }

    /**
     * Reads the pen's blocks from the client's world: the gate and whether it is open, stairs or
     * slabs two tiles either side of it along the way through, grass (a grass block under a tile or
     * short grass on it, what sheep eat) and tiles with no torch light a mob could stand on.
     */
    private BlockScan scanBlocks() {
        ClientLevel world = Minecraft.getInstance().level;
        BlockPos gate = menu.gatePos();
        if (world == null || !world.isLoaded(gate)) return BlockScan.UNSEEN;
        BlockState gateState = world.getBlockState(gate);
        boolean isGate = gateState.getBlock() instanceof FenceGateBlock;
        boolean open = isGate && gateState.getValue(FenceGateBlock.OPEN);
        int snags = 0;
        if (isGate) {
            Direction through = gateState.getValue(FenceGateBlock.FACING);
            for (int step = -2; step <= 2; step++) {
                BlockPos tile = gate.relative(through, step);
                if (world.isLoaded(tile) && isSnag(world, tile)) snags++;
            }
        }
        int grass = 0, dark = 0;
        for (BlockPos tile : pen().floor()) {
            if (!world.isLoaded(tile)) continue;
            BlockState cell = world.getBlockState(tile);
            BlockPos below = tile.below();
            BlockState ground = world.getBlockState(below);
            if (ground.is(Blocks.GRASS_BLOCK) || cell.is(Blocks.SHORT_GRASS)) grass++;
            if (world.getBrightness(LightLayer.BLOCK, tile) == 0 && cell.getCollisionShape(world, tile).isEmpty()
                    && cell.getFluidState().isEmpty() && ground.isFaceSturdy(world, below, Direction.UP)) {
                dark++;
            }
        }
        return new BlockScan(true, isGate, open, snags, grass, dark);
    }

    private static boolean isSnag(ClientLevel world, BlockPos tile) {
        return halfStep(world.getBlockState(tile)) || halfStep(world.getBlockState(tile.below()));
    }

    private static boolean halfStep(BlockState state) {
        return state.getBlock() instanceof StairBlock
                || state.getBlock() instanceof SlabBlock && state.getValue(SlabBlock.TYPE) == SlabType.BOTTOM;
    }

    // =========================================================================
    // Tips: what helps the pen work, and where its extra animals go
    // =========================================================================

    @Override List<Tip> tips() {
        Snapshot pen = pen();
        List<Tip> tips = new ArrayList<>();
        if (!pen.valid()) {
            tips.add(new Tip(true, Items.OAK_FENCE, Tr.s("screen.dynamicvillages.ranch.tips.pen", "The pen is not closed"),
                    Tr.s("screen.dynamicvillages.ranch.tips.pen.how", "Check that the fence goes all the way round and the gate shuts, then right-click the token again."), List.of()));
            return tips;
        }
        int tiles = pen.floor().size();
        if (tiles < RECOMMENDED_TILES) {
            tips.add(new Tip(true, Items.OAK_FENCE, Tr.s("screen.dynamicvillages.ranch.tips.small", "The pen is too small"),
                    Tr.s("screen.dynamicvillages.ranch.tips.small.how", "It has %1$s tiles and needs at least %2$s to work.", tiles, RECOMMENDED_TILES), List.of()));
        }
        if (scan.seen() && !scan.gate()) {
            tips.add(new Tip(true, Items.OAK_FENCE_GATE, Tr.s("screen.dynamicvillages.ranch.tips.no_gate", "The gate is gone"),
                    Tr.s("screen.dynamicvillages.ranch.tips.no_gate.how", "Put a fence gate back where it was, or the pen stops working."), List.of()));
        }
        int[] sheep = herd(EntityType.SHEEP);
        boolean sheepHere = sheep[0] + sheep[1] > 0;
        if (scan.seen() && sheepHere && scan.grass() == 0) {
            tips.add(new Tip(true, Items.SHORT_GRASS, Tr.s("screen.dynamicvillages.ranch.tips.no_grass", "No grass for the sheep"),
                    Tr.s("screen.dynamicvillages.ranch.tips.no_grass.how", "Sheared sheep only grow their wool back by eating grass."), targetsOf(EntityType.SHEEP)));
        }
        if (pen.keepers().isEmpty()) {
            tips.add(new Tip(false, jobToken(), Tr.s("screen.dynamicvillages.ranch.tips.no_rancher", "No Rancher here"),
                    Tr.s("screen.dynamicvillages.ranch.tips.no_rancher.how", "Give a Rancher Token to a villager without a job. A Rancher far from every player is not listed."), List.of()));
        }
        RanchStatus.Products products = pen.status().products();
        if (products.collectingOff()) {
            tips.add(new Tip(false, Items.COMPARATOR, Tr.s("screen.dynamicvillages.ranch.tips.collecting_off", "Nothing is collected"),
                    Tr.s("screen.dynamicvillages.ranch.tips.collecting_off.how", "Collecting is switched off for every Rancher: no wool, eggs or hides are gathered."), List.of()));
        }
        if (products.noShears()) {
            tips.add(new Tip(false, Items.SHEARS, Tr.s("screen.dynamicvillages.ranch.tips.no_shears", "No Rancher has shears"),
                    Tr.s("screen.dynamicvillages.ranch.tips.no_shears.how", "Woolly sheep are waiting. A Rancher gets a pair when hired; shears are not fetched from storage."), targetsOf(EntityType.SHEEP)));
        }
        if (scan.gate() && scan.open()) {
            tips.add(new Tip(false, Items.OAK_FENCE_GATE, Tr.s("screen.dynamicvillages.ranch.tips.gate_open", "The gate is open"),
                    Tr.s("screen.dynamicvillages.ranch.tips.gate_open.how", "Animals can walk out right now."), List.of(menu.gatePos())));
        }
        if (scan.gate() && scan.snags() > 0) {
            tips.add(new Tip(false, Items.OAK_STAIRS, Tr.s("screen.dynamicvillages.ranch.tips.snags", "Stairs or slabs at the gate"),
                    Tr.s("screen.dynamicvillages.ranch.tips.snags.how", "Animals on a lead can snag on half steps."), List.of(menu.gatePos())));
        }
        if (scan.seen() && scan.dark() > 0) {
            tips.add(new Tip(false, Items.TORCH, Tr.s("screen.dynamicvillages.ranch.tips.dark", "Tiles without torch light: %s", scan.dark()),
                    Tr.s("screen.dynamicvillages.ranch.tips.dark.how", "Mobs can spawn there at night."), List.of()));
        }
        RanchChecks.Report server = pen.checks();
        Item butchery = ModItems.BUTCHERY.get();
        switch (server.link()) {
            case NO_BUTCHERY -> tips.add(new Tip(false, butchery, Tr.s("screen.dynamicvillages.ranch.tips.no_butchery", "No Butchery in the village"),
                    Tr.s("screen.dynamicvillages.ranch.tips.no_butchery.how", "Extra animals are never culled, so the pen stays full."), List.of()));
            case NO_CHOPPING_BLOCK -> tips.add(new Tip(false, butchery, Tr.s("screen.dynamicvillages.ranch.tips.no_chopping", "No Butchery is ready"),
                    Tr.s("screen.dynamicvillages.ranch.tips.no_chopping.how", "It needs a chopping block with free floor beside it. Until then extra animals are never culled."), List.of()));
            case TOO_FAR -> tips.add(new Tip(false, butchery, Tr.s("screen.dynamicvillages.ranch.tips.butchery_far", "The Butchery is too far away"),
                    Tr.s("screen.dynamicvillages.ranch.tips.butchery_far.how", "It is %1$s blocks from the gate and %2$s is the most, so extra animals are never culled.", server.distance(), (int) ButcherActivity.MAX_BUTCHERY_DIST), List.of()));
            case OK -> {
                if (server.paused()) tips.add(new Tip(false, butchery, Tr.s("screen.dynamicvillages.ranch.tips.paused", "The Butchery is paused"),
                        Tr.s("screen.dynamicvillages.ranch.tips.paused.how", "Animals were given up there, so it waits until tomorrow morning. Its window says why."), List.of()));
                if (server.butchers() == RanchChecks.Butchers.NONE) tips.add(new Tip(false, ModItems.BUTCHER_TOKEN.get(), Tr.s("screen.dynamicvillages.butchery.tips.no_butcher", "No butcher nearby"),
                        Tr.s("screen.dynamicvillages.ranch.tips.no_butcher.how", "So no extra animals are culled now. A Butcher far from every player is not listed."), List.of()));
                if (server.butchers() == RanchChecks.Butchers.ALL_OFF) tips.add(new Tip(false, ModItems.BUTCHER_TOKEN.get(), Tr.s("screen.dynamicvillages.ranch.tips.butcher_off", "The Butcher does not work"),
                        Tr.s("screen.dynamicvillages.ranch.tips.butcher_off.how", "Its Work switch is off, so extra animals are not culled."), List.of()));
            }
        }
        return tips;
    }

    /** What is as it should be, or only good to know. */
    private List<String> fine() {
        List<String> fine = new ArrayList<>();
        int tiles = pen().floor().size();
        if (tiles >= RECOMMENDED_TILES) fine.add(Tr.s("screen.dynamicvillages.ranch.check.size", "%s tiles: big enough", tiles));
        if (scan.gate() && !scan.open()) fine.add(Tr.s("screen.dynamicvillages.ranch.fine.gate", "The gate is shut"));
        if (scan.gate() && scan.snags() == 0) fine.add(Tr.s("screen.dynamicvillages.ranch.fine.flat", "Flat ground at the gate"));
        if (scan.seen() && scan.grass() > 0) fine.add(Tr.s("screen.dynamicvillages.ranch.fine.grass", "Grass for sheep: %s tiles", scan.grass()));
        if (scan.seen() && scan.dark() == 0) fine.add(Tr.s("screen.dynamicvillages.ranch.fine.lit", "Lit up, no mobs spawn inside"));
        if (pen().checks().link() == RanchChecks.Link.OK) fine.add(Tr.s("screen.dynamicvillages.ranch.fine.butchery", "Butchery %s blocks away", pen().checks().distance()));
        return fine;
    }

    private int renderChecks(GuiGraphics graphics, List<Tip> tips, int x, int y, int width, int mouseX, int mouseY) {
        if (tips.isEmpty()) y = drawNote(graphics, Tr.s("screen.dynamicvillages.ranch.tips.none", "Nothing is missing. The animals have all they need."), x + 1, y, width - 2, StorageUi.MUTED);
        else y = renderTips(graphics, tips, x, y, width);
        if (!pen().valid()) return y;
        y = renderFine(graphics, fine(), x, y, width);
        if (!scan.seen()) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.ranch.check.far", "Too far away to check the gate, grass and light. Come closer."), x + 2, y + 4, width - 4, StorageUi.MUTED);
        } else if (scan.grass() == 0 && herd(EntityType.SHEEP)[0] + herd(EntityType.SHEEP)[1] == 0) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.ranch.check.grass_later", "No grass: sheep kept here would need some to grow their wool back."), x + 2, y + 4, width - 4, StorageUi.MUTED);
        }
        RanchChecks.Report server = pen().checks();
        if (server.link() != RanchChecks.Link.OK || server.butchers() != RanchChecks.Butchers.WORKING) return y;
        y = heading(graphics, Tr.s("screen.dynamicvillages.ranch.section.keeps", "The Butcher keeps"), x, y + 5);
        for (int i = 0; i < RanchStatus.KINDS.size() && i < server.keep().size(); i++) {
            EntityType<?> kind = RanchStatus.KINDS.get(i);
            int keep = server.keep().get(i), most = pen().capacity();
            String name = kindName(kind);
            List<Component> words = wrapped(keep < 0 ? Tr.s("screen.dynamicvillages.ranch.check.keep_never", "%s: never culled, not on the Butcher's Livestock to cull list", name)
                    : keep >= most ? Tr.s("screen.dynamicvillages.ranch.check.keep_all", "%s: the Butcher keeps %s and the pen has room for %s, so none are ever extra", name, keep, most)
                    : Tr.s("screen.dynamicvillages.ranch.check.keep", "%s: the Butcher keeps %s adults and takes the rest", name, keep), StorageUi.TEXT);
            Item meat = RanchAnimals.meatFor(kind);
            y = thing(graphics, meat == null ? Items.LEAD : meat, name, keep < 0 ? Tr.s("screen.dynamicvillages.ranch.keeps.all", "All") : Tr.s("screen.dynamicvillages.ranch.keeps.adults", "%s adults", keep),
                    keep < 0 || keep >= most, false, words, targetsOf(kind), x, y, width, mouseX, mouseY);
        }
        return y;
    }

    // =========================================================================
    // The panel
    // =========================================================================

    @Override List<Tab> tabs(List<Tip> tips) {
        int outside = pen().outside().listed().size() + pen().outside().more();
        return List.of(new Tab(Items.WHEAT, Tr.s("screen.dynamicvillages.ranch.tab.animals", "Animals"), null),
                new Tab(Items.BELL, Tr.s("screen.dynamicvillages.tavern.tab.tips", "Tips"), tips.isEmpty() ? null : tips.size() + ""),
                new Tab(jobToken(), Tr.s("screen.dynamicvillages.ranch.tab.rancher", "Rancher"), null),
                new Tab(Items.LEAD, Tr.s("screen.dynamicvillages.ranch.tab.outside", "Outside"), outside == 0 ? null : outside + ""));
    }

    @Override void renderStatus(GuiGraphics graphics, int x, int y, int width) {
        Snapshot pen = pen();
        String ready = readyNow(gameTime());
        tokenCard(graphics, pen.valid() ? Tr.s("screen.dynamicvillages.ranch.ready", "Pen ready") : Tr.s("screen.dynamicvillages.ranch.tips.pen", "The pen is not closed"),
                pen.valid() ? StorageUi.TEXT : StorageUi.DENIED,
                ready.isEmpty() ? Tr.s("screen.dynamicvillages.ranch.card.nothing", "Nothing to collect") : ready, ready.isEmpty() ? StorageUi.MUTED : StorageUi.GOLD,
                Tr.s("screen.dynamicvillages.ranch.size", "%s tiles, %s of each kind", pen.floor().size(), pen.capacity()),
                cardWords(ready), x, y, width);
    }

    private List<Component> cardWords(String ready) {
        List<Component> words = new ArrayList<>();
        if (!ready.isEmpty()) words.addAll(wrapped(Tr.s("screen.dynamicvillages.ranch.ready.now", "Ready to collect: %s", ready), StorageUi.GOLD));
        words.addAll(Tr.lines("screen.dynamicvillages.ranch.card.tip", "Each animal needs 8 tiles of pen.\nEvery pen holds at least 2 of each kind."));
        return words;
    }

    @Override int renderPage(GuiGraphics graphics, int tab, List<Tip> tips, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        if (tab == TAB_TIPS) return renderChecks(graphics, tips, x, y, width, mouseX, hoverY);
        if (!pen().valid()) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.ranch.note.unavailable", "The pen is not recognised right now. Check that the fence is closed all round and the gate shuts, then right-click the token again."),
                    x + 1, y + 1, width - 2, StorageUi.MUTED);
        }
        return switch (tab) {
            case TAB_ANIMALS -> renderAnimals(graphics, x, y + 1, width, mouseX, mouseY);
            case TAB_RANCHER -> renderRanchers(graphics, x, y, width, mouseX, mouseY, hoverY);
            default -> renderOutside(graphics, x, y, width, mouseX, mouseY);
        };
    }

    private List<BlockPos> targetsOf(EntityType<?> kind) {
        String id = EntityType.getKey(kind).toString();
        return pen().animals().stream().filter(beast -> beast.type().equals(id)).map(beast -> targetOf(beast.entityId())).toList();
    }

    /** A card for each kind: how many there are, why it is bred or not, and how full its share of the pen is. */
    private int renderAnimals(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        Snapshot pen = pen();
        long now = gameTime();
        for (Kind kind : KINDS) {
            RanchStatus.KindLine line = lineFor(kind.type());
            int[] herd = herd(kind.type());
            int heads = herd[0] + herd[1];
            String why = line == null ? herdText(herd[0], herd[1]) : RanchStatus.text(line, now).getString();
            int ink = line == null ? StorageUi.MUTED : line.reason() == RanchStatus.Reason.IN_LOVE ? IN_LOVE : toneColor(RanchStatus.tone(line.reason()));
            int height = Math.max(30, 14 + font.split(Component.literal(why), width - TEXT_X - 4).size() * LINE + 7);
            WorkRoomLook.card(graphics, x, y, width, height);
            if (inSight(y, height)) renderBeast(graphics, bestOf(kind), kind.egg(), x + 3, y + 3, mouseX, mouseY);
            String count = Tr.s("screen.dynamicvillages.ranch.count", "%s / %s", heads, pen.capacity());
            int countX = x + width - 5 - font.width(count);
            graphics.drawString(font, count, countX, y + 4, heads >= pen.capacity() ? StorageUi.GOLD : StorageUi.TEXT, false);
            graphics.drawString(font, trim(kindName(kind.type()), countX - x - TEXT_X - 4), x + TEXT_X, y + 4, StorageUi.TEXT, false);
            drawNote(graphics, why, x + TEXT_X, y + 14, width - TEXT_X - 4, ink);
            WorkRoomLook.bar(graphics, x + TEXT_X, y + height - 5, width - TEXT_X - 5, Math.min(1, heads / (double) Math.max(1, pen.capacity())), heads >= pen.capacity() ? StorageUi.GOLD : StorageUi.ACCENT);
            hit(x, y, width, height, null, wordsOf(kind, line, herd), targetsOf(kind.type()));
            y += height + 3;
        }
        Map<String, Integer> strangers = strangers();
        if (!strangers.isEmpty()) {
            List<String> parts = new ArrayList<>();
            strangers.forEach((name, many) -> parts.add(Tr.s("screen.dynamicvillages.ranch.other_count", "%s (%s)", name, many)));
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.ranch.others", "Also here: %s", String.join(", ", parts)), x + 2, y + 1, width - 4, StorageUi.MUTED);
        }
        if (!seen()) {
            y = drawNote(graphics, real() ? Tr.s("screen.dynamicvillages.ranch.note.plain_far", "Too far to see the blocks: drawn plain.")
                    : Tr.s("screen.dynamicvillages.ranch.note.plain_big", "Big pen: drawn plain to keep the game smooth."), x + 2, y + 2, width - 4, StorageUi.MUTED);
        }
        return y;
    }

    /** A grown one of the kind if there is one, for its picture. */
    private int bestOf(Kind kind) {
        String id = EntityType.getKey(kind.type()).toString();
        int baby = -1;
        for (Beast beast : pen().animals()) {
            if (!beast.type().equals(id)) continue;
            if (!beast.baby()) return beast.entityId();
            baby = beast.entityId();
        }
        return baby;
    }

    /** The animal itself in a small frame, whole; its spawn egg when it can't be drawn now. */
    private static void renderBeast(GuiGraphics graphics, int entityId, Item egg, int x, int y, int mouseX, int mouseY) {
        WorkRoomLook.face(graphics, x, y, HEAD + 2, HEAD);
        ClientLevel world = Minecraft.getInstance().level;
        if (world != null && entityId >= 0 && world.getEntity(entityId) instanceof LivingEntity animal) {
            float size = Math.max(animal.getBbHeight(), animal.getBbWidth() * 1.45F);
            InventoryScreen.renderEntityInInventoryFollowsMouse(graphics, x + 1, y + 1, x + HEAD + 1, y + HEAD - 1, (int) (19 / size), 0.05F, mouseX, mouseY, animal);
            return;
        }
        graphics.renderFakeItem(new ItemStack(egg), x + 5, y + 4);
    }

    @Nullable private RanchStatus.KindLine lineFor(EntityType<?> kind) {
        for (RanchStatus.KindLine line : pen().status().kinds()) if (line.kind() == kind) return line;
        return null;
    }

    /** A kind in full: its reason, its room, its food in storage and in the Rancher's pack. */
    private static List<Component> wordsOf(Kind kind, @Nullable RanchStatus.KindLine line, int[] herd) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(kindName(kind.type())));
        lines.add(Component.literal(herdText(herd[0], herd[1])).withColor(StorageUi.MUTED));
        if (line == null) return lines;
        List<String> stocked = new ArrayList<>();
        for (RanchStatus.Stock stock : line.stock()) {
            if (stock.stored() > 0) stocked.add(Tr.s("screen.dynamicvillages.ranch.other_count", "%s (%s)", stock.item().getDescription().getString(), stock.stored()));
        }
        lines.add((stocked.isEmpty() ? Tr.c("screen.dynamicvillages.ranch.tip.kind.stored_none", "None of its food in storage")
                : Tr.c("screen.dynamicvillages.ranch.tip.kind.stored", "In storage: %s", String.join(", ", stocked))).withColor(StorageUi.MUTED));
        if (line.perPair() > 0) {
            lines.add(Tr.c("screen.dynamicvillages.ranch.tip.kind.pack", "The Rancher carries %s, a pair eats %s", line.carried(), line.perPair()).withColor(StorageUi.MUTED));
        }
        if (kind.type() == EntityType.PIG) {
            lines.add(Tr.c("screen.dynamicvillages.ranch.tip.kind.kept", "The Rancher keeps up to 8 of each for the pigs, not for its lunch").withColor(StorageUi.MUTED));
        }
        return lines;
    }

    // ------------------------------------------------------------- the Ranchers

    /** A card for each Rancher near a player, then what happened at this pen lately. */
    private int renderRanchers(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        List<RanchKeepers.Keeper> keepers = pen().keepers();
        for (RanchKeepers.Keeper keeper : keepers) {
            y = personRow(graphics, keeper.entityId(), jobToken(), keeper.name(), RanchKeepers.text(keeper).getString(),
                    RanchKeepers.working(keeper.doing()) ? StorageUi.ACCENT : StorageUi.MUTED, wordsOf(keeper),
                    isHere(keeper) ? List.of(targetOf(keeper.entityId())) : List.of(), x, y, width, mouseX, mouseY) + 1;
            y = drawChips(graphics, switches(keeper), x + 1, y, width - 2, mouseX, hoverY) + 3;
            y = drawChips(graphics, kindChips(keeper), x + 1, y, width - 2, mouseX, hoverY) + 3;
            renderPack(graphics, keeper, x + 2, y);
            y += 24;
        }
        if (keepers.isEmpty()) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.ranch.keeper.none", "No Rancher works here yet. Give a Rancher Token to a villager without a job."), x + 1, y, width - 2, StorageUi.GOLD);
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.ranch.keeper.far", "A Rancher far from every player is not listed."), x + 1, y + 3, width - 2, StorageUi.MUTED) + 6;
        }
        y = renderLately(graphics, x, y, width);
        return keepers.isEmpty() ? y : drawNote(graphics, Tr.s("screen.dynamicvillages.ranch.keeper.note", "Every Rancher looks after every pen of the village. Hover a chip to see what it does."), x + 2, y + 2, width - 4, StorageUi.MUTED);
    }

    /** The pen's last few happenings, newest first; gold for a walk given up. */
    private int renderLately(GuiGraphics graphics, int x, int y, int width) {
        List<RanchHappenings.Happening> recent = pen().recent();
        if (recent.isEmpty()) return y;
        y = heading(graphics, Tr.s("screen.dynamicvillages.ranch.happen.header", "Lately at this pen"), x, y);
        long now = gameTime();
        for (RanchHappenings.Happening line : recent) {
            boolean trouble = RanchHappenings.isTrouble(line);
            graphics.fill(x + 3, y + 2, x + 7, y + 6, trouble ? StorageUi.GOLD : StorageUi.MUTED);
            y = drawNote(graphics, RanchHappenings.text(line).getString(), x + 12, y, width - 14, trouble ? StorageUi.GOLD : StorageUi.TEXT);
            y = drawNote(graphics, RanchHappenings.ago(now - line.at()).getString(), x + 12, y, width - 14, StorageUi.MUTED) + 3;
        }
        return y;
    }

    private static List<Chip> switches(RanchKeepers.Keeper keeper) {
        String change = Tr.s("screen.dynamicvillages.ranch.keeper.change", "Change it in the Rancher's Settings.");
        return List.of(
                chip(Tr.s("screen.dynamicvillages.ranch.chip.work", "Working"), keeper.work(), keeper.work()
                        ? Tr.s("screen.dynamicvillages.ranch.chip.work.on", "Working is on: it looks after the ranch animals.")
                        : Tr.s("screen.dynamicvillages.ranch.chip.work.off", "Working is off: it does no ranch work at all."), change),
                chip(Tr.s("screen.dynamicvillages.ranch.chip.collect", "Collecting"), keeper.collecting(), keeper.collecting()
                        ? Tr.s("screen.dynamicvillages.ranch.chip.collect.on", "Collecting Goods is on: it shears sheep, gathers eggs, combs leather off cows and milks them.")
                        : Tr.s("screen.dynamicvillages.ranch.chip.collect.off", "Collecting Goods is off: no wool, eggs, leather or milk."), change),
                chip(Tr.s("screen.dynamicvillages.ranch.chip.breed", "Breeding"), keeper.breeding(), keeper.breeding()
                        ? Tr.s("screen.dynamicvillages.ranch.chip.breed.on", "Breeding is on: it feeds pairs so they have babies.")
                        : Tr.s("screen.dynamicvillages.ranch.chip.breed.off", "Breeding is off: the herd stops growing."), change),
                chip(Tr.s("screen.dynamicvillages.ranch.chip.round_up", "Round up %s", keeper.range()), keeper.roundUp(), keeper.roundUp()
                        ? Tr.s("screen.dynamicvillages.ranch.chip.round_up.on", "Rounding Up is on: it leads loose animals within %s blocks of the gate into the pen while there is room.", keeper.range())
                        : Tr.s("screen.dynamicvillages.ranch.chip.round_up.off", "Rounding Up is off: it only brings back animals that got out of a pen."), change));
    }

    private static List<Chip> kindChips(RanchKeepers.Keeper keeper) {
        String change = Tr.s("screen.dynamicvillages.ranch.keeper.change", "Change it in the Rancher's Settings.");
        List<Chip> chips = new ArrayList<>();
        for (int i = 0; i < RanchStatus.KINDS.size(); i++) {
            String name = kindName(RanchStatus.KINDS.get(i));
            boolean on = keeper.manages(i);
            chips.add(chip(name, on, on
                    ? Tr.s("screen.dynamicvillages.ranch.chip.kind.on", "Ticked in Managed animals: it breeds them, collects from them and brings them back.")
                    : Tr.s("screen.dynamicvillages.ranch.chip.kind.off", "Unticked in Managed animals: it leaves them alone."), change));
        }
        return chips;
    }

    private static Chip chip(String label, boolean on, String what, String change) {
        return new Chip(label, on, List.of(Component.literal(label), Component.literal(what).withColor(StorageUi.MUTED), Component.literal(change).withColor(StorageUi.MUTED)));
    }

    /** Left to right, a new row when the next one does not fit; returns where they end. */
    private int drawChips(GuiGraphics graphics, List<Chip> chips, int x, int y, int width, int mouseX, int mouseY) {
        int at = x;
        for (Chip chip : chips) {
            int wide = font.width(chip.label()) + 8;
            if (at > x && at + wide > x + width) {
                at = x;
                y += CHIP_H + 2;
            }
            StorageUi.toggle(graphics, font, at, y, wide, CHIP_H, chip.label(), chip.on(), StorageUi.inside(mouseX, mouseY, at, y, wide, CHIP_H));
            hit(at, y, wide, CHIP_H, null, chip.tip(), List.of());
            at += wide + 3;
        }
        return y + CHIP_H;
    }

    private void renderPack(GuiGraphics graphics, RanchKeepers.Keeper keeper, int x, int y) {
        x = packItem(graphics, x, y, Items.SHEARS,
                keeper.shears() ? Tr.s("screen.dynamicvillages.ranch.pack.yes", "Yes") : Tr.s("screen.dynamicvillages.ranch.pack.none", "None"),
                keeper.shears() ? StorageUi.ACCENT : StorageUi.DENIED, keeper.shears()
                        ? Tr.lines("screen.dynamicvillages.ranch.pack.shears", "Shears\nIt has a pair, so it shears woolly sheep.")
                        : Tr.lines("screen.dynamicvillages.ranch.pack.no_shears", "No shears\nIt cannot shear sheep.\nA Rancher gets a pair when hired; shears are not fetched from storage."));
        String leadWord = switch (keeper.lead()) {
            case CARRIED -> Tr.s("screen.dynamicvillages.ranch.pack.yes", "Yes");
            case IN_STORAGE -> Tr.s("screen.dynamicvillages.ranch.pack.storage", "Storage");
            case NONE -> Tr.s("screen.dynamicvillages.ranch.pack.none", "None");
        };
        int leadColor = switch (keeper.lead()) {
            case CARRIED -> StorageUi.ACCENT;
            case IN_STORAGE -> StorageUi.GOLD;
            case NONE -> StorageUi.DENIED;
        };
        List<Component> leadTip = switch (keeper.lead()) {
            case CARRIED -> Tr.lines("screen.dynamicvillages.ranch.pack.lead", "Lead\nIt carries one to lead animals into the pen.");
            case IN_STORAGE -> Tr.lines("screen.dynamicvillages.ranch.pack.lead_storage", "No lead carried\nStorage has one: it fetches it when an animal needs leading.");
            case NONE -> Tr.lines("screen.dynamicvillages.ranch.pack.no_lead", "No lead\nIts own is gone, so it cannot lead animals.\nPut that one back in a storage chest.\nAnother lead of yours doesn't count.");
        };
        x = packItem(graphics, x, y, Items.LEAD, leadWord, leadColor, leadTip);
        packItem(graphics, x, y, Items.BUCKET, String.valueOf(keeper.buckets()),
                keeper.buckets() > 0 ? StorageUi.TEXT : StorageUi.MUTED,
                Tr.lines("screen.dynamicvillages.ranch.pack.buckets", "Empty buckets: %s\nIt milks a cow with each one.\nIt takes buckets from storage only when the Cook wants milk for a cake.", keeper.buckets()));
    }

    /** An item with its word after it; returns where the next one starts. */
    private int packItem(GuiGraphics graphics, int x, int y, Item icon, String word, int color, List<Component> tip) {
        graphics.renderFakeItem(new ItemStack(icon), x, y);
        graphics.drawString(font, word, x + 18, y + 4, color, false);
        int width = 18 + font.width(word);
        List<Component> lines = new ArrayList<>();
        for (Component line : tip) lines.add(lines.isEmpty() ? line : line.copy().withColor(StorageUi.MUTED));
        hit(x, y, width, 16, null, lines, List.of());
        return x + width + 8;
    }

    // ------------------------------------------------------------- outside the fence

    /** A card for each animal outside, this pen's own first, with why it is or is not led in. */
    private int renderOutside(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        RanchOutside.Result outside = pen().outside();
        if (outside.listed().isEmpty()) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.ranch.outside.none", "None of this pen's animals are out, and no loose cows, sheep, pigs or chickens are within %s blocks of the gate.", RanchRoundUp.MAX_RANGE),
                    x + 1, y, width - 2, StorageUi.MUTED);
        }
        Set<Integer> drawn = new HashSet<>();
        for (RanchOutside.Outsider out : nearby()) drawn.add(out.entityId());
        for (RanchOutside.Outsider out : outside.listed()) {
            RanchRoundUp.Why why = out.why();
            String words = RanchRoundUp.text(why).getString();
            int height = Math.max(30, 15 + font.split(Component.literal(words), width - TEXT_X - 4).size() * LINE + 2);
            EntityType<?> type = EntityType.byString(out.type()).orElse(null);
            Kind kind = kindOf(type);
            WorkRoomLook.card(graphics, x, y, width, height);
            if (inSight(y, height)) renderBeast(graphics, out.entityId(), kind == null ? Items.LEAD : kind.egg(), x + 3, y + 3, mouseX, mouseY);
            String far = Tr.s("screen.dynamicvillages.ranch.outside.blocks", "%s blocks", out.distance());
            int farX = x + width - 5 - font.width(far);
            graphics.drawString(font, far, farX, y + 4, StorageUi.MUTED, false);
            WorkRoomLook.swatch(graphics, x + TEXT_X, y + 3, out.stray() ? STRAY : LOOSE);
            graphics.drawString(font, trim(outsiderTitle(out, type), farX - x - TEXT_X - 17), x + TEXT_X + 13, y + 4, StorageUi.TEXT, false);
            drawNote(graphics, words, x + TEXT_X, y + 15, width - TEXT_X - 4, toneColor(RanchRoundUp.tone(why.reason())));
            hit(x, y, width, height, null, wordsOf(out), drawn.contains(out.entityId()) ? List.of(targetOf(out.entityId())) : List.of());
            y += height + 3;
        }
        if (outside.more() > 0) y = drawNote(graphics, Tr.s("screen.dynamicvillages.ranch.outside.more", "%s more not shown", outside.more()), x + 2, y, width - 4, StorageUi.MUTED) + 2;
        return drawNote(graphics, Tr.s("screen.dynamicvillages.ranch.outside.note", "Red: this pen's own animals that got out. Grey: loose ones of no pen, led in while the pen has room."), x + 2, y, width - 4, StorageUi.MUTED);
    }
}
