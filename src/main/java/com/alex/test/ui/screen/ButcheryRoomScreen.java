package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.network.ButcheryRoomPayloads;
import com.alex.test.ui.ButcheryRoomMenu;
import com.alex.test.ui.ButcheryRoomMenu.Snapshot;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.building.ButcheryBuilding;
import com.alex.test.village.building.ButcheryTrouble;
import com.alex.test.village.villagers.butcher.ButcheryChecks;
import com.alex.test.village.villagers.butcher.behavior.ButcherActivity;
import com.alex.test.village.villagers.butcher.lead.LeadDoorways;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.rancher.RanchAnimals;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A Butchery (10-24; since 12-29 as {@link WorkRoomScreen} shows a room): coloured tiles for where the butcher stands, where the
 * led animal waits and where it comes in, and crosses where animals were given up. Its tabs: what happens here, what is worth
 * mending, and the animals of the pens that come here. A click on a pale tile picks where the butcher stands.
 */
public final class ButcheryRoomScreen extends WorkRoomScreen<ButcheryRoomMenu> {
    private static final int TAB_ROOM = 0, TAB_TIPS = 1;
    private static final int BUTCHER = 0xFF3B73D9, ANIMAL = 0xFFE889B0, WAY_IN = 0xFF6BAF72;
    /** Another tile the butcher could stand on: a click picks it. */
    private static final int CAN_STAND = 0xFFA9C4EE;
    /** Crosses of animals given up: the room can help (red), or nothing to mend there (grey). */
    private static final int TROUBLE = 0xFFE5392B, TROUBLE_OTHER = 0xFF9A9A9A;
    /** Stairs or slabs under a tile: a frame round it. */
    private static final int SNAG = 0xFFF9801D;
    private static final int HERD_H = 27;

    /** The way in, as this game shows it; UNKNOWN when it is not loaded. */
    private enum DoorKind { UNKNOWN, OPENING, SINGLE, DOUBLE, GATE }

    /** From this game's world at the last look: half steps in the room and outside the door, and the door. */
    private final Set<BlockPos> snags = new LinkedHashSet<>();
    private DoorKind doorKind = DoorKind.UNKNOWN;

    public ButcheryRoomScreen(ButcheryRoomMenu menu, Inventory inventory, Component title) { super(menu, inventory, title); }

    private Snapshot room() { return menu.snapshot(); }

    private void send(CustomPacketPayload payload) {
        PacketDistributor.sendToServer(payload);
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
    }

    // =========================================================================
    // The room
    // =========================================================================

    @Override Item token() { return ModItems.BUTCHERY.get(); }
    @Override Item jobToken() { return ModItems.BUTCHER_TOKEN.get(); }

    @Override void drawWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        RoomWalls.butchery(graphics, x, y, width, height, headH);
    }

    @Override String placeName() { return Tr.s("screen.dynamicvillages.butchery.key.butcher", "Butcher"); }

    @Override List<Key> keys() {
        List<Key> keys = new ArrayList<>();
        if (room().killSpot() != null) keys.add(new Key(BUTCHER, placeName()));
        if (room().animalSpot() != null) keys.add(new Key(ANIMAL, Tr.s("screen.dynamicvillages.butchery.key.animal", "Animal")));
        if (room().entry() != null) keys.add(new Key(WAY_IN, Tr.s("screen.dynamicvillages.butchery.key.way_in", "Way in")));
        if (crosses().containsValue(true)) keys.add(new Key(TROUBLE, Tr.s("screen.dynamicvillages.butchery.key.trouble", "Given up")));
        if (room().standSpots().size() > 1) keys.add(new Key(CAN_STAND, Tr.s("screen.dynamicvillages.butchery.key.can_stand", "Could stand")));
        return keys;
    }

    /** Chopping blocks with no free floor beside them are red: nobody can work there. */
    @Override Model model() {
        Snapshot room = room();
        List<Place> places = new ArrayList<>();
        for (BlockPos block : room.choppingBlocks()) places.add(new Place(block, null));
        if (room.grindstone() != null) places.add(new Place(room.grindstone(), null));
        Set<BlockPos> useless = new HashSet<>(room.choppingBlocks());
        room.checks().usableBlocks().forEach(useless::remove);
        return new Model(room.floor(), places, useless);
    }

    @Override Set<BlockPos> used() { return Set.of(); }
    @Override List<Worker> workers() { return List.of(); }

    /** One colour a tile: the butcher's spot first, then the animal's, then the way in. */
    @Override Map<BlockPos, Integer> morePads() {
        Map<BlockPos, Integer> pads = new LinkedHashMap<>();
        if (room().killSpot() != null) pads.put(room().killSpot(), BUTCHER);
        if (room().animalSpot() != null) pads.putIfAbsent(room().animalSpot(), ANIMAL);
        if (room().entry() != null) pads.putIfAbsent(room().entry(), WAY_IN);
        for (BlockPos tile : room().standSpots()) pads.putIfAbsent(tile, CAN_STAND);
        return pads;
    }

    /** The butchers and animals that are in the room now, as this game shows them. */
    @Override Map<Integer, List<Component>> others() {
        Map<Integer, List<Component>> here = new LinkedHashMap<>();
        for (ButcheryChecks.Butcher butcher : room().checks().butchers()) {
            if (isHere(butcher)) here.put(butcher.entityId(), wordsOf(butcher));
        }
        for (Animal animal : animalsHere()) here.put(animal.getId(), List.of(animal.getDisplayName()));
        return here;
    }

    private boolean isHere(ButcheryChecks.Butcher butcher) {
        ClientLevel world = Minecraft.getInstance().level;
        return world != null && world.getEntity(butcher.entityId()) != null && inRoom(world.getEntity(butcher.entityId()).blockPosition());
    }

    private boolean inRoom(BlockPos at) {
        return room().floor().contains(at) || room().floor().contains(at.above());
    }

    private List<Animal> animalsHere() {
        ClientLevel world = Minecraft.getInstance().level;
        if (world == null || room().floor().isEmpty()) return List.of();
        AABB all = null;
        for (BlockPos tile : room().floor()) all = all == null ? new AABB(tile) : all.minmax(new AABB(tile));
        return world.getEntitiesOfClass(Animal.class, all.inflate(0.5), animal -> animal.isAlive() && inRoom(animal.blockPosition()));
    }

    /** Where an animal was given up, in the room or by the door, and whether the room or the way in can help. */
    private Map<BlockPos, Boolean> crosses() {
        Map<BlockPos, Boolean> crosses = new LinkedHashMap<>();
        for (ButcheryTrouble trouble : room().troubles()) {
            if (trouble.place() != ButcheryTrouble.Place.WAY) crosses.merge(trouble.where(), trouble.kind().roomTrouble(), Boolean::logicalOr);
        }
        return crosses;
    }

    @Override void addMarks(RoomSchematicView view, @Nullable ClientLevel world) {
        snags.clear();
        doorKind = DoorKind.UNKNOWN;
        if (world != null) {
            for (BlockPos tile : room().floor()) if (isSnag(world, tile)) snags.add(tile);
            for (BlockPos tile : room().checks().outside()) if (world.isLoaded(tile) && isSnag(world, tile)) snags.add(tile);
            BlockState door = world.getBlockState(menu.doorPos());
            doorKind = door.getBlock() instanceof FenceGateBlock ? DoorKind.GATE
                    : RoomSchematicView.doorCells(world, menu.doorPos()).size() > 1 ? DoorKind.DOUBLE
                    : door.getBlock() instanceof DoorBlock ? DoorKind.SINGLE : DoorKind.OPENING;
        }
        crosses().forEach((tile, red) -> {
            if (shown(tile)) addCross(view, world, tile, red ? TROUBLE : TROUBLE_OTHER);
        });
        for (BlockPos tile : snags) if (shown(tile)) addFrame(view, world, tile);
    }

    /** A stair or a bottom slab in the tile or under it: led animals snag on half steps. */
    private static boolean isSnag(ClientLevel world, BlockPos tile) {
        return halfStep(world.getBlockState(tile)) || halfStep(world.getBlockState(tile.below()));
    }

    private static boolean halfStep(BlockState state) {
        return state.getBlock() instanceof StairBlock
                || state.getBlock() instanceof SlabBlock && state.getValue(SlabBlock.TYPE) == SlabType.BOTTOM;
    }

    /** A thin frame round the edge of a tile, outside any pad on it. */
    private static void addFrame(RoomSchematicView view, @Nullable ClientLevel world, BlockPos tile) {
        double top = standTop(world, tile) + 0.01, y1 = top + 0.05;
        double x = tile.getX(), z = tile.getZ(), w = 0.07;
        view.addBox(x, top, z, x + 1, y1, z + w, SNAG, tile, null, 0, true);
        view.addBox(x, top, z + 1 - w, x + 1, y1, z + 1, SNAG, tile, null, 0, true);
        view.addBox(x, top, z + w, x + w, y1, z + 1 - w, SNAG, tile, null, 0, true);
        view.addBox(x + 1 - w, top, z + w, x + 1, y1, z + 1 - w, SNAG, tile, null, 0, true);
    }

    /** A pixel cross just above any pad: five squares down each diagonal, the middle one shared. */
    private static void addCross(RoomSchematicView view, @Nullable ClientLevel world, BlockPos tile, int color) {
        double top = standTop(world, tile) + 0.08;
        for (int i = 0; i < 5; i++) {
            double a = 0.1 + i * 0.16, b = 0.1 + (4 - i) * 0.16;
            view.addBox(tile.getX() + a, top, tile.getZ() + a, tile.getX() + a + 0.16, top + 0.05, tile.getZ() + a + 0.16, color, tile, null, 0, true);
            if (i == 2) continue;
            view.addBox(tile.getX() + a, top, tile.getZ() + b, tile.getX() + a + 0.16, top + 0.05, tile.getZ() + b + 0.16, color, tile, null, 0, true);
        }
    }

    /** A tile the butcher can stand on becomes its spot. */
    @Override void clicked(@Nullable BlockPos at, boolean shift) {
        // Somebody in the way: the tile under their feet is meant.
        BlockPos target = at == null ? null : tileUnder(at);
        if (target != null && room().valid() && room().standSpots().contains(target) && !target.equals(room().chosen()) && menu.rights().mayChange()) {
            send(new ButcheryRoomPayloads.ChooseSpot(menu.frameId(), target));
        }
    }

    // =========================================================================
    // Hover texts of the room
    // =========================================================================

    @Override List<Component> doorWords() {
        return List.of(Tr.c("screen.dynamicvillages.room.door", "Door"),
                Tr.c("screen.dynamicvillages.butchery.tip.door", "Animals are led in through here").withColor(StorageUi.MUTED));
    }

    @Override void describe(@Nullable ClientLevel world) {
        Snapshot room = room();
        Set<BlockPos> tiles = new LinkedHashSet<>(morePads().keySet());
        tiles.addAll(room.choppingBlocks());
        if (room.grindstone() != null) tiles.add(room.grindstone());
        tiles.addAll(snags);
        tiles.addAll(crosses().keySet());
        // The door's own words come with describeShared.
        for (BlockPos tile : tiles) if (!tile.equals(menu.doorPos())) tip(tile, usesOf(world, tile));
        describeShared(Map.of(), List.of());
        for (BlockPos tile : tiles) tip(tile, marksOf(tile));
    }

    /** What the tile or block is for. */
    private List<Component> usesOf(@Nullable ClientLevel world, BlockPos at) {
        Snapshot room = room();
        List<Component> lines = new ArrayList<>();
        if (at.equals(room.killSpot())) {
            lines.add(Tr.c("screen.dynamicvillages.butchery.tip.butcher", "Butcher's spot"));
            lines.add(Tr.c("screen.dynamicvillages.butchery.tip.butcher.desc", "The butcher stands here to strike").withColor(StorageUi.MUTED));
        } else if (at.equals(room.animalSpot())) {
            lines.add(Tr.c("screen.dynamicvillages.butchery.tip.animal", "Animal's spot"));
            lines.add(Tr.c("screen.dynamicvillages.butchery.tip.animal.desc", "The led animal waits here, beside the butcher").withColor(StorageUi.MUTED));
            if (at.equals(room.entry())) lines.add(Tr.c("screen.dynamicvillages.butchery.tip.animal.doorway", "It is the first tile inside the door").withColor(StorageUi.GOLD));
        } else if (at.equals(room.entry())) {
            lines.add(Tr.c("screen.dynamicvillages.butchery.tip.way_in", "Way in"));
            lines.add(Tr.c("screen.dynamicvillages.butchery.tip.way_in.desc", "The first tile inside the door").withColor(StorageUi.MUTED));
        } else if (room.choppingBlocks().contains(at)) {
            lines.add(Tr.c("screen.dynamicvillages.butchery.tip.chopping", "Chopping block"));
            for (Component name : named(world, at, null)) lines.add(name.copy().withColor(StorageUi.MUTED));
            lines.add(room.checks().usableBlocks().contains(at)
                    ? Tr.c("screen.dynamicvillages.butchery.tip.chopping.desc", "The butcher strikes on it").withColor(StorageUi.MUTED)
                    : Tr.c("screen.dynamicvillages.butchery.tip.chopping.unused", "No free floor beside it, so it is not used").withColor(StorageUi.DENIED));
        } else if (at.equals(room.grindstone())) {
            lines.add(Tr.c("screen.dynamicvillages.butchery.tip.grindstone", "Grindstone"));
            lines.add(Tr.c("screen.dynamicvillages.butchery.tip.grindstone.desc", "The butcher sharpens its sword here").withColor(StorageUi.MUTED));
        } else if (room.standSpots().contains(at)) {
            lines.add(Tr.c("screen.dynamicvillages.butchery.tip.can_stand", "Another place to stand"));
            lines.add(Tr.c("screen.dynamicvillages.butchery.tip.can_stand.desc", "Beside a chopping block, with room for the animal").withColor(StorageUi.MUTED));
        } else if (!room.floor().contains(at)) {
            // A mark outside the room: the lines below say what it is.
            lines.add(Tr.c("screen.dynamicvillages.butchery.tip.outside", "Just outside the room"));
        }
        return lines;
    }

    /** What is the matter there, and what a click does. */
    private List<Component> marksOf(BlockPos at) {
        Snapshot room = room();
        List<Component> lines = new ArrayList<>();
        if (snags.contains(at)) lines.add(Tr.c("screen.dynamicvillages.butchery.tip.snag", "Stairs or a slab here: animals on a lead can snag on it").withColor(StorageUi.GOLD));
        if (at.equals(room.chosen())) lines.add(Tr.c("screen.dynamicvillages.butchery.tip.picked", "You picked this spot").withColor(StorageUi.ACCENT));
        else if (room.valid() && room.standSpots().contains(at)) {
            lines.add(menu.rights().mayChange() ? Tr.c("screen.dynamicvillages.butchery.tip.click_stand", "Click: the butcher stands here from now on").withColor(StorageUi.ACCENT) : lockedLine());
        }
        List<ButcheryTrouble> here = room.troubles().stream()
                .filter(trouble -> trouble.place() != ButcheryTrouble.Place.WAY && trouble.where().equals(at)).toList();
        for (ButcheryTrouble trouble : here) {
            lines.add(Tr.c("screen.dynamicvillages.butchery.trouble.title_age", "%s, %s", title(trouble), age(trouble))
                    .withColor(trouble.kind().roomTrouble() ? StorageUi.DENIED : StorageUi.TEXT));
        }
        Set<ButcheryTrouble.Kind> told = EnumSet.noneOf(ButcheryTrouble.Kind.class);
        for (ButcheryTrouble trouble : here) if (told.add(trouble.kind())) lines.addAll(wrapped(fix(trouble), StorageUi.GOLD));
        return lines;
    }

    /** Village claims: a player who may only look is told whose say it is. */
    private Component lockedLine() {
        return Tr.c("screen.dynamicvillages.butchery.claim_locked", "%s has not let you press this.", menu.rights().ownerName()).withColor(StorageUi.DENIED);
    }

    /** What a button does, and who may press it. */
    private List<Component> buttonWords(String words) {
        List<Component> lines = wrapped(words, StorageUi.TEXT);
        if (!menu.rights().mayChange()) lines.add(lockedLine());
        return lines;
    }

    // =========================================================================
    // Tips: what keeps animals from getting here, and what would be easier for them
    // =========================================================================

    @Override List<Tip> tips() {
        Snapshot room = room();
        ButcheryChecks.Checks server = room.checks();
        List<Tip> tips = new ArrayList<>();
        if (!room.valid()) {
            tips.add(new Tip(true, Items.OAK_DOOR, Tr.s("screen.dynamicvillages.butchery.tips.room", "The room is not closed"),
                    Tr.s("screen.dynamicvillages.butchery.tips.room.how", "Check the walls, the roof and the door next to the token."), List.of()));
            return tips;
        }
        if (room.choppingBlocks().isEmpty()) {
            tips.add(new Tip(true, Items.STRIPPED_OAK_LOG, Tr.s("screen.dynamicvillages.butchery.tips.no_block", "No chopping block"),
                    Tr.s("screen.dynamicvillages.butchery.tips.no_block.how", "Put a stripped log or stripped wood inside the room. The butcher strikes on it."), List.of()));
        } else if (server.usableBlocks().isEmpty()) {
            tips.add(new Tip(true, Items.STRIPPED_OAK_LOG, Tr.s("screen.dynamicvillages.butchery.tips.no_floor", "No room beside the chopping block"),
                    Tr.s("screen.dynamicvillages.butchery.tips.no_floor.how", "Keep one tile beside it free for the butcher, and one more next to that for the animal."), room.choppingBlocks()));
        }
        int most = (int) ButcherActivity.MAX_BUTCHERY_DIST;
        if (server.ranch() == ButcheryChecks.RanchLink.NONE) {
            tips.add(new Tip(true, ModItems.RANCH.get(), Tr.s("screen.dynamicvillages.butchery.tips.no_ranch", "No Ranch in the village"),
                    Tr.s("screen.dynamicvillages.butchery.tips.no_ranch.how", "The butcher takes its animals from a Ranch. If the Mayor sells none yet, invite Nessa on the Village Board."), List.of()));
        } else if (server.ranch() == ButcheryChecks.RanchLink.TOO_FAR) {
            tips.add(new Tip(true, ModItems.RANCH.get(), Tr.s("screen.dynamicvillages.butchery.tips.ranch_far", "The Ranch is too far away"),
                    Tr.s("screen.dynamicvillages.butchery.tips.ranch_far.how", "Its gate is %1$s blocks from here. %2$s is the most a butcher walks.", server.distance(), most), List.of()));
        }
        if (server.path() == ButcheryChecks.Path.NONE) {
            tips.add(new Tip(true, Items.OAK_FENCE_GATE, Tr.s("screen.dynamicvillages.butchery.tips.no_path", "No way here from the Ranch"),
                    Tr.s("screen.dynamicvillages.butchery.tips.no_path.how", "Look for closed iron doors, fences or high steps between its gate and the butcher's tile."), List.of()));
        }
        for (ButcheryChecks.Butcher butcher : server.butchers()) {
            if (!butcher.workOn() || butcher.status() == WorkReason.NONE) continue;
            tips.add(new Tip(true, jobToken(), Tr.s("screen.dynamicvillages.butchery.check.butcher_status", "%s: %s", butcher.name(), WorkReasonText.title(butcher.status(), Profession.BUTCHER)),
                    said(WorkReasonText.fix(butcher.status(), Profession.BUTCHER)), List.of()));
        }
        // From here on nothing is wrong, only easier.
        if (server.butchers().isEmpty()) {
            tips.add(new Tip(false, jobToken(), Tr.s("screen.dynamicvillages.butchery.tips.no_butcher", "No butcher nearby"),
                    Tr.s("screen.dynamicvillages.butchery.tips.no_butcher.how", "Give a villager the Butcher job. Butchers far away are not listed."), List.of()));
        }
        for (ButcheryChecks.Butcher butcher : server.butchers()) {
            if (!butcher.workOn()) {
                tips.add(new Tip(false, Items.COMPARATOR, Tr.s("screen.dynamicvillages.butchery.tips.work_off", "%s does not work", butcher.name()),
                        Tr.s("screen.dynamicvillages.butchery.tips.work_off.how", "Work is switched off on the villager's Settings page."), List.of()));
            }
        }
        if (server.ranch() == ButcheryChecks.RanchLink.OTHER_NEARER && room.ready()) {
            tips.add(new Tip(false, ModItems.RANCH.get(), Tr.s("screen.dynamicvillages.butchery.tips.other_nearer", "Not used now"),
                    Tr.s("screen.dynamicvillages.butchery.tips.other_nearer.how", "Another Butchery is nearer the Ranch, so its animals go there."), List.of()));
        }
        int idle = room.choppingBlocks().size() - server.usableBlocks().size();
        if (idle > 0 && !server.usableBlocks().isEmpty()) {
            tips.add(new Tip(false, Items.STRIPPED_OAK_LOG, Tr.s("screen.dynamicvillages.butchery.tips.unused", "Chopping blocks not in use: %s", idle),
                    Tr.s("screen.dynamicvillages.butchery.tips.unused.how", "They are red in the room: there is no free floor beside them."),
                    room.choppingBlocks().stream().filter(block -> !server.usableBlocks().contains(block)).toList()));
        }
        if (room.animalSpot() != null && room.animalSpot().equals(room.entry())) {
            tips.add(new Tip(false, Items.OAK_DOOR, Tr.s("screen.dynamicvillages.butchery.tips.doorway", "The animal waits in the doorway"),
                    Tr.s("screen.dynamicvillages.butchery.tips.doorway.how", "The door stays open while it is there. A free tile further in works better."), List.of(room.animalSpot())));
        }
        if (doorKind == DoorKind.SINGLE) {
            tips.add(new Tip(false, Items.OAK_DOOR, Tr.s("screen.dynamicvillages.butchery.tips.single_door", "Only a single door"),
                    Tr.s("screen.dynamicvillages.butchery.tips.single_door.how", "Animals squeeze through slowly. A double door or a fence gate is easier."), List.of(menu.doorPos())));
        }
        if (!snags.isEmpty()) {
            tips.add(new Tip(false, Items.OAK_STAIRS, Tr.s("screen.dynamicvillages.butchery.tips.snags", "Stairs or slabs on the way: %s", snags.size()),
                    Tr.s("screen.dynamicvillages.butchery.tips.snags.how", "Animals on a lead can snag on half steps. They have an orange frame."), List.copyOf(snags)));
        }
        if (room.grindstone() == null) {
            tips.add(new Tip(false, Items.GRINDSTONE, Tr.s("screen.dynamicvillages.butchery.tips.grindstone", "No grindstone"),
                    Tr.s("screen.dynamicvillages.butchery.tips.grindstone.how", "With one in the room, the butcher sharpens its sword once a day."), List.of()));
        }
        return tips;
    }

    private static String said(List<Component> lines) {
        return String.join(" ", lines.stream().map(Component::getString).toList());
    }

    /** What is as it should be, one short line each. */
    private List<String> fine() {
        Snapshot room = room();
        ButcheryChecks.Checks server = room.checks();
        List<String> fine = new ArrayList<>();
        if (!server.usableBlocks().isEmpty()) fine.add(Tr.s("screen.dynamicvillages.butchery.fine.block", "Chopping block with room"));
        if (server.ranch() == ButcheryChecks.RanchLink.USED) {
            fine.add(server.ranchesUsing() > 1 ? Tr.s("screen.dynamicvillages.butchery.fine.ranches", "%1$s Ranches, nearest %2$s blocks", server.ranchesUsing(), server.distance())
                    : Tr.s("screen.dynamicvillages.butchery.fine.ranch", "Ranch %s blocks away", server.distance()));
        } else if (server.ranch() == ButcheryChecks.RanchLink.OTHER_NEARER && !room.ready()) {
            fine.add(Tr.s("screen.dynamicvillages.butchery.fine.ranch", "Ranch %s blocks away", server.distance()));
        }
        if (server.path() == ButcheryChecks.Path.OK) fine.add(Tr.s("screen.dynamicvillages.butchery.fine.path", "The way from the Ranch is open"));
        if (doorKind == DoorKind.DOUBLE) fine.add(Tr.s("screen.dynamicvillages.butchery.fine.double_door", "Double door"));
        if (doorKind == DoorKind.GATE) fine.add(Tr.s("screen.dynamicvillages.butchery.fine.gate", "Fence gate"));
        if (doorKind != DoorKind.UNKNOWN && snags.isEmpty()) fine.add(Tr.s("screen.dynamicvillages.butchery.fine.flat", "Flat floor inside and outside"));
        for (ButcheryChecks.Butcher butcher : server.butchers()) {
            if (butcher.workOn() && butcher.status() == WorkReason.NONE) fine.add(Tr.s("screen.dynamicvillages.butchery.check.butcher_ok", "%s: ready to work", butcher.name()));
        }
        return fine;
    }

    // =========================================================================
    // The panel
    // =========================================================================

    @Override List<Tab> tabs(List<Tip> tips) {
        return List.of(new Tab(Items.STRIPPED_OAK_LOG, Tr.s("screen.dynamicvillages.butchery.tab.room", "Room"), null),
                new Tab(Items.BELL, Tr.s("screen.dynamicvillages.tavern.tab.tips", "Tips"), tips.isEmpty() ? null : tips.size() + ""),
                new Tab(Items.LEAD, Tr.s("screen.dynamicvillages.butchery.tab.animals", "Animals"), null));
    }

    private boolean paused() { return room().valid() && room().paused(); }

    @Override void renderStatus(GuiGraphics graphics, int x, int y, int width) {
        Snapshot room = room();
        String status = !room.valid() ? Tr.s("screen.dynamicvillages.butchery.tips.room", "The room is not closed")
                : paused() ? Tr.s("screen.dynamicvillages.butchery.paused", "Paused until tomorrow")
                : room.ready() ? Tr.s("screen.dynamicvillages.butchery.ready", "Ready for the butcher")
                : room.choppingBlocks().isEmpty() ? Tr.s("screen.dynamicvillages.butchery.needs_log", "Needs a stripped log")
                : Tr.s("screen.dynamicvillages.butchery.needs_floor", "Needs open floor beside it");
        List<Animal> animals = animalsHere();
        int blocks = room.choppingBlocks().size();
        String now = animals.isEmpty() ? Tr.s("screen.dynamicvillages.butchery.card.none", "No animal here now")
                : animals.size() == 1 ? Tr.s("screen.dynamicvillages.butchery.card.one", "%s is here now", animals.getFirst().getDisplayName().getString())
                : Tr.s("screen.dynamicvillages.butchery.card.some", "%s animals here now", animals.size());
        String extra = blocks == 0 ? Tr.s("screen.dynamicvillages.butchery.no_blocks", "No chopping block")
                : blocks == 1 ? Tr.s("screen.dynamicvillages.butchery.one_block", "1 chopping block")
                : Tr.s("screen.dynamicvillages.butchery.blocks", "%s chopping blocks", blocks);
        tokenCard(graphics, status, room.ready() && !paused() ? StorageUi.TEXT : StorageUi.DENIED, now, animals.isEmpty() ? StorageUi.MUTED : StorageUi.ACCENT, extra, Tr.lines("screen.dynamicvillages.butchery.card.tip",
                "The butcher leads an animal in through the door.\nIt waits on the pink tile, and the butcher\nstrikes from the blue one beside the chopping block."), x, y, width);
    }

    @Override int renderPage(GuiGraphics graphics, int tab, List<Tip> tips, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        return switch (tab) {
            case TAB_ROOM -> renderRoom(graphics, x, y + 1, width, mouseX, mouseY, hoverY);
            case TAB_TIPS -> renderChecks(graphics, tips, x, y, width);
            default -> renderAnimals(graphics, x, y, width, mouseX, hoverY);
        };
    }

    /** What was given up lately, what the butchers did today, where they stand and what the room has. */
    private int renderRoom(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        Snapshot room = room();
        if (paused()) {
            boolean survived = ButcheryBuilding.animalsSurvived(room.troubles());
            y = drawNote(graphics, survived ? Tr.s("screen.dynamicvillages.butchery.note.paused_survived", "%s animals were still alive after the butcher's blows here within %s minutes, so the butcher brings no more until tomorrow morning. The room is not the problem.",
                    ButcheryBuilding.PAUSE_GIVE_UPS, ButcheryBuilding.PAUSE_WINDOW_TICKS / 1200)
                    : Tr.s("screen.dynamicvillages.butchery.note.paused", "%s animals were given up here within %s minutes, so the butcher brings no more until tomorrow morning. Fix what the crosses show, then try again.",
                    ButcheryBuilding.PAUSE_GIVE_UPS, ButcheryBuilding.PAUSE_WINDOW_TICKS / 1200), x + 2, y, width - 4, StorageUi.TEXT);
            bigButton(graphics, new ItemStack(Items.LEAD), Tr.s("screen.dynamicvillages.butchery.try_again", "Try again now"), menu.rights().mayChange(), x, y + 3, width, mouseX, hoverY,
                    () -> send(new ButcheryRoomPayloads.TryAgain(menu.frameId())),
                    buttonWords(survived ? Tr.s("screen.dynamicvillages.butchery.try_again.desc_survived", "The butcher takes animals here again right away.")
                            : Tr.s("screen.dynamicvillages.butchery.try_again.desc", "The butcher takes animals here again right away. Fix the room first, or they may get stuck again.")));
            y += BIG_BUTTON_H + 10;
        }
        if (!room.troubles().isEmpty()) y = renderTroubles(graphics, x, y, width) + 5;
        if (!room.valid()) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.butchery.note.unavailable", "The room is not recognised right now. Check its door and walls, then right-click the token again."),
                    x + 2, y, width - 4, StorageUi.MUTED);
        }
        y = heading(graphics, Tr.s("screen.dynamicvillages.butchery.today.header", "Today"), x, y);
        if (room.checks().butchers().isEmpty()) y = drawNote(graphics, Tr.s("screen.dynamicvillages.butchery.tips.no_butcher", "No butcher nearby"), x + 2, y, width - 4, StorageUi.MUTED);
        for (ButcheryChecks.Butcher butcher : room.checks().butchers()) {
            boolean works = butcher.workOn() && butcher.status() == WorkReason.NONE;
            y = personRow(graphics, butcher.entityId(), jobToken(), butcher.name(), doneBy(butcher), works ? StorageUi.ACCENT : StorageUi.MUTED, wordsOf(butcher),
                    isHere(butcher) ? List.of(targetOf(butcher.entityId())) : List.of(), x, y, width, mouseX, mouseY);
            boolean none = butcher.sword() == ButcheryChecks.Butcher.NO_SWORD;
            y = thing(graphics, Items.IRON_SWORD, Tr.s("screen.dynamicvillages.butchery.row.sword", "Sword"), swordOf(butcher), false, none,
                    List.of(Component.literal(sharpenedOf(butcher))), List.of(), x, y, width, mouseX, hoverY) + 2;
        }
        y = heading(graphics, Tr.s("screen.dynamicvillages.butchery.section.stands", "Where the butcher stands"), x, y + 5);
        y = renderChoice(graphics, x, y, width, mouseX, hoverY);
        y = heading(graphics, Tr.s("screen.dynamicvillages.butchery.section.room", "In the room"), x, y + 5);
        y = piece(graphics, Items.STRIPPED_OAK_LOG, Tr.s("screen.dynamicvillages.butchery.row.blocks", "Chopping blocks"), false,
                Tr.lines("screen.dynamicvillages.butchery.row.blocks.tip", "Any stripped log or stripped wood.\nThe butcher strikes on it."), room.choppingBlocks(), x, y, width, mouseX, hoverY);
        int spare = Math.max(0, room.workSpots() - 1);
        y = thing(graphics, Items.LEATHER_BOOTS, Tr.s("screen.dynamicvillages.butchery.row.spare", "Spare places to work"), spare + "", spare == 0, false,
                Tr.lines("screen.dynamicvillages.butchery.row.spare.tip", "Used when someone stands on the first one\nor an item lies there."),
                room.standSpots().stream().filter(tile -> !tile.equals(room.killSpot())).toList(), x, y, width, mouseX, hoverY);
        return thing(graphics, Items.GRINDSTONE, Tr.s("screen.dynamicvillages.butchery.tip.grindstone", "Grindstone"),
                room.grindstone() == null ? Tr.s("screen.dynamicvillages.tavern.no", "No") : Tr.s("screen.dynamicvillages.tavern.yes", "Yes"), room.grindstone() == null, false,
                Tr.lines("screen.dynamicvillages.butchery.row.grindstone.tip", "The butcher sharpens its sword\nhere once a day."),
                room.grindstone() == null ? List.of() : List.of(room.grindstone()), x, y, width, mouseX, hoverY);
    }

    /** What a butcher did since the morning, wherever it worked. */
    private static String doneBy(ButcheryChecks.Butcher butcher) {
        if (!butcher.workOn()) return Tr.s("screen.dynamicvillages.butchery.today.off", "Work is switched off");
        String culled = Tr.s("screen.dynamicvillages.butchery.today.kills", "%s culled", butcher.kills());
        return butcher.strays() == 0 ? culled : Tr.s("screen.dynamicvillages.butchery.today.kills_strays", "%1$s, %2$s brought home", culled, butcher.strays());
    }

    private List<Component> wordsOf(ButcheryChecks.Butcher butcher) {
        List<Component> lines = new ArrayList<>(List.of(Component.literal(butcher.name()), Component.literal(Profession.BUTCHER.shownName()).withColor(StorageUi.MUTED)));
        if (!butcher.workOn()) lines.add(Tr.c("screen.dynamicvillages.butchery.today.off", "Work is switched off").withColor(StorageUi.GOLD));
        else if (butcher.status() != WorkReason.NONE) lines.add(Component.literal(WorkReasonText.title(butcher.status(), Profession.BUTCHER)).withColor(StorageUi.DENIED));
        lines.add(Tr.c("screen.dynamicvillages.butchery.today.kills.tip", "Animals culled today: %s", butcher.kills()));
        lines.add(Tr.c("screen.dynamicvillages.butchery.today.strays.tip", "Strays brought home today: %s", butcher.strays()));
        return lines;
    }

    private static String swordOf(ButcheryChecks.Butcher butcher) {
        return switch (butcher.sword()) {
            case ButcheryChecks.Butcher.NO_SWORD -> Tr.s("screen.dynamicvillages.butchery.sword.none", "None yet");
            case ButcheryChecks.Butcher.NO_WEAR -> Tr.s("screen.dynamicvillages.butchery.sword.no_wear", "Does not wear");
            default -> Tr.s("screen.dynamicvillages.butchery.sword.left", "%s%% left", butcher.sword());
        };
    }

    private static String sharpenedOf(ButcheryChecks.Butcher butcher) {
        return switch (butcher.sharpened()) {
            case ButcheryChecks.Butcher.NEVER -> Tr.s("screen.dynamicvillages.butchery.sharpened.never", "Not sharpened yet");
            case 0 -> Tr.s("screen.dynamicvillages.butchery.sharpened.today", "Sharpened today");
            case 1 -> Tr.s("screen.dynamicvillages.butchery.sharpened.yesterday", "Sharpened yesterday");
            default -> Tr.s("screen.dynamicvillages.butchery.sharpened.days", "Sharpened %s days ago", butcher.sharpened());
        };
    }

    /** The spot the player picked, or how to pick one; one the room no longer allows says why. Both show the way back. */
    private int renderChoice(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        Snapshot room = room();
        boolean may = menu.rights().mayChange();
        if (!may) y = drawNote(graphics, Tr.s("screen.dynamicvillages.butchery.claim_look_only", "Look only: %s has not let you change this Butchery.", menu.rights().ownerName()), x + 2, y, width - 4, StorageUi.DENIED) + 2;
        if (room.chosen() == null) {
            String note = !room.ready() ? Tr.s("screen.dynamicvillages.butchery.note.until_ready", "Until the room is ready the butcher does not take animals here.")
                    : room.standSpots().size() < 2 ? Tr.s("screen.dynamicvillages.butchery.choice.only", "There is one place to stand: the blue tile.")
                    : may ? Tr.s("screen.dynamicvillages.butchery.choice.hint", "The game chose the blue tile. Click a pale one to move the butcher.")
                    : Tr.s("screen.dynamicvillages.butchery.choice.auto", "The game chose the blue tile.");
            return drawNote(graphics, note, x + 2, y, width - 4, StorageUi.MUTED);
        }
        String note = switch (room.choiceTrouble()) {
            case NONE -> room.standSpots().size() > 1 && may ? Tr.s("screen.dynamicvillages.butchery.choice.picked", "You picked the blue tile. Click a pale one to move the butcher.")
                    : Tr.s("screen.dynamicvillages.butchery.choice.picked_only", "The blue tile was picked by hand.");
            case NOT_FLOOR -> Tr.s("screen.dynamicvillages.butchery.choice.not_floor", "The spot you picked is not room floor now, so the butcher uses another one until it is.");
            case NO_BLOCK -> Tr.s("screen.dynamicvillages.butchery.choice.no_block", "The spot you picked has no chopping block beside it now, so the butcher uses another one until it has.");
            case NO_ROOM_FOR_ANIMAL -> Tr.s("screen.dynamicvillages.butchery.choice.no_room", "The spot you picked has no free tile beside it for the animal now, so the butcher uses another one until it has.");
            case DOORWAY -> Tr.s("screen.dynamicvillages.butchery.choice.doorway", "The spot you picked is the first tile inside the door. With another place in the room, the butcher stands there instead, so the animal can come in.");
        };
        y = drawNote(graphics, note, x + 2, y, width - 4, room.choiceTrouble() == ButcheryBuilding.ChoiceTrouble.NONE ? StorageUi.MUTED : StorageUi.DENIED);
        bigButton(graphics, new ItemStack(Items.STRIPPED_OAK_LOG), Tr.s("screen.dynamicvillages.tavern.stage.again", "Choose for me again"), may, x, y + 3, width, mouseX, mouseY,
                () -> send(new ButcheryRoomPayloads.ChooseSpot(menu.frameId(), null)),
                buttonWords(Tr.s("screen.dynamicvillages.butchery.automatic.desc", "The butcher picks its own spot again: the free tile nearest the door.")));
        return y + BIG_BUTTON_H + 5;
    }

    private int renderChecks(GuiGraphics graphics, List<Tip> tips, int x, int y, int width) {
        if (tips.isEmpty()) y = drawNote(graphics, Tr.s("screen.dynamicvillages.butchery.tips.none", "Nothing is missing. Animals get here without trouble."), x + 1, y, width - 2, StorageUi.MUTED);
        else y = renderTips(graphics, tips, x, y, width);
        return room().valid() ? renderFine(graphics, fine(), x, y, width) : y;
    }

    // ------------------------------------------------------------- the pens' animals

    /**
     * Each pen that brings its animals here, a card per kind, counted as the butcher's pick counts (babies and players' animals
     * left out, led and taken ones too). Butchers set alike share a card, ones set differently get one each.
     */
    private int renderAnimals(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        ButcheryChecks.Checks server = room().checks();
        if (server.pens().isEmpty()) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.butchery.animals.no_pen", "No pen brings its animals here now. The Tips say why."), x + 1, y, width - 2, StorageUi.GOLD);
        }
        List<ButcheryChecks.Butcher> rules = server.butchers().stream().filter(ButcheryChecks.Butcher::workOn).toList();
        if (rules.isEmpty()) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.butchery.animals.default", "No working butcher nearby: counted with the usual setting, keeping %s of each.", server.defaultKeep()), x + 1, y, width - 2, StorageUi.MUTED) + 4;
            rules = List.of(new ButcheryChecks.Butcher(-1, "", WorkReason.NONE, true, server.defaultKeep(), List.of("*"), 0, 0, ButcheryChecks.Butcher.NO_SWORD, ButcheryChecks.Butcher.NEVER));
        }
        for (ButcheryChecks.Pen pen : server.pens()) {
            y = heading(graphics, Tr.s("screen.dynamicvillages.butchery.animals.pen", "Ranch, %s blocks from here", pen.distance()), x, y);
            if (pen.herds().isEmpty()) y = drawNote(graphics, Tr.s("screen.dynamicvillages.butchery.animals.empty", "No grown animals with meat in the pen"), x + 2, y, width - 4, StorageUi.MUTED) + 2;
            for (ButcheryChecks.Herd herd : pen.herds()) {
                Map<Integer, List<String>> groups = new LinkedHashMap<>();
                for (ButcheryChecks.Butcher butcher : rules) {
                    boolean allowed = butcher.allowed().contains("*") || butcher.allowed().contains(herd.type());
                    groups.computeIfAbsent(allowed ? butcher.keep() : -1, keep -> new ArrayList<>()).add(butcher.name());
                }
                for (Map.Entry<Integer, List<String>> group : groups.entrySet()) {
                    y = renderHerd(graphics, herd, group.getKey(), groups.size() > 1 ? String.join(", ", group.getValue()) : null, x, y, width, mouseX, mouseY);
                }
            }
            if (pen.neverCulled() > 0) {
                y = drawNote(graphics, Tr.s("screen.dynamicvillages.butchery.animals.never", "%s babies or players' animals, never culled", pen.neverCulled()), x + 2, y + 1, width - 4, StorageUi.MUTED);
            }
            y += 6;
        }
        return y;
    }

    /** {@code keep} -1: the kind is not on the butcher's list; {@code who}: whose rule it is, when they differ. */
    private int renderHerd(GuiGraphics graphics, ButcheryChecks.Herd herd, int keep, @Nullable String who, int x, int y, int width, int mouseX, int mouseY) {
        int cull = keep < 0 ? 0 : herd.toCull(keep);
        boolean waits = cull > 0 && !herd.pickable();
        String value = keep < 0 ? Tr.s("screen.dynamicvillages.butchery.herd.off", "Left alone") : cull == 0 ? Tr.s("screen.dynamicvillages.butchery.herd.none", "None to cull")
                : Tr.s("screen.dynamicvillages.butchery.herd.cull", "%s to cull", cull);
        String line = keep < 0 ? Tr.s("screen.dynamicvillages.butchery.herd.adults", "%s adults", herd.adults())
                : Tr.s("screen.dynamicvillages.butchery.herd.keeping", "%1$s adults, keeping %2$s", herd.adults(), keep);
        List<Component> words = new ArrayList<>();
        words.add(Component.literal(herdName(herd.type())));
        if (who != null) words.add(Tr.c("screen.dynamicvillages.butchery.herd.who", "For: %s", who).withColor(StorageUi.MUTED));
        if (keep < 0) words.addAll(wrapped(Tr.s("screen.dynamicvillages.butchery.herd.off.tip", "Not on the butcher's list of livestock to cull."), StorageUi.MUTED));
        else words.addAll(wrapped(Tr.s("screen.dynamicvillages.butchery.herd.keep.tip", "How many adults stay is set on the butcher's Settings page."), StorageUi.MUTED));
        if (herd.busy() > 0) words.add(Tr.c("screen.dynamicvillages.butchery.herd.busy", "Already taken: %s", herd.busy()).withColor(StorageUi.MUTED));
        if (waits) words.addAll(wrapped(Tr.s("screen.dynamicvillages.butchery.herd.waits", "It has to wait until one is not breeding or tied up."), StorageUi.GOLD));

        WorkRoomLook.band(graphics, x, y, width, HERD_H - 1, StorageUi.inside(mouseX, mouseY, x, y, width, HERD_H));
        Item meat = BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.tryParse(herd.type())).map(ButcheryRoomScreen::meatOf).orElse(Items.LEAD);
        graphics.renderFakeItem(new ItemStack(meat), x + 3, y + 5);
        int valueX = x + width - 4 - font.width(value);
        graphics.drawString(font, trim(herdName(herd.type()), valueX - x - 30), x + 24, y + 4, StorageUi.TEXT, false);
        graphics.drawString(font, value, valueX, y + 4, waits ? StorageUi.GOLD : cull > 0 ? StorageUi.ACCENT : StorageUi.MUTED, false);
        graphics.drawString(font, trim(who == null ? line : Tr.s("screen.dynamicvillages.butchery.animals.who", "%s (%s)", line, who), width - 28), x + 24, y + 14, StorageUi.MUTED, false);
        hit(x, y, width, HERD_H, null, words, List.of());
        return y + HERD_H;
    }

    private static Item meatOf(EntityType<?> type) {
        Item meat = RanchAnimals.meatFor(type);
        return meat == null ? Items.LEAD : meat;
    }

    /** "Pigs", "Sheep": a kind as a herd. */
    private static String herdName(String type) {
        return switch (type) {
            case "minecraft:cow" -> Tr.s("screen.dynamicvillages.butchery.kind.cows", "Cows");
            case "minecraft:sheep" -> Tr.s("screen.dynamicvillages.butchery.kind.sheep", "Sheep");
            case "minecraft:pig" -> Tr.s("screen.dynamicvillages.butchery.kind.pigs", "Pigs");
            case "minecraft:chicken" -> Tr.s("screen.dynamicvillages.butchery.kind.chickens", "Chickens");
            default -> animalName(type);
        };
    }

    // ------------------------------------------------------------- animals given up

    /** What went wrong lately, newest first; hovering one lights its cross and says what helps. */
    private int renderTroubles(GuiGraphics graphics, int x, int y, int width) {
        y = heading(graphics, Tr.s("screen.dynamicvillages.butchery.trouble.header", "Recent trouble"), x, y);
        for (ButcheryTrouble trouble : room().troubles()) {
            boolean ours = trouble.kind().roomTrouble();
            WorkRoomLook.card(graphics, x, y, width, HERD_H - 2);
            graphics.fill(x + 1, y + 1, x + 3, y + HERD_H - 3, ours ? TROUBLE : TROUBLE_OTHER);
            graphics.drawString(font, trim(title(trouble), width - 12), x + 8, y + 4, ours ? StorageUi.DENIED : StorageUi.TEXT, false);
            graphics.drawString(font, trim(when(trouble), width - 12), x + 8, y + 14, StorageUi.MUTED, false);
            List<Component> words = new ArrayList<>(List.of(Component.literal(title(trouble)).withColor(ours ? StorageUi.DENIED : StorageUi.TEXT),
                    Component.literal(when(trouble)).withColor(StorageUi.MUTED)));
            words.addAll(wrapped(fix(trouble), StorageUi.GOLD));
            hit(x, y, width, HERD_H - 2, null, words, trouble.place() == ButcheryTrouble.Place.WAY ? List.of() : List.of(trouble.where()));
            y += HERD_H;
        }
        return y;
    }

    /** "Pig got stuck": what went wrong, the animal named by its kind. */
    private static String title(ButcheryTrouble trouble) {
        String animal = animalName(trouble.animal());
        return switch (trouble.kind()) {
            case STUCK -> Tr.s("screen.dynamicvillages.butchery.trouble.stuck", "%s got stuck", animal);
            case DOOR_HELD -> Tr.s("screen.dynamicvillages.butchery.trouble.door_held", "%s was slow at a door", animal);
            case WOULD_NOT_COME_IN -> Tr.s("screen.dynamicvillages.butchery.trouble.not_in", "%s would not come in", animal);
            case NO_WAY -> Tr.s("screen.dynamicvillages.butchery.trouble.no_way", "%s: no way through", animal);
            case FELL_BEHIND -> Tr.s("screen.dynamicvillages.butchery.trouble.fell_behind", "%s fell behind", animal);
            case ROOM_BROKE -> Tr.s("screen.dynamicvillages.butchery.trouble.room_broke", "%s: room stopped working", animal);
            case WOULD_NOT_GO_DOWN -> Tr.s("screen.dynamicvillages.butchery.trouble.not_down", "%s would not go down", animal);
            case CALLED_AWAY -> Tr.s("screen.dynamicvillages.butchery.trouble.called_away", "%s: butcher called away", animal);
            case PLAYERS_ANIMAL -> Tr.s("screen.dynamicvillages.butchery.trouble.players", "%s belongs to a player", animal);
        };
    }

    /** What helps, for the tooltip. */
    private static String fix(ButcheryTrouble trouble) {
        return switch (trouble.kind()) {
            case STUCK -> Tr.s("screen.dynamicvillages.butchery.fix.stuck", "Stairs, slabs and fences snag animals on a lead. A flat floor and path work best.");
            case DOOR_HELD -> Tr.s("screen.dynamicvillages.butchery.fix.door_held", "It took over %s s to get through a door or gate. A double door or a fence gate is wider than one door.",
                    LeadDoorways.MAX_HOLD_TICKS / 20);
            case WOULD_NOT_COME_IN -> Tr.s("screen.dynamicvillages.butchery.fix.not_in", "It stopped outside and could not be put in. Leave the floor just inside the door free.");
            case NO_WAY -> Tr.s("screen.dynamicvillages.butchery.fix.no_way", "The butcher found no path here with the animal. Look for iron doors, high steps or water on the way.");
            case FELL_BEHIND -> Tr.s("screen.dynamicvillages.butchery.fix.fell_behind", "The animal fell too far behind on the way. A shorter, flatter path from the Ranch helps.");
            case ROOM_BROKE -> Tr.s("screen.dynamicvillages.butchery.fix.room_broke", "A door, a wall or the chopping block changed while the animal was on its way.");
            case WOULD_NOT_GO_DOWN -> Tr.s("screen.dynamicvillages.butchery.fix.not_down", "It was still alive after the blows. A better or sharper sword helps. If it should have died, another mod may be keeping it alive.");
            case CALLED_AWAY -> Tr.s("screen.dynamicvillages.butchery.fix.called_away", "Something more urgent came first, like danger or the alarm bell. Nothing to fix in the room.");
            case PLAYERS_ANIMAL -> Tr.s("screen.dynamicvillages.butchery.fix.players", "It was named or saddled on the way. Pets and rides are never culled.");
        };
    }

    /** "By the door, 2 min ago". */
    private static String when(ButcheryTrouble trouble) {
        String place = switch (trouble.place()) {
            case ROOM -> Tr.s("screen.dynamicvillages.butchery.trouble.in_room", "In the room");
            case DOOR -> Tr.s("screen.dynamicvillages.butchery.trouble.by_door", "By the door");
            case WAY -> Tr.s("screen.dynamicvillages.butchery.trouble.on_way", "On the way");
        };
        return Tr.s("screen.dynamicvillages.butchery.trouble.when", "%s, %s", place, age(trouble));
    }

    /** How long ago, by game time (it runs on through /time set and stops while the game is paused). */
    private static String age(ButcheryTrouble trouble) {
        ClientLevel world = Minecraft.getInstance().level;
        long minutes = world == null ? 0 : Math.max(0, world.getGameTime() - trouble.gameTime()) / 1200;
        if (minutes < 1) return Tr.s("screen.dynamicvillages.butchery.trouble.age.now", "just now");
        if (minutes < 60) return Tr.s("screen.dynamicvillages.butchery.trouble.age.min", "%s min ago", minutes);
        return Tr.s("screen.dynamicvillages.butchery.trouble.age.hours", "%s h ago", minutes / 60);
    }

    /** The kind's own name ("Pig"), from its entity type id. */
    private static String animalName(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        if (key == null) return id;
        return BuiltInRegistries.ENTITY_TYPE.getOptional(key).map(type -> type.getDescription().getString()).orElse(id);
    }
}
