package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.ui.ArcheryRangeMenu;
import com.alex.test.ui.ArcheryRangeMenu.Snapshot;
import com.alex.test.village.building.ArcheryRangeBuilding;
import com.alex.test.village.villagers.archer.ArcheryRangeReport.People;
import com.alex.test.village.villagers.archer.ArcheryRangeReport.Problem;
import com.alex.test.village.villagers.archer.ArcheryRangeReport.Room;
import com.alex.test.village.villagers.archer.ArcheryRangeReport.Target;
import com.alex.test.village.villagers.archer.RangeTips;
import com.alex.test.village.villagers.archer.behavior.ArcherRoster.Archer;
import com.alex.test.village.villagers.archer.behavior.ArcherRoster.Doing;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.registry.VillagerJobManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One Archery Range, looked at from its token or through the Mayor (12-28), as {@link WorkRoomScreen} shows a room: a yard
 * with its fence and gate, one in a room with its walls. A strip on the ground leads from each target to where its archer
 * stands. The targets hang above it as slips, by the numbers they have in the yard.
 */
public final class ArcheryRangeScreen extends WorkRoomScreen<ArcheryRangeMenu> {
    private static final int TAB_TIPS = 1, TAB_ARCHERS = 2;
    /** A strip is a row of small squares, so one that runs askew works too: half of one's width, and how far apart they are. */
    private static final double STRIP_HALF = 0.14, STRIP_STEP = 0.2;

    public ArcheryRangeScreen(ArcheryRangeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    private Room room() { return menu.snapshot().room(); }
    private People people() { return menu.snapshot().people(); }

    /** Whether this game has the range's blocks. */
    private boolean seen() {
        return hasPlace(Minecraft.getInstance().level, room().floor());
    }

    // =========================================================================
    // The targets
    // =========================================================================

    /** The number of a target, from 1; 0 when it is none of this range. */
    private int numberOf(@Nullable BlockPos target) {
        List<Target> targets = room().targets();
        for (int i = 0; i < targets.size(); i++) if (targets.get(i).pos().equals(target)) return i + 1;
        return 0;
    }

    /** Who is at which target now. */
    private Map<BlockPos, String> shooters() {
        Map<BlockPos, String> at = new HashMap<>();
        for (Archer one : people().archers()) if (one.place() != null) at.put(one.place(), one.name());
        return at;
    }

    private List<BlockPos> targets(boolean usable) {
        return room().targets().stream().filter(target -> (target.stand() != null) == usable).map(Target::pos).toList();
    }

    /** A target nobody can shoot at, with the bale right under it. */
    private Set<BlockPos> useless() {
        Set<BlockPos> useless = new HashSet<>();
        for (BlockPos pos : targets(false)) {
            useless.add(pos);
            if (room().hay().contains(pos.below())) useless.add(pos.below());
        }
        return useless;
    }

    // =========================================================================
    // The range
    // =========================================================================

    @Override Item token() { return ModItems.ARCHERY_RANGE.get(); }
    @Override Item jobToken() { return VillagerJobManager.tokenItem(Profession.ARCHER); }
    @Override String placeName() { return Tr.s("screen.dynamicvillages.range.key.free", "Free lane"); }
    /** Red comes first and only when something is red: a small window has no room for all three. */
    @Override List<Key> keys() {
        List<Key> keys = new ArrayList<>(super.keys());
        if (room().usable() < room().targets().size()) keys.addFirst(new Key(BAD, Tr.s("screen.dynamicvillages.range.key.bad", "Can't be used")));
        return keys;
    }

    @Override void drawWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        WorkRoomLook.logWall(graphics, x, y, width, height, headH);
    }

    @Override Model model() {
        Room room = room();
        List<Place> places = new ArrayList<>();
        for (Target target : room.targets()) places.add(new Place(target.pos(), target.stand()));
        for (BlockPos table : room.tables()) places.add(new Place(table, null));
        // With something on top of it a bale would be taken for a wall.
        for (BlockPos bale : room.hay()) places.add(new Place(bale, null));
        return new Model(room.floor(), places, useless());
    }

    /** A yard this game does not have gets low walls in place of its fence. */
    @Override boolean walled() { return room().indoor() || !seen(); }

    /** The fence, the gate and the framed token. */
    @Override void addOutside(RoomSchematicView view, ClientLevel world, Set<BlockPos> drawn) {
        if (room().indoor()) return;
        BlockPos gate = menu.doorPos();
        Set<BlockPos> done = new HashSet<>(drawn), pen = new HashSet<>(room().floor());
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
        for (BlockPos post : RanchRoomScreen.fenceCells(world, pen, Set.of(gate, gate.above()), menu.framePos())) {
            addWhole(view, world, post, done);
            if (!pen.contains(post.below())) addWhole(view, world, post.below(), done);
            // A torch or a lantern on the fence.
            BlockPos top = post.above();
            VoxelShape shape = world.getBlockState(top).getCollisionShape(world, top);
            if ((shape.isEmpty() || shape.max(Direction.Axis.Y) < 0.95) && done.add(top)) view.addDraw(world, top, 0, null);
        }
        addToken(view, world, menu.framePos(), gate);
    }

    @Override Collection<BlockPos> farBlocks() {
        List<BlockPos> far = new ArrayList<>(room().hay());
        for (Target target : room().targets()) {
            far.add(target.pos());
            far.add(target.pos().above());
        }
        return far;
    }

    /** Steep enough to see a strip that runs along the front fence: from lower down the top rail hides just that. */
    @Override double startPitch() { return Math.toRadians(42); }

    /** The strips, and the targets' numbers. */
    @Override void addMarks(RoomSchematicView view, @Nullable ClientLevel world) {
        Map<Long, BlockPos> floor = new HashMap<>();
        for (BlockPos tile : room().floor()) floor.merge(column(tile.getX(), tile.getZ()), tile, (a, b) -> a.getY() <= b.getY() ? a : b);
        Set<BlockPos> used = used();
        int number = 0;
        for (Target target : room().targets()) {
            number++;
            view.addBlockBox(target.pos(), 0, 1, target.pos(), number + "");
            if (target.stand() == null) continue;
            int color = used.contains(target.pos()) ? USED : SPOT;
            double x = target.stand().getX() + 0.5, z = target.stand().getZ() + 0.5;
            double dx = target.pos().getX() + 0.5 - x, dz = target.pos().getZ() + 0.5 - z, length = Math.hypot(dx, dz);
            for (double at = 0.4; at < length - 0.5; at += STRIP_STEP) {
                double cx = x + dx * at / length, cz = z + dz * at / length;
                BlockPos tile = floor.get(column((int) Math.floor(cx), (int) Math.floor(cz)));
                if (tile == null) continue;
                double top = standTop(world, tile);
                view.addBox(cx - STRIP_HALF, top + 0.01, cz - STRIP_HALF, cx + STRIP_HALF, top + 0.03, cz + STRIP_HALF, color, target.pos(), null, 0, true);
            }
        }
    }

    private static long column(int x, int z) { return BlockPos.asLong(x, 0, z); }

    @Override List<Component> doorWords() {
        return room().indoor() ? super.doorWords() : Tr.lines("screen.dynamicvillages.range.view.gate", "The gate, with the range's token");
    }

    @Override Set<BlockPos> used() { return shooters().keySet(); }

    @Override void describe(@Nullable ClientLevel world) {
        Map<BlockPos, String> shooters = shooters();
        for (Target target : room().targets()) {
            tip(target.pos(), targetWords(target, shooters.get(target.pos())));
            if (target.stand() == null) continue;
            tip(target.stand(), Tr.lines("screen.dynamicvillages.range.view.stand", "The archer stands here to shoot\nat target %s. Keep it free.", numberOf(target.pos())));
        }
        for (BlockPos table : room().tables()) tip(table, named(world, table, Items.FLETCHING_TABLE), tableTip());
        for (BlockPos bale : room().hay()) tip(bale, named(world, bale, Items.HAY_BLOCK), hayTip());
        describeShared(shooters, List.of());
    }

    private List<Component> targetWords(Target target, @Nullable String shooter) {
        List<Component> words = new ArrayList<>(List.of(Tr.c("screen.dynamicvillages.range.target", "Target %s", numberOf(target.pos()))));
        if (target.stand() == null) {
            words.add(Tr.c("screen.dynamicvillages.range.key.bad", "Can't be used").withColor(StorageUi.DENIED));
            words.addAll(Tr.lines("screen.dynamicvillages.range.bad.tip", "It needs %1$s to %2$s blocks of open\nfloor in front, a clear view and\n2 blocks to the next target.",
                    (int) ArcheryRangeBuilding.MIN_LANE, (int) ArcheryRangeBuilding.MAX_LANE));
        } else if (shooter != null) {
            words.add(Tr.c("screen.dynamicvillages.kitchen.view.used", "In use: %s", shooter).withColor(USED));
        } else {
            words.add(Tr.c("screen.dynamicvillages.kitchen.view.free", "Free now").withColor(StorageUi.MUTED));
        }
        return words;
    }

    private static List<Component> targetsTip() {
        return Tr.lines("screen.dynamicvillages.range.targets.tip", "One archer practises at each.");
    }

    private static List<Component> tableTip() {
        return Tr.lines("screen.dynamicvillages.range.table.tip", "Archers make %1$s arrows at a time\nhere, instead of %2$s.", ArcheryRangeBuilding.ARROWS_PER_FLETCH, 4);
    }

    private static List<Component> hayTip() {
        return Tr.lines("screen.dynamicvillages.range.hay.tip", "Arrows that land in hay never\nbreak. Put it behind the targets.");
    }

    // =========================================================================
    // The archers, and a slip for each target
    // =========================================================================

    @Override List<Worker> workers() {
        return ArcherWords.busyFirst(people().archers()).map(one -> ArcherWords.worker(one, numberOf(one.place()), true)).toList();
    }

    @Override List<Slip> workSlips() {
        Map<BlockPos, String> shooters = shooters();
        List<Slip> slips = new ArrayList<>();
        for (Target target : room().targets()) {
            String shooter = shooters.get(target.pos());
            int top = target.stand() == null ? BAD : shooter != null ? WorkRoomLook.SLIP_NOW : 0;
            slips.add(new Slip(new ItemStack(Items.TARGET), (slips.size() + 1) + "", top, 1, false, targetWords(target, shooter),
                    target.stand() == null ? List.of(target.pos()) : List.of(target.pos(), target.stand())));
        }
        return slips;
    }

    @Override String slipTitle() { return Tr.s("screen.dynamicvillages.range.slips", "Each target"); }

    @Override String noSlips() { return Tr.s("screen.dynamicvillages.range.slips.none", "No targets yet"); }

    // =========================================================================
    // Tips: what is wrong, then what would help
    // =========================================================================

    @Override List<Tip> tips() {
        Snapshot range = menu.snapshot();
        List<Tip> tips = new ArrayList<>();
        for (Problem problem : range.problems()) tips.add(tipOf(problem));
        for (RangeTips.Kind idea : range.tips()) tips.add(tipOf(idea));
        return tips;
    }

    private Tip tipOf(Problem problem) {
        boolean indoor = room().indoor();
        int from = (int) ArcheryRangeBuilding.MIN_LANE, to = (int) ArcheryRangeBuilding.MAX_LANE;
        Item icon = switch (problem) {
            case ROOM, WAY -> indoor ? Items.OAK_DOOR : Items.OAK_FENCE_GATE;
            case NO_TARGET, BLOCKED -> Items.TARGET;
            case NO_ARCHER -> jobToken();
            case ARCHERS_OFF -> Items.COMPARATOR;
        };
        String how = switch (problem) {
            case ROOM -> indoor ? Tr.s("screen.dynamicvillages.kitchen.tip.room.how", "Check the walls, the roof and the door next to the token.")
                    : Tr.s("screen.dynamicvillages.range.tip.yard.how", "Check the fence all the way round and the gate next to the token.");
            case WAY -> indoor ? Tr.s("screen.dynamicvillages.kitchen.tip.way.how", "Clear or repair the path to this door.")
                    : Tr.s("screen.dynamicvillages.range.tip.way.how", "Clear or repair the path to this gate.");
            case NO_TARGET -> Tr.s("screen.dynamicvillages.range.tip.target.how", "Put target blocks inside, each with %1$s to %2$s blocks of open floor in front.", from, to);
            case BLOCKED -> Tr.s("screen.dynamicvillages.range.tip.blocked.how", "Red in the view. A target needs %1$s to %2$s blocks of open floor in front, a clear view, and 2 blocks to the next target.", from, to);
            case NO_ARCHER -> Tr.s("screen.dynamicvillages.range.tip.archer.how", "Give a villager the Archer job. Until then nobody practises here.");
            case ARCHERS_OFF -> Tr.s("screen.dynamicvillages.range.tip.off.how", "Open an archer's settings and switch Working and Practising on.");
        };
        return new Tip(true, icon, titleOf(problem), how, problem == Problem.BLOCKED ? targets(false) : List.of());
    }

    private String titleOf(Problem problem) {
        return switch (problem) {
            case ROOM -> room().indoor() ? Tr.s("screen.dynamicvillages.kitchen.tip.room", "The room is not closed") : Tr.s("screen.dynamicvillages.range.tip.yard", "The fence is not closed");
            case WAY -> Tr.s("screen.dynamicvillages.kitchen.tip.way", "Villagers can't get here");
            case NO_TARGET -> Tr.s("screen.dynamicvillages.range.tip.target", "No targets");
            case BLOCKED -> targets(false).size() == 1 ? Tr.s("screen.dynamicvillages.range.tip.blocked.one", "1 target can't be used")
                    : Tr.s("screen.dynamicvillages.range.tip.blocked", "%s targets can't be used", targets(false).size());
            case NO_ARCHER -> Tr.s("screen.dynamicvillages.range.tip.archer", "The village has no archer");
            case ARCHERS_OFF -> Tr.s("screen.dynamicvillages.range.tip.off", "Practising is switched off");
        };
    }

    private static Tip tipOf(RangeTips.Kind idea) {
        return switch (idea) {
            case TABLE -> new Tip(false, Items.FLETCHING_TABLE, Tr.s("screen.dynamicvillages.range.idea.table", "Add a fletching table"),
                    Tr.s("screen.dynamicvillages.range.idea.table.how", "Archers make %1$s arrows at a time at one, not %2$s.", ArcheryRangeBuilding.ARROWS_PER_FLETCH, 4), List.of());
            case HAY -> new Tip(false, Items.HAY_BLOCK, Tr.s("screen.dynamicvillages.range.idea.hay", "Hay behind the targets"),
                    Tr.s("screen.dynamicvillages.range.idea.hay.how", "Arrows that miss can break. Those that land in hay never do."), List.of());
            case TARGET -> new Tip(false, Items.TARGET, Tr.s("screen.dynamicvillages.range.idea.target", "More targets"),
                    Tr.s("screen.dynamicvillages.range.idea.target.how", "There are more archers than targets, so some have to wait for their turn."), List.of());
        };
    }

    // =========================================================================
    // The panel
    // =========================================================================

    @Override List<Tab> tabs(List<Tip> tips) {
        return List.of(new Tab(Items.TARGET, Tr.s("screen.dynamicvillages.range.tab.range", "Range"), null),
                new Tab(Items.BELL, Tr.s("screen.dynamicvillages.kitchen.tab.tips", "Tips"), tips.isEmpty() ? null : tips.size() + ""),
                new Tab(jobToken(), Tr.s("screen.dynamicvillages.archer.tab", "Archers"), null));
    }

    @Override int renderPage(GuiGraphics graphics, int tab, List<Tip> tips, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        return switch (tab) {
            case TAB_TIPS -> renderTipsPage(graphics, tips, x, y, width);
            case TAB_ARCHERS -> renderArchers(graphics, x, y, width, mouseX, mouseY, hoverY);
            default -> renderRange(graphics, x, y, width, mouseX, hoverY);
        };
    }

    /** Whether it can be used and how many practise now, what kind of range it is, and how many targets can be used. */
    @Override void renderStatus(GuiGraphics graphics, int x, int y, int width) {
        Snapshot range = menu.snapshot();
        Room room = range.room();
        // One target in a bad corner does not keep the others from being used.
        Problem trouble = range.problems().stream().filter(problem -> problem != Problem.BLOCKED || room.usable() == 0).findFirst().orElse(null);
        int busy = (int) range.people().archers().stream().filter(one -> one.doing() == Doing.PRACTISING).count();
        String now = trouble != null ? titleOf(trouble) : busy == 1 ? Tr.s("screen.dynamicvillages.range.status.one", "1 archer practises now")
                : busy > 1 ? Tr.s("screen.dynamicvillages.range.status.many", "%s archers practise now", busy)
                : range.people().dark() ? Tr.s("screen.dynamicvillages.range.status.dark", "Nobody practises in the dark")
                : Tr.s("screen.dynamicvillages.range.status.ready", "Ready to practise");
        graphics.drawString(font, trim(now, width), x, y, trouble != null ? StorageUi.DENIED : range.people().dark() && busy == 0 ? StorageUi.TEXT : StorageUi.ACCENT, false);

        int archers = (int) range.people().archers().stream().filter(one -> !one.mage()).count();
        String kind = room.indoor()
                ? archers == 1 ? Tr.s("screen.dynamicvillages.range.status.indoor.one", "Indoor range, 1 archer") : Tr.s("screen.dynamicvillages.range.status.indoor", "Indoor range, %s archers", archers)
                : archers == 1 ? Tr.s("screen.dynamicvillages.range.status.open.one", "Open-air range, 1 archer") : Tr.s("screen.dynamicvillages.range.status.open", "Open-air range, %s archers", archers);
        graphics.drawString(font, trim(kind, width), x, y + 11, StorageUi.MUTED, false);

        graphics.renderFakeItem(new ItemStack(Items.TARGET), x - 1, y + 21);
        int all = room.targets().size();
        if (all == 0) {
            graphics.drawString(font, trim(Tr.s("screen.dynamicvillages.range.slips.none", "No targets yet"), width - 19), x + 19, y + 25, StorageUi.MUTED, false);
            return;
        }
        String share = Tr.s("screen.dynamicvillages.range.status.share", "%1$s of %2$s", room.usable(), all);
        graphics.drawString(font, share, x + width - font.width(share), y + 25, StorageUi.TEXT, false);
        WorkRoomLook.bar(graphics, x + 19, y + 26, width - 19 - font.width(share) - 6, room.usable() / (double) all, room.usable() == 0 ? StorageUi.DENIED : StorageUi.ACCENT);
        hit(x, y + 21, width, 16, null, Tr.lines("screen.dynamicvillages.range.card.tip", "Targets archers can shoot at."), targets(true));
    }

    /** What the range has, then its lanes; hovering a line lights its spots up. */
    private int renderRange(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        Room room = room();
        if (menu.snapshot().problems().contains(Problem.ROOM)) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.range.no_yard", "There is no closed yard to look at. The Tips say what to check."), x, y + 2, width, StorageUi.MUTED);
        }
        List<BlockPos> all = room.targets().stream().map(Target::pos).toList(), bad = targets(false);
        y = piece(graphics, Items.TARGET, Tr.s("screen.dynamicvillages.range.row.targets", "Targets"), false, targetsTip(), all, x, y, width, mouseX, mouseY);
        y = piece(graphics, Items.FLETCHING_TABLE, Tr.s("screen.dynamicvillages.range.row.tables", "Fletching tables"), false, tableTip(), room.tables(), x, y, width, mouseX, mouseY);
        if (room.loaded()) y = piece(graphics, Items.HAY_BLOCK, Tr.s("screen.dynamicvillages.range.row.hay", "Hay bales"), false, hayTip(), room.hay(), x, y, width, mouseX, mouseY);
        Set<BlockPos> used = used();
        List<BlockPos> free = lanes(used, false), busy = lanes(used, true);
        y = count(graphics, Tr.s("screen.dynamicvillages.range.row.free", "Free lanes"), free.size() / 2, SPOT, free, x, y + 3, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.range.row.free.tip", "Targets with an open strip of\nfloor and nobody on it now."));
        y = count(graphics, Tr.s("screen.dynamicvillages.range.row.used", "In use now"), busy.size() / 2, USED, busy, x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.range.row.used.tip", "An archer shoots there, fetches\nits arrows or is on the way."));
        if (!bad.isEmpty()) {
            y = count(graphics, Tr.s("screen.dynamicvillages.range.key.bad", "Can't be used"), bad.size(), BAD, bad, x, y, width, mouseX, mouseY,
                    Tr.lines("screen.dynamicvillages.range.bad.tip", "It needs %1$s to %2$s blocks of open\nfloor in front, a clear view and\n2 blocks to the next target.",
                            (int) ArcheryRangeBuilding.MIN_LANE, (int) ArcheryRangeBuilding.MAX_LANE));
        }
        return room.loaded() ? y : drawNote(graphics, notLoaded(), x, y + 4, width, StorageUi.MUTED);
    }

    /** Target and stand of each lane that is {@code busy} or not, so two cells a lane. */
    private List<BlockPos> lanes(Set<BlockPos> used, boolean busy) {
        List<BlockPos> cells = new ArrayList<>();
        for (Target target : room().targets()) {
            if (target.stand() == null || used.contains(target.pos()) != busy) continue;
            cells.add(target.pos());
            cells.add(target.stand());
        }
        return cells;
    }

    private static String notLoaded() {
        return Tr.s("screen.dynamicvillages.kitchen.not_loaded", "This part of the village is not loaded, so this is what the village remembers.");
    }

    private int renderTipsPage(GuiGraphics graphics, List<Tip> tips, int x, int y, int width) {
        y = renderTips(graphics, tips, x, y, width);
        if (!room().loaded()) return drawNote(graphics, notLoaded(), x, y, width, StorageUi.MUTED);
        return tips.isEmpty() ? drawNote(graphics, Tr.s("screen.dynamicvillages.range.tips.fine", "All is well. The range has everything it needs."), x, y, width, StorageUi.ACCENT) : y;
    }

    private int renderArchers(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        y = renderWorkers(graphics, workers(), people().unseen(), Tr.s("screen.dynamicvillages.archer.none", "The village has no archer yet. Give a villager the Archer job."),
                Tr.s("screen.dynamicvillages.archer.unseen", "No archer is near enough to be seen."),
                Tr.lines("screen.dynamicvillages.archer.unseen.tip", "Villagers in parts of the village\nthat are not loaded now."), x, y, width, mouseX, mouseY, hoverY);
        return drawNote(graphics, Tr.s("screen.dynamicvillages.range.archers.note", "They practise by day, off duty and in quiet minutes on duty. Mages come here too."), x + 1, y + 4, width - 2, StorageUi.MUTED);
    }
}
