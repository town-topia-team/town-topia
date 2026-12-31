package com.alex.test.ui;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.entity.inventory.VillagerInventoryContainer;
import com.alex.test.network.BuildOrderPayloads;
import com.alex.test.village.VillageManager;
import com.alex.test.village.brain.PersonalityTraits;
import com.alex.test.village.brain.WorkJournal;
import com.alex.test.village.stats.HungerSystem;
import com.alex.test.village.stats.VillagerSkills;
import com.alex.test.village.stats.WellbeingSystem;
import com.alex.test.village.villagers.builder.project.BuildStatus;
import com.alex.test.village.villagers.builder.project.HeldUp;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.core.ProfessionSkill;
import com.alex.test.village.villagers.registry.VillagerJobManager;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Synchronized information for regular villagers and Nomads. Village members show
 * their inventory read-only: players can look and hover, never take or insert.
 */
public class VillagerMenu extends AbstractContainerMenu implements NpcUiMenu {
    public static final int STAT_HEALTH = 0;
    public static final int STAT_FOOD = 1;
    public static final int STAT_WELLBEING = 2;
    public static final int STAT_INTELLIGENCE = 3;

    private static final int STAT_COUNT = 4;
    /** After the stats and their maximums: why it is not working ({@code WorkReason} id), sent live. */
    private static final int DATA_WORK_REASON = STAT_COUNT * 2;
    /** Then the one item the reason is about (round E): item registry id + 1, 0 = none. Sent as a short. */
    private static final int DATA_WORK_ITEM = DATA_WORK_REASON + 1;
    /** Then what its last meals do to its happiness ({@code MealVariety.note}; 0 = nothing to say). */
    private static final int DATA_MEALS = DATA_WORK_ITEM + 1;
    private static final int DATA_COUNT = DATA_MEALS + 1;
    private static final int GUARD_INVENTORY_OFFSET = 23;
    private static final int VILLAGER_SLOT_X = 48;
    /** Must equal VillagerScreen.VILLAGER_SLOT_Y (the screen draws the squares, these are the real slots). */
    private static final int VILLAGER_SLOT_Y = 134;

    private final int villagerId;
    private final Profession openingProfession;
    private final List<ProfessionSkill> professionSkills;
    /** What the villager is doing or waiting for, in a few words; empty for jobs that do not say. */
    private final String workNote;
    /** The Builder's order that waits, as it was when the screen opened: its name and what it waits for; "" and null without one. */
    private final String heldOrder;
    @Nullable private final BuildStatus heldStatus;
    /** A grown child's favourite job from school (NONE without one): its skill tile gets a heart. */
    private final Profession favouriteJob;
    /** Levels school put it ahead in that job. */
    private final int favouriteHeadStart;
    /** The head start is still to come: it lands when the villager gets that skill. */
    private final boolean favouritePending;
    /** Personality labels for the portrait badges; often empty. */
    private final List<PersonalityTraits.Trait> traits;
    /** Diary polish round 3: work drive, sociability and work speed, so every villager has a voice. */
    private final float[] leanings;
    /** Diary polish round 17: a number that never changes for this villager (from its saved id), for the diary's word picks. */
    private final int diaryNumber;
    private final boolean inventoryView;
    private final boolean settingsAccess;
    /** Village claims round 7c: the owner's name when the ranks keep this player from the settings; "" otherwise. */
    private final String settingsLockedBy;
    private final boolean professionReplacement;
    private final Profession replacementTarget;
    @Nullable private final NpcEntity villager;
    /** Its Diary book: what held it up today and yesterday, as it was when the screen opened. */
    private final List<WorkJournal.Line> diary;
    /** What went well today and yesterday (round G), as when the screen opened. */
    private final List<WorkJournal.Good> goodDays;
    /** Operators only (permission 2, decided on the server): the screen shows its Logs tab. */
    private final boolean logsAllowed;
    private final ContainerData statsData;
    /** Client only: opened without our data (see the client constructor); nothing to show. */
    private final boolean missingOpeningData;

    public VillagerMenu(int id, NpcEntity villager, Player player) {
        super(DynamicVillages.VILLAGER_MENU.get(), id);
        this.missingOpeningData = false;
        this.villagerId = villager.getId();
        this.openingProfession = villager.getProfession();
        this.villager = villager;
        this.professionSkills = List.copyOf(villager.getProfessionSkills());
        this.workNote = workNote(villager);
        HeldUp held = heldUp(villager);
        this.heldOrder = held == null ? "" : held.order().name;
        this.heldStatus = held == null ? null : held.order().status;
        Profession favourite = villager.schoolFavouriteJob();
        this.favouriteJob = favourite != null ? favourite : Profession.NONE;
        this.favouriteHeadStart = favourite != null ? villager.schoolHeadStart() : 0;
        this.favouritePending = favourite != null && villager.schoolHeadStartPending();
        this.traits = List.copyOf(PersonalityTraits.of(villager.personality()));
        this.leanings = leaningsOf(villager);
        this.diaryNumber = diaryNumberOf(villager);
        NpcEntity.PendingProfessionChange pending = player instanceof net.minecraft.server.level.ServerPlayer serverPlayer
                ? villager.pendingProfessionChange(serverPlayer) : null;
        this.professionReplacement = pending != null;
        this.replacementTarget = pending == null ? Profession.NONE : pending.target();
        this.inventoryView = villager.canPlayerManage(player) && !professionReplacement;
        this.settingsAccess = villager.canPlayerAccessSettings(player) && !professionReplacement;
        this.settingsLockedBy = professionReplacement ? "" : villager.settingsClaimOwner(player);
        this.diary = WorkJournal.read(villager, villager.level().getDayTime());
        this.goodDays = WorkJournal.readGood(villager, villager.level().getDayTime());
        this.logsAllowed = mayReadLogs(player);
        this.statsData = createStatsData(villager);
        addDataSlots(statsData);
        addInventoryViewSlots(new VillagerInventoryContainer(villager.getInventory()));
    }

    /**
     * Client side. {@code buffer} is null when the window was opened without our opening data
     * (Minecraft's plain {@code openMenu}, as a spectator's right-click did before 10-22): an
     * empty window that {@code VillagerScreen} closes on its first tick, instead of a crash.
     */
    public VillagerMenu(int id, Inventory playerInventory, @Nullable RegistryFriendlyByteBuf buffer) {
        super(DynamicVillages.VILLAGER_MENU.get(), id);
        this.missingOpeningData = buffer == null;
        if (missingOpeningData) {
            DynamicVillages.LOGGER.warn("[VillagerMenu] Window {} came without its villager data; closing it.", id);
        }
        boolean none = missingOpeningData;
        this.villagerId = none ? -1 : buffer.readVarInt();
        this.openingProfession = none ? Profession.NONE : Profession.fromNetworkId(buffer.readVarInt());
        this.inventoryView = !none && buffer.readBoolean();
        this.settingsAccess = !none && buffer.readBoolean();
        this.professionReplacement = !none && buffer.readBoolean();
        this.replacementTarget = none ? Profession.NONE : Profession.fromNetworkId(buffer.readVarInt());
        int skillCount = none ? 0 : Math.min(4, Math.max(0, buffer.readVarInt()));
        List<ProfessionSkill> skills = new ArrayList<>(skillCount);
        for (int i = 0; i < skillCount; i++) {
            skills.add(new ProfessionSkill(
                    Profession.fromNetworkId(buffer.readVarInt()), buffer.readVarInt()));
        }
        this.professionSkills = List.copyOf(skills);
        this.workNote = none ? "" : buffer.readUtf(256);
        boolean held = !none && buffer.readBoolean();
        this.heldOrder = held ? buffer.readUtf(64) : "";
        this.heldStatus = held ? BuildOrderPayloads.readStatus(buffer) : null;
        this.favouriteJob = none ? Profession.NONE : Profession.fromNetworkId(buffer.readVarInt());
        this.favouriteHeadStart = none ? 0 : buffer.readVarInt();
        this.favouritePending = !none && buffer.readBoolean();
        int traitCount = none ? 0 : Math.min(PersonalityTraits.MAX, Math.max(0, buffer.readVarInt()));
        List<PersonalityTraits.Trait> traitList = new ArrayList<>(traitCount);
        for (int i = 0; i < traitCount; i++) {
            PersonalityTraits.Trait trait = PersonalityTraits.Trait.fromNetworkId(buffer.readVarInt());
            if (trait != null) traitList.add(trait);
        }
        this.traits = List.copyOf(traitList);
        this.leanings = none ? new float[] {0.9f, 0.85f, 1.0f}
                : new float[] {buffer.readFloat(), buffer.readFloat(), buffer.readFloat()};
        this.diaryNumber = none ? 0 : buffer.readInt();
        this.settingsLockedBy = none ? "" : buffer.readUtf(64);
        this.diary = none ? List.of() : WorkJournal.read(buffer);
        this.goodDays = none ? List.of() : WorkJournal.readGood(buffer);
        this.logsAllowed = !none && buffer.readBoolean();
        this.villager = null;
        this.statsData = new SimpleContainerData(DATA_COUNT);
        addDataSlots(statsData);
        addInventoryViewSlots(new SimpleContainer(InventoryManager.SIZE));
    }

    public static void writeOpeningData(
            RegistryFriendlyByteBuf buffer, NpcEntity villager, Player player) {
        villager.ensureProfessionSkillsInitialized();
        buffer.writeVarInt(villager.getId());
        buffer.writeVarInt(villager.getProfession().ordinal());
        NpcEntity.PendingProfessionChange pending = player instanceof net.minecraft.server.level.ServerPlayer serverPlayer
                ? villager.pendingProfessionChange(serverPlayer) : null;
        buffer.writeBoolean(villager.canPlayerManage(player) && pending == null);
        buffer.writeBoolean(villager.canPlayerAccessSettings(player) && pending == null);
        buffer.writeBoolean(pending != null);
        buffer.writeVarInt(pending == null ? Profession.NONE.ordinal() : pending.target().ordinal());
        List<ProfessionSkill> skills = villager.getProfessionSkills();
        buffer.writeVarInt(skills.size());
        for (ProfessionSkill skill : skills) {
            buffer.writeVarInt(skill.profession().ordinal());
            buffer.writeVarInt(skill.level());
        }
        buffer.writeUtf(workNote(villager), 256);
        HeldUp held = heldUp(villager);
        buffer.writeBoolean(held != null);
        if (held != null) {
            String name = held.order().name;
            buffer.writeUtf(name.length() > 64 ? name.substring(0, 64) : name, 64);
            buffer.writeNbt(held.order().status.save());
        }
        Profession favourite = villager.schoolFavouriteJob();
        buffer.writeVarInt((favourite != null ? favourite : Profession.NONE).ordinal());
        buffer.writeVarInt(favourite != null ? Math.max(0, villager.schoolHeadStart()) : 0);
        buffer.writeBoolean(favourite != null && villager.schoolHeadStartPending());
        List<PersonalityTraits.Trait> traits = PersonalityTraits.of(villager.personality());
        buffer.writeVarInt(traits.size());
        for (PersonalityTraits.Trait trait : traits) buffer.writeVarInt(trait.ordinal());
        for (float leaning : leaningsOf(villager)) buffer.writeFloat(leaning);
        buffer.writeInt(diaryNumberOf(villager));
        buffer.writeUtf(pending != null ? "" : villager.settingsClaimOwner(player), 64);
        WorkJournal.write(buffer, WorkJournal.read(villager, villager.level().getDayTime()));
        WorkJournal.writeGood(buffer, WorkJournal.readGood(villager, villager.level().getDayTime()));
        buffer.writeBoolean(mayReadLogs(player));
    }

    /** A Builder's order that waits for something; null for anybody else. */
    @Nullable
    private static HeldUp heldUp(NpcEntity villager) {
        if (villager.getProfession() != Profession.BUILDER || !(villager.level() instanceof ServerLevel level)) return null;
        VillageManager village = villager.resolveVillageManager(level);
        return village == null ? null
                : HeldUp.of(level.getServer(), village.getVillageId(), level.dimension().location().toString());
    }

    /** Who may read a villager's raw diary (the Logs tab): players allowed cheats. Asked again on every request. */
    public static boolean mayReadLogs(Player player) {
        return player.hasPermissions(2);
    }

    /**
     * The job's own "what I am doing" line: the enchanter says what it writes, the
     * mage its mana. Why a villager is NOT working is the live {@link #getWorkReason}
     * (butcher and lumberjack moved there 12-04). A note with line breaks shows only
     * its first line beside the job; the rest is in the hover box.
     */
    private static String workNote(NpcEntity villager) {
        String note = switch (villager.getProfession()) {
            case ENCHANTER -> com.alex.test.village.villagers.enchanter.behavior.EnchanterActivity.status(villager);
            case MAGE -> com.alex.test.village.villagers.mage.MageReagents.status(villager);
            default -> "";
        };
        return note.length() > 200 ? note.substring(0, 200) : note;
    }

    private static ContainerData createStatsData(NpcEntity villager) {
        return new ContainerData() {
            @Override
            public int get(int index) {
                return switch (index) {
                    case 0 -> safePercent(villager.getHealth(), villager.getMaxHealth());
                    case 1 -> safeBrainValue(villager, HungerSystem.TAG_HUNGER);
                    case 2 -> safeBrainValue(villager, WellbeingSystem.TAG_WELLBEING);
                    case 3 -> safeBrainValue(villager, VillagerSkills.TAG_INTELLIGENCE);
                    case 4, 5, 6, 7 -> 100;
                    case DATA_WORK_REASON -> villager.workReason().ordinal();
                    case DATA_WORK_ITEM -> workItemId(villager);
                    case DATA_MEALS -> villager.getBrainData().getInt(com.alex.test.village.stats.VillagerStats.TAG_MEAL_NOTE);
                    default -> 0;
                };
            }

            @Override public void set(int index, int value) {}
            @Override public int getCount() { return DATA_COUNT; }
        };
    }

    private static int workItemId(NpcEntity villager) {
        net.minecraft.world.item.Item item = villager.workItem();
        if (item == null) return 0;
        int id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(item) + 1;
        // The data travels as a short: an id past it is better left out than shown wrong.
        return id > 0 && id <= Short.MAX_VALUE ? id : 0;
    }

    private static int safeBrainValue(NpcEntity villager, String key) {
        if (!villager.getBrainData().contains(key)) return 0;
        return safeValue(villager.getBrainData().getFloat(key), 100f);
    }

    private static int safePercent(float value, float maximum) {
        if (!Float.isFinite(value) || !Float.isFinite(maximum) || maximum <= 0f) return 0;
        return Math.max(0, Math.min(100, Math.round(value * 100f / maximum)));
    }

    private static int safeValue(float value, float maximum) {
        if (!Float.isFinite(value) || !Float.isFinite(maximum) || maximum <= 0f) return 0;
        return Math.max(0, Math.min(Math.round(maximum), Math.round(value)));
    }

    /** Display-only slots: they exist so vanilla syncs, renders and tooltips the items. */
    private void addInventoryViewSlots(Container inventory) {
        if (!inventoryView) return;
        int offset = openingProfession.isGuardLike() ? GUARD_INVENTORY_OFFSET : 0;
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            addSlot(new Slot(inventory, i,
                    VILLAGER_SLOT_X + offset + (i % InventoryManager.COLUMNS) * 18,
                    VILLAGER_SLOT_Y + (i / InventoryManager.COLUMNS) * 18) {
                @Override public boolean mayPlace(ItemStack stack) { return false; }
                @Override public boolean mayPickup(Player player) { return false; }
                // Hidden (not drawn, hovered or clicked) while the screen shows its Diary tab.
                @Override public boolean isActive() { return slotsShown; }
            });
        }
    }

    /** Client only: the villager screen hides the pack slots on its Diary tab. */
    private boolean slotsShown = true;

    public void setSlotsShown(boolean shown) { slotsShown = shown; }

    /** Server only: whether this opening of the screen already got the inside of the diary's cover. */
    private boolean diaryCoverSent;

    public boolean isDiaryCoverSent() { return diaryCoverSent; }
    public void diaryCoverSent() { diaryCoverSent = true; }

    public int getStatValue(int stat) { return statsData.get(stat); }
    public int getStatMaximum(int stat) { return statsData.get(STAT_COUNT + stat); }
    public int getVillagerId() { return villagerId; }
    public Profession getProfession() { return openingProfession; }
    public Component getProfessionDisplayName() {
        return Component.translatableWithFallback(openingProfession.translationKey(), openingProfession.displayName());
    }
    public List<ProfessionSkill> getProfessionSkills() { return professionSkills; }
    public String getWorkNote() { return workNote; }

    /** The name of the Builder's order that waits, and {@link #getHeldStatus() what for}. */
    public String getHeldOrder() { return heldOrder; }

    /** What the Builder's order waits for, as when the screen opened; null when the reason shown now is another one. */
    @Nullable
    public BuildStatus getHeldStatus() {
        return heldStatus == null || HeldUp.reason(heldStatus) != getWorkReason() ? null : heldStatus;
    }
    public List<WorkJournal.Line> getDiary() { return diary; }
    public List<WorkJournal.Good> getGoodDays() { return goodDays; }
    /** What its last meals do to its happiness ({@code MealVariety.note}; 0 = nothing to say). */
    public int getMealNote() { return statsData.get(DATA_MEALS); }
    /** Why the villager is not working now (live; NONE while it is fine). */
    public com.alex.test.village.brain.WorkReason getWorkReason() {
        return com.alex.test.village.brain.WorkReason.byId(statsData.get(DATA_WORK_REASON));
    }

    /** The item the reason is about (round E), or null. */
    @javax.annotation.Nullable
    public net.minecraft.world.item.Item getWorkItem() {
        int id = statsData.get(DATA_WORK_ITEM) - 1;
        if (id < 0) return null;
        net.minecraft.world.item.Item item = net.minecraft.core.registries.BuiltInRegistries.ITEM.byId(id);
        return item == net.minecraft.world.item.Items.AIR ? null : item;
    }
    /** The favourite job from school, or NONE. */
    public Profession getFavouriteJob() { return favouriteJob; }
    public List<PersonalityTraits.Trait> getTraits() { return traits; }
    /** Work drive (0.80-1.00), sociability (0.70-1.00), work speed (0.80-1.20). */
    public float[] getLeanings() { return leanings.clone(); }
    /** Diary polish round 17: the same for this villager on every load (0 when unknown). */
    public int getDiaryNumber() { return diaryNumber; }

    private static int diaryNumberOf(com.alex.test.entity.NpcEntity villager) {
        java.util.UUID id = villager.getNpcId();
        return id == null ? villager.getId() : id.hashCode();
    }

    private static float[] leaningsOf(com.alex.test.entity.NpcEntity villager) {
        com.alex.test.village.brain.Personality p = villager.personality();
        return new float[] {p.workDrive, p.sociability, p.workSpeed};
    }
    public int getFavouriteHeadStart() { return favouriteHeadStart; }
    public boolean isFavouriteHeadStartPending() { return favouritePending; }
    public Item getProfessionIcon(Profession profession) { return VillagerJobManager.tokenItem(profession); }
    public boolean hasInventoryView() { return inventoryView; }
    public boolean canAccessSettings() { return settingsAccess; }
    /** Village claims round 7c: non-empty = this villager has settings, but only this owner and their Officers change them. */
    public String settingsLockedBy() { return settingsLockedBy; }
    public boolean isProfessionReplacement() { return professionReplacement; }
    public Profession getReplacementTarget() { return replacementTarget; }
    public boolean isMissingOpeningData() { return missingOpeningData; }
    public boolean logsAllowed() { return logsAllowed; }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (professionReplacement && villager != null
                && player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
            villager.cancelProfessionChange(serverPlayer);
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return villager == null || (NpcUiMenu.villagerStillThere(player, villager)
                && (!(inventoryView || professionReplacement)
                    || villager.canPlayerManage(player)));
    }

    @Override
    public boolean isForNpc(NpcEntity npc) { return villager == npc; }

    /**
     * Every click is ignored, on both sides: no pickup, shift-move, hotbar swap,
     * drop, drag, double-click collect or creative clone can touch the view.
     */
    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {}

    @Override
    public boolean canDragTo(Slot slot) { return false; }

    @Override
    public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }

}
