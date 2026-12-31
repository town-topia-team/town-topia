package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.network.TavernRoomPayloads;
import com.alex.test.town.TownStatsService;
import com.alex.test.ui.TavernRoomMenu;
import com.alex.test.ui.TavernRoomMenu.Snapshot;
import com.alex.test.village.brain.TavernLifeBalance;
import com.alex.test.village.brain.TavernRoomReport;
import com.alex.test.village.brain.TavernRoomReport.BedGuest;
import com.alex.test.village.brain.TavernRoomReport.Guest;
import com.alex.test.village.brain.TavernRoomReport.ListState;
import com.alex.test.village.brain.TavernRoomReport.Person;
import com.alex.test.village.brain.TavernRoomReport.Room;
import com.alex.test.village.brain.TavernRoomReport.Tonight;
import com.alex.test.village.brain.TavernTables;
import com.alex.test.village.villagers.bard.behavior.BardActivity;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A Tavern (12-21; since 12-29 as {@link WorkRoomScreen} shows a room): purple tiles where the band plays and orange ones where
 * a guest can lean on a bar; who is there now and who comes tonight, what is worth adding, and what the room has for the evening.
 * With more than one note block or jukebox a click on one makes it the stage; nothing else can be changed.
 */
public final class TavernRoomScreen extends WorkRoomScreen<TavernRoomMenu> {
    private static final int TAB_TONIGHT = 0, TAB_TIPS = 1;
    private static final int BAND = 0xFF9D6BD1, BAR = 0xFFE08A3C;
    /** The note block or jukebox in use as the stage, when there is more than one to pick from. */
    private static final float[] STAGE_TINT = {0.84f, 0.68f, 1f};
    private static final float[] STAGE_HOVER_TINT = {0.93f, 0.83f, 1f};
    /** The least standing room a tavern gives, however full its floor is. */
    private static final int LITTLE_STANDING = TavernLifeBalance.STAND_MIN;

    public TavernRoomScreen(TavernRoomMenu menu, Inventory inventory, Component title) { super(menu, inventory, title); }

    private Snapshot now() { return menu.snapshot(); }
    private Room room() { return now().room(); }

    /** There is more than one note block or jukebox, so the stage is a choice. */
    private boolean canPick() { return room().stages().size() > 1; }

    private void pickStage(@Nullable BlockPos instrument) {
        PacketDistributor.sendToServer(new TavernRoomPayloads.ChooseStage(menu.frameId(), instrument));
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
    }

    // =========================================================================
    // The room
    // =========================================================================

    @Override Item token() { return ModItems.TAVERN.get(); }
    @Override Item jobToken() { return token(); }

    @Override void drawWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        RoomWalls.tavern(graphics, x, y, width, height, headH);
    }

    @Override String placeName() { return Tr.s("screen.dynamicvillages.tavern.key.bar", "Bar spot"); }

    @Override List<Key> keys() {
        List<Key> keys = new ArrayList<>();
        if (!room().band().isEmpty()) keys.add(new Key(BAND, Tr.s("screen.dynamicvillages.tavern.key.band", "Band")));
        if (!room().barTiles().isEmpty()) keys.add(new Key(BAR, placeName()));
        return keys;
    }

    @Override Model model() {
        Room room = room();
        List<Place> places = new ArrayList<>();
        for (List<BlockPos> some : List.of(room.stages(), room.chairs(), room.stuckChairs(), room.wrestleTables(), room.diceBlocks(), room.beds(), feet())) {
            for (BlockPos pos : some) places.add(new Place(pos, null));
        }
        if (room.chest() != null) places.add(new Place(room.chest(), null));
        return new Model(room.floor(), places, new HashSet<>(room.stuckChairs()));
    }

    private List<BlockPos> feet() {
        List<BlockPos> feet = new ArrayList<>();
        for (BlockPos head : room().beds()) {
            BlockPos foot = footOf(Minecraft.getInstance().level, head);
            if (foot != null) feet.add(foot);
        }
        return feet;
    }

    @Nullable static BlockPos footOf(@Nullable ClientLevel world, BlockPos head) {
        if (world == null) return null;
        BlockState state = world.getBlockState(head);
        if (!(state.getBlock() instanceof BedBlock)) return null;
        BlockPos foot = head.relative(state.getValue(BedBlock.FACING).getOpposite());
        return world.getBlockState(foot).getBlock() instanceof BedBlock ? foot : null;
    }

    /** The foot of a bed stands for the whole bed. */
    @Override boolean addPlace(RoomSchematicView view, @Nullable ClientLevel world, BlockPos pos, Set<BlockPos> pieces) {
        if (world == null) return false;
        for (BlockPos head : room().beds()) {
            if (!pos.equals(footOf(world, head))) continue;
            view.addDraw(world, pos, 0, head);
            view.addBlockBox(pos, 0, 0.5625, head, null);
            return true;
        }
        return false;
    }

    @Override Set<BlockPos> used() { return Set.of(); }

    @Override Map<BlockPos, Integer> morePads() {
        Map<BlockPos, Integer> pads = new LinkedHashMap<>();
        for (BlockPos tile : room().band()) pads.put(tile, BAND);
        for (BlockPos tile : room().barTiles()) pads.putIfAbsent(tile, BAR);
        return pads;
    }

    @Override Map<Integer, List<Component>> others() {
        Map<Integer, List<Component>> people = new LinkedHashMap<>();
        for (Person person : now().people()) people.put(person.entityId(), wordsOf(person));
        return people;
    }

    @Override @Nullable float[] tintOf(BlockPos target, boolean hovered) {
        return canPick() && target.equals(room().stage()) ? hovered ? STAGE_HOVER_TINT : STAGE_TINT : null;
    }

    /** Another note block or jukebox becomes the stage. */
    @Override void clicked(@Nullable BlockPos target, boolean shift) {
        if (target != null && canPick() && room().stages().contains(target) && !target.equals(room().picked()) && menu.rights().mayChange()) pickStage(target);
    }

    // =========================================================================
    // Hover texts of the room
    // =========================================================================

    @Override void describe(@Nullable ClientLevel world) {
        Room room = room();
        for (BlockPos pos : room.stages()) {
            tip(pos, named(world, pos, null));
            if (pos.equals(room.stage())) {
                tip(pos, Tr.lines("screen.dynamicvillages.tavern.view.stage", "The bard's stage.\nThe band plays beside it in the evening."));
            }
            if (!canPick() || pos.equals(room.picked())) continue;
            if (!menu.rights().mayChange()) tip(pos, lockedTip());
            else if (!pos.equals(room.stage())) {
                tip(pos, Tr.lines("screen.dynamicvillages.tavern.view.stage.pick", "Click to make this the stage."));
            } else tip(pos, Tr.lines("screen.dynamicvillages.tavern.view.stage.keep", "Click to keep the stage here."));
        }
        for (BlockPos tile : room.band()) tip(tile, bandTip());
        for (BlockPos tile : room.barTiles()) tip(tile, barTip());
        for (BlockPos pos : room.chairs()) {
            tip(pos, named(world, pos, null));
            tip(pos, Tr.lines("screen.dynamicvillages.tavern.view.chair", "A guest can sit here."));
        }
        for (BlockPos pos : room.toastChairs()) {
            tip(pos, Tr.lines("screen.dynamicvillages.tavern.view.toast", "Well placed for a toast\nwith the chair beside it or across."));
        }
        for (BlockPos pos : room.stuckChairs()) {
            tip(pos, named(world, pos, null));
            tip(pos, Tr.lines("screen.dynamicvillages.tavern.view.stuck", "Nobody can sit here.\nKeep a free tile next to this chair."));
        }
        for (BlockPos pos : room.wrestleTables()) {
            tip(pos, Tr.lines("screen.dynamicvillages.tavern.view.wrestle", "Arm wrestling table"));
        }
        for (BlockPos pos : room.diceBlocks()) tip(pos, Tr.lines("screen.dynamicvillages.tavern.view.dice", "Dice table"));
        Map<BlockPos, BedGuest> taken = new HashMap<>();
        for (BedGuest guest : now().beds()) taken.put(guest.bed(), guest);
        for (BlockPos pos : room.beds()) {
            BedGuest guest = taken.get(pos);
            tip(pos, guest == null
                    ? Tr.lines("screen.dynamicvillages.tavern.view.bed.free", "Guest bed\nFree now. A visiting merchant\nor nomad can sleep here.")
                    : Tr.lines("screen.dynamicvillages.tavern.view.bed.taken", "Guest bed\nTaken for tonight: %s", nameOf(guest)));
        }
        if (room.chest() != null) {
            tip(room.chest(), Tr.lines("screen.dynamicvillages.tavern.view.chest", "Thank you chest\nGuests who slept here leave food or emeralds in it."));
        }
        describeShared(Map.of(), List.of());
    }

    private static List<Component> bandTip() {
        return Tr.lines("screen.dynamicvillages.tavern.view.band", "Band place\nA bard stands here when the band plays.\nUp to %s bards play together.", BardActivity.BAND_MOST);
    }

    private static List<Component> barTip() {
        return Tr.lines("screen.dynamicvillages.tavern.view.bar", "Bar spot\nA standing guest can lean\non the block beside it.");
    }

    /** Village claims: a player who may only look is told whose say it is. */
    private List<Component> lockedTip() {
        return Tr.lines("screen.dynamicvillages.tavern.claim_locked", "%s has not let you move the stage.", menu.rights().ownerName());
    }

    // ------------------------------------------------------------- people

    @Nullable private static Entity bodyOf(int entityId) {
        ClientLevel world = Minecraft.getInstance().level;
        return world == null ? null : world.getEntity(entityId);
    }

    private static String nameOf(BedGuest guest) {
        if (!guest.name().isEmpty()) return guest.name();
        return guest.merchant() ? Tr.s("screen.dynamicvillages.tavern.bed.merchant", "Merchant") : Tr.s("screen.dynamicvillages.tavern.bed.nomad", "Nomad");
    }

    private static String nameOf(Person person) {
        if (!person.name().isEmpty()) return person.name();
        Entity entity = bodyOf(person.entityId());
        return entity == null ? Tr.s("screen.dynamicvillages.tavern.people.visitor", "Visitor") : entity.getDisplayName().getString();
    }

    private static String roleOf(Person person) {
        if (!person.villager()) {
            // A nomad, a visitor or the Mayor: what the game calls it.
            Entity entity = bodyOf(person.entityId());
            return entity == null ? Tr.s("screen.dynamicvillages.tavern.people.visitor", "Visitor") : entity.getType().getDescription().getString();
        }
        return jobOf(person.job());
    }

    private static String jobOf(Profession job) {
        return job == Profession.NONE ? Tr.s("screen.dynamicvillages.tavern.people.no_job", "No job") : job.shownName();
    }

    /** Where the person is in the room, as far as the player's game shows it. */
    private String placeOf(Person person) {
        if (person.seated()) return Tr.s("screen.dynamicvillages.tavern.people.sits", "Sitting");
        Entity entity = bodyOf(person.entityId());
        if (entity != null) {
            BlockPos at = entity.blockPosition();
            if (person.job() == Profession.BARD && isOn(room().band(), at)) return Tr.s("screen.dynamicvillages.tavern.people.stage", "At the stage");
            if (isOn(room().barTiles(), at)) return Tr.s("screen.dynamicvillages.tavern.people.bar", "At the bar");
        }
        return Tr.s("screen.dynamicvillages.tavern.people.stands", "Standing");
    }

    private static boolean isOn(List<BlockPos> tiles, BlockPos at) {
        return tiles.contains(at) || tiles.contains(at.above());
    }

    private List<Component> wordsOf(Person person) {
        return List.of(Component.literal(nameOf(person)), Component.literal(roleOf(person)).withColor(StorageUi.MUTED), Component.literal(placeOf(person)).withColor(StorageUi.MUTED));
    }

    private Item tokenOf(@Nullable Profession job) {
        return job == null || job == Profession.NONE ? Items.EMERALD : BuiltInRegistries.ITEM.get(ResourceLocation.parse(TownStatsService.professionIcon(job)));
    }

    // =========================================================================
    // Tips: what is worth adding
    // =========================================================================

    @Override List<Tip> tips() {
        List<Tip> tips = new ArrayList<>();
        Snapshot tavern = now();
        Room room = tavern.room();
        if (tavern.trouble() == TavernRoomMenu.Trouble.ROOM) {
            tips.add(new Tip(true, Items.OAK_DOOR, Tr.s("screen.dynamicvillages.tavern.tip.room", "The room is not closed"),
                    Tr.s("screen.dynamicvillages.tavern.tip.room.how", "Check the walls, the roof and the door next to the token."), List.of()));
        } else if (tavern.trouble() == TavernRoomMenu.Trouble.WAY) {
            tips.add(new Tip(true, Items.OAK_DOOR, Tr.s("screen.dynamicvillages.tavern.tip.way", "Villagers can't get here"),
                    Tr.s("screen.dynamicvillages.tavern.tip.way.how", "Clear or repair the path to this door."), List.of()));
        }
        if (room.loaded() && !room.stuckChairs().isEmpty()) {
            tips.add(new Tip(true, Items.OAK_STAIRS, Tr.s("screen.dynamicvillages.tavern.tip.stuck", "Chairs nobody can use: %s", room.stuckChairs().size()),
                    Tr.s("screen.dynamicvillages.tavern.tip.stuck.how", "They are red in the room. Keep a free tile next to each."), room.stuckChairs()));
        }
        int away = tavern.tonight().away().size();
        if (away > 0) {
            tips.add(new Tip(false, Items.BARRIER, Tr.s("screen.dynamicvillages.tavern.tip.away", "No room tonight for %s", away),
                    Tr.s("screen.dynamicvillages.tavern.tip.away.how", "The tavern was full, so they do something else. Add chairs or leave more floor free."), List.of()));
        }
        if (!room.loaded()) return tips;
        if (room.stages().isEmpty()) {
            tips.add(idea(Items.NOTE_BLOCK, Tr.s("screen.dynamicvillages.tavern.tip.stage", "No stage"),
                    Tr.s("screen.dynamicvillages.tavern.tip.stage.how", "Put a note block or jukebox inside with free floor beside it. Until then a bard plays by the door.")));
        }
        if (room.band().size() < BardActivity.BAND_MOST) {
            tips.add(new Tip(false, Items.JUKEBOX, Tr.s("screen.dynamicvillages.tavern.tip.band", "Room for %1$s of %2$s bards", room.band().size(), BardActivity.BAND_MOST),
                    Tr.s("screen.dynamicvillages.tavern.tip.band.how", "Keep more floor free round the note block, away from the door, tables and bar."), room.band()));
        }
        if (tavern.bards() == 0) {
            tips.add(idea(tokenOf(Profession.BARD), Tr.s("screen.dynamicvillages.tavern.tip.bard", "No bard nearby"),
                    Tr.s("screen.dynamicvillages.tavern.tip.bard.how", "Give a villager the Bard job for music in the evening.")));
        }
        if (room.chairs().isEmpty()) {
            tips.add(idea(Items.OAK_STAIRS, Tr.s("screen.dynamicvillages.tavern.tip.chairs", "No chairs"),
                    Tr.s("screen.dynamicvillages.tavern.tip.chairs.how", "Put chairs at tables so guests can sit down.")));
        }
        if (room.toastPairs() == 0) {
            tips.add(idea(Items.HONEY_BOTTLE, Tr.s("screen.dynamicvillages.tavern.tip.toast", "No chairs for a toast"),
                    Tr.s("screen.dynamicvillages.tavern.tip.toast.how", "Put two chairs side by side facing the same way, or facing each other across a table.")));
        }
        if (room.wrestleSpots() == 0) {
            tips.add(idea(Items.OAK_FENCE, Tr.s("screen.dynamicvillages.tavern.tip.wrestle", "No arm wrestling"),
                    Tr.s("screen.dynamicvillages.tavern.tip.wrestle.how", "Put two chairs facing each other with one bare table block between them.")));
        }
        if (room.diceTables() == 0) {
            tips.add(idea(Items.BONE_BLOCK, Tr.s("screen.dynamicvillages.tavern.tip.dice", "No dice table"),
                    Tr.s("screen.dynamicvillages.tavern.tip.dice.how", "Put two or more chairs facing the same bare table block, or two table blocks side by side.")));
        }
        if (room.barTiles().isEmpty()) {
            tips.add(idea(Items.BARREL, Tr.s("screen.dynamicvillages.tavern.tip.bar", "No bar"),
                    Tr.s("screen.dynamicvillages.tavern.tip.bar.how", "Put down a row of full blocks with free floor beside it and nothing on top.")));
        }
        if (room.standing() <= LITTLE_STANDING) {
            tips.add(idea(Items.OAK_PLANKS, Tr.s("screen.dynamicvillages.tavern.tip.standing", "Little room to stand"),
                    Tr.s("screen.dynamicvillages.tavern.tip.standing.how", "Leave more open floor. Every %s free tiles hold one more standing guest.", TavernLifeBalance.STAND_TILES_PER_GUEST)));
        }
        if (room.beds().isEmpty()) {
            tips.add(idea(Items.RED_BED, Tr.s("screen.dynamicvillages.tavern.tip.beds", "No guest beds"),
                    room.villagerBeds() > 0
                            ? Tr.s("screen.dynamicvillages.tavern.tip.beds.taken", "The beds here belong to villagers. Add more so visitors can stay the night.")
                            : Tr.s("screen.dynamicvillages.tavern.tip.beds.how", "Put beds inside so a visiting merchant or nomads can stay the night.")));
        } else if (room.chest() == null) {
            tips.add(idea(Items.CHEST, Tr.s("screen.dynamicvillages.tavern.tip.chest", "No chest"),
                    Tr.s("screen.dynamicvillages.tavern.tip.chest.how", "Put a chest or barrel inside. Guests who slept here leave their thanks in it.")));
        }
        return tips;
    }

    private static Tip idea(Item icon, String title, String how) { return new Tip(false, icon, title, how, List.of()); }

    // =========================================================================
    // The panel
    // =========================================================================

    @Override List<Worker> workers() { return List.of(); }

    @Override List<Tab> tabs(List<Tip> tips) {
        return List.of(new Tab(Items.CLOCK, Tr.s("screen.dynamicvillages.tavern.section.tonight", "Tonight"), null),
                new Tab(Items.BELL, Tr.s("screen.dynamicvillages.tavern.tab.tips", "Tips"), tips.isEmpty() ? null : tips.size() + ""),
                new Tab(Items.NOTE_BLOCK, Tr.s("screen.dynamicvillages.tavern.tab.room", "Room"), null));
    }

    /** Those on tonight's list who are not inside now. */
    private List<Guest> elsewhere() { return now().tonight().coming().stream().filter(guest -> !guest.here()).toList(); }

    @Override void renderStatus(GuiGraphics graphics, int x, int y, int width) {
        Snapshot tavern = now();
        Room room = tavern.room();
        boolean ready = tavern.trouble() == TavernRoomMenu.Trouble.NONE;
        String status = switch (tavern.trouble()) {
            case NONE -> Tr.s("screen.dynamicvillages.tavern.status.ready", "Ready for the evening");
            case ROOM -> Tr.s("screen.dynamicvillages.tavern.tip.room", "The room is not closed");
            case WAY -> Tr.s("screen.dynamicvillages.tavern.tip.way", "Villagers can't get here");
        };
        int here = tavern.people().size(), more = elsewhere().size();
        String who = !room.loaded() ? "" : more > 0 ? Tr.s("screen.dynamicvillages.tavern.card.coming", "%1$s here, %2$s more coming", here, more)
                : Tr.s("screen.dynamicvillages.tavern.card.here", "Here now: %s", here);
        String guests = !room.loaded() ? "" : Tr.s("screen.dynamicvillages.tavern.card.guests", "Room for %s guests",
                room.chairs().size() + room.outsideChairs() + room.standing());
        tokenCard(graphics, status, ready ? StorageUi.TEXT : StorageUi.DENIED, who, here + more > 0 ? StorageUi.ACCENT : StorageUi.MUTED, guests,
                Tr.lines("screen.dynamicvillages.tavern.card.tip", "Guests come in the evening, after work.\nChairs inside, chairs near the door\nand open floor decide how many fit."), x, y, width);
    }

    @Override int renderPage(GuiGraphics graphics, int tab, List<Tip> tips, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        return switch (tab) {
            case TAB_TONIGHT -> renderTonight(graphics, x, y + 1, width, mouseX, mouseY);
            case TAB_TIPS -> tips.isEmpty() ? drawNote(graphics, room().loaded() ? Tr.s("screen.dynamicvillages.tavern.tips.none", "Nothing is missing. This tavern has everything guests like.") : notLoaded(),
                    x + 1, y, width - 2, StorageUi.MUTED) : renderTips(graphics, tips, x, y, width);
            default -> renderRoom(graphics, x, y, width, mouseX, hoverY);
        };
    }

    private static String notLoaded() {
        return Tr.s("screen.dynamicvillages.tavern.not_loaded", "This part of the village is not loaded, so the room can't be counted now.");
    }

    /** Who is in the room now, who is on tonight's list but not there, and who was turned away. */
    private int renderTonight(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        Snapshot tavern = now();
        y = heading(graphics, Tr.s("screen.dynamicvillages.tavern.section.here", "Here now"), tavern.people().isEmpty() ? "" : tavern.people().size() + "", List.of(), x, y, width);
        if (tavern.people().isEmpty()) {
            // Looked at through the Mayor from far away: nobody there can be seen.
            y = drawNote(graphics, !tavern.room().loaded() ? Tr.s("screen.dynamicvillages.tavern.people.far", "Too far away to see who is there.")
                    : Tr.s("screen.dynamicvillages.tavern.people.none", "Nobody is here now. Guests come in the evening, after work."), x + 2, y, width - 4, StorageUi.MUTED) + 2;
        }
        for (Person person : tavern.people()) {
            y = personRow(graphics, person.entityId(), person.villager() ? tokenOf(person.job()) : Items.EMERALD, nameOf(person),
                    Tr.s("screen.dynamicvillages.tavern.people.line", "%1$s, %2$s", roleOf(person), placeOf(person)),
                    person.seated() ? StorageUi.MUTED : StorageUi.ACCENT, wordsOf(person), List.of(targetOf(person.entityId())), x, y, width, mouseX, mouseY);
        }
        Tonight tonight = tavern.tonight();
        List<Guest> later = elsewhere();
        y = heading(graphics, Tr.s("screen.dynamicvillages.tavern.section.later", "On tonight's list"), later.isEmpty() ? "" : later.size() + "",
                Tr.lines("screen.dynamicvillages.tavern.row.coming.tip", "They come at different times, so more\ncan come than fit at once. Visitors and\nthe bards who play are not counted."), x, y + 5, width);
        if (tonight.state() == ListState.NOT_YET) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.tavern.tonight.not_yet", "The village plans its evening when work ends. Look again then."), x + 2, y, width - 4, StorageUi.MUTED);
        } else if (tonight.state() == ListState.WITHOUT) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.tavern.tonight.without", "Tonight was planned without this tavern. Look again tomorrow evening."), x + 2, y, width - 4, StorageUi.MUTED);
        } else if (later.isEmpty()) {
            y = drawNote(graphics, tonight.coming().isEmpty() ? Tr.s("screen.dynamicvillages.tavern.tonight.nobody", "Nobody comes tonight.")
                    : Tr.s("screen.dynamicvillages.tavern.tonight.all_here", "Everybody who comes tonight is here."), x + 2, y, width - 4, StorageUi.MUTED);
        } else {
            y = renderHeads(graphics, later, x, y, width, mouseX, mouseY);
        }
        if (tonight.away().isEmpty()) return y + 2;
        y = heading(graphics, Tr.s("screen.dynamicvillages.tavern.section.away", "Turned away tonight"), tonight.away().size() + "",
                Tr.lines("screen.dynamicvillages.tavern.row.away.tip", "They wanted to come, but there was no room.\nChairs and free floor let more in."), x, y + 7, width);
        for (Guest guest : tonight.away()) {
            String instead = switch (guest.instead()) {
                case LIBRARY -> Tr.s("screen.dynamicvillages.tavern.away.library", "Goes to the Library");
                case VISIT -> Tr.s("screen.dynamicvillages.tavern.instead.visit", "Visits someone");
                case NOTHING -> Tr.s("screen.dynamicvillages.tavern.away.nothing", "No other plans");
            };
            y = personRow(graphics, guest.entityId(), tokenOf(guest.job()), guest.name(), instead, StorageUi.MUTED, wordsOf(guest), List.of(), x, y, width, mouseX, mouseY);
        }
        return y;
    }

    private static List<Component> wordsOf(Guest guest) {
        return guest.job() == null ? List.of(Component.literal(guest.name()))
                : List.of(Component.literal(guest.name()), Component.literal(jobOf(guest.job())).withColor(StorageUi.MUTED));
    }

    /** Many people in little room: their heads, each with its name on hover. */
    private int renderHeads(GuiGraphics graphics, List<Guest> guests, int x, int y, int width, int mouseX, int mouseY) {
        int step = HEAD + 4, perLine = (width - 2 + 4) / step;
        for (int i = 0; i < guests.size(); i++) {
            Guest guest = guests.get(i);
            int headX = x + 1 + i % perLine * step, headY = y + i / perLine * step;
            if (inSight(headY, HEAD)) drawHead(graphics, guest.entityId(), tokenOf(guest.job()), headX, headY, mouseX, mouseY);
            hit(headX, headY, HEAD, HEAD, null, wordsOf(guest), List.of());
        }
        return y + (guests.size() + perLine - 1) / perLine * step;
    }

    /** What the tavern has, one line each; hovering one lights its spots up in the room. */
    private int renderRoom(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        Snapshot tavern = now();
        Room room = tavern.room();
        if (tavern.trouble() == TavernRoomMenu.Trouble.ROOM) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.tavern.no_room", "There is no closed room to look at. The Tips say what to check."), x + 1, y, width - 2, StorageUi.MUTED);
        }
        if (!room.loaded()) return drawNote(graphics, notLoaded(), x + 1, y, width - 2, StorageUi.MUTED);
        y = heading(graphics, Tr.s("screen.dynamicvillages.tavern.section.music", "Music"), x, y);
        y = piece(graphics, Items.NOTE_BLOCK, Tr.s("screen.dynamicvillages.tavern.row.stage", "Note blocks, jukeboxes"), false,
                Tr.lines("screen.dynamicvillages.tavern.row.stage.tip", "The bard's stage.\nOne is enough."), room.stages(), x, y, width, mouseX, mouseY);
        y = renderStage(graphics, room, x, y, width, mouseX, mouseY);
        y = count(graphics, Tr.s("screen.dynamicvillages.tavern.row.band", "Band places"), of(room.band().size(), BardActivity.BAND_MOST), BAND, room.band(), x, y, width, mouseX, mouseY, bandTip());
        y = thing(graphics, tokenOf(Profession.BARD), Tr.s("screen.dynamicvillages.tavern.row.bards", "Bards in the village"), tavern.bards() < 0 ? "?" : tavern.bards() + "", tavern.bards() == 0, false,
                Tr.lines("screen.dynamicvillages.tavern.row.bards.tip", "Only bards that are close enough\nto be loaded are counted."), List.of(), x, y, width, mouseX, mouseY);

        y = heading(graphics, Tr.s("screen.dynamicvillages.tavern.section.places", "Places for guests"), x, y + 5);
        y = piece(graphics, Items.OAK_STAIRS, Tr.s("screen.dynamicvillages.tavern.row.chairs", "Chairs inside"), false,
                Tr.lines("screen.dynamicvillages.tavern.row.chairs.tip", "Guests take these first."), room.chairs(), x, y, width, mouseX, mouseY);
        if (!room.stuckChairs().isEmpty()) {
            y = piece(graphics, Items.OAK_STAIRS, Tr.s("screen.dynamicvillages.tavern.row.stuck", "Chairs nobody can use"), true,
                    Tr.lines("screen.dynamicvillages.tavern.view.stuck", "Nobody can sit here.\nKeep a free tile next to this chair."), room.stuckChairs(), x, y, width, mouseX, mouseY);
        }
        y = thing(graphics, Items.OAK_DOOR, Tr.s("screen.dynamicvillages.tavern.row.outside", "Chairs near the door"), room.outsideChairs() + "", room.outsideChairs() == 0, false,
                Tr.lines("screen.dynamicvillages.tavern.row.outside.tip", "Chairs outside, up to %s blocks\nfrom the door. Guests sit there\nwhen the inside is full.", TavernRoomReport.OUTSIDE_REACH), List.of(), x, y, width, mouseX, mouseY);
        y = thing(graphics, Items.LEATHER_BOOTS, Tr.s("screen.dynamicvillages.tavern.row.standing", "Standing guests"), room.standing() + "", room.standing() == 0, false,
                Tr.lines("screen.dynamicvillages.tavern.row.standing.tip", "Every %s free floor tiles hold one.\nTiles by the door and in front\nof chairs do not count.", TavernLifeBalance.STAND_TILES_PER_GUEST), List.of(), x, y, width, mouseX, mouseY);
        y = count(graphics, Tr.s("screen.dynamicvillages.tavern.row.bar", "Bar spots"), room.barTiles().size(), BAR, room.barTiles(), x, y, width, mouseX, mouseY, barTip());

        y = heading(graphics, Tr.s("screen.dynamicvillages.tavern.section.fun", "Fun at the tables"), x, y + 5);
        y = fun(graphics, Items.HONEY_BOTTLE, Tr.s("screen.dynamicvillages.tavern.row.toast", "Chair pairs for a toast"), room.toastPairs(), room.toastChairs(), x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.tavern.row.toast.tip", "Two chairs side by side facing the same way,\nor facing each other up to %s blocks apart.", TavernTables.ACROSS_MAX_BLOCKS));
        y = fun(graphics, Items.OAK_FENCE, Tr.s("screen.dynamicvillages.tavern.row.wrestle", "Arm wrestling tables"), room.wrestleSpots(), room.wrestleTables(), x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.tavern.row.wrestle.tip", "Two chairs facing each other with\none bare table block between them."));
        y = fun(graphics, Items.BONE_BLOCK, Tr.s("screen.dynamicvillages.tavern.row.dice", "Dice tables"), room.diceTables(), room.diceBlocks(), x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.tavern.row.dice.tip", "Two or more chairs facing one bare table block,\nor two table blocks side by side."));

        y = heading(graphics, Tr.s("screen.dynamicvillages.tavern.section.night", "Staying the night"), x, y + 5);
        y = piece(graphics, Items.RED_BED, Tr.s("screen.dynamicvillages.tavern.row.beds", "Guest beds"), false,
                Tr.lines("screen.dynamicvillages.tavern.row.beds.tip", "For a visiting merchant or nomads.\nNomads only use them when there is\na free bed for each of them."), room.beds(), x, y, width, mouseX, mouseY);
        for (BedGuest guest : tavern.beds()) {
            y = thing(graphics, Items.EMERALD, Tr.s("screen.dynamicvillages.tavern.row.bed_taken", "Taken for tonight"), trim(nameOf(guest), width / 2), false, false,
                    Tr.lines("screen.dynamicvillages.tavern.row.bed_taken.tip", "Guests pick their beds in the evening.\nEach bed is free again in the morning."), List.of(guest.bed()), x, y, width, mouseX, mouseY);
        }
        if (room.villagerBeds() > 0) {
            y = thing(graphics, Items.WHITE_BED, Tr.s("screen.dynamicvillages.tavern.row.villager_beds", "Beds of villagers"), room.villagerBeds() + "", false, false,
                    Tr.lines("screen.dynamicvillages.tavern.row.villager_beds.tip", "Villagers live in these,\nso visitors leave them alone."), List.of(), x, y, width, mouseX, mouseY);
        }
        return thing(graphics, Items.CHEST, Tr.s("screen.dynamicvillages.tavern.row.chest", "Thank you chest"), room.chest() == null ? Tr.s("screen.dynamicvillages.tavern.no", "No") : Tr.s("screen.dynamicvillages.tavern.yes", "Yes"),
                room.chest() == null, false, Tr.lines("screen.dynamicvillages.tavern.row.chest.tip", "A chest or barrel in the room.\nGuests who slept here leave\nfood or emeralds in it."),
                room.chest() == null ? List.of() : List.of(room.chest()), x, y, width, mouseX, mouseY);
    }

    private static String of(int some, int all) { return Tr.s("screen.dynamicvillages.tavern.of", "%1$s of %2$s", some, all); }

    private int fun(GuiGraphics graphics, Item icon, String label, int many, Collection<BlockPos> lights, int x, int y, int width, int mouseX, int mouseY, List<Component> tooltip) {
        return thing(graphics, icon, label, many + "", many == 0, false, tooltip, lights, x, y, width, mouseX, mouseY);
    }

    /** Which note block or jukebox is the stage: only a line when there is a choice, a button back when the player made one. */
    private int renderStage(GuiGraphics graphics, Room room, int x, int y, int width, int mouseX, int mouseY) {
        if (!canPick() && room.picked() == null) return y;
        boolean picked = room.picked() != null, gone = picked && !room.picked().equals(room.stage());
        y = thing(graphics, Items.JUKEBOX, Tr.s("screen.dynamicvillages.tavern.row.stage_used", "The stage"),
                picked && !gone ? Tr.s("screen.dynamicvillages.tavern.stage.picked", "Your pick") : Tr.s("screen.dynamicvillages.tavern.stage.automatic", "Automatic"), false, false,
                !menu.rights().mayChange() ? lockedTip()
                        : canPick() ? Tr.lines("screen.dynamicvillages.tavern.row.stage_used.tip", "The band plays round this one.\nClick another note block or jukebox\nin the room to move the stage.\nA band that is playing now stays put.")
                        : Tr.lines("screen.dynamicvillages.tavern.row.stage_used.one", "The band plays round this one."),
                room.stage() == null ? List.of() : List.of(room.stage()), x, y, width, mouseX, mouseY);
        if (!picked) return y;
        if (gone) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.tavern.stage.gone", "The block you picked is gone, so the band uses another one until it is back."), x + 3, y + 2, width - 3, StorageUi.GOLD);
        }
        if (!menu.rights().mayChange()) return y;
        bigButton(graphics, new ItemStack(Items.NOTE_BLOCK), Tr.s("screen.dynamicvillages.tavern.stage.again", "Choose for me again"), true, x, y + 2, width, mouseX, mouseY, () -> pickStage(null),
                Tr.lines("screen.dynamicvillages.tavern.stage.automatic.tip", "Let the game choose the stage again."));
        return y + BIG_BUTTON_H + 5;
    }
}
