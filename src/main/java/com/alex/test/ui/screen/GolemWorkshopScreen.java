package com.alex.test.ui.screen;

import com.alex.test.client.golem.GolemRider;
import com.alex.test.ModItems;
import com.alex.test.entity.NpcEntity;
import com.alex.test.Tr;
import com.alex.test.network.GolemWorkshopPayloads;
import com.alex.test.network.GolemWorkshopPayloads.Entry;
import com.alex.test.network.GolemWorkshopPayloads.State;
import com.alex.test.network.GolemWorkshopPayloads.Wish;
import com.alex.test.ui.GolemWorkshopMenu;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.chat.RegistrationFailure;
import com.alex.test.village.golem.AncientFinds;
import com.alex.test.village.golem.GolemHelper;
import com.alex.test.village.golem.GolemKind;
import com.alex.test.village.golem.GolemPart;
import com.alex.test.village.golem.GolemProject;
import com.alex.test.village.golem.GolemUpgrade;
import com.alex.test.village.golem.GolemWaker;
import com.alex.test.village.golem.ancient.AncientDig;
import com.alex.test.village.golem.upgrade.GolemFitting;
import com.alex.test.village.golem.upgrade.UpgradeWork;
import com.alex.test.village.golem.workshop.GolemWorkshopReport.Doing;
import com.alex.test.village.golem.workshop.GolemWorkshopReport.Fault;
import com.alex.test.village.golem.workshop.GolemWorkshopReport.Room;
import com.alex.test.village.golem.workshop.GolemWorkshopReport.Sculptor;
import com.alex.test.village.golem.workshop.GolemWorkshopReport.Standing;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.registry.VillagerJobManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One Golem Workshop, looked at from its token or through the Mayor, as {@link WorkRoomScreen} shows a room (12-29; before
 * a plain window with a list). The place with the golems and statues that stand in it; beside it the village's golems with
 * their stories and upgrades, what is wrong or would help, and the next golem.
 */
public final class GolemWorkshopScreen extends WorkRoomScreen<GolemWorkshopMenu> {
    private static final int TAB_GOLEMS = 0, TAB_TIPS = 1;
    /** The nine tiles golems are made on. */
    private static final int PLINTH = 0xFF7FA7C4;
    private static final int FOOT_H = 28, SET_W = 40, FROZEN = 8;
    /** A golem's own page: the line with Back, the golem's picture, a place for an upgrade, Rename beside a wide button. */
    private static final int TOP_H = 27, BACK_W = 50, BIG = 60, PLACE_H = 24, RENAME_W = 50;
    /** The upgrades: a tile of the two rows, and the foot with one button, so low that all of it fits at 480x270. */
    private static final int TILE_H = 20, TILE_GAP = 2, ONE_FOOT_H = 26, FACE_TILE_H = 28;

    /** The golem the window tells about, and whether its own page is open in place of the list. */
    @Nullable private UUID chosen;
    private boolean open;
    /** The first tab shows the golem's upgrades instead of its page. */
    private boolean upgrading;
    /** How far down the list was when a golem was clicked. */
    private int listAt;
    private GolemUpgrade looked = GolemUpgrade.BELL;
    /** Stop has been pressed once. */
    private boolean sure;
    @Nullable private EditBox name;
    private boolean renaming;
    /** What stood in the box before the player touched it. */
    private String nameBefore = "";

    public GolemWorkshopScreen(GolemWorkshopMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    private Room room() { return menu.snapshot().room(); }
    private List<Sculptor> sculptors() { return menu.snapshot().people().sculptors(); }
    private GolemWorkshopPayloads.Show shown() { return menu.snapshot().golems(); }

    /** The golems and statues, without the one that is not begun and the pieces in the ground. */
    private List<Entry> golems() {
        return shown().golems().stream().filter(one -> one.state() != State.NEXT && one.state() != State.PIECES).toList();
    }

    @Nullable private Entry entry(UUID id) {
        for (Entry one : shown().golems()) if (one.id().equals(id)) return one;
        return null;
    }

    @Nullable private Entry entry() { return chosen == null ? null : entry(chosen); }

    private void choose(Entry one) {
        if (one.id().equals(chosen)) return;
        keepName();
        renaming = false;
        chosen = one.id();
        upgrading &= one.woken();
        sure = false;
    }

    /** One that is gone (a statue that woke, a golem that fell) gives way to the first of the list. */
    private void settle() {
        if (entry() != null) return;
        List<Entry> all = golems();
        chosen = all.isEmpty() ? null : all.getFirst().id();
        open = renaming = upgrading = sure = false;
    }

    private void ask(Wish wish, UUID golem, String text) {
        PacketDistributor.sendToServer(new GolemWorkshopPayloads.Ask(menu.frameId(), wish, golem, text));
    }

    // =========================================================================
    // The name
    // =========================================================================

    @Override protected void init() {
        super.init();
        // Also after the window changed its size: what was typed stays.
        String typed = name == null ? "" : name.getValue();
        name = new EditBox(font, 0, 0, 100, 18, Tr.c("screen.dynamicvillages.golem_workshop.name", "Name"));
        name.setMaxLength(50);
        name.setValue(typed);
        name.setHint(Tr.c("screen.dynamicvillages.golem_workshop.name_hint", "Give it a name"));
        name.visible = false;
        addRenderableWidget(name);
    }

    private void rename(Entry one) {
        renaming = true;
        nameBefore = one.name();
        name.setValue(nameBefore);
        name.visible = true;
        setFocused(name);
    }

    /** Kept when the player presses Set or Enter, chooses another golem or leaves the window. */
    private void keepName() {
        if (!renaming || name == null || chosen == null || name.getValue().equals(nameBefore)) return;
        nameBefore = name.getValue();
        ask(Wish.NAME, chosen, nameBefore.strip());
    }

    private void nameDone() {
        keepName();
        renaming = false;
        setFocused(null);
    }

    @Override void leaving() { keepName(); }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        settle();
        // The foot shows it again while it draws.
        name.visible = false;
        super.render(graphics, mouseX, mouseY, partialTick);
        if (getFocused() == name && !name.visible) setFocused(null);
    }

    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // Typing must not close the window (E) or trigger other keys.
        if (getFocused() == name && name.isVisible() && keyCode != GLFW.GLFW_KEY_ESCAPE) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) nameDone();
            else name.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (getFocused() == name && !name.isMouseOver(mouseX, mouseY)) setFocused(null);
        return super.mouseClicked(mouseX, mouseY, button);
    }

    // =========================================================================
    // The workshop
    // =========================================================================

    @Override Item token() { return ModItems.GOLEM_WORKSHOP.get(); }
    @Override Item jobToken() { return VillagerJobManager.tokenItem(Profession.SCULPTOR); }
    @Override String placeName() { return Tr.s("screen.dynamicvillages.golem_workshop.key.sculptor", "Sculptor's place"); }
    @Override List<Key> keys() {
        return List.of(new Key(PLINTH, Tr.s("screen.dynamicvillages.golem_workshop.key.plinth", "Golems are made here")), new Key(SPOT, placeName()));
    }

    @Override void drawWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        RoomWalls.golems(graphics, x, y, width, height, headH);
    }

    @Override boolean walled() { return !room().yard(); }

    @Override Model model() {
        Room room = room();
        List<Place> places = new ArrayList<>();
        if (room.stonecutter() != null) places.add(new Place(room.stonecutter(), room.stand()));
        if (room.anvil() != null) places.add(new Place(room.anvil(), null));
        Set<BlockPos> useless = new HashSet<>();
        if (room.stand() == null && room.stonecutter() != null) useless.add(room.stonecutter());
        if (inTheWay() != null) useless.add(inTheWay());
        return new Model(room.floor(), places, useless);
    }

    /** The block a tip tells to take away or to free, or null. */
    @Nullable private BlockPos inTheWay() {
        Fault fault = room().fault();
        return fault != null && (fault.reason() == RegistrationFailure.GOLEM_PLINTH_BLOCKED || fault.reason() == RegistrationFailure.GOLEM_STONECUTTER_BOXED_IN) ? fault.at() : null;
    }

    @Override Set<BlockPos> used() { return Set.of(); }

    /** The plinth, but not under a statue. */
    @Override Map<BlockPos, Integer> morePads() {
        Set<BlockPos> taken = new HashSet<>(farBlocks());
        Map<BlockPos, Integer> pads = new LinkedHashMap<>();
        for (BlockPos tile : room().plinth()) if (!taken.contains(tile)) pads.put(tile, PLINTH);
        return pads;
    }

    @Override Collection<BlockPos> farBlocks() {
        return room().statues().stream().flatMap(one -> one.blocks().stream()).toList();
    }

    /** The statues, block by block; for a yard also the post with its token. */
    @Override void addOutside(RoomSchematicView view, ClientLevel world, Set<BlockPos> drawn) {
        for (Standing statue : room().statues()) {
            for (BlockPos pos : statue.blocks()) {
                if (view.addDraw(world, pos, 0, targetOf(statue))) view.addBlockBox(pos, 0, 1, targetOf(statue), null);
            }
        }
        if (walled()) return;
        Set<BlockPos> done = new HashSet<>(drawn);
        BlockPos post = menu.doorPos();
        int ground = room().floor().stream().mapToInt(BlockPos::getY).min().orElse(post.getY());
        for (int y = Math.min(ground - 1, post.getY()); y <= post.getY(); y++) addWhole(view, world, post.atY(y), done);
        addToken(view, world, menu.framePos(), post);
    }

    @Override List<Component> doorWords() {
        return walled() ? super.doorWords() : Tr.lines("screen.dynamicvillages.golem_workshop.view.token", "The workshop's token hangs here");
    }

    /** All blocks of a statue are one thing to point at: its lowest one stands for it. */
    private static BlockPos targetOf(Standing statue) { return statue.blocks().getFirst(); }

    @Nullable private static AbstractGolem bodyOf(Entry one) {
        ClientLevel world = Minecraft.getInstance().level;
        return world != null && one.entity() >= 0 && world.getEntity(one.entity()) instanceof AbstractGolem golem ? golem : null;
    }

    private boolean isHere(Entry one) {
        AbstractGolem body = bodyOf(one);
        if (body == null) return false;
        BlockPos at = body.blockPosition();
        List<BlockPos> floor = room().floor();
        return floor.contains(at) || floor.contains(at.above()) || floor.contains(at.below());
    }

    /** What to light up for a golem: itself or its statue, while it is in the workshop. */
    private List<BlockPos> lightsOf(Entry one) {
        for (Standing statue : room().statues()) if (statue.statue().equals(one.id()) && !statue.blocks().isEmpty()) return List.of(targetOf(statue));
        return isHere(one) ? List.of(targetOf(one.entity())) : List.of();
    }

    @Override Map<Integer, List<Component>> others() {
        Map<Integer, List<Component>> here = new LinkedHashMap<>();
        for (Entry one : golems()) if (isHere(one)) here.put(one.entity(), golemTip(one));
        return here;
    }

    private List<Component> golemTip(Entry one) {
        List<Component> words = new ArrayList<>(List.of(Component.literal(nameOf(one))));
        words.addAll(wrapped(nowOf(one), inkOf(one)));
        words.add(Tr.c("screen.dynamicvillages.golem_workshop.view.click", "Click: its story").withColor(StorageUi.MUTED));
        return words;
    }

    @Override void describe(@Nullable ClientLevel world) {
        Room room = room();
        if (room.stonecutter() != null) {
            tip(room.stonecutter(), named(world, room.stonecutter(), Items.STONECUTTER), room.stand() != null
                    ? Tr.lines("screen.dynamicvillages.golem_workshop.view.cutter", "The Golem Sculptor works here.\nOne Sculptor to a workshop.")
                    : Tr.lines("screen.dynamicvillages.golem_workshop.view.cutter_boxed", "Nobody can stand beside it.\nKeep a floor tile next to it free."));
        }
        if (room.anvil() != null) tip(room.anvil(), named(world, room.anvil(), Items.ANVIL), Tr.lines("screen.dynamicvillages.golem_workshop.view.anvil", "Iron golems are mended faster\nwith an anvil in the workshop."));
        for (BlockPos tile : morePads().keySet()) tip(tile, Tr.lines("screen.dynamicvillages.golem_workshop.view.plinth", "Golems are made here.\nKeep these 9 tiles free, and\n4 blocks of air above them."));
        if (inTheWay() != null) {
            Tip why = tipOf(room.fault());
            List<Component> words = new ArrayList<>(List.of(Component.literal(why.title()).withColor(BAD)));
            words.addAll(wrapped(why.how(), StorageUi.MUTED));
            tip(inTheWay(), words);
        }
        for (Standing statue : room.statues()) {
            Entry one = entry(statue.statue());
            if (one != null && !statue.blocks().isEmpty()) tip(targetOf(statue), golemTip(one));
        }
        describeShared(Map.of(), Tr.lines("screen.dynamicvillages.golem_workshop.view.stand", "The Golem Sculptor stands here"));
    }

    @Override void clicked(@Nullable BlockPos target, boolean shift) {
        if (target == null) return;
        for (Entry one : golems()) {
            if (!lightsOf(one).contains(target)) continue;
            if (tab() != TAB_GOLEMS) openTab(TAB_GOLEMS);
            show(one);
            return;
        }
    }

    /** Opens a golem's own page. */
    private void show(Entry one) {
        if (!open) listAt = scrolled();
        choose(one);
        upgrading = false;
        open = true;
        scrollTo(0);
    }

    private void backToList() {
        nameDone();
        open = false;
        scrollTo(listAt);
    }

    // =========================================================================
    // The Sculptors
    // =========================================================================

    @Override List<Worker> workers() {
        return sculptors().stream().map(this::worker).toList();
    }

    private Worker worker(Sculptor one) {
        boolean works = isAtWork(one);
        List<Component> words = new ArrayList<>(List.of(Component.literal(one.name())));
        boolean idle = one.doing() == Doing.BREAK || one.doing() == Doing.WORKING;
        words.add(Component.literal(doing(one)).withColor(works ? USED : idle ? WorkReasonText.colour(one.reason()) : StorageUi.MUTED));
        if (one.elsewhere()) words.addAll(Tr.lines("screen.dynamicvillages.golem_workshop.sculptor.elsewhere", "In another Golem Workshop"));
        if (one.reason() != WorkReason.NONE && one.doing() != Doing.FAR && one.doing() != Doing.ASLEEP) {
            if (works) words.add(Component.literal(WorkReasonText.title(one.reason(), Profession.SCULPTOR)).withColor(WorkReasonText.colour(one.reason())));
            words.addAll(WorkReasonText.fix(one.reason(), Profession.SCULPTOR));
        }
        return new Worker(one.entityId(), one.name(), one.level(), one.inside(), doing(one), one.doing() == Doing.FAR ? StorageUi.MUTED : inkOf(works, one.doing() == Doing.ASLEEP, one.reason()), words, List.of());
    }

    private static boolean isAtWork(Sculptor one) {
        return switch (one.doing()) {
            case MENDING, CARVING, PRACTISING, UPGRADING, WAKING -> true;
            case WORKING -> one.reason() == WorkReason.NONE;
            case ASLEEP, BREAK, FAR -> false;
        };
    }

    private static String doing(Sculptor one) {
        return switch (one.doing()) {
            case MENDING -> Tr.s("screen.dynamicvillages.golem_workshop.sculptor.mending", "Mending a golem");
            case CARVING -> Tr.s("screen.dynamicvillages.golem_workshop.sculptor.carving", "Making a golem");
            case PRACTISING -> Tr.s("screen.dynamicvillages.golem_workshop.sculptor.practising", "Practising");
            case UPGRADING -> Tr.s("screen.dynamicvillages.golem_workshop.sculptor.upgrading", "Working on an upgrade");
            case WAKING -> Tr.s("screen.dynamicvillages.golem_workshop.sculptor.waking", "Waking a golem");
            case ASLEEP -> Tr.s("screen.dynamicvillages.kitchen.cook.asleep", "Asleep");
            case FAR -> Tr.s("screen.dynamicvillages.kitchen.row.unseen", "Too far away to see");
            case WORKING -> one.reason() == WorkReason.NONE ? Tr.s("screen.dynamicvillages.golem_workshop.sculptor.working", "At work") : WorkReasonText.title(one.reason(), Profession.SCULPTOR);
            case BREAK -> one.reason() == WorkReason.NONE ? Tr.s("screen.dynamicvillages.kitchen.cook.break", "Not at work now") : WorkReasonText.title(one.reason(), Profession.SCULPTOR);
        };
    }

    // =========================================================================
    // Tips: what is wrong, then what would help
    // =========================================================================

    @Override List<Tip> tips() {
        List<Tip> tips = new ArrayList<>();
        Room room = room();
        if (room.fault() != null) tips.add(tipOf(room.fault()));
        else if (!room.valid()) tips.add(room.yard()
                ? new Tip(true, Items.OAK_DOOR, Tr.s("screen.dynamicvillages.kitchen.tip.way", "Villagers can't get here"), Tr.s("screen.dynamicvillages.golem_workshop.tip.way_yard.how", "Clear or repair the path to the ground in front of the token."), List.of())
                : new Tip(true, Items.OAK_DOOR, Tr.s("screen.dynamicvillages.golem_workshop.tip.room", "The room can't be used"), Tr.s("screen.dynamicvillages.golem_workshop.tip.room.how", "Check the walls, the roof, the door next to the token and the path to it."), List.of()));
        List<Sculptor> all = sculptors();
        if (all.isEmpty()) tips.add(new Tip(true, jobToken(), Tr.s("screen.dynamicvillages.golem_workshop.tip.sculptor", "No Golem Sculptor"),
                Tr.s("screen.dynamicvillages.golem_workshop.tip.sculptor.how", "Give a villager the Golem Sculptor job. Until then nobody makes or mends golems."), List.of()));
        else if (all.stream().allMatch(one -> one.reason() == WorkReason.WORK_SWITCHED_OFF)) tips.add(new Tip(true, Items.COMPARATOR, Tr.s("screen.dynamicvillages.golem_workshop.tip.off", "The work is switched off"),
                Tr.s("screen.dynamicvillages.golem_workshop.tip.off.how", "Open the Golem Sculptor's settings and switch Working on."), List.of()));
        else if (!shown().mends() && all.stream().noneMatch(one -> one.doing() == Doing.FAR)) {
            for (Entry one : golems()) {
                if (one.state() != State.ALIVE || one.health() >= one.most()) continue;
                tips.add(new Tip(false, Items.COMPARATOR, Tr.s("screen.dynamicvillages.golem_workshop.tip.mending", "Hurt golems are not mended"),
                        Tr.s("screen.dynamicvillages.golem_workshop.tip.mending.how", "Switch mending on in the Golem Sculptor's settings."), lightsOf(one)));
                break;
            }
        }
        for (Entry one : golems()) golemTips(one, tips);
        if (!all.isEmpty() && room.fault() == null && room.anvil() == null) tips.add(new Tip(false, Items.ANVIL, Tr.s("screen.dynamicvillages.golem_workshop.tip.anvil", "An anvil"),
                Tr.s("screen.dynamicvillages.golem_workshop.tip.anvil.how", "Put one in the workshop: iron golems are mended faster."), List.of()));
        tips.sort((a, b) -> Boolean.compare(b.broken(), a.broken()));
        return tips;
    }

    private void golemTips(Entry one, List<Tip> tips) {
        if (one.state() == State.STATUE && one.carved() >= 100 && !isFull(one)) {
            GolemHelper helper = GolemHelper.byNumber(one.helper());
            if (one.waitsHelp() && !livesHere(helper)) tips.add(new Tip(true, tokenOf(helper), Tr.s("screen.dynamicvillages.golem_workshop.tip.helper", "%s waits for its helper", nameOf(one)),
                    Tr.s("screen.dynamicvillages.golem_workshop.tip.helper.how", "No %s lives here. Click the statue in the list and choose somebody else.", nameOf(helper)), lightsOf(one)));
            else if (!one.waitsHelp() && !menu.snapshot().people().waker()) tips.add(new Tip(true, VillagerJobManager.tokenItem(Profession.DRUID), Tr.s("screen.dynamicvillages.golem_workshop.tip.waker", "Nobody can wake the statue"),
                    Tr.s("screen.dynamicvillages.golem_workshop.tip.waker.how", "It is done. Give a villager the Druid or the Mage job, and it comes to life."), lightsOf(one)));
        }
        if (one.state() == State.STATUE && isFull(one)) tips.add(new Tip(false, iconOf(one), Tr.s("screen.dynamicvillages.golem_workshop.tip.full", "Enough golems for now"),
                Tr.s("screen.dynamicvillages.golem_workshop.tip.full.how", "%s waits. A better Golem Sculptor can look after more.", nameOf(one)), lightsOf(one)));
        if (isCopper(one) && one.entity() >= 0 && (one.green() == 2 || one.green() == 3 || one.green() == FROZEN))
            tips.add(new Tip(one.green() == FROZEN, Items.COPPER_BLOCK, nameOf(one), greenOf(one, shown().mends()).getString(), lightsOf(one)));
        GolemWorkshopPayloads.Project project = shown().project();
        if (project.upgrade() >= 0 && project.golem().equals(one.id()) && project.trouble() != 0 && !project.workingNow()) {
            GolemUpgrade upgrade = GolemUpgrade.byNumber(project.upgrade());
            tips.add(new Tip(false, iconOf(upgrade), Tr.s("screen.dynamicvillages.golem_workshop.tip.upgrade", "%s for %s", nameOf(upgrade), nameOf(one)), progress(upgrade), lightsOf(one)));
        }
    }

    private static Tip tipOf(Fault fault) {
        List<BlockPos> at = List.of(fault.at());
        return switch (fault.reason()) {
            case GOLEM_YARD_TOO_FEW -> new Tip(true, Items.STONE, Tr.s("screen.dynamicvillages.golem_workshop.fault.yard", "Not enough open ground"),
                    Tr.s("screen.dynamicvillages.golem_workshop.fault.yard.how", "Villagers can walk on %s blocks in front of the token, and it needs %s. Clear and level the ground.", fault.count(), fault.required()), List.of());
            case GOLEM_YARD_UNREACHABLE -> new Tip(true, Items.OAK_DOOR, Tr.s("screen.dynamicvillages.kitchen.tip.way", "Villagers can't get here"),
                    Tr.s("screen.dynamicvillages.golem_workshop.tip.way_yard.how", "Clear or repair the path to the ground in front of the token."), List.of());
            case GOLEM_PLINTH_BLOCKED -> new Tip(true, Items.BARRIER, Tr.s("screen.dynamicvillages.golem_workshop.fault.blocked", "Something is in the way"),
                    Tr.s("screen.dynamicvillages.golem_workshop.fault.blocked.how", "Take away the block at %s. The 3 by 3 floor needs 4 blocks of air above it.", fault.at().toShortString()), at);
            case GOLEM_PLINTH_HOLE -> new Tip(true, Items.STONE, Tr.s("screen.dynamicvillages.golem_workshop.fault.hole", "A hole in the floor"),
                    Tr.s("screen.dynamicvillages.golem_workshop.fault.hole.how", "Put a whole block back at %s. Golems are made there.", fault.at().toShortString()), List.of());
            case GOLEM_NO_STONECUTTER -> new Tip(true, Items.STONECUTTER, Tr.s("screen.dynamicvillages.golem_workshop.fault.cutter", "No stonecutter"),
                    Tr.s("screen.dynamicvillages.golem_workshop.fault.cutter.how", "Put one inside, beside the 3 by 3 floor where golems are made, but not on it."), List.of());
            case GOLEM_STONECUTTER_BOXED_IN -> new Tip(true, Items.STONECUTTER, Tr.s("screen.dynamicvillages.golem_workshop.fault.boxed", "Nobody reaches the stonecutter"),
                    Tr.s("screen.dynamicvillages.golem_workshop.fault.boxed.how", "Leave a free floor tile right beside it."), at);
            default -> new Tip(true, Items.STONE, Tr.s("screen.dynamicvillages.golem_workshop.fault.plinth", "No place to make golems"),
                    Tr.s("screen.dynamicvillages.golem_workshop.fault.plinth.how", "Leave a flat floor of 3 by 3 whole blocks free, with 4 blocks of air above it."), List.of());
        };
    }

    private int renderTipsPage(GuiGraphics graphics, List<Tip> tips, int x, int y, int width) {
        y = renderTips(graphics, tips, x, y, width);
        List<String> fine = new ArrayList<>();
        Room room = room();
        if (room.valid() && room.fault() == null) fine.add(Tr.s("screen.dynamicvillages.golem_workshop.fine.place", "The workshop has all it needs."));
        if (sculptors().stream().anyMatch(one -> one.doing() != Doing.FAR && one.reason() != WorkReason.WORK_SWITCHED_OFF)) fine.add(Tr.s("screen.dynamicvillages.golem_workshop.fine.sculptor", "The village has a Golem Sculptor."));
        List<Entry> alive = golems().stream().filter(one -> one.state() == State.ALIVE).toList();
        if (!alive.isEmpty() && alive.stream().allMatch(one -> one.health() >= one.most())) fine.add(Tr.s("screen.dynamicvillages.golem_workshop.fine.golems", "No golem needs mending."));
        return renderFine(graphics, fine, x, y, width);
    }

    // =========================================================================
    // The panel
    // =========================================================================

    @Override List<Tab> tabs(List<Tip> tips) {
        return List.of(new Tab(Items.CARVED_PUMPKIN, Tr.s("screen.dynamicvillages.golem_workshop.tab.golems", "Golems"), null),
                new Tab(Items.BELL, Tr.s("screen.dynamicvillages.kitchen.tab.tips", "Tips"), tips.isEmpty() ? null : tips.size() + ""),
                new Tab(jobToken(), Tr.s("screen.dynamicvillages.golem_workshop.tab.sculptor", "Sculptor"), null));
    }

    /** The list and a golem's page need no card: they say it all themselves. */
    @Override boolean hasStatus(int tab) { return tab == TAB_TIPS || tab == TAB_GOLEMS && golems().isEmpty(); }

    private boolean onPage(int tab) { return tab == TAB_GOLEMS && open && !upgrading && entry() != null; }

    private boolean onUpgrades(int tab) { return tab == TAB_GOLEMS && upgrading && entry() != null; }

    @Override int headHeight(int tab) { return onPage(tab) || onUpgrades(tab) ? TOP_H : 0; }

    @Override void renderHead(GuiGraphics graphics, int tab, int x, int y, int width, int mouseX, int mouseY) {
        Entry one = entry();
        if (one == null) return;
        plainButton(graphics, Tr.s("screen.dynamicvillages.golem_workshop.back", "Back"), true, x, y, BACK_W, mouseX, mouseY, upgrading ? this::backToPage : this::backToList,
                upgrading ? List.of(Component.literal(nameOf(one))) : Tr.lines("screen.dynamicvillages.golem_workshop.back.tip", "To all golems of the village"));
        String many = upgrading ? many(one) : "";
        graphics.drawString(font, many, x + width - 4 - font.width(many), y + 7, StorageUi.MUTED, false);
        String shown = trim(nameOf(one), width - BACK_W - 14 - font.width(many));
        graphics.drawString(font, shown, x + BACK_W + 8, y + 7, StorageUi.GOLD, false);
        if (!shown.equals(nameOf(one))) hit(x + BACK_W + 4, y, width - BACK_W - 4, BIG_BUTTON_H, null, wrapped(nameOf(one), StorageUi.TEXT), List.of());
    }

    /** The golem the window tells about, whole; the token while the village has none. */
    @Override void renderStatus(GuiGraphics graphics, int x, int y, int width) {
        Entry one = entry();
        if (one == null) {
            boolean sculptor = !sculptors().isEmpty();
            tokenCard(graphics, Tr.s("screen.dynamicvillages.golem_workshop.status.none", "No golems yet"), StorageUi.TEXT,
                    sculptor ? Tr.s("screen.dynamicvillages.golem_workshop.status.sculptor", "The Sculptor makes them") : Tr.s("screen.dynamicvillages.golem_workshop.tip.sculptor", "No Golem Sculptor"),
                    sculptor ? StorageUi.ACCENT : StorageUi.DENIED, "", wrapped(noneText(), StorageUi.MUTED), x, y, width);
            return;
        }
        picture(graphics, one, x - 2, y - 1, 36, mouseX, mouseY);
        int text = x + 40, space = width - 40;
        graphics.drawString(font, trim(nameOf(one), space), text, y, StorageUi.TEXT, false);
        graphics.drawString(font, trim(shortOf(one), space), text, y + 12, inkOf(one), false);
        String third = !one.friend().isEmpty() ? Tr.s("screen.dynamicvillages.golem_workshop.friend", "Best friend: %s", one.friend()) : one.madeAgo() >= 0 ? wokeUp(one).getString() : "";
        graphics.drawString(font, trim(third, space), text, y + 24, StorageUi.MUTED, false);
        List<Component> words = new ArrayList<>(List.of(Component.literal(nameOf(one))));
        words.addAll(wrapped(nowOf(one), inkOf(one)));
        if (!third.isEmpty()) words.addAll(wrapped(third, StorageUi.MUTED));
        hit(x - 5, y - 5, width + 10, 45, null, words, lightsOf(one));
    }

    private int mouseX, mouseY;

    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        super.renderBg(graphics, partialTick, mouseX, mouseY);
    }

    /** The golem as it is now, from head to foot; its block for a statue or one that is out of sight. */
    private void picture(GuiGraphics graphics, Entry one, int x, int y, int size, int mouseX, int mouseY) {
        WorkRoomLook.face(graphics, x, y, size, size);
        AbstractGolem body = bodyOf(one);
        if (body != null) {
            // The copper golem's rod stands half a block out of its box.
            float over = isCopper(one) ? 0.5F * body.getScale() : 0;
            int scale = Math.max(1, Math.round((size - 6) * body.getScale() / (body.getBbHeight() + over)));
            GolemRider.inAWindow = true;
            try {
                InventoryScreen.renderEntityInInventoryFollowsMouse(graphics, x + 1, y + 1, x + size - 1, y + size - 1, scale, 0.0625F + over / 2, mouseX, mouseY, body);
            } finally {
                GolemRider.inAWindow = false;
            }
            return;
        }
        int times = size >= 50 ? 3 : size >= 34 ? 2 : 1;
        graphics.pose().pushPose();
        graphics.pose().translate(x + size / 2F - 8 * times, y + size / 2F - 8 * times, 0);
        graphics.pose().scale(times, times, 1);
        graphics.renderFakeItem(new ItemStack(iconOf(one)), 0, 0);
        graphics.pose().popPose();
    }

    @Override int renderPage(GuiGraphics graphics, int tab, List<Tip> tips, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        if (tab == TAB_TIPS) return renderTipsPage(graphics, tips, x, y, width);
        if (!shown().mayChange()) y = drawNote(graphics, Tr.s("screen.dynamicvillages.golem_workshop.look_only", "Look only: %s has not let you change anything here.", menu.ownerName()), x + 2, y + 2, width - 4, StorageUi.DENIED) + 3;
        if (tab != TAB_GOLEMS) return renderSculptor(graphics, x, y, width, mouseX, mouseY, hoverY);
        Entry one = entry();
        if (one == null || !open && !upgrading) return renderGolems(graphics, x, y, width, mouseX, mouseY, hoverY);
        return upgrading ? renderUpgrades(graphics, one, x, y, width, mouseX, hoverY) : renderGolem(graphics, one, x, y, width, mouseX, mouseY, hoverY);
    }

    private List<Component> lookOnly() {
        return wrapped(Tr.s("screen.dynamicvillages.golem_workshop.look_only", "Look only: %s has not let you change anything here.", menu.ownerName()), StorageUi.DENIED);
    }

    // ------------------------------------------------------------------------------------------------ the list

    private static String noneText() {
        return Tr.s("screen.dynamicvillages.golem_workshop.none",
                "No golems yet. The Golem Sculptor makes iron ones from 36 iron ingots and a pumpkin, snow ones from snow a Mage conjures, and copper ones from 9 copper ingots and a pumpkin.");
    }

    private int renderGolems(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        List<Entry> all = golems();
        if (all.isEmpty()) return drawNote(graphics, noneText(), x + 2, y + 2, width - 4, StorageUi.MUTED);
        y = heading(graphics, Tr.s("screen.dynamicvillages.golem_workshop.list", "Golems of the village"), all.size() + "", countWords(), x, y + 2, width);
        for (Entry one : all) y = golemRow(graphics, one, x, y, width, mouseX, mouseY, hoverY);
        return y;
    }

    private List<Component> countWords() {
        GolemWorkshopPayloads.Show shown = shown();
        return wrapped(shown.limit() > 0 ? Tr.s("screen.dynamicvillages.golem_workshop.count_all", "Of %s each: %s iron, %s snow, %s copper", shown.limit(), shown.living(), shown.snow(), shown.copper())
                : Tr.s("screen.dynamicvillages.golem_workshop.nobody", "No Golem Sculptor works here"), shown.limit() > 0 ? StorageUi.MUTED : StorageUi.DENIED);
    }

    private int golemRow(GuiGraphics graphics, Entry one, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        if (inSight(y, PERSON_H)) {
            StorageUi.row(graphics, x, y, width, PERSON_H - 2, false, StorageUi.inside(mouseX, hoverY, x, y, width, PERSON_H - 2));
            picture(graphics, one, x + 2, y + 2, HEAD, mouseX, mouseY);
            int text = x + HEAD + 8, space = width - HEAD - 12;
            graphics.drawString(font, trim(nameOf(one), space), text, y + 4, StorageUi.TEXT, false);
            graphics.drawString(font, trim(shortOf(one), space), text, y + 14, inkOf(one), false);
            renderBar(graphics, one, text, y + 24, space, 2);
        }
        List<Component> words = new ArrayList<>(List.of(Component.literal(nameOf(one))));
        words.addAll(wrapped(nowOf(one), inkOf(one)));
        words.add(Tr.c("screen.dynamicvillages.golem_workshop.view.click", "Click: its story").withColor(StorageUi.MUTED));
        hit(x, y, width, PERSON_H - 2, () -> show(one), words, lightsOf(one));
        return y + PERSON_H;
    }

    /** How healthy it is, or how far a statue is carved. */
    private static void renderBar(GuiGraphics graphics, Entry one, int x, int y, int width, int height) {
        if (one.state() != State.ALIVE && one.state() != State.STATUE) return;
        graphics.fill(x, y, x + width, y + height, 0xFF141414);
        graphics.fill(x, y, x + Math.round(width * Math.clamp(shareOf(one), 0F, 1F)), y + height, one.state() == State.STATUE ? 0xFF9A9A9A : healthInk(one));
    }

    private static float shareOf(Entry one) { return one.state() == State.STATUE ? one.carved() / 100F : one.health() / Math.max(1, one.most()); }

    private static int healthInk(Entry one) {
        float share = shareOf(one);
        return share < 0.4F ? StorageUi.DENIED : share < 0.75F ? StorageUi.GOLD : StorageUi.ACCENT;
    }

    /** What is up with it right now, and in which colour. */
    private String nowOf(Entry one) {
        for (Sculptor sculptor : sculptors()) if (one.id().equals(sculptor.mends())) return Tr.s("screen.dynamicvillages.golem_workshop.mended_now", "Mended by %s now", sculptor.name());
        String doing = one.state() == State.ALIVE && !one.homeward() ? doing(one) : null;
        return doing != null ? doing : stateOf(one, isFull(one));
    }

    /** The errand it is on, or null. */
    @javax.annotation.Nullable
    private static String doing(Entry one) {
        return switch (com.alex.test.village.golem.GolemDoing.byNumber(one.doing())) {
            case NOTHING -> null;
            case TOOL -> Tr.s("screen.dynamicvillages.golem_workshop.doing.tool", "Brings somebody a tool or supplies");
            case LUNCH -> Tr.s("screen.dynamicvillages.golem_workshop.doing.lunch", "Brings somebody lunch");
            case COLLECT -> Tr.s("screen.dynamicvillages.golem_workshop.doing.collect", "Fetches goods from a worker");
            case HAUL -> Tr.s("screen.dynamicvillages.golem_workshop.doing.haul", "Carries goods to the storage");
            case BACK -> Tr.s("screen.dynamicvillages.golem_workshop.doing.back", "Puts something back");
            case FIRE -> Tr.s("screen.dynamicvillages.golem_workshop.doing.fire", "Puts out a fire");
            case RESCUE -> Tr.s("screen.dynamicvillages.golem_workshop.doing.rescue", "Carries somebody to safety");
        };
    }

    /** The same in a few words, for a single line. */
    private String shortOf(Entry one) {
        if (one.state() == State.CORE) return one.old() && one.madeAgo() < 0 ? Tr.s("screen.dynamicvillages.golem_workshop.short.unearthed", "Dug up whole") : Tr.s("screen.dynamicvillages.golem_workshop.short.fell", "It fell");
        if (one.state() != State.STATUE) return nowOf(one);
        if (isFull(one)) return Tr.s("screen.dynamicvillages.golem_workshop.tip.full", "Enough golems for now");
        if (one.waitsHelp()) return Tr.s("screen.dynamicvillages.golem_workshop.short.helper", "Waits for the %s", nameOf(GolemHelper.byNumber(one.helper())));
        return one.carved() >= 100 ? Tr.s("screen.dynamicvillages.golem_workshop.short.waker", "Waits for a Druid or Mage") : nowOf(one);
    }

    /** A Sculptor is at it this moment. */
    private boolean isMended(Entry one) { return sculptors().stream().anyMatch(sculptor -> one.id().equals(sculptor.mends())); }

    private int inkOf(Entry one) {
        if (isMended(one) || one.homeward()) return StorageUi.GOLD;
        return switch (one.state()) {
            case ALIVE -> one.green() >= FROZEN ? StorageUi.GOLD : healthInk(one);
            case STATUE -> one.carved() >= 100 ? StorageUi.GOLD : StorageUi.MUTED;
            default -> StorageUi.MUTED;
        };
    }

    /** One golem's own page: its picture with how it is now, its upgrades, then its story; a statue has who helps to make it. */
    private int renderGolem(GuiGraphics graphics, Entry one, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        if (inSight(y, BIG)) picture(graphics, one, x, y, BIG, mouseX, mouseY);
        hit(x, y, BIG, BIG, null, List.of(), lightsOf(one));
        int text = x + BIG + 6, space = width - BIG - 8;
        String state = stateOf(one, isFull(one)), now = nowOf(one);
        int line = drawNote(graphics, now, text, y + 1, space, inkOf(one)) + 1;
        if (!now.equals(state)) line = drawNote(graphics, state, text, line, space, healthInk(one)) + 1;
        if (one.state() == State.ALIVE || one.state() == State.STATUE) {
            renderBar(graphics, one, text, line, space, 3);
            line += 7;
        }
        List<String> told = new ArrayList<>(List.of(now, state));
        if (one.madeAgo() >= 0) told.add(wokeUp(one).getString());
        if (!one.friend().isEmpty()) told.add(Tr.s("screen.dynamicvillages.golem_workshop.friend", "Best friend: %s", one.friend()));
        for (int i = 2; i < told.size(); i++) line = drawNote(graphics, told.get(i), text, line, space, StorageUi.MUTED) + 1;
        y = Math.max(y + BIG, line) + 5;

        if (one.woken()) y = renderPlaces(graphics, one, x, y, width, mouseX, hoverY) + 3;
        for (Component words : story(one, isFull(one), shown().mends())) {
            if (!told.contains(words.getString())) y = drawNote(graphics, words.getString(), x + 2, y, width - 4, StorageUi.MUTED) + 2;
        }
        return canPick(one) ? renderHelpers(graphics, one, x, y + 1, width, mouseX, hoverY) : y;
    }

    /** What it wears, what is being made for it and the free places, two in a row; a click opens the upgrades. */
    private int renderPlaces(GuiGraphics graphics, Entry one, int x, int y, int width, int mouseX, int mouseY) {
        y = heading(graphics, Tr.s("screen.dynamicvillages.golem_workshop.upgrades", "Upgrades"), many(one), List.of(), x, y, width);
        List<GolemUpgrade> all = new ArrayList<>(GolemUpgrade.of(one.upgrades()));
        GolemWorkshopPayloads.Project project = shown().project();
        GolemUpgrade made = project.upgrade() >= 0 && project.golem().equals(one.id()) ? GolemUpgrade.byNumber(project.upgrade()) : null;
        if (made != null) all.add(made);
        while (all.size() < GolemUpgrade.MOST) all.add(null);
        boolean may = shown().mayChange();
        int half = (width - 4) / 2;
        for (int i = 0; i < all.size(); i++) {
            GolemUpgrade upgrade = all.get(i);
            if (upgrade == null) {
                place(graphics, one, null, Items.AIR, may ? Tr.s("screen.dynamicvillages.golem_workshop.place.add", "Add one") : Tr.s("screen.dynamicvillages.golem_workshop.place.free", "Free"), may ? StorageUi.ACCENT : StorageUi.MUTED, Tr.lines("screen.dynamicvillages.golem_workshop.upgrades.tip", "What it can wear, what each\ncosts and who makes it"),
                        x + i % 2 * (half + 4), y, half, mouseX, mouseY);
            } else if (upgrade == made) {
                List<Component> words = new ArrayList<>(List.of(Component.literal(nameOf(upgrade))));
                words.addAll(wrapped(progress(upgrade), project.trouble() == 0 ? StorageUi.MUTED : StorageUi.GOLD));
                place(graphics, one, upgrade, iconOf(upgrade), trim(nameOf(upgrade), half - 28) + "\n" + Tr.s("screen.dynamicvillages.golem_workshop.days_done", "Day %s of %s", Math.min(project.sittings() + 1, upgrade.sittings()), upgrade.sittings()), StorageUi.GOLD, words,
                        x + i % 2 * (half + 4), y, half, mouseX, mouseY);
            } else {
                List<Component> words = new ArrayList<>(List.of(Component.literal(nameOf(upgrade))));
                words.addAll(wrapped(whatFrom(upgrade), StorageUi.MUTED));
                place(graphics, one, upgrade, iconOf(upgrade), nameOf(upgrade), StorageUi.TEXT, words, x + i % 2 * (half + 4), y, half, mouseX, mouseY);
            }
            if (i % 2 == 1 || i == all.size() - 1) y += PLACE_H + 2;
        }
        // Its two places are full, but there is one thing left it can become.
        if (made == null && GolemUpgrade.COLOSSUS.fits(one.upgrades()) && !hasColossus()) {
            place(graphics, one, GolemUpgrade.COLOSSUS, iconOf(GolemUpgrade.COLOSSUS), Tr.s("screen.dynamicvillages.golem_workshop.place.colossus", "Can become a Colossus"), StorageUi.ACCENT, wrapped(whatFrom(GolemUpgrade.COLOSSUS), StorageUi.MUTED), x, y, width, mouseX, mouseY);
            y += PLACE_H + 2;
        }
        return y;
    }

    /** One place for an upgrade: its picture, or a plus while it is free, and one or two lines beside it. */
    private void place(GuiGraphics graphics, Entry one, @Nullable GolemUpgrade upgrade, Item icon, String label, int ink, List<Component> words, int x, int y, int width, int mouseX, int mouseY) {
        StorageUi.row(graphics, x, y, width, PLACE_H, false, StorageUi.inside(mouseX, mouseY, x, y, width, PLACE_H));
        if (icon == Items.AIR) {
            if (shown().mayChange()) {
                graphics.fill(x + 7, y + 11, x + 16, y + 13, ink);
                graphics.fill(x + 11, y + 7, x + 13, y + 16, ink);
            }
        } else graphics.renderFakeItem(new ItemStack(icon), x + 4, y + 4);
        List<FormattedCharSequence> lines = font.split(Component.literal(label), width - 26);
        int shown = Math.min(2, lines.size());
        for (int i = 0; i < shown; i++) graphics.drawString(font, lines.get(i), x + 24, y + PLACE_H / 2 + 1 - shown * LINE / 2 + i * LINE, ink, false);
        hit(x, y, width, PLACE_H, () -> lookAtUpgrades(one, upgrade), words, List.of());
    }

    private static String many(Entry one) { return Tr.s("screen.dynamicvillages.golem_workshop.parts", "%s of %s", GolemUpgrade.parts(one.upgrades()), GolemUpgrade.MOST); }

    // ------------------------------------------------------------------------------------------------ the foot

    @Override int footHeight(int tab) {
        if (onUpgrades(tab)) return isWorkedOn(entry(), looked) || canStill(entry(), looked) ? ONE_FOOT_H : 0;
        return onPage(tab) && shown().mayChange() ? FOOT_H : 0;
    }

    @Override void renderFoot(GuiGraphics graphics, int tab, int x, int y, int width, int mouseX, int mouseY) {
        Entry one = entry();
        if (one == null) return;
        y += 4;
        if (upgrading) {
            renderUpgradeFoot(graphics, one, x, y - 1, width, mouseX, mouseY);
            return;
        }
        if (renaming) {
            name.setX(x + 1);
            name.setY(y + 2);
            name.setWidth(width - SET_W - 6);
            name.visible = true;
            plainButton(graphics, Tr.s("screen.dynamicvillages.golem_workshop.set", "Set"), true, x + width - SET_W, y, SET_W, mouseX, mouseY, this::nameDone, List.of());
            return;
        }
        boolean hurt = canCall(one) && !isMended(one);
        if (hurt) bigButton(graphics, new ItemStack(Items.IRON_INGOT), Tr.s("screen.dynamicvillages.golem_workshop.call", "Call to be mended"), !one.homeward(), x, y, width - RENAME_W - 4, mouseX, mouseY,
                () -> ask(Wish.CALL_HOME, one.id(), ""), one.homeward() ? Tr.lines("screen.dynamicvillages.golem_workshop.homeward", "On its way to be mended.")
                        : Tr.lines("screen.dynamicvillages.golem_workshop.call.tip", "It walks to the workshop, and the\nGolem Sculptor mends it there."));
        int wide = hurt ? RENAME_W : width;
        plainButton(graphics, Tr.s("screen.dynamicvillages.golem_workshop.rename", "Rename"), true, x + width - wide, y, wide, mouseX, mouseY, () -> rename(one), List.of());
    }

    /** {@code first}: the one to tell about, or null for the one in work, else one it can still get. */
    private void lookAtUpgrades(Entry one, @Nullable GolemUpgrade first) {
        nameDone();
        upgrading = true;
        sure = false;
        if (first != null) looked = first;
        else if (shown().project().golem().equals(one.id()) && shown().project().upgrade() >= 0) looked = GolemUpgrade.byNumber(shown().project().upgrade());
        else if (!canStill(one, looked)) for (GolemUpgrade upgrade : GolemUpgrade.values()) if (canStill(one, upgrade)) { looked = upgrade; break; }
        scrollTo(0);
    }

    private void backToPage() {
        upgrading = sure = false;
        scrollTo(0);
    }

    // =========================================================================
    // Who helps
    // =========================================================================

    private boolean canPick(Entry one) {
        return one.state() == State.NEXT || one.state() == State.STATUE && !one.helped() && one.kind() == GolemKind.IRON.ordinal();
    }

    private boolean livesHere(GolemHelper helper) {
        return helper == GolemHelper.NONE || (shown().jobs() & 1 << helper.ordinal()) != 0;
    }

    private Item tokenOf(GolemHelper helper) {
        return switch (helper) {
            case NONE -> Items.BARRIER;
            case BLACKSMITH -> VillagerJobManager.tokenItem(Profession.BLACKSMITH);
            case ENCHANTER -> VillagerJobManager.tokenItem(Profession.ENCHANTER);
            case CLERIC -> VillagerJobManager.tokenItem(Profession.CLERIC);
            case BARD -> VillagerJobManager.tokenItem(Profession.BARD);
        };
    }

    /** Who lends a hand: five faces in a row, the picked one named above and what the golem gets from it below. */
    private int renderHelpers(GuiGraphics graphics, Entry one, int x, int y, int width, int mouseX, int mouseY) {
        GolemHelper picked = GolemHelper.byNumber(one.helper());
        GolemHelper[] all = GolemHelper.values();
        boolean next = one.state() == State.NEXT;
        String label = picked == GolemHelper.NONE ? next ? Tr.s("screen.dynamicvillages.golem_workshop.next.nobody", "Next golem: nobody helps") : Tr.s("screen.dynamicvillages.golem_workshop.helps.nobody", "Nobody helps to make it")
                : next ? Tr.s("screen.dynamicvillages.golem_workshop.next.helper", "Next golem: %s helps", nameOf(picked)) : Tr.s("screen.dynamicvillages.golem_workshop.helps.helper", "%s helps to make it", nameOf(picked));
        y = heading(graphics, label, "", wrapped(Tr.s("screen.dynamicvillages.golem_workshop.next_text", "Another villager can lend a hand with the next golem. The golem takes after them."), StorageUi.MUTED), x, y, width);
        int step = (width + TILE_GAP) / all.length;
        for (int i = 0; i < all.length; i++) {
            GolemHelper helper = all[i];
            boolean lives = livesHere(helper), can = shown().mayChange() && lives && helper != picked;
            int at = x + i * step, wide = i == all.length - 1 ? x + width - at : step - TILE_GAP, face = at + (wide - HEAD) / 2;
            StorageUi.row(graphics, at, y, wide, FACE_TILE_H, helper == picked, can && StorageUi.inside(mouseX, mouseY, at, y, wide, FACE_TILE_H));
            if (inSight(y, FACE_TILE_H)) drawHead(graphics, lives ? faceOf(helper) : -1, tokenOf(helper), face, y + 1, mouseX, mouseY);
            if (!lives) WorkRoomLook.fade(graphics, face + 1, y + 2, HEAD - 2, HEAD - 2, false);
            List<Component> words = new ArrayList<>(List.of(Component.literal(nameOf(helper))));
            words.addAll(wrapped(whatFrom(helper), StorageUi.MUTED));
            if (!lives) words.addAll(wrapped(nobodyIs(helper), StorageUi.DENIED));
            else if (!shown().mayChange()) words.addAll(lookOnly());
            hit(at, y, wide, FACE_TILE_H, can ? () -> ask(Wish.HELPER, one.id(), helper.name()) : null, words, List.of());
        }
        boolean lives = livesHere(picked);
        return drawNote(graphics, lives ? whatFrom(picked) : nobodyIs(picked), x + 2, y + FACE_TILE_H + 3, width - 4, lives ? StorageUi.MUTED : StorageUi.DENIED) + 2;
    }

    private static String nobodyIs(GolemHelper helper) { return Tr.s("screen.dynamicvillages.golem_workshop.no_such_job", "No %s lives here, so nobody would come.", nameOf(helper)); }

    /** Somebody near who has that job, for the picture only; -1 when none is in sight. */
    private int faceOf(GolemHelper helper) {
        Profession job = switch (helper) {
            case NONE -> null;
            case BLACKSMITH -> Profession.BLACKSMITH;
            case ENCHANTER -> Profession.ENCHANTER;
            case CLERIC -> Profession.CLERIC;
            case BARD -> Profession.BARD;
        };
        ClientLevel world = Minecraft.getInstance().level;
        int found = -1;
        if (job == null || world == null) return found;
        // The lowest number, so that it stays the same face.
        for (Entity each : world.entitiesForRendering()) {
            if (each instanceof NpcEntity who && who.getProfession() == job && (found < 0 || who.getId() < found)) found = who.getId();
        }
        return found;
    }

    private static String nameOf(GolemHelper helper) {
        return switch (helper) {
            case NONE -> Tr.s("screen.dynamicvillages.golem_workshop.helper.nobody", "Nobody");
            case BLACKSMITH -> Tr.s("screen.dynamicvillages.golem_workshop.helper.blacksmith", "Blacksmith");
            case ENCHANTER -> Tr.s("screen.dynamicvillages.golem_workshop.helper.enchanter", "Enchanter");
            case CLERIC -> Tr.s("screen.dynamicvillages.golem_workshop.helper.cleric", "Cleric");
            case BARD -> Tr.s("screen.dynamicvillages.golem_workshop.helper.bard", "Bard");
        };
    }

    private static String whatFrom(GolemHelper helper) {
        return switch (helper) {
            case NONE -> Tr.s("screen.dynamicvillages.golem_workshop.gift.nobody", "The Golem Sculptor makes it alone. A plain, good golem.");
            case BLACKSMITH -> Tr.s("screen.dynamicvillages.golem_workshop.gift.blacksmith", "Iron plates: it can take more hits, but walks a little slower.");
            case ENCHANTER -> Tr.s("screen.dynamicvillages.golem_workshop.gift.enchanter", "A rune: its blows push enemies further away.");
            case CLERIC -> Tr.s("screen.dynamicvillages.golem_workshop.gift.cleric", "A blessing: hurt villagers close to it slowly heal.");
            case BARD -> Tr.s("screen.dynamicvillages.golem_workshop.gift.bard", "A tune: it hums on its walks and dances at the tavern.");
        };
    }

    // =========================================================================
    // Sculptor: the one who makes them, how many golems it can look after, who helps with the next, and the old one in the ground
    // =========================================================================

    private int renderSculptor(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        y = renderWorkers(graphics, workers(), 0, Tr.s("screen.dynamicvillages.golem_workshop.tip.sculptor.how", "Give a villager the Golem Sculptor job. Until then nobody makes or mends golems."), "", List.of(), x, y, width, mouseX, mouseY, hoverY);
        GolemWorkshopPayloads.Show shown = shown();
        if (shown.limit() > 0) {
            y = heading(graphics, Tr.s("screen.dynamicvillages.golem_workshop.limit", "Golems it can look after"), x, y);
            kind(graphics, 0, Items.IRON_BLOCK, Tr.s("screen.dynamicvillages.golem_workshop.kind.iron", "Iron golems"), shown.living(), Tr.lines("screen.dynamicvillages.golem_workshop.kind.iron.tip", "Each takes 36 iron ingots\nand a pumpkin."), x, y, width, mouseX, hoverY);
            kind(graphics, 1, Items.SNOW_BLOCK, Tr.s("screen.dynamicvillages.golem_workshop.kind.snow", "Snow golems"), shown.snow(), Tr.lines("screen.dynamicvillages.golem_workshop.kind.snow.tip", "Made of snow that a Mage\nconjures, and a pumpkin."), x, y, width, mouseX, hoverY);
            kind(graphics, 2, Items.COPPER_BLOCK, Tr.s("screen.dynamicvillages.golem_workshop.kind.copper", "Copper golems"), shown.copper(), Tr.lines("screen.dynamicvillages.golem_workshop.kind.copper.tip", "Each takes 9 copper ingots\nand a pumpkin."), x, y, width, mouseX, hoverY);
            y += WorkRoomLook.SLOT + 4;
        }
        Entry next = entry(GolemWorkshopPayloads.NEXT_GOLEM);
        if (next != null) y = renderHelpers(graphics, next, x, y + 1, width, mouseX, hoverY);
        return entry(GolemWorkshopPayloads.OLD_GOLEM) == null ? y : renderPieces(graphics, x, y + 1, width, mouseX, hoverY);
    }

    private void kind(GuiGraphics graphics, int index, Item icon, String label, int have, List<Component> how, int x, int y, int width, int mouseX, int mouseY) {
        List<Component> words = new ArrayList<>(List.of(Component.literal(label), Tr.c("screen.dynamicvillages.golem_workshop.parts", "%s of %s", have, shown().limit())));
        words.addAll(how);
        cell(graphics, index, 3, icon, have + "/" + shown().limit(), false, words, x, y, width, mouseX, mouseY);
    }

    /** One of {@code many} pictures with a number, side by side. */
    private void cell(GuiGraphics graphics, int index, int many, Item icon, String value, boolean bad, List<Component> words, int x, int y, int width, int mouseX, int mouseY) {
        int step = (width + TILE_GAP) / many, at = x + index * step, wide = index == many - 1 ? x + width - at : step - TILE_GAP;
        WorkRoomLook.band(graphics, at, y, wide, WorkRoomLook.SLOT, StorageUi.inside(mouseX, mouseY, at, y, wide, WorkRoomLook.SLOT));
        graphics.renderFakeItem(new ItemStack(icon), at + 2, y + 1);
        graphics.drawString(font, value, at + 22, y + 5, bad ? StorageUi.DENIED : StorageUi.TEXT, false);
        hit(at, y, wide, WorkRoomLook.SLOT, null, words, List.of());
    }

    /** The old golem, as far as the Delvers have dug it up: a place for every piece beside its name. */
    private int renderPieces(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        List<GolemPart> parts = GolemKind.IRON.parts;
        int first = x + width - parts.size() * 21 + 1;
        graphics.drawString(font, trim(Tr.s("screen.dynamicvillages.golem_workshop.old_golem", "Old golem"), first - x - 6), x + 2, y + 6, StorageUi.GOLD, false);
        List<Component> about = new ArrayList<>(List.of(Component.literal(Tr.s("screen.dynamicvillages.golem_workshop.old_golem", "Old golem") + ": " + Tr.s("screen.dynamicvillages.golem_workshop.parts", "%s of %s", AncientFinds.count(shown().pieces()), parts.size()))));
        about.addAll(wrapped(Tr.s("screen.dynamicvillages.golem_workshop.old_golem_text",
                "The Delvers dig up its pieces deep in the Dig Site. When all five are there, the Golem Sculptor puts it together. It needs no iron, and it is one more than the Sculptor can look after."), StorageUi.MUTED));
        hit(x, y, first - x - 1, 20, null, about, List.of());
        for (int i = 0; i < parts.size(); i++) {
            int slot = first + i * 21;
            boolean found = (shown().pieces() & AncientFinds.bit(parts.get(i))) != 0, over = StorageUi.inside(mouseX, mouseY, slot, y, 20, 20);
            StorageUi.row(graphics, slot, y, 20, 20, false, over);
            graphics.renderFakeItem(new ItemStack(parts.get(i).isHead() ? Items.CARVED_PUMPKIN : Items.IRON_BLOCK), slot + 2, y + 2);
            if (!found) WorkRoomLook.fade(graphics, slot + 1, y + 1, WorkRoomLook.SLOT, WorkRoomLook.SLOT, over);
            hit(slot, y, 20, 20, null, List.of(found ? Tr.c("screen.dynamicvillages.golem_workshop.piece_found", "Dug up: %s", AncientDig.nameOf(parts.get(i)))
                    : Tr.c("screen.dynamicvillages.golem_workshop.piece_missing", "Still in the ground: %s", AncientDig.nameOf(parts.get(i)))), List.of());
        }
        return y + 20;
    }

    // =========================================================================
    // Upgrades
    // =========================================================================

    private boolean isWorkedOn(Entry one, GolemUpgrade upgrade) {
        return shown().project().golem().equals(one.id()) && shown().project().upgrade() == upgrade.ordinal();
    }

    /** Whether the button begins this one now. */
    private boolean canBegin(Entry one, GolemUpgrade upgrade) {
        return shown().mayChange() && shown().project().upgrade() < 0 && one.state() != State.CORE && canStill(one, upgrade);
    }

    /** Whether this golem has room for it, whatever else is missing. */
    private boolean canStill(Entry one, GolemUpgrade upgrade) { return upgrade.fits(one.upgrades()) && (upgrade != GolemUpgrade.COLOSSUS || !hasColossus()); }

    /** Whether the first day of work could be done with who lives here and what is in storage; as {@code GolemFitting.trouble} asks. */
    private boolean startsNow(Entry one, GolemUpgrade upgrade) {
        GolemWorkshopPayloads.Means means = shown().means().get(upgrade.ordinal());
        if (one.state() == State.CORE || shown().level() < upgrade.levelFor(one.upgrades()) || means.jobsMissing() != 0) return false;
        boolean again = upgrade == GolemUpgrade.COLOSSUS && one.again();
        List<UpgradeWork.Cost> costs = UpgradeWork.cost(new GolemProject(one.id(), upgrade, again ? upgrade.sittings() : 0, -1), again);
        for (int i = 0; i < costs.size(); i++) if (means.have().get(i) < costs.get(i).amount()) return false;
        return true;
    }

    private boolean hasColossus() {
        return shown().golems().stream().anyMatch(one -> one.state() != State.CORE && one.state() != State.STATUE && (one.upgrades() & GolemUpgrade.COLOSSUS.bit()) != 0);
    }

    /** Seven tiles in two rows, the Colossus, which is more than a part, twice as wide; below them the picked one. */
    private int renderUpgrades(GuiGraphics graphics, Entry one, int x, int y, int width, int mouseX, int mouseY) {
        int step = (width + TILE_GAP) / 4;
        for (GolemUpgrade upgrade : GolemUpgrade.values()) {
            int column = upgrade.ordinal() % 4, tileX = x + column * step, tileY = y + upgrade.ordinal() / 4 * (TILE_H + TILE_GAP);
            boolean last = column == 3 || upgrade == GolemUpgrade.COLOSSUS;
            tile(graphics, one, upgrade, tileX, tileY, last ? x + width - tileX : step - TILE_GAP, mouseX, mouseY);
        }
        return renderDetails(graphics, one, x, y + 2 * (TILE_H + TILE_GAP) + 2, width, mouseX, mouseY);
    }

    /** Framed in green: it wears it; in gold: they work on it; pale: it can't have it. */
    private void tile(GuiGraphics graphics, Entry one, GolemUpgrade upgrade, int x, int y, int width, int mouseX, int mouseY) {
        boolean has = (one.upgrades() & upgrade.bit()) != 0, works = isWorkedOn(one, upgrade), picked = upgrade == looked, can = has || works || canStill(one, upgrade);
        boolean wide = upgrade == GolemUpgrade.COLOSSUS, over = !picked && StorageUi.inside(mouseX, mouseY, x, y, width, TILE_H);
        StorageUi.row(graphics, x, y, width, TILE_H, picked, over);
        if (has || works) graphics.renderOutline(x, y, width, TILE_H, has ? StorageUi.ACCENT : StorageUi.GOLD);
        int iconX = wide ? x + 4 : x + (width - 16) / 2;
        graphics.renderFakeItem(new ItemStack(iconOf(upgrade)), iconX, y + 2);
        if (!can && !picked) WorkRoomLook.fade(graphics, iconX, y + 2, 16, 16, over);
        if (wide) graphics.drawString(font, trim(nameOf(upgrade), width - 28), x + 24, y + 6, picked || can ? StorageUi.TEXT : StorageUi.MUTED, false);
        List<Component> words = new ArrayList<>(List.of(Component.literal(nameOf(upgrade))));
        words.addAll(wrapped(whatFrom(upgrade), StorageUi.MUTED));
        hit(x, y, width, TILE_H, () -> {
            looked = upgrade;
            sure = false;
        }, words, List.of());
    }

    private int renderDetails(GuiGraphics graphics, Entry one, int x, int y, int width, int mouseX, int mouseY) {
        boolean has = (one.upgrades() & looked.bit()) != 0, works = isWorkedOn(one, looked), can = canStill(one, looked);
        int level = looked.levelFor(one.upgrades());
        boolean low = can && shown().level() < level;
        String side = "";
        int ink = StorageUi.MUTED;
        List<Component> words = List.of();
        if (has) {
            side = Tr.s("screen.dynamicvillages.golem_workshop.up.has", "Has it");
            ink = StorageUi.ACCENT;
        } else if (works) {
            side = Tr.s("screen.dynamicvillages.golem_workshop.up.works", "In work");
            ink = StorageUi.GOLD;
        } else if (low) {
            side = Tr.s("screen.dynamicvillages.golem_workshop.up.level", "Needs level %s", level);
            ink = StorageUi.DENIED;
            words = wrapped(Tr.s("screen.dynamicvillages.golem_workshop.needs_level", "Needs a Golem Sculptor of level %s.", level), StorageUi.DENIED);
        } else if (can) {
            boolean again = looked == GolemUpgrade.COLOSSUS && one.again();
            side = again ? Tr.s("screen.dynamicvillages.golem_workshop.up.ceremony", "Ceremony only") : Tr.s("screen.dynamicvillages.golem_workshop.up.days", "%s days", looked.sittings());
            words = wrapped(again ? Tr.s("screen.dynamicvillages.golem_workshop.ceremony_again", "It was one before it fell. Only the ceremony is needed again.")
                    : looked == GolemUpgrade.COLOSSUS ? Tr.s("screen.dynamicvillages.golem_workshop.days_colossus", "Takes %s days, then everybody meets outdoors for the ceremony.", looked.sittings())
                    : Tr.s("screen.dynamicvillages.golem_workshop.days", "Takes %s days, a part of the goods each day.", looked.sittings()), StorageUi.MUTED);
        }
        int sideX = x + width - 2 - font.width(side);
        graphics.drawString(font, trim(nameOf(looked), sideX - x - 8), x + 2, y, StorageUi.GOLD, false);
        graphics.drawString(font, side, sideX, y, ink, false);
        hit(x, y - 1, width, 11, null, words, List.of());
        y = drawNote(graphics, whatFrom(looked), x + 2, y + 11, width - 4, StorageUi.TEXT) + 1;
        if (has) return y;
        if (works) return drawNote(graphics, progress(looked), x + 2, y + 1, width - 4, shown().project().trouble() == 0 ? StorageUi.MUTED : StorageUi.GOLD);
        if (!can) {
            String why = looked != GolemUpgrade.COLOSSUS ? Tr.s("screen.dynamicvillages.golem_workshop.no_room", "A golem can have two upgrades. This one has both.")
                    : hasColossus() ? Tr.s("screen.dynamicvillages.golem_workshop.one_colossus", "This village has its Colossus already.")
                    : Tr.s("screen.dynamicvillages.golem_workshop.grows_from", "Only a golem that wears two upgrades can grow into a Colossus.");
            return drawNote(graphics, why, x + 2, y + 1, width - 4, StorageUi.MUTED);
        }
        return renderNeeds(graphics, one, x, y, width, mouseX, mouseY);
    }

    /** Who has to live here and what it costs in all, the goods as pictures side by side; red is what is missing. */
    private int renderNeeds(GuiGraphics graphics, Entry one, int x, int y, int width, int mouseX, int mouseY) {
        GolemWorkshopPayloads.Means means = shown().means().get(looked.ordinal());
        MutableComponent whom = Component.literal(Tr.s("screen.dynamicvillages.golem_workshop.with_whom", "With:") + " ").withColor(StorageUi.MUTED);
        if (looked == GolemUpgrade.COLOSSUS) {
            whom.append(Tr.c("screen.dynamicvillages.golem_workshop.seven_jobs", "seven other jobs,").withColor((means.jobsMissing() & ~GolemFitting.NO_MAGIC) != 0 ? StorageUi.DENIED : StorageUi.TEXT)).append(" ")
                    .append(Tr.c("screen.dynamicvillages.golem_workshop.with_magic", "one of them a Druid or Mage").withColor((means.jobsMissing() & GolemFitting.NO_MAGIC) != 0 ? StorageUi.DENIED : StorageUi.TEXT));
        }
        List<Profession> jobs = UpgradeWork.jobs(looked);
        for (int i = 0; i < jobs.size(); i++) {
            whom.append(Component.literal(jobs.get(i).shownName() + (i + 1 < jobs.size() ? ", " : "")).withColor((means.jobsMissing() & 1 << i) != 0 ? StorageUi.DENIED : StorageUi.TEXT));
        }
        for (FormattedCharSequence line : font.split(whom, width - 4)) {
            graphics.drawString(font, line, x + 2, y, StorageUi.MUTED, false);
            y += LINE;
        }
        y += 1;
        List<UpgradeWork.Cost> costs = UpgradeWork.whole(looked, one.again());
        for (int i = 0; i < costs.size(); i++) {
            int all = costs.get(i).amount(), have = means.have().get(i);
            Item sample = costs.get(i).sample();
            cell(graphics, i, costs.size(), sample, Math.min(have, all) + "/" + all, have < all, List.of(sample.getDescription(),
                    Tr.c("screen.dynamicvillages.golem_workshop.goods.tip", "The village can spare %s, it takes %s", have, all).withColor(have < all ? StorageUi.DENIED : StorageUi.MUTED)), x, y, width, mouseX, mouseY);
        }
        return y + WorkRoomLook.SLOT;
    }

    private void renderUpgradeFoot(GuiGraphics graphics, Entry one, int x, int y, int width, int mouseX, int mouseY) {
        boolean may = shown().mayChange();
        if (isWorkedOn(one, looked)) {
            plainButton(graphics, sure ? Tr.s("screen.dynamicvillages.golem_workshop.stop_sure", "Yes, stop it") : Tr.s("screen.dynamicvillages.golem_workshop.stop", "Stop the work"), may, x, y, width, mouseX, mouseY,
                    () -> stop(one), may ? Tr.lines("screen.dynamicvillages.golem_workshop.stop.tip", "The goods already used are lost.") : lookOnly());
        } else if (may && shown().project().upgrade() >= 0) {
            plainButton(graphics, Tr.s("screen.dynamicvillages.golem_workshop.begin_busy", "Another one is in work"), false, x, y, width, mouseX, mouseY, () -> { },
                    wrapped(Tr.s("screen.dynamicvillages.golem_workshop.busy", "They work on another upgrade now."), StorageUi.GOLD));
        } else if (canBegin(one, looked) && !startsNow(one, looked)) {
            plainButton(graphics, Tr.s("screen.dynamicvillages.golem_workshop.begin_later", "Make when ready"), true, x, y, width, mouseX, mouseY,
                    () -> ask(Wish.UPGRADE, one.id(), looked.name()), Tr.lines("screen.dynamicvillages.golem_workshop.begin_later.tip", "Something is still missing, see the red.\nThe work waits until the village has it."));
        } else {
            bigButton(graphics, new ItemStack(iconOf(looked)), Tr.s("screen.dynamicvillages.golem_workshop.begin", "Make this"), canBegin(one, looked), x, y, width, mouseX, mouseY,
                    () -> ask(Wish.UPGRADE, one.id(), looked.name()), may ? List.of() : lookOnly());
        }
    }

    /** Asks once more when some of it is done already. */
    private void stop(Entry one) {
        boolean begun = shown().project().sittings() > 0;
        if (sure || !begun) ask(Wish.STOP_UPGRADE, one.id(), "");
        sure = !sure && begun;
    }

    private String progress(GolemUpgrade looked) {
        GolemWorkshopPayloads.Project project = shown().project();
        boolean ceremony = looked == GolemUpgrade.COLOSSUS && project.sittings() >= looked.sittings();
        String done = ceremony ? Tr.s("screen.dynamicvillages.golem_workshop.ceremony_left", "The work is done, the ceremony is left.") + " " : Tr.s("screen.dynamicvillages.golem_workshop.progress", "%s of %s days done.", project.sittings(), looked.sittings()) + " ";
        if (project.workingNow()) return done + Tr.s("screen.dynamicvillages.golem_workshop.working", "They are at it right now.");
        GolemWorkshopPayloads.Means means = shown().means().get(looked.ordinal());
        return done + switch (GolemFitting.Trouble.values()[project.trouble()]) {
            case ROOM -> !ceremony ? Tr.s("screen.dynamicvillages.golem_workshop.waits_plinth", "It waits: the golem has no free place in the workshop. The plinth, the tiles beside it and the way in must be clear.")
                    : Tr.s("screen.dynamicvillages.golem_workshop.waits_room", "It waits: near the workshop is no open, even ground seven blocks wide.");
            case NONE -> ceremony ? Tr.s("screen.dynamicvillages.golem_workshop.next_ceremony", "They meet when eight of them have time, best in the late afternoon.") : Tr.s("screen.dynamicvillages.golem_workshop.next_day", "They go on by day, when everybody has time.");
            case FELL -> Tr.s("screen.dynamicvillages.golem_workshop.waits_fell", "The golem fell. They go on when it is back.");
            case LEVEL -> Tr.s("screen.dynamicvillages.golem_workshop.waits_level", "It waits: the Golem Sculptor has to get better first.");
            case JOB -> {
                List<Profession> jobs = UpgradeWork.jobs(looked);
                String who = "";
                if (looked == GolemUpgrade.COLOSSUS) {
                    int few = means.jobsMissing() & ~GolemFitting.NO_MAGIC;
                    yield few > 0 ? Tr.s("screen.dynamicvillages.golem_workshop.waits_jobs", "It waits: people of %s more jobs have to live here.", few)
                            : Tr.s("screen.dynamicvillages.golem_workshop.waits_magic", "It waits: a Druid or a Mage has to live here.");
                }
                for (int i = 0; i < jobs.size(); i++) if ((means.jobsMissing() & 1 << i) != 0) who += (who.isEmpty() ? "" : ", ") + jobs.get(i).shownName();
                yield Tr.s("screen.dynamicvillages.golem_workshop.waits_job", "It waits for somebody who lives here: %s.", who);
            }
            case GOODS -> {
                String what = "";
                List<UpgradeWork.Cost> costs = UpgradeWork.cost(new GolemProject(project.golem(), looked, project.sittings(), -1), isAgain(project.golem()));
                for (int i = 0; i < costs.size(); i++) if (means.have().get(i) < costs.get(i).amount())
                    what += (what.isEmpty() ? "" : ", ") + costs.get(i).amount() + " " + new ItemStack(costs.get(i).sample()).getHoverName().getString();
                yield what.isEmpty() ? Tr.s("screen.dynamicvillages.golem_workshop.next_day", "They go on by day, when everybody has time.")
                        : Tr.s("screen.dynamicvillages.golem_workshop.waits_goods", "Storage needs for the next day: %s.", what);
            }
        };
    }

    private boolean isAgain(UUID golem) {
        Entry one = entry(golem);
        return one != null && one.again();
    }

    private static Item iconOf(GolemUpgrade upgrade) {
        return switch (upgrade) {
            case BELL -> Items.BELL;
            case SHIELD -> Items.SHIELD;
            case RUNES -> Items.AMETHYST_SHARD;
            case SEAT -> Items.SADDLE;
            case STRIDERS -> Items.IRON_BOOTS;
            case GARDEN -> Items.POPPY;
            case COLOSSUS -> Items.IRON_BLOCK;
        };
    }

    private static String nameOf(GolemUpgrade upgrade) {
        return switch (upgrade) {
            case BELL -> Tr.s("screen.dynamicvillages.golem_workshop.up.bell", "Alarm bell");
            case SHIELD -> Tr.s("screen.dynamicvillages.golem_workshop.up.shield", "Tower shield");
            case RUNES -> Tr.s("screen.dynamicvillages.golem_workshop.up.runes", "Rune fists");
            case SEAT -> Tr.s("screen.dynamicvillages.golem_workshop.up.seat", "Archer's seat");
            case STRIDERS -> Tr.s("screen.dynamicvillages.golem_workshop.up.striders", "Strider legs");
            case GARDEN -> Tr.s("screen.dynamicvillages.golem_workshop.up.garden", "Garden back");
            case COLOSSUS -> Tr.s("screen.dynamicvillages.golem_workshop.up.colossus", "Colossus");
        };
    }

    private static String whatFrom(GolemUpgrade upgrade) {
        return switch (upgrade) {
            case BELL -> Tr.s("screen.dynamicvillages.golem_workshop.does.bell", "Sees raiders from afar and rings: the alarm goes off and raiders glow for a moment.");
            case SHIELD -> Tr.s("screen.dynamicvillages.golem_workshop.does.shield", "Stops arrows from the front, also for those behind it. Bashes enemies away.");
            case RUNES -> Tr.s("screen.dynamicvillages.golem_workshop.does.runes", "Its ground slam sends out a ring that hurts and pushes every enemy around.");
            case SEAT -> Tr.s("screen.dynamicvillages.golem_workshop.does.seat", "In an alarm an Archer climbs on its shoulder and shoots from up there.");
            case STRIDERS -> Tr.s("screen.dynamicvillages.golem_workshop.does.striders", "It walks and charges a fifth faster.");
            case GARDEN -> Tr.s("screen.dynamicvillages.golem_workshop.does.garden", "Crops it passes grow now and then. A Farmer picks something from its back once a day.");
            case COLOSSUS -> Tr.s("screen.dynamicvillages.golem_workshop.does.colossus", "Bigger, twice as tough and hits harder, but slower. One in a village.");
        };
    }

    // =========================================================================
    // One golem in words
    // =========================================================================

    private static Item iconOf(Entry one) { return isSnow(one) ? Items.SNOW_BLOCK : isCopper(one) ? Items.COPPER_BLOCK : Items.IRON_BLOCK; }

    private static boolean isSnow(Entry entry) { return entry.kind() == GolemKind.SNOW.ordinal(); }

    private static boolean isCopper(Entry entry) { return entry.kind() == GolemKind.COPPER.ordinal(); }

    /** The Sculptor looks after as many of its kind as it can already. */
    private boolean isFull(Entry one) {
        return !one.old() && shown().limit() > 0 && (isCopper(one) ? shown().copper() : isSnow(one) ? shown().snow() : shown().living()) >= shown().limit();
    }

    private boolean canCall(Entry one) {
        return shown().mayChange() && one.state() == State.ALIVE && shown().mends() && one.health() < one.most() && one.green() < FROZEN;      // a statue does not come
    }

    private static String nameOf(Entry entry) {
        if (!entry.name().isEmpty()) return entry.name();
        if (entry.state() == State.NEXT) return Tr.s("screen.dynamicvillages.golem_workshop.next", "Next golem");
        if (entry.old()) return Tr.s("screen.dynamicvillages.golem_workshop.old_golem", "Old golem");
        if (isSnow(entry)) return entry.state() == State.STATUE ? Tr.s("screen.dynamicvillages.golem_workshop.snow_statue", "Snow golem statue")
                : Tr.s("screen.dynamicvillages.golem_workshop.snow_golem", "Snow Golem");
        if (isCopper(entry)) return entry.state() == State.STATUE ? Tr.s("screen.dynamicvillages.golem_workshop.copper_statue", "Copper golem statue")
                : Tr.s("screen.dynamicvillages.golem_workshop.copper_golem", "Copper Golem");
        return entry.state() == State.STATUE ? Tr.s("screen.dynamicvillages.golem_workshop.statue", "Golem statue")
                : Tr.s("screen.dynamicvillages.golem_workshop.golem", "Iron Golem");
    }

    /** How green it is, and what the player can do about it. */
    private static Component greenOf(Entry entry, boolean mends) {
        return switch (entry.green()) {
            case 0 -> Tr.c("screen.dynamicvillages.golem_workshop.copper_new", "Bright copper, as new.");
            case 1 -> Tr.c("screen.dynamicvillages.golem_workshop.copper_exposed", "Its copper gets a little dull.");
            case 2 -> !mends ? Tr.c("screen.dynamicvillages.golem_workshop.copper_weathered_axe", "It is going green and stiff. Scrape it with an axe, or it will freeze.") : Tr.c("screen.dynamicvillages.golem_workshop.copper_weathered", "It is going green and stiff. The Sculptor will scrape it.");
            case 3 -> Tr.c("screen.dynamicvillages.golem_workshop.copper_oxidized", "It is green all over. Soon it can't move any more.");
            case 8 -> !mends ? Tr.c("screen.dynamicvillages.golem_workshop.copper_frozen_axe", "It has frozen into a statue. An axe gets it going again.") : Tr.c("screen.dynamicvillages.golem_workshop.copper_frozen", "It has frozen into a statue. The Sculptor or an axe gets it going again.");
            case 9 -> Tr.c("screen.dynamicvillages.golem_workshop.copper_kept", "A statue, kept by honeycomb. An axe gets it going again.");
            default -> Tr.c("screen.dynamicvillages.golem_workshop.copper_waxed", "Honeycomb keeps its color as it is.");
        };
    }

    private String stateOf(Entry entry, boolean full) {
        return switch (entry.state()) {
            case NEXT -> "";
            case PIECES -> Tr.s("screen.dynamicvillages.golem_workshop.pieces", "Dug up: %s of %s", AncientFinds.count(shown().pieces()), GolemKind.IRON.parts.size());
            case CORE -> entry.old() && entry.madeAgo() < 0 ? Tr.s("screen.dynamicvillages.golem_workshop.unearthed", "Dug up whole. It can be put together.")
                    : Tr.s("screen.dynamicvillages.golem_workshop.fell", "It fell. It can be put together again.");
            case FAR -> Tr.s("screen.dynamicvillages.golem_workshop.far", "It is far away.");
            case STATUE -> full ? Tr.s("screen.dynamicvillages.golem_workshop.full", "It waits. The Sculptor can't look after more golems yet.")
                    : entry.waitsHelp() ? Tr.s("screen.dynamicvillages.golem_workshop.waits_help", "Done! It waits for the %s to help.", nameOf(GolemHelper.byNumber(entry.helper())))
                    : entry.carved() >= 100 ? Tr.s("screen.dynamicvillages.golem_workshop.waits", "Done! It waits for a Druid or a Mage.")
                    : Tr.s("screen.dynamicvillages.golem_workshop.carved", "Carved: %s%%", entry.carved());
            case ALIVE -> entry.homeward() ? Tr.s("screen.dynamicvillages.golem_workshop.homeward", "On its way to be mended.")
                    : Tr.s("screen.dynamicvillages.golem_workshop.health", "Health: %s of %s", Math.round(entry.health()), Math.round(entry.most()));
        };
    }

    private static Component wokeUp(Entry entry) {
        return entry.madeAgo() == 0 ? Tr.c("screen.dynamicvillages.golem_workshop.made_today", "Woke up today.")
                : entry.madeAgo() == 1 ? Tr.c("screen.dynamicvillages.golem_workshop.made_yesterday", "Woke up yesterday.")
                : Tr.c("screen.dynamicvillages.golem_workshop.made_ago", "Woke up %s days ago.", entry.madeAgo());
    }

    /** Its life in a few lines, only what there is to tell. */
    private List<Component> story(Entry entry, boolean full, boolean mends) {
        List<Component> out = new ArrayList<>();
        out.add(Component.literal(stateOf(entry, full)));
        if (entry.old()) out.add(Tr.c("screen.dynamicvillages.golem_workshop.old_story", "The Delvers dug it out of the ground, piece by piece."));
        if (entry.old() && entry.madeAgo() < 0 && !entry.madeBy().isEmpty()) out.add(Tr.c("screen.dynamicvillages.golem_workshop.dug_by", "Dug up by %s.", String.join(", ", entry.madeBy())));
        if (entry.madeAgo() >= 0) {
            out.add(wokeUp(entry));
            if (!entry.madeBy().isEmpty()) out.add(Tr.c("screen.dynamicvillages.golem_workshop.made_by", "Made by %s.", String.join(", ", entry.madeBy())));
        }
        if (isSnow(entry)) {
            if (entry.waker() == GolemWaker.DRUID.ordinal()) out.add(Tr.c("screen.dynamicvillages.golem_workshop.snow_druid", "A Druid woke it: its snow trail lies longer."));
            if (entry.waker() == GolemWaker.MAGE.ordinal()) out.add(Tr.c("screen.dynamicvillages.golem_workshop.snow_mage", "A Mage woke it: its ice holds enemies longer."));
        } else if (isCopper(entry)) {
            if (entry.entity() >= 0) out.add(greenOf(entry, mends));
            if (entry.waker() == GolemWaker.DRUID.ordinal()) out.add(Tr.c("screen.dynamicvillages.golem_workshop.copper_druid", "A Druid woke it: it brings Farmers seeds and bone meal."));
            if (entry.waker() == GolemWaker.MAGE.ordinal()) out.add(Tr.c("screen.dynamicvillages.golem_workshop.copper_mage", "A Mage woke it: it walks faster with a load."));
        } else if (entry.waker() == GolemWaker.DRUID.ordinal()) out.add(Tr.c("screen.dynamicvillages.golem_workshop.druid", "A Druid woke it: it grows back a little by itself."));
        else if (entry.waker() == GolemWaker.MAGE.ordinal()) out.add(Tr.c("screen.dynamicvillages.golem_workshop.mage", "A Mage woke it: it hits a bit harder."));
        GolemHelper helper = GolemHelper.byNumber(entry.helper());
        if (helper != GolemHelper.NONE && (entry.helped() || entry.state() != State.STATUE)) out.add(Tr.c("screen.dynamicvillages.golem_workshop.helped", "%s helped. %s", nameOf(helper), whatFrom(helper)));
        // One that is awake has places for them on its page.
        if (!entry.woken()) for (GolemUpgrade one : GolemUpgrade.of(entry.upgrades())) out.add(Component.literal(nameOf(one) + ". " + whatFrom(one)));
        if (entry.seams() > 0) out.add(entry.seams() == 1 ? Tr.c("screen.dynamicvillages.golem_workshop.seam", "Put together again once.")
                : Tr.c("screen.dynamicvillages.golem_workshop.seams", "Put together again %s times.", entry.seams()));
        if (!entry.friend().isEmpty()) out.add(Tr.c("screen.dynamicvillages.golem_workshop.friend", "Best friend: %s", entry.friend()));
        ResourceLocation flower = entry.flower().isEmpty() ? null : ResourceLocation.tryParse(entry.flower());
        if (entry.flowers() > 0 && flower != null) out.add(Tr.c("screen.dynamicvillages.golem_workshop.flowers", "Flowers given: %s (%s)", entry.flowers(),
                BuiltInRegistries.ITEM.get(flower).getDescription()));
        if (entry.beaten() > 0) out.add(Tr.c("screen.dynamicvillages.golem_workshop.beaten", "Monsters beaten: %s", entry.beaten()));
        if (entry.mended() > 0 && isSnow(entry)) out.add(Tr.c("screen.dynamicvillages.golem_workshop.snow_mended", "Snow used to mend it: %s", entry.mended()));
        else if (entry.mended() > 0 && isCopper(entry)) out.add(Tr.c("screen.dynamicvillages.golem_workshop.copper_mended", "Copper used to mend it: %s", entry.mended()));
        else if (entry.mended() > 0) out.add(Tr.c("screen.dynamicvillages.golem_workshop.mended", "Iron used to mend it: %s", entry.mended()));
        return out;
    }
}
