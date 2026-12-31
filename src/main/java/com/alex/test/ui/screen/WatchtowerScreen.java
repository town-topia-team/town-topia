package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.ui.WatchtowerMenu;
import com.alex.test.ui.WatchtowerMenu.Snapshot;
import com.alex.test.village.building.WatchtowerBuilding;
import com.alex.test.village.villagers.archer.TowerTips;
import com.alex.test.village.villagers.archer.TowerTips.Height;
import com.alex.test.village.villagers.archer.WatchtowerReport.People;
import com.alex.test.village.villagers.archer.WatchtowerReport.Problem;
import com.alex.test.village.villagers.archer.WatchtowerReport.Tower;
import com.alex.test.village.villagers.archer.behavior.ArcherRoster.Archer;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.registry.VillagerJobManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One Watchtower, looked at from its token or through the Mayor (12-28), as {@link WorkRoomScreen} shows a room: the
 * platform with the tower under it, down to the ground, and a ruler beside it. No order slips hang here.
 */
public final class WatchtowerScreen extends WorkRoomScreen<WatchtowerMenu> {
    private static final int TAB_TIPS = 1, TAB_ARCHERS = 2;
    /** A tower taller than this is drawn without its foot, or its platform would be too small to see anything on. */
    private static final int SHOWN = 14;
    /** The ruler: its colours, and the room its words need to its left. */
    private static final int RULER = 0xFFB4B4B4, RULER_WORDS = 52;

    public WatchtowerScreen(WatchtowerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    private Tower tower() { return menu.snapshot().tower(); }
    private People people() { return menu.snapshot().people(); }
    private boolean knownHeight() { return tower().height() != Height.UNKNOWN; }

    /** How many blocks of the tower are drawn under the platform. */
    private int depth() {
        return knownHeight() ? Mth.clamp(tower().blocks(), 1, SHOWN) : SHOWN;
    }

    private boolean isCut() { return !knownHeight() || tower().blocks() > SHOWN; }

    // =========================================================================
    // The tower
    // =========================================================================

    @Override Item token() { return ModItems.WATCHTOWER.get(); }
    @Override Item jobToken() { return VillagerJobManager.tokenItem(Profession.ARCHER); }
    @Override String placeName() { return Tr.s("screen.dynamicvillages.tower.key.lookout", "Lookout"); }
    @Override List<Key> keys() {
        return List.of(new Key(USED, placeName()), new Key(BAD, Tr.s("screen.dynamicvillages.tower.key.open", "No railing")));
    }

    @Override void drawWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        WorkRoomLook.stoneWall(graphics, x, y, width, height, headH);
    }

    @Override boolean walled() { return false; }

    @Override Model model() {
        BlockPos bell = tower().bell();
        return new Model(tower().floor(), bell == null ? List.of() : List.of(new Place(bell, null)), Set.of());
    }

    @Override Set<BlockPos> used() { return Set.of(); }

    /** The tile each lookout stands on now, then the edges without a railing. */
    @Override Map<BlockPos, Integer> morePads() {
        Map<BlockPos, Integer> pads = new LinkedHashMap<>();
        for (BlockPos tile : lookouts().keySet()) pads.put(tile, USED);
        for (BlockPos tile : tower().open()) pads.putIfAbsent(tile, BAD);
        return pads;
    }

    private Map<BlockPos, String> lookouts() {
        Map<BlockPos, String> tiles = new LinkedHashMap<>();
        ClientLevel world = Minecraft.getInstance().level;
        if (world == null) return tiles;
        for (Archer one : people().archers()) {
            Entity entity = one.place() == null || !one.inside() ? null : world.getEntity(one.entityId());
            if (entity == null) continue;
            BlockPos at = entity.blockPosition();
            for (BlockPos tile : List.of(at, at.below(), at.above())) {
                if (!tower().floor().contains(tile)) continue;
                tiles.putIfAbsent(tile, one.name());
                break;
            }
        }
        return tiles;
    }

    /** The cells the tower can stand in: under the platform and one block round it, from the ground to a man's height above the floor. */
    private Iterable<BlockPos> cells(int fromY, int toY) {
        BlockPos min = menu.framePos(), max = min;
        for (BlockPos tile : tower().floor()) {
            min = BlockPos.min(min, tile);
            max = BlockPos.max(max, tile);
        }
        return BlockPos.betweenClosed(min.getX() - 1, fromY, min.getZ() - 1, max.getX() + 1, toY, max.getZ() + 1);
    }

    @Override Collection<BlockPos> farBlocks() {
        List<BlockPos> far = new ArrayList<>();
        if (tower().floor().isEmpty()) return far;
        for (BlockPos pos : cells(tower().feetY() - depth() - 1, tower().feetY() + 1)) far.add(pos.immutable());
        return far;
    }

    /** What the platform stands on, as far as it hangs together, and the ground under it. */
    @Override void addOutside(RoomSchematicView view, ClientLevel world, Set<BlockPos> drawn) {
        int feet = tower().feetY(), foot = feet - depth();
        Set<BlockPos> cells = new HashSet<>(), done = new HashSet<>(drawn);
        for (BlockPos pos : cells(foot, feet + 1)) cells.add(pos.immutable());
        // The block under each tile and piece is drawn as its floor.
        for (BlockPos pos : drawn) done.add(pos.below());
        Deque<BlockPos> open = new ArrayDeque<>(done);
        Set<BlockPos> seen = new HashSet<>(done);
        while (!open.isEmpty()) {
            BlockPos from = open.poll();
            for (BlockPos near : BlockPos.betweenClosed(from.offset(-1, -1, -1), from.offset(1, 1, 1))) {
                if (!cells.contains(near) || seen.contains(near)) continue;
                BlockPos pos = near.immutable();
                seen.add(pos);
                BlockState state = world.getBlockState(pos);
                // A tree beside the tower is none of it.
                if (state.isAir() || state.getBlock() instanceof LeavesBlock) continue;
                // Above the railing only what stands on it, as a lantern: a wall there would hide the platform.
                if (pos.getY() > feet && !isSmall(world, pos)) continue;
                addWhole(view, world, pos, done);
                open.add(pos);
            }
        }
        if (!isCut()) for (BlockPos pos : cells(foot - 1, foot - 1)) addWhole(view, world, pos.immutable(), done);
        // The bell's own body is no part of its block model.
        if (tower().bell() != null && world.getBlockEntity(tower().bell()) instanceof BellBlockEntity bell) view.addStandIn(bell.getBlockPos(), bell, bell.getBlockPos());
        addToken(view, world, menu.framePos(), menu.doorPos());
    }

    private static boolean isSmall(ClientLevel world, BlockPos pos) {
        VoxelShape shape = world.getBlockState(pos).getCollisionShape(world, pos);
        return shape.isEmpty() || shape.max(Direction.Axis.Y) < 0.95;
    }

    /** A tower this game does not have: plain walls from the ground up to each tile of its floor. */
    @Override void addMarks(RoomSchematicView view, @Nullable ClientLevel world) {
        if (world != null || !knownHeight()) return;
        int foot = tower().feetY() - depth();
        for (BlockPos tile : tower().floor()) {
            if (tile.getY() - 0.2 <= foot) continue;
            view.addBox(tile.getX(), foot, tile.getZ(), tile.getX() + 1, tile.getY() - 0.2, tile.getZ() + 1, RoomSchematicView.WALL, null, null, 0, true);
        }
    }

    /** The ruler: from the ground to the platform, with the lowest height that is allowed. */
    @Override void renderOver(GuiGraphics graphics, RoomSchematicView view, int left, int top, int right, int bottom) {
        if (!knownHeight() || tower().blocks() < 1) return;
        int ground = tower().feetY() - tower().blocks(), lowest = WatchtowerBuilding.MIN_HEIGHT;
        int from = tower().feetY() - depth(), to = Math.max(tower().feetY(), ground + lowest);
        boolean low = tower().height() == Height.LOW, five = from <= ground + lowest;
        int x = (int) Math.max(left + RULER_WORDS, view.screenLeft() - 6);
        int highY = (int) Math.round(view.screenY(to)), lowY = (int) Math.round(view.screenY(from));
        graphics.fill(x, highY, x + 1, lowY + 1, RULER);
        boolean fine = view.screenY(0) - view.screenY(1) < 4;
        for (int y = from; y <= to; y++) {
            int high = y - ground, at = (int) Math.round(view.screenY(y));
            if (fine && high % 5 != 0 && y != to) continue;
            graphics.fill(x - (high % 5 == 0 ? 5 : 3), at, x, at + 1, high == lowest ? StorageUi.GOLD : RULER);
        }
        // The foot is not drawn: two strokes across the ruler, as on a map.
        if (isCut()) for (int i = 0; i < 2; i++) for (int step = -3; step <= 3; step++) graphics.fill(x + step, lowY - step / 2 - i * 3, x + step + 1, lowY - step / 2 - i * 3 + 1, RULER);
        String blocks = tower().blocks() == 1 ? Tr.s("screen.dynamicvillages.tower.ruler.one", "1 block") : Tr.s("screen.dynamicvillages.tower.ruler", "%s blocks", tower().blocks());
        String least = Tr.s("screen.dynamicvillages.tower.ruler.lowest", "lowest %s", lowest);
        int platformY = (int) Math.round(view.screenY(tower().feetY())), fiveY = (int) Math.round(view.screenY(ground + lowest));
        int blocksY = low ? Math.max(platformY - 4, fiveY + 2) : platformY - 10, leastY = low ? fiveY - 10 : Math.max(fiveY - 4, platformY + 2);
        graphics.drawString(font, blocks, x - 7 - font.width(blocks), blocksY, low ? StorageUi.DENIED : StorageUi.TEXT, true);
        if (five) graphics.drawString(font, least, x - 7 - font.width(least), leastY, StorageUi.GOLD, true);
    }

    @Override List<Component> doorWords() { return Tr.lines("screen.dynamicvillages.tower.view.token", "The watchtower's token"); }

    @Override void describe(@Nullable ClientLevel world) {
        if (tower().bell() != null) tip(tower().bell(), named(world, tower().bell(), Items.BELL), bellTip());
        lookouts().forEach((tile, name) -> tip(tile, List.of(Component.literal(name)), Tr.lines("screen.dynamicvillages.archer.watching", "On watch up here")));
        for (BlockPos tile : tower().open()) tip(tile, openTip());
        describeShared(Map.of(), List.of());
    }

    private static List<Component> bellTip() {
        return Tr.lines("screen.dynamicvillages.tower.bell.tip", "The lookout rings it when raiders\ncome or monsters hurt villagers.");
    }

    private static List<Component> openTip() {
        return Tr.lines("screen.dynamicvillages.tower.open.tip", "Nothing stops a fall here.\nPut a fence beside it.");
    }

    // =========================================================================
    // The archers
    // =========================================================================

    @Override List<Worker> workers() {
        return ArcherWords.busyFirst(people().archers()).map(one -> ArcherWords.worker(one, 0, false)).toList();
    }


    /** The one on watch, or else the one who is to be; null for nobody. */
    @Nullable private Archer lookout() {
        Archer coming = null;
        for (Archer one : people().archers()) {
            if (one.place() == null) continue;
            if (one.inside()) return one;
            coming = one;
        }
        return coming;
    }

    // =========================================================================
    // Tips: what is wrong, then what would help
    // =========================================================================

    @Override List<Tip> tips() {
        Snapshot shown = menu.snapshot();
        List<Tip> tips = new ArrayList<>();
        for (Problem problem : shown.problems()) tips.add(tipOf(problem));
        for (TowerTips.Kind idea : shown.tips()) tips.add(tipOf(idea));
        return tips;
    }

    private Tip tipOf(Problem problem) {
        int lowest = WatchtowerBuilding.MIN_HEIGHT;
        Item icon = switch (problem) {
            case NO_FLOOR, BOXED_IN, TOO_LOW -> Items.STONE_BRICKS;
            case NO_WAY -> Items.LADDER;
            case NO_ARCHER -> jobToken();
            case WATCH_OFF -> Items.COMPARATOR;
        };
        String how = switch (problem) {
            case NO_FLOOR -> Tr.s("screen.dynamicvillages.tower.tip.floor.how", "Hang the token on the platform itself: only floor within %s blocks of it counts.", WatchtowerBuilding.PLATFORM_RADIUS);
            case BOXED_IN -> Tr.s("screen.dynamicvillages.tower.tip.boxed.how", "The buildings all round it are as tall as the tower. Build it higher than they are.");
            case TOO_LOW -> Tr.s("screen.dynamicvillages.tower.tip.low.how", "The platform must be %1$s blocks above the ground around the tower. It is %2$s now.", lowest, tower().blocks());
            case NO_WAY -> Tr.s("screen.dynamicvillages.tower.tip.way.how", "Check the ladder or stairs from the ground to the platform, and the path to the tower.");
            case NO_ARCHER -> Tr.s("screen.dynamicvillages.tower.tip.archer.how", "Give a villager the Archer job. Until then nobody keeps watch here.");
            case WATCH_OFF -> Tr.s("screen.dynamicvillages.tower.tip.off.how", "Open an archer's settings and switch Working and Tower Watch on.");
        };
        return new Tip(true, icon, titleOf(problem), how, List.of());
    }

    private static String titleOf(Problem problem) {
        return switch (problem) {
            case NO_FLOOR -> Tr.s("screen.dynamicvillages.tower.tip.floor", "No platform by the token");
            case BOXED_IN -> Tr.s("screen.dynamicvillages.tower.tip.boxed", "Hidden between buildings");
            case TOO_LOW -> Tr.s("screen.dynamicvillages.tower.tip.low", "Too low for a lookout");
            case NO_WAY -> Tr.s("screen.dynamicvillages.tower.tip.way", "Archers can't get up here");
            case NO_ARCHER -> Tr.s("screen.dynamicvillages.range.tip.archer", "The village has no archer");
            case WATCH_OFF -> Tr.s("screen.dynamicvillages.tower.tip.off", "Tower Watch is switched off");
        };
    }

    private Tip tipOf(TowerTips.Kind idea) {
        return switch (idea) {
            case RAILING -> new Tip(false, Items.OAK_FENCE, tower().open().size() == 1 ? Tr.s("screen.dynamicvillages.tower.idea.railing.one", "1 spot without a railing")
                    : Tr.s("screen.dynamicvillages.tower.idea.railing", "%s spots without a railing", tower().open().size()),
                    Tr.s("screen.dynamicvillages.tower.idea.railing.how", "Red on the platform. The lookout could be knocked off. Put fences there."), tower().open());
            case BELL -> new Tip(false, Items.BELL, Tr.s("screen.dynamicvillages.tower.idea.bell", "Put a bell up here"),
                    Tr.s("screen.dynamicvillages.tower.idea.bell.how", "The lookout rings it when raiders come or monsters hurt villagers."), List.of());
        };
    }

    // =========================================================================
    // The panel
    // =========================================================================

    @Override List<Tab> tabs(List<Tip> tips) {
        return List.of(new Tab(Items.STONE_BRICKS, Tr.s("screen.dynamicvillages.tower.tab.tower", "Tower"), null),
                new Tab(Items.BELL, Tr.s("screen.dynamicvillages.kitchen.tab.tips", "Tips"), tips.isEmpty() ? null : tips.size() + ""),
                new Tab(jobToken(), Tr.s("screen.dynamicvillages.archer.tab", "Archers"), null));
    }

    @Override int renderPage(GuiGraphics graphics, int tab, List<Tip> tips, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        return switch (tab) {
            case TAB_TIPS -> renderTipsPage(graphics, tips, x, y, width);
            case TAB_ARCHERS -> renderArchers(graphics, x, y, width, mouseX, mouseY, hoverY);
            default -> renderTower(graphics, x, y, width, mouseX, hoverY);
        };
    }

    /** Who is on watch, or why nobody can be, and how much farther one sees up there. */
    @Override void renderStatus(GuiGraphics graphics, int x, int y, int width) {
        Snapshot shown = menu.snapshot();
        Archer lookout = lookout();
        Archer idle = people().archers().stream().filter(ArcherWords::isOnBreakHere).findFirst().orElse(null);
        String now;
        int ink;
        if (lookout != null && lookout.inside()) {
            now = Tr.s("screen.dynamicvillages.tower.status.watch", "%s is on watch", lookout.name());
            ink = StorageUi.ACCENT;
        } else if (!shown.problems().isEmpty()) {
            now = titleOf(shown.problems().getFirst());
            ink = StorageUi.DENIED;
        } else if (lookout != null) {
            now = Tr.s("screen.dynamicvillages.tower.status.coming", "%s has this watch", lookout.name());
            ink = StorageUi.ACCENT;
        } else if (idle != null) {
            // Somebody stands up there: "nobody" would look wrong.
            now = Tr.s("screen.dynamicvillages.tower.status.break", "%s has a break", idle.name());
            ink = StorageUi.GOLD;
        } else {
            now = Tr.s("screen.dynamicvillages.tower.status.nobody", "Nobody is on watch now");
            ink = StorageUi.GOLD;
        }
        graphics.drawString(font, trim(now, width), x, y, ink, false);

        int farther = tower().farther(), most = WatchtowerBuilding.MAX_SPOT_BONUS;
        String sees = tower().height() == Height.UNKNOWN ? Tr.s("screen.dynamicvillages.tower.status.unknown", "Height not measured yet")
                : tower().height() == Height.LOW ? Tr.s("screen.dynamicvillages.tower.status.low", "Needs a height of %s blocks", WatchtowerBuilding.MIN_HEIGHT)
                : farther == 1 ? Tr.s("screen.dynamicvillages.tower.status.farther.one", "Sees 1 block farther up here")
                : Tr.s("screen.dynamicvillages.tower.status.farther", "Sees %s blocks farther up here", farther);
        graphics.drawString(font, trim(sees, width), x, y + 11, StorageUi.MUTED, false);

        graphics.renderFakeItem(new ItemStack(Items.SPYGLASS), x - 1, y + 21);
        String share = tower().height() == Height.UNKNOWN ? "?" : Tr.s("screen.dynamicvillages.tower.status.share", "+%1$s of %2$s", farther, most);
        graphics.drawString(font, share, x + width - font.width(share), y + 25, StorageUi.TEXT, false);
        WorkRoomLook.bar(graphics, x + 19, y + 26, width - 19 - font.width(share) - 6, farther / (double) most, StorageUi.ACCENT);
        hit(x, y + 21, width, 16, null, fartherTip(), List.of());
    }

    private static List<Component> fartherTip() {
        return Tr.lines("screen.dynamicvillages.tower.farther.tip", "How much farther the lookout sees\nup here than on the ground.");
    }

    private int renderTower(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        Tower tower = tower();
        if (menu.snapshot().problems().contains(Problem.NO_FLOOR)) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.tower.no_floor", "There is no platform to look at. The Tips say what to check."), x, y + 2, width, StorageUi.MUTED);
        }
        List<BlockPos> bell = tower.bell() == null ? List.of() : List.of(tower.bell());
        String high = tower.height() == Height.UNKNOWN ? "?" : tower.blocks() + "";
        y = thing(graphics, Items.LADDER, Tr.s("screen.dynamicvillages.tower.row.height", "Blocks above the ground"), high, false, tower.height() == Height.LOW,
                Tr.lines("screen.dynamicvillages.tower.row.height.tip", "From the ground around the tower\nup to the platform. At least %s.", WatchtowerBuilding.MIN_HEIGHT), List.of(), x, y, width, mouseX, mouseY);
        y = piece(graphics, Items.BELL, Tr.s("screen.dynamicvillages.tower.row.bell", "Bell for the alarm"), false, bellTip(), bell, x, y, width, mouseX, mouseY);
        y = thing(graphics, Items.SPYGLASS, Tr.s("screen.dynamicvillages.tower.row.farther", "Sees farther by"), tower.height() == Height.UNKNOWN ? "?" : tower.farther() + "", false, false,
                fartherTip(), List.of(), x, y, width, mouseX, mouseY);
        y = count(graphics, Tr.s("screen.dynamicvillages.tower.row.standing", "Room to stand"), tower.standing(), 0, List.of(), x, y + 3, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.tower.row.standing.tip", "Floor up here that an archer\ncan walk to."));
        y = count(graphics, Tr.s("screen.dynamicvillages.tower.row.open", "Edge without a railing"), tower.open().size(), tower.open().isEmpty() ? 0 : BAD, tower.open(), x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.tower.row.open.tip", "Floor beside a drop, with no\nfence to stop a fall."));
        y = drawNote(graphics, Tr.s("screen.dynamicvillages.tower.note", "Every 2 blocks of height add 1 block of sight, up to %s.", WatchtowerBuilding.MAX_SPOT_BONUS),
                x + 1, y + 5, width - 2, StorageUi.MUTED);
        return tower.loaded() ? y : drawNote(graphics, notLoaded(), x + 1, y + 4, width - 2, StorageUi.MUTED);
    }

    private static String notLoaded() {
        return Tr.s("screen.dynamicvillages.kitchen.not_loaded", "This part of the village is not loaded, so this is what the village remembers.");
    }

    private int renderTipsPage(GuiGraphics graphics, List<Tip> tips, int x, int y, int width) {
        y = renderTips(graphics, tips, x, y, width);
        if (!tower().loaded()) return drawNote(graphics, notLoaded(), x, y, width, StorageUi.MUTED);
        return tips.isEmpty() ? drawNote(graphics, Tr.s("screen.dynamicvillages.tower.tips.fine", "All is well. The tower has everything it needs."), x, y, width, StorageUi.ACCENT) : y;
    }

    private int renderArchers(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        y = renderWorkers(graphics, workers(), people().unseen(), Tr.s("screen.dynamicvillages.archer.none", "The village has no archer yet. Give a villager the Archer job."),
                Tr.s("screen.dynamicvillages.archer.unseen", "No archer is near enough to be seen."),
                Tr.lines("screen.dynamicvillages.archer.unseen.tip", "Villagers in parts of the village\nthat are not loaded now."), x, y, width, mouseX, mouseY, hoverY);
        return drawNote(graphics, Tr.s("screen.dynamicvillages.tower.archers.note", "One archer on duty keeps watch on each tower."), x + 1, y + 4, width - 2, StorageUi.MUTED);
    }
}
