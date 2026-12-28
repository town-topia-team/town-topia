package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.network.GolemWorkshopPayloads;
import com.alex.test.network.GolemWorkshopPayloads.Entry;
import com.alex.test.network.GolemWorkshopPayloads.State;
import com.alex.test.network.GolemWorkshopPayloads.Wish;
import com.alex.test.network.MayorBuildingPayloads;
import com.alex.test.ui.screen.mayor.MayorStatsScreen;
import com.alex.test.village.golem.GolemHelper;
import com.alex.test.village.golem.GolemKind;
import com.alex.test.village.golem.GolemUpgrade;
import com.alex.test.village.golem.GolemWaker;
import com.alex.test.village.golem.upgrade.GolemFitting;
import com.alex.test.village.golem.GolemProject;
import com.alex.test.village.golem.upgrade.UpgradeWork;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.alex.test.ui.screen.StorageUi.ACCENT;
import static com.alex.test.ui.screen.StorageUi.DENIED;
import static com.alex.test.ui.screen.StorageUi.GOLD;
import static com.alex.test.ui.screen.StorageUi.MUTED;
import static com.alex.test.ui.screen.StorageUi.OUTER;
import static com.alex.test.ui.screen.StorageUi.PANEL;
import static com.alex.test.ui.screen.StorageUi.PANEL_BORDER;
import static com.alex.test.ui.screen.StorageUi.TEXT;
import static com.alex.test.ui.screen.StorageUi.inside;

/** The Golem Workshop's window: the village's golems on the left, the life of the chosen one on the right. */
public final class GolemWorkshopScreen extends Screen {

    private static final int W = 340, H = 236, PAD = 10, LIST_W = 128, ROW_H = 26, ROWS = 6, LINE = 10, LIST_TOP = 38;
    private static final int PICTURE_W = 58, PICTURE_H = 78, BUTTON_W = 92, BUTTON_H = 18, PICK_H = 16;
    /** The server is asked again this often while the window is open. */
    private static final int REFRESH = 20;

    private GolemWorkshopPayloads.Show shown;
    @Nullable private UUID chosen;
    @Nullable private EditBox name;
    /** What stood in the box before the player touched it. */
    private String nameBefore = "";
    private int scroll, ticks;
    /** The page shows the golem's upgrades instead of its life. */
    private boolean upgrading;
    /** Which of them the player looks at, and whether Stop has been pressed once. */
    private GolemUpgrade looked = GolemUpgrade.BELL;
    private boolean sure;

    private GolemWorkshopScreen(GolemWorkshopPayloads.Show shown) {
        super(Tr.c("screen.dynamicvillages.golem_workshop.title", "Golem Workshop"));
        this.shown = shown;
        if (!shown.golems().isEmpty()) chosen = shown.golems().getFirst().id();
    }

    public static void show(GolemWorkshopPayloads.Show payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof GolemWorkshopScreen open && open.shown.frame().equals(payload.frame()) && open.shown.mayor() == payload.mayor()) open.update(payload);
        else if (payload.open()) minecraft.setScreen(new GolemWorkshopScreen(payload));
    }

    private void update(GolemWorkshopPayloads.Show payload) {
        shown = payload;
        if (entry() == null) choose(shown.golems().isEmpty() ? null : shown.golems().getFirst());
        scroll = Math.max(0, Math.min(scroll, shown.golems().size() - ROWS));
    }

    @Nullable
    private Entry entry() {
        for (Entry entry : shown.golems()) if (entry.id().equals(chosen)) return entry;
        return null;
    }

    private void choose(@Nullable Entry entry) {
        chosen = entry == null ? null : entry.id();
        upgrading = upgrading && entry != null && entry.woken();
        sure = false;
        rebuildWidgets();
    }

    private int left() { return (width - W) / 2; }
    private int top() { return (height - H) / 2; }
    private int pageX() { return left() + PAD + LIST_W + PAD; }
    private int pageW() { return W - LIST_W - 3 * PAD; }
    private int buttonY() { return top() + H - PAD - BUTTON_H; }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        name = null;
        Entry entry = entry();
        if (entry == null || entry.state() == State.NEXT || upgrading || !shown.mayChange()) return;
        name = new EditBox(font, pageX(), top() + LIST_TOP - 2, pageW() - PICTURE_W - 6, 16, Tr.c("screen.dynamicvillages.golem_workshop.name", "Name"));
        name.setMaxLength(50);
        name.setValue(entry.name());
        nameBefore = name.getValue();
        name.setHint(Tr.c("screen.dynamicvillages.golem_workshop.name_hint", "Give it a name"));
        addRenderableWidget(name);
    }

    @Override
    public void tick() {
        if (++ticks % REFRESH == 0) ask(Wish.LOOK, "");
    }

    private void ask(Wish wish, String text) {
        PacketDistributor.sendToServer(new GolemWorkshopPayloads.Ask(shown.frame(), shown.mayor(), wish, chosen == null ? new UUID(0, 0) : chosen, text));
    }

    /** Kept when the player presses Enter, chooses another golem or closes the window. */
    private void keepName() {
        if (name == null || entry() == null || name.getValue().equals(nameBefore)) return;
        nameBefore = name.getValue();
        ask(Wish.NAME, nameBefore.strip());
    }

    // =========================================================================
    // Drawing
    // =========================================================================

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics, mouseX, mouseY, partialTick);
        int x = left(), y = top();
        graphics.fill(x - 1, y - 1, x + W + 1, y + H + 1, OUTER);
        graphics.fill(x, y, x + W, y + H, PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + W - 1, y + H - 1, PANEL);
        graphics.drawString(font, title, x + PAD, y + PAD, TEXT, false);
        String many = shown.limit() > 0
                ? Tr.s("screen.dynamicvillages.golem_workshop.count_all", "Of %s each: %s iron, %s snow, %s copper", shown.limit(), shown.living(), shown.snow(), shown.copper())
                : Tr.s("screen.dynamicvillages.golem_workshop.nobody", "No Golem Sculptor works here");
        graphics.drawString(font, many, x + W - PAD - font.width(many), y + PAD, shown.limit() > 0 ? MUTED : DENIED, false);
        graphics.fill(x + PAD, y + 26, x + W - PAD, y + 27, PANEL_BORDER);
        list(graphics, mouseX, mouseY);
        Entry entry = entry();
        if (entry != null && entry.state() == State.NEXT) next(graphics);
        else if (entry != null && upgrading) upgrades(graphics, entry, mouseX, mouseY);
        else if (entry != null) page(graphics, entry, mouseX, mouseY);
        if (entry != null && canPick(entry)) helpers(graphics, entry, mouseX, mouseY);
        if (shown.mayor() >= 0) StorageUi.button(graphics, font, x + PAD, buttonY(), LIST_W, BUTTON_H,
                Tr.s("screen.dynamicvillages.storage.back_to_mayor", "Back to Mayor"), overMayor(mouseX, mouseY), true);
        for (var widget : renderables) widget.render(graphics, mouseX, mouseY, partialTick);
    }

    private void next(GuiGraphics graphics) {
        int line = top() + LIST_TOP;
        String words = shown.golems().size() == 1 ? Tr.s("screen.dynamicvillages.golem_workshop.none",
                "No golems yet. The Golem Sculptor makes iron ones from 36 iron ingots and a pumpkin, snow ones from snow a Mage conjures, and copper ones from 9 copper ingots and a pumpkin.")
                : Tr.s("screen.dynamicvillages.golem_workshop.next_text", "Another villager can lend a hand with the next golem. The golem takes after them.");
        for (FormattedCharSequence text : font.split(Component.literal(words), pageW())) {
            graphics.drawString(font, text, pageX(), line, MUTED, false);
            line += LINE;
        }
    }

    // ---- who helps ------------------------------------------------------------------------------------------------

    private boolean canPick(Entry entry) {
        return entry.state() == State.NEXT || entry.state() == State.STATUE && !entry.helped() && entry.kind() == GolemKind.IRON.ordinal();
    }

    private int pickX(int option) { return pageX() + option % 2 * (pageW() / 2 + 1); }
    private int pickY(int option) { return top() + H - PAD - 34 - (3 - option / 2) * (PICK_H + 2); }
    private int pickW() { return pageW() / 2 - 1; }

    private boolean livesHere(GolemHelper helper) {
        return helper == GolemHelper.NONE || (shown.jobs() & 1 << helper.ordinal()) != 0;
    }

    /** The one under the mouse, or null. */
    @Nullable
    private GolemHelper overHelper(double mouseX, double mouseY) {
        for (GolemHelper helper : GolemHelper.values())
            if (inside(mouseX, mouseY, pickX(helper.ordinal()), pickY(helper.ordinal()), pickW(), PICK_H)) return helper;
        return null;
    }

    private void helpers(GuiGraphics graphics, Entry entry, int mouseX, int mouseY) {
        GolemHelper over = overHelper(mouseX, mouseY), picked = GolemHelper.byNumber(entry.helper());
        graphics.drawString(font, Tr.s("screen.dynamicvillages.golem_workshop.who_helps", "Who helps to make it:"), pageX(), pickY(0) - LINE - 2, TEXT, false);
        for (GolemHelper helper : GolemHelper.values()) {
            int x = pickX(helper.ordinal()), y = pickY(helper.ordinal());
            boolean can = shown.mayChange() && livesHere(helper);
            StorageUi.row(graphics, x, y, pickW(), PICK_H, helper == picked, can && helper == over);
            graphics.drawString(font, StorageUi.trim(font, nameOf(helper), pickW() - 8), x + 4, y + 4, helper == picked ? TEXT : can ? MUTED : 0xFF5A5A5A, false);
        }
        GolemHelper told = over != null ? over : picked;
        int line = top() + H - PAD - 30;
        for (FormattedCharSequence text : font.split(Component.literal(livesHere(told) ? whatFrom(told)
                : Tr.s("screen.dynamicvillages.golem_workshop.no_such_job", "No %s lives here, so nobody would come.", nameOf(told))), pageW())) {
            graphics.drawString(font, text, pageX(), line, MUTED, false);
            line += LINE;
        }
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

    private void list(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = left() + PAD;
        for (int row = 0; row < ROWS && row + scroll < shown.golems().size(); row++) {
            Entry entry = shown.golems().get(row + scroll);
            int y = top() + LIST_TOP - 2 + row * (ROW_H + 2);
            StorageUi.row(graphics, x, y, LIST_W, ROW_H, entry.id().equals(chosen), inside(mouseX, mouseY, x, y, LIST_W, ROW_H));
            graphics.drawString(font, StorageUi.trim(font, nameOf(entry), LIST_W - 10), x + 5, y + 4, TEXT, false);
            if (entry.state() == State.NEXT) {
                graphics.drawString(font, StorageUi.trim(font, Tr.s("screen.dynamicvillages.golem_workshop.with", "Helper: %s", nameOf(GolemHelper.byNumber(entry.helper()))), LIST_W - 10), x + 5, y + 14, MUTED, false);
            } else if (entry.state() == State.ALIVE || entry.state() == State.STATUE) {
                float share = entry.state() == State.STATUE ? entry.carved() / 100F : entry.health() / Math.max(1, entry.most());
                int colour = entry.state() == State.STATUE ? 0xFF9A9A9A : share < 0.4F ? DENIED : share < 0.75F ? GOLD : ACCENT;
                graphics.fill(x + 5, y + 16, x + LIST_W - 5, y + 20, 0xFF222222);
                graphics.fill(x + 5, y + 16, x + 5 + Math.round((LIST_W - 10) * share), y + 20, colour);
            } else {
                graphics.drawString(font, StorageUi.trim(font, stateOf(entry, full(entry)), LIST_W - 10), x + 5, y + 14, MUTED, false);
            }
        }
        if (shown.golems().size() > ROWS) StorageUi.scrollbar(graphics, x + LIST_W + 2, top() + LIST_TOP - 2, ROWS * (ROW_H + 2) - 2, scroll,
                shown.golems().size() - ROWS, ROWS);
    }

    private void page(GuiGraphics graphics, Entry entry, int mouseX, int mouseY) {
        int x = pageX(), y = top() + LIST_TOP, narrow = pageW() - PICTURE_W - 6;
        if (name == null) graphics.drawString(font, StorageUi.trim(font, nameOf(entry), narrow), x, y + 2, TEXT, false);
        int pictureX = x + pageW() - PICTURE_W, pictureY = y - 2;
        graphics.fill(pictureX, pictureY, pictureX + PICTURE_W, pictureY + PICTURE_H, PANEL_BORDER);
        graphics.fill(pictureX + 1, pictureY + 1, pictureX + PICTURE_W - 1, pictureY + PICTURE_H - 1, 0xFF1E1E1E);
        if (minecraft.level != null && entry.entity() >= 0 && minecraft.level.getEntity(entry.entity()) instanceof AbstractGolem golem) {
            InventoryScreen.renderEntityInInventoryFollowsMouse(graphics, pictureX + 1, pictureY + 1, pictureX + PICTURE_W - 1, pictureY + PICTURE_H - 1,
                    22, 0.0625F, mouseX, mouseY, golem);
        }
        y += 20;
        int from = y;
        for (Component text : story(entry, full(entry), shown.mends())) {
            for (FormattedCharSequence line : font.split(text, y < pictureY + PICTURE_H + 2 ? narrow : pageW())) {
                if (y > (canPick(entry) ? pickY(0) - LINE : buttonY()) - LINE) return;
                graphics.drawString(font, line, x, y, y == from ? TEXT : MUTED, false);
                y += LINE;
            }
            y += 3;
        }
        if (canCall(entry)) StorageUi.button(graphics, font, x, buttonY(), BUTTON_W, BUTTON_H,
                Tr.s("screen.dynamicvillages.golem_workshop.call", "Call to be mended"), overCall(mouseX, mouseY), !entry.homeward());
        if (entry.woken()) StorageUi.button(graphics, font, rightX(), buttonY(), BUTTON_W, BUTTON_H,
                Tr.s("screen.dynamicvillages.golem_workshop.upgrades", "Upgrades"), overRight(mouseX, mouseY), true);
    }

    // ---- upgrades -------------------------------------------------------------------------------------------------

    private static final List<GolemUpgrade> OFFERED = java.util.Arrays.stream(GolemUpgrade.values()).toList();
    private static final int UP_H = 15;

    private int rightX() { return pageX() + pageW() - BUTTON_W; }
    private boolean overRight(double mouseX, double mouseY) { return inside(mouseX, mouseY, rightX(), buttonY(), BUTTON_W, BUTTON_H); }
    private int upgradeY(int nth) { return top() + LIST_TOP + 12 + nth / 2 * (UP_H + 2); }

    @Nullable
    private GolemUpgrade overUpgrade(double mouseX, double mouseY) {
        for (int i = 0; i < OFFERED.size(); i++) if (inside(mouseX, mouseY, pickX(i), upgradeY(i), pickW(), UP_H)) return OFFERED.get(i);
        return null;
    }

    private boolean isWorkedOn(Entry entry, GolemUpgrade one) {
        return shown.project().golem().equals(entry.id()) && shown.project().upgrade() == one.ordinal();
    }

    /** Whether the button begins this one now. */
    private boolean canBegin(Entry entry, GolemUpgrade one) {
        return shown.mayChange() && shown.project().upgrade() < 0 && entry.state() != State.CORE && one.fits(entry.upgrades()) && (one != GolemUpgrade.COLOSSUS || !hasColossus());
    }

    private boolean hasColossus() {
        return shown.golems().stream().anyMatch(one -> one.state() != State.CORE && one.state() != State.STATUE && (one.upgrades() & GolemUpgrade.COLOSSUS.bit()) != 0);
    }

    private void upgrades(GuiGraphics graphics, Entry entry, int mouseX, int mouseY) {
        int x = pageX(), y = top() + LIST_TOP - 1;
        graphics.drawString(font, StorageUi.trim(font, nameOf(entry), pageW() - 60), x, y, TEXT, false);
        String many = Tr.s("screen.dynamicvillages.golem_workshop.parts", "%s of %s", GolemUpgrade.parts(entry.upgrades()), GolemUpgrade.MOST);
        graphics.drawString(font, many, x + pageW() - font.width(many), y, MUTED, false);
        GolemUpgrade over = overUpgrade(mouseX, mouseY);
        for (int i = 0; i < OFFERED.size(); i++) {
            GolemUpgrade one = OFFERED.get(i);
            boolean has = (entry.upgrades() & one.bit()) != 0, works = isWorkedOn(entry, one);
            StorageUi.row(graphics, pickX(i), upgradeY(i), pickW(), UP_H, one == looked, one == over);
            graphics.drawString(font, StorageUi.trim(font, nameOf(one), pickW() - 8), pickX(i) + 4, upgradeY(i) + 4, has ? ACCENT : works ? GOLD : one == looked ? TEXT : MUTED, false);
        }
        y = upgradeY(OFFERED.size() - 1) + UP_H + 5;
        y = lines(graphics, whatFrom(looked), y, TEXT) + 2;
        if ((entry.upgrades() & looked.bit()) != 0) lines(graphics, Tr.s("screen.dynamicvillages.golem_workshop.has_it", "It has this one."), y, ACCENT);
        else if (isWorkedOn(entry, looked)) lines(graphics, progress(), y, shown.project().trouble() == 0 ? MUTED : GOLD);
        else needs(graphics, entry, y, mouseX, mouseY);
        StorageUi.button(graphics, font, x, buttonY(), 50, BUTTON_H, Tr.s("screen.dynamicvillages.golem_workshop.back", "Back"), overBack(mouseX, mouseY), true);
        if (isWorkedOn(entry, looked) && shown.mayChange()) StorageUi.button(graphics, font, rightX(), buttonY(), BUTTON_W, BUTTON_H,
                sure ? Tr.s("screen.dynamicvillages.golem_workshop.stop_sure", "Yes, stop it") : Tr.s("screen.dynamicvillages.golem_workshop.stop", "Stop the work"), overRight(mouseX, mouseY), true);
        else if (looked.fits(entry.upgrades())) StorageUi.button(graphics, font, rightX(), buttonY(), BUTTON_W, BUTTON_H,
                Tr.s("screen.dynamicvillages.golem_workshop.begin", "Make this"), overRight(mouseX, mouseY), canBegin(entry, looked));
    }

    private boolean overBack(double mouseX, double mouseY) { return inside(mouseX, mouseY, pageX(), buttonY(), 50, BUTTON_H); }

    private int lines(GuiGraphics graphics, String words, int y, int colour) {
        for (FormattedCharSequence line : font.split(Component.literal(words), pageW())) {
            graphics.drawString(font, line, pageX(), y, colour, false);
            y += LINE;
        }
        return y;
    }

    /** Who has to live here, what it costs in all, and how good he has to be; red is what is missing. */
    private void needs(GuiGraphics graphics, Entry entry, int y, int mouseX, int mouseY) {
        if (looked == GolemUpgrade.COLOSSUS && !looked.fits(entry.upgrades())) {
            lines(graphics, Tr.s("screen.dynamicvillages.golem_workshop.grows_from", "Only a golem that wears two upgrades can grow into a Colossus."), y, MUTED);
            return;
        }
        if (looked == GolemUpgrade.COLOSSUS && hasColossus()) {
            lines(graphics, Tr.s("screen.dynamicvillages.golem_workshop.one_colossus", "This village has its Colossus already."), y, MUTED);
            return;
        }
        if (!looked.fits(entry.upgrades())) {
            lines(graphics, Tr.s("screen.dynamicvillages.golem_workshop.no_room", "A golem can have two upgrades. This one has both."), y, MUTED);
            return;
        }
        GolemWorkshopPayloads.Means means = shown.means().get(looked.ordinal());
        int x = pageX(), bit = 1;
        String with = Tr.s("screen.dynamicvillages.golem_workshop.with_whom", "With:") + " ";
        graphics.drawString(font, with, x, y, MUTED, false);
        x += font.width(with);
        List<Profession> jobs = UpgradeWork.jobs(looked);
        if (looked == GolemUpgrade.COLOSSUS) {
            graphics.drawString(font, Tr.s("screen.dynamicvillages.golem_workshop.seven_jobs", "seven other jobs,"), x, y, (means.jobsMissing() & ~GolemFitting.NO_MAGIC) != 0 ? DENIED : TEXT, false);
            y += LINE;
            graphics.drawString(font, Tr.s("screen.dynamicvillages.golem_workshop.with_magic", "one of them a Druid or Mage"), pageX(), y, (means.jobsMissing() & GolemFitting.NO_MAGIC) != 0 ? DENIED : TEXT, false);
        }
        for (int i = 0; i < jobs.size(); i++, bit <<= 1) {
            String job = jobs.get(i).shownName() + (i + 1 < jobs.size() ? ", " : "");
            if (x + font.width(job) > pageX() + pageW()) {
                x = pageX();
                y += LINE;
            }
            graphics.drawString(font, job, x, y, (means.jobsMissing() & bit) != 0 ? DENIED : TEXT, false);
            x += font.width(job);
        }
        y += LINE + 1;
        x = pageX();
        List<UpgradeWork.Cost> costs = UpgradeWork.whole(looked, entry.again());
        ItemStack told = null;
        for (int i = 0; i < costs.size(); i++) {
            int all = costs.get(i).amount(), have = means.have().get(i);
            ItemStack stack = new ItemStack(costs.get(i).sample());
            graphics.renderItem(stack, x, y);
            String amount = Math.min(have, all) + "/" + all;
            graphics.drawString(font, amount, x + 18, y + 5, have >= all ? TEXT : DENIED, false);
            if (inside(mouseX, mouseY, x, y, 18 + font.width(amount), 16)) told = stack;
            x += 26 + font.width(amount);
        }
        y += 20;
        int level = looked.levelFor(entry.upgrades());
        if (shown.level() < level) y = lines(graphics, Tr.s("screen.dynamicvillages.golem_workshop.needs_level", "Needs a Golem Sculptor of level %s.", level), y, DENIED);
        else if (shown.project().upgrade() >= 0) y = lines(graphics, Tr.s("screen.dynamicvillages.golem_workshop.busy", "They work on another upgrade now."), y, GOLD);
        else if (looked == GolemUpgrade.COLOSSUS && entry.again()) y = lines(graphics, Tr.s("screen.dynamicvillages.golem_workshop.ceremony_again", "It was one before it fell. Only the ceremony is needed again."), y, MUTED);
        else if (looked == GolemUpgrade.COLOSSUS) y = lines(graphics, Tr.s("screen.dynamicvillages.golem_workshop.days_colossus", "Takes %s days, then everybody meets outdoors for the ceremony.", looked.sittings()), y, MUTED);
        else y = lines(graphics, Tr.s("screen.dynamicvillages.golem_workshop.days", "Takes %s days, a part of the goods each day.", looked.sittings()), y, MUTED);
        if (told != null) graphics.renderTooltip(font, told.getHoverName(), mouseX, mouseY);
    }

    private String progress() {
        GolemWorkshopPayloads.Project project = shown.project();
        boolean ceremony = looked == GolemUpgrade.COLOSSUS && project.sittings() >= looked.sittings();
        String done = ceremony ? Tr.s("screen.dynamicvillages.golem_workshop.ceremony_left", "The work is done, the ceremony is left.") + " " : Tr.s("screen.dynamicvillages.golem_workshop.progress", "%s of %s days done.", project.sittings(), looked.sittings()) + " ";
        if (project.workingNow()) return done + Tr.s("screen.dynamicvillages.golem_workshop.working", "They are at it right now.");
        GolemWorkshopPayloads.Means means = shown.means().get(looked.ordinal());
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

    private boolean isAgain(java.util.UUID golem) {
        for (Entry one : shown.golems()) if (one.id().equals(golem)) return one.again();
        return false;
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

    private boolean clickUpgrades(Entry entry, double mouseX, double mouseY) {
        if (overBack(mouseX, mouseY)) {
            upgrading = false;
            rebuildWidgets();
            return true;
        }
        if (overRight(mouseX, mouseY)) {
            if (isWorkedOn(entry, looked) && shown.mayChange()) {
                if (sure || shown.project().sittings() == 0) ask(Wish.STOP_UPGRADE, "");
                sure = !sure && shown.project().sittings() > 0;
            } else if (canBegin(entry, looked)) ask(Wish.UPGRADE, looked.name());
            return true;
        }
        GolemUpgrade over = overUpgrade(mouseX, mouseY);
        if (over == null) return false;
        looked = over;
        sure = false;
        return true;
    }

    private static String nameOf(Entry entry) {
        if (!entry.name().isEmpty()) return entry.name();
        if (entry.state() == State.NEXT) return Tr.s("screen.dynamicvillages.golem_workshop.next", "Next golem");
        if (isSnow(entry)) return entry.state() == State.STATUE ? Tr.s("screen.dynamicvillages.golem_workshop.snow_statue", "Snow golem statue")
                : Tr.s("screen.dynamicvillages.golem_workshop.snow_golem", "Snow Golem");
        if (isCopper(entry)) return entry.state() == State.STATUE ? Tr.s("screen.dynamicvillages.golem_workshop.copper_statue", "Copper golem statue")
                : Tr.s("screen.dynamicvillages.golem_workshop.copper_golem", "Copper Golem");
        return entry.state() == State.STATUE ? Tr.s("screen.dynamicvillages.golem_workshop.statue", "Golem statue")
                : Tr.s("screen.dynamicvillages.golem_workshop.golem", "Iron Golem");
    }

    private static boolean isSnow(Entry entry) { return entry.kind() == GolemKind.SNOW.ordinal(); }

    private static boolean isCopper(Entry entry) { return entry.kind() == GolemKind.COPPER.ordinal(); }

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

    private boolean full(Entry entry) { return shown.limit() > 0 && (isCopper(entry) ? shown.copper() : isSnow(entry) ? shown.snow() : shown.living()) >= shown.limit(); }

    private static String stateOf(Entry entry, boolean full) {
        return switch (entry.state()) {
            case NEXT -> "";
            case CORE -> Tr.s("screen.dynamicvillages.golem_workshop.fell", "It fell. It can be put together again.");
            case FAR -> Tr.s("screen.dynamicvillages.golem_workshop.far", "It is far away.");
            case STATUE -> full ? Tr.s("screen.dynamicvillages.golem_workshop.full", "It waits. The Sculptor can't look after more golems yet.")
                    : entry.waitsHelp() ? Tr.s("screen.dynamicvillages.golem_workshop.waits_help", "Done! It waits for the %s to help.", nameOf(GolemHelper.byNumber(entry.helper())))
                    : entry.carved() >= 100 ? Tr.s("screen.dynamicvillages.golem_workshop.waits", "Done! It waits for a Druid or a Mage.")
                    : Tr.s("screen.dynamicvillages.golem_workshop.carved", "Carved: %s%%", entry.carved());
            case ALIVE -> entry.homeward() ? Tr.s("screen.dynamicvillages.golem_workshop.homeward", "On its way to be mended.")
                    : Tr.s("screen.dynamicvillages.golem_workshop.health", "Health: %s of %s", Math.round(entry.health()), Math.round(entry.most()));
        };
    }

    /** Its life in a few lines, only what there is to tell. */
    private static List<Component> story(Entry entry, boolean full, boolean mends) {
        List<Component> out = new ArrayList<>();
        out.add(Component.literal(stateOf(entry, full)));
        if (entry.madeAgo() >= 0) {
            out.add(entry.madeAgo() == 0 ? Tr.c("screen.dynamicvillages.golem_workshop.made_today", "Woke up today.")
                    : entry.madeAgo() == 1 ? Tr.c("screen.dynamicvillages.golem_workshop.made_yesterday", "Woke up yesterday.")
                    : Tr.c("screen.dynamicvillages.golem_workshop.made_ago", "Woke up %s days ago.", entry.madeAgo()));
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
        for (GolemUpgrade one : GolemUpgrade.of(entry.upgrades())) out.add(Component.literal(nameOf(one) + ". " + whatFrom(one)));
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

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // No blur: the workshop stays in sight.
    }

    // =========================================================================
    // Clicks and keys
    // =========================================================================

    private boolean canCall(Entry entry) {
        return shown.mayChange() && entry.state() == State.ALIVE && shown.mends() && entry.health() < entry.most() && entry.green() < 8;      // a statue does not come
    }

    private boolean overCall(double mouseX, double mouseY) {
        return inside(mouseX, mouseY, pageX(), buttonY(), BUTTON_W, BUTTON_H);
    }

    /** The button under the list, there when the Mayor opened this window. */
    private boolean overMayor(double mouseX, double mouseY) {
        return shown.mayor() >= 0 && inside(mouseX, mouseY, left() + PAD, buttonY(), LIST_W, BUTTON_H);
    }

    private void backToMayor() {
        keepName();
        MayorStatsScreen.returnToBuilding(shown.mayor(), shown.frame());
        PacketDistributor.sendToServer(new MayorBuildingPayloads.BackToMayor(shown.mayor()));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (overMayor(mouseX, mouseY)) {
                backToMayor();
                return true;
            }
            Entry entry = entry();
            if (entry != null && upgrading && clickUpgrades(entry, mouseX, mouseY)) return true;
            if (entry != null && !upgrading && entry.woken() && overRight(mouseX, mouseY)) {
                keepName();
                upgrading = true;
                sure = false;
                if (shown.project().golem().equals(entry.id()) && shown.project().upgrade() >= 0) looked = GolemUpgrade.byNumber(shown.project().upgrade());
                rebuildWidgets();
                return true;
            }
            if (entry != null && !upgrading && canCall(entry) && !entry.homeward() && overCall(mouseX, mouseY)) {
                ask(Wish.CALL_HOME, "");
                return true;
            }
            GolemHelper picked = entry != null && canPick(entry) && shown.mayChange() ? overHelper(mouseX, mouseY) : null;
            if (picked != null) {
                if (livesHere(picked) && picked.ordinal() != entry.helper()) ask(Wish.HELPER, picked.name());
                return true;
            }
            int x = left() + PAD;
            for (int row = 0; row < ROWS && row + scroll < shown.golems().size(); row++) {
                if (!inside(mouseX, mouseY, x, top() + LIST_TOP - 2 + row * (ROW_H + 2), LIST_W, ROW_H)) continue;
                keepName();
                choose(shown.golems().get(row + scroll));
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double sideways, double by) {
        scroll = Math.max(0, Math.min(shown.golems().size() - ROWS, scroll - (int) Math.signum(by)));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (name != null && name.isFocused() && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            keepName();
            setFocused(null);
            return true;
        }
        if ((name == null || !name.isFocused()) && minecraft.options.keyInventory.matches(key, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        keepName();
        super.onClose();
    }
}
