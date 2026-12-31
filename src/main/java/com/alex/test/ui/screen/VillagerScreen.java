package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.ui.VillagerMenu;
import com.alex.test.network.GenericSettingsPayloads;
import com.alex.test.network.FarmerSettingsPayloads;
import com.alex.test.network.GuardSettingsPayloads;
import com.alex.test.network.LumberjackSettingsPayloads;
import com.alex.test.network.ProfessionReplacementPayload;
import com.alex.test.village.brain.PersonalityTraits;
import com.alex.test.village.stats.MealVariety;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.core.ProfessionSkill;
import com.alex.test.village.villagers.core.ProfessionSkills;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.villagers.builder.project.BuildStatus;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

import javax.annotation.Nullable;
import java.util.List;

/** Profile-style villager UI: portrait and vitals above the inventory workspace. */
public final class VillagerScreen extends AbstractContainerScreen<VillagerMenu> {
    private static final int WIDTH = 256;
    private static final int GUARD_WIDTH = 302;
    private static final int GUARD_INVENTORY_OFFSET = 23;
    private static final int READ_ONLY_HEIGHT = 126;
    private static final int INVENTORY_HEIGHT = 194;
    private static final int REPLACEMENT_HEIGHT = 160;
    private static final int CHOICE_SLOT_X = 12;
    private static final int CHOICE_SLOT_Y = 75;
    private static final int CHOICE_SLOT_WIDTH = 54;
    private static final int CHOICE_SLOT_GAP = 5;
    private static final int CHOICE_SLOT_HEIGHT = 54;

    private static final int HEADER_HEIGHT = 28;
    private static final int PROFILE_Y = 32;
    /** Profile / Diary tabs above the window (12-04, tabs round A), drawn like the panels. */
    private static final int TAB_WIDTH = 26, TAB_HEIGHT = 24, TAB_GAP = 2, TAB_X = 6;
    private static final int PROFILE_HEIGHT = 92;
    private static final int PORTRAIT_WIDTH = 76;
    private static final int INFO_X = 80;
    private static final int INFO_WIDTH = WIDTH - INFO_X;
    private static final int ARMOR_CARD_X = 260;
    private static final int ARMOR_SLOT_X = 273;
    private static final int ARMOR_SLOT_Y = PROFILE_Y + 14;
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final int INVENTORY_CARD_PADDING = 3;
    private static final int VILLAGER_CARD_X = 44;
    private static final int VILLAGER_CARD_Y = PROFILE_Y + 98;
    private static final int VILLAGER_CARD_WIDTH = InventoryManager.COLUMNS * 18
            + INVENTORY_CARD_PADDING * 2;

    private static final int VILLAGER_SLOT_X = VILLAGER_CARD_X + INVENTORY_CARD_PADDING + 1;
    private static final int VILLAGER_SLOT_Y = VILLAGER_CARD_Y + INVENTORY_CARD_PADDING + 1;

    static final int COL_SHADOW = 0x70000000;
    static final int COL_OUTER = 0xFF080808;
    static final int COL_PANEL = 0xFF202020;
    static final int COL_PANEL_HIGH = 0xFF292929;
    static final int COL_PANEL_DARK = 0xFF141414;
    static final int COL_ROW = 0xFF292929;
    static final int COL_OUTLINE = 0xFF454545;
    static final int COL_SLOT_OUTLINE = 0xFF333333;
    static final int COL_TEXT = 0xFFF3F3F3;
    static final int COL_MUTED = 0xFFAAAAAA;
    static final int COL_ACCENT = 0xFF6BAF72;
    static final int COL_CHOICE_HEADER = 0xFF28342B;
    static final int COL_CHOICE_HOVER = 0xFF3C5641;
    static final int COL_CHOICE_CARD = 0xFF292F2A;
    static final int COL_CHOICE_INSET = 0xFF1D251F;
    static final int COL_CHOICE_GOLD = 0xFFE6D49A;
    static final int COL_CHOICE_OUTLINE = 0xFF4B7252;
    static final int COL_SLOT = 0xFF141414;
    static final int COL_SLOT_HOVER = 0xFF383838;
    static final int COL_TRACK = 0xFF0C0C0C;
    static final int COL_HEALTH = 0xFFFF3B30;
    static final int COL_FOOD = 0xFFFF9500;
    static final int COL_WELLBEING = 0xFF30D158;
    static final int COL_INTELLIGENCE = 0xFF0A84FF;
    /** The favourite job from school: its heart, outline and words. */
    static final int COL_FAVOURITE = 0xFFFF7EB6;
    private static final ResourceLocation HEALTH_HEART_SPRITE =
            ResourceLocation.withDefaultNamespace("hud/heart/full");

    private static final int STAT_X = INFO_X + 8;
    private static final int STAT_WIDTH = 75;
    private static final int[] STAT_Y = {PROFILE_Y + 7, PROFILE_Y + 27, PROFILE_Y + 47, PROFILE_Y + 67};
    private static final Item[] STAT_ICONS = {
            Items.AIR, Items.COOKED_BEEF,
            Items.EMERALD, Items.BOOK
    };
    private static final int[] STAT_COLORS = {COL_HEALTH, COL_FOOD, COL_WELLBEING, COL_INTELLIGENCE};
    private static final int[] STAT_INDICES = {
            VillagerMenu.STAT_HEALTH, VillagerMenu.STAT_FOOD,
            VillagerMenu.STAT_WELLBEING, VillagerMenu.STAT_INTELLIGENCE
    };
    private static final String[] STAT_LABELS = {
            "screen.dynamicvillages.health", "screen.dynamicvillages.food",
            "screen.dynamicvillages.happiness", "screen.dynamicvillages.intelligence"
    };

    private static final int SKILL_X = INFO_X + 101;
    private static final int SKILL_Y = PROFILE_Y + 8;
    private static final int SKILL_SIZE = 30;
    private static final int SKILL_GAP = 5;
    private static final float SKILL_LEVEL_SCALE = 0.75F;
    /** The skill tiles' outer width, outlines included: 67. */
    private static final int SKILL_GRID_OUTER = SKILL_SIZE * 2 + SKILL_GAP + 2;

    /**
     * Personality badges: one row centred under the skill tiles, spaced like the
     * tiles, with 2 px free above (tile outline) and below (panel edge).
     * Sizes are inside the 1 px outline; odd outer widths keep the row exactly centred.
     */
    private static final int TRAIT_SIZE = 11;
    private static final int TRAIT_GAP = SKILL_GAP;
    private static final int TRAIT_Y = SKILL_Y + SKILL_SIZE * 2 + SKILL_GAP + 4;
    private static final float TRAIT_ICON_SCALE = 0.625F;

    /** Darkens the villager screen behind the Skill Progression window. */
    private static final int COL_POPUP_DIM = 0xA0000000;

    @Nullable private SkillProgressionPanel progression;
    /** The tab shown: false the profile (portrait, needs, skills, pack), true the Diary. */
    private static final int TAB_PROFILE = 0, TAB_DIARY = 1, TAB_LOGS = 2;
    private int tab = TAB_PROFILE;
    /** The tab that was open last (diary polish round 5): the next villager's window opens on it, until the game is closed. */
    private static int lastTab = TAB_PROFILE;
    private DiaryBookView diary;
    /** The Logs tab (operators only: the server said so in the opening data, and checks every request). */
    @Nullable private LogsPage logsPage;
    /** The "no" sound for a stuck villager was played (once per opening). */
    private boolean saidNo;
    private int ticksOpen;

    public VillagerScreen(VillagerMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        imageWidth = guardProfile() ? GUARD_WIDTH : WIDTH;
        imageHeight = menu.isProfessionReplacement() ? REPLACEMENT_HEIGHT
                : menu.hasInventoryView() ? INVENTORY_HEIGHT : READ_ONLY_HEIGHT;
        titleLabelY = -1000;
        inventoryLabelY = -1000;
        if (!menu.isProfessionReplacement() && (lastTab != TAB_LOGS || menu.logsAllowed())) {
            tab = lastTab;
            menu.setSlotsShown(tab == TAB_PROFILE);
        }
    }

    @Override
    protected void init() {
        if (!menu.isProfessionReplacement()) sizeForTab();
        super.init();
        if (menu.isProfessionReplacement()) return;
        // The window's top is where the Profile window's top is on Profile and Logs (redesign round 4): the tabs and
        // header don't jump between them. The grown Diary window is centred on the screen itself, with the tabs' room
        // above it and a row of controls' room under it. Kept on screen on short windows.
        topPos = tab == TAB_DIARY
                ? Math.clamp((height - imageHeight) / 2, TAB_HEIGHT, Math.max(TAB_HEIGHT, height - imageHeight - DIARY_BOTTOM_ROOM))
                : Math.clamp(baseTop(), TAB_HEIGHT, Math.max(TAB_HEIGHT, height - imageHeight));
        if (diary == null) diary = new DiaryBookView(font, menu.getDiary(), menu.getGoodDays(), menu.getProfession(), menu.getVillagerId(),
                menu.getLeanings(), menu.getDiaryNumber());
        if (logsPage == null && menu.logsAllowed()) {
            logsPage = new LogsPage(font, menu.getVillagerId());
            if (tab == TAB_LOGS) logsPage.request();
        }
        // Village claims round 7c: settings the ranks keep from this player show greyed, with whose they are.
        boolean claimLocked = !menu.settingsLockedBy().isEmpty();
        boolean settingsShown = menu.canAccessSettings() || claimLocked;
        if (!settingsShown) return;
        Profession profession = menu.getProfession();
        boolean tradesman = profession == Profession.TRADESMAN;
        boolean builder = profession == Profession.BUILDER;
        int buttonWidth = settingsButtonWidth();
        // The Builder's button opens its desk (blueprints, projects, and a link to its settings).
        Component label = tradesman ? Tr.c("screen.dynamicvillages.villager.trade_settings", "Trade Settings")
                : builder ? Tr.c("screen.dynamicvillages.villager.builders_desk", "Builder's desk")
                : Component.translatable("screen.dynamicvillages.settings");
        StyledSettingsButton settings = addRenderableWidget(new StyledSettingsButton(
                leftPos + imageWidth - buttonWidth - 8, topPos + 4, buttonWidth, 20, label,
                new ItemStack(builder ? Items.BRICKS : Items.COMPARATOR),
                button -> openProfessionSettings(profession)));
        if (claimLocked) {
            settings.active = false;
            settings.setTooltip(Tooltip.create(Tr.c("screen.dynamicvillages.villager.claim_settings_locked",
                    "%s has not let you change how this villager works.", menu.settingsLockedBy())));
        }
    }

    /** Width of the top-right settings button; wider labels get wider buttons. */
    private int settingsButtonWidth() {
        return switch (menu.getProfession()) {
            case TRADESMAN -> 104;
            case BUILDER -> 100;
            default -> 74;
        };
    }

    private void openProfessionSettings(Profession profession) {
        switch (profession) {
            case LUMBERJACK -> PacketDistributor.sendToServer(
                    new LumberjackSettingsPayloads.Open(menu.getVillagerId()));
            case GUARD, CAPTAIN -> PacketDistributor.sendToServer(
                    new GuardSettingsPayloads.Open(menu.getVillagerId()));
            case FARMER -> PacketDistributor.sendToServer(
                    new FarmerSettingsPayloads.Open(menu.getVillagerId()));
            case BUILDER -> PacketDistributor.sendToServer(
                    new com.alex.test.network.BuilderDeskPayloads.Open(menu.getVillagerId()));
            default -> PacketDistributor.sendToServer(
                    new GenericSettingsPayloads.Open(menu.getVillagerId()));
        }
    }

    private boolean guardProfile() {
        return menu.getProfession().isGuardLike() && !menu.isProfessionReplacement();
    }

    private int inventoryOffset() {
        return guardProfile() ? GUARD_INVENTORY_OFFSET : 0;
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        int localMouseX = mouseX - x;
        int localMouseY = mouseY - y;

        if (menu.isProfessionReplacement()) {
            drawProfessionChoice(graphics, x, y, localMouseX, localMouseY);
            return;
        }

        drawPanel(graphics, x, y, imageWidth, HEADER_HEIGHT, COL_PANEL_HIGH);
        graphics.fill(x + 1, y + HEADER_HEIGHT - 2,
                x + imageWidth - 1, y + HEADER_HEIGHT, COL_ACCENT);
        drawHeader(graphics, x, y);
        drawTabs(graphics, x, y, localMouseX, localMouseY);

        if (tab != TAB_PROFILE) {
            // One panel under the header, as tall as the profile and pack together.
            int top = y + PROFILE_Y;
            int panelHeight = imageHeight - PROFILE_Y - 2;
            drawPanel(graphics, x, top, imageWidth, panelHeight, COL_PANEL);
            if (tab == TAB_DIARY) {
                diary.render(graphics, x, top, imageWidth, panelHeight, menu.getWorkReason(), menu.getWorkItem(), menu.getWorkNote(), mouseX, mouseY);
            } else if (logsPage != null) {
                // The search box sits in the free strip right of the tabs, level with their bottom half.
                int searchLeft = x + tabShift() + tabX(tabCount()) + 4;
                logsPage.placeSearch(searchLeft, y - LogsPage.SEARCH_H - 3, x + imageWidth - 2 - searchLeft);
                logsPage.render(graphics, x, top, imageWidth, panelHeight, mouseX, mouseY);
            }
            return;
        }

        drawPanel(graphics, x, y + PROFILE_Y, PORTRAIT_WIDTH, PROFILE_HEIGHT, COL_PANEL);
        drawPortrait(graphics, x, y, mouseX, mouseY);

        drawPanel(graphics, x + INFO_X, y + PROFILE_Y, INFO_WIDTH, PROFILE_HEIGHT, COL_PANEL);
        for (int i = 0; i < STAT_Y.length; i++) {
            drawStat(graphics, x + STAT_X, y + STAT_Y[i],
                    STAT_ICONS[i], STAT_COLORS[i], STAT_INDICES[i]);
        }
        graphics.fill(x + INFO_X + 91, y + PROFILE_Y + 8,
                x + INFO_X + 92, y + PROFILE_Y + 84, COL_OUTLINE);
        drawSkillGrid(graphics, x, y, localMouseX, localMouseY);
        drawTraitBadges(graphics, x, y, localMouseX, localMouseY);

        if (guardProfile()) drawArmorPanel(graphics, x, y, localMouseX, localMouseY);

        if (!menu.hasInventoryView()) return;

        int offset = inventoryOffset();

        drawInventoryCard(graphics, x + VILLAGER_CARD_X + offset, y + VILLAGER_CARD_Y,
                VILLAGER_CARD_WIDTH, InventoryManager.ROWS * 18 + INVENTORY_CARD_PADDING * 2);
        for (int row = 0; row < InventoryManager.ROWS; row++) {
            for (int col = 0; col < InventoryManager.COLUMNS; col++) {
                int sx = VILLAGER_SLOT_X + offset + col * 18;
                int sy = VILLAGER_SLOT_Y + row * 18;
                drawSlot(graphics, x + sx, y + sy,
                        inside(localMouseX, localMouseY, sx, sy, 16, 16));
            }
        }
    }

    private void drawArmorPanel(
            GuiGraphics graphics, int x, int y, int mouseX, int mouseY) {
        drawPanel(graphics, x + ARMOR_CARD_X, y + PROFILE_Y, 42, PROFILE_HEIGHT, COL_PANEL);
        graphics.drawString(font, Tr.s("screen.dynamicvillages.villager.armor", "Armor"), x + ARMOR_CARD_X + 6,
                y + PROFILE_Y + 3, COL_ACCENT, false);
        LivingEntity guard = findDisplayedEntity();
        for (int i = 0; i < ARMOR_SLOTS.length; i++) {
            int sy = ARMOR_SLOT_Y + i * 18;
            drawSlot(graphics, x + ARMOR_SLOT_X, y + sy,
                    inside(mouseX, mouseY, ARMOR_SLOT_X, sy, 16, 16));
            if (guard != null) {
                ItemStack worn = guard.getItemBySlot(ARMOR_SLOTS[i]);
                if (!worn.isEmpty()) {
                    graphics.renderItem(worn, x + ARMOR_SLOT_X, y + sy);
                    graphics.renderItemDecorations(font, worn, x + ARMOR_SLOT_X, y + sy);
                }
            }
        }
    }

    private void drawProfessionChoice(
            GuiGraphics graphics, int x, int y, int mouseX, int mouseY) {
        drawPanel(graphics, x, y, WIDTH, REPLACEMENT_HEIGHT, COL_PANEL);
        graphics.fill(x + 1, y + 1, x + WIDTH - 1, y + 32, COL_CHOICE_HEADER);
        graphics.fill(x + 8, y + 5, x + WIDTH - 8, y + 6, 0xFF3A4C3E);
        graphics.fill(x + 10, y + 31, x + WIDTH - 10, y + 33, COL_ACCENT);
        graphics.drawCenteredString(font, Tr.s("screen.dynamicvillages.villager.choose_slot", "Choose a slot"),
                x + WIDTH / 2, y + 12, COL_TEXT);
        Profession target = menu.getReplacementTarget();
        // The favourite job from school starts with its head start on top.
        boolean targetFavourite = target == menu.getFavouriteJob();
        int targetLevel = 1 + (targetFavourite && menu.isFavouriteHeadStartPending()
                ? menu.getFavouriteHeadStart() : 0);
        graphics.drawCenteredString(font, Tr.s("screen.dynamicvillages.villager.replace_with", "Replace with %1$s (Lv %2$s)",
                        target.shownName(), targetLevel),
                x + WIDTH / 2, y + (targetFavourite ? 42 : 47), COL_ACCENT);
        if (targetFavourite) {
            graphics.drawCenteredString(font, Tr.s("screen.dynamicvillages.villager.its_favourite", "Its favourite job!"),
                    x + WIDTH / 2, y + 54, COL_FAVOURITE);
        }

        graphics.fill(x + 6, y + 69, x + WIDTH - 6, y + 137, COL_CHOICE_INSET);
        graphics.fill(x + 6, y + 69, x + WIDTH - 6, y + 70, COL_PANEL_DARK);
        graphics.fill(x + 6, y + 136, x + WIDTH - 6, y + 137, COL_CHOICE_OUTLINE);

        List<ProfessionSkill> skills = menu.getProfessionSkills();
        for (int i = 0; i < ProfessionSkills.MAX_SKILLS; i++) {
            int sx = CHOICE_SLOT_X + i * (CHOICE_SLOT_WIDTH + CHOICE_SLOT_GAP);
            boolean hovered = inside(mouseX, mouseY, sx, CHOICE_SLOT_Y,
                    CHOICE_SLOT_WIDTH, CHOICE_SLOT_HEIGHT);
            int border = hovered ? COL_ACCENT : COL_OUTLINE;
            graphics.fill(x + sx + 2, y + CHOICE_SLOT_Y + 2,
                    x + sx + CHOICE_SLOT_WIDTH + 2,
                    y + CHOICE_SLOT_Y + CHOICE_SLOT_HEIGHT + 2, COL_SHADOW);
            graphics.fill(x + sx - 1, y + CHOICE_SLOT_Y - 1,
                    x + sx + CHOICE_SLOT_WIDTH + 1, y + CHOICE_SLOT_Y + CHOICE_SLOT_HEIGHT + 1,
                    border);
            graphics.fill(x + sx, y + CHOICE_SLOT_Y,
                    x + sx + CHOICE_SLOT_WIDTH, y + CHOICE_SLOT_Y + CHOICE_SLOT_HEIGHT,
                    hovered ? COL_CHOICE_HOVER : COL_CHOICE_CARD);
            graphics.fill(x + sx + 1, y + CHOICE_SLOT_Y + 1,
                    x + sx + CHOICE_SLOT_WIDTH - 1, y + CHOICE_SLOT_Y + 3,
                    hovered ? COL_ACCENT : COL_CHOICE_OUTLINE);
            graphics.fill(x + sx + 2, y + CHOICE_SLOT_Y + CHOICE_SLOT_HEIGHT - 2,
                    x + sx + CHOICE_SLOT_WIDTH - 2, y + CHOICE_SLOT_Y + CHOICE_SLOT_HEIGHT - 1,
                    COL_PANEL_DARK);
            if (i >= skills.size()) continue;
            ProfessionSkill skill = skills.get(i);
            Item skillIcon = menu.getProfessionIcon(skill.profession());
            if (skillIcon != Items.AIR) {
                graphics.renderFakeItem(new ItemStack(skillIcon),
                        x + sx + (CHOICE_SLOT_WIDTH - 16) / 2, y + CHOICE_SLOT_Y + 4);
            }
            graphics.drawCenteredString(font, Tr.s("screen.dynamicvillages.villager.level_short", "Lv %s", skill.level()),
                    x + sx + CHOICE_SLOT_WIDTH / 2, y + CHOICE_SLOT_Y + 24, COL_CHOICE_GOLD);
            boolean favourite = skill.profession() == menu.getFavouriteJob();
            graphics.drawCenteredString(font,
                    fitText(skill.profession().shownName(), CHOICE_SLOT_WIDTH - 4),
                    x + sx + CHOICE_SLOT_WIDTH / 2, y + CHOICE_SLOT_Y + 38, favourite ? COL_FAVOURITE : COL_TEXT);
            if (favourite) drawFavouriteHeart(graphics, x + sx + CHOICE_SLOT_WIDTH - 11, y + CHOICE_SLOT_Y + 4);
        }
        graphics.drawCenteredString(font, Tr.s("screen.dynamicvillages.villager.esc_to_cancel", "Esc to cancel"),
                x + WIDTH / 2, y + 143, COL_MUTED);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (progression == null && button == 0) {
            int hit = tabAt((int) (mouseX - leftPos), (int) (mouseY - topPos));
            if (hit >= 0) {
                showTab(hit);
                return true;
            }
            if (tab == TAB_DIARY && diary != null && diary.mouseClicked(mouseX, mouseY)) return true;
            if (tab == TAB_LOGS && logsPage != null && logsPage.mouseClicked(mouseX, mouseY)) return true;
        }
        if (progression != null) {
            // The window is modal: a click outside it closes it.
            if (!progression.contains(mouseX, mouseY)
                    || progression.mouseClicked(mouseX, mouseY, button)) {
                toggleProgression(null);
            }
            return true;
        }
        if (button == 0 && menu.isProfessionReplacement()) {
            int localX = (int) (mouseX - leftPos);
            int localY = (int) (mouseY - topPos);
            for (int i = 0; i < ProfessionSkills.MAX_SKILLS; i++) {
                int sx = CHOICE_SLOT_X + i * (CHOICE_SLOT_WIDTH + CHOICE_SLOT_GAP);
                if (inside(localX, localY, sx, CHOICE_SLOT_Y,
                        CHOICE_SLOT_WIDTH, CHOICE_SLOT_HEIGHT)) {
                    PacketDistributor.sendToServer(
                            new ProfessionReplacementPayload(menu.getVillagerId(), i));
                    return true;
                }
            }
        }
        if (button == 0 && !menu.isProfessionReplacement() && tab == TAB_PROFILE) {
            int tile = skillTileAt((int) (mouseX - leftPos), (int) (mouseY - topPos));
            List<ProfessionSkill> skills = menu.getProfessionSkills();
            if (tile >= 0 && tile < skills.size()) {
                toggleProgression(skills.get(tile).profession());
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (progression != null) {
            progression.mouseReleased();
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button,
                                double dragX, double dragY) {
        if (progression != null) {
            progression.mouseDragged(mouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (tab != TAB_PROFILE && progression == null) {
            if (tab == TAB_LOGS && logsPage != null) logsPage.mouseScrolled(scrollY);
            else if (diary != null) diary.mouseScrolled(scrollY);
            return true;
        }
        if (progression != null) {
            if (progression.contains(mouseX, mouseY)) {
                progression.mouseScrolled(mouseX, mouseY, scrollY, progressionLevel());
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (progression != null && keyCode == InputConstants.KEY_ESCAPE) {
            toggleProgression(null);
            return true;
        }
        if (tab == TAB_LOGS && logsPage != null && logsPage.keyPressed(keyCode)) return true;
        // The key that closes the window stays the one that closes it, whichever key that is.
        boolean closes = minecraft != null && minecraft.options.keyInventory.matches(keyCode, scanCode);
        if (tab == TAB_DIARY && diary != null && progression == null && !closes && diary.keyPressed(keyCode)) return true;
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (tab == TAB_LOGS && logsPage != null && logsPage.charTyped(codePoint)) return true;
        return super.charTyped(codePoint, modifiers);
    }

    /** Slots behind the Skill Progression window are neither hovered nor clicked while it is open. */
    @Override
    protected boolean isHovering(int x, int y, int width, int height, double mouseX, double mouseY) {
        if (progression != null) return false;
        return super.isHovering(x, y, width, height, mouseX, mouseY);
    }

    /**
     * Opens the Skill Progression window for {@code profession}, or closes it
     * when that one is already open (or {@code profession} is null).
     */
    private void toggleProgression(@Nullable Profession profession) {
        if (profession == null || (progression != null && progression.profession() == profession)) {
            progression = null;
        } else {
            Item token = menu.getProfessionIcon(profession);
            progression = new SkillProgressionPanel(font, profession,
                    token == Items.AIR ? Items.NAME_TAG : token);
            progression.layout(width, height);
        }
    }

    /** The open panel's skill level now; the menu's skills can change while it is open. */
    private int progressionLevel() {
        if (progression == null) return 1;
        for (ProfessionSkill skill : menu.getProfessionSkills()) {
            if (skill.profession() == progression.profession()) return skill.level();
        }
        return 1;
    }

    private int skillTileAt(int localX, int localY) {
        for (int i = 0; i < ProfessionSkills.MAX_SKILLS; i++) {
            int sx = SKILL_X + (i % 2) * (SKILL_SIZE + SKILL_GAP);
            int sy = SKILL_Y + (i / 2) * (SKILL_SIZE + SKILL_GAP);
            if (inside(localX, localY, sx, sy, SKILL_SIZE, SKILL_SIZE)) return i;
        }
        return -1;
    }

    private void drawHeader(GuiGraphics graphics, int x, int y) {
        Item icon = menu.getProfessionIcon(menu.getProfession());
        if (icon == Items.AIR) icon = Items.NAME_TAG;
        graphics.renderFakeItem(new ItemStack(icon), x + 8, y + 6);

        int maxWidth = headerTextWidth();
        graphics.drawString(font, fitText(title.getString(), maxWidth),
                x + 30, y + 4, COL_TEXT, false);
        String job = menu.getProfessionDisplayName().getString();
        graphics.drawString(font, fitText(job, maxWidth), x + 30, y + 15, COL_ACCENT, false);
        int jobWidth = font.width(job);
        WorkReason why = menu.getWorkReason();
        String note = menu.getWorkNote();
        if (why != WorkReason.NONE) {
            drawReasonAfterJob(graphics, why, x + 30 + jobWidth, y + 15, maxWidth - jobWidth);
        } else if (!note.isEmpty() && jobWidth + 20 < maxWidth) {
            // The job's own note (enchanter, mage); a note with line breaks shows its first line, the rest on hover.
            int lineEnd = note.indexOf('\n');
            String shown = lineEnd >= 0 ? note.substring(0, lineEnd) : note;
            graphics.drawString(font, fitText(" · " + shown, maxWidth - jobWidth),
                    x + 30 + jobWidth, y + 15, COL_MUTED, false);
        } else if (menu.getProfession() == Profession.NONE && menu.getFavouriteJob() != Profession.NONE
                && jobWidth + 40 < maxWidth) {
            // A grown child without a job yet: what it would love to do, with the same heart as its tile.
            int fx = x + 30 + jobWidth + 6;
            drawFavouriteHeart(graphics, fx, y + 14);
            graphics.drawString(font, fitText(Tr.s("screen.dynamicvillages.villager.favourite_job", "Favourite job: %s",
                            menu.getFavouriteJob().shownName()),
                    maxWidth - jobWidth - 18), fx + 11, y + 15, COL_FAVOURITE, false);
        }
    }

    /**
     * Why it is not working, after the job ("Guard · Hungry"): coloured by how much it needs
     * the player, with a small picture of the item it is about. When the words do not fit,
     * only the picture stays; the hover box always has the words and the fix.
     */
    private void drawReasonAfterJob(GuiGraphics graphics, WorkReason why, int x, int y, int room) {
        String text = " · " + WorkReasonText.title(why, menu.getProfession());
        // The item the reason is about (round E: the very seed) beats the reason's own picture.
        Item icon = menu.getWorkItem() != null ? menu.getWorkItem() : why.icon();
        int iconRoom = icon != null ? 14 : 0;
        int colour = WorkReasonText.colour(why);
        if (font.width(text) + iconRoom <= room) {
            graphics.drawString(font, text, x, y, colour, false);
            if (icon != null) drawSmallItem(graphics, icon, x + font.width(text) + 2, y - 2);
        } else if (icon != null && room >= 18) {
            drawSmallItem(graphics, icon, x + 4, y - 2);
        } else if (room > 20) {
            graphics.drawString(font, fitText(text, room), x, y, colour, false);
        }
    }

    private void drawSmallItem(GuiGraphics graphics, Item item, int x, int y) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0.0F);
        graphics.pose().scale(0.75F, 0.75F, 1.0F);
        graphics.renderFakeItem(new ItemStack(item), 0, 0);
        graphics.pose().popPose();
    }

    /** The mouse is over the job line (and the reason after it): the reason's hover box. */
    private boolean overReason(int localX, int localY) {
        return inside(localX, localY, 30, 13, headerTextWidth(), 12);
    }

    /** The job line's width in the header, the same rule drawHeader fits it to. */
    private int headerTextWidth() {
        // A wider settings button takes its extra width from the name and job lines; the grown Diary window gives
        // its extra width to them (bigger book round 1).
        int extra = Math.max(0, imageWidth - baseWidth());
        if (!menu.canAccessSettings() && menu.settingsLockedBy().isEmpty()) return 216 + extra;
        return extra + switch (menu.getProfession()) {
            case TRADESMAN -> 102;
            case BUILDER -> 106;
            default -> 134;
        };
    }

    private void drawPortrait(GuiGraphics graphics, int x, int y, int mouseX, int mouseY) {
        graphics.fill(x + 5, y + PROFILE_Y + 4,
                x + PORTRAIT_WIDTH - 5, y + PROFILE_Y + PROFILE_HEIGHT - 4, COL_OUTER);
        graphics.fill(x + 7, y + PROFILE_Y + 6,
                x + PORTRAIT_WIDTH - 7, y + PROFILE_Y + PROFILE_HEIGHT - 6, COL_PANEL_DARK);
        LivingEntity entity = findDisplayedEntity();
        if (entity != null) {
            InventoryScreen.renderEntityInInventoryFollowsMouse(
                    graphics,
                    x + 7, y + PROFILE_Y + 5,
                    x + PORTRAIT_WIDTH - 7, y + PROFILE_Y + PROFILE_HEIGHT - 5,
                    30, 0.0F, mouseX, mouseY, entity);
            return;
        }
        graphics.renderFakeItem(new ItemStack(Items.VILLAGER_SPAWN_EGG),
                x + PORTRAIT_WIDTH / 2 - 8, y + PROFILE_Y + PROFILE_HEIGHT / 2 - 8);
    }

    @Nullable
    private LivingEntity findDisplayedEntity() {
        if (minecraft == null || minecraft.level == null) return null;
        Entity entity = minecraft.level.getEntity(menu.getVillagerId());
        return entity instanceof LivingEntity living ? living : null;
    }

    /** What its last meals do to its happiness, under the happiness bar (MealVariety). */
    private static List<Component> mealLines(int note) {
        int dishes = MealVariety.noteDishes(note);
        int most = MealVariety.noteCeiling(note);
        List<Component> lines = new java.util.ArrayList<>();
        if (dishes >= MealVariety.WELL_FED) {
            lines.add(Tr.c("screen.dynamicvillages.villager.meals.many", "Ate %s different dishes lately.", dishes)
                    .withStyle(ChatFormatting.GREEN));
            lines.add(Tr.c("screen.dynamicvillages.villager.meals.learns", "Learns its job %s%% faster.",
                    Math.round((MealVariety.learning(dishes) - 1f) * 100f)).withStyle(ChatFormatting.GRAY));
            return lines;
        }
        lines.add((switch (dishes) {
            case 0 -> Tr.c("screen.dynamicvillages.villager.meals.none", "No proper dish lately: stops rising at %s.", most);
            case 1 -> Tr.c("screen.dynamicvillages.villager.meals.one", "Only one proper dish lately: stops rising at %s.", most);
            default -> Tr.c("screen.dynamicvillages.villager.meals.two", "Only two dishes lately: stops rising at %s.", most);
        }).withStyle(ChatFormatting.GOLD));
        lines.add(Tr.c("screen.dynamicvillages.villager.meals.hint", "Three different dishes fix that.")
                .withStyle(ChatFormatting.GRAY));
        return lines;
    }

    private void drawStat(GuiGraphics graphics, int x, int y, Item icon, int color, int stat) {
        if (stat == VillagerMenu.STAT_HEALTH) {
            graphics.blitSprite(HEALTH_HEART_SPRITE, x + 1, y + 1, 13, 13);
        } else {
            graphics.renderFakeItem(new ItemStack(icon), x, y);
        }
        int barX = x + 20;
        int barY = y + 5;
        int barWidth = STAT_WIDTH - 20;
        graphics.fill(barX - 1, barY - 1, barX + barWidth + 1, barY + 7, COL_OUTLINE);
        graphics.fill(barX, barY, barX + barWidth, barY + 6, COL_TRACK);
        int maximum = Math.max(1, menu.getStatMaximum(stat));
        int value = Math.max(0, Math.min(maximum, menu.getStatValue(stat)));
        int fill = Math.round(value * barWidth / (float) maximum);
        if (fill > 0) {
            graphics.fill(barX, barY, barX + fill, barY + 6, color);
            graphics.fill(barX, barY, barX + fill, barY + 1, lighten(color));
        }
    }

    private void drawSkillGrid(
            GuiGraphics graphics, int x, int y, int mouseX, int mouseY) {
        List<ProfessionSkill> skills = menu.getProfessionSkills();
        for (int i = 0; i < ProfessionSkills.MAX_SKILLS; i++) {
            int column = i % 2;
            int row = i / 2;
            int sx = SKILL_X + column * (SKILL_SIZE + SKILL_GAP);
            int sy = SKILL_Y + row * (SKILL_SIZE + SKILL_GAP);
            boolean hovered = inside(mouseX, mouseY, sx, sy, SKILL_SIZE, SKILL_SIZE);
            ProfessionSkill skill = i < skills.size() ? skills.get(i) : null;
            boolean active = skill != null && skill.profession() == menu.getProfession();
            boolean shown = skill != null && progression != null
                    && skill.profession() == progression.profession();
            boolean favourite = skill != null && skill.profession() == menu.getFavouriteJob();

            int outline = shown ? COL_CHOICE_GOLD : active ? COL_ACCENT : favourite ? COL_FAVOURITE : COL_OUTLINE;
            graphics.fill(x + sx - 1, y + sy - 1,
                    x + sx + SKILL_SIZE + 1, y + sy + SKILL_SIZE + 1, outline);
            graphics.fill(x + sx, y + sy, x + sx + SKILL_SIZE, y + sy + 20,
                    hovered ? COL_SLOT_HOVER : COL_SLOT);
            graphics.fill(x + sx, y + sy + 20,
                    x + sx + SKILL_SIZE, y + sy + SKILL_SIZE,
                    active ? 0xFF304336 : COL_PANEL_DARK);
            graphics.fill(x + sx, y + sy + 20,
                    x + sx + SKILL_SIZE, y + sy + 21,
                    active ? COL_ACCENT : COL_SLOT_OUTLINE);

            if (skill == null) {
                continue;
            }

            Item icon = menu.getProfessionIcon(skill.profession());
            if (icon == Items.AIR) icon = Items.BARRIER;
            int iconOffset = (SKILL_SIZE - 16) / 2;
            graphics.renderFakeItem(new ItemStack(icon), x + sx + iconOffset, y + sy + 2);
            String level = Integer.toString(skill.level());
            drawCenteredScaledString(graphics, level,
                    x + sx + SKILL_SIZE / 2.0F, y + sy + 22,
                    SKILL_LEVEL_SCALE, active ? COL_ACCENT : favourite ? COL_FAVOURITE : COL_TEXT);
            if (favourite) drawFavouriteHeart(graphics, x + sx + SKILL_SIZE - 6, y + sy - 3);
        }
    }

    /** One small badge per personality label, drawn over the portrait; hover for what it means. */
    /** Left edge, inside the outline, of badge {@code index} in a centred row of {@code count}. */
    private static int traitX(int index, int count) {
        int outer = TRAIT_SIZE + 2;
        int rowWidth = count * outer + (count - 1) * TRAIT_GAP;
        return SKILL_X - 1 + (SKILL_GRID_OUTER - rowWidth) / 2 + index * (outer + TRAIT_GAP) + 1;
    }

    /** One small badge per personality label, centred under the skill tiles; hover for what it means. */
    private void drawTraitBadges(GuiGraphics graphics, int x, int y, int mouseX, int mouseY) {
        List<PersonalityTraits.Trait> traits = menu.getTraits();
        for (int i = 0; i < traits.size(); i++) {
            int bx = traitX(i, traits.size());
            boolean hovered = inside(mouseX, mouseY, bx - 1, TRAIT_Y - 1, TRAIT_SIZE + 2, TRAIT_SIZE + 2);
            // Outline and fill match the skill tiles above.
            graphics.fill(x + bx - 1, y + TRAIT_Y - 1, x + bx + TRAIT_SIZE + 1, y + TRAIT_Y + TRAIT_SIZE + 1,
                    hovered ? COL_ACCENT : COL_OUTLINE);
            graphics.fill(x + bx, y + TRAIT_Y, x + bx + TRAIT_SIZE, y + TRAIT_Y + TRAIT_SIZE,
                    hovered ? COL_SLOT_HOVER : COL_SLOT);
            graphics.pose().pushPose();
            // A 10 px icon centred in the 11 px badge.
            graphics.pose().translate(x + bx + 0.5F, y + TRAIT_Y + 0.5F, 0.0F);
            graphics.pose().scale(TRAIT_ICON_SCALE, TRAIT_ICON_SCALE, 1.0F);
            graphics.renderFakeItem(new ItemStack(traitIcon(traits.get(i))), 0, 0);
            graphics.pose().popPose();
        }
    }

    private static Item traitIcon(PersonalityTraits.Trait trait) {
        return switch (trait) {
            case QUICK_HANDS -> Items.SUGAR;
            case SLOW_AND_STEADY -> Items.TURTLE_SCUTE;
            case HARD_WORKER -> Items.IRON_PICKAXE;
            case EASYGOING -> Items.POPPY;
            case CHATTY -> Items.BELL;
            case KEEPS_TO_THEMSELVES -> Items.LANTERN;
        };
    }

    /** The favourite job's heart, a small badge over the corner of its tile, above the item. */
    private void drawFavouriteHeart(GuiGraphics graphics, int x, int y) {
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 200.0F);
        graphics.blitSprite(HEALTH_HEART_SPRITE, x, y, 9, 9);
        graphics.pose().popPose();
    }

    /** Tooltip lines for the favourite job from school. */
    private List<Component> favouriteLines(Profession job) {
        int ahead = menu.getFavouriteHeadStart();
        Component lessons = com.alex.test.village.villagers.teacher.SchoolSubjects.lessonText(job);
        return List.of(
                Tr.c("screen.dynamicvillages.villager.favourite", "Favourite job!").withStyle(ChatFormatting.LIGHT_PURPLE),
                Tr.c("screen.dynamicvillages.villager.favourite.lessons", "It loved %s lessons at school", lessons)
                        .withStyle(ChatFormatting.GRAY),
                (ahead > 0
                        ? Tr.c("screen.dynamicvillages.villager.favourite.head_start", "and got %s extra levels for it.", ahead)
                        : Tr.c("screen.dynamicvillages.villager.favourite.more_than_any", "more than any other."))
                        .withStyle(ChatFormatting.GRAY));
    }

    private void drawCenteredScaledString(
            GuiGraphics graphics, String text, float centerX, float topY, float scale, int color) {
        graphics.pose().pushPose();
        graphics.pose().translate(centerX, topY, 0.0F);
        graphics.pose().scale(scale, scale, 1.0F);
        graphics.drawString(font, text, -font.width(text) / 2.0F, 0.0F, color, false);
        graphics.pose().popPose();
    }

    /**
     * The Profile, Diary and (operators) Logs tabs on the window's top edge, like the creative inventory's:
     * the open one is the header's colour and joins it, the other sits a little lower and darker.
     */
    private void drawTabs(GuiGraphics graphics, int x, int y, int localMouseX, int localMouseY) {
        for (int i = 0; i < tabCount(); i++) {
            boolean open = i == tab;
            int left = x + tabShift() + tabX(i);
            int top = y - TAB_HEIGHT + (open ? 0 : 3);
            int bottom = open ? y + 2 : y;
            boolean hovered = !open && tabAt(localMouseX, localMouseY) == i;
            graphics.fill(left - 1, top - 1, left + TAB_WIDTH + 1, open ? y + 1 : bottom, COL_OUTER);
            graphics.fill(left, top, left + TAB_WIDTH, bottom - (open ? 0 : 1),
                    open ? COL_PANEL_HIGH : hovered ? COL_SLOT_HOVER : COL_PANEL);
            graphics.fill(left, top, left + TAB_WIDTH, top + 1, COL_OUTLINE);
            graphics.renderFakeItem(new ItemStack(i == TAB_PROFILE ? Items.PLAYER_HEAD : i == TAB_DIARY ? Items.WRITABLE_BOOK : Items.COMMAND_BLOCK),
                    left + (TAB_WIDTH - 16) / 2, top + (open ? 5 : 3));
        }
    }

    private static int tabX(int tab) {
        return TAB_X + tab * (TAB_WIDTH + TAB_GAP);
    }

    /** The tab under the mouse (window-local), or -1; none on the job choice screen. */
    private int tabAt(int localX, int localY) {
        if (menu.isProfessionReplacement()) return -1;
        for (int i = 0; i < tabCount(); i++) {
            if (inside(localX, localY, tabShift() + tabX(i), -TAB_HEIGHT, TAB_WIDTH, TAB_HEIGHT)) return i;
        }
        return -1;
    }

    private int tabCount() {
        return logsPage != null ? 3 : 2;
    }

    /** Biggest Diary window (bigger book round 1): wider lines stop being easy to read. */
    private static final int DIARY_MAX_WIDTH = 480, DIARY_MAX_HEIGHT = 300;
    /**
     * Screen kept free beside and under the grown Diary window. The room underneath is one row of controls (24): add-ons
     * draw bars and buttons right below the villager window, and with only a few pixels left they had to go above it,
     * on top of the tabs.
     */
    private static final int DIARY_SIDE_ROOM = 8, DIARY_BOTTOM_ROOM = 24;

    /**
     * The window's size for the tab shown (docs/features/village-life/2026-12-05-diary-bigger-book.plan.md round 1).
     * Profile: its own size. Logs: as tall as the window with the pack (redesign round 4). Diary: grows into the free
     * screen, wider on both sides and taller both ways (centred on the screen, init), never smaller than Logs.
     * Reads the screen's size, so call it before {@code super.init()}.
     */
    private void sizeForTab() {
        int baseWidth = baseWidth();
        imageWidth = baseWidth;
        imageHeight = tab == TAB_PROFILE ? baseHeight() : INVENTORY_HEIGHT;
        if (tab != TAB_DIARY) return;
        imageWidth = Math.clamp(width - DIARY_SIDE_ROOM * 2L, baseWidth, Math.max(baseWidth, DIARY_MAX_WIDTH));
        imageHeight = Math.clamp(height - (long) TAB_HEIGHT - DIARY_BOTTOM_ROOM, INVENTORY_HEIGHT, DIARY_MAX_HEIGHT);
    }

    /** The Profile window's width and height: the size the tabs and the window's top are placed by. */
    private int baseWidth() {
        return guardProfile() ? GUARD_WIDTH : WIDTH;
    }

    private int baseHeight() {
        return menu.hasInventoryView() ? INVENTORY_HEIGHT : READ_ONLY_HEIGHT;
    }

    /** Where the Profile window's top is: centred, with room for the tabs above it. */
    private int baseTop() {
        return Math.max(TAB_HEIGHT, (height - baseHeight()) / 2);
    }

    /**
     * How far right of the window's left edge the tabs sit: 0 on Profile and Logs; on the grown Diary window the
     * tabs stay where the Profile window's corner puts them on screen (bigger book round 1).
     */
    private int tabShift() {
        return Math.max(0, (width - baseWidth()) / 2 - leftPos);
    }

    private void showTab(int shown) {
        if (shown == TAB_DIARY && diary != null) diary.opened();
        if (shown == tab) return;
        tab = shown;
        lastTab = shown;
        menu.setSlotsShown(shown == TAB_PROFILE);
        if (shown != TAB_PROFILE) progression = null;
        if (shown == TAB_LOGS && logsPage != null) logsPage.request();
        int oldWidth = imageWidth, oldHeight = imageHeight;
        sizeForTab();
        if (!menu.isProfessionReplacement() && (imageWidth != oldWidth || imageHeight != oldHeight)) rebuildWidgets();
        if (minecraft != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }

    static void drawPanel(GuiGraphics graphics, int x, int y, int width, int height, int color) {
        graphics.fill(x + 2, y + 2, x + width + 2, y + height + 2, COL_SHADOW);
        graphics.fill(x - 1, y - 1, x + width + 1, y + height + 1, COL_OUTER);
        graphics.fill(x, y, x + width, y + height, color);
        graphics.fill(x, y, x + width, y + 1, COL_OUTLINE);
        graphics.fill(x, y + height - 1, x + width, y + height, COL_PANEL_DARK);
    }

    private void drawInventoryCard(
            GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.fill(x + 2, y + 2, x + width + 2, y + height + 2, COL_SHADOW);
        graphics.fill(x - 1, y - 1, x + width + 1, y + height + 1, COL_OUTER);
        graphics.fill(x, y, x + width, y + height, COL_PANEL_DARK);
        graphics.fill(x + 2, y + 2, x + width - 2, y + height - 2, COL_ROW);
    }

    private void drawSlot(GuiGraphics graphics, int x, int y, boolean hovered) {
        graphics.fill(x - 1, y - 1, x + 17, y + 17, COL_SLOT_OUTLINE);
        graphics.fill(x, y, x + 16, y + 16, hovered ? COL_SLOT_HOVER : COL_SLOT);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        // Everything is positioned against the profile layout in renderBg.
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        // Opened without its villager's data (VillagerMenu says when): nothing to show.
        if (menu.isMissingOpeningData()) onClose();
        sayNoIfStuck();
    }

    /**
     * A villager waiting on the player says the vanilla villager "no" once, in the
     * first second the screen is open (the reason arrives a tick or two after opening).
     */
    private void sayNoIfStuck() {
        if (saidNo || ticksOpen++ > 20 || minecraft == null) return;
        if (menu.isProfessionReplacement() || menu.getWorkReason().tone() == WorkReason.Tone.DOING) return;
        saidNo = true;
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.VILLAGER_NO, 1.0F, 0.6F));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (menu.isMissingOpeningData()) return;
        if (progression == null) {
            super.render(graphics, mouseX, mouseY, partialTick);
            // Vanilla item tooltip for the read-only inventory slots.
            renderTooltip(graphics, mouseX, mouseY);
            renderInformationTooltip(graphics, mouseX, mouseY);
            return;
        }
        // The villager screen behind the window shows no hover while it is open.
        super.render(graphics, -1, -1, partialTick);
        int intelligence = menu.getStatValue(VillagerMenu.STAT_INTELLIGENCE);
        progression.layout(width, height);
        graphics.pose().pushPose();
        // Slots draw their items 250 deep and stack counts at 300; the window goes
        // over both. Its own icons then reach ~470, so tooltips are lifted past that.
        graphics.pose().translate(0.0F, 0.0F, 310.0F);
        graphics.fill(0, 0, width, height, COL_POPUP_DIM);
        progression.render(graphics, progressionLevel(), intelligence, mouseX, mouseY);
        graphics.pose().popPose();
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 100.0F);
        progression.renderTooltip(graphics, intelligence, mouseX, mouseY);
        graphics.pose().popPose();
    }

    private void renderInformationTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        int localX = mouseX - leftPos;
        int localY = mouseY - topPos;

        int hit = tabAt(localX, localY);
        if (hit >= 0) {
            graphics.renderComponentTooltip(font, hit == TAB_PROFILE
                    ? List.of(Tr.c("screen.dynamicvillages.villager.tab.profile", "Profile"))
                    : hit == TAB_LOGS ? List.of(Tr.c("screen.dynamicvillages.villager.tab.logs", "Logs"),
                    Tr.c("screen.dynamicvillages.villager.tab.logs.tip", "Raw diary lines, for finding bugs.")
                            .withStyle(ChatFormatting.GRAY),
                    Tr.c("screen.dynamicvillages.villager.tab.logs.only_ops", "Only operators see this tab.")
                            .withStyle(ChatFormatting.GRAY))
                    : List.of(Tr.c("screen.dynamicvillages.diary.button", "Diary"),
                    Tr.c("screen.dynamicvillages.villager.tab.diary.about", "Its days, in its own words.")
                            .withStyle(ChatFormatting.GRAY),
                    Tr.c("screen.dynamicvillages.villager.tab.diary.asks", "If it needs something, it says so here.")
                            .withStyle(ChatFormatting.GRAY)), mouseX, mouseY);
            return;
        }

        if (guardProfile() && tab == TAB_PROFILE) {
            for (int i = 0; i < ARMOR_SLOTS.length; i++) {
                if (!inside(localX, localY, ARMOR_SLOT_X, ARMOR_SLOT_Y + i * 18, 16, 16)) continue;
                LivingEntity guard = findDisplayedEntity();
                ItemStack worn = guard == null ? ItemStack.EMPTY : guard.getItemBySlot(ARMOR_SLOTS[i]);
                if (!worn.isEmpty()) graphics.renderTooltip(font, worn, mouseX, mouseY);
                return;
            }
        }

        if (menu.isProfessionReplacement()) {
            List<ProfessionSkill> skills = menu.getProfessionSkills();
            for (int i = 0; i < skills.size(); i++) {
                int sx = CHOICE_SLOT_X + i * (CHOICE_SLOT_WIDTH + CHOICE_SLOT_GAP);
                if (inside(localX, localY, sx, CHOICE_SLOT_Y,
                        CHOICE_SLOT_WIDTH, CHOICE_SLOT_HEIGHT)) {
                    ProfessionSkill skill = skills.get(i);
                    Profession target = menu.getReplacementTarget();
                    int targetLevel = 1 + (target == menu.getFavouriteJob() && menu.isFavouriteHeadStartPending()
                            ? menu.getFavouriteHeadStart() : 0);
                    List<Component> lines = new java.util.ArrayList<>();
                    lines.add(Tr.c("screen.dynamicvillages.villager.replace_slot",
                            "Replace %1$s (level %2$s) with %3$s (level %4$s)",
                            skill.profession().shownName(), skill.level(), target.shownName(), targetLevel));
                    if (skill.profession() == menu.getFavouriteJob()) {
                        lines.add(Tr.c("screen.dynamicvillages.villager.replace_favourite", "This is its favourite job!")
                                .withStyle(ChatFormatting.LIGHT_PURPLE));
                        lines.add(Tr.c("screen.dynamicvillages.villager.replace_favourite.desc", "Replacing it loses those levels.")
                                .withStyle(ChatFormatting.GRAY));
                    }
                    graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
                    return;
                }
            }
            return;
        }

        WorkReason why = menu.getWorkReason();
        if (why != WorkReason.NONE && overReason(localX, localY)) {
            List<Component> lines = new java.util.ArrayList<>();
            lines.add(Component.literal(WorkReasonText.title(why, menu.getProfession())).withColor(WorkReasonText.colour(why)));
            for (Component line : WorkReasonText.fix(why, menu.getProfession())) lines.add(line.copy().withStyle(ChatFormatting.GRAY));
            Item needed = menu.getWorkItem();
            BuildStatus held = menu.getHeldStatus();
            if (held != null) {
                // The Builder: which order, and all it waits for.
                lines.add(Component.literal(menu.getHeldOrder()));
                font.getSplitter().splitLines(held.text(), 200, net.minecraft.network.chat.Style.EMPTY)
                        .forEach(line -> lines.add(Component.literal(line.getString()).withStyle(ChatFormatting.GRAY)));
            } else if (needed != null) lines.add(WorkReasonText.needed(needed));
            graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
            return;
        }
        String note = menu.getWorkNote();
        if (!note.isEmpty() && overReason(localX, localY)) {
            // One line: the whole note. Several: the first is the short label already
            // shown after the job, so the box explains with the rest.
            String[] noteLines = note.split("\n");
            List<Component> lines = new java.util.ArrayList<>();
            lines.add(Component.literal(menu.getProfessionDisplayName().getString()));
            for (int i = noteLines.length > 1 ? 1 : 0; i < noteLines.length; i++) {
                lines.add(Component.literal(noteLines[i]).withStyle(ChatFormatting.GRAY));
            }
            graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
            return;
        }
        if (menu.getProfession() == Profession.NONE
                && menu.getFavouriteJob() != Profession.NONE
                && inside(localX, localY, 30, 14, headerTextWidth(), 10)) {
            List<Component> lines = new java.util.ArrayList<>(favouriteLines(menu.getFavouriteJob()));
            lines.add(Tr.c("screen.dynamicvillages.villager.favourite.give_token", "Give it that job's token to use them.")
                    .withStyle(ChatFormatting.GRAY));
            graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
            return;
        }

        // The Diary tab covers the traits, needs and skills below.
        if (tab != TAB_PROFILE) return;

        List<PersonalityTraits.Trait> traits = menu.getTraits();
        for (int i = 0; i < traits.size(); i++) {
            if (!inside(localX, localY, traitX(i, traits.size()) - 1, TRAIT_Y - 1,
                    TRAIT_SIZE + 2, TRAIT_SIZE + 2)) continue;
            PersonalityTraits.Trait trait = traits.get(i);
            graphics.renderComponentTooltip(font, List.of(
                    Component.literal(trait.title).withStyle(ChatFormatting.GOLD),
                    Component.literal(trait.line1).withStyle(ChatFormatting.GRAY),
                    Component.literal(trait.line2).withStyle(ChatFormatting.GRAY)), mouseX, mouseY);
            return;
        }

        for (int i = 0; i < STAT_Y.length; i++) {
            int stat = STAT_INDICES[i];
            if (inside(localX, localY, STAT_X, STAT_Y[i], STAT_WIDTH, 16)) {
                List<Component> lines = new java.util.ArrayList<>();
                lines.add(Component.translatable(
                        "screen.dynamicvillages.status_value",
                        Component.translatable(STAT_LABELS[i]),
                        menu.getStatValue(stat), menu.getStatMaximum(stat)));
                if (stat == VillagerMenu.STAT_WELLBEING && menu.getMealNote() > 0) lines.addAll(mealLines(menu.getMealNote()));
                graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
                return;
            }
        }

        List<ProfessionSkill> skills = menu.getProfessionSkills();
        for (int i = 0; i < ProfessionSkills.MAX_SKILLS; i++) {
            int sx = SKILL_X + (i % 2) * (SKILL_SIZE + SKILL_GAP);
            int sy = SKILL_Y + (i / 2) * (SKILL_SIZE + SKILL_GAP);
            if (!inside(localX, localY, sx, sy, SKILL_SIZE, SKILL_SIZE)) continue;
            if (i >= skills.size()) {
                graphics.renderTooltip(font,
                        Component.translatable("screen.dynamicvillages.empty_skill"), mouseX, mouseY);
                return;
            }
            ProfessionSkill skill = skills.get(i);
            String key = skill.profession() == menu.getProfession()
                    ? "screen.dynamicvillages.skill_level_active"
                    : "screen.dynamicvillages.skill_level";
            boolean shown = progression != null && progression.profession() == skill.profession();
            List<Component> lines = new java.util.ArrayList<>();
            lines.add(Component.translatable(key,
                    Component.translatableWithFallback(skill.profession().translationKey(), skill.profession().displayName()),
                    skill.level()));
            if (skill.profession() == menu.getFavouriteJob()) lines.addAll(favouriteLines(skill.profession()));
            lines.add((shown
                    ? Tr.c("screen.dynamicvillages.villager.hide_progression", "Click to hide skill progression")
                    : Tr.c("screen.dynamicvillages.villager.show_progression", "Click to see skill progression"))
                    .withStyle(ChatFormatting.GRAY));
            graphics.renderComponentTooltip(font, lines, mouseX, mouseY);
            return;
        }

    }

    private final class StyledSettingsButton extends Button {
        private final ItemStack icon;

        private StyledSettingsButton(
                int x, int y, int width, int height, Component message, ItemStack icon, OnPress onPress) {
            super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
            this.icon = icon;
            setTooltip(Tooltip.create(message));
        }

        @Override
        protected void renderWidget(
                GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int border = isHoveredOrFocused() ? 0xFF666666 : COL_OUTLINE;
            int background = !active ? 0xFF222222
                    : isHoveredOrFocused() ? COL_SLOT_HOVER : COL_ROW;
            graphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), border);
            graphics.fill(getX() + 1, getY() + 1,
                    getX() + getWidth() - 1, getY() + getHeight() - 1, background);
            graphics.renderFakeItem(icon, getX() + 3, getY() + 2);
            int textLeft = getX() + 20;
            graphics.drawCenteredString(font, getMessage(),
                    textLeft + (getWidth() - 20) / 2, getY() + 6,
                    active ? COL_TEXT : COL_MUTED);
        }
    }

    static int lighten(int color) {
        int r = Math.min(255, ((color >> 16) & 0xFF) + 28);
        int g = Math.min(255, ((color >> 8) & 0xFF) + 28);
        int b = Math.min(255, (color & 0xFF) + 28);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static boolean inside(int x, int y, int left, int top, int width, int height) {
        return x >= left && x < left + width && y >= top && y < top + height;
    }

    private String fitText(String text, int maxWidth) {
        if (font.width(text) <= maxWidth) return text;
        String suffix = "...";
        return font.plainSubstrByWidth(text, Math.max(0, maxWidth - font.width(suffix))) + suffix;
    }
}
