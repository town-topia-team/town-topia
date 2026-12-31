package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.network.InfirmaryRoomPayloads;
import com.alex.test.ui.InfirmaryRoomMenu;
import com.alex.test.ui.InfirmaryRoomMenu.Snapshot;
import com.alex.test.ui.InfirmaryRoomMenu.Trouble;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.villagers.cleric.behavior.FightPotions;
import com.alex.test.village.villagers.cleric.behavior.InfirmaryReport.Care;
import com.alex.test.village.villagers.cleric.behavior.InfirmaryReport.Doing;
import com.alex.test.village.villagers.cleric.behavior.InfirmaryReport.Goods;
import com.alex.test.village.villagers.cleric.behavior.InfirmaryReport.Healer;
import com.alex.test.village.villagers.cleric.behavior.InfirmaryReport.OrderState;
import com.alex.test.village.villagers.cleric.behavior.InfirmaryReport.Ordered;
import com.alex.test.village.villagers.cleric.behavior.InfirmaryReport.Patient;
import com.alex.test.village.villagers.cleric.behavior.InfirmaryReport.Room;
import com.alex.test.village.villagers.cleric.potions.PotionKind;
import com.alex.test.village.villagers.cleric.potions.PotionOrderRules;
import com.alex.test.village.villagers.cleric.potions.PotionOrders;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.registry.VillagerJobManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * One Infirmary, looked at from its token or through the Mayor (12-26), since 12-28 as {@link WorkRoomScreen} shows a
 * room. What the clerics brew and what is ordered from them hangs on the wall. The side panel shows who is hurt and
 * the beds, what is wrong or would help, the clerics with their bottles and what they brew with, and takes the player's
 * orders of potions.
 */
public final class InfirmaryRoomScreen extends WorkRoomScreen<InfirmaryRoomMenu> {
    private static final int TAB_TIPS = 1, TAB_CLERICS = 2, TAB_ORDERS = 3;
    private static final int PATIENT_H = 39, ORDER_H = 47, KIND_H = 19;

    /** The herb bottles in the clerics' pictures: green, to tell them from the red healing potions. */
    private static final ItemStack HERBS = new ItemStack(Items.SPLASH_POTION);
    static {
        HERBS.set(DataComponents.POTION_CONTENTS, new PotionContents(Optional.empty(), Optional.of(0x79A84E), List.of()));
    }

    /** The cells of the room somebody in it can be on, beds too, of {@link #tilesOf}. */
    private Set<BlockPos> tiles = Set.of();
    @Nullable private Room tilesOf;

    public InfirmaryRoomScreen(InfirmaryRoomMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    private Room room() { return menu.snapshot().room(); }
    private boolean isUsable() { return menu.snapshot().trouble() == Trouble.NONE; }

    /** To the server, with a click to hear: the change itself shows only once it has answered. */
    private static void send(CustomPacketPayload packet) {
        PacketDistributor.sendToServer(packet);
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
    }

    // =========================================================================
    // The room
    // =========================================================================

    @Override Item token() { return ModItems.INFIRMARY.get(); }
    @Override Item jobToken() { return VillagerJobManager.tokenItem(Profession.CLERIC); }
    @Override String placeName() { return Tr.s("screen.dynamicvillages.infirmary.key.free", "Free bed"); }
    @Override List<Key> keys() {
        return List.of(new Key(SPOT, placeName()), new Key(USED, Tr.s("screen.dynamicvillages.infirmary.key.taken", "Taken bed")));
    }

    @Override void drawWall(GuiGraphics graphics, int x, int y, int width, int height, int headH) {
        WorkRoomLook.plasterWall(graphics, x, y, width, height, headH);
    }

    @Override Model model() {
        Room room = room();
        List<Place> places = new ArrayList<>();
        for (BlockPos pos : bedCells(room.beds())) places.add(new Place(pos, null));
        for (BlockPos pos : room.stands()) places.add(new Place(pos, null));
        for (BlockPos pos : room.shelves()) places.add(new Place(pos, null));
        return new Model(room.floor(), places, new HashSet<>(bedCells(room.spareBeds())));
    }

    /** Beds are named by their heads: the head and the foot of each. */
    private static List<BlockPos> bedCells(Collection<BlockPos> heads) {
        List<BlockPos> cells = new ArrayList<>();
        for (BlockPos head : heads) {
            cells.add(head);
            BlockPos foot = TavernRoomScreen.footOf(Minecraft.getInstance().level, head);
            if (foot != null) cells.add(foot);
        }
        return cells;
    }

    @Override Set<BlockPos> used() { return Set.of(); }

    /** A ribbon over the foot end of every bed: whether it is free. */
    @Override void addMarks(RoomSchematicView view, @Nullable ClientLevel world) {
        for (BlockPos head : room().beds()) {
            BlockPos foot = TavernRoomScreen.footOf(world, head);
            if (foot == null || !shown(head)) continue;
            Direction end = Direction.getNearest(foot.getX() - head.getX(), 0, foot.getZ() - head.getZ());
            double x0 = foot.getX() + (end == Direction.EAST ? 0.78 : 0.03), x1 = foot.getX() + (end == Direction.WEST ? 0.22 : 0.97);
            double z0 = foot.getZ() + (end == Direction.SOUTH ? 0.78 : 0.03), z1 = foot.getZ() + (end == Direction.NORTH ? 0.22 : 0.97);
            view.addBox(x0, foot.getY() + 0.57, z0, x1, foot.getY() + 0.6, z1, inBed(head) == null ? SPOT : USED, foot, null, 0, true);
        }
    }

    /** Everybody in the room besides the clerics: the patients. */
    @Override Map<Integer, List<Component>> others() {
        Map<Integer, List<Component>> people = new HashMap<>();
        for (Patient patient : menu.snapshot().patients()) if (isInside(patient.entityId())) people.put(patient.entityId(), patientTip(patient));
        for (Healer healer : menu.snapshot().healers()) people.remove(healer.entityId());
        return people;
    }

    private boolean isInside(int entityId) {
        ClientLevel world = Minecraft.getInstance().level;
        Entity entity = world == null ? null : world.getEntity(entityId);
        if (entity == null) return false;
        Room room = room();
        if (room != tilesOf) {
            tilesOf = room;
            tiles = new HashSet<>(room.floor());
            tiles.addAll(room.beds());
            tiles.addAll(room.spareBeds());
        }
        BlockPos at = entity.blockPosition();
        // Lying down one may be a tile off.
        int round = entity.getPose() == Pose.SLEEPING ? 1 : 0;
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-round, -1, -round), at.offset(round, 1, round))) if (tiles.contains(pos)) return true;
        return false;
    }

    /** What to light up for somebody: themselves and their bed or stand, as far as they are in this room. */
    private List<BlockPos> lightsOf(int entityId, @Nullable BlockPos place) {
        List<BlockPos> lights = new ArrayList<>();
        if (isInside(entityId)) lights.add(targetOf(entityId));
        if (place != null && room().beds().contains(place)) lights.addAll(bedCells(List.of(place)));
        else if (place != null && room().stands().contains(place)) lights.add(place);
        return lights;
    }

    @Override void describe(@Nullable ClientLevel world) {
        Room room = room();
        for (BlockPos bed : room.beds()) {
            Patient patient = inBed(bed);
            for (BlockPos cell : bedCells(List.of(bed))) {
                tip(cell, named(world, bed, Items.RED_BED), patient == null ? bedTip()
                        : List.of(Component.literal(patient.name()), Component.literal(careOf(patient)).withColor(inkOf(patient))));
            }
        }
        for (BlockPos cell : bedCells(room.spareBeds())) tip(cell, named(world, cell, Items.RED_BED), spareTip());
        for (BlockPos stand : room.stands()) {
            tip(stand, named(world, stand, Items.BREWING_STAND));
            Healer at = null;
            for (Healer healer : menu.snapshot().healers()) if (stand.equals(healer.stand())) at = healer;
            if (at != null && at.percent() >= 0) tip(stand, List.of(Component.literal(at.name()), Component.literal(brewOf(at) + " " + at.percent() + "%").withColor(USED)));
            else tip(stand, Tr.lines("screen.dynamicvillages.infirmary.view.stand", "The cleric brews here.\nWhat you put in stays yours."));
        }
        for (BlockPos shelf : room.shelves()) tip(shelf, named(world, shelf, Items.CHEST), shelfTip());
        describeShared(Map.of(), List.of());
    }

    private static List<Component> bedTip() {
        return Tr.lines("screen.dynamicvillages.infirmary.view.bed", "Free. A hurt villager can lie down here.");
    }

    private static List<Component> spareTip() {
        return Tr.lines("screen.dynamicvillages.infirmary.view.spare_bed", "Not used.\nAn Infirmary takes six patients at most.");
    }

    private static List<Component> shelfTip() {
        return Tr.lines("screen.dynamicvillages.infirmary.view.shelf", "A chest of the Infirmary.\nPotions you order are laid in here.");
    }

    @Nullable private Patient inBed(BlockPos bed) {
        for (Patient patient : menu.snapshot().patients()) if (bed.equals(patient.bed())) return patient;
        return null;
    }

    // =========================================================================
    // Words
    // =========================================================================

    private static String careOf(Patient patient) {
        if (patient.visited()) return Tr.s("screen.dynamicvillages.infirmary.care.visited", "The cleric is with them");
        return switch (patient.care()) {
            case ON_THE_GROUND -> Tr.s("screen.dynamicvillages.infirmary.care.ground", "On the ground!");
            case IN_BED -> Tr.s("screen.dynamicvillages.infirmary.care.bed", "In bed");
            case ASLEEP_IN_BED -> Tr.s("screen.dynamicvillages.infirmary.care.asleep", "Asleep in bed");
            case ON_THE_WAY -> Tr.s("screen.dynamicvillages.infirmary.care.way", "On the way to bed");
            case NO_FREE_BED -> isWellAgain(patient) ? Tr.s("screen.dynamicvillages.infirmary.care.saved_no_bed", "Saved today, no free bed")
                    : Tr.s("screen.dynamicvillages.infirmary.care.no_bed", "Hurt, no free bed");
            case UP -> isWellAgain(patient) ? Tr.s("screen.dynamicvillages.infirmary.care.saved_up", "Saved today, still up")
                    : Tr.s("screen.dynamicvillages.infirmary.care.up", "Hurt, still up");
        };
    }

    /** In the list for the rest he should have, not for his health. */
    private static boolean isWellAgain(Patient patient) {
        return patient.savedToday() && patient.health() * 2 > patient.maxHealth();
    }

    private static List<Component> patientTip(Patient patient) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.literal(patient.name()));
        if (patient.job() != Profession.NONE) lines.add(Component.literal(patient.job().shownName()));
        lines.add(Component.literal(Tr.s("screen.dynamicvillages.infirmary.health", "Health: %s of %s", patient.health(), patient.maxHealth())));
        lines.add(Component.literal(careOf(patient)));
        // Only of one who does: up and about, waiting for a bed or a bell, he is not resting.
        boolean toBed = patient.bed() != null;
        if (patient.savedToday() && !toBed) lines.addAll(Tr.lines("screen.dynamicvillages.infirmary.saved_up.tip", "They were struck down today\nand got up again."));
        else if (patient.savedToday()) lines.addAll(Tr.lines("screen.dynamicvillages.infirmary.saved.tip", "They were struck down today\nand got up again.\nThey rest in bed until morning."));
        else if (patient.secondsLeft() >= 0) {
            lines.add(Component.literal(Tr.s("screen.dynamicvillages.infirmary.left", "Up again in about %s s, sooner with the cleric's help", patient.secondsLeft())));
        }
        return lines;
    }

    private static String brewOf(Healer healer) {
        if (healer.order() != null && healer.fight()) return Tr.s("screen.dynamicvillages.infirmary.brew.fight", "For the next fight: %s", nameOf(healer.order()));
        if (healer.order() != null) return Tr.s("screen.dynamicvillages.infirmary.brew.order", "For an order: %s", nameOf(healer.order()));
        return healer.strong() ? Tr.s("screen.dynamicvillages.infirmary.brew.potions", "Brewing healing potions")
                : Tr.s("screen.dynamicvillages.infirmary.brew.herbs", "Brewing herb bottles");
    }

    private static int inkOf(Patient patient) {
        return patient.care() == Care.ON_THE_GROUND ? StorageUi.DENIED
                : patient.visited() || patient.care() == Care.IN_BED || patient.care() == Care.ASLEEP_IN_BED ? USED
                : isWellAgain(patient) ? StorageUi.MUTED : StorageUi.GOLD;
    }

    // =========================================================================
    // The clerics
    // =========================================================================

    @Override List<Worker> workers() {
        return menu.snapshot().healers().stream().map(this::worker).toList();
    }

    private Worker worker(Healer healer) {
        List<Work> belt = new ArrayList<>();
        boolean own = healer.percent() >= 0 && healer.order() == null, fight = healer.percent() >= 0 && healer.fight();
        addBottles(belt, HERBS, healer.herbs(), own && !healer.strong(), Tr.s("screen.dynamicvillages.infirmary.herbs", "Herb bottles"),
                Tr.lines("screen.dynamicvillages.infirmary.herbs.tip", "Made from herbs, need nothing from storage.\nThrown at the hurt, they heal a little."));
        addBottles(belt, PotionOrders.bottle(PotionKind.HEALING), healer.potions(), own && healer.strong(), Tr.s("screen.dynamicvillages.infirmary.potions", "Healing potions"),
                Tr.lines("screen.dynamicvillages.infirmary.potions.tip", "Heal more than herb bottles.\nThree take 1 nether wart and 1 melon slice."));
        addBottles(belt, PotionOrders.bottle(PotionKind.STRENGTH), healer.strength(), fight && healer.order() == PotionKind.STRENGTH,
                Tr.s("screen.dynamicvillages.infirmary.fight.strength", "Strength for the guards"),
                Tr.lines("screen.dynamicvillages.infirmary.fight.strength.tip", "Brewed when a raid is on its way.\nThe cleric hands one to each guard,\nwho drinks it when the raiders come."));
        addBottles(belt, PotionOrders.bottle(PotionKind.WEAKNESS), healer.weakness(), fight && healer.order() == PotionKind.WEAKNESS,
                FightPotions.on ? Tr.s("screen.dynamicvillages.infirmary.fight.weakness", "Weakness to throw")
                        : Tr.s("screen.dynamicvillages.infirmary.cure.weakness", "Weakness for the Cursed"),
                FightPotions.on ? Tr.lines("screen.dynamicvillages.infirmary.fight.weakness.tip", "Thrown at the monster that hits hardest.\nThree take 1 nether wart and 1 spider eye.")
                        : Tr.lines("screen.dynamicvillages.infirmary.cure.weakness.tip", "With a golden apple from storage\nit cures a Cursed villager.\nThree take 1 nether wart and 1 spider eye."));
        // One that is hurt itself: that comes before what it does.
        Patient hurt = asPatient(healer);
        boolean down = hurt != null && !hurt.visited() && (hurt.care() == Care.ON_THE_GROUND || hurt.care() == Care.IN_BED || hurt.care() == Care.ASLEEP_IN_BED);
        return new Worker(healer.entityId(), healer.name(), healer.level(), isInside(healer.entityId()), down ? careOf(hurt) : doing(healer),
                down ? inkOf(hurt) : inkOf(isAtWork(healer), healer.doing() == Doing.ASLEEP, healer.reason()), hurt != null ? patientTip(hurt) : healerTip(healer), belt);
    }

    @Nullable private Patient asPatient(Healer healer) {
        for (Patient patient : menu.snapshot().patients()) if (patient.entityId() == healer.entityId() && !isWellAgain(patient)) return patient;
        return null;
    }

    /** One kind of bottle on the belt, with its number; left out while there is none and none is brewed. */
    private static void addBottles(List<Work> belt, ItemStack look, int count, boolean brewed, String name, List<Component> about) {
        if (count <= 0 && !brewed) return;
        List<Component> words = new ArrayList<>(List.of(Component.literal(name + ": " + count)));
        if (brewed) words.add(Tr.c("screen.dynamicvillages.infirmary.brewed_now", "Three more are being brewed").withColor(USED));
        words.addAll(about);
        belt.add(new Work(look, count, brewed, false, false, words, 1, count + ""));
    }

    private static boolean isAtWork(Healer healer) {
        return healer.doing() != Doing.ASLEEP && healer.doing() != Doing.BREAK;
    }

    private static String doing(Healer healer) {
        return switch (healer.doing()) {
            case HEALING -> Tr.s("screen.dynamicvillages.infirmary.doing.healing", "Helping the hurt");
            case VISITING -> Tr.s("screen.dynamicvillages.infirmary.doing.visiting", "Visiting somebody");
            case BREWING -> healer.percent() >= 0 ? brewOf(healer) : Tr.s("screen.dynamicvillages.infirmary.doing.brewing", "Getting ready to brew");
            case SHELVING -> Tr.s("screen.dynamicvillages.infirmary.doing.shelving", "Putting potions away");
            case PRAYING -> Tr.s("screen.dynamicvillages.infirmary.doing.praying", "Praying for the village");
            case ON_CALL -> Tr.s("screen.dynamicvillages.infirmary.doing.on_call", "Standing by in the fight");
            case WORKING -> Tr.s("screen.dynamicvillages.kitchen.cook.working", "At work");
            case ASLEEP -> Tr.s("screen.dynamicvillages.kitchen.cook.asleep", "Asleep");
            case BREAK -> healer.reason() == WorkReason.NONE ? Tr.s("screen.dynamicvillages.kitchen.cook.break", "Not at work now")
                    : WorkReasonText.title(healer.reason(), Profession.CLERIC);
        };
    }

    private static List<Component> healerTip(Healer healer) {
        List<Component> lines = new ArrayList<>(List.of(Component.literal(healer.name())));
        boolean idle = healer.doing() == Doing.BREAK;
        lines.add(Component.literal(doing(healer)).withColor(isAtWork(healer) ? USED : idle ? WorkReasonText.colour(healer.reason()) : StorageUi.MUTED));
        if (idle && healer.reason() != WorkReason.NONE) lines.addAll(WorkReasonText.fix(healer.reason(), Profession.CLERIC));
        if (healer.percent() >= 0) lines.add(Component.literal(brewOf(healer) + " " + healer.percent() + "%").withColor(USED));
        lines.addAll(Tr.lines("screen.dynamicvillages.infirmary.belt.count", "Bottles on the belt: %1$s of %2$s.\nA higher level carries more.",
                healer.herbs() + healer.potions(), healer.most()));
        return lines;
    }

    // =========================================================================
    // On the wall: what is brewed, then what is ordered
    // =========================================================================

    @Override List<Slip> workSlips() {
        List<Slip> slips = new ArrayList<>();
        for (Healer healer : menu.snapshot().healers()) {
            if (healer.percent() < 0) continue;
            // A brew for an order shows on the order's own slip; not that of a second cleric at it, or of an order taken back.
            if (menu.snapshot().orders().stream().anyMatch(order -> !healer.fight() && order.kind() == healer.order() && order.percent() == healer.percent())) continue;
            ItemStack look = healer.order() != null ? PotionOrders.bottle(healer.order()) : healer.strong() ? PotionOrders.bottle(PotionKind.HEALING) : HERBS;
            List<Component> words = new ArrayList<>(List.of(Component.literal(brewOf(healer)), Component.literal(healer.name() + ", " + healer.percent() + "%").withColor(USED)));
            words.addAll(Tr.lines("screen.dynamicvillages.infirmary.brew.tip", "Three bottles at a time.\nCalled away, the cleric goes on later."));
            slips.add(new Slip(look, PotionOrderRules.BATCH + "", WorkRoomLook.SLIP_NOW, healer.percent() / 100.0, false, words, lightsOf(healer.entityId(), healer.stand())));
        }
        for (Ordered order : menu.snapshot().orders()) {
            boolean ready = order.state() == OrderState.READY || order.state() == OrderState.SHELVING;
            slips.add(new Slip(PotionOrders.bottle(order.kind()), order.count() + "", ready || order.percent() >= 0 ? WorkRoomLook.SLIP_NOW : 0,
                    ready ? 1 : Math.max(0, order.percent()) / 100.0, true, orderTip(order), room().shelves()));
        }
        return slips;
    }

    @Override String slipTitle() { return Tr.s("screen.dynamicvillages.infirmary.slips", "Brewing and orders"); }
    @Override String noSlips() { return Tr.s("screen.dynamicvillages.infirmary.slips.none", "Nothing is brewed or ordered now"); }

    // =========================================================================
    // Tips: what is wrong, then what would help
    // =========================================================================

    /** Whether every cleric is known and switched off in its settings. */
    private boolean allOff() {
        Snapshot now = menu.snapshot();
        return !now.healers().isEmpty() && now.unseen() == 0 && now.healers().stream().allMatch(healer -> healer.reason() == WorkReason.WORK_SWITCHED_OFF);
    }

    /** The patients without those who are well and only rest. */
    private int hurt() {
        return (int) menu.snapshot().patients().stream().filter(patient -> !isWellAgain(patient)).count();
    }

    @Override List<Tip> tips() {
        Snapshot now = menu.snapshot();
        Room room = now.room();
        List<Tip> tips = new ArrayList<>();
        if (now.trouble() == Trouble.ROOM) {
            tips.add(new Tip(true, Items.OAK_DOOR, Tr.s("screen.dynamicvillages.kitchen.tip.room", "The room is not closed"),
                    Tr.s("screen.dynamicvillages.kitchen.tip.room.how", "Check the walls, the roof and the door next to the token."), List.of()));
        } else if (now.trouble() == Trouble.WAY) {
            tips.add(new Tip(true, Items.OAK_DOOR, Tr.s("screen.dynamicvillages.kitchen.tip.way", "Villagers can't get here"),
                    Tr.s("screen.dynamicvillages.kitchen.tip.way.how", "Clear or repair the path to this door."), List.of()));
        }
        // An open room's beds and chests are not counted: only what is wrong with the room is known.
        boolean known = now.trouble() != Trouble.ROOM;
        if (known && room.beds().isEmpty()) {
            tips.add(new Tip(true, Items.RED_BED, Tr.s("screen.dynamicvillages.infirmary.status.no_beds", "No beds yet"),
                    Tr.s("screen.dynamicvillages.infirmary.tip.beds.how", "Put a bed in this room. Badly hurt villagers lie down in it and get well."), List.of()));
        }
        if (now.healers().isEmpty() && now.unseen() == 0) {
            tips.add(new Tip(true, jobToken(), Tr.s("screen.dynamicvillages.infirmary.tip.cleric", "The village has no cleric"),
                    Tr.s("screen.dynamicvillages.infirmary.tip.cleric.how", "Give a villager the Cleric job. Until then the hurt heal slowly and nobody brews."), List.of()));
        }
        if (allOff()) {
            tips.add(new Tip(true, Items.COMPARATOR, Tr.s("screen.dynamicvillages.infirmary.tip.off", "Healing is switched off"),
                    Tr.s("screen.dynamicvillages.infirmary.tip.off.how", "Open a cleric's settings and switch Working on."), List.of()));
        }
        if (known && room.stands().isEmpty()) {
            tips.add(new Tip(false, Items.BREWING_STAND, Tr.s("screen.dynamicvillages.infirmary.tip.stand", "A brewing stand"),
                    Tr.s("screen.dynamicvillages.infirmary.tip.stand.how", "Without one the cleric brews by hand, which takes twice as long."), List.of()));
        }
        if (known && room.shelves().isEmpty()) {
            tips.add(new Tip(false, Items.CHEST, Tr.s("screen.dynamicvillages.infirmary.tip.chest", "A chest for potions"),
                    Tr.s("screen.dynamicvillages.infirmary.order.need_shelf", "Put a chest or a barrel in the Infirmary first. Finished potions are laid in it."), List.of()));
        }
        if (known && room.beds().size() == 1) {
            tips.add(new Tip(false, Items.RED_BED, Tr.s("screen.dynamicvillages.infirmary.tip.more_beds", "More beds"),
                    Tr.s("screen.dynamicvillages.infirmary.more_beds", "Every bed more is a patient more, up to six."), List.of()));
        }
        if (now.goods().wart() <= 0) {
            tips.add(new Tip(false, Items.NETHER_WART, Tr.s("screen.dynamicvillages.infirmary.tip.wart", "Nether wart for potions"),
                    Tr.s("guide.dynamicvillages.hurt.wart", "Better potions need nether wart. Put down soul sand in the village and plant one wart on it. A Farmer fills the rest.") + " "
                            + Tr.s("screen.dynamicvillages.infirmary.wart.tip", "Up to 8 are kept for the Farmer's bare soul sand."), List.of()));
        }
        if (now.goods().of(PotionKind.HEALING) <= 0) {
            tips.add(new Tip(false, Items.MELON_SLICE, Tr.s("screen.dynamicvillages.infirmary.tip.melon", "Melon slices for potions"),
                    Tr.s("screen.dynamicvillages.infirmary.tip.melon.how", "Healing potions need them. A Farmer grows melons. Until then the cleric makes herb bottles."), List.of()));
        }
        return tips;
    }

    // =========================================================================
    // The panel
    // =========================================================================

    @Override List<Tab> tabs(List<Tip> tips) {
        int hurt = hurt();
        return List.of(new Tab(Items.RED_BED, Tr.s("screen.dynamicvillages.infirmary.tab.patients", "Patients"), hurt == 0 ? null : hurt + ""),
                new Tab(Items.BELL, tips.isEmpty() ? Tr.s("screen.dynamicvillages.kitchen.tab.tips", "Tips")
                        : Tr.s("screen.dynamicvillages.kitchen.tab.tips_count", "Tips (%s)", tips.size()), tips.isEmpty() ? null : tips.size() + ""),
                new Tab(jobToken(), Tr.s("screen.dynamicvillages.infirmary.tab.clerics", "Clerics"), null),
                new Tab(Items.BREWING_STAND, Tr.s("screen.dynamicvillages.infirmary.tab.orders", "Orders"), null));
    }

    @Override int renderPage(GuiGraphics graphics, int tab, List<Tip> tips, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        return switch (tab) {
            case TAB_TIPS -> renderTipsPage(graphics, tips, x, y, width);
            case TAB_CLERICS -> renderClerics(graphics, x, y, width, mouseX, mouseY, hoverY);
            case TAB_ORDERS -> renderOrders(graphics, x, y, width, mouseX, hoverY);
            default -> renderPatients(graphics, x, y, width, mouseX, hoverY);
        };
    }

    /** Whether the hurt can come here, how many there are, and how many of the beds are taken. */
    @Override void renderStatus(GuiGraphics graphics, int x, int y, int width) {
        Snapshot now = menu.snapshot();
        Tip trouble = tips().stream().filter(Tip::broken).findFirst().orElse(null);
        boolean unseen = trouble == null && now.healers().isEmpty();
        int beds = now.room().beds().size(), taken = takenBeds().size();
        boolean full = trouble == null && !unseen && taken >= beds;
        graphics.drawString(font, trim(trouble != null ? trouble.title() : unseen ? Tr.s("screen.dynamicvillages.infirmary.status.unseen", "No cleric in sight now")
                : full ? Tr.s("screen.dynamicvillages.infirmary.status.full", "Every bed is taken") : Tr.s("screen.dynamicvillages.infirmary.status.ready", "Ready for the hurt"), width), x, y,
                trouble != null ? StorageUi.DENIED : unseen || full ? StorageUi.GOLD : StorageUi.TEXT, false);
        int clerics = now.healers().size(), hurt = hurt();
        graphics.drawString(font, trim(clerics == 1 ? Tr.s("screen.dynamicvillages.infirmary.status.cleric", "1 cleric, %s hurt", hurt)
                : Tr.s("screen.dynamicvillages.infirmary.status.clerics", "%1$s clerics, %2$s hurt", clerics, hurt), width), x, y + 11, StorageUi.MUTED, false);
        hit(x, y, width, 20, null, Tr.lines("screen.dynamicvillages.infirmary.card.tip",
                "Badly hurt villagers lie down here when it is quiet.\nThey heal in bed, faster with the cleric's help."), List.of());

        graphics.renderFakeItem(new ItemStack(Items.RED_BED), x - 1, y + 21);
        String share = now.trouble() == Trouble.ROOM ? "" : beds == 0 ? Tr.s("screen.dynamicvillages.infirmary.status.beds.none", "no beds")
                : Tr.s("screen.dynamicvillages.infirmary.status.beds", "%1$s of %2$s taken", taken, beds);
        graphics.drawString(font, share, x + width - font.width(share), y + 25, beds == 0 ? StorageUi.MUTED : StorageUi.TEXT, false);
        WorkRoomLook.bar(graphics, x + 19, y + 26, width - 19 - font.width(share) - 6, beds == 0 ? 0 : taken / (double) beds, taken >= beds ? StorageUi.DENIED : StorageUi.ACCENT);
        hit(x, y + 21, width, 16, null, Tr.lines("screen.dynamicvillages.infirmary.card.beds.tip", "Beds with a patient in them,\nor with one on the way to them."), bedCells(now.room().beds()));
    }

    private List<BlockPos> takenBeds() {
        return room().beds().stream().filter(bed -> inBed(bed) != null).toList();
    }

    private static String notLoaded() {
        return Tr.s("screen.dynamicvillages.kitchen.not_loaded", "This part of the village is not loaded, so this is what the village remembers.");
    }

    // ------------------------------------------------------------- who is hurt, and the room

    /** Everybody who is hurt or was saved today, worst off first; then what the room has. */
    private int renderPatients(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        List<Patient> patients = menu.snapshot().patients();
        for (Patient patient : patients) {
            if (inSight(y, PATIENT_H)) renderPatient(graphics, patient, x, y, width, mouseX, mouseY);
            y += PATIENT_H;
        }
        if (patients.isEmpty()) {
            y = drawNote(graphics, Tr.s("screen.dynamicvillages.infirmary.patients.none",
                    "Nobody is badly hurt. Villagers at half their health or less come here when it is quiet."), x + 1, y + 2, width - 2, StorageUi.MUTED) + 2;
        }
        y = heading(graphics, Tr.s("screen.dynamicvillages.infirmary.section.room", "In this room"), x, y + 4);
        Room room = room();
        if (menu.snapshot().trouble() == Trouble.ROOM) {
            return drawNote(graphics, Tr.s("screen.dynamicvillages.kitchen.no_room", "There is no closed room to look at. The Tips say what to check."), x + 1, y, width - 2, StorageUi.MUTED);
        }
        List<BlockPos> free = room.beds().stream().filter(bed -> inBed(bed) == null).toList();
        y = count(graphics, Tr.s("screen.dynamicvillages.infirmary.row.free", "Free beds"), free.size(), SPOT, bedCells(free), x, y, width, mouseX, mouseY, bedTip());
        List<BlockPos> taken = takenBeds();
        y = count(graphics, Tr.s("screen.dynamicvillages.infirmary.row.taken", "Taken beds"), taken.size(), USED, bedCells(taken), x, y, width, mouseX, mouseY,
                Tr.lines("screen.dynamicvillages.infirmary.card.beds.tip", "Beds with a patient in them,\nor with one on the way to them."));
        if (!room.spareBeds().isEmpty()) {
            y = count(graphics, Tr.s("screen.dynamicvillages.infirmary.row.spare", "Beds too many"), room.spareBeds().size(), BAD, bedCells(room.spareBeds()), x, y, width, mouseX, mouseY, spareTip());
        }
        y = piece(graphics, Items.BREWING_STAND, Tr.s("screen.dynamicvillages.infirmary.stands", "Brewing stands"), false,
                Tr.lines("screen.dynamicvillages.infirmary.stands.tip", "One cleric works at one stand.\nBrewing by hand takes twice as long."), room.stands(), x, y, width, mouseX, mouseY);
        y = piece(graphics, Items.CHEST, Tr.s("screen.dynamicvillages.infirmary.row.chests", "Chests for potions"), false, shelfTip(), room.shelves(), x, y, width, mouseX, mouseY);
        return room.loaded() ? y : drawNote(graphics, notLoaded(), x + 1, y + 4, width - 2, StorageUi.MUTED);
    }

    private void renderPatient(GuiGraphics graphics, Patient patient, int x, int y, int width, int mouseX, int mouseY) {
        StorageUi.row(graphics, x, y, width, PATIENT_H - 3, false, StorageUi.inside(mouseX, mouseY, x, y, width, PATIENT_H - 3));
        Item token = VillagerJobManager.tokenItem(patient.job());
        graphics.renderFakeItem(new ItemStack(token == Items.AIR ? Items.RED_BED : token), x + 5, y + 9);
        int text = x + 27, right = x + width - 5;
        String health = patient.health() + "/" + patient.maxHealth();
        graphics.drawString(font, trim(patient.name(), right - text), text, y + 4, StorageUi.TEXT, false);
        graphics.drawString(font, trim(careOf(patient), right - text), text, y + 14, inkOf(patient), false);
        graphics.drawString(font, health, right - font.width(health), y + 25, StorageUi.TEXT, false);
        WorkRoomLook.bar(graphics, text + 1, y + 26, right - text - font.width(health) - 6, patient.health() / (double) Math.max(1, patient.maxHealth()), VillagerScreen.COL_HEALTH);
        hit(x, y, width, PATIENT_H - 3, null, patientTip(patient), lightsOf(patient.entityId(), patient.bed()));
    }

    private int renderTipsPage(GuiGraphics graphics, List<Tip> tips, int x, int y, int width) {
        y = renderTips(graphics, tips, x, y, width);
        if (!room().loaded()) return drawNote(graphics, notLoaded(), x, y, width, StorageUi.MUTED);
        return tips.isEmpty() ? drawNote(graphics, Tr.s("screen.dynamicvillages.infirmary.tips.fine", "All is well. The Infirmary has everything it needs."), x, y, width, StorageUi.ACCENT) : y;
    }

    // ------------------------------------------------------------- the clerics and what they brew with

    private int renderClerics(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY, int hoverY) {
        y = renderWorkers(graphics, workers(), menu.snapshot().unseen(), Tr.s("screen.dynamicvillages.infirmary.clerics.none", "There is no cleric yet. Give a villager the Cleric job."),
                Tr.s("screen.dynamicvillages.infirmary.clerics.unseen", "No cleric is near enough to be seen."),
                Tr.lines("screen.dynamicvillages.infirmary.unseen.tip", "Villagers that are not loaded now.\nThere may be a cleric among them."), x, y, width, mouseX, mouseY, hoverY);
        y = heading(graphics, Tr.s("screen.dynamicvillages.infirmary.section.goods", "To brew with"), x, y + 5);
        Goods goods = menu.snapshot().goods();
        List<Component> free = Tr.lines("screen.dynamicvillages.infirmary.goods.tip", "What the cleric may take: the village's own, to spare.\nThe Orders tab of a storage room can keep some back.");
        List<Component> wart = new ArrayList<>(Tr.lines("screen.dynamicvillages.infirmary.goods.every", "Goes into every potion"));
        wart.addAll(free);
        wart.addAll(Tr.lines("screen.dynamicvillages.infirmary.wart.tip", "Up to 8 are kept for the Farmer's bare soul sand."));
        good(graphics, Items.NETHER_WART, goods.wart(), wart, x + 1, y, mouseX, hoverY);
        int across = Math.max(1, (width - 2 + WorkRoomLook.SLOT_STEP - WorkRoomLook.SLOT) / WorkRoomLook.SLOT_STEP), at = 1;
        for (PotionKind kind : PotionKind.values()) {
            List<Component> words = new ArrayList<>(Tr.lines("screen.dynamicvillages.infirmary.goods.for", "For: %s", nameOf(kind)));
            words.addAll(free);
            good(graphics, PotionOrders.ingredient(kind), goods.of(kind), words, x + 1 + at % across * WorkRoomLook.SLOT_STEP, y + at / across * WorkRoomLook.SLOT_STEP, mouseX, hoverY);
            at++;
        }
        y += (at + across - 1) / across * WorkRoomLook.SLOT_STEP + 3;
        return drawNote(graphics, Tr.s("screen.dynamicvillages.infirmary.goods.note", "1 nether wart and 1 of the others make 3 potions. Herb bottles need nothing."), x + 1, y, width - 2, StorageUi.MUTED);
    }

    /** One thing to brew with in a slot, with how many; dark when there is none. */
    private void good(GuiGraphics graphics, Item item, int count, List<Component> about, int x, int y, int mouseX, int mouseY) {
        WorkRoomLook.slot(graphics, x, y, StorageUi.inside(mouseX, mouseY, x, y, WorkRoomLook.SLOT, WorkRoomLook.SLOT), 0);
        DishView.item(graphics, font, item, count > 0 ? DishView.count(count) : null, x, y, false);
        if (count <= 0) WorkRoomLook.veil(graphics, x, y);
        List<Component> words = new ArrayList<>(List.of(Component.literal(item.getDescription().getString() + ": " + Math.max(0, count))));
        words.addAll(about);
        hit(x, y, WorkRoomLook.SLOT, WorkRoomLook.SLOT, null, words, List.of());
    }

    // =========================================================================
    // Orders
    // =========================================================================

    /** The short name of a potion; its bottle's own name is in the hover text. */
    private static String nameOf(PotionKind kind) {
        return switch (kind) {
            case HEALING -> Tr.s("screen.dynamicvillages.infirmary.potion.healing", "Healing");
            case SPEED -> Tr.s("screen.dynamicvillages.infirmary.potion.speed", "Speed");
            case NIGHT_VISION -> Tr.s("screen.dynamicvillages.infirmary.potion.night_vision", "Night Vision");
            case FIRE_RESISTANCE -> Tr.s("screen.dynamicvillages.infirmary.potion.fire_resistance", "Fire Resistance");
            case STRENGTH -> Tr.s("screen.dynamicvillages.infirmary.potion.strength", "Strength");
            case WEAKNESS -> Tr.s("screen.dynamicvillages.infirmary.potion.weakness", "Weakness");
        };
    }

    private static String thingOf(PotionKind kind) {
        return PotionOrders.ingredient(kind).getDescription().getString();
    }

    private String stateOf(Ordered order) {
        String now = switch (order.state()) {
            case READY -> Tr.s("screen.dynamicvillages.infirmary.order.ready", "On the shelf: %s", order.stored());
            case SHELVING -> Tr.s("screen.dynamicvillages.infirmary.order.shelving", "On the way to the shelf");
            case BREWING -> Tr.s("screen.dynamicvillages.infirmary.order.brewing", "Brewing, %s", Math.max(0, order.percent()) + "%");
            case FETCHING -> Tr.s("screen.dynamicvillages.infirmary.order.fetching", "Fetching what goes in");
            case NO_CLERIC -> Tr.s("screen.dynamicvillages.infirmary.order.no_cleric", "Waiting for a cleric");
            case SWITCHED_OFF -> Tr.s("screen.dynamicvillages.infirmary.order.off", "Brewing is switched off");
            case LEVEL -> Tr.s("screen.dynamicvillages.infirmary.order.level", "Needs a level %s cleric", order.kind().level);
            // The room itself is out of use: its chests are not looked at, there may well be room in them.
            case SHELF_FULL -> !isUsable() ? menu.snapshot().trouble() == Trouble.ROOM ? Tr.s("screen.dynamicvillages.kitchen.tip.room", "The room is not closed")
                    : Tr.s("screen.dynamicvillages.kitchen.tip.way", "Villagers can't get here")
                    : !menu.snapshot().room().loaded() ? Tr.s("screen.dynamicvillages.infirmary.order.far", "Too far off to see its chests")
                    : menu.snapshot().room().shelves().isEmpty() ? Tr.s("screen.dynamicvillages.infirmary.order.no_shelf", "No chest to put them in")
                    : Tr.s("screen.dynamicvillages.infirmary.order.full", "No room in the chests");
            case NO_WART -> Tr.s("screen.dynamicvillages.infirmary.order.wart", "Waiting for nether wart");
            case NO_THING -> Tr.s("screen.dynamicvillages.infirmary.order.thing", "Waiting for: %s", thingOf(order.kind()));
            case OWN_FIRST -> Tr.s("screen.dynamicvillages.infirmary.order.own", "Fills its own belt first");
            case LATER -> Tr.s("screen.dynamicvillages.infirmary.order.later", "Tries again in a few minutes");
            case NEXT -> Tr.s("screen.dynamicvillages.infirmary.order.next", "The cleric gets to it soon");
        };
        return order.stored() > 0 && order.state() != OrderState.READY
                ? Tr.s("screen.dynamicvillages.infirmary.order.some_ready", "%s ready. %s", order.stored(), now) : now;
    }

    private static int colorOf(OrderState state) {
        return switch (state) {
            case READY, SHELVING, BREWING, FETCHING -> USED;
            case OWN_FIRST, NEXT -> StorageUi.MUTED;
            default -> StorageUi.GOLD;
        };
    }

    /** What three bottles take, and how much of it the clerics may use. */
    private List<Component> recipe(PotionKind kind) {
        Goods goods = menu.snapshot().goods();
        List<Component> lines = new ArrayList<>();
        lines.add(PotionOrders.bottle(kind).getHoverName());
        lines.add(Component.literal(Tr.s("screen.dynamicvillages.infirmary.order.recipe", "3 bottles take 1 nether wart and 1 %s", thingOf(kind))));
        lines.add(Component.literal(Tr.s("screen.dynamicvillages.infirmary.order.spare", "The village's own, to spare: %s and %s", goods.wart(), goods.of(kind))));
        return lines;
    }

    private List<Component> claimLines() {
        return Tr.lines("screen.dynamicvillages.infirmary.order.claim", "%s has not let you order here.", menu.rights().ownerName());
    }

    private List<Component> orderTip(Ordered order) {
        List<Component> tip = recipe(order.kind());
        // In full: on the card it is often cut short.
        tip.add(1, Component.literal(stateOf(order)).withColor(colorOf(order.state())));
        if (order.once()) tip.add(Component.literal(Tr.s("screen.dynamicvillages.infirmary.order.made", "Made so far: %s of %s", order.made(), order.count())));
        if (!order.by().isEmpty()) tip.add(Component.literal(Tr.s("screen.dynamicvillages.infirmary.order.by", "Ordered by %s", order.by())));
        return tip;
    }

    /** The orders there are, then every potion a cleric can brew. */
    private int renderOrders(GuiGraphics graphics, int x, int y, int width, int mouseX, int mouseY) {
        Snapshot now = menu.snapshot();
        boolean may = menu.rights().mayChange();
        String wait = now.trouble() == Trouble.ROOM ? Tr.s("screen.dynamicvillages.infirmary.order.wait_room", "The room is not closed. No potions are laid in here until it is.")
                : now.trouble() == Trouble.WAY ? Tr.s("screen.dynamicvillages.infirmary.order.wait_way", "Villagers can't get here. No potions are laid in here until they can.")
                : now.room().shelves().isEmpty() ? Tr.s("screen.dynamicvillages.infirmary.order.need_shelf", "Put a chest or a barrel in the Infirmary first. Finished potions are laid in it.") : null;
        if (wait != null) y = drawNote(graphics, wait, x + 1, y, width - 2, StorageUi.GOLD) + 5;
        for (Ordered order : now.orders()) {
            if (inSight(y, ORDER_H)) renderOrder(graphics, order, x, y, width, may, mouseX, mouseY);
            y += ORDER_H;
        }
        if (!now.orders().isEmpty()) y += 3;
        y = heading(graphics, Tr.s("screen.dynamicvillages.infirmary.section.order", "Order potions"), x, y + 1);
        int best = 0;
        for (Healer healer : now.healers()) best = Math.max(best, healer.level());
        for (PotionKind kind : PotionKind.values()) {
            List<Component> full = mostOrdered(now, kind);
            boolean locked = !now.healers().isEmpty() && best < kind.level, can = may && !locked && full.isEmpty();
            boolean hover = can && StorageUi.inside(mouseX, mouseY, x, y, width, KIND_H);
            WorkRoomLook.band(graphics, x, y, width, KIND_H - 1, hover);
            graphics.renderFakeItem(PotionOrders.bottle(kind), x + 2, y + 1);
            if (locked) WorkRoomLook.fade(graphics, x + 1, y, WorkRoomLook.SLOT, KIND_H - 1, hover);
            String right = locked ? Tr.s("screen.dynamicvillages.infirmary.order.from_level", "Level %s", kind.level) : "+" + PotionOrderRules.BATCH;
            int rightX = x + width - 4 - font.width(right);
            graphics.drawString(font, trim(nameOf(kind), rightX - x - 28), x + 24, y + 5, can ? StorageUi.TEXT : StorageUi.MUTED, false);
            graphics.drawString(font, right, rightX, y + 5, can ? USED : StorageUi.MUTED, false);
            List<Component> tip = recipe(kind);
            if (locked) tip.add(Component.literal(Tr.s("screen.dynamicvillages.infirmary.order.locked", "A cleric learns it at level %s", kind.level)).withColor(StorageUi.GOLD));
            else if (may && !full.isEmpty()) tip.addAll(full);
            else if (may) tip.add(Component.literal(Tr.s("screen.dynamicvillages.infirmary.order.click", "Click to order 3")).withColor(USED));
            else tip.addAll(claimLines());
            hit(x, y, width, KIND_H, can ? () -> send(new InfirmaryRoomPayloads.Order(menu.frameId(), kind, PotionOrderRules.BATCH)) : null, tip, List.of());
            y += KIND_H;
        }
        return drawNote(graphics, Tr.s("screen.dynamicvillages.infirmary.order.note", "The cleric fills its own belt halfway before it brews for you. Ordered potions are yours, no villager uses them."),
                x + 1, y + 4, width - 2, StorageUi.MUTED);
    }

    /** Why no more of this potion can be ordered; empty when it can. A click adds to the player's own order of it, if there is one. */
    private List<Component> mostOrdered(Snapshot now, PotionKind kind) {
        String me = minecraft == null || minecraft.player == null ? "" : minecraft.player.getGameProfile().getName();
        for (Ordered order : now.orders()) {
            if (order.kind() != kind || !order.by().equals(me)) continue;
            int most = order.once() ? PotionOrderRules.MAX_ONCE : PotionOrderRules.MAX_ALWAYS;
            return order.count() < most ? List.of()
                    : List.of(Component.literal(Tr.s("screen.dynamicvillages.infirmary.order.most", "You have ordered the most there can be: %s", most)));
        }
        return now.orders().size() < PotionOrderRules.MAX_ROWS ? List.of()
                : Tr.lines("screen.dynamicvillages.infirmary.order.list_full", "The list is full.\nTake an order off it first.");
    }

    private void renderOrder(GuiGraphics graphics, Ordered order, int x, int y, int width, boolean may, int mouseX, int mouseY) {
        int height = ORDER_H - 3;
        StorageUi.row(graphics, x, y, width, height, false, StorageUi.inside(mouseX, mouseY, x, y, width, height));
        hit(x, y, width, height, null, orderTip(order), room().shelves());

        boolean ready = order.stored() > 0;
        WorkRoomLook.slot(graphics, x + 5, y + 6, false, ready ? StorageUi.ACCENT : 0);
        DishView.item(graphics, font, PotionOrders.bottle(order.kind()), ready ? order.stored() + "" : null, x + 5, y + 6, false);
        int text = x + 29, right = x + width - 5;
        graphics.drawString(font, trim(nameOf(order.kind()), right - text - 16), text, y + 5, StorageUi.TEXT, false);
        if (may) {
            orderButton(graphics, order, right - 12, y + 3, 12, "x", 0, order.once(), true, mouseX, mouseY,
                    Tr.lines("screen.dynamicvillages.infirmary.order.remove", "Take the order off the list.\nWhat is brewed already stays yours."));
        }

        int line = y + 17;
        String kind = order.once() ? Tr.s("screen.dynamicvillages.orders.once", "Once") : Tr.s("screen.dynamicvillages.orders.always", "Always");
        orderButton(graphics, order, text, line, 44, kind, order.count(), !order.once(), may, mouseX, mouseY, order.once()
                ? Tr.lines("screen.dynamicvillages.infirmary.order.once.tip", "Once: made one time, then the order is done.\nClick for Always.")
                : Tr.lines("screen.dynamicvillages.infirmary.order.always.tip", "Always: brewed again whenever 3 are gone.\nClick for Once."));
        int most = order.once() ? PotionOrderRules.MAX_ONCE : PotionOrderRules.MAX_ALWAYS;
        int least = PotionOrderRules.count(0, order.once(), order.made());
        orderButton(graphics, order, right - 12, line, 12, "+", order.count() + PotionOrderRules.BATCH, order.once(), may && order.count() < most, mouseX, mouseY, List.of());
        String count = order.count() + "";
        graphics.drawString(font, count, right - 25 - font.width(count) / 2, line + 2, StorageUi.TEXT, false);
        orderButton(graphics, order, right - 50, line, 12, "-", order.count() - PotionOrderRules.BATCH, order.once(), may && order.count() > least, mouseX, mouseY, List.of());
        graphics.drawString(font, trim(stateOf(order), width - 10), x + 5, y + 33, colorOf(order.state()), false);
    }

    /** A small button that sends the order with another count, or Once and Always swapped; {@code count} 0 takes it off. */
    private void orderButton(GuiGraphics graphics, Ordered order, int x, int y, int width, String label, int count, boolean once, boolean enabled,
                             int mouseX, int mouseY, List<Component> tooltip) {
        StorageUi.button(graphics, font, x, y, width, 12, trim(label, width - 4), enabled && StorageUi.inside(mouseX, mouseY, x, y, width, 12), enabled);
        hit(x, y, width, 12, enabled ? () -> send(new InfirmaryRoomPayloads.Change(menu.frameId(), order.id(), count, once)) : null,
                enabled || menu.rights().mayChange() ? tooltip : claimLines(), List.of());
    }
}
