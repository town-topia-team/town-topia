package com.alex.test.ui.screen;

import com.alex.test.village.villagers.builder.project.BuildingNames;
import com.alex.test.DynamicVillages;
import com.alex.test.Tr;
import com.alex.test.client.BlueprintFiles;
import com.alex.test.client.CopiedBlueprintSaver;
import com.alex.test.client.DroppedBlueprintFiles;
import com.alex.test.network.BuilderDeskPayloads;
import com.alex.test.network.BuilderPlanPayloads;
import com.alex.test.ui.BuilderDeskMenu;
import com.alex.test.village.tokens.ItemFrameTokenRegistry.TokenType;
import com.alex.test.village.villagers.builder.blueprint.BlockSwap;
import com.alex.test.village.villagers.builder.blueprint.Blueprint;
import com.alex.test.village.villagers.builder.blueprint.BlueprintException;
import com.alex.test.village.villagers.builder.blueprint.BlueprintMaterials;
import com.alex.test.village.villagers.builder.blueprint.BlueprintPlacement;
import com.alex.test.village.villagers.builder.blueprint.BlueprintReader;
import com.alex.test.village.villagers.builder.blueprint.BlueprintRoomGuess;
import com.alex.test.village.villagers.builder.copy.BuildingCopier;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static com.alex.test.ui.screen.StorageUi.ACCENT;
import static com.alex.test.ui.screen.StorageUi.DENIED;
import static com.alex.test.ui.screen.StorageUi.GOLD;
import static com.alex.test.ui.screen.StorageUi.MUTED;
import static com.alex.test.ui.screen.StorageUi.PANEL_BORDER;
import static com.alex.test.ui.screen.StorageUi.PANEL_DARK;
import static com.alex.test.ui.screen.StorageUi.TEXT;
import static com.alex.test.ui.screen.StorageUi.inside;

/**
 * The Build tab of the Builder's desk: the blueprint list on the left (Ready / Files /
 * Copied, search, "Village needs" first), the selected blueprint in 3D on the right and
 * a details strip under it.
 *
 * <p>Files are found and read by {@link BlueprintFiles} off the render thread; picking
 * one reads it in full (also off-thread), works out its materials, type and preview
 * cells there, and only the model recording happens on the render thread, once.
 *
 * <p>The view has three sides: Village (with a village border: the whole village with the
 * blueprint as a ghost to turn and place, {@link VillageModelView}), Blueprint (the blueprint
 * alone, {@link BlueprintPreviewView}) and Blocks (every block it takes and which of them the
 * village has, {@link BlueprintBlockList}). The village model holds GPU buffers,
 * so it is made the first time it shows and freed by {@link #releaseGpu}.
 *
 * <p>"+ Copy a building" turns the tab into copy mode: the list shows the village's
 * buildings, a click on the village map picks any building, and the server
 * ({@link BuildingCopier}) finds its outline and sends the copy back. The view then
 * shows what was found; the details strip has a name box, the side buttons that grow
 * or shrink the box, and Save, which writes the file to the Copied folder.
 *
 * <p>"Place on the map" opens the drop map: the full window view with a narrow strip of
 * the player's files down the left. A file dragged from the strip, or from the computer
 * onto the window ({@link DroppedBlueprintFiles} copies those into the mod's folder), is
 * read and its ghost stands on the column where it was let go.
 */
final class BuilderDeskBuildTab {
    static final int LIST_W = 172;
    private static final int ROW_H = 24, ROW_GAP = 2, GROUP_H = 14, DETAILS_H = 62, GAP = 8;
    private static final int CONTROL_H = 16;
    private static final int SEGMENT_Y = 6, SEARCH_Y = 26, LIST_Y = 48;
    /** The fold button at the end of the list's tabs, and the strip the list folds into. */
    private static final int FOLD_BUTTON = 16, FOLDED_W = 22;
    private static final int BUILD_W = 64;
    /** Build over Preview in world, at the right end of the details; Save while copying. */
    private static final int BUTTON_H = 18, BUTTON_GAP = 3;
    /** The details' text: the name, then up to this many rows of this height. */
    private static final int TEXT_ROWS = 4, TEXT_ROW = 10;
    /** Names of the box sides, in {@link BuildingCopier#SIDES} order. */
    private static String sideName(int side) {
        return switch (side) {
            case 0 -> Tr.s("screen.dynamicvillages.builder_desk.side_west", "West");
            case 1 -> Tr.s("screen.dynamicvillages.builder_desk.side_east", "East");
            case 2 -> Tr.s("screen.dynamicvillages.builder_desk.side_bottom", "Bottom");
            case 3 -> Tr.s("screen.dynamicvillages.builder_desk.side_top", "Top");
            case 4 -> Tr.s("screen.dynamicvillages.builder_desk.side_north", "North");
            default -> Tr.s("screen.dynamicvillages.builder_desk.side_south", "South");
        };
    }
    /** A copy of a registered building whose room the village can't find right now (no floor to start from). */
    static String noFloorMessage() {
        return Tr.s("screen.dynamicvillages.builder_desk.no_floor", "The village can't find this building's room right now, so its floor may be missing.");
    }
    /** The square icon button left of Reset view that opens and closes the full window view. */
    private static final int FULL_BUTTON = 20;
    // The drop map: its strip of files, the line over the map, its buttons.
    private static final int STRIP_W = 140, STRIP_LIST_Y = 30;
    /** The Open folder button (under the list, on top of the drop map's strip) and its drawn folder's colours. */
    private static final int FOLDER_H = 20;
    private static final int FOLDER_BACK = 0xFFB07A26, FOLDER_FRONT = 0xFFE6B847, FOLDER_EDGE = 0xFFF6D77A;
    private static String resetLabel() { return Tr.s("screen.dynamicvillages.builder_desk.reset_view", "Reset view"); }
    private static String buildLabel() { return Tr.s("screen.dynamicvillages.builder_desk.build", "Build"); }
    /** Gives a Builder's plan to place the picked blueprint in the real world. */
    private static String worldLabel() { return Tr.s("screen.dynamicvillages.builder_desk.preview_world", "Preview in world"); }
    private static String saveLabel() { return Tr.s("screen.dynamicvillages.builder_desk.save", "Save"); }
    private static String sureLabel() { return Tr.s("screen.dynamicvillages.builder_desk.sure", "Sure?"); }
    private static String nameLabel() { return Tr.s("screen.dynamicvillages.builder_desk.name", "Name"); }
    private static String dropLabel() { return Tr.s("screen.dynamicvillages.builder_desk.drop_label", "Place on the map"); }
    private static String folderLabel() { return Tr.s("screen.dynamicvillages.builder_desk.open_folder", "Open folder"); }
    private static String closeLabel() { return Tr.s("screen.dynamicvillages.builder_desk.close", "Close"); }
    /** How far a press on a strip file moves before it is a drag, not a click. */
    private static final double DRAG_SLOP = 4;

    /** What the view shows of the picked building; the switch in its top left corner. */
    private enum Side {
        VILLAGE(() -> Tr.s("screen.dynamicvillages.builder_desk.view_village", "Village"), () -> Tr.s("screen.dynamicvillages.builder_desk.view_village_tip", "Your village, with the building on it.")),
        BLUEPRINT(() -> Tr.s("screen.dynamicvillages.builder_desk.view_blueprint", "Blueprint"), () -> Tr.s("screen.dynamicvillages.builder_desk.view_blueprint_tip", "Just the building on its own.")),
        BLOCKS(() -> Tr.s("screen.dynamicvillages.builder_desk.blocks", "Blocks"), () -> Tr.s("screen.dynamicvillages.builder_desk.view_blocks_tip", "Every block it takes, and which the village has."));

        final Supplier<String> label, help;

        Side(Supplier<String> label, Supplier<String> help) {
            this.label = label;
            this.help = help;
        }
    }

    private enum Segment {
        FILES(() -> Tr.s("screen.dynamicvillages.builder_desk.files", "Files")), COPIED(() -> Tr.s("screen.dynamicvillages.builder_desk.copied", "Copied"));

        final Supplier<String> label;

        Segment(Supplier<String> label) {
            this.label = label;
        }
    }

    /** The buttons along the bottom of the village view. */
    private enum Control {
        TURN(() -> Tr.s("screen.dynamicvillages.builder_desk.rotate", "Rotate"), () -> Tr.s("screen.dynamicvillages.builder_desk.rotate_tip", "Rotates the building a quarter turn.\nKey: R")),
        MIRROR(() -> Tr.s("screen.dynamicvillages.builder_desk.flip", "Flip"), () -> Tr.s("screen.dynamicvillages.builder_desk.flip_tip", "Flips it like a mirror. Click again to flip it another way.\nKey: M")),
        UP(() -> Tr.s("screen.dynamicvillages.builder_desk.up", "Up"), () -> Tr.s("screen.dynamicvillages.builder_desk.up_tip", "Moves it one block higher. It stays that\nhigh when you pick another spot.\nKey: Page Up")),
        DOWN(() -> Tr.s("screen.dynamicvillages.builder_desk.down", "Down"), () -> Tr.s("screen.dynamicvillages.builder_desk.down_tip", "Moves it one block lower. It may sink into the ground.\nKey: Page Down"));

        final Supplier<String> label, help;

        Control(Supplier<String> label, Supplier<String> help) {
            this.label = label;
            this.help = help;
        }
    }

    /** Over those buttons, for a file that is a whole box of land with a building in it. */
    private enum Land {
        KEEP(() -> Tr.s("screen.dynamicvillages.builder_desk.keep_ground", "Keep the ground"),
                () -> Tr.s("screen.dynamicvillages.builder_desk.keep_ground_tip", "The rooms are emptied, but the land\naround the building stays as it is.")),
        CLEAR(() -> Tr.s("screen.dynamicvillages.builder_desk.clear_box", "Clear the box"),
                () -> Tr.s("screen.dynamicvillages.builder_desk.clear_box_tip", "Digs out the whole box, so nothing\nis left standing next to the building."));

        final Supplier<String> label, help;

        Land(Supplier<String> label, Supplier<String> help) {
            this.label = label;
            this.help = help;
        }
    }

    /** One line of the list: a group heading, a file, an empty-state text, the copy row, or (copy mode) a building. */
    private record Line(Kind kind, @Nullable BlueprintFiles.Entry entry, String text, int height,
                        @Nullable BuilderDeskMenu.BuildingRow building) {
        Line(Kind kind, @Nullable BlueprintFiles.Entry entry, String text, int height) {
            this(kind, entry, text, height, null);
        }
    }
    private enum Kind { GROUP, FILE, TEXT, COPY, BUILDING, CANCEL, WORLD, DROP }

    /** The copy controls in the details strip. */
    private enum CopyControl { SIDE, LESS, MORE, RESET }

    /** A piece of text in one colour; see {@link #flow}. */
    private record Part(String text, int color) {}

    /** A text that was cut short in the last frame, and all of it for the hover text. */
    private record Cut(int x, int y, int width, int height, String full) {}

    /**
     * A file read in full: the blueprint and what the desk shows of it, or the
     * player-readable reason it could not be read. {@code swap}: the woods and colors it is built in, null for a copy not saved yet.
     */
    private record Loaded(BlueprintFiles.Entry entry, @Nullable Blueprint blueprint,
                          @Nullable BlueprintMaterials.Result materials, @Nullable TokenType guess,
                          @Nullable BlueprintPreviewView.Prepared preview, @Nullable BlockSwap swap, @Nullable String error) {
        static Loaded failed(BlueprintFiles.Entry entry, String error) {
            return new Loaded(entry, null, null, null, null, null, error);
        }
    }

    private final BuilderDeskMenu menu;
    private final BlueprintFiles files;
    private final BlueprintPreviewView preview = new BlueprintPreviewView();
    private Font font;
    @Nullable private EditBox search;
    private String query = "";
    private Segment segment = Segment.FILES;
    private int scroll;

    @Nullable private BlueprintFiles.Entry selected;
    @Nullable private CompletableFuture<Loaded> loading;
    @Nullable private Loaded loaded;
    /** The village view, once it has been shown; null again after {@link #releaseGpu}. */
    @Nullable private VillageModelView village;
    private boolean villageMode = true;
    /** The list of blocks shows instead of the village or the blueprint. */
    private boolean blocks;
    private final DeskMemory.Swaps swaps;
    private final BlueprintBlockList blockList = new BlueprintBlockList(this::useAnother);
    /** What the storage has of the picked building's blocks. */
    private final BuildingStock storage;
    @Nullable private BuildOrderClient.Stock stock;

    // Copy mode: what is being copied, the box sides, the request in flight, the copy itself.
    private boolean copyMode;
    @Nullable private UUID copyBuilding;
    @Nullable private BlockPos copyPick;
    private final int[] grow = new int[BuildingCopier.SIDES];
    private int side = 4;
    private int requestCounter, pendingRequest = -1;
    /** No copy is asked for before this (see {@link PlanCopyTool#SEND_GAP}). */
    private long notBefore;
    private boolean resend;
    @Nullable private BuilderDeskPayloads.CopyResult copyHeader;
    @Nullable private byte[] copyBytes;
    @Nullable private String copyMessage;
    private int copyMessageColor = MUTED;
    @Nullable private EditBox nameBox;
    private String autoName = "", typedName = "";
    @Nullable private CompletableFuture<Path> saving;
    /** A file just saved, selected once the folder scan lists it. */
    @Nullable private Path selectWhenListed;
    /** The copy that "Build again" made: picked as it was ordered, without another wood picked for it before. */
    @Nullable private Path asOrdered;
    @Nullable private String savedMessage;
    /** An ordered building on its way into the Copied folder ("Build again"). */
    @Nullable private CompletableFuture<Path> again;
    /** The place the map was opened for ("Show on map" of an order): it shows with nothing picked too. */
    @Nullable private VillageModelView.Look look;

    // Rename and Delete under the Copied list: the name box, the file it is for, the "Sure?" and the file being worked on.
    @Nullable private EditBox renameBox;
    @Nullable private Consumer<EditBox> focus;
    @Nullable private BlueprintFiles.Entry renaming, sure, filed;
    private String newName = "";
    private long sureUntil;
    private boolean deleting;
    @Nullable private CompletableFuture<Path> filing;
    /** Where the renamed building stood: it is picked again under its new name. */
    @Nullable private DeskMemory.Kept renamedSpot;

    /** The last order's answer (or another one of the server), shown under the blueprint for a while. */
    @Nullable private String orderMessage;
    private boolean orderOk;
    /** Until when it shows; {@link #SENDING} until the answer is there, {@link #UNSEEN} until it is first drawn. */
    private long orderMessageUntil;
    private static final long SENDING = Long.MAX_VALUE, UNSEEN = 0, ANSWER_SHOWN = 6000;
    /** Where the ghost stood when a refusal came: it says nothing about another spot. */
    @Nullable private BlueprintPlacement refusedAt;
    @Nullable private BiConsumer<UUID, String> onOrdered;
    /** "Give my blocks" above Build is ticked; starts off. */
    private boolean give;
    /** Where the building is to stand on the next village view: the tab was left, or a Builder's plan came back. Null once it stands there. */
    @Nullable private DeskMemory.Kept kept;
    /** How the map was turned, zoomed and cut, for the next village view. */
    @Nullable private VillageModelView.Camera camera;
    /** This tab is the one that shows. */
    private boolean visible;
    /** A Builder's plan brought its building or a copy. */
    private final boolean broughtAlong;
    /** The player was told that the copy on the desk is not saved yet: the next try leaves without it. */
    private boolean leaveAsked;

    /** Files whose whole box is to be dug out; the ground stays for all others. */
    private final Set<Path> cleared = new HashSet<>();
    /** The picked file is such a box, so there is something to choose. */
    private boolean boxed;

    /** The screen was closed, or another one lies over it; see {@link #reopen}. */
    private boolean closed;

    /**
     * The view fills the whole game window (list hidden, details strip along the bottom).
     * For big GUI scales (Auto), where the normal view is only a few hundred pixels wide.
     */
    private boolean fullView;
    /** The list is folded into a thin strip, so the map gets the room. */
    private boolean folded;

    /** The drop map is open; it is a full view with a strip of files down the left. */
    private boolean dropMap;
    private final List<Line> strip = new ArrayList<>();
    private int stripScroll;
    /** A strip file pressed with the left button; a drag once the mouse moved {@link #DRAG_SLOP}. */
    @Nullable private BlueprintFiles.Entry dragEntry;
    private double dragDistance;
    /** Files dropped from the computer, being copied into the mod's folder. */
    @Nullable private CompletableFuture<DroppedBlueprintFiles.Result> dropping;
    /** Where those files were let go: the land column (x, z) or null, and whether the first one is picked. */
    @Nullable private int[] dropColumn;
    private boolean dropPlace;
    /** The column the file in {@link #selectWhenListed} goes on, or null when its spot is still to be picked. */
    @Nullable private int[] listedColumn;
    /** A short note over the drop map (a file left out, files added); the help line otherwise. */
    @Nullable private String dropMessage;
    private int dropMessageColor = MUTED;
    private long dropMessageUntil;

    // Layout of the last frame, for clicks and tooltips.
    private int left, top, right, bottom;
    private final List<Line> lines = new ArrayList<>();
    private final List<Cut> cuts = new ArrayList<>();
    /** {@link #carry} as counted this frame: the tick box over Build shows only with some. */
    private int carrying;
    /** Blocks that go under the building at the spot picked on the map; kept while the ground is looked at again. */
    private int below;
    /** Where the line with the block count stood (height 0: nowhere). */
    private int needsY, needsH;

    /** {@code before}: how this Builder's desk was left; {@code swaps}: other woods and colors, shared with the Themes tab. */
    BuilderDeskBuildTab(BuilderDeskMenu menu, @Nullable DeskMemory.Build before, DeskMemory.Swaps swaps) {
        this.menu = menu;
        this.swaps = swaps;
        this.storage = new BuildingStock(menu);
        this.files = new BlueprintFiles(Minecraft.getInstance().gameDirectory.toPath());
        this.font = Minecraft.getInstance().font;
        files.refresh();
        // Back from a Builder's plan: the same blueprint, already read, and where it was put.
        BuilderPlanClient.Carried back = BuilderPlanClient.takeHandoff(menu.villagerUuid());
        // Back from a copying plan: the saved copy, picked once the Copied folder is read.
        Path copied = BuilderPlanClient.takeCopied(menu.villagerUuid());
        broughtAlong = back != null || copied != null;
        if (before != null) {
            cleared.addAll(before.cleared());
            camera = before.camera();
            folded = before.folded();
            if (!broughtAlong) {
                segment = before.copiedList() ? Segment.COPIED : Segment.FILES;
                villageMode = before.map();
                blocks = before.blocks();
                if (before.entry() != null && DeskMemory.there(before.entry())) {
                    selected = before.entry();
                    kept = before.kept();
                    startLoading(selected);
                }
            }
        }
        if (back != null) {
            selected = back.entry();
            segment = back.entry().source() == BlueprintFiles.Source.COPIED ? Segment.COPIED : Segment.FILES;
            // Keep the ground or clear the box as the plan has it (the Themes tab reads all with the ground kept).
            cleared.remove(back.entry().path());
            swaps.pick(back.entry().path(), back.swap());
            apply(new Loaded(back.entry(), back.blueprint(), back.materials(), back.guess(), back.prepared(), back.swap(), null));
            DeskMemory.Kept stood = before == null ? null : before.kept();
            boolean still = back.origin() != null && stood != null && back.origin().equals(stood.origin());
            kept = new DeskMemory.Kept(back.origin(), back.origin() == null ? null
                    : VillageModelView.middle(back.origin(), back.blueprint(), back.rotation()), back.rotation(), back.mirror(),
                    still ? stood.lift() : 0);
        }
        if (copied != null) {
            segment = Segment.COPIED;
            selectWhenListed = copied;
            savedMessage = Tr.s("screen.dynamicvillages.builder_desk.saved_as", "Saved as %s", fileBaseName(copied));
        }
    }

    /** The desk opens on this tab, not on the one it was left on. */
    boolean broughtAlong() {
        return broughtAlong;
    }

    /** How the tab is left, for the next desk of this Builder; after {@link #close}. */
    DeskMemory.Build memory() {
        // A copy that is not saved is no file to read again, and it was looked at on its own.
        boolean file = !copyMode && selected != null;
        return new DeskMemory.Build(segment == Segment.COPIED, file ? selected : null, file ? kept : null, camera,
                copyMode || villageMode, blocks, folded, Set.copyOf(cleared));
    }

    /**
     * There is a copy on the desk that is not saved, and the player was not told yet: says so, and what was about to
     * throw it away waits for the next try.
     */
    boolean keepsCopy() {
        if (!copyMode || copyBytes == null || saving != null || leaveAsked) return false;
        leaveAsked = true;
        copyMessage = unsaved();
        copyMessageColor = GOLD;
        return true;
    }

    private static String unsaved() {
        return Tr.s("screen.dynamicvillages.builder_desk.unsaved_copy", "Not saved yet. Press Save, or do that again to leave it.");
    }

    /** The same, said on another tab. */
    static String unsavedElsewhere() {
        return Tr.s("screen.dynamicvillages.builder_desk.unsaved_elsewhere", "The copy on the Build tab is not saved yet. Click again to go on without it.");
    }

    /** Called from the screen's init (also after a window resize) with its new search box. */
    void attach(Font font, EditBox box) {
        this.font = font;
        this.search = box;
        box.setValue(query);
        box.setResponder(value -> {
            query = value;
            scroll = 0;
        });
    }

    /** Called from the screen's init with its name box for copies. */
    void attachName(EditBox box) {
        this.nameBox = box;
        box.setValue(typedName);
        box.setResponder(value -> typedName = value);
    }

    /** Called from the screen's init with the box a copy is renamed in, and how that gets the keyboard. */
    void attachRename(EditBox box, Consumer<EditBox> focus) {
        this.renameBox = box;
        this.focus = focus;
        box.setValue(newName);
        box.setResponder(value -> newName = value);
    }

    /**
     * Whether the player has nothing of their own to build here: no file, no copy, nothing brought along. Null while
     * the folders are still being looked through.
     */
    @Nullable
    Boolean empty() {
        if (selected != null || selectWhenListed != null) return false;
        if (!files.scanned()) return null;
        return files.entries(BlueprintFiles.Source.FILES).isEmpty() && files.entries(BlueprintFiles.Source.COPIED).isEmpty();
    }

    boolean fullView() {
        return fullView;
    }

    void setFullView(boolean on) {
        if (fullView != on) scroll = 0;
        fullView = on;
        // The drop map is a full view: closing the full view closes it (Esc, F, the corner button, Close).
        if (!on) {
            dropMap = false;
            dragEntry = null;
        }
    }

    /** "Place on the map": the village map over the whole window with the strip of files. */
    private void openDropMap() {
        if (copyMode) leaveCopyMode();
        dropMap = true;
        fullView = true;
        blocks = false;
        villageMode = true;
        stripScroll = 0;
        savedMessage = null;
        // Look again, so files put in the folders meanwhile show up.
        files.refresh();
    }

    void setVisible(boolean visible) {
        this.visible = visible;
        if (search != null) {
            // The list is hidden in the full view, and its search box with it.
            search.visible = visible && !fullView && !folded;
            if (fullView) search.setFocused(false);
            if (!visible) search.setFocused(false);
        }
        if (nameBox != null) {
            boolean shown = visible && copyMode && copyHeader != null;
            nameBox.visible = shown;
            if (!shown) nameBox.setFocused(false);
        }
        if (renameBox != null) {
            boolean shown = visible && renaming();
            renameBox.visible = shown;
            if (!shown) renameBox.setFocused(false);
        }
    }

    void tick() {
        files.poll();
        if (loading != null && loading.isDone()) {
            Loaded result = loading.isCompletedExceptionally() ? null : loading.join();
            loading = null;
            if (result == null && selected != null) result = Loaded.failed(selected, unreadable());
            if (result != null && result.entry().equals(selected)) {
                // Only in another wood or color: it stands where it stood.
                if (loaded != null) kept = where();
                apply(result);
            }
        }
        if (!closed && loading == null && outdated()) startLoading(selected);
        // The list of blocks shows, but Build needs to know the spot: the land is read behind it.
        if (village == null && visible && !closed && kept != null && kept.somewhere() && canTakePlan()) village();
        if (village != null) village.tick();
        tickDrop();
        tickFiling();
        tickCopy();
    }

    void close() {
        closed = true;
        files.close();
        if (loading != null) loading.cancel(false);
        loading = null;
        preview.close();
        releaseGpu();
    }

    /**
     * The desk shows again. Minecraft closes a screen when another one (a recipe viewer) opens over it, and shows the
     * same one again after: then the files are read on where {@link #close} stopped.
     */
    void reopen() {
        if (!closed) return;
        closed = false;
        files.reopen();
        if (loaded != null) {
            preview.show(loaded.preview());
        } else if (selected != null) {
            startLoading(selected);
        }
    }

    /**
     * Frees the village model's GPU buffers (screen closed or another tab picked). The
     * land is read again the next time the village view shows; the building stands where it stood.
     */
    void releaseGpu() {
        visible = false;
        look = null;
        if (village == null) return;
        kept = where();
        camera = village.camera();
        village.close();
        village = null;
    }

    /** Turn, flip and spot of the picked building, on the map or waiting for one; null when none is picked. */
    @Nullable
    private DeskMemory.Kept where() {
        if (copyMode || selected == null) return null;
        if (village == null || kept != null) return kept;
        return new DeskMemory.Kept(village.spot(), village.middle(), village.rotation(), village.mirror(), village.lift());
    }

    /** Where the ghost stands now, for ordering (round 4); null when nothing is placed. */
    @Nullable
    BlueprintPlacement placement() {
        return village == null ? null : village.placement();
    }

    /** Why there is no village map, or null when there is one. It comes by itself while the desk is open. */
    @Nullable
    static String noMap(BuilderDeskMenu menu) {
        return menu.snapshot().border() != null ? null : menu.snapshot().villageId() == null
                ? Tr.s("screen.dynamicvillages.builder_desk.no_village", "This Builder belongs to no village, so there is no map.")
                : Tr.s("screen.dynamicvillages.builder_desk.no_map", "The village map is still being made. Stay in the village a moment.");
    }

    /** {@link #noMap} as red tooltip lines. */
    static List<Component> noMapTooltip(BuilderDeskMenu menu) {
        String why = noMap(menu);
        if (why == null) return List.of();
        List<Component> out = new ArrayList<>();
        for (var line : Minecraft.getInstance().font.getSplitter().splitLines(why, 200, net.minecraft.network.chat.Style.EMPTY)) {
            out.add(Component.literal(line.getString()).withStyle(ChatFormatting.RED));
        }
        return out;
    }

    /** The Village / Blueprint switch shows when there is a border and a readable blueprint. */
    private boolean switchShown() {
        return menu.snapshot().border() != null && loaded != null && loaded.blueprint() != null;
    }

    /** The sides of a building that can be shown: no village without a border, no list of blocks for a copy not saved yet. */
    private List<Side> sides() {
        if (dropMap || loaded == null || loaded.blueprint() == null) return List.of();
        if (menu.snapshot().border() == null) return copyMode ? List.of() : List.of(Side.BLUEPRINT, Side.BLOCKS);
        return copyMode ? List.of(Side.VILLAGE, Side.BLUEPRINT) : List.of(Side.values());
    }

    /** The drop map is always the map: no switch there. */
    private boolean switchVisible() {
        return !sides().isEmpty();
    }

    private Side side() {
        return blocksShown() ? Side.BLOCKS : villageShown() ? Side.VILLAGE : Side.BLUEPRINT;
    }

    private void show(Side side) {
        blocks = side == Side.BLOCKS;
        if (!blocks) villageMode = side == Side.VILLAGE;
    }

    /** The list of blocks is what the view shows. */
    private boolean blocksShown() {
        return blocks && sides().contains(Side.BLOCKS);
    }

    /**
     * While copying, the village shows until there is a copy to look at, so a building can be clicked; and it shows when
     * an order's place is looked at. The drop map shows it whenever there is a border, before anything is picked too.
     */
    private boolean villageShown() {
        if (dropMap) return menu.snapshot().border() != null;
        if ((copyMode || look != null) && menu.snapshot().border() != null && !switchShown()) return true;
        return villageMode && switchShown() && !blocksShown();
    }

    /** The village view, made the first time it is shown: reading the land starts then. */
    private VillageModelView village() {
        if (village == null) {
            int[] border = menu.snapshot().border();
            village = new VillageModelView(border == null ? new int[4] : border, menu.snapshot().buildings(),
                    menu.floors());
            village.setPickMode(copyMode);
            village.setCamera(camera);
            if (look != null) village.lookAt(look);
            if (copyMode) {
                showCopyBox();
            } else if (loaded != null && loaded.blueprint() != null) {
                village.setBlueprint(loaded.blueprint(), loaded.preview());
                if (kept != null) village.setPlacement(kept);
                kept = null;
            }
        }
        return village;
    }

    // =========================================================================
    // Selection and loading
    // =========================================================================

    private void select(BlueprintFiles.Entry entry) {
        if (entry.equals(selected)) return;
        look = null;
        selected = entry;
        loaded = null;
        // The next building goes where this one was to go (a map that shows knows that itself).
        kept = kept == null ? null : kept.next();
        boxed = false;
        readAgain(entry);
    }

    /** From the list of blocks. The building is read again in the background and shows as it was until then. */
    private void useAnother(BlockSwap swap) {
        if (selected != null) swaps.pick(selected.path(), swap);
    }

    /** Another wood or color was picked, here or on the Themes tab, than what shows is built in. */
    private boolean outdated() {
        return !copyMode && selected != null && loaded != null && swaps.outdated(selected.path(), loaded.swap());
    }

    /** Esc: back from the other woods or colors to the list. */
    boolean leaveChoices() {
        return blocksShown() && blockList.leaveChoices();
    }

    private void readAgain(BlueprintFiles.Entry entry) {
        forgetAnswer();
        preview.show(null);
        if (village != null) village.setBlueprint(null, null);
        startLoading(entry);
    }

    private Land land() {
        return selected != null && cleared.contains(selected.path()) ? Land.CLEAR : Land.KEEP;
    }

    /** The other choice for the picked box: read again, on the same spot. */
    private void choose(Land land) {
        if (selected == null || land == land()) return;
        DeskMemory.Kept now = where();
        if (now != null) kept = now;
        loaded = null;
        if (land == Land.CLEAR) cleared.add(selected.path());
        else cleared.remove(selected.path());
        readAgain(selected);
    }

    /** Reads the picked file (or the copy just made, which is no file yet) in the background. */
    private void startLoading(BlueprintFiles.Entry entry) {
        if (loading != null) loading.cancel(false);
        loading = null;
        byte[] copy = copyMode ? copyBytes : null;
        if (copy != null) {
            loading = CompletableFuture.supplyAsync(() -> loadCopy(entry, copy), Util.backgroundExecutor());
        } else if (entry.tooBig()) {
            apply(Loaded.failed(entry,
                    Tr.s("screen.dynamicvillages.builder_desk.file_too_big", "This file is too big: %s, the limit is 2 MB.", BuilderWords.megabytes(entry.bytes()))));
        } else {
            boolean keepGround = land() == Land.KEEP;
            BlockSwap wanted = swaps.of(entry.path());
            loading = CompletableFuture.supplyAsync(() -> load(entry, keepGround, wanted), Util.backgroundExecutor());
        }
    }

    /** Background thread: everything slow about a file, so the render thread only records models. */
    private static Loaded load(BlueprintFiles.Entry entry, boolean keepGround, @Nullable BlockSwap wanted) {
        try {
            Blueprint plain = BlueprintFiles.read(entry, keepGround);
            BlockSwap swap = BlockSwap.of(plain).keeping(wanted);
            Blueprint blueprint = swap.on(plain);
            return new Loaded(entry, blueprint, BlueprintMaterials.count(blueprint),
                    BlueprintRoomGuess.type(blueprint), BlueprintPreviewView.prepare(blueprint), swap, null);
        } catch (BlueprintException e) {
            return Loaded.failed(entry, e.getMessage());
        } catch (RuntimeException e) {
            return Loaded.failed(entry, unreadable());
        }
    }

    private static String unreadable() {
        return Tr.s("screen.dynamicvillages.builder_desk.file_unreadable", "This file can't be read.");
    }

    private void apply(Loaded result) {
        boolean same = loaded != null && loaded.entry().equals(result.entry());
        loaded = result;
        Blueprint.Surroundings around = result.blueprint() == null ? null : result.blueprint().surroundings();
        // Back from a Builder's plan: the choice made for it is still the one.
        if (around != null && !around.kept()) cleared.add(result.entry().path());
        // Too many blocks with the whole box: the other choice must stay in reach.
        boolean tooMuch = result.blueprint() == null && cleared.contains(result.entry().path());
        boxed = around != null || tooMuch;
        if (same) preview.change(result.preview());
        else preview.show(result.preview());
        // A copy is looked at on its own; on the village map only its box shows.
        if (village != null && !copyMode) {
            village.setBlueprint(result.blueprint(), result.preview());
            // Renamed: it stands where it stood.
            if (kept != null && result.blueprint() != null) {
                village.setPlacement(kept);
                kept = null;
            }
        }
        // A dropped file that can't be read: its spot waits for nothing (the reason shows under the map).
        if (village != null && result.blueprint() == null) village.forgetColumn();
        Blueprint blueprint = result.blueprint();
        if (tooMuch) return;
        files.putSummary(result.entry(), blueprint == null
                ? new BlueprintFiles.Summary(null, 0, 0, 0, result.error())
                : new BlueprintFiles.Summary(result.guess(), blueprint.sizeX(), blueprint.sizeY(), blueprint.sizeZ(),
                        null));
    }

    /** Show on map from the Themes tab: that building picked, with the village map showing. */
    void showTheme(BlueprintFiles.Entry entry, Blueprint blueprint, @Nullable BlueprintMaterials.Result materials,
                   @Nullable TokenType guess, @Nullable BlueprintPreviewView.Prepared prepared, @Nullable BlockSwap swap) {
        if (copyMode) leaveCopyMode();
        if (loading != null) loading.cancel(false);
        loading = null;
        // The same building again stays where it stood; another one goes where that was to go.
        boolean again = entry.equals(selected);
        DeskMemory.Kept stood = where();
        kept = again || stood == null ? stood : stood.next();
        selected = entry;
        savedMessage = null;
        forgetAnswer();
        show(Side.VILLAGE);
        if (land() == Land.CLEAR && blueprint.surroundings() != null && blueprint.surroundings().kept()) {
            // "Clear the box" was picked for this one before, and the Themes tab reads all with the ground kept.
            loaded = null;
            boxed = true;
            readAgain(entry);
            return;
        }
        apply(new Loaded(entry, blueprint, materials, guess, prepared, swap, null));
    }

    /** "Show on map" of an order: the map at that place, whatever is picked or being copied. */
    void lookAt(VillageModelView.Look place) {
        look = place;
        show(Side.VILLAGE);
        if (village != null) village.lookAt(place);
    }

    /** "Build again" of an order: its building ({@code file}, as the server keeps it) becomes one of the copies, and is picked there. */
    void buildAgain(String name, byte[] file) {
        if (copyMode) leaveCopyMode();
        show(Side.VILLAGE);
        savedMessage = null;
        forgetAnswer();
        again = CopiedBlueprintSaver.keep(Minecraft.getInstance().gameDirectory.toPath(), name, file);
    }

    private static String notSaved() {
        return Tr.s("screen.dynamicvillages.builder_desk.not_saved", "The file could not be saved. Check that the game folder can be written to.");
    }

    /** A file just put into the Copied folder: that list shows, and it is picked once it is in there. */
    private void pickSaved(Path path) {
        segment = Segment.COPIED;
        scroll = 0;
        savedMessage = Tr.s("screen.dynamicvillages.builder_desk.saved_as", "Saved as %s", fileBaseName(path));
        selectWhenListed = path;
        files.refresh();
    }

    // =========================================================================
    // Builder's plan
    // =========================================================================

    /** Why {@link #canTakePlan} says no: nothing picked, still being read, or no use. */
    private void notReady(List<Component> out) {
        if (selected == null) {
            BuilderWords.red(out, Tr.s("screen.dynamicvillages.builder_desk.pick_left_first", "Pick a building on the left first."));
        } else if (loading != null || loaded == null || outdated()) {
            BuilderWords.grey(out, Tr.s("screen.dynamicvillages.builder_desk.reading_file", "Reading the file..."));
        } else {
            BuilderWords.red(out, unreadable());
        }
    }

    private boolean canTakePlan() {
        return !copyMode && selected != null && loaded != null && loaded.blueprint() != null
                && loaded.entry().equals(selected) && !outdated() && menu.snapshot().border() != null;
    }

    /** Run after an order went through, with its id and the server's words (the desk shows its Projects tab). */
    void onOrdered(BiConsumer<UUID, String> action) {
        onOrdered = action;
    }

    /** What the server said to a button of this tab, for the line under the building (or in the copy's place). */
    void notice(boolean ok, String message) {
        if (copyMode) {
            copyMessage = message;
            copyMessageColor = ok ? ACCENT : DENIED;
            return;
        }
        orderMessage = message;
        orderOk = ok;
        orderMessageUntil = UNSEEN;
        refusedAt = ok ? null : placement();
    }

    /** Another building was picked: what was said about the last one goes. An order on its way still says so. */
    private void forgetAnswer() {
        if (orderMessageUntil != SENDING) orderMessage = null;
    }

    /** The server's words while they show: a few seconds from when they are first seen, and only about this spot. */
    @Nullable
    private Part answer() {
        if (orderMessage == null) return null;
        long now = System.currentTimeMillis();
        if (orderMessageUntil == UNSEEN) orderMessageUntil = now + ANSWER_SHOWN;
        BlueprintPlacement spot = placement();
        boolean moved = refusedAt != null && spot != null && !(spot.origin().equals(refusedAt.origin())
                && spot.rotation() == refusedAt.rotation() && spot.mirror() == refusedAt.mirror());
        if (now >= orderMessageUntil || moved && orderMessageUntil != SENDING) {
            orderMessage = null;
            return null;
        }
        return new Part(orderMessage, orderOk ? ACCENT : DENIED);
    }

    /** The shown blueprint's blocks in the player's inventory. */
    private int carry() {
        if (copyMode || selected == null || loaded == null || loaded.error() != null) return 0;
        return BuildOrderClient.youCarry(loaded.materials(), stock);
    }

    private int below() {
        if (copyMode || loaded == null || village == null || !village.picked()) return 0;
        BlueprintPlacement placement = placement();
        // Just moved: looked at again in a moment.
        if (placement == null) return below;
        return !placement.valid() ? 0 : village.ground().busy() ? below : village.ground().below();
    }

    private boolean overTick(double mouseX, double mouseY) {
        return carrying > 0 && inside(mouseX, mouseY, tickX(), tickY(),
                StorageUi.tickBoxWidth(font, BuilderPlanScreen.giveLabel()), 10);
    }

    /** From every side of the building: the spot is the one picked on the map. */
    private boolean canOrder() {
        BlueprintPlacement placement = canTakePlan() ? placement() : null;
        return placement != null && placement.valid() && !BuildOrderClient.busy();
    }

    /** Sends the picked blueprint, at the map's spot, as an order. */
    private void order() {
        if (!canOrder()) return;
        BlueprintPlacement placement = placement();
        BlueprintFiles.Entry entry = selected;
        String name = loaded.blueprint().name();
        orderMessage = Tr.s("screen.dynamicvillages.builder_desk.sending", "Sending the order...");
        orderOk = true;
        orderMessageUntil = SENDING;
        BuildOrderClient.order(menu.villagerId(), loaded.blueprint(), placement.origin(), placement.rotation(),
                placement.mirror(), give && carry() > 0, false, (ok, message, order) -> {
                    orderMessage = null;
                    // Another building was picked meanwhile: say which one it is about.
                    String line = ok || entry.equals(selected) ? message : name + ": " + message;
                    if (closed) BuildOrderClient.overHotbar(ok, line);
                    if (!ok) {
                        notice(false, line);
                        return;
                    }
                    if (onOrdered != null) onOrdered.accept(order, message);
                    // That spot is taken now: the next one's is still to be picked, turned the same way.
                    if (kept != null && placement.origin().equals(kept.origin())) {
                        kept = kept.taken();
                        if (closed) DeskMemory.spotTaken(menu.villagerUuid(), placement.origin());
                    }
                });
    }

    /**
     * Hands the picked blueprint to the Builder's plan (turned as on the map, at the map's
     * spot if it was placed) and asks the server for the item; the server closes the desk.
     */
    private void takePlan() {
        if (!canTakePlan()) return;
        DeskMemory.Kept now = where();
        if (now == null) now = new DeskMemory.Kept(null, null, Rotation.NONE, Mirror.NONE, 0);
        BuilderPlanClient.start(new BuilderPlanClient.Carried(menu.villagerId(), menu.villagerUuid(), selected,
                loaded.blueprint(), loaded.materials(), loaded.guess(), loaded.preview(), menu.snapshot().border(),
                menu.snapshot().buildings(), now.rotation(), now.mirror(), now.origin(), loaded.swap()));
        PacketDistributor.sendToServer(new BuilderPlanPayloads.TakePlan(menu.villagerId(), loaded.blueprint().name(),
                false));
    }

    // =========================================================================
    // Copying a building
    // =========================================================================

    private void enterCopyMode() {
        copyMode = true;
        look = null;
        scroll = 0;
        savedMessage = null;
        // A file still to be picked would come into the middle of it.
        selectWhenListed = null;
        listedColumn = null;
        renamedSpot = null;
        copyBuilding = null;
        copyPick = null;
        clearCopy();
        clearSearch();
        if (village != null) village.setPickMode(true);
    }

    /** The files' search says nothing about the village's buildings, and the other way round. */
    private void clearSearch() {
        query = "";
        if (search != null) search.setValue("");
    }

    private void leaveCopyMode() {
        copyMode = false;
        copyBuilding = null;
        copyPick = null;
        clearCopy();
        clearSearch();
        pendingRequest = -1;
        resend = false;
        // A copy is first shown on its own; picked files open on the village map again.
        show(Side.VILLAGE);
        if (village != null) village.setPickMode(false);
    }

    /** Forgets the copy shown (a new building was picked, or copy mode ended). */
    private void clearCopy() {
        Arrays.fill(grow, 0);
        copyHeader = null;
        copyBytes = null;
        leaveAsked = false;
        copyMessage = null;
        selected = null;
        loaded = null;
        kept = null;
        if (loading != null) loading.cancel(false);
        loading = null;
        preview.show(null);
        if (village != null) {
            village.setBlueprint(null, null);
            village.setCopyBox(null, null, -1);
        }
    }

    /** The player named the copy or moved its sides: another building doesn't take that away unasked (one only looked at goes). */
    private boolean keepsWork() {
        boolean work = !typedName.isBlank() && !typedName.equals(autoName);
        for (int side : grow) work |= side != 0;
        return work && keepsCopy();
    }

    private void pickBuilding(BuilderDeskMenu.BuildingRow row) {
        if (keepsWork()) return;
        copyBuilding = row.id();
        copyPick = null;
        startCopy();
    }

    /** A click on the village map: x, the top block's y, z. The server finds what is there. */
    private void pickOnMap(int[] column) {
        if (keepsWork()) return;
        copyBuilding = null;
        copyPick = new BlockPos(column[0], column[1], column[2]);
        startCopy();
    }

    private void startCopy() {
        clearCopy();
        typedName = "";
        autoName = "";
        if (nameBox != null) nameBox.setValue("");
        // A result still on its way is for the old building: drop it.
        pendingRequest = -1;
        resend = false;
        copyMessage = Tr.s("screen.dynamicvillages.builder_desk.finding", "Finding the building...");
        copyMessageColor = MUTED;
        requestCopy();
    }

    /** Asks the server for the copy as it stands (target and sides); one request at a time. */
    private void requestCopy() {
        if (copyBuilding == null && copyPick == null) return;
        long now = net.minecraft.Util.getMillis();
        if (pendingRequest >= 0 || now < notBefore) {
            resend = true;
            return;
        }
        pendingRequest = ++requestCounter;
        notBefore = now + PlanCopyTool.SEND_GAP;
        PacketDistributor.sendToServer(new BuilderDeskPayloads.CopyScan(menu.villagerId(), pendingRequest,
                copyBuilding, copyPick, grow.clone()));
    }

    private void tickCopy() {
        if (copyMode) {
            long now = net.minecraft.Util.getMillis();
            if (village != null) {
                int[] column = village.takePick();
                if (column != null) pickOnMap(column);
            }
            BuilderDeskMenu.CopyInbox.Finished done = menu.copyInbox().take();
            if (done != null && done.header().requestId() == pendingRequest) {
                pendingRequest = -1;
                notBefore = Math.max(notBefore, now + PlanCopyTool.ANSWER_GAP);
                receive(done);
            }
            if (resend && pendingRequest < 0 && now >= notBefore) {
                resend = false;
                requestCopy();
            }
        }
        if (saving != null && saving.isDone()) {
            try {
                Path path = saving.join();
                leaveCopyMode();
                pickSaved(path);
            } catch (RuntimeException e) {
                copyMessage = notSaved();
                copyMessageColor = DENIED;
            }
            saving = null;
        }
        if (again != null && again.isDone()) {
            try {
                Path path = again.join();
                // Something else is being copied by now: it lies in the folder, for later.
                if (!copyMode) {
                    pickSaved(path);
                    asOrdered = path;
                }
            } catch (RuntimeException e) {
                DynamicVillages.LOGGER.warn("[Builder] An ordered building could not be kept as a copy", e);
                notice(false, notSaved());
            }
            again = null;
        }
        if (selectWhenListed != null && files.scanned() && !files.scanning()) {
            boolean listed = false;
            // Copies are under Copied; files dropped from the computer under Files.
            for (BlueprintFiles.Source source : List.of(BlueprintFiles.Source.COPIED, BlueprintFiles.Source.FILES)) {
                for (BlueprintFiles.Entry entry : files.entries(source)) {
                    if (!samePath(entry.path(), selectWhenListed)) continue;
                    listed = true;
                    swaps.renamed(selectWhenListed, entry.path());
                    // "Build again" is the building as it was ordered, not in the wood picked for that copy some time before.
                    if (selectWhenListed.equals(asOrdered)) swaps.pick(entry.path(), null);
                    select(entry);
                    if (renamedSpot != null) kept = renamedSpot;
                    if (listedColumn != null && villageShown()) placeOnColumn(listedColumn);
                }
            }
            if (!listed && (files.entries(BlueprintFiles.Source.COPIED).size() >= BlueprintFiles.MAX_FILES
                    || files.entries(BlueprintFiles.Source.FILES).size() >= BlueprintFiles.MAX_FILES)) {
                notice(false, Tr.s("screen.dynamicvillages.builder_desk.list_full", "It is in the folder, but this list shows only %s files.", BlueprintFiles.MAX_FILES));
            }
            selectWhenListed = null;
            asOrdered = null;
            listedColumn = null;
            renamedSpot = null;
        }
    }

    private static boolean samePath(Path a, Path b) {
        return a.toAbsolutePath().normalize().equals(b.toAbsolutePath().normalize());
    }

    // =========================================================================
    // Renaming and deleting a copy
    // =========================================================================

    /** One of the player's copies is picked: Rename and Delete stand under the list. */
    private boolean fileButtons() {
        return !copyMode && !fullView && !folded && segment == Segment.COPIED && selected != null
                && selected.source() == BlueprintFiles.Source.COPIED;
    }

    private boolean renaming() {
        return fileButtons() && selected.equals(renaming);
    }

    /** Delete was pressed a moment ago: the next press does it. */
    private boolean sure() {
        return selected != null && selected.equals(sure) && System.currentTimeMillis() < sureUntil;
    }

    private void startRenaming() {
        if (filing != null || renameBox == null || focus == null) return;
        renaming = selected;
        renameBox.setValue(selected.name());
        renameBox.visible = true;
        focus.accept(renameBox);
        renameBox.moveCursorToEnd(false);
        renameBox.setHighlightPos(0);
    }

    private void rename() {
        if (filing != null || !renaming()) return;
        renaming = null;
        if (newName.isBlank() || newName.strip().equals(selected.name())) return;
        filed = selected;
        deleting = false;
        filing = CopiedBlueprintSaver.rename(Minecraft.getInstance().gameDirectory.toPath(), selected.path(), newName);
    }

    /** The first press asks, the second one within three seconds deletes. */
    private void delete() {
        if (filing != null) return;
        if (!sure()) {
            sure = selected;
            sureUntil = System.currentTimeMillis() + 3000;
            return;
        }
        sure = null;
        filed = selected;
        deleting = true;
        filing = CopiedBlueprintSaver.delete(Minecraft.getInstance().gameDirectory.toPath(), selected.path())
                .thenApply(done -> null);
    }

    private void tickFiling() {
        if (filing == null || !filing.isDone()) return;
        boolean failed = filing.isCompletedExceptionally();
        Path now = failed ? null : filing.join();
        filing = null;
        files.refresh();
        if (!failed && filed != null) {
            if (deleting) swaps.pick(filed.path(), null);
            else swaps.renamed(filed.path(), now);
        }
        // Something else was picked meanwhile: that stays picked.
        boolean picked = filed != null && filed.equals(selected);
        if (failed) {
            notice(false, deleting
                    ? Tr.s("screen.dynamicvillages.builder_desk.not_deleted", "\"%s\" could not be deleted. Another program may be using the file.", filed.name())
                    : Tr.s("screen.dynamicvillages.builder_desk.not_renamed", "\"%s\" could not be renamed. Another program may be using the file.", filed.name()));
        } else if (picked && deleting) {
            unpick();
            savedMessage = Tr.s("screen.dynamicvillages.builder_desk.deleted", "Deleted %s", filed.name());
        } else if (picked) {
            selectWhenListed = now;
            renamedSpot = where();
        }
        filed = null;
    }

    /** Nothing is picked any more. */
    private void unpick() {
        if (loading != null) loading.cancel(false);
        loading = null;
        selected = null;
        loaded = null;
        kept = null;
        forgetAnswer();
        preview.show(null);
        if (village != null) village.setBlueprint(null, null);
    }

    /** Enter gives the copy its new name and Esc leaves it as it was, while its name is being typed. */
    boolean renameKey(int keyCode) {
        if (!renaming() || renameBox == null || !renameBox.isFocused()) return false;
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            rename();
        } else if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            renaming = null;
        } else {
            return false;
        }
        return true;
    }

    // =========================================================================
    // The drop map
    // =========================================================================

    /**
     * Files dragged from the computer onto the desk window. {@code spotKnown} is false when
     * another tab was showing: the first file is then picked, and its spot is still to be.
     */
    void filesDropped(List<Path> paths, boolean spotKnown, double mouseX, double mouseY) {
        if (paths.isEmpty() || keepsCopy()) return;
        // Where it was let go, read with the layout the player was looking at.
        boolean overView = spotKnown && inside(mouseX, mouseY, viewLeft(), viewTop(), viewRight() - viewLeft(),
                viewBottom() - viewTop());
        int[] column = overView && villageShown() && village != null ? village.columnAt(mouseX, mouseY) : null;
        // Over a map still being drawn, or over the building on its own: picked, its spot is still to be.
        boolean mapWaiting = overView && (!villageShown() || village == null || !village.ready());
        dropColumn = column;
        dropPlace = !spotKnown || column != null || mapWaiting;
        if (!dropMap) openDropMap();
        // A drop still being copied is overtaken; its files still land in the folder and the list.
        if (dropping != null) dropping.cancel(false);
        dropping = DroppedBlueprintFiles.copyIn(Minecraft.getInstance().gameDirectory.toPath(), paths);
        showDropMessage(paths.size() == 1 ? Tr.s("screen.dynamicvillages.builder_desk.adding_file", "Adding the file...")
                : Tr.s("screen.dynamicvillages.builder_desk.adding_files", "Adding %s files...", paths.size()), MUTED);
    }

    /** The dropped files are copied: list them, pick the first if it was let go over the map, say what happened. */
    private void tickDrop() {
        if (dropping == null || !dropping.isDone()) return;
        DroppedBlueprintFiles.Result result = dropping.isCompletedExceptionally() ? null : dropping.join();
        dropping = null;
        if (result == null) {
            showDropMessage(Tr.s("screen.dynamicvillages.builder_desk.not_added", "The files could not be added. Check that the game folder can be written to."), DENIED);
            return;
        }
        files.refresh();
        List<Path> added = result.files();
        String problem = !result.problems().isEmpty() ? result.problems().get(0)
                : result.notBuildings() > 0 ? notBuildingLine(result.notBuildings(), added.isEmpty()) : null;
        if (added.isEmpty()) {
            showDropMessage(problem != null ? problem : Tr.s("screen.dynamicvillages.builder_desk.nothing_added", "Nothing was added."), DENIED);
            return;
        }
        if (dropPlace) {
            selectWhenListed = added.get(0);
            listedColumn = dropColumn;
        }
        String line = added.size() == 1
                ? dropPlace ? null : Tr.s("screen.dynamicvillages.builder_desk.added_file", "Added to the list on the left. Drag it onto the map to place it.")
                : !dropPlace ? Tr.s("screen.dynamicvillages.builder_desk.added_files", "Added %s files to the list on the left.", added.size())
                : menu.snapshot().border() == null
                ? Tr.s("screen.dynamicvillages.builder_desk.added_files_picked", "Added %s files to the list on the left. The first one is picked.", added.size())
                : dropColumn == null
                ? Tr.s("screen.dynamicvillages.builder_desk.added_files_place", "Added %s files to the list on the left. Click the map to place the first one.", added.size())
                : Tr.s("screen.dynamicvillages.builder_desk.added_files_map", "Added %s files to the list on the left. The first one is on the map.", added.size());
        if (problem != null) {
            showDropMessage(line == null ? problem : line + " " + problem, GOLD);
        } else if (line != null) {
            showDropMessage(line, ACCENT);
        } else {
            dropMessage = null;
        }
    }

    private static String notBuildingLine(int count, boolean nothingElse) {
        if (nothingElse) {
            return count == 1 ? Tr.s("screen.dynamicvillages.builder_desk.not_building_file", "That isn't a building file. The Builder reads .schem, .litematic and .nbt files.")
                    : Tr.s("screen.dynamicvillages.builder_desk.not_building_files", "Those aren't building files. The Builder reads .schem, .litematic and .nbt files.");
        }
        return count == 1 ? Tr.s("screen.dynamicvillages.builder_desk.left_out_file", "1 file was left out: it isn't a building file.")
                : Tr.s("screen.dynamicvillages.builder_desk.left_out_files", "%s files were left out: they aren't building files.", count);
    }

    private void showDropMessage(String text, int color) {
        dropMessage = text;
        dropMessageColor = color;
        dropMessageUntil = System.currentTimeMillis() + 8000;
    }

    /** A strip file let go after a drag: its ghost stands on the land under the mouse. */
    private void dropEntry(BlueprintFiles.Entry entry, double mouseX, double mouseY) {
        if (!villageShown()) {
            // No border, no map: it is just picked.
            select(entry);
            return;
        }
        int[] column = village != null ? village.columnAt(mouseX, mouseY) : null;
        if (column == null) {
            if (village != null && !village.ready() && village.contains(mouseX, mouseY)) {
                // The map is still being drawn: picked, its spot is still to be.
                select(entry);
                return;
            }
            showDropMessage(Tr.s("screen.dynamicvillages.builder_desk.let_go", "Let go over the land to put it there."), GOLD);
            return;
        }
        select(entry);
        placeOnColumn(column);
    }

    /** The picked file goes there, not where the one before it was to go. */
    private void placeOnColumn(int[] column) {
        kept = null;
        village().placeOnColumn(column[0], column[1]);
    }

    /** The folder Open folder opens: the copies' folder on the Copied tab, else "schematics", where downloads go. */
    private Path listFolder() {
        Path game = Minecraft.getInstance().gameDirectory.toPath();
        return !dropMap && segment == Segment.COPIED ? BlueprintFiles.copiedFolder(game) : game.resolve("schematics");
    }

    private void openFolder() {
        Path folder = listFolder();
        try {
            Files.createDirectories(folder);
        } catch (Exception e) {
            return;
        }
        Util.getPlatform().openFile(folder.toFile());
    }

    private void receive(BuilderDeskMenu.CopyInbox.Finished done) {
        BuilderDeskPayloads.CopyResult result = done.header();
        if (result.error() != null) {
            copyMessage = result.error().getString();
            copyMessageColor = DENIED;
            // A side change that went too far: the sides go back to the copy still shown.
            if (copyHeader != null) System.arraycopy(copyHeader.grow(), 0, grow, 0, grow.length);
            return;
        }
        boolean first = copyHeader == null;
        copyHeader = result;
        copyBytes = done.bytes();
        leaveAsked = false;
        System.arraycopy(result.grow(), 0, grow, 0, grow.length);
        String cut = result.cut().getString();
        copyMessage = !cut.isEmpty() ? cut : result.noFloor() ? noFloorMessage() : null;
        copyMessageColor = GOLD;
        String label = "Building".equals(result.label()) ? Tr.s("screen.dynamicvillages.builder_desk.copied_building", "Copied building") : BuildingNames.of(result.label()).getString();
        if (typedName.isBlank() || typedName.equals(autoName)) {
            typedName = label;
            if (nameBox != null) nameBox.setValue(label);
        }
        autoName = label;
        // The copy on its own first: that is what will be saved.
        if (first) villageMode = false;
        BlueprintFiles.Entry entry = new BlueprintFiles.Entry(Path.of("copy-" + result.requestId()), label, "Copy",
                copyBytes.length, BlueprintFiles.Source.COPIED);
        selected = entry;
        loaded = null;
        startLoading(entry);
        showCopyBox();
    }

    /** Background thread: the copy's bytes read like any file, for the preview and the details. */
    private static Loaded loadCopy(BlueprintFiles.Entry entry, byte[] bytes) {
        try {
            Blueprint blueprint = BlueprintReader.read(bytes, entry.name());
            return new Loaded(entry, blueprint, BlueprintMaterials.count(blueprint),
                    BlueprintRoomGuess.type(blueprint), BlueprintPreviewView.prepare(blueprint), null, null);
        } catch (BlueprintException e) {
            return Loaded.failed(entry, e.getMessage());
        } catch (RuntimeException e) {
            return Loaded.failed(entry, Tr.s("screen.dynamicvillages.builder_desk.copy_unreadable", "The copy can't be read."));
        }
    }

    private void showCopyBox() {
        if (village == null) return;
        BuilderDeskPayloads.CopyResult result = copyHeader;
        if (result == null) {
            village.setCopyBox(null, null, -1);
            return;
        }
        BlockPos max = result.origin().offset(result.sizeX() - 1, result.sizeY() - 1, result.sizeZ() - 1);
        village.setCopyBox(result.origin(), max, side);
    }

    private void act(CopyControl control, int button) {
        switch (control) {
            case SIDE -> {
                side = Math.floorMod(side + (button == 1 ? -1 : 1), BuildingCopier.SIDES);
                showCopyBox();
            }
            case LESS -> {
                grow[side]--;
                requestCopy();
            }
            case MORE -> {
                grow[side]++;
                requestCopy();
            }
            case RESET -> {
                Arrays.fill(grow, 0);
                requestCopy();
            }
        }
    }

    private boolean canSave() {
        return copyMode && copyBytes != null && saving == null && pendingRequest < 0 && !resend;
    }

    private void save() {
        if (!canSave()) return;
        saving = CopiedBlueprintSaver.save(Minecraft.getInstance().gameDirectory.toPath(), typedName, copyBytes);
        copyMessage = Tr.s("screen.dynamicvillages.builder_desk.saving", "Saving...");
        copyMessageColor = MUTED;
    }

    /** "Kitchen", "Tower (2)": a saved file's name as the list shows it. */
    private static String fileBaseName(Path path) {
        String name = path.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** "WatchtowerBuilding" -> "Watchtower", "ArcheryRangeBuilding" -> "Archery range". */
    private static String typeName(String simpleClass) {
        String base = simpleClass.endsWith("Building") ? simpleClass.substring(0, simpleClass.length() - 8)
                : simpleClass;
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < base.length(); i++) {
            char c = base.charAt(i);
            if (i > 0 && Character.isUpperCase(c)) {
                out.append(' ').append(Character.toLowerCase(c));
            } else {
                out.append(c);
            }
        }
        return out.isEmpty() ? "Building" : out.toString();
    }

    // =========================================================================
    // Layout
    // =========================================================================

    /** In the full view there is no list: the view and details start at the left edge. */
    private int listRight() {
        return dropMap ? left + STRIP_W : fullView ? left - GAP : folded ? left + FOLDED_W : left + LIST_W;
    }
    // The drop map's strip: Open folder on top, the files under it.
    private int folderY() { return top + 6; }
    private int stripTop() { return top + STRIP_LIST_Y; }
    private int stripBottom() { return bottom - 6; }
    private int closeW() { return font.width(closeLabel()) + 14; }
    private int closeX() { return buttonsX() - 4 - closeW(); }
    private int foldX() { return folded ? left + (FOLDED_W - FOLD_BUTTON) / 2 : left + LIST_W - 6 - FOLD_BUTTON; }
    private int foldY() { return top + SEGMENT_Y; }
    // Bottom right corner of the view: the top row is full with the switch and Reset view.
    // Layers: a small column on the view's right edge, half way down: up, the height, down.
    private static final int LAYER_W = 34;
    private int layerX() { return viewRight() - 4 - LAYER_W; }
    private int layerUpY() { return (viewTop() + viewBottom()) / 2 - 30; }
    private int layerLabelY() { return (viewTop() + viewBottom()) / 2 - 8; }
    private int layerDownY() { return (viewTop() + viewBottom()) / 2 + 10; }

    private int fullX() { return viewRight() - 4 - FULL_BUTTON; }
    /** The list of blocks goes down to the bottom, so there the button is beside the switch. */
    private int fullY() { return blocksShown() ? viewTop() + 2 : viewBottom() - 4 - FULL_BUTTON; }
    private int listTop() { return top + LIST_Y; }
    // Open folder stays under the list, out of the scrolling; not while copying (the list is buildings then).
    private boolean listFolderShown() { return !copyMode; }
    private int listFolderY() { return bottom - 6 - FOLDER_H; }
    private int listBottom() { return fileButtons() ? fileButtonsY() - 4 : listFolderShown() ? listFolderY() - 4 : bottom - 6; }
    // Rename and Delete beside each other over Open folder; the name box and Save in their place while renaming.
    private int fileButtonsY() { return listFolderY() - 4 - CONTROL_H; }
    private int fileButtonW() { return (LIST_W - 12 - 2) / 2; }
    private int deleteX() { return left + 6 + fileButtonW() + 2; }
    private int renameSaveW() { return Math.min(font.width(saveLabel()) + 14, LIST_W / 2); }
    private int renameSaveX() { return left + LIST_W - 6 - renameSaveW(); }
    private int viewLeft() { return listRight() + GAP + 1; }
    private int viewTop() { return top + 1; }
    private int viewRight() { return right - 1; }
    private int viewBottom() { return bottom - DETAILS_H - GAP - 1; }
    private int detailsTop() { return bottom - DETAILS_H; }
    /** Only the compass where the switch leaves no room for the words. */
    private int resetWidth() { return resetSmall() ? FULL_BUTTON : 26 + font.width(resetLabel()); }
    private boolean resetSmall() {
        return switchVisible() && switchRight() + 4 > viewRight() - 4 - 26 - font.width(resetLabel());
    }
    private int resetX() { return viewRight() - 4 - resetWidth(); }
    private int resetY() { return viewTop() + 4; }
    // Build over Preview in world, one width; "Give my blocks" over both when the player carries some.
    private int buttonsW() { return Math.max(BUILD_W, Math.max(font.width(buildLabel()), font.width(worldLabel())) + 14); }
    private int buttonsX() { return right - 8 - buttonsW(); }
    private int tickX() { return buttonsX(); }
    private int tickY() { return detailsTop() + 4; }
    private int buildY() { return detailsTop() + (carrying > 0 ? 17 : (DETAILS_H - 2 * BUTTON_H - BUTTON_GAP) / 2); }
    private int worldY() { return buildY() + BUTTON_H + BUTTON_GAP; }
    // While copying: Save beside the name, so the side buttons under it have the whole width.
    private int saveX() { return right - 8 - BUILD_W; }
    private int saveY() { return detailsTop() + 3; }
    private int segmentWidth() { return (LIST_W - 12 - FOLD_BUTTON - 2 * 2) / 2; }
    private int segmentX(Segment s) { return left + 6 + s.ordinal() * (segmentWidth() + 2); }
    private int sideW(Side side) {
        int all = 0;
        for (Side other : sides()) all += font.width(other.label.get()) + 10;
        return share(font.width(side.label.get()) + 10, all, viewRight() - 8 - FULL_BUTTON - viewLeft() - 4 - 2 * (sides().size() - 1));
    }
    /** A button's width beside others that take {@code all} together: with the long words of some languages each gets less. */
    private static int share(int width, int all, int room) { return all <= room || room <= 0 ? width : width * room / all; }
    private int switchX(Side side) {
        int x = viewLeft() + 4;
        for (Side other : sides()) {
            if (other == side) break;
            x += sideW(other) + 2;
        }
        return x;
    }
    private int switchRight() {
        int x = viewLeft() + 4;
        for (Side side : sides()) x += sideW(side) + 2;
        return x - 2;
    }
    private int switchY() { return viewTop() + 4; }

    /** The side of the switch under the mouse, or null. */
    @Nullable
    private Side sideAt(double mouseX, double mouseY) {
        for (Side side : sides()) {
            if (inside(mouseX, mouseY, switchX(side), switchY(), sideW(side), CONTROL_H)) return side;
        }
        return null;
    }
    private int controlW(Control control) {
        int all = 0;
        for (Control other : Control.values()) all += font.width(other.label.get()) + 14;
        return share(font.width(control.label.get()) + 14, all, fullX() - 4 - viewLeft() - 4 - 3 * (Control.values().length - 1));
    }
    private int controlY() { return viewBottom() - 4 - CONTROL_H; }
    private int landY() { return controlY() - 3 - CONTROL_H; }
    private int landW(Land land) {
        int all = 0;
        for (Land other : Land.values()) all += font.width(other.label.get()) + 8;
        return share(font.width(land.label.get()) + 8, all, layerX() - 2 - viewLeft() - 4 - 2);
    }
    private int landX(Land land) { return viewLeft() + 4 + (land == Land.KEEP ? 0 : landW(Land.KEEP) + 2); }

    private boolean landShown() { return boxed && selected != null && !copyMode; }

    /** The choice under the mouse, or null; none while there is nothing to choose. */
    @Nullable
    private Land landAt(double mouseX, double mouseY) {
        if (!landShown() || !villageShown() || village == null || !village.ready()) return null;
        for (Land land : Land.values()) {
            if (inside(mouseX, mouseY, landX(land), landY(), landW(land), CONTROL_H)) return land;
        }
        return null;
    }

    private int copyControlY() { return detailsTop() + DETAILS_H - 6 - CONTROL_H; }
    private int nameX() { return listRight() + GAP + 8 + font.width(nameLabel()) + 6; }
    private int nameWidth() { return Math.max(60, Math.min(200, saveX() - 8 - nameX())); }

    private String copyControlLabel(CopyControl control) {
        return switch (control) {
            case SIDE -> sideName(side) + (grow[side] == 0 ? "" : grow[side] > 0 ? " +" + grow[side] : " " + grow[side]);
            case LESS -> Tr.s("screen.dynamicvillages.builder_desk.less", "Less");
            case MORE -> Tr.s("screen.dynamicvillages.builder_desk.more", "More");
            case RESET -> Tr.s("screen.dynamicvillages.builder_desk.reset", "Reset");
        };
    }

    private int copyControlW(CopyControl control) {
        int all = 0;
        for (CopyControl other : CopyControl.values()) all += copyControlFull(other);
        return share(copyControlFull(control), all, right - 2 - (listRight() + GAP + 8) - 3 * (CopyControl.values().length - 1));
    }

    private int copyControlFull(CopyControl control) {
        // The side button keeps one width as its label changes.
        if (control != CopyControl.SIDE) return font.width(copyControlLabel(control)) + 14;
        int widest = 0;
        for (int i = 0; i < grow.length; i++) widest = Math.max(widest, font.width(sideName(i)));
        return widest + font.width(" +64") + 14;
    }

    private int copyControlX(CopyControl control) {
        int x = listRight() + GAP + 8;
        for (CopyControl other : CopyControl.values()) {
            if (other == control) break;
            x += copyControlW(other) + 3;
        }
        return x;
    }

    /** It is drawn, so it can be clicked and hovered. */
    private boolean copyControlShown(CopyControl control) {
        return copyControlX(control) + copyControlW(control) <= right - 2;
    }

    private int controlX(Control control) {
        int x = viewLeft() + 4;
        for (Control other : Control.values()) {
            if (other == control) break;
            x += controlW(other) + 3;
        }
        return x;
    }

    /** Rebuilds the list's lines for the current segment and search. */
    private void buildLines() {
        lines.clear();
        if (copyMode) {
            buildCopyLines();
            return;
        }
        if (!files.scanned()) {
            lines.add(text(Tr.s("screen.dynamicvillages.builder_desk.looking", "Looking for files...")));
            return;
        }
        List<BlueprintFiles.Entry> all = files.entries(
                segment == Segment.COPIED ? BlueprintFiles.Source.COPIED : BlueprintFiles.Source.FILES);
        if (all.isEmpty()) {
            if (segment == Segment.COPIED) {
                lines.add(text(Tr.s("screen.dynamicvillages.builder_desk.no_copies_help", "Nothing here yet. Click \"+ Copy a building\" below to copy one of your village's buildings. Your copies show up here.")));
            } else {
                lines.add(text(Tr.s("screen.dynamicvillages.builder_desk.no_files_help", "No building files yet. Drag .schem, .litematic or .nbt files onto this window, or put them in the \"schematics\" folder of your Minecraft folder.")));
            }
            lines.add(new Line(Kind.DROP, null, dropLabel(), ROW_H));
            lines.add(new Line(Kind.COPY, null, Tr.s("screen.dynamicvillages.builder_desk.copy_row", "+ Copy a building"), ROW_H));
            return;
        }
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<BlueprintFiles.Entry> shown = new ArrayList<>();
        List<BlueprintFiles.Entry> needed = new ArrayList<>();
        for (BlueprintFiles.Entry entry : all) {
            if (!matches(entry, q)) continue;
            shown.add(entry);
            if (needed(entry)) needed.add(entry);
        }
        if (!needed.isEmpty()) {
            lines.add(new Line(Kind.GROUP, null, Tr.s("screen.dynamicvillages.builder_desk.village_needs", "Village needs"), GROUP_H));
            for (BlueprintFiles.Entry entry : needed) lines.add(new Line(Kind.FILE, entry, "", ROW_H));
        }
        lines.add(new Line(Kind.GROUP, null, Tr.s("screen.dynamicvillages.builder_desk.all", "All"), GROUP_H));
        if (shown.isEmpty()) lines.add(text(Tr.s("screen.dynamicvillages.builder_desk.no_match_search", "Nothing matches the search.")));
        for (BlueprintFiles.Entry entry : shown) lines.add(new Line(Kind.FILE, entry, "", ROW_H));
        lines.add(new Line(Kind.DROP, null, dropLabel(), ROW_H));
        lines.add(new Line(Kind.COPY, null, Tr.s("screen.dynamicvillages.builder_desk.copy_row", "+ Copy a building"), ROW_H));
    }

    /** The drop map's strip: every file, Files then Copied, no search. */
    private void buildStrip() {
        strip.clear();
        if (!files.scanned()) {
            strip.add(stripText(Tr.s("screen.dynamicvillages.builder_desk.looking", "Looking for files...")));
            return;
        }
        for (Segment s : Segment.values()) {
            List<BlueprintFiles.Entry> all = files.entries(
                    s == Segment.COPIED ? BlueprintFiles.Source.COPIED : BlueprintFiles.Source.FILES);
            strip.add(new Line(Kind.GROUP, null, s.label.get(), GROUP_H));
            if (all.isEmpty()) {
                strip.add(stripText(s == Segment.COPIED ? Tr.s("screen.dynamicvillages.builder_desk.no_copies", "No copies yet.")
                        : Tr.s("screen.dynamicvillages.builder_desk.no_files", "No files yet. Drag some onto this window.")));
            }
            for (BlueprintFiles.Entry entry : all) strip.add(new Line(Kind.FILE, entry, "", ROW_H));
        }
    }

    private Line stripText(String value) {
        int count = Math.max(1, font.split(Component.literal(value), STRIP_W - 16).size());
        return new Line(Kind.TEXT, null, value, count * 10 + 6);
    }

    /** Copy mode: the village's buildings to pick from, then Cancel. */
    private void buildCopyLines() {
        lines.add(new Line(Kind.GROUP, null, Tr.s("screen.dynamicvillages.builder_desk.copy_building", "Copy a building"), GROUP_H));
        lines.add(text(menu.snapshot().border() != null
                ? Tr.s("screen.dynamicvillages.builder_desk.copy_pick_map", "Click a building in this list or on the map to copy it.")
                : Tr.s("screen.dynamicvillages.builder_desk.copy_pick_list", "Click a building in this list to copy it.")));
        if (menu.snapshot().border() != null) lines.add(new Line(Kind.WORLD, null, Tr.s("screen.dynamicvillages.builder_desk.copy_world", "Copy in the world"), ROW_H));
        String q = query.trim().toLowerCase(Locale.ROOT);
        int shown = 0, copyable = 0;
        for (BuilderDeskMenu.BuildingRow row : menu.snapshot().buildings()) {
            // Mines and watchtowers stay on the map but are never copied.
            if (!BuildingCopier.copyable(row.simpleClass())) continue;
            copyable++;
            if (!q.isEmpty() && !row.name().toLowerCase(Locale.ROOT).contains(q)
                    && !typeName(row.simpleClass()).toLowerCase(Locale.ROOT).contains(q)) continue;
            lines.add(new Line(Kind.BUILDING, null, row.name(), ROW_H, row));
            shown++;
        }
        if (shown == 0) {
            lines.add(text(menu.snapshot().buildings().isEmpty()
                    ? Tr.s("screen.dynamicvillages.builder_desk.no_buildings", "No buildings yet. Only buildings with a token show here.")
                    : copyable == 0 ? Tr.s("screen.dynamicvillages.builder_desk.none_to_copy", "No buildings to copy yet. Mines and watchtowers can't be copied.")
                    : Tr.s("screen.dynamicvillages.builder_desk.no_match_search", "Nothing matches the search.")));
        }
        lines.add(new Line(Kind.CANCEL, null, Tr.s("screen.dynamicvillages.builder_desk.cancel", "Cancel"), ROW_H));
    }

    private Line text(String value) {
        int count = Math.max(1, font.split(Component.literal(value), LIST_W - 16).size());
        return new Line(Kind.TEXT, null, value, count * 10 + 6);
    }

    private boolean matches(BlueprintFiles.Entry entry, String q) {
        if (q.isEmpty() || entry.name().toLowerCase(Locale.ROOT).contains(q)) return true;
        BlueprintFiles.Summary summary = files.summary(entry);
        return summary != null && summary.guess() != null
                && BlueprintRoomGuess.displayName(summary.guess()).toLowerCase(Locale.ROOT).contains(q);
    }

    /** It looks like a building type the village has none of yet. */
    private boolean needed(BlueprintFiles.Entry entry) {
        if (menu.snapshot().villageId() == null) return false;
        BlueprintFiles.Summary summary = files.summary(entry);
        if (summary == null || summary.guess() == null) return false;
        String type = BlueprintRoomGuess.buildingClassName(summary.guess());
        return type != null && !menu.snapshot().buildingTypes().contains(type);
    }

    private static int contentHeight(List<Line> list) {
        int total = 0;
        for (Line line : list) total += line.height() + (line.kind() == Kind.GROUP ? 0 : ROW_GAP);
        return total;
    }

    private int maxScroll() {
        return Math.max(0, contentHeight(lines) - (listBottom() - listTop()));
    }

    private int stripMaxScroll() {
        return Math.max(0, contentHeight(strip) - (stripBottom() - stripTop()));
    }

    /** The strip line under the mouse, or null. */
    @Nullable
    private Line stripLineAt(double mouseX, double mouseY) {
        if (!dropMap || !inside(mouseX, mouseY, left + 6, stripTop(), STRIP_W - 12, stripBottom() - stripTop())) {
            return null;
        }
        int y = stripTop() - stripScroll;
        for (Line line : strip) {
            if (mouseY >= y && mouseY < y + line.height()) return line;
            y += line.height() + (line.kind() == Kind.GROUP ? 0 : ROW_GAP);
        }
        return null;
    }

    /** The list line under the mouse, or null. */
    @Nullable
    private Line lineAt(double mouseX, double mouseY) {
        if (fullView || folded) return null;
        if (!inside(mouseX, mouseY, left + 6, listTop(), LIST_W - 12, listBottom() - listTop())) return null;
        int y = listTop() - scroll;
        for (Line line : lines) {
            if (mouseY >= y && mouseY < y + line.height()) return line;
            y += line.height() + (line.kind() == Kind.GROUP ? 0 : ROW_GAP);
        }
        return null;
    }

    // =========================================================================
    // Rendering
    // =========================================================================

    void render(GuiGraphics graphics, int left, int top, int right, int bottom, int mouseX, int mouseY) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
        cuts.clear();
        needsH = 0;
        below = below();
        carrying = carry();
        buildLines();
        scroll = Mth.clamp(scroll, 0, maxScroll());
        if (dropMap) {
            buildStrip();
            stripScroll = Mth.clamp(stripScroll, 0, stripMaxScroll());
            renderStrip(graphics, mouseX, mouseY);
        } else if (!fullView) {
            renderList(graphics, mouseX, mouseY);
        }
        renderView(graphics, mouseX, mouseY);
        renderDetails(graphics, mouseX, mouseY);
        if (dragEntry != null && dragDistance >= DRAG_SLOP) renderDragged(graphics, dragEntry, mouseX, mouseY);
    }

    /** The drop map's strip: Open folder, then the files to drag onto the map. */
    private void renderStrip(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.fill(left, top, listRight(), bottom, PANEL_DARK);
        int x = left + 6, width = STRIP_W - 12;
        renderFolderButton(graphics, x, folderY(), width, mouseX, mouseY);
        boolean bar = stripMaxScroll() > 0;
        if (bar) width -= 6;
        graphics.enableScissor(left, stripTop(), listRight(), stripBottom());
        int y = stripTop() - stripScroll;
        for (Line line : strip) {
            if (y + line.height() >= stripTop() && y < stripBottom()) {
                boolean hover = dragEntry == null && inside(mouseX, mouseY, x, Math.max(y, stripTop()), width,
                        Math.min(y + line.height(), stripBottom()) - Math.max(y, stripTop()));
                switch (line.kind()) {
                    case GROUP -> graphics.drawString(font, line.text(), x + 2, y + 3, ACCENT, false);
                    case TEXT -> {
                        int ty = y + 3;
                        for (FormattedCharSequence part : font.split(Component.literal(line.text()), STRIP_W - 16)) {
                            graphics.drawString(font, part, x + 2, ty, MUTED, false);
                            ty += 10;
                        }
                    }
                    case FILE -> renderFileRow(graphics, line.entry(), x, y, width, hover);
                    default -> { }
                }
            }
            y += line.height() + (line.kind() == Kind.GROUP ? 0 : ROW_GAP);
        }
        graphics.disableScissor();
        if (bar) {
            StorageUi.scrollbar(graphics, listRight() - 8, stripTop(), stripBottom() - stripTop(), stripScroll,
                    stripMaxScroll(), stripBottom() - stripTop());
        }
    }

    /** The small picture that follows the mouse while a strip file is dragged. */
    private void renderDragged(GuiGraphics graphics, BlueprintFiles.Entry entry, int mouseX, int mouseY) {
        String name = StorageUi.trim(font, entry.name(), 110);
        int x = mouseX + 8, y = mouseY + 8, w = 24 + font.width(name), h = 20;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 500);
        graphics.fill(x, y, x + w, y + h, PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, StorageUi.ROW_SELECTED);
        graphics.renderFakeItem(new net.minecraft.world.item.ItemStack(Items.PAPER), x + 2, y + 2);
        graphics.drawString(font, name, x + 20, y + 6, TEXT, false);
        graphics.pose().popPose();
    }

    private void renderList(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.fill(left, top, listRight(), bottom, PANEL_DARK);
        StorageUi.button(graphics, font, foldX(), foldY(), FOLD_BUTTON, FOLD_BUTTON, folded ? "»" : "«",
                inside(mouseX, mouseY, foldX(), foldY(), FOLD_BUTTON, FOLD_BUTTON), true);
        if (folded) return;
        for (Segment s : Segment.values()) {
            int sx = segmentX(s);
            StorageUi.segment(graphics, font, sx, top + SEGMENT_Y, segmentWidth(), 16, s.label.get(), segment == s,
                    inside(mouseX, mouseY, sx, top + SEGMENT_Y, segmentWidth(), 16));
        }
        if (search != null) {
            search.setPosition(left + 6, top + SEARCH_Y);
            search.setWidth(LIST_W - 12);
        }

        int x = left + 6, width = LIST_W - 12;
        boolean bar = maxScroll() > 0;
        if (bar) width -= 6;
        graphics.enableScissor(left, listTop(), listRight(), listBottom());
        int y = listTop() - scroll;
        for (Line line : lines) {
            if (y + line.height() >= listTop() && y < listBottom()) {
                boolean hover = inside(mouseX, mouseY, x, Math.max(y, listTop()), width,
                        Math.min(y + line.height(), listBottom()) - Math.max(y, listTop()));
                switch (line.kind()) {
                    case GROUP -> graphics.drawString(font, line.text(), x + 2, y + 3, ACCENT, false);
                    case TEXT -> {
                        int ty = y + 3;
                        for (FormattedCharSequence part : font.split(Component.literal(line.text()), LIST_W - 16)) {
                            graphics.drawString(font, part, x + 2, ty, MUTED, false);
                            ty += 10;
                        }
                    }
                    case FILE -> renderFileRow(graphics, line.entry(), x, y, width, hover);
                    case COPY, CANCEL, WORLD, DROP -> renderCopyRow(graphics, line.text(), x, y, width);
                    case BUILDING -> renderBuildingRow(graphics, line.building(), x, y, width, hover);
                }
            }
            y += line.height() + (line.kind() == Kind.GROUP ? 0 : ROW_GAP);
        }
        graphics.disableScissor();
        if (bar) {
            StorageUi.scrollbar(graphics, listRight() - 8, listTop(), listBottom() - listTop(), scroll, maxScroll(),
                    listBottom() - listTop());
        }
        if (fileButtons()) renderFileButtons(graphics, mouseX, mouseY);
        if (listFolderShown()) renderFolderButton(graphics, left + 6, listFolderY(), LIST_W - 12, mouseX, mouseY);
    }

    /** Rename and Delete for the picked copy; while renaming the name box and Save. */
    private void renderFileButtons(GuiGraphics graphics, int mouseX, int mouseY) {
        int y = fileButtonsY(), w = fileButtonW();
        if (renaming()) {
            if (renameBox != null) {
                renameBox.setPosition(left + 6, y);
                renameBox.setWidth(renameSaveX() - 2 - left - 6);
            }
            StorageUi.button(graphics, font, renameSaveX(), y, renameSaveW(), CONTROL_H, StorageUi.trim(font, saveLabel(), renameSaveW() - 4),
                    inside(mouseX, mouseY, renameSaveX(), y, renameSaveW(), CONTROL_H), !newName.isBlank());
            return;
        }
        StorageUi.button(graphics, font, left + 6, y, w, CONTROL_H, StorageUi.trim(font, Tr.s("screen.dynamicvillages.builder_desk.rename", "Rename"), w - 4), inside(mouseX, mouseY, left + 6, y, w, CONTROL_H),
                filing == null);
        boolean sure = sure();
        StorageUi.button(graphics, font, deleteX(), y, w, CONTROL_H, sure ? "" : StorageUi.trim(font, Tr.s("screen.dynamicvillages.builder_desk.delete", "Delete"), w - 4),
                inside(mouseX, mouseY, deleteX(), y, w, CONTROL_H), filing == null);
        if (sure) graphics.drawString(font, sureLabel(), deleteX() + (w - font.width(sureLabel())) / 2, y + 4, DENIED, false);
    }

    /** "Open folder" with a small drawn folder in front (Minecraft has no folder item). */
    private void renderFolderButton(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        boolean hover = inside(mouseX, mouseY, x, y, width, FOLDER_H);
        graphics.fill(x, y, x + width, y + FOLDER_H, hover ? StorageUi.BUTTON_HOVER_BORDER : PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + width - 1, y + FOLDER_H - 1, hover ? StorageUi.ROW_HOVER : StorageUi.ROW);
        String label = StorageUi.trim(font, folderLabel(), width - 26);
        int ix = x + (width - 20 - font.width(label)) / 2, iy = y + 2;
        // The back with its tab, then the front a little lower and lighter, with a bright top edge.
        graphics.fill(ix + 1, iy + 3, ix + 7, iy + 5, FOLDER_BACK);
        graphics.fill(ix + 1, iy + 5, ix + 15, iy + 14, FOLDER_BACK);
        graphics.fill(ix + 1, iy + 7, ix + 15, iy + 14, FOLDER_FRONT);
        graphics.fill(ix + 1, iy + 7, ix + 15, iy + 8, FOLDER_EDGE);
        graphics.drawString(font, label, ix + 20, y + 6, TEXT, false);
    }

    private void renderFileRow(GuiGraphics graphics, BlueprintFiles.Entry entry, int x, int y, int width,
                               boolean hover) {
        StorageUi.row(graphics, x, y, width, ROW_H, entry.equals(selected), hover);
        graphics.drawString(font, StorageUi.trim(font, entry.name(), width - 8), x + 4, y + 3, TEXT, false);
        BlueprintFiles.Summary summary = files.summary(entry);
        String detail;
        int color = MUTED;
        if (summary == null) {
            detail = entry.tooBig() ? Tr.s("screen.dynamicvillages.builder_desk.too_big", "Too big") : files.willRead(entry) ? Tr.s("screen.dynamicvillages.builder_desk.reading", "Reading...") : entry.folder();
        } else if (summary.error() != null) {
            detail = entry.tooBig() ? Tr.s("screen.dynamicvillages.builder_desk.too_big", "Too big") + " · " + BuilderWords.megabytes(entry.bytes())
                    : Tr.s("screen.dynamicvillages.builder_desk.cant_read", "Can't read");
            color = DENIED;
        } else {
            detail = BlueprintRoomGuess.displayName(summary.guess()) + " · " + summary.sizeX() + "×"
                    + summary.sizeZ();
            // Two files of one name in two folders look the same otherwise.
            if (!entry.subfolder().isEmpty()) detail += " · " + entry.subfolder();
        }
        graphics.drawString(font, StorageUi.trim(font, detail, width - 8), x + 4, y + 13, color, false);
    }

    private void renderBuildingRow(GuiGraphics graphics, @Nullable BuilderDeskMenu.BuildingRow row, int x, int y,
                                   int width, boolean hover) {
        if (row == null) return;
        StorageUi.row(graphics, x, y, width, ROW_H, row.id().equals(copyBuilding), hover);
        graphics.drawString(font, StorageUi.trim(font, row.name(), width - 8), x + 4, y + 3, TEXT, false);
        int sx = row.shellMax().getX() - row.shellMin().getX() + 1, sz = row.shellMax().getZ() - row.shellMin().getZ() + 1;
        String detail = Tr.s("screen.dynamicvillages.builder_desk.building_row", "%s · room %s", typeName(row.simpleClass()), sx + "×" + sz);
        graphics.drawString(font, StorageUi.trim(font, detail, width - 8), x + 4, y + 13, MUTED, false);
    }

    /** The dashed rows: "Place on the map" and "+ Copy a building" in the lists, "Cancel" while copying. */
    private void renderCopyRow(GuiGraphics graphics, String label, int x, int y, int width) {
        for (int dx = 0; dx < width; dx += 5) {
            int end = Math.min(x + dx + 3, x + width);
            graphics.fill(x + dx, y, end, y + 1, PANEL_BORDER);
            graphics.fill(x + dx, y + ROW_H - 1, end, y + ROW_H, PANEL_BORDER);
        }
        for (int dy = 0; dy < ROW_H; dy += 5) {
            int end = Math.min(y + dy + 3, y + ROW_H);
            graphics.fill(x, y + dy, x + 1, end, PANEL_BORDER);
            graphics.fill(x + width - 1, y + dy, x + width, end, PANEL_BORDER);
        }
        graphics.drawCenteredString(font, label, x + width / 2, y + (ROW_H - 8) / 2, MUTED);
    }

    private void renderView(GuiGraphics graphics, int mouseX, int mouseY) {
        boolean villageView = villageShown(), list = blocksShown();
        BlueprintMaterials.Result materials = copyMode || loaded == null ? null : loaded.materials();
        stock = materials == null ? null : storage.of(loaded, materials, below);
        if (list) {
            graphics.fill(viewLeft() - 1, viewTop() - 1, viewRight() + 1, viewBottom() + 1, PANEL_BORDER);
            graphics.fill(viewLeft(), viewTop(), viewRight(), viewBottom(), StorageUi.VIEW);
            blockList.render(graphics, font, loaded.entry(), loaded, loaded.swap(), outdated(), materials, stock, menu.freeBy(), storage.ordersBefore(),
                    viewLeft() + 4, switchY() + CONTROL_H + 3, viewRight() - 4, viewBottom() - 3, mouseX, mouseY);
        } else if (villageView) {
            VillageModelView model = village();
            model.setViewport(viewLeft(), viewTop(), viewRight(), viewBottom());
            if (!copyMode && dragEntry == null && !overMapButton(mouseX, mouseY)) model.hover(mouseX, mouseY);
            model.render(graphics);
        } else {
            preview.setViewport(viewLeft(), viewTop(), viewRight(), viewBottom());
            preview.render(graphics);
        }
        // Overlay above the model's depth band, so it never hides behind blocks.
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 400);
        if (villageView) {
            renderVillageOverlay(graphics, village(), mouseX, mouseY);
        } else if (!list) {
            renderPreviewOverlay(graphics, mouseX, mouseY);
        }
        for (Side side : sides()) {
            StorageUi.segment(graphics, font, switchX(side), switchY(), sideW(side), CONTROL_H, StorageUi.trim(font, side.label.get(), sideW(side) - 4), side() == side,
                    sideAt(mouseX, mouseY) == side);
        }
        if (dropMap) renderDropLine(graphics);
        renderFullButton(graphics, mouseX, mouseY);
        graphics.pose().popPose();
    }

    /** Over the drop map, where the switch would be: the help line, or for a while what a drop did. */
    private List<Part> dropLine() {
        boolean note = dropMessage != null && System.currentTimeMillis() < dropMessageUntil;
        String noMap = noMap(menu);
        return List.of(note ? new Part(dropMessage, dropMessageColor)
                : new Part(noMap == null
                ? Tr.s("screen.dynamicvillages.builder_desk.drop_help", "Drag a building onto the map. You can also drag files from your computer onto this window.")
                : noMap + " " + Tr.s("screen.dynamicvillages.builder_desk.drop_still", "Files you drag here still go in the list."), TEXT));
    }

    private int dropLineWidth() {
        return Math.max(40, resetX() - viewLeft() - 12);
    }

    private void renderDropLine(GuiGraphics graphics) {
        flow(graphics, dropLine(), viewLeft() + 5, switchY() + 2, dropLineWidth(), TEXT_ROWS);
    }

    /** Where the view's notice line starts: under the switch, or under the drop map's help. */
    private int statusY() {
        int under = dropMap ? 5 + TEXT_ROW * Math.min(TEXT_ROWS, rowsOf(dropLine(), dropLineWidth())) : 0;
        return switchY() + Math.max(CONTROL_H + 5, under);
    }

    // =========================================================================
    // Text that has to fit
    // =========================================================================

    /** The rows {@link #flow} needs for all of it. */
    private int rowsOf(List<Part> parts, int width) {
        return flow(null, parts, 0, 0, width, Integer.MAX_VALUE);
    }

    /**
     * Draws the parts one after the other, a dot between two, going on in the next row where a word doesn't fit.
     * What is left after {@code rows} rows ends in "..." and is told on hover. Returns the rows used.
     */
    private int flow(@Nullable GuiGraphics graphics, List<Part> parts, int x, int y, int width, int rows) {
        if (parts.isEmpty() || rows <= 0) return 0;
        int row = 0, used = 0;
        boolean cut = false;
        fill:
        for (Part part : parts) {
            boolean first = true;
            for (String word : part.text().split(" ")) {
                String lead = used == 0 ? "" : first ? " · " : " ";
                first = false;
                if (used > 0 && used + font.width(lead) + font.width(word) > width) {
                    if (row + 1 >= rows) {
                        if (graphics != null) {
                            graphics.drawString(font, "...", x + used, y + row * TEXT_ROW, part.color(), false);
                        }
                        cut = true;
                        break fill;
                    }
                    row++;
                    used = 0;
                    lead = "";
                }
                String shown = StorageUi.trim(font, word, width);
                cut |= !shown.equals(word);
                if (graphics != null) {
                    graphics.drawString(font, lead, x + used, y + row * TEXT_ROW, MUTED, false);
                    graphics.drawString(font, shown, x + used + font.width(lead), y + row * TEXT_ROW, part.color(), false);
                }
                used += font.width(lead) + font.width(shown);
            }
        }
        if (cut && graphics != null) cuts.add(new Cut(x, y, width, (row + 1) * TEXT_ROW, joined(parts)));
        return row + 1;
    }

    private static String joined(List<Part> parts) {
        return parts.stream().map(Part::text).collect(java.util.stream.Collectors.joining(" · "));
    }

    /** All of a text that was cut short, when the mouse is on it. */
    @Nullable
    private List<Component> cutTooltip(double mouseX, double mouseY) {
        for (Cut cut : cuts) {
            if (!inside(mouseX, mouseY, cut.x(), cut.y(), cut.width(), cut.height())) continue;
            List<Component> out = new ArrayList<>();
            for (var line : font.getSplitter().splitLines(cut.full(), 200, net.minecraft.network.chat.Style.EMPTY)) {
                out.add(Component.literal(line.getString()));
            }
            return out;
        }
        return null;
    }

    /** An eye of ender opens the full view, a barrier closes it. */
    private void renderFullButton(GuiGraphics graphics, int mouseX, int mouseY) {
        iconButton(graphics, fullX(), fullY(), fullView ? Items.BARRIER : Items.ENDER_EYE, fullView, mouseX, mouseY);
    }

    /** Back to seeing all of it: a compass, with words beside it where there is room. */
    private void renderReset(GuiGraphics graphics, int mouseX, int mouseY) {
        if (resetSmall()) {
            iconButton(graphics, resetX(), resetY(), Items.COMPASS, false, mouseX, mouseY);
        } else {
            BuilderDeskScreen.headerButton(graphics, font, resetX(), resetY(), resetWidth(), Items.COMPASS,
                    resetLabel(), false, inside(mouseX, mouseY, resetX(), resetY(), resetWidth(), 20));
        }
    }

    /** A square button with only an icon. */
    private static void iconButton(GuiGraphics graphics, int x, int y, net.minecraft.world.item.Item icon, boolean on,
                                   int mouseX, int mouseY) {
        boolean hover = inside(mouseX, mouseY, x, y, FULL_BUTTON, FULL_BUTTON);
        graphics.fill(x, y, x + FULL_BUTTON, y + FULL_BUTTON, hover ? StorageUi.BUTTON_HOVER_BORDER : PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + FULL_BUTTON - 1, y + FULL_BUTTON - 1,
                on ? StorageUi.ROW_SELECTED : hover ? StorageUi.ROW_HOVER : StorageUi.ROW);
        graphics.renderFakeItem(new net.minecraft.world.item.ItemStack(icon), x + 2, y + 2);
    }

    private void renderVillageOverlay(GuiGraphics graphics, VillageModelView model, int mouseX, int mouseY) {
        int cx = (viewLeft() + viewRight()) / 2, cy = (viewTop() + viewBottom()) / 2;
        if (!model.ready()) {
            graphics.drawCenteredString(font, Tr.s("screen.dynamicvillages.builder_desk.drawing_percent", "Drawing the village... %s%%", (int) (model.progress() * 100)),
                    cx, cy - 4, MUTED);
            return;
        }
        model.renderLabels(graphics, font);
        renderReset(graphics, mouseX, mouseY);
        renderLayers(graphics, model, mouseX, mouseY);
        if (copyMode) {
            List<Part> hint = copyHeader == null ? List.of(new Part(Tr.s("screen.dynamicvillages.builder_desk.hint_copy", "Click a building to copy it"), MUTED))
                    : List.of(new Part(Tr.s("screen.dynamicvillages.builder_desk.hint_box", "The green box is what gets copied"), MUTED),
                            new Part(Tr.s("screen.dynamicvillages.builder_desk.hint_other", "click another building to copy that one"), MUTED));
            int hintW = fullX() - viewLeft() - 10, rows = Math.min(3, rowsOf(hint, hintW));
            flow(graphics, hint, viewLeft() + 5, viewBottom() - 2 - rows * TEXT_ROW, hintW, rows);
            drawMapStatus(graphics, model.layerNote());
            return;
        }
        for (Control control : Control.values()) {
            int x = controlX(control), w = controlW(control);
            StorageUi.button(graphics, font, x, controlY(), w, CONTROL_H, StorageUi.trim(font, control.label.get(), w - 4),
                    inside(mouseX, mouseY, x, controlY(), w, CONTROL_H), model.shape() != null);
        }
        if (landShown()) {
            for (Land land : Land.values()) {
                StorageUi.segment(graphics, font, landX(land), landY(), landW(land), CONTROL_H, StorageUi.trim(font, land.label.get(), landW(land) - 4), land() == land,
                        landAt(mouseX, mouseY) == land);
            }
        }
        if (model.shape() != null) {
            String hint = model.picked() ? Tr.s("screen.dynamicvillages.builder_desk.arrows", "Arrow keys move it") : pickSpot();
            int hintX = fullX() - 6 - font.width(hint);
            if (hintX > controlX(Control.DOWN) + controlW(Control.DOWN) + 6) {
                graphics.drawString(font, hint, hintX, controlY() + 4, model.picked() ? MUTED : GOLD, false);
            }
        }
        BlueprintGhost.Shape shape = model.shape();
        String status = model.busy() ? Tr.s("screen.dynamicvillages.builder_desk.rotating", "Rotating...")
                : shape != null && !shape.realBlocks() ? Tr.s("screen.dynamicvillages.builder_desk.shows_boxes", "Too big to show every block, so it shows as boxes")
                : model.detailProgress() >= 0 ? Tr.s("screen.dynamicvillages.builder_desk.loading_percent", "Loading the blocks... %s%%", (int) (model.detailProgress() * 100))
                : model.cutShort() ? Tr.s("screen.dynamicvillages.builder_desk.map_too_big", "The village is too big to show whole, so its edge is missing")
                : model.waitingPieces() > 0 ? Tr.s("screen.dynamicvillages.builder_desk.too_far", "Parts of the village are too far away to show")
                : model.layerNote();
        drawMapStatus(graphics, status);
    }

    /** The view's one notice, in the top-left corner under the switch and Reset view. */
    private void drawMapStatus(GuiGraphics graphics, @Nullable String status) {
        if (status == null) return;
        flow(graphics, List.of(new Part(status, MUTED)), viewLeft() + 5, statusY(), viewRight() - viewLeft() - 10, 2);
    }

    private void renderLayers(GuiGraphics graphics, VillageModelView model, int mouseX, int mouseY) {
        int x = layerX();
        StorageUi.button(graphics, font, x, layerUpY(), LAYER_W, 18, "\u25B2",
                inside(mouseX, mouseY, x, layerUpY(), LAYER_W, 18), model.layerCut());
        boolean cut = model.layerCut();
        StorageUi.button(graphics, font, x, layerLabelY(), LAYER_W, 16, model.layerLabel(),
                inside(mouseX, mouseY, x, layerLabelY(), LAYER_W, 16), true);
        if (cut) graphics.fill(x + 1, layerLabelY() + 14, x + LAYER_W - 1, layerLabelY() + 15, ACCENT);
        StorageUi.button(graphics, font, x, layerDownY(), LAYER_W, 18, "\u25BC",
                inside(mouseX, mouseY, x, layerDownY(), LAYER_W, 18), true);
    }

    /** A click on the Layers column; true when it took the click. */
    private boolean clickLayers(VillageModelView model, double mouseX, double mouseY) {
        int x = layerX();
        boolean fine = net.minecraft.client.gui.screens.Screen.hasShiftDown();
        if (inside(mouseX, mouseY, x, layerUpY(), LAYER_W, 18)) {
            model.layerStep(1, fine);
            return true;
        }
        if (inside(mouseX, mouseY, x, layerDownY(), LAYER_W, 18)) {
            model.layerStep(-1, fine);
            return true;
        }
        if (inside(mouseX, mouseY, x, layerLabelY(), LAYER_W, 16)) {
            model.layerReset();
            return true;
        }
        return false;
    }

    private void renderPreviewOverlay(GuiGraphics graphics, int mouseX, int mouseY) {
        int cx = (viewLeft() + viewRight()) / 2, cy = (viewTop() + viewBottom()) / 2;
        BlueprintPreviewView.Prepared shown = preview.shown();
        if (selected == null && (copyMode || dropMap)) {
            graphics.drawCenteredString(font, Tr.s("screen.dynamicvillages.builder_desk.pick_left", "Pick a building on the left."), cx, cy - 4, MUTED);
        } else if (selected == null) {
            renderHowTo(graphics);
        } else if (loading != null) {
            graphics.drawCenteredString(font, copyMode ? Tr.s("screen.dynamicvillages.builder_desk.reading_copy", "Reading the copy...") : Tr.s("screen.dynamicvillages.builder_desk.reading_file", "Reading the file..."), cx, cy - 4,
                    MUTED);
        } else if (shown == null && loaded != null && loaded.error() != null) {
            graphics.drawCenteredString(font, Tr.s("screen.dynamicvillages.builder_desk.no_preview", "No preview"), cx, cy - 4, MUTED);
        }
        if (shown != null) {
            renderReset(graphics, mouseX, mouseY);
            graphics.drawString(font, Tr.s("screen.dynamicvillages.builder_desk.spin", "Drag to spin it · scroll to zoom"), viewLeft() + 5, viewBottom() - 12, MUTED,
                    false);
            preview.renderLayers(graphics, font, mouseX, mouseY);
            String note = preview.layerNote();
            if (note != null || shown.capped()) {
                // Under the switch when it shows; a layer being drawn says so first.
                int y = switchVisible() || dropMap ? statusY() : viewTop() + 6;
                graphics.drawString(font, note != null ? note : Tr.s("screen.dynamicvillages.builder_desk.capped", "Too big: showing %s of %s blocks", BuilderWords.n(shown.cells().length), BuilderWords.n(shown.shellCount())),
                        viewLeft() + 5, y, MUTED, false);
            }
        }
    }

    /** While nothing is picked the empty view says how it goes, as big as it fits. */
    private void renderHowTo(GuiGraphics graphics) {
        String[] steps = {fullView ? Tr.s("screen.dynamicvillages.builder_desk.step1_full", "Close this view with F and pick a building.")
                : folded ? Tr.s("screen.dynamicvillages.builder_desk.step1_folded", "Open the list on the left and pick a building.") : Tr.s("screen.dynamicvillages.builder_desk.step1", "Pick a building on the left or in Themes."),
                Tr.s("screen.dynamicvillages.builder_desk.step2", "Click the map where it should go."),
                Tr.s("screen.dynamicvillages.builder_desk.step3", "Press Build. The Builder takes the blocks from village storage.")};
        int roomW = viewRight() - viewLeft() - 24, roomH = viewBottom() - viewTop() - 28;
        int numberW = font.width("1. "), gap = 6;
        // The text's pixels stay whole ones: the scale goes in steps of one screen pixel.
        int gui = Math.max(1, (int) Minecraft.getInstance().getWindow().getGuiScale());
        for (int pixel = gui * 2; pixel >= gui; pixel--) {
            float scale = pixel / (float) gui;
            int textW = Math.max(40, (int) (roomW / scale) - numberW), height = -gap, widest = 0;
            List<List<FormattedCharSequence>> texts = new ArrayList<>();
            for (String step : steps) {
                List<FormattedCharSequence> rows = font.split(Component.literal(step), textW);
                texts.add(rows);
                height += rows.size() * TEXT_ROW + gap;
                for (FormattedCharSequence row : rows) widest = Math.max(widest, font.width(row));
            }
            if (height * scale > roomH && pixel > gui) continue;
            graphics.pose().pushPose();
            graphics.pose().translate((viewLeft() + viewRight() - (numberW + widest) * scale) / 2,
                    (viewTop() + viewBottom() - height * scale) / 2, 0);
            graphics.pose().scale(scale, scale, 1);
            int y = 0;
            for (int i = 0; i < steps.length; i++) {
                graphics.drawString(font, (i + 1) + ".", 0, y, ACCENT, false);
                for (FormattedCharSequence row : texts.get(i)) {
                    graphics.drawString(font, row, numberW, y, TEXT, false);
                    y += TEXT_ROW;
                }
                y += gap;
            }
            graphics.pose().popPose();
            return;
        }
    }

    private void renderDetails(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = listRight() + GAP, y = detailsTop();
        graphics.fill(x, y, right, bottom, PANEL_DARK);
        if (copyMode) {
            renderCopyDetails(graphics, mouseX, mouseY);
            return;
        }
        int textX = x + 8, textW = (dropMap ? closeX() : buttonsX()) - 8 - textX;
        int bx = buttonsX(), bw = buttonsW();
        StorageUi.button(graphics, font, bx, buildY(), bw, BUTTON_H, buildLabel(),
                inside(mouseX, mouseY, bx, buildY(), bw, BUTTON_H), canOrder());
        StorageUi.button(graphics, font, bx, worldY(), bw, BUTTON_H, worldLabel(),
                inside(mouseX, mouseY, bx, worldY(), bw, BUTTON_H), canTakePlan());
        if (dropMap) {
            StorageUi.button(graphics, font, closeX(), buildY(), closeW(), BUTTON_H, closeLabel(),
                    inside(mouseX, mouseY, closeX(), buildY(), closeW(), BUTTON_H), true);
        }
        int nameY = y + 5, textY = y + 17;
        if (selected == null) {
            // How it goes stands large in the empty view; over the drop map it has to be here.
            Part said = answer();
            Part text = said != null ? said : savedMessage != null ? new Part(savedMessage, ACCENT)
                    : noMap(menu) != null ? new Part(noMap(menu), GOLD)
                    : dropMap ? new Part(Tr.s("screen.dynamicvillages.builder_desk.drop_next", "Drag a building from the left onto the map. Turn it with Rotate and Flip, then press Build."), TEXT)
                    : new Part(Tr.s("screen.dynamicvillages.builder_desk.nothing_picked", "Nothing is picked yet."), MUTED);
            flow(graphics, List.of(text), textX, nameY, textW, TEXT_ROWS + 1);
            return;
        }
        Blueprint blueprint = loaded == null ? null : loaded.blueprint();
        String name = blueprint != null ? blueprint.name() : selected.name();
        if (blueprint == null) {
            renderName(graphics, name, "", List.of(), textX, nameY, textW);
            flow(graphics, List.of(loaded == null ? new Part(Tr.s("screen.dynamicvillages.builder_desk.reading_file", "Reading the file..."), MUTED)
                    : new Part(loaded.error() == null ? Tr.s("screen.dynamicvillages.builder_desk.file_unreadable", "This file can't be read.") : loaded.error(), DENIED)),
                    textX, textY, textW, TEXT_ROWS);
            return;
        }
        TokenType guess = loaded.guess();
        String size = blueprint.sizeX() + "×" + blueprint.sizeY() + "×" + blueprint.sizeZ();
        boolean sizeBeside = font.width(name + "  " + size) <= textW;
        List<Part> looks = new ArrayList<>();
        if (!sizeBeside) looks.add(new Part(size, MUTED));
        looks.add(guess == null ? new Part(Tr.s("screen.dynamicvillages.builder_desk.looks_like_none", "Doesn't look like a village building"), MUTED)
                : new Part(Tr.s("screen.dynamicvillages.builder_desk.looks_like", "Looks like: %s", BlueprintRoomGuess.displayName(guess)), ACCENT));
        BlueprintMaterials.Result materials = loaded.materials();
        List<Part> needs = new ArrayList<>();
        needs.add(new Part(Tr.s("screen.dynamicvillages.builder_desk.needs", "Needs %s blocks", BuilderWords.n((materials == null ? 0 : materials.total()) + below)), MUTED));
        if (below > 0) needs.add(new Part(Tr.s("screen.dynamicvillages.builder_desk.needs_under", "%s of them under it", BuilderWords.n(below)), MUTED));
        int unknown = blueprint.unknownBlockCount();
        if (stock != null && unknown == 0) {
            if (stock.enough()) {
                needs.add(new Part(Tr.s("screen.dynamicvillages.builder_desk.storage_all", "storage has them all"), ACCENT));
            } else if (stock.covered()) {
                needs.add(new Part(Tr.s("screen.dynamicvillages.builder_desk.storage_makes", "storage has %s, the Builder can make the rest", BuilderWords.n(stock.have())), ACCENT));
            } else {
                needs.add(new Part(storage.ordersBefore() ? Tr.s("screen.dynamicvillages.builder_desk.storage_spare", "storage has %s to spare", BuilderWords.n(stock.have()))
                        : Tr.s("screen.dynamicvillages.builder_desk.storage_has", "storage has %s", BuilderWords.n(stock.have())), GOLD));
                if (stock.makes() > 0) needs.add(new Part(Tr.s("screen.dynamicvillages.builder_desk.can_make", "the Builder can make %s", BuilderWords.n(stock.makes())), GOLD));
            }
        }
        if (unknown > 0) {
            needs.add(new Part(blueprint.fromNewerGame()
                    ? Tr.s("screen.dynamicvillages.builder_desk.newer_blocks", "%s blocks from a newer Minecraft left out", BuilderWords.n(unknown))
                    : Tr.s("screen.dynamicvillages.builder_desk.other_mods", "%s blocks from other mods left out", BuilderWords.n(unknown)), GOLD));
        }
        if (carrying > 0) {
            needs.add(new Part(Tr.s("screen.dynamicvillages.builder_desk.you_carry", "you carry %s", BuilderWords.n(carrying)), TEXT));
            StorageUi.tickBox(graphics, font, tickX(), tickY(), BuilderPlanScreen.giveLabel(), give,
                    overTick(mouseX, mouseY));
        }
        Part said = answer();
        boolean answered = said != null;
        List<Part> spot = answered ? List.of(said)
                : village != null && (villageShown() || village.picked()) ? placementParts(village)
                : noMap(menu) != null ? List.of(new Part(noMap(menu), GOLD)) : List.of();
        // Four rows under the name. First come what the order or the spot has to say, then the blocks, then what
        // it looks like; rows nobody took go to who could use more. What gets none is told on hovering the name.
        int spotAll = rowsOf(spot, textW), needsAll = rowsOf(needs, textW);
        int spotRows = Math.min(answered ? TEXT_ROWS : 2, spotAll);
        int needsRows = Math.min(Math.min(2, TEXT_ROWS - spotRows), needsAll);
        int looksRows = Math.min(TEXT_ROWS - spotRows - needsRows, rowsOf(looks, textW));
        spotRows = Math.min(spotAll, TEXT_ROWS - needsRows - looksRows);
        needsRows = Math.min(needsAll, TEXT_ROWS - spotRows - looksRows);
        List<Part> left = new ArrayList<>();
        if (looksRows == 0) left.addAll(looks);
        if (needsRows == 0) left.addAll(needs);
        renderName(graphics, name, sizeBeside ? size : "", left, textX, nameY, textW);
        int row = flow(graphics, looks, textX, textY, textW, looksRows);
        needsY = textY + row * TEXT_ROW;
        needsH = needsRows * TEXT_ROW;
        row += flow(graphics, needs, textX, needsY, textW, needsRows);
        flow(graphics, spot, textX, textY + row * TEXT_ROW, textW, spotRows);
    }

    /** The picked building's name, its size beside it; hovering it tells what was cut and what found no row. */
    private void renderName(GuiGraphics graphics, String name, String size, List<Part> left, int x, int y, int width) {
        String shown = StorageUi.trim(font, name, width);
        graphics.drawString(font, shown, x, y, TEXT, false);
        if (!size.isEmpty()) graphics.drawString(font, "  " + size, x + font.width(shown), y, MUTED, false);
        if (shown.equals(name) && left.isEmpty()) return;
        List<Part> all = new ArrayList<>(List.of(new Part(name, TEXT)));
        all.addAll(left);
        cuts.add(new Cut(x, y - 1, width, TEXT_ROW, joined(all)));
    }

    /** Copy mode: name box, size and blocks, messages, the side buttons, and Save. */
    private void renderCopyDetails(GuiGraphics graphics, int mouseX, int mouseY) {
        int y = detailsTop();
        int textX = listRight() + GAP + 8, textW = saveX() - 8 - textX;
        boolean saveHover = inside(mouseX, mouseY, saveX(), saveY(), BUILD_W, BUTTON_H);
        StorageUi.button(graphics, font, saveX(), saveY(), BUILD_W, BUTTON_H, StorageUi.trim(font, saveLabel(), BUILD_W - 4), saveHover, canSave());
        if (copyHeader == null) {
            // Once the answer is there, only what it says: why there is no copy.
            String first = copyBuilding == null && copyPick == null ? Tr.s("screen.dynamicvillages.builder_desk.pick_left", "Pick a building on the left.")
                    : pendingRequest >= 0 || resend || copyMessage == null ? Tr.s("screen.dynamicvillages.builder_desk.copying", "Copying...") : null;
            int rows = first == null ? 0 : flow(graphics, List.of(new Part(first, MUTED)), textX, y + 5, textW, 2);
            if (copyMessage != null) {
                flow(graphics, List.of(new Part(copyMessage, copyMessageColor)), textX, y + 7 + rows * TEXT_ROW, textW,
                        TEXT_ROWS + 1 - rows);
            }
            return;
        }
        graphics.drawString(font, nameLabel(), textX, y + 8, MUTED, false);
        if (nameBox != null) {
            nameBox.setPosition(nameX(), y + 4);
            nameBox.setWidth(nameWidth());
        }
        String size = copySizeLine(copyHeader);
        graphics.drawString(font, size, textX, y + 25, TEXT, false);
        String note = pendingRequest >= 0 || resend ? Tr.s("screen.dynamicvillages.builder_desk.updating", "Updating...") : copyMessage;
        int noteColor = pendingRequest >= 0 || resend ? MUTED : copyMessageColor;
        if (note != null) {
            int nx = textX + font.width(size) + 8;
            flow(graphics, List.of(new Part(note, noteColor)), nx, y + 25, right - 8 - nx, 1);
        }
        for (CopyControl control : CopyControl.values()) {
            int cx = copyControlX(control), w = copyControlW(control);
            if (!copyControlShown(control)) break;
            StorageUi.button(graphics, font, cx, copyControlY(), w, CONTROL_H, StorageUi.trim(font, copyControlLabel(control), w - 4),
                    inside(mouseX, mouseY, cx, copyControlY(), w, CONTROL_H), true);
        }
    }

    /** Clash and border state of the ghost and where it faces; what is wrong with the spot comes first. */
    private List<Part> placementParts(VillageModelView model) {
        if (!model.ready()) return List.of(new Part(Tr.s("screen.dynamicvillages.builder_desk.drawing", "Drawing the village..."), MUTED));
        VillageModelView.Check check = model.check();
        if (check == null) {
            return List.of(model.busy() ? new Part(Tr.s("screen.dynamicvillages.builder_desk.rotating", "Rotating..."), MUTED) : new Part(pickSpot(), GOLD));
        }
        List<Part> out = new ArrayList<>();
        if (!model.picked()) out.add(new Part(pickSpot(), GOLD));
        if (check.clash() != null) out.add(new Part(BuilderWords.clash(check.clash()), DENIED));
        if (check.orderName() != null) out.add(new Part(Tr.s("screen.dynamicvillages.builder_desk.overlaps", "Overlaps an order: %s", check.orderName()), DENIED));
        if (!check.insideBorder()) out.add(new Part(BuilderWords.outside(), DENIED));
        if (!check.insideWorld()) out.add(new Part(Tr.s("screen.dynamicvillages.builder_desk.out_of_world", "Sticks out of the world"), DENIED));
        if (check.coversPath()) out.add(new Part(Tr.s("screen.dynamicvillages.builder_desk.blocks_path", "Blocks a path"), GOLD));
        // On a spot it can't have, what he would dig there says nothing.
        GroundScan ground = model.ground();
        if (out.stream().noneMatch(part -> part.color() == DENIED) && !ground.busy()) {
            out.add(new Part(ground.line(), ground.any() ? GOLD : MUTED));
            if (ground.openLine() != null) out.add(new Part(ground.openLine(), GOLD));
        }
        int lift = model.lift();
        if (lift != 0) {
            out.add(new Part(lift > 0 ? Tr.s("screen.dynamicvillages.builder_desk.above_ground", "%s above the ground", lift)
                    : Tr.s("screen.dynamicvillages.builder_desk.below_ground", "%s below the ground", -lift), TEXT));
        }
        if (check.insideBorder()) out.add(new Part(Tr.s("screen.dynamicvillages.builder_desk.inside", "Inside the village"), ACCENT));
        out.add(new Part(BuilderWords.faces(model.facing(), model.mirrored()), MUTED));
        return out;
    }

    private static String pickSpot() {
        return Tr.s("screen.dynamicvillages.builder_desk.pick_spot", "Click the map to pick the spot");
    }

    /** One of the buttons that lie over the map: the building does not follow the mouse there. */
    private boolean overMapButton(double mouseX, double mouseY) {
        if (sideAt((int) mouseX, (int) mouseY) != null || landAt(mouseX, mouseY) != null) return true;
        if (inside(mouseX, mouseY, resetX(), resetY(), resetWidth(), 20) || inside(mouseX, mouseY, fullX(), fullY(), FULL_BUTTON, FULL_BUTTON)) return true;
        if (inside(mouseX, mouseY, layerX(), layerUpY(), LAYER_W, layerDownY() + 18 - layerUpY())) return true;
        for (Control control : Control.values()) {
            if (inside(mouseX, mouseY, controlX(control), controlY(), controlW(control), CONTROL_H)) return true;
        }
        return false;
    }

    /** Tooltip lines for what is under the mouse, or null. */
    @Nullable
    List<Component> tooltip(int mouseX, int mouseY) {
        if (dragEntry != null && dragDistance >= DRAG_SLOP) return null;
        if (!villageShown() && !blocksShown() && preview.overLayers(mouseX, mouseY)) return preview.layersTooltip();
        if (dropMap) {
            List<Component> strip = stripTooltip(mouseX, mouseY);
            if (strip != null) return strip;
        }
        if (!fullView && inside(mouseX, mouseY, foldX(), foldY(), FOLD_BUTTON, FOLD_BUTTON)) {
            return folded ? BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.show_list", "Show the list"), Tr.s("screen.dynamicvillages.builder_desk.show_list_tip", "Brings the list of buildings back."))
                    : BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.hide_list", "Hide the list"), Tr.s("screen.dynamicvillages.builder_desk.hide_list_tip", "Gives the map more room."));
        }
        if (!fullView && !folded && listFolderShown()
                && inside(mouseX, mouseY, left + 6, listFolderY(), LIST_W - 12, FOLDER_H)) {
            return folderTooltip();
        }
        if (fileButtons() && inside(mouseX, mouseY, left + 6, fileButtonsY(), LIST_W - 12, CONTROL_H)) {
            return fileButtonsTooltip(mouseX);
        }
        if (inside(mouseX, mouseY, fullX(), fullY(), FULL_BUTTON, FULL_BUTTON)) {
            return fullView
                    ? BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.close_full", "Close full view"), Tr.s("screen.dynamicvillages.builder_desk.close_full_tip", "Back to the desk with the list.\nKey: F or Esc"))
                    : BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.full_view", "Full view"),
                            Tr.s("screen.dynamicvillages.builder_desk.full_view_tip", "Shows the map over the whole window.\nHandy with a big GUI scale.\nKey: F"));
        }
        if (villageShown() && village != null && village.ready() && mouseX >= layerX() && mouseX < layerX() + LAYER_W
                && mouseY >= layerUpY() && mouseY < layerDownY() + 18) {
            List<Component> out = BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.layers", "Layers"), village.layerCut()
                    ? Tr.s("screen.dynamicvillages.builder_desk.layers_cut", "Everything above Y%s is cut off.", village.cutY())
                    : Tr.s("screen.dynamicvillages.builder_desk.layers_tip", "Cuts off the top so you can look\ninside houses, caves and mines."));
            return BuilderWords.grey(out, Tr.s("screen.dynamicvillages.builder_desk.layers_keys", "Arrows: one floor up or down.\nHold Shift for one block. Middle: see it all."));
        }
        if (copyMode) {
            List<Component> copy = copyTooltip(mouseX, mouseY);
            if (copy != null) return copy;
        }
        if (!copyMode && inside(mouseX, mouseY, buttonsX(), worldY(), buttonsW(), BUTTON_H)) {
            List<Component> out = BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.preview_world_title", "Preview in the world"),
                    Tr.s("screen.dynamicvillages.builder_desk.preview_world_tip", "Gives you a plan to hold in your hand.\nLook at the ground to see the building there.\nRight click to set it down, then order it."));
            if (noMap(menu) != null) {
                out.addAll(noMapTooltip(menu));
            } else if (!canTakePlan()) {
                notReady(out);
            }
            return out;
        }
        if (overTick(mouseX, mouseY)) return BuilderPlanScreen.giveTooltip();
        if (!copyMode && inside(mouseX, mouseY, buttonsX(), buildY(), buttonsW(), BUTTON_H)) {
            List<Component> out = BuilderWords.tip(buildLabel(),
                    Tr.s("screen.dynamicvillages.builder_desk.build_tip", "The Builder builds it on the spot you\npicked, using blocks from the village storage."));
            BlueprintPlacement placement = placement();
            if (noMap(menu) != null) {
                out.addAll(noMapTooltip(menu));
            } else if (!canTakePlan()) {
                notReady(out);
            } else if (placement == null && village != null && village.spot() != null) {
                BuilderWords.grey(out, Tr.s("screen.dynamicvillages.builder_desk.looking_spot", "Looking at the spot..."));
            } else if (placement == null) {
                BuilderWords.red(out, Tr.s("screen.dynamicvillages.builder_desk.spot_first", "Click the map first to pick a spot."));
            } else if (!placement.valid() && placement.reason() != null) {
                font.getSplitter().splitLines(placement.reason(), 220, Style.EMPTY)
                        .forEach(line -> out.add(Component.literal(line.getString()).withStyle(ChatFormatting.RED)));
            } else if (stock != null && stock.missingLine() != null) {
                out.add(Component.literal(stock.missingLine()).withStyle(ChatFormatting.GOLD));
                if (storage.ordersBefore()) {
                    BuilderWords.grey(out, Tr.s("screen.dynamicvillages.builder_desk.orders_first", "The orders before it take their blocks first."));
                }
            } else if (stock != null && stock.makes() > 0) {
                BuilderWords.grey(out, Tr.s("screen.dynamicvillages.builder_desk.makes_of_them", "The Builder makes %s of them from what is there.", BuilderWords.n(stock.makes())));
            }
            return out;
        }
        Side overSide = sideAt(mouseX, mouseY);
        if (overSide != null) {
            List<Component> out = BuilderWords.tip(overSide.label.get(), overSide.help.get());
            if (overSide == Side.VILLAGE && !copyMode) {
                BuilderWords.grey(out, Tr.s("screen.dynamicvillages.builder_desk.arrows_tip", "Arrow keys move it one block,\nwith Shift by its own length."));
            }
            return out;
        }
        if (blocksShown()) {
            List<Component> block = blockList.tooltip(mouseX, mouseY);
            if (block != null) return block;
        } else if (resetSmall() && inside(mouseX, mouseY, resetX(), resetY(), resetWidth(), 20)) {
            return BuilderWords.tip(resetLabel(), Tr.s("screen.dynamicvillages.builder_desk.reset_view_tip", "Shows all of it again."));
        }
        Land overLand = landAt(mouseX, mouseY);
        if (overLand != null) {
            List<Component> out = BuilderWords.tip(overLand.label.get(), overLand.help.get());
            Blueprint.Surroundings around = loaded == null || loaded.blueprint() == null ? null : loaded.blueprint().surroundings();
            if (around != null && overLand == Land.CLEAR) {
                BuilderWords.grey(out, Tr.s("screen.dynamicvillages.builder_desk.empty_around", "%s empty blocks are around it.", BuilderWords.n(around.cells())));
            }
            return out;
        }
        if (villageShown() && village != null && village.ready()) {
            for (Control control : Control.values()) {
                if (inside(mouseX, mouseY, controlX(control), controlY(), controlW(control), CONTROL_H)) {
                    return BuilderWords.tip(control.label.get(), control.help.get());
                }
            }
        }
        List<Component> cut = cutTooltip(mouseX, mouseY);
        if (!copyMode && loaded != null && loaded.blueprint() != null && loaded.blueprint().unknownBlockCount() > 0
                && inside(mouseX, mouseY, listRight() + GAP + 8, needsY,
                buttonsX() - 16 - (listRight() + GAP + 8), needsH)) {
            List<Component> out = new ArrayList<>();
            if (cut != null) out.addAll(cut);
            out.add(Component.literal(loaded.blueprint().fromNewerGame()
                    ? Tr.s("screen.dynamicvillages.builder_desk.newer_file", "This file is from a newer Minecraft")
                    : Tr.s("screen.dynamicvillages.builder_desk.unknown_mods", "Blocks from mods you don't have")));
            int n = 0;
            for (Map.Entry<String, Integer> e : loaded.blueprint().unknownBlocks().entrySet()) {
                if (n++ == 3) {
                    BuilderWords.grey(out, Tr.s("screen.dynamicvillages.builder_desk.and_more", "and %s more", loaded.blueprint().unknownBlocks().size() - 3));
                    break;
                }
                out.add(Component.literal(e.getKey() + ": " + e.getValue()).withStyle(ChatFormatting.GRAY));
            }
            return out;
        }
        if (cut != null) return cut;
        Line line = lineAt(mouseX, mouseY);
        if (line == null) return null;
        if (line.kind() == Kind.DROP) {
            return BuilderWords.tip(dropLabel(),
                    Tr.s("screen.dynamicvillages.builder_desk.drop_label_tip", "Opens your village map over the whole window.\nDrag a building file onto the map to place it."));
        }
        if (line.kind() == Kind.COPY) {
            return BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.copy_building", "Copy a building"),
                    Tr.s("screen.dynamicvillages.builder_desk.copy_building_tip", "Copies one of your buildings so the\nBuilder can build it again somewhere else."));
        }
        if (line.kind() == Kind.WORLD) {
            return BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.copy_world", "Copy in the world"),
                    Tr.s("screen.dynamicvillages.builder_desk.copy_world_tip", "Gives you a plan to hold. Walk to a\nbuilding and right click it to copy it."));
        }
        if (line.kind() == Kind.CANCEL) {
            return BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.cancel", "Cancel"), Tr.s("screen.dynamicvillages.builder_desk.cancel_copy_tip", "Back to the list of buildings."));
        }
        if (line.kind() == Kind.BUILDING && line.building() != null) {
            return BuilderWords.tip(line.building().name(), Tr.s("screen.dynamicvillages.builder_desk.copy_this", "Click to copy this building."));
        }
        if (line.kind() != Kind.FILE || line.entry() == null) return null;
        return fileTooltip(line.entry());
    }

    private List<Component> fileButtonsTooltip(int mouseX) {
        if (renaming()) {
            return mouseX < renameSaveX() ? null : BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.save_name", "Save the name"), Tr.s("screen.dynamicvillages.builder_desk.save_name_tip", "Key: Enter"));
        }
        if (mouseX < deleteX()) {
            return BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.rename", "Rename"), Tr.s("screen.dynamicvillages.builder_desk.rename_tip", "Gives this copy another name."));
        }
        return BuilderWords.tip(sure() ? Tr.s("screen.dynamicvillages.builder_desk.delete_sure", "Click again to delete it") : Tr.s("screen.dynamicvillages.builder_desk.delete", "Delete"),
                Tr.s("screen.dynamicvillages.builder_desk.delete_tip", "The file is gone for good.\nOrders with this building go on."));
    }

    private List<Component> fileTooltip(BlueprintFiles.Entry entry) {
        List<Component> out = BuilderWords.tip(entry.name(),
                Tr.s("screen.dynamicvillages.builder_desk.folder_line", "Folder: %s · %s", entry.folder(), BuilderWords.megabytes(entry.bytes())));
        BlueprintFiles.Summary summary = files.summary(entry);
        if (summary != null && summary.error() != null) {
            out.add(Component.literal(summary.error()).withStyle(ChatFormatting.RED));
        }
        return out;
    }

    private List<Component> folderTooltip() {
        if (!dropMap && segment == Segment.COPIED) {
            return BuilderWords.tip(folderLabel(),
                    Tr.s("screen.dynamicvillages.builder_desk.copies_folder_tip", "Opens the folder with your copies.\nFrom there you can give one to a friend."));
        }
        return BuilderWords.tip(folderLabel(),
                Tr.s("screen.dynamicvillages.builder_desk.files_folder_tip", "Opens the schematics folder.\nBuilding files you put there\nshow up in this list."));
    }

    /** Tooltips of the drop map's strip and Close button, or null. */
    @Nullable
    private List<Component> stripTooltip(int mouseX, int mouseY) {
        if (inside(mouseX, mouseY, left + 6, folderY(), STRIP_W - 12, FOLDER_H)) return folderTooltip();
        if (!copyMode && inside(mouseX, mouseY, closeX(), buildY(), closeW(), BUTTON_H)) {
            return BuilderWords.tip(closeLabel(), Tr.s("screen.dynamicvillages.builder_desk.close_tip", "Back to the desk with the list.\nKey: Esc"));
        }
        Line line = stripLineAt(mouseX, mouseY);
        if (line == null || line.kind() != Kind.FILE || line.entry() == null) return null;
        List<Component> out = fileTooltip(line.entry());
        BuilderWords.grey(out, Tr.s("screen.dynamicvillages.builder_desk.drag_onto", "Drag it onto the map to place it."));
        return out;
    }

    private static String copySizeLine(BuilderDeskPayloads.CopyResult result) {
        return Tr.s("screen.dynamicvillages.builder_desk.copy_size", "%s · %s blocks", result.sizeX() + "×" + result.sizeY() + "×" + result.sizeZ(), BuilderWords.n(result.blocks()));
    }

    /** Tooltips of the copy controls, or null when the mouse is on none of them. */
    @Nullable
    private List<Component> copyTooltip(int mouseX, int mouseY) {
        if (inside(mouseX, mouseY, saveX(), saveY(), BUILD_W, BUTTON_H)) {
            return BuilderWords.tip(saveLabel(), Tr.s("screen.dynamicvillages.builder_desk.save_copy_tip", "Keeps this copy. You find it\non the Copied tab after."));
        }
        if (copyHeader == null) return null;
        for (CopyControl control : CopyControl.values()) {
            if (!copyControlShown(control)
                    || !inside(mouseX, mouseY, copyControlX(control), copyControlY(), copyControlW(control), CONTROL_H)) continue;
            return switch (control) {
                case SIDE -> BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.side", "Side: %s", sideName(side)),
                        Tr.s("screen.dynamicvillages.builder_desk.side_tip", "The side that Less and More change.\nClick: next side. Right click: go back."));
                case LESS -> BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.less", "Less"), Tr.s("screen.dynamicvillages.builder_desk.less_tip", "Makes the copy one block smaller on this side."));
                case MORE -> BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.more", "More"),
                        Tr.s("screen.dynamicvillages.builder_desk.more_tip", "Makes the copy one block bigger on this side.\nUse it to take some ground or rock along."));
                case RESET -> BuilderWords.tip(Tr.s("screen.dynamicvillages.builder_desk.reset_sides", "Reset sides"), Tr.s("screen.dynamicvillages.builder_desk.reset_sides_tip", "Undoes every Less and More."));
            };
        }
        return null;
    }

    // =========================================================================
    // Input
    // =========================================================================

    boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && inside(mouseX, mouseY, fullX(), fullY(), FULL_BUTTON, FULL_BUTTON)) {
            setFullView(!fullView);
            return true;
        }
        if (dropMap && button == 0) {
            if (inside(mouseX, mouseY, left + 6, folderY(), STRIP_W - 12, FOLDER_H)) {
                openFolder();
                return true;
            }
            if (inside(mouseX, mouseY, closeX(), buildY(), closeW(), BUTTON_H)) {
                setFullView(false);
                return true;
            }
            Line line = stripLineAt(mouseX, mouseY);
            if (line != null && line.kind() == Kind.FILE && line.entry() != null) {
                // A drag or a click: told apart when it is let go.
                dragEntry = line.entry();
                dragDistance = 0;
                return true;
            }
        }
        // The rest of the strip takes its clicks, so they never reach the map.
        if (dropMap && mouseX < listRight()) return true;
        if (copyMode && copyHeader != null && (button == 0 || button == 1)) {
            for (CopyControl control : CopyControl.values()) {
                if (copyControlShown(control)
                        && inside(mouseX, mouseY, copyControlX(control), copyControlY(), copyControlW(control), CONTROL_H)) {
                    if (button == 0 || control == CopyControl.SIDE) act(control, button);
                    return true;
                }
            }
        }
        if (button == 0 && copyMode && inside(mouseX, mouseY, saveX(), saveY(), BUILD_W, BUTTON_H)) {
            save();
            return true;
        }
        if (button == 0 && !copyMode && inside(mouseX, mouseY, buttonsX(), buildY(), buttonsW(), BUTTON_H)) {
            order();
            return true;
        }
        if (button == 0 && overTick(mouseX, mouseY)) {
            give = !give;
            return true;
        }
        if (button == 0 && !copyMode && inside(mouseX, mouseY, buttonsX(), worldY(), buttonsW(), BUTTON_H)) {
            takePlan();
            return true;
        }
        if (button == 0 && !fullView && inside(mouseX, mouseY, foldX(), foldY(), FOLD_BUTTON, FOLD_BUTTON)) {
            folded = !folded;
            scroll = 0;
            return true;
        }
        if (button == 0 && !fullView && !folded && listFolderShown()
                && inside(mouseX, mouseY, left + 6, listFolderY(), LIST_W - 12, FOLDER_H)) {
            openFolder();
            return true;
        }
        if (button == 0 && fileButtons() && inside(mouseX, mouseY, left + 6, fileButtonsY(), LIST_W - 12, CONTROL_H)) {
            if (!renaming()) {
                if (mouseX < deleteX()) startRenaming(); else delete();
            } else if (mouseX >= renameSaveX()) {
                rename();
            } else {
                // The name box takes its own clicks.
                return false;
            }
            return true;
        }
        if (button == 0) {
            // The list's tabs are hidden in the full view; the view's own buttons still work there.
            for (Segment s : fullView || folded ? new Segment[0] : Segment.values()) {
                if (inside(mouseX, mouseY, segmentX(s), top + SEGMENT_Y, segmentWidth(), 16)) {
                    if (keepsCopy()) return true;
                    if (copyMode) leaveCopyMode();
                    savedMessage = null;
                    if (segment != s) {
                        segment = s;
                        scroll = 0;
                    }
                    // Look again, so files saved while the desk is open show up; the list stays meanwhile.
                    files.refresh();
                    return true;
                }
            }
            Side side = sideAt(mouseX, mouseY);
            if (side != null) {
                show(side);
                return true;
            }
            if (blocksShown()) {
                if (blockList.mouseClicked(mouseX, mouseY)) return true;
            } else if (villageShown()) {
                VillageModelView model = village();
                if (model.ready() && inside(mouseX, mouseY, resetX(), resetY(), resetWidth(), 20)) {
                    model.resetCamera();
                    return true;
                }
                if (model.ready() && clickLayers(model, mouseX, mouseY)) return true;
                Land land = landAt(mouseX, mouseY);
                if (land != null) {
                    choose(land);
                    return true;
                }
                if (model.ready() && !copyMode) {
                    for (Control control : Control.values()) {
                        if (inside(mouseX, mouseY, controlX(control), controlY(), controlW(control), CONTROL_H)) {
                            act(control);
                            return true;
                        }
                    }
                }
            } else if (preview.shown() != null && inside(mouseX, mouseY, resetX(), resetY(), resetWidth(), 20)) {
                preview.resetCamera();
                preview.layerReset();
                return true;
            } else if (preview.clickLayers(mouseX, mouseY)) {
                return true;
            }
            Line line = lineAt(mouseX, mouseY);
            if (line != null) {
                switch (line.kind()) {
                    case FILE -> {
                        if (line.entry() != null) select(line.entry());
                    }
                    case COPY -> enterCopyMode();
                    case DROP -> openDropMap();
                    case CANCEL -> {
                        if (!keepsCopy()) leaveCopyMode();
                    }
                    case WORLD -> {
                        if (keepsCopy()) return true;
                        BuilderPlanClient.startCopy(menu.villagerUuid());
                        PacketDistributor.sendToServer(new BuilderPlanPayloads.TakePlan(menu.villagerId(), "Copy", true));
                    }
                    case BUILDING -> {
                        if (line.building() != null) pickBuilding(line.building());
                    }
                    default -> { }
                }
                return true;
            }
        }
        if (blocksShown()) return false;
        if (villageShown()) return village().beginDrag(mouseX, mouseY, button);
        return preview.beginDrag(mouseX, mouseY, button);
    }

    boolean mouseDragged(double mouseY, int button, double dragX, double dragY) {
        if (blockList.mouseDragged(mouseY)) return true;
        if (dragEntry != null) {
            if (button == 0) dragDistance += Math.abs(dragX) + Math.abs(dragY);
            return true;
        }
        if (village != null && village.drag(button, dragX, dragY)) return true;
        return preview.drag(button, dragX, dragY);
    }

    /**
     * A left press that hardly moved places the ghost where it was let go. A strip file let go:
     * a click picks it, a drag puts it where it was let go on the map.
     */
    boolean mouseReleased(int button, double mouseX, double mouseY) {
        if (dragEntry != null && button == 0) {
            BlueprintFiles.Entry entry = dragEntry;
            dragEntry = null;
            if (dragDistance < DRAG_SLOP) {
                select(entry);
            } else {
                dropEntry(entry, mouseX, mouseY);
            }
            return true;
        }
        if (blockList.mouseReleased()) return true;
        if (village != null && village.endDrag(button, mouseX, mouseY)) return true;
        return preview.endDrag(button);
    }

    boolean mouseScrolled(double mouseX, double mouseY, double scrollY) {
        if (dropMap && inside(mouseX, mouseY, left, stripTop(), STRIP_W, stripBottom() - stripTop())) {
            stripScroll = Mth.clamp(stripScroll - (int) Math.round(scrollY * 14), 0, stripMaxScroll());
            return true;
        }
        if (!fullView && !folded && inside(mouseX, mouseY, left, listTop(), LIST_W, listBottom() - listTop())) {
            scroll = Mth.clamp(scroll - (int) Math.round(scrollY * 14), 0, maxScroll());
            return true;
        }
        if (blocksShown()) return blockList.mouseScrolled(mouseX, mouseY, scrollY);
        if (villageShown()) {
            VillageModelView model = village();
            // Shift + scroll moves the Layers one block; plain scroll zooms.
            if (net.minecraft.client.gui.screens.Screen.hasShiftDown() && model.ready()
                    && model.contains(mouseX, mouseY)) {
                model.layerStep(scrollY > 0 ? 1 : -1, true);
                return true;
            }
            return model.zoomAt(mouseX, mouseY, scrollY);
        }
        // The same on a file or copy: Shift + scroll moves its Layers one layer.
        if (net.minecraft.client.gui.screens.Screen.hasShiftDown() && preview.shown() != null
                && preview.contains(mouseX, mouseY)) {
            preview.layerStep(scrollY > 0 ? 1 : -1);
            return true;
        }
        return preview.zoomAt(mouseX, mouseY, scrollY);
    }

    /**
     * R turns, M mirrors, Page Up and Page Down raise and lower, the arrows move it a block that way on the screen
     * (with Shift by its own length). The screen skips this while typing.
     */
    boolean keyPressed(int keyCode) {
        if (copyMode || !villageShown() || village == null || !village.ready()) return false;
        int right = keyCode == GLFW.GLFW_KEY_RIGHT ? 1 : keyCode == GLFW.GLFW_KEY_LEFT ? -1 : 0;
        int away = keyCode == GLFW.GLFW_KEY_UP ? 1 : keyCode == GLFW.GLFW_KEY_DOWN ? -1 : 0;
        if (right != 0 || away != 0) {
            // Taken in any case: Minecraft would jump to the next text box.
            village.nudge(right, away, net.minecraft.client.gui.screens.Screen.hasShiftDown());
            return true;
        }
        Control control = switch (keyCode) {
            case GLFW.GLFW_KEY_R -> Control.TURN;
            case GLFW.GLFW_KEY_M -> Control.MIRROR;
            case GLFW.GLFW_KEY_PAGE_UP -> Control.UP;
            case GLFW.GLFW_KEY_PAGE_DOWN -> Control.DOWN;
            default -> null;
        };
        if (control == null) return false;
        act(control);
        return true;
    }

    private void act(Control control) {
        VillageModelView model = village();
        switch (control) {
            case TURN -> model.turn();
            case MIRROR -> model.cycleMirror();
            case UP -> model.raise(1);
            case DOWN -> model.raise(-1);
        }
    }
}
