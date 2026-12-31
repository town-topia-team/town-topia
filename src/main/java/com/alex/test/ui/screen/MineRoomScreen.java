package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.network.MineRoomPayloads;
import com.alex.test.ui.MineRoomMenu;
import com.alex.test.ui.MineRoomMenu.Snapshot;
import com.alex.test.village.villagers.miner.MineSettings;
import com.alex.test.village.villagers.miner.MineShaftPlan;
import com.alex.test.village.villagers.miner.settings.MinerSettingsSchema;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * One mine (since 12-29 as {@link WorkRoomScreen} shows a place): all of its tunnels, dug and not dug yet, with the ore they
 * show, sealed water and lava, where they stop early and who is down there. Its tabs: how long the tunnels get and Pause, what
 * would help, and the miners. Any distance away its settings still work; the tunnels need the mine's chunks.
 */
public final class MineRoomScreen extends WorkRoomScreen<MineRoomMenu> {
    private static final int TAB_TUNNELS = 0, TAB_TIPS = 1;

    // Box colours are drawn solid, so rock still to dig is a flat tile, not a see-through one.
    private static final int UNDUG = 0xFF55555B, ORE = 0xFFD8AF93, NEXT_MINE = 0xFFD9534F, BORDER = 0xFFE6C84C;
    private static final int WATER = 0xFF3F76E4, LAVA = 0xFFE07B26, MINER = 0xFFC98A4B, DRUID = 0xFF5DAE8B;
    private static final float[] WATER_TINT = {0.55f, 0.7f, 1f}, WATER_HOVER_TINT = {0.7f, 0.82f, 1f};
    private static final float[] LAVA_TINT = {1f, 0.62f, 0.35f}, LAVA_HOVER_TINT = {1f, 0.75f, 0.5f};

    /** Sealed blocks in the view, true for lava: they are tinted blue or orange. */
    private final Map<BlockPos, Boolean> sealed = new HashMap<>();
    /** The view shows the world's own blocks, not flat stand-ins. */
    private boolean real;

    public MineRoomScreen(MineRoomMenu menu, Inventory inventory, Component title) { super(menu, inventory, title); }

    private Snapshot mine() { return menu.snapshot(); }

    // =========================================================================
    // The tunnels
    // =========================================================================

    @Override Item token() { return ModItems.MINE.get(); }
    @Override Item jobToken() { return ModItems.MINER_TOKEN.get(); }

    @Override void drawWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        RoomWalls.mine(graphics, x, y, width, height, headH);
    }

    @Override String placeName() { return ""; }
    @Override Model model() { return new Model(List.of(), List.of(), Set.of()); }
    @Override Set<BlockPos> used() { return Set.of(); }
    @Override List<Worker> workers() { return List.of(); }
    @Override void describe(@Nullable ClientLevel world) {}
    @Override boolean drawsItself() { return true; }

    @Override String unseenWords() {
        return Tr.s("screen.dynamicvillages.mine.view_not_loaded", "The mine is too far away to show. Its settings still work.");
    }

    private static String entranceLabel() { return Tr.s("screen.dynamicvillages.mine.view.entrance", "Entrance"); }

    /** Only what this mine shows. */
    @Override List<Key> keys() {
        Snapshot mine = mine();
        List<Key> keys = new ArrayList<>();
        if (!mine.loaded()) return keys;
        keys.add(new Key(RoomSchematicView.DOOR, entranceLabel()));
        if (!mine.undug().isEmpty()) keys.add(new Key(UNDUG, Tr.s("screen.dynamicvillages.mine.key.undug", "Not dug yet")));
        if (!real && !mine.ores().isEmpty()) keys.add(new Key(ORE, Tr.s("screen.dynamicvillages.mine.view.ore", "Ore")));
        if (stopsAt(MineShaftPlan.Stop.NEXT_MINE)) keys.add(new Key(NEXT_MINE, Tr.s("screen.dynamicvillages.mine.key.next_mine", "Next mine")));
        if (stopsAt(MineShaftPlan.Stop.DIG_SITE)) keys.add(new Key(NEXT_MINE, Tr.s("screen.dynamicvillages.mine.key.dig_site", "Dig Site")));
        if (stopsAt(MineShaftPlan.Stop.BORDER)) keys.add(new Key(BORDER, Tr.s("screen.dynamicvillages.mine.key.border", "Village border")));
        if (mine.seals().stream().anyMatch(seal -> !seal.lava())) keys.add(new Key(WATER, Tr.s("screen.dynamicvillages.mine.view.sealed_water", "Sealed water")));
        if (mine.seals().stream().anyMatch(MineRoomMenu.Seal::lava)) keys.add(new Key(LAVA, Tr.s("screen.dynamicvillages.mine.view.sealed_lava", "Sealed lava")));
        if (mine.workers().stream().anyMatch(worker -> !worker.druid())) keys.add(new Key(MINER, Tr.s("screen.dynamicvillages.mine.key.miner", "Miner")));
        if (mine.workers().stream().anyMatch(MineRoomMenu.Worker::druid)) keys.add(new Key(DRUID, Tr.s("screen.dynamicvillages.mine.key.druid", "Druid")));
        return keys;
    }

    private boolean stopsAt(MineShaftPlan.Stop why) { return mine().ends().stream().anyMatch(end -> end.why() == why); }

    @Override @Nullable float[] tintOf(BlockPos target, boolean hovered) {
        Boolean lava = sealed.get(target);
        return lava == null ? null : lava ? hovered ? LAVA_HOVER_TINT : LAVA_TINT : hovered ? WATER_HOVER_TINT : WATER_TINT;
    }

    /**
     * The dug tunnels' real floor, no walls and no roof (round a tunnel every block is rock: walls made the whole mine one grey
     * slab); the ore and sealed blocks they show, whole; flat tiles where rock is still to be dug; posts where a tunnel stops
     * early. Where this game has no blocks (too far away) the same as flat boxes. Nothing here loads a chunk.
     */
    @Override @Nullable Own own(@Nullable ClientLevel world) {
        Snapshot mine = mine();
        sealed.clear();
        if (!mine.loaded()) return null;
        BlockPos mouth = mine.mouth();
        ClientLevel source = world != null && world.isLoaded(mouth) && mine.dug().stream().allMatch(world::isLoaded) ? world : null;
        real = source != null;
        for (MineRoomMenu.Seal seal : mine.seals()) sealed.put(seal.pos(), seal.lava());

        List<Object> key = new ArrayList<>(List.of(real, mouth, mine.dug(), mine.undug(), mine.ores(), mine.seals()));
        if (source != null) {
            for (BlockPos cell : mine.dug()) {
                key.add(source.getBlockState(cell));
                key.add(source.getBlockState(cell.below()));
            }
            for (BlockPos ore : mine.ores()) key.add(source.getBlockState(ore));
            for (MineRoomMenu.Seal seal : mine.seals()) key.add(source.getBlockState(seal.pos()));
            for (int up = -1; up <= 1; up++) key.add(source.getBlockState(mouth.above(up)));
        }
        describeTunnels(source, mine);
        return new Own(key, view -> draw(view, world, source, mine));
    }

    private void draw(RoomSchematicView view, @Nullable ClientLevel world, @Nullable ClientLevel source, Snapshot mine) {
        BlockPos mouth = mine.mouth();
        Set<BlockPos> floor = new LinkedHashSet<>(mine.dug());
        Set<BlockPos> inside = new HashSet<>(floor);
        inside.add(mouth);
        List<BlockPos> planned = new ArrayList<>(mine.dug());
        planned.addAll(mine.undug());
        planned.add(mouth);
        view.centerOn(planned);
        view.addShell(source, floor, inside, List.of(mouth), mouth, entranceLabel(), false);
        for (BlockPos cell : mine.undug()) {
            view.addBox(cell.getX(), cell.getY() - 0.18, cell.getZ(), cell.getX() + 1, cell.getY() - 0.03, cell.getZ() + 1, UNDUG, null, null, 0, true);
        }
        // Ore under the floor is drawn by the floor as well; this copy is queued later, so it is drawn over it.
        for (BlockPos ore : mine.ores()) addBlock(view, source, ore, floor, ORE);
        for (MineRoomMenu.Seal seal : mine.seals()) addBlock(view, source, seal.pos(), floor, seal.lava() ? LAVA : WATER);
        for (MineShaftPlan.End end : mine.ends()) {
            BlockPos at = end.at();
            view.addBox(at.getX() + 0.38, at.getY(), at.getZ() + 0.38, at.getX() + 0.62, at.getY() + 1.3, at.getZ() + 0.62,
                    end.why() == MineShaftPlan.Stop.BORDER ? BORDER : NEXT_MINE, at, null, 0, true);
        }
        for (MineRoomMenu.Worker worker : mine.workers()) {
            BlockPos at = worker.pos(), target = targetOf(worker.entityId());
            int color = worker.druid() ? DRUID : MINER;
            Entity entity = world == null ? null : world.getEntity(worker.entityId());
            if (entity instanceof NpcEntity && view.addEntity(worker.entityId(), entity.getType(), target, color)) continue;
            view.addBox(at.getX() + 0.2, at.getY(), at.getZ() + 0.2, at.getX() + 0.8, at.getY() + 1.8, at.getZ() + 0.8, color, target, worker.name(), 0, true);
        }
    }

    /** The world's block, whole; a coloured stand-in where this game has none, a plate on the floor when it lies under it. */
    private static void addBlock(RoomSchematicView view, @Nullable ClientLevel source, BlockPos pos, Set<BlockPos> floor, int color) {
        if (source != null && source.isLoaded(pos) && view.addDraw(source, pos, 0, pos)) {
            view.addBlockBox(pos, 0, 1, pos, null);
            return;
        }
        boolean under = floor.contains(pos.above());
        view.addBox(pos.getX() + 0.2, pos.getY() + (under ? 0.96 : 0.2), pos.getZ() + 0.2, pos.getX() + 0.8, pos.getY() + (under ? 1.03 : 0.8), pos.getZ() + 0.8,
                color, pos, null, 0, true);
    }

    /** The hover texts: a name, then grey lines. */
    private void describeTunnels(@Nullable ClientLevel source, Snapshot mine) {
        say(mine.mouth(), Component.literal(entranceLabel()), Tr.lines("screen.dynamicvillages.mine.view.entrance.tip", "Where the miners go in and out."));
        for (BlockPos ore : mine.ores()) {
            BlockState state = source != null ? source.getBlockState(ore) : null;
            say(ore, state != null && !state.isAir() ? state.getBlock().getName() : Tr.c("screen.dynamicvillages.mine.view.ore", "Ore"),
                    Tr.lines("screen.dynamicvillages.mine.view.ore.tip", "The tunnel has uncovered this ore."));
        }
        for (MineRoomMenu.Seal seal : mine.seals()) {
            if (seal.lava()) say(seal.pos(), Tr.c("screen.dynamicvillages.mine.view.sealed_lava", "Sealed lava"),
                    Tr.lines("screen.dynamicvillages.mine.view.sealed_lava.tip", "Cobblestone holds back lava here."));
            else say(seal.pos(), Tr.c("screen.dynamicvillages.mine.view.sealed_water", "Sealed water"),
                    Tr.lines("screen.dynamicvillages.mine.view.sealed_water.tip", "Cobblestone holds back water here."));
        }
        Set<BlockPos> told = new HashSet<>();
        for (MineShaftPlan.End end : mine.ends()) {
            if (!told.add(end.at())) continue;
            switch (end.why()) {
                case DIG_SITE -> say(end.at(), Tr.c("screen.dynamicvillages.mine.view.stop_dig_site", "Stops here: a Dig Site"),
                        Tr.lines("screen.dynamicvillages.mine.view.stop_dig_site.tip", "A Dig Site is above or here.\nThe mine stays out from under it."));
                case NEXT_MINE -> say(end.at(), Tr.c("screen.dynamicvillages.mine.view.stop_next_mine", "Stops here: the next mine's rock"),
                        Tr.lines("screen.dynamicvillages.mine.view.stop_next_mine.tip", "This rock is closer to another mine,\nso that mine's miners dig it."));
                case BORDER -> say(end.at(), Tr.c("screen.dynamicvillages.mine.view.stop_border", "Stops here: the village border"),
                        Tr.lines("screen.dynamicvillages.mine.view.stop_border.tip", "Past the village border,\nminers have nowhere to stand."));
            }
        }
        for (MineRoomMenu.Worker worker : mine.workers()) tip(targetOf(worker.entityId()), wordsOf(worker));
    }

    private void say(BlockPos target, Component title, List<Component> detail) {
        List<Component> lines = new ArrayList<>(List.of(title));
        for (Component line : detail) lines.add(line.copy().withColor(StorageUi.MUTED));
        tip(target, lines);
    }

    private List<Component> wordsOf(MineRoomMenu.Worker worker) {
        List<Component> lines = new ArrayList<>(List.of(Component.literal(worker.name())));
        for (Component line : worker.druid() ? Tr.lines("screen.dynamicvillages.mine.view.worker_druid", "Druid, regrowing the rock")
                : Tr.lines("screen.dynamicvillages.mine.view.worker_miner", "Miner, working this mine")) {
            lines.add(line.copy().withColor(StorageUi.MUTED));
        }
        lines.add(Component.literal(placeOf(worker)).withColor(StorageUi.MUTED));
        return lines;
    }

    /** How far in somebody is, along the main tunnel and off it. */
    private String placeOf(MineRoomMenu.Worker worker) {
        BlockPos from = mine().mouth(), at = worker.pos();
        int in = Math.abs(at.getX() - from.getX()) + Math.abs(at.getZ() - from.getZ());
        return in <= 1 ? Tr.s("screen.dynamicvillages.mine.here.entrance", "At the entrance") : Tr.s("screen.dynamicvillages.mine.here.in", "%s blocks from the entrance", in);
    }

    // =========================================================================
    // Wording
    // =========================================================================

    private String statusLine(Snapshot mine) {
        if (mine.settings().paused()) return Tr.s("screen.dynamicvillages.mine.status.paused_short", "Paused");
        if (!mine.valid()) return Tr.s("screen.dynamicvillages.mine.status.invalid_short", "Not working now");
        long miners = mine.workers().stream().filter(worker -> !worker.druid()).count();
        if (miners > 1) return Tr.s("screen.dynamicvillages.mine.status.miners", "Worked by %s miners", miners);
        if (!mine.holder().isEmpty()) {
            return mine.holderDruid() ? Tr.s("screen.dynamicvillages.mine.status.druid_short", "A druid regrows it")
                    : Tr.s("screen.dynamicvillages.mine.status.worked_by", "Worked by %s", mine.holder());
        }
        return mine.workedOut() ? Tr.s("screen.dynamicvillages.mine.status.worked_out", "Worked out") : Tr.s("screen.dynamicvillages.mine.status.free", "No miner here now");
    }

    private static int statusColor(Snapshot mine) {
        return mine.settings().paused() ? StorageUi.GOLD : !mine.valid() ? StorageUi.DENIED : StorageUi.TEXT;
    }

    /** The same in full, for the card's hover text. */
    private List<Component> statusWords(Snapshot mine) {
        List<Component> words = new ArrayList<>();
        if (mine.settings().paused()) words.add(Tr.c("screen.dynamicvillages.mine.status.paused", "Paused: nobody works here").withColor(StorageUi.GOLD));
        if (!mine.valid()) words.add(Tr.c("screen.dynamicvillages.mine.status.invalid", "Not a working mine right now").withColor(StorageUi.DENIED));
        if (!mine.holder().isEmpty()) {
            words.add(mine.holderDruid() ? Tr.c("screen.dynamicvillages.mine.status.druid", "Druid %s is regrowing it", mine.holder())
                    : Tr.c("screen.dynamicvillages.mine.status.worked_by", "Worked by %s", mine.holder()));
        }
        if (!mine.mainOres().isEmpty()) {
            words.addAll(wrapped(Tr.s("screen.dynamicvillages.mine.main_ores_line", "Main ores: %s", oreNames(mine)), StorageUi.TEXT));
            for (Component line : Tr.lines("screen.dynamicvillages.mine.main_ores.tip",
                    "The ores most common at this depth.\nMiners keep any ore their tunnels find, and plain\nstone now and then gives a bonus ore from this depth.\nOther ores are rare here: put a mine at another depth.")) {
                words.add(line.copy().withColor(StorageUi.MUTED));
            }
        }
        return words;
    }

    private static String oreNames(Snapshot mine) {
        List<String> names = new ArrayList<>();
        for (String ore : mine.mainOres()) names.add(oreName(ore));
        return String.join(", ", names);
    }

    private static String oreName(String ore) {
        return switch (ore) {
            case "coal" -> Tr.s("screen.dynamicvillages.mine.ore.coal", "coal");
            case "copper" -> Tr.s("screen.dynamicvillages.mine.ore.copper", "copper");
            case "iron" -> Tr.s("screen.dynamicvillages.mine.ore.iron", "iron");
            case "lapis" -> Tr.s("screen.dynamicvillages.mine.ore.lapis", "lapis");
            case "redstone" -> Tr.s("screen.dynamicvillages.mine.ore.redstone", "redstone");
            case "gold" -> Tr.s("screen.dynamicvillages.mine.ore.gold", "gold");
            case "diamond" -> Tr.s("screen.dynamicvillages.mine.ore.diamond", "diamond");
            default -> ore;
        };
    }

    private static String sideValue(int length) {
        return length == 0 ? Tr.s("screen.dynamicvillages.mine.none", "None")
                : length == 1 ? Tr.s("screen.dynamicvillages.mine.one_block", "1 block") : Tr.s("screen.dynamicvillages.mine.blocks", "%s blocks", length);
    }

    private static String mainValue(int length) {
        return length >= MineShaftPlan.MAX_MAIN_LENGTH ? Tr.s("screen.dynamicvillages.mine.all_the_way", "All the way") : Tr.s("screen.dynamicvillages.mine.blocks", "%s blocks", length);
    }

    /** The server's last refusal, or else, for a player who may only look, who may change this mine. */
    private String shownMessage() {
        if (!menu.message().isEmpty() || menu.rights().mayChange()) return menu.message();
        return Tr.s("screen.dynamicvillages.mine.claim_look_only", "Look only: %s has not let you change this mine.", menu.rights().ownerName());
    }

    // =========================================================================
    // Settings
    // =========================================================================

    private MineSettings settings() { return mine().settings(); }

    /** Changes the settings as they are now, not as they were drawn: two clicks can come before the next frame. */
    private void change(UnaryOperator<MineSettings> how) {
        if (!menu.rights().mayChange()) return;
        MineSettings clamped = how.apply(settings()).clamped();
        if (clamped.equals(settings().clamped())) return;
        menu.showSettings(clamped);
        PacketDistributor.sendToServer(new MineRoomPayloads.SetSettings(menu.frameId(), clamped));
    }

    private void followVillage(boolean follow) {
        // "This mine only" starts from the village's number.
        int sides = mine().villageSides();
        change(now -> now.sidesFollowVillage() == follow ? now
                : follow ? new MineSettings(true, now.left(), now.right(), now.mainLength(), now.paused())
                : new MineSettings(false, sides, sides, now.mainLength(), now.paused()));
    }

    /** The Mayor's number is the most a mine's own sides get (MineSettings.resolve). */
    private int mostSides() { return Math.min(MinerSettingsSchema.MAX_SIDE_BRANCH_DISTANCE, mine().villageSides()); }

    /** The button that makes the side tunnels longer or shorter; null while it cannot. A stored number above the Mayor's is held down to it. */
    @Nullable private Runnable sides(boolean left, int by) {
        int shown = Math.min(left ? settings().left() : settings().right(), mostSides());
        if (!menu.rights().mayChange() || shown + by < 0 || shown + by > mostSides()) return null;
        return () -> change(now -> {
            int next = Math.max(0, Math.min(mostSides(), Math.min(left ? now.left() : now.right(), mostSides()) + by));
            return new MineSettings(false, left ? next : now.left(), left ? now.right() : next, now.mainLength(), now.paused());
        });
    }

    @Nullable private Runnable main(int by) {
        int next = settings().mainLength() + by;
        if (!menu.rights().mayChange() || next < MineSettings.MAIN_STEP || next > MineShaftPlan.MAX_MAIN_LENGTH) return null;
        return () -> change(now -> new MineSettings(now.sidesFollowVillage(), now.left(), now.right(), now.mainLength() + by, now.paused()));
    }

    // =========================================================================
    // Tips
    // =========================================================================

    @Override List<Tip> tips() {
        Snapshot mine = mine();
        List<Tip> tips = new ArrayList<>();
        if (!mine.valid()) {
            tips.add(new Tip(true, token(), Tr.s("screen.dynamicvillages.mine.status.invalid", "Not a working mine right now"),
                    Tr.s("screen.dynamicvillages.mine.tips.invalid.how", "Something at the entrance has changed. Clear the way in, then right-click the token again."), List.of()));
            return tips;
        }
        if (settings().paused()) {
            tips.add(new Tip(false, Items.BARRIER, Tr.s("screen.dynamicvillages.mine.tips.paused", "This mine is paused"),
                    Tr.s("screen.dynamicvillages.mine.tips.paused.how", "Nobody digs or regrows it until you click Resume under Tunnels."), List.of()));
        } else if (mine.workedOut()) {
            tips.add(new Tip(false, Items.IRON_PICKAXE, Tr.s("screen.dynamicvillages.mine.tips.worked_out", "Nothing is left to dig"),
                    Tr.s("screen.dynamicvillages.mine.tips.worked_out.how", "A druid grows the rock back. Longer tunnels or a mine at another depth give miners more to do."), List.of()));
        } else if (mine.holder().isEmpty() && mine.loaded() && mine.workers().isEmpty()) {
            tips.add(new Tip(false, jobToken(), Tr.s("screen.dynamicvillages.mine.status.free", "No miner here now"),
                    Tr.s("screen.dynamicvillages.mine.tips.free.how", "Give a Miner Token to a villager without a job. One who rests or works in another mine comes when it is free."), List.of()));
        }
        MineSettings.Shape shape = settings().resolve(mine.villageSides());
        if (shape.left() == 0 && shape.right() == 0) {
            tips.add(new Tip(false, Items.STONE, Tr.s("screen.dynamicvillages.mine.tips.no_sides", "No side tunnels"),
                    Tr.s("screen.dynamicvillages.mine.tips.no_sides.how", "Miners dig only the main tunnel. Side tunnels reach much more ore."), List.of()));
        }
        MineRoomMenu.Tunnel tunnel = mine.tunnel();
        if (tunnel.known() && tunnel.stop() != null) {
            List<BlockPos> ends = mine.ends().stream().filter(end -> !end.branch()).map(MineShaftPlan.End::at).toList();
            tips.add(switch (tunnel.stop()) {
                case BORDER -> new Tip(false, Items.OAK_FENCE, Tr.s("screen.dynamicvillages.mine.tips.border", "The village border stops the main tunnel"),
                        Tr.s("screen.dynamicvillages.mine.tips.border.how", "It ends after %s blocks. It goes on when the village grows.", tunnel.main()), ends);
                case NEXT_MINE -> new Tip(false, token(), Tr.s("screen.dynamicvillages.mine.tips.next_mine", "Another mine stops the main tunnel"),
                        Tr.s("screen.dynamicvillages.mine.tips.next_mine.how", "It ends after %s blocks: the rock behind is closer to that mine. Mines further apart get longer tunnels.", tunnel.main()), ends);
                case DIG_SITE -> new Tip(false, ModItems.DIG_SITE.get(), Tr.s("screen.dynamicvillages.mine.tips.dig_site", "A Dig Site stops the main tunnel"),
                        Tr.s("screen.dynamicvillages.mine.tips.dig_site.how", "It ends after %s blocks. Mines stay out from under a pit.", tunnel.main()), ends);
            });
        }
        return tips;
    }

    // =========================================================================
    // The panel
    // =========================================================================

    @Override List<Tab> tabs(List<Tip> tips) {
        return List.of(new Tab(Items.IRON_PICKAXE, Tr.s("screen.dynamicvillages.mine.tab.tunnels", "Tunnels"), null),
                new Tab(Items.BELL, Tr.s("screen.dynamicvillages.tavern.tab.tips", "Tips"), tips.isEmpty() ? null : tips.size() + ""),
                new Tab(jobToken(), Tr.s("screen.dynamicvillages.mine.tab.miners", "Miners"), null));
    }

    @Override void renderStatus(GuiGraphics graphics, int x, int y, int width) {
        Snapshot mine = mine();
        tokenCard(graphics, statusLine(mine), statusColor(mine),
                mine.loaded() ? Tr.s("screen.dynamicvillages.mine.dug", "Dug %1$s of %2$s", mine.dug().size(), mine.planCells()) : Tr.s("screen.dynamicvillages.mine.far", "Too far away to see"),
                mine.loaded() ? StorageUi.ACCENT : StorageUi.MUTED, mine.loaded() ? "" : oreNames(mine), statusWords(mine), x, y, width);
        if (mine.loaded()) WorkRoomLook.bar(graphics, x + 41, y + 26, width - 42, mine.dug().size() / (double) Math.max(1, mine.planCells()), StorageUi.ACCENT);
    }

    @Override int footHeight(int tab) {
        if (tab != TAB_TUNNELS) return 0;
        return BIG_BUTTON_H + 5 + (shownMessage().isEmpty() ? 0 : messageHeight() + 4);
    }

    private int messageHeight() { return font.split(Component.literal(shownMessage()), SIDE_W - 14).size() * LINE; }

    /** Pause stays in place under the settings, with the last refusal over it. */
    @Override void renderFoot(GuiGraphics graphics, int tab, int x, int y, int width, int mouseX, int mouseY) {
        graphics.fill(x, y, x + width, y + 1, StorageUi.PANEL_BORDER);
        if (!shownMessage().isEmpty()) y = drawNote(graphics, shownMessage(), x + 2, y + 4, width - 4, StorageUi.DENIED);
        boolean paused = settings().paused();
        String label = paused ? Tr.s("screen.dynamicvillages.mine.resume", "Resume this mine") : Tr.s("screen.dynamicvillages.mine.pause", "Pause this mine");
        List<Component> words = paused ? Tr.lines("screen.dynamicvillages.mine.resume.tip", "Let miners and druids work this mine again.")
                : Tr.lines("screen.dynamicvillages.mine.pause.tip",
                        "Stop all work in this mine.\nMiners walk out and go to another mine,\nand druids stop regrowing it.\nNothing is mined here while you are away.");
        plainButton(graphics, label, menu.rights().mayChange(), x, y + 4, width, mouseX, mouseY,
                () -> change(now -> new MineSettings(now.sidesFollowVillage(), now.left(), now.right(), now.mainLength(), !paused)), words);
    }

    @Override int renderPage(GuiGraphics graphics, int tab, List<Tip> tips, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        return switch (tab) {
            case TAB_TUNNELS -> renderTunnels(graphics, x, y, width, mouseX, hoverY);
            case TAB_TIPS -> tips.isEmpty() ? drawNote(graphics, Tr.s("screen.dynamicvillages.mine.tips.none", "Nothing is in the way. The mine works as it should."), x + 1, y, width - 2, StorageUi.MUTED)
                    : renderTips(graphics, tips, x, y, width);
            default -> renderMiners(graphics, x, y, width, mouseX, mouseY);
        };
    }

    private int renderTunnels(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        Snapshot mine = mine();
        MineSettings settings = settings();
        y = heading(graphics, Tr.s("screen.dynamicvillages.mine.side_tunnels", "Side tunnels"), "", Tr.lines("screen.dynamicvillages.mine.side_tunnels.tip",
                "Short tunnels off the main tunnel, one every\n3 blocks, to the left and to the right.\nLonger side tunnels reach more ore."), x, y, width);
        y = choice(graphics, Tr.s("screen.dynamicvillages.mine.mayor_length", "Mayor's length: %s", sideValue(mine.villageSides())), settings.sidesFollowVillage(),
                () -> followVillage(true), Tr.lines("screen.dynamicvillages.mine.mayor_length.tip",
                        "Use the side tunnel length set at the Mayor\n(Settings, Professions, Miner).\nChange it there and this mine changes too."), x, y, width, mouseX, mouseY);
        y = choice(graphics, Tr.s("screen.dynamicvillages.mine.own_length", "Own length for this mine"), !settings.sidesFollowVillage(),
                () -> followVillage(false), Tr.lines("screen.dynamicvillages.mine.own_length.tip",
                        "Give this mine shorter side tunnels of its own,\nup to the Mayor's length. Left and right are\nas you look into the rock from the token."), x, y, width, mouseX, mouseY);
        if (!settings.sidesFollowVillage()) {
            String limit = sideValue(mostSides());
            y = stepRow(graphics, Tr.s("screen.dynamicvillages.mine.left", "Left side"), sideValue(Math.min(settings.left(), mostSides())), sides(true, -1), sides(true, 1),
                    Tr.lines("screen.dynamicvillages.mine.left.tip",
                            "How long the side tunnels on the left get,\nup to the Mayor's length (%s).\nMaking it shorter never fills tunnels\nalready dug.", limit), x, y, width, mouseX, mouseY);
            y = stepRow(graphics, Tr.s("screen.dynamicvillages.mine.right", "Right side"), sideValue(Math.min(settings.right(), mostSides())), sides(false, -1), sides(false, 1),
                    Tr.lines("screen.dynamicvillages.mine.right.tip",
                            "How long the side tunnels on the right get,\nup to the Mayor's length (%s).\nMaking it shorter never fills tunnels\nalready dug.", limit), x, y, width, mouseX, mouseY);
        }
        y = heading(graphics, Tr.s("screen.dynamicvillages.mine.main_tunnel", "Main tunnel"), "",
                Tr.lines("screen.dynamicvillages.mine.main_tunnel.tip", "The straight tunnel miners dig\nfrom the token into the rock."), x, y + 4, width);
        y = stepRow(graphics, Tr.s("screen.dynamicvillages.mine.length", "How far in"), mainValue(settings.mainLength()), main(-MineSettings.MAIN_STEP), main(MineSettings.MAIN_STEP),
                Tr.lines("screen.dynamicvillages.mine.main.tip",
                        "How far the main tunnel goes into the rock,\nup to 96 blocks (All the way). It stops sooner\nat the village border or a nearer mine's rock.\nMaking it shorter never fills it in."), x, y, width, mouseX, mouseY);

        MineRoomMenu.Tunnel tunnel = mine.tunnel();
        if (!tunnel.known()) return y;
        int top = y = y + 4;
        y = heading(graphics, Tr.s("screen.dynamicvillages.mine.really", "How far they really go"), x, y);
        for (String line : reality(tunnel)) y = drawNote(graphics, line, x + 2, y, width - 4, StorageUi.MUTED) + 1;
        hit(x, top, width, y - top, null, Tr.lines("screen.dynamicvillages.mine.tunnels_now.tip",
                "How far the tunnels really go.\nThe settings above are the most they go: the village\nborder or a nearer mine's rock can stop them sooner."),
                mine.ends().stream().map(MineShaftPlan.End::at).toList());
        return y;
    }

    /** How the tunnels run in this rock, and what cuts them short. */
    private static List<String> reality(MineRoomMenu.Tunnel tunnel) {
        List<String> lines = new ArrayList<>();
        int main = tunnel.main();
        lines.add(tunnel.stop() == null ? Tr.s("screen.dynamicvillages.mine.real.main", "Main tunnel: %s blocks", main) : switch (tunnel.stop()) {
            case BORDER -> Tr.s("screen.dynamicvillages.mine.real.main_border", "Main tunnel: %s blocks, to the village border", main);
            case NEXT_MINE -> Tr.s("screen.dynamicvillages.mine.real.main_next_mine", "Main tunnel: %s blocks, to the next mine", main);
            case DIG_SITE -> Tr.s("screen.dynamicvillages.mine.real.main_dig_site", "Main tunnel: %s blocks, to a Dig Site", main);
        });
        lines.add(tunnel.left() == 1 && tunnel.right() == 1 ? Tr.s("screen.dynamicvillages.mine.real.sides_one", "Side tunnels: 1 block each side")
                : tunnel.left() == tunnel.right() ? Tr.s("screen.dynamicvillages.mine.real.sides", "Side tunnels: %s blocks each side", tunnel.left())
                : Tr.s("screen.dynamicvillages.mine.real.sides_apart", "Side tunnels: %1$s left, %2$s right", tunnel.left(), tunnel.right()));
        if (tunnel.byBorder() > 0) lines.add(Tr.s("screen.dynamicvillages.mine.real.cut_border", "Cut short by the border: %s", tunnel.byBorder()));
        if (tunnel.byMine() > 0) lines.add(Tr.s("screen.dynamicvillages.mine.real.cut_mine", "Cut short by the next mine: %s", tunnel.byMine()));
        if (tunnel.byDig() > 0) lines.add(Tr.s("screen.dynamicvillages.mine.real.cut_dig", "Cut short by a Dig Site: %s", tunnel.byDig()));
        return lines;
    }

    /** One of two that exclude each other. */
    private int choice(GuiGraphics graphics, String label, boolean picked, Runnable action, List<Component> words, int x, int y, int width, int mouseX, int mouseY) {
        boolean live = !picked && menu.rights().mayChange();
        StorageUi.segment(graphics, font, x, y, width, 17, trim(label, width - 6), picked, live && StorageUi.inside(mouseX, mouseY, x, y, width, 17));
        hit(x, y, width, 17, live ? action : null, words, List.of());
        return y + 19;
    }

    private int renderMiners(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        Snapshot mine = mine();
        for (MineRoomMenu.Worker worker : mine.workers()) {
            y = personRow(graphics, worker.entityId(), worker.druid() ? ModItems.DRUID_TOKEN.get() : jobToken(), worker.name(), placeOf(worker),
                    worker.druid() ? DRUID : StorageUi.ACCENT, wordsOf(worker), List.of(targetOf(worker.entityId())), x, y, width, mouseX, mouseY);
        }
        if (!mine.loaded()) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.mine.miners.far", "Too far away to see who is down there."), x + 1, y, width - 2, StorageUi.MUTED);
        } else if (mine.workers().isEmpty()) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.mine.miners.none", "Nobody is down there now."), x + 1, y, width - 2, StorageUi.MUTED);
        }
        boolean there = mine.workers().stream().anyMatch(worker -> worker.name().equals(mine.holder()));
        if (!mine.holder().isEmpty() && !there) {
            y = drawNote(graphics, mine.holderDruid() ? Tr.s("screen.dynamicvillages.mine.status.druid", "Druid %s is regrowing it", mine.holder())
                    : Tr.s("screen.dynamicvillages.mine.miners.holder", "%s works this mine, but is not in it now.", mine.holder()), x + 1, y + 3, width - 2, StorageUi.TEXT);
        }
        return y;
    }
}
