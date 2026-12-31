package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.network.DigSiteRoomPayloads;
import com.alex.test.ui.DigSiteRoomMenu;
import com.alex.test.ui.DigSiteRoomMenu.Cell;
import com.alex.test.ui.DigSiteRoomMenu.Count;
import com.alex.test.ui.DigSiteRoomMenu.Snapshot;
import com.alex.test.village.golem.AncientFinds;
import com.alex.test.village.golem.GolemKind;
import com.alex.test.village.golem.GolemPart;
import com.alex.test.village.golem.ancient.AncientDig;
import com.alex.test.village.villagers.relichunter.DigSiteBook;
import com.alex.test.village.villagers.relichunter.RelicFinds;
import com.alex.test.village.villagers.relichunter.RelicHunterBalance;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FurnaceBlock;
import net.minecraft.world.level.block.GrindstoneBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A Dig Site (12-19; since 12-29 as {@link WorkRoomScreen} shows a place): the pit with its rim, fence, ladder, workshop and
 * the villagers at work. Its tabs: how deep to dig (the one setting), the workshop and who is here; what would help; the finds
 * of today, yesterday and the rare ones; and the village's collection with the missing pieces greyed.
 *
 * <p>The site is drawn as a block of earth cut out of the world, as deep as its deepest hole: the real blocks of the ground
 * under the fence make its sides. What is inside the earth is never drawn ({@link RoomSchematicView#addBuried}).
 */
public final class DigSiteRoomScreen extends WorkRoomScreen<DigSiteRoomMenu> {
    private static final int TAB_SITE = 0, TAB_TIPS = 1, TAB_FINDS = 2;
    private static final int CARD_H = 28;
    private static final int DELVER = 0xFFC98A4B, DRUID = 0xFF5DAE8B, WATER = 0xFF3F76E4, ENTRANCE = StorageUi.ACCENT;

    public DigSiteRoomScreen(DigSiteRoomMenu menu, Inventory inventory, Component title) { super(menu, inventory, title); }

    private Snapshot site() { return menu.snapshot(); }

    // =========================================================================
    // The pit
    // =========================================================================

    @Override Item token() { return ModItems.DIG_SITE.get(); }
    @Override Item jobToken() { return ModItems.RELIC_HUNTER_TOKEN.get(); }

    @Override void drawWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        RoomWalls.earth(graphics, x, y, width, height, headH);
    }

    @Override String placeName() { return ""; }

    @Override List<Key> keys() {
        List<Key> keys = new ArrayList<>(List.of(new Key(ENTRANCE, Tr.s("screen.dynamicvillages.dig_site.map.gate", "Entrance")),
                new Key(DELVER, Tr.s("screen.dynamicvillages.dig_site.map.hunter", "Delver"))));
        if (site().workers().stream().anyMatch(DigSiteRoomMenu.Worker::druid)) keys.add(new Key(DRUID, Tr.s("screen.dynamicvillages.dig_site.map.druid", "Druid")));
        return keys;
    }

    @Override Model model() { return new Model(List.of(), List.of(), Set.of()); }
    @Override Set<BlockPos> used() { return Set.of(); }
    @Override List<Worker> workers() { return List.of(); }
    @Override void describe(@Nullable ClientLevel world) {}
    @Override boolean drawsItself() { return true; }
    /** Steeper than the rooms: this one looks down into a hole. */
    @Override double startPitch() { return Math.toRadians(55); }

    @Override String unseenWords() {
        // Opened from the Mayor the server may have the site loaded and this game not.
        return hasSite(Minecraft.getInstance().level) ? Tr.s("screen.dynamicvillages.dig_site.no_pit", "No pit to show.")
                : Tr.s("screen.dynamicvillages.dig_site.not_loaded", "Too far away to see the pit.");
    }

    /** The server sent the pit and this game has all of it loaded too. */
    private boolean hasSite(@Nullable ClientLevel world) {
        Snapshot site = site();
        if (!site.loaded() || world == null || !world.isLoaded(menu.doorPos())) return false;
        for (Cell cell : site.pit()) {
            if (!world.isLoaded(new BlockPos(cell.x(), site.rimY(), cell.z()))) return false;
        }
        return true;
    }

    /**
     * The site's real blocks: the rim's ground, the fence or walls round it with what stands there, the entrance, of every hole
     * its floor, what hangs in it and the blocks its sides show, and the ground under the fence down to the deepest floor.
     */
    @Override @Nullable Own own(@Nullable ClientLevel world) {
        Snapshot site = site();
        if (site.pit().isEmpty() || !hasSite(world)) return null;
        BlockPos gate = menu.doorPos();
        int ground = site.rimY() - 1;
        Set<BlockPos> rimFeet = new LinkedHashSet<>();
        for (Cell cell : site.rim()) rimFeet.add(new BlockPos(cell.x(), site.rimY(), cell.z()));
        Set<BlockPos> inside = new LinkedHashSet<>(rimFeet);
        List<Cell> holes = new ArrayList<>(site.pit());
        holes.addAll(site.otherHoles());
        int deepest = ground;
        for (Cell cell : holes) {
            inside.add(new BlockPos(cell.x(), site.rimY(), cell.z()));
            deepest = Math.min(deepest, ground - cell.depth());
        }
        int lowest = deepest;
        List<BlockPos> doors = RoomSchematicView.doorCells(world, gate);
        Set<BlockPos> doorway = new HashSet<>();
        for (BlockPos door : doors) {
            doorway.add(door);
            doorway.add(door.above());
        }
        // Tables and chests on the rim stand between it and the fence: they count as inside, and the fence
        // is looked for again behind them.
        List<BlockPos> edge = RanchRoomScreen.fenceCells(world, inside, doorway, menu.framePos());
        Set<BlockPos> furniture = new LinkedHashSet<>();
        for (int row = 0; row < 3; row++) {
            boolean more = false;
            for (BlockPos post : edge) {
                if (post.getY() == site.rimY() && isFurniture(world.getBlockState(post))) more |= furniture.add(post);
            }
            if (!more) break;
            inside.addAll(furniture);
            edge = RanchRoomScreen.fenceCells(world, inside, doorway, menu.framePos());
        }

        // Each block to draw, with what it belongs to when hovered (null: nothing).
        Map<BlockPos, BlockPos> blocks = new LinkedHashMap<>();
        for (BlockPos feet : rimFeet) put(world, blocks, feet.below(), null);
        for (BlockPos door : doors) {
            put(world, blocks, door.below(), null);
            put(world, blocks, door, gate);
            if (world.getBlockState(door.above()).getBlock() instanceof DoorBlock) put(world, blocks, door.above(), gate);
        }
        tip(gate, Tr.lines("screen.dynamicvillages.dig_site.map.gate", "Entrance"));
        for (BlockPos piece : furniture) {
            boolean station = isStation(world.getBlockState(piece));
            put(world, blocks, piece, station ? piece : null);
            put(world, blocks, piece.below(), null);
            if (station) tip(piece, stationTip(world.getBlockState(piece)));
        }
        for (BlockPos post : edge) {
            put(world, blocks, post, null);
            put(world, blocks, post.below(), null);
        }
        for (BlockPos soft : RanchRoomScreen.coverings(world, rimFeet)) put(world, blocks, soft, null);
        int pitSize = site.pit().size();
        for (int i = 0; i < holes.size(); i++) {
            Cell cell = holes.get(i);
            BlockPos floor = new BlockPos(cell.x(), ground - cell.depth(), cell.z());
            for (int y = ground; y >= floor.getY(); y--) put(world, blocks, floor.atY(y), floor);
            tip(floor, columnTip(site, cell, i < pitSize));
        }
        // The sides, after every floor: a step's side is the next column's own floor block.
        for (Cell cell : holes) {
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                for (int y = ground; y > ground - cell.depth(); y--) {
                    put(world, blocks, new BlockPos(cell.x() + dir.getStepX(), y, cell.z() + dir.getStepZ()), null);
                }
            }
        }

        // The outside of the block of earth.
        Set<BlockPos> border = new LinkedHashSet<>();
        for (BlockPos post : edge) border.add(post.atY(ground));
        for (BlockPos door : doors) border.add(door.atY(ground));
        for (BlockPos top : border) {
            for (int y = ground; y >= lowest; y--) put(world, blocks, top.atY(y), null);
        }

        List<Object> key = new ArrayList<>(blocks.keySet());
        for (Map.Entry<BlockPos, BlockPos> entry : blocks.entrySet()) {
            key.add(entry.getValue());
            key.add(world.getBlockState(entry.getKey()));
        }
        tip(menu.framePos(), List.of(Tr.c("screen.dynamicvillages.dig_site.tip.token", "Dig Site token"),
                Tr.c("screen.dynamicvillages.ranch.tip.token.desc", "Right click it to open this window").withColor(StorageUi.MUTED)));
        List<BlockPos> fence = edge;
        stationsSeen = furniture.stream().filter(piece -> isStation(world.getBlockState(piece))).toList();
        return new Own(key, view -> {
            Set<BlockPos> outline = new HashSet<>(inside);
            outline.addAll(fence);
            outline.add(gate);
            view.centerOn(outline);
            for (Map.Entry<BlockPos, BlockPos> entry : blocks.entrySet()) {
                BlockPos pos = entry.getKey();
                view.addDraw(world, pos, 0, entry.getValue());
                if (pos.getY() > ground) continue;
                for (Direction dir : Direction.values()) {
                    BlockPos next = pos.relative(dir);
                    boolean within = inside.contains(next.atY(site.rimY())) || border.contains(next.atY(ground));
                    if (dir != Direction.UP && within && !blocks.containsKey(next)) view.addBuried(next);
                }
            }

            // What the mouse meets. The earth has no text, but lies in front of what is behind it.
            Set<BlockPos> earth = new LinkedHashSet<>(border);
            for (BlockPos feet : rimFeet) earth.add(feet.below());
            for (BlockPos piece : furniture) earth.add(piece.below());
            for (BlockPos top : earth) view.addBox(top.getX(), lowest, top.getZ(), top.getX() + 1, ground + 1, top.getZ() + 1, 0, top, null, 0, false);
            for (BlockPos post : fence) view.addBlockBox(post, 0, 1, null, null);
            for (BlockPos piece : furniture) view.addBlockBox(piece, 0, 1, blocks.get(piece), null);
            for (BlockPos door : doors) {
                view.addBlockBox(door, 0, blocks.containsKey(door.above()) ? 2 : 1, gate, null);
                view.addBox(door.getX() + 0.14, door.getY() + 0.01, door.getZ() + 0.14, door.getX() + 0.86, door.getY() + 0.05, door.getZ() + 0.86,
                        ENTRANCE, gate, null, 0, true);
            }
            for (Cell cell : holes) addHole(view, world, new BlockPos(cell.x(), ground - cell.depth(), cell.z()), lowest, ground);
            addToken(view, world, menu.framePos(), menu.framePos());
            for (DigSiteRoomMenu.Worker worker : site.workers()) addWorker(view, world, worker);
        });
    }

    /** One hole's floor for the mouse, the water on it and the rungs above it. */
    private static void addHole(RoomSchematicView view, ClientLevel world, BlockPos floor, int lowest, int ground) {
        view.addBox(floor.getX(), lowest, floor.getZ(), floor.getX() + 1, floor.getY() + 1, floor.getZ() + 1, 0, floor, null, 0, false);
        if (!world.getFluidState(floor).isEmpty()) {
            view.addBox(floor.getX(), floor.getY(), floor.getZ(), floor.getX() + 1, floor.getY() + 0.88, floor.getZ() + 1, WATER, floor, null, 0, true);
        }
        for (int y = ground; y > floor.getY(); y--) {
            BlockPos rung = floor.atY(y);
            BlockState state = world.getBlockState(rung);
            if (!(state.getBlock() instanceof LadderBlock)) continue;
            VoxelShape shape = state.getShape(world, rung);
            if (shape.isEmpty()) continue;
            AABB box = shape.bounds();
            view.addBox(rung.getX() + box.minX, y, rung.getZ() + box.minZ, rung.getX() + box.maxX, y + 1, rung.getZ() + box.maxZ, 0, floor, null, 0, false);
        }
    }

    /** Remembers a block unless it is air or already there (a floor keeps its own hover). */
    private static void put(ClientLevel world, Map<BlockPos, BlockPos> blocks, BlockPos pos, @Nullable BlockPos target) {
        if (!blocks.containsKey(pos) && !world.getBlockState(pos).isAir()) blocks.put(pos, target);
    }

    /** The villager itself, live, with its colour under it; a plain figure when it is not loaded here. */
    private void addWorker(RoomSchematicView view, ClientLevel world, DigSiteRoomMenu.Worker worker) {
        BlockPos target = targetOf(worker.entityId());
        int color = worker.druid() ? DRUID : DELVER;
        tip(target, wordsOf(worker));
        Entity entity = world.getEntity(worker.entityId());
        if (entity instanceof NpcEntity && view.addEntity(worker.entityId(), entity.getType(), target, color)) return;
        double x = worker.x() + 0.5, y = worker.y(), z = worker.z() + 0.5;
        view.addBox(x - 0.25, y, z - 0.25, x + 0.25, y + 1.3, z + 0.25, color, target, null, 0, true);
        view.addBox(x - 0.22, y + 1.3, z - 0.22, x + 0.22, y + 1.8, z + 0.22, 0xFFBD8B72, target, null, 0, true);
        view.addShadowFootprint(x - 0.25, y, z - 0.25, x + 0.25, z + 0.25);
    }

    private static boolean isFurniture(BlockState state) {
        return isStation(state) || state.hasBlockEntity();
    }

    private static boolean isStation(BlockState state) {
        return state.getBlock() instanceof CraftingTableBlock || state.getBlock() instanceof FurnaceBlock
                || state.getBlock() instanceof GrindstoneBlock;
    }

    /** The crafting table and the furnace, or the grindstones, to light up. */
    private List<BlockPos> stations(boolean grindstone) {
        return stationsSeen.stream().filter(pos -> {
            ClientLevel world = Minecraft.getInstance().level;
            return world != null && world.getBlockState(pos).getBlock() instanceof GrindstoneBlock == grindstone;
        }).toList();
    }

    /** Tables, furnaces and grindstones the last look at the rim found. */
    private List<BlockPos> stationsSeen = List.of();

    // =========================================================================
    // Wording
    // =========================================================================

    private static String blocks(int n) {
        return n == 1 ? Tr.s("screen.dynamicvillages.dig_site.one_block", "1 block") : Tr.s("screen.dynamicvillages.dig_site.blocks", "%s blocks", n);
    }

    private static String roleName(DigSiteRoomMenu.Worker worker) {
        return worker.druid() ? Tr.s("screen.dynamicvillages.dig_site.map.druid", "Druid") : Tr.s("screen.dynamicvillages.dig_site.map.hunter", "Delver");
    }

    /** Where in the site somebody is. */
    private String placeOf(DigSiteRoomMenu.Worker worker) {
        int deep = site().rimY() - worker.y();
        return deep <= 0 ? Tr.s("screen.dynamicvillages.dig_site.here.rim", "Up on the rim") : Tr.s("screen.dynamicvillages.dig_site.here.pit", "In the pit, %s down", deep);
    }

    private List<Component> wordsOf(DigSiteRoomMenu.Worker worker) {
        return List.of(Component.literal(worker.name()), Component.literal(roleName(worker)).withColor(StorageUi.MUTED),
                Component.literal(placeOf(worker)).withColor(StorageUi.MUTED));
    }

    private static List<Component> columnTip(Snapshot site, Cell cell, boolean pit) {
        String deep = blocks(cell.depth());
        if (!pit) {
            return Tr.lines("screen.dynamicvillages.dig_site.map.other_hole",
                    "Another hole, %s deep\nNot part of the pit: nobody digs\nor fills it.", deep);
        }
        if (cell.x() == site.ladderX() && cell.z() == site.ladderZ()) {
            return Tr.lines("screen.dynamicvillages.dig_site.map.ladder",
                    "Ladder, %s deep\nThe way in and out of the pit.", deep);
        }
        if (cell.depth() >= site.depthLimit()) {
            return Tr.lines("screen.dynamicvillages.dig_site.map.at_limit",
                    "%s deep\nAs deep as the delvers may go.", deep);
        }
        return Tr.lines("screen.dynamicvillages.dig_site.map.pit", "%s deep", deep);
    }

    private static List<Component> stationTip(BlockState state) {
        return state.getBlock() instanceof GrindstoneBlock ? grindstoneTip() : workshopTip();
    }

    private static List<Component> workshopTip() {
        return Tr.lines("screen.dynamicvillages.dig_site.workshop.tip",
                "A crafting table and a furnace on the flat\nground inside the ring. The Delver\nmakes ladders, bricks and pots there.");
    }

    private static List<Component> grindstoneTip() {
        return Tr.lines("screen.dynamicvillages.dig_site.grindstone.tip",
                "A grindstone on the flat ground inside\nthe ring. The Delver crushes stone\ninto gravel, sand and flint there.\nThe Dig Site works without one.");
    }

    private static String statusLine(Snapshot site) {
        if (!site.valid()) return Tr.s("screen.dynamicvillages.dig_site.status.invalid", "Not working right now");
        if (site.druidHere()) return Tr.s("screen.dynamicvillages.dig_site.status.druid", "A druid is growing the pit back");
        if (site.loaded() && site.dugOut() && site.ladderBlocked()) return Tr.s("screen.dynamicvillages.dig_site.status.ladder_blocked", "The ladder spot is blocked");
        if (site.loaded() && site.dugOut()) return Tr.s("screen.dynamicvillages.dig_site.status.dug_out", "Dug out: waiting for a druid");
        if (site.hunters() > 0) return Tr.s("screen.dynamicvillages.dig_site.status.working", "Being dug");
        return Tr.s("screen.dynamicvillages.dig_site.status.free", "No Delver here now");
    }

    private static int statusColor(Snapshot site) {
        return !site.valid() ? StorageUi.DENIED : !site.druidHere() && site.loaded() && site.dugOut() ? StorageUi.GOLD : StorageUi.TEXT;
    }

    private static ItemStack stack(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        Item item = key == null ? Items.AIR : BuiltInRegistries.ITEM.get(key);
        return new ItemStack(item);
    }

    private static String shortCount(int count) {
        return count < 1000 ? Integer.toString(count) : String.format(Locale.ROOT, "%.1fk", count / 1000f);
    }

    /** Why the last change was refused, or that this player may only look. */
    private String shownMessage() {
        if (!menu.message().isEmpty() || menu.rights().mayChange()) return menu.message();
        return Tr.s("screen.dynamicvillages.dig_site.claim_look_only", "Look only: %s has not let you change this Dig Site.", menu.rights().ownerName());
    }

    /** The button that changes the depth, or null for a player who may only look. */
    @Nullable private Runnable step(int by) {
        int next = site().depthLimit() + by;
        if (!menu.rights().mayChange() || next < RelicHunterBalance.MIN_DEPTH || next > site().fullLimit()) return null;
        // Asked again when clicked: two clicks can come before the next frame.
        return () -> {
            int depth = DigSiteBook.clampDepth(site().depthLimit() + by);
            if (depth == site().depthLimit()) return;
            menu.showDepthLimit(depth);
            PacketDistributor.sendToServer(new DigSiteRoomPayloads.SetDepth(menu.frameId(), depth));
        };
    }

    // =========================================================================
    // Tips
    // =========================================================================

    @Override List<Tip> tips() {
        Snapshot site = site();
        List<Tip> tips = new ArrayList<>();
        if (!site.valid()) {
            tips.add(new Tip(true, Items.OAK_FENCE, Tr.s("screen.dynamicvillages.dig_site.status.invalid", "Not working right now"),
                    Tr.s("screen.dynamicvillages.dig_site.note.invalid", "Something about the pit or the fence round it has changed. Check that the ring is closed and nothing blocks the entrance."), List.of()));
            return tips;
        }
        if (site.hunters() == 0) {
            tips.add(new Tip(false, jobToken(), Tr.s("screen.dynamicvillages.dig_site.status.free", "No Delver here now"),
                    Tr.s("screen.dynamicvillages.dig_site.tips.free.how", "Give a Delver Token to a villager without a job. A Delver at rest or at another site is not counted here."), List.of()));
        } else if (site.hunters() < site.places()) {
            tips.add(new Tip(false, jobToken(), Tr.s("screen.dynamicvillages.dig_site.tips.room", "Room for more Delvers"),
                    Tr.s("screen.dynamicvillages.dig_site.tips.room.how", "%1$s of %2$s places are taken. More Delvers dig the pit faster.", site.hunters(), site.places()), List.of()));
        }
        if (site.loaded() && site.dugOut() && !site.druidHere() && site.ladderBlocked()) {
            tips.add(new Tip(false, Items.LADDER, Tr.s("screen.dynamicvillages.dig_site.tips.ladder_blocked", "The ladder spot is blocked"),
                    Tr.s("screen.dynamicvillages.dig_site.tips.ladder_blocked.how", "The ground right beside the top of the pit's ladder must be flat and empty. Take away the block that stands there, or fill the ground back in."), List.of()));
        } else if (site.loaded() && site.dugOut() && !site.druidHere()) {
            tips.add(new Tip(false, ModItems.DRUID_TOKEN.get(), Tr.s("screen.dynamicvillages.dig_site.tips.dug_out", "Nothing is left to dig"),
                    site.depthLimit() < site.fullLimit() ? Tr.s("screen.dynamicvillages.dig_site.tips.dug_out.how", "A druid grows the pit back up. Without one, let the Delvers dig deeper.")
                            : Tr.s("screen.dynamicvillages.dig_site.tips.dug_out.deepest", "Only a druid can grow the pit back up."), List.of()));
        }
        if (!site.workshop()) {
            tips.add(new Tip(false, Items.CRAFTING_TABLE, Tr.s("screen.dynamicvillages.dig_site.tips.workshop", "No workshop"),
                    Tr.s("screen.dynamicvillages.dig_site.tips.workshop.how", "Put a crafting table and a furnace on the flat ground inside the ring. The Delver makes ladders, bricks and pots there."), stations(false)));
        }
        if (site.depthLimit() < AncientFinds.FROM_DEPTH && AncientFinds.count(site.golemPieces()) < GolemKind.IRON.parts.size()) {
            tips.add(new Tip(false, Items.CARVED_PUMPKIN, Tr.s("screen.dynamicvillages.dig_site.tips.shallow", "Too shallow for the old golem"),
                    Tr.s("screen.dynamicvillages.dig_site.tips.shallow.how", "Its pieces lie from %s blocks below the rim. Let the Delvers dig deeper to find them.", AncientFinds.FROM_DEPTH), List.of()));
        }
        if (!site.grindstone()) {
            tips.add(new Tip(false, Items.GRINDSTONE, Tr.s("screen.dynamicvillages.dig_site.tips.grindstone", "A grindstone would help"),
                    Tr.s("screen.dynamicvillages.dig_site.tips.grindstone.how", "The Delver crushes spare stone into gravel, sand and flint at one inside the ring. It is not needed."), List.of()));
        }
        return tips;
    }

    // =========================================================================
    // The panel
    // =========================================================================

    @Override List<Tab> tabs(List<Tip> tips) {
        return List.of(new Tab(Items.IRON_SHOVEL, Tr.s("screen.dynamicvillages.dig_site.tab.site", "Site"), null),
                new Tab(Items.BELL, Tr.s("screen.dynamicvillages.tavern.tab.tips", "Tips"), tips.isEmpty() ? null : tips.size() + ""),
                new Tab(Items.BRUSH, Tr.s("screen.dynamicvillages.dig_site.tab.finds", "Finds"), null),
                new Tab(Items.ARMS_UP_POTTERY_SHERD, Tr.s("screen.dynamicvillages.dig_site.tab.collection", "Collection"), null));
    }

    @Override void renderStatus(GuiGraphics graphics, int x, int y, int width) {
        Snapshot site = site();
        tokenCard(graphics, statusLine(site), statusColor(site),
                Tr.s("screen.dynamicvillages.dig_site.places", "Delvers: %1$s of %2$s", site.hunters(), site.places()), site.hunters() > 0 ? StorageUi.ACCENT : StorageUi.MUTED,
                site.loaded() ? Tr.s("screen.dynamicvillages.dig_site.size", "%1$s tiles, %2$s deep", site.pit().size(), site.deepest()) : "",
                Tr.lines("screen.dynamicvillages.dig_site.card.tip",
                        "One Delver for every 16 tiles of pit.\nThey brush the earth and cut the stone.\nWhen nothing is left to dig, a druid\ngrows the pit back up to the dig line."), x, y, width);
    }

    @Override int footHeight(int tab) {
        return tab != TAB_SITE || shownMessage().isEmpty() ? 0 : font.split(Component.literal(shownMessage()), SIDE_W - 14).size() * LINE + 6;
    }

    @Override void renderFoot(GuiGraphics graphics, int tab, int x, int y, int width, int mouseX, int mouseY) {
        graphics.fill(x, y, x + width, y + 1, StorageUi.PANEL_BORDER);
        drawNote(graphics, shownMessage(), x + 2, y + 4, width - 4, StorageUi.DENIED);
    }

    @Override int renderPage(GuiGraphics graphics, int tab, List<Tip> tips, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        return switch (tab) {
            case TAB_SITE -> renderSite(graphics, site(), x, y, width, mouseX, mouseY, hoverY);
            case TAB_TIPS -> tips.isEmpty() ? drawNote(graphics, Tr.s("screen.dynamicvillages.dig_site.tips.none", "Nothing is missing. The Delvers have all they need."), x + 1, y, width - 2, StorageUi.MUTED)
                    : renderTips(graphics, tips, x, y, width);
            case TAB_FINDS -> renderFinds(graphics, site(), x, y, width, mouseX, hoverY);
            default -> renderCollection(graphics, site(), x, y, width, mouseX, hoverY);
        };
    }

    /** The depth to dig to, the workshop, and who is at the site. */
    private int renderSite(GuiGraphics graphics, Snapshot site, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        List<Component> words = Tr.lines("screen.dynamicvillages.dig_site.depth.tip",
                "The deepest the Delvers dig, from %1$s\nto %2$s blocks below the rim. Use it to stop\nshort of caves or stone you want to keep.\nA pit already deeper is not filled in.",
                RelicHunterBalance.MIN_DEPTH, site.fullLimit());
        y = heading(graphics, Tr.s("screen.dynamicvillages.dig_site.depth", "Dig down to"), x, y);
        y = stepRow(graphics, "", blocks(site.depthLimit()), step(-1), step(1), words, x, y, width, mouseX, hoverY);
        y = drawNote(graphics, Tr.s("screen.dynamicvillages.dig_site.grown_back", "Druids refill it to %s deep", blocks(site.digLine())), x + 2, y + 1, width - 4, StorageUi.MUTED);

        y = heading(graphics, Tr.s("screen.dynamicvillages.dig_site.workshop", "Workshop"), x, y + 5);
        y = thing(graphics, Items.CRAFTING_TABLE, Tr.s("screen.dynamicvillages.dig_site.workshop.name", "Table and furnace"),
                site.workshop() ? Tr.s("screen.dynamicvillages.dig_site.workshop.ready", "Ready") : Tr.s("screen.dynamicvillages.dig_site.workshop.missing", "Missing"),
                false, !site.workshop(), workshopTip(), stations(false), x, y, width, mouseX, hoverY);
        y = thing(graphics, Items.GRINDSTONE, Tr.s("screen.dynamicvillages.dig_site.grindstone", "Grindstone"),
                site.grindstone() ? Tr.s("screen.dynamicvillages.dig_site.workshop.ready", "Ready") : Tr.s("screen.dynamicvillages.dig_site.grindstone.unneeded", "Not needed"),
                !site.grindstone(), false, grindstoneTip(), stations(true), x, y, width, mouseX, hoverY);

        if (!site.loaded()) return y;
        y = heading(graphics, Tr.s("screen.dynamicvillages.dig_site.here", "Here now"), x, y + 5);
        if (site.workers().isEmpty()) return drawNote(graphics, Tr.s("screen.dynamicvillages.dig_site.here.none", "Nobody."), x + 2, y, width - 4, StorageUi.MUTED);
        for (DigSiteRoomMenu.Worker worker : site.workers()) {
            y = personRow(graphics, worker.entityId(), worker.druid() ? ModItems.DRUID_TOKEN.get() : jobToken(), worker.name(), placeOf(worker),
                    worker.druid() ? DRUID : StorageUi.ACCENT, wordsOf(worker), List.of(targetOf(worker.entityId())), x, y, width, mouseX, mouseY);
        }
        return y;
    }

    /** Today's and yesterday's finds as slots, then the rare ones with who found them. */
    private int renderFinds(GuiGraphics graphics, Snapshot site, int x, int y, int width, int mouseX, int mouseY) {
        y = heading(graphics, Tr.s("screen.dynamicvillages.dig_site.today", "Today"), "", Tr.lines("screen.dynamicvillages.dig_site.today.tip",
                "Everything the Delvers found here\ntoday. Finds go to the village's storage."), x, y, width);
        y = slots(graphics, site.today(), Tr.s("screen.dynamicvillages.dig_site.today.none", "Nothing yet."), x, y, width, mouseX, mouseY);
        y = heading(graphics, Tr.s("screen.dynamicvillages.dig_site.yesterday", "Yesterday"), "",
                Tr.lines("screen.dynamicvillages.dig_site.yesterday.tip", "Everything found here the day before."), x, y, width);
        y = slots(graphics, site.yesterday(), Tr.s("screen.dynamicvillages.dig_site.yesterday.none", "Nothing found."), x, y, width, mouseX, mouseY);

        y = heading(graphics, Tr.s("screen.dynamicvillages.dig_site.rare", "Rare finds"), "", Tr.lines("screen.dynamicvillages.dig_site.rare.tip",
                "The last %s rare finds at this site:\nmusic discs, emeralds and diamonds.", DigSiteBook.RARE_KEPT), x, y, width);
        if (site.rare().isEmpty()) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.dig_site.rare.none", "None yet. Keep digging!"), x + 2, y, width - 4, StorageUi.MUTED);
        }
        for (DigSiteBook.Rare rare : site.rare()) {
            ItemStack stack = stack(rare.item());
            WorkRoomLook.card(graphics, x, y, width, CARD_H);
            graphics.renderFakeItem(stack, x + 5, y + 6);
            graphics.drawString(font, trim(stack.getHoverName().getString(), width - 32), x + 27, y + 5, StorageUi.TEXT, false);
            graphics.drawString(font, trim(Tr.s("screen.dynamicvillages.dig_site.rare.by", "%1$s, %2$s", rare.who(), when(site.day() - rare.day())), width - 32),
                    x + 27, y + 16, StorageUi.MUTED, false);
            hit(x, y, width, CARD_H, null, nameLines(stack), List.of());
            y += CARD_H + 2;
        }
        return y;
    }

    /** How much of the collection the village has, then its groups. */
    private int renderCollection(GuiGraphics graphics, Snapshot site, int x, int y, int width, int mouseX, int mouseY) {
        Map<String, DigSiteBook.First> found = new HashMap<>();
        for (DigSiteBook.First first : site.collection()) found.put(first.item(), first);
        List<Item> sherds = RelicFinds.sherds(), discs = RelicFinds.discs(), treasures = RelicFinds.treasures();
        int all = sherds.size() + discs.size() + treasures.size();
        int have = Math.min(all, found.size());

        WorkRoomLook.card(graphics, x, y, width, CARD_H);
        String share = Tr.s("screen.dynamicvillages.dig_site.collection.share", "%1$s of %2$s", have, all);
        graphics.drawString(font, trim(have >= all ? Tr.s("screen.dynamicvillages.dig_site.collection.done", "Complete!")
                : Tr.s("screen.dynamicvillages.dig_site.collection.found", "Found so far"), width - 20 - font.width(share)),
                x + 6, y + 5, have >= all ? StorageUi.GOLD : StorageUi.TEXT, false);
        graphics.drawString(font, share, x + width - 6 - font.width(share), y + 5, StorageUi.MUTED, false);
        WorkRoomLook.bar(graphics, x + 6, y + 17, width - 12, have / (double) Math.max(1, all), have >= all ? StorageUi.GOLD : StorageUi.ACCENT);
        hit(x, y, width, CARD_H, null, Tr.lines("screen.dynamicvillages.dig_site.collection.tip",
                "Everything special the village's Delvers\nhave ever found, at any Dig Site. A piece\nstays here when the item is used or lost."), List.of());
        y += CARD_H + 6;

        y = collectionGroup(graphics, site, found, Tr.s("screen.dynamicvillages.dig_site.collection.sherds", "Pottery sherds"), sherds, x, y, width, mouseX, mouseY);
        y = collectionGroup(graphics, site, found, Tr.s("screen.dynamicvillages.dig_site.collection.discs", "Music discs"), discs, x, y, width, mouseX, mouseY);
        y = collectionGroup(graphics, site, found, Tr.s("screen.dynamicvillages.dig_site.collection.treasures", "Treasures"), treasures, x, y, width, mouseX, mouseY);
        return golemPieces(graphics, site.golemPieces(), x, y, width, mouseX, mouseY);
    }

    /** The old golem in the ground: five places. Its pieces are no items, so they have no part in the counts above. */
    private int golemPieces(GuiGraphics graphics, int have, int x, int y, int width, int mouseX, int mouseY) {
        List<GolemPart> parts = GolemKind.IRON.parts;
        y = heading(graphics, Tr.s("screen.dynamicvillages.dig_site.collection.golem", "Old golem"), AncientFinds.count(have) + "/" + parts.size(),
                Tr.lines("screen.dynamicvillages.dig_site.collection.golem.tip",
                        "Pieces of an old golem lie in the ground,\nfrom %s blocks below the rim. With all of them\na Golem Sculptor can put it together.", AncientFinds.FROM_DEPTH), x, y, width);
        int columns = columns(width);
        for (int i = 0; i < parts.size(); i++) {
            boolean found = (have & AncientFinds.bit(parts.get(i))) != 0;
            List<Component> words = new ArrayList<>();
            words.add(Tr.c("screen.dynamicvillages.dig_site.collection.golem.piece", "Old golem: %s", AncientDig.nameOf(parts.get(i))));
            words.add((found ? Tr.c("screen.dynamicvillages.dig_site.collection.golem.found", "Dug up. The village keeps it safe.")
                    : Tr.c("screen.dynamicvillages.dig_site.collection.missing", "Not found yet")).withColor(StorageUi.MUTED));
            slot(graphics, new ItemStack(parts.get(i).isHead() ? Items.CARVED_PUMPKIN : Items.IRON_BLOCK), null, !found, words, i, columns, x, y, mouseX, mouseY);
        }
        return y + rows(parts.size(), columns) * WorkRoomLook.SLOT_STEP;
    }

    /** One group: its name, how many of it are found, and a slot for each piece, dimmed until found. */
    private int collectionGroup(GuiGraphics graphics, Snapshot site, Map<String, DigSiteBook.First> found, String label, List<Item> items,
                                int x, int y, int width, int mouseX, int mouseY) {
        int have = 0;
        for (Item item : items) if (found.containsKey(id(item))) have++;
        y = heading(graphics, label, have + "/" + items.size(), List.of(), x, y, width);
        int columns = columns(width);
        for (int i = 0; i < items.size(); i++) {
            ItemStack stack = new ItemStack(items.get(i));
            DigSiteBook.First first = found.get(id(items.get(i)));
            List<Component> words = nameLines(stack);
            if (first == null) {
                words.add(Tr.c("screen.dynamicvillages.dig_site.collection.missing", "Not found yet").withColor(StorageUi.MUTED));
                if (items.get(i) == Items.AMETHYST_SHARD) words.add(Tr.c("screen.dynamicvillages.dig_site.collection.in_stone", "Only turns up in stone").withColor(StorageUi.MUTED));
            } else {
                String when = when(site.day() - first.day());
                words.add((first.who().isEmpty() ? Tr.c("screen.dynamicvillages.dig_site.collection.first_day", "First found: %s", when)
                        : Tr.c("screen.dynamicvillages.dig_site.collection.first", "First found: %1$s, %2$s", first.who(), when)).withColor(StorageUi.MUTED));
                words.add(Tr.c("screen.dynamicvillages.dig_site.found", "Found: %s", first.count()).withColor(StorageUi.MUTED));
            }
            slot(graphics, stack, first == null || first.count() < 2 ? null : shortCount(first.count()), first == null, words, i, columns, x, y, mouseX, mouseY);
        }
        return y + rows(items.size(), columns) * WorkRoomLook.SLOT_STEP + 5;
    }

    private static int columns(int width) { return Math.max(1, (width - 2 + WorkRoomLook.SLOT_STEP - WorkRoomLook.SLOT) / WorkRoomLook.SLOT_STEP); }
    private static int rows(int many, int columns) { return (many + columns - 1) / columns; }

    /** Slot number {@code index} of a block of slots; {@code missing}: under a veil. */
    private void slot(GuiGraphics graphics, ItemStack stack, @Nullable String count, boolean missing, List<Component> words, int index, int columns,
                      int x, int y, int mouseX, int mouseY) {
        int slotX = x + 1 + index % columns * WorkRoomLook.SLOT_STEP, slotY = y + index / columns * WorkRoomLook.SLOT_STEP;
        if (!inSight(slotY, WorkRoomLook.SLOT)) return;
        WorkRoomLook.slot(graphics, slotX, slotY, StorageUi.inside(mouseX, mouseY, slotX, slotY, WorkRoomLook.SLOT, WorkRoomLook.SLOT), 0);
        DishView.item(graphics, font, stack, count, slotX, slotY, false);
        if (missing) WorkRoomLook.veil(graphics, slotX, slotY);
        hit(slotX, slotY, WorkRoomLook.SLOT, WorkRoomLook.SLOT, null, words, List.of());
    }

    private static String id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    /** An item's name, and a disc's song under it: every disc is called "Music Disc". */
    private static List<Component> nameLines(ItemStack stack) {
        List<Component> lines = new ArrayList<>();
        lines.add(stack.getHoverName());
        ClientLevel world = Minecraft.getInstance().level;
        Component song = world == null ? null : RelicFinds.song(stack, world.registryAccess());
        if (song != null) lines.add(song.copy().withColor(StorageUi.MUTED));
        return lines;
    }

    private static String when(long ago) {
        return ago <= 0 ? Tr.s("screen.dynamicvillages.dig_site.when.today", "today")
                : ago == 1 ? Tr.s("screen.dynamicvillages.dig_site.when.yesterday", "yesterday")
                : Tr.s("screen.dynamicvillages.dig_site.when.days", "%s days ago", ago);
    }

    /** Finds as slots, most first; the name and full count on hover. */
    private int slots(GuiGraphics graphics, List<Count> counts, String none, int x, int y, int width, int mouseX, int mouseY) {
        if (counts.isEmpty()) return drawNote(graphics, none, x + 2, y, width - 4, StorageUi.MUTED) + 5;
        int columns = columns(width);
        for (int i = 0; i < counts.size(); i++) {
            Count count = counts.get(i);
            ItemStack stack = stack(count.item());
            List<Component> words = nameLines(stack);
            words.add(Tr.c("screen.dynamicvillages.dig_site.found", "Found: %s", count.count()).withColor(StorageUi.MUTED));
            slot(graphics, stack, count.count() < 2 ? null : shortCount(count.count()), false, words, i, columns, x, y, mouseX, mouseY);
        }
        return y + rows(counts.size(), columns) * WorkRoomLook.SLOT_STEP + 5;
    }
}
