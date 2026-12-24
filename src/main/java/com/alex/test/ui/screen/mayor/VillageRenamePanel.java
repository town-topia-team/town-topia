package com.alex.test.ui.screen.mayor;

import com.alex.test.Tr;
import com.alex.test.client.ClientVillageNames;
import com.alex.test.client.VillageOverviewParts;
import com.alex.test.network.VillageNamePayloads;
import com.alex.test.ui.MayorStatsMenu;
import com.alex.test.village.names.VillageNames;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

import static com.alex.test.ui.screen.mayor.MayorLook.*;
import com.alex.test.client.gui.LegacyGui;
import com.alex.test.util.Legacy;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * Customise (the Overview's button, or Village rules > Name): the whole window, as the Wiki view, while open. A box
 * for the new name, Save, "Reset to first name" (when it has a name of its own) and Cancel; under them, any sections
 * other mods add ({@link VillageOverviewParts.CustomiseSection}: a name style, a motto). The server checks the name and answers
 * ({@code MayorStatsMenu.applyRenameReply}): done closes the panel, a refusal shows why in red.
 * Only the owner or an operator can open it ({@link #mayRename}).
 */
final class VillageRenamePanel {

    private static final int TITLE_Y = 10;
    private static final int NOW_Y = 34;
    private static final int BOX_Y = 56;
    private static final int BOX_H = 18;
    private static final int HINT_Y = BOX_Y + BOX_H + 6;
    private static final int BUTTONS_Y = HINT_Y + 30;
    private static final int BUTTON_H = 20;
    private static final int BUTTON_GAP = 6;
    private static final int ANSWER_Y = BUTTONS_Y + BUTTON_H + 10;
    /** Other mods' sections start here, under two lines of answer. */
    private static final int SECTIONS_Y = ANSWER_Y + 24;
    private static final int SECTION_GAP = 6;

    private final MayorStatsMenu menu;
    private final Font font;
    private EditBox box;
    private boolean open;
    private boolean waiting;
    /** {@code menu.renameReplies()} when Save was clicked: a higher count is the answer to it. */
    private int sentAt;
    private Component answer = Component.empty();
    private boolean answerOk;

    VillageRenamePanel(MayorStatsMenu menu, Font font) {
        this.menu = menu;
        this.font = font;
    }

    /** Owner, or an operator; the server checks again. */
    static boolean mayRename(MayorStatsMenu menu) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return false;
        if (Legacy.hasPermission(player, 2)) return true;
        com.alex.test.village.claims.LandView land = menu.land();
        return land != null && land.ownerId() != null && land.ownerId().equals(player.getUUID());
    }

    /** Made by the screen in its init (a window resize makes it again), placed when drawn. */
    EditBox makeBox(int x, int y, int width) {
        EditBox made = new EditBox(font, x, y, width, BOX_H,
                Tr.c("screen.dynamicvillages.mayor.name.box", "Village name"));
        made.setMaxLength(VillageNames.MAX_LENGTH);
        made.setHint(Tr.c("screen.dynamicvillages.mayor.name.hint", "Type the village's new name..."));
        if (box != null) made.setValue(box.getValue());
        made.visible = open;
        box = made;
        return made;
    }

    boolean isOpen() {
        return open;
    }

    void open() {
        for (VillageOverviewParts.CustomiseSection section : VillageOverviewParts.customiseSections()) {
            try {
                section.opened(menu.villageId());
            } catch (RuntimeException | LinkageError ignored) {
                // a broken add-on must not stop the name being changed
            }
        }
        open = true;
        waiting = false;
        answer = Component.empty();
        if (box != null) {
            box.setValue(ClientVillageNames.customName(menu.villageId()));
            box.visible = true;
            box.setFocused(true);
        }
    }

    void close() {
        if (open) {
            for (VillageOverviewParts.CustomiseSection section : VillageOverviewParts.customiseSections()) {
                try {
                    section.closed();
                } catch (RuntimeException | LinkageError ignored) {
                    // as above
                }
            }
        }
        open = false;
        waiting = false;
        if (box != null) {
            box.visible = false;
            box.setFocused(false);
        }
    }

    EditBox box() {
        return box;
    }

    void render(GuiGraphicsExtractor graphics, int x, int y, int windowW, int frameHeight, int mouseX, int mouseY) {
        if (waiting && menu.renameReplies() > sentAt) {
            waiting = false;
            if (menu.renameDone()) {
                close();
                return;
            }
            answer = menu.renameMessage();
            answerOk = false;
        }
        lastWindowW = windowW;
        graphics.fill(x - 2, y - 2, x + windowW + 2, y + frameHeight + 2, OUTER);
        graphics.fill(x, y, x + windowW, y + frameHeight, PANEL);
        int left = x + CONTENT_X + 6;
        int width = windowW - (CONTENT_X + 6) * 2;
        graphics.fakeItem(new ItemStack(Items.NAME_TAG), left, y + TITLE_Y - 4);
        LegacyGui.text(graphics, font, Tr.s("screen.dynamicvillages.mayor.name.title", "Customise the village"),
                left + 22, y + TITLE_Y, GOLD, false);

        Component now = ClientVillageNames.title(menu.villageId());
        String nowText = now == null ? "" : now.getString();
        LegacyGui.text(graphics, font, trim(Tr.s("screen.dynamicvillages.mayor.name.now", "Now called: %s", nowText), width),
                left, y + NOW_Y, MUTED, false);

        if (box != null) {
            box.setX(left);
            box.setY(y + BOX_Y);
            box.setWidth(width);
            box.visible = true;
        }
        List<FormattedCharSequence> hint = font.split(Component.literal(Tr.s("screen.dynamicvillages.mayor.name.rules",
                "Up to %s letters, numbers and spaces. No other village may have it.", VillageNames.MAX_LENGTH)), width);
        int lineY = y + HINT_Y;
        for (FormattedCharSequence line : hint) {
            LegacyGui.text(graphics, font, line, left, lineY, DIM, false);
            lineY += 10;
        }

        boolean custom = ClientVillageNames.hasCustomName(menu.villageId());
        drawButton(graphics, saveX(left), y + BUTTONS_Y, saveW(), saveLabel(), !waiting, true, mouseX, mouseY);
        if (custom) drawButton(graphics, resetX(left), y + BUTTONS_Y, resetW(), resetLabel(), !waiting, false, mouseX, mouseY);
        drawButton(graphics, cancelX(left, custom), y + BUTTONS_Y, cancelW(), cancelLabel(), true, false, mouseX, mouseY);

        int sectionY = y + SECTIONS_Y;
        for (VillageOverviewParts.CustomiseSection section : VillageOverviewParts.customiseSections()) {
            try {
                section.render(graphics, menu.villageId(), left, sectionY, width, mouseX, mouseY);
                sectionY += section.height(menu.villageId(), width) + SECTION_GAP;
            } catch (RuntimeException | LinkageError ignored) {
                // skipped this frame
            }
        }

        if (waiting) {
            LegacyGui.text(graphics, font, Tr.s("screen.dynamicvillages.mayor.name.waiting", "Asking the Mayor..."),
                    left, y + ANSWER_Y, MUTED, false);
        } else if (!answer.getString().isEmpty()) {
            int answerY = y + ANSWER_Y;
            for (FormattedCharSequence line : font.split(answer, width)) {
                LegacyGui.text(graphics, font, line, left, answerY, answerOk ? ACCENT : DENIED, false);
                answerY += 10;
            }
        }
    }

    /** True when the click was the panel's (every click inside the window is). */
    boolean mouseClicked(double mouseX, double mouseY, int x, int y) {
        int left = x + CONTENT_X + 6;
        boolean custom = ClientVillageNames.hasCustomName(menu.villageId());
        if (box != null && box.isMouseOver(mouseX, mouseY)) {
            box.setFocused(true);
            // The box wants the click as an event; Shift held still stretches the selection to the click.
            box.mouseClicked(LegacyGui.mouse(mouseX, mouseY, 0, LegacyGui.hasShiftDown() ? 1 : 0), false);
            return true;
        }
        if (!waiting && inside(mouseX, mouseY, saveX(left), y + BUTTONS_Y, saveW(), BUTTON_H)) {
            save();
            return true;
        }
        if (!waiting && custom && inside(mouseX, mouseY, resetX(left), y + BUTTONS_Y, resetW(), BUTTON_H)) {
            send("", true);
            return true;
        }
        if (inside(mouseX, mouseY, cancelX(left, custom), y + BUTTONS_Y, cancelW(), BUTTON_H)) {
            close();
            return true;
        }
        int width = windowW() - (CONTENT_X + 6) * 2;
        int sectionY = y + SECTIONS_Y;
        for (VillageOverviewParts.CustomiseSection section : VillageOverviewParts.customiseSections()) {
            try {
                if (section.mouseClicked(menu.villageId(), mouseX, mouseY, left, sectionY, width)) {
                    if (box != null) box.setFocused(false);
                    return true;
                }
                sectionY += section.height(menu.villageId(), width) + SECTION_GAP;
            } catch (RuntimeException | LinkageError ignored) {
                // skipped
            }
        }
        return true;
    }

    /** The window's width, as drawn last (clicks come between frames). */
    private int windowW() {
        return lastWindowW;
    }

    private int lastWindowW = NORMAL_WIDTH;

    /** Another mod's box has the keyboard: keys and letters go to it, not the name box. */
    boolean sectionHasKeys() {
        for (VillageOverviewParts.CustomiseSection section : VillageOverviewParts.customiseSections()) {
            try {
                if (section.wantsKeys()) return true;
            } catch (RuntimeException | LinkageError ignored) {
                // no
            }
        }
        return false;
    }

    boolean sectionKey(int keyCode, int scanCode, int modifiers) {
        for (VillageOverviewParts.CustomiseSection section : VillageOverviewParts.customiseSections()) {
            try {
                if (section.wantsKeys() && section.keyPressed(keyCode, scanCode, modifiers)) return true;
            } catch (RuntimeException | LinkageError ignored) {
                // no
            }
        }
        return false;
    }

    boolean sectionChar(char typed, int modifiers) {
        for (VillageOverviewParts.CustomiseSection section : VillageOverviewParts.customiseSections()) {
            try {
                if (section.wantsKeys() && section.charTyped(typed, modifiers)) return true;
            } catch (RuntimeException | LinkageError ignored) {
                // no
            }
        }
        return false;
    }

    /** Enter in the box: Save. */
    void save() {
        if (waiting || box == null) return;
        VillageNames.Checked checked = VillageNames.check(box.getValue());
        if (!checked.ok()) {
            // The same check the server makes, so the reason shows at once.
            answer = checked.error();
            answerOk = false;
            return;
        }
        send(checked.name(), false);
    }

    private void send(String name, boolean reset) {
        sentAt = menu.renameReplies();
        waiting = true;
        answer = Component.empty();
        ClientPacketDistributor.sendToServer(new VillageNamePayloads.Rename(menu.mayorId(), name, reset));
    }

    // Buttons, left to right: Save, Reset (only with a name), Cancel.

    private String saveLabel() {
        return Tr.s("screen.dynamicvillages.mayor.name.save", "Save");
    }

    private String resetLabel() {
        return Tr.s("screen.dynamicvillages.mayor.name.reset", "Reset to first name");
    }

    private String cancelLabel() {
        return Tr.s("screen.dynamicvillages.mayor.name.cancel", "Cancel");
    }

    private int saveW() {
        return Math.max(60, font.width(saveLabel()) + 16);
    }

    private int resetW() {
        return font.width(resetLabel()) + 16;
    }

    private int cancelW() {
        return Math.max(60, font.width(cancelLabel()) + 16);
    }

    private int saveX(int left) {
        return left;
    }

    private int resetX(int left) {
        return left + saveW() + BUTTON_GAP;
    }

    private int cancelX(int left, boolean custom) {
        return custom ? resetX(left) + resetW() + BUTTON_GAP : resetX(left);
    }

    private void drawButton(GuiGraphicsExtractor graphics, int x, int y, int width, String label, boolean enabled,
                            boolean main, int mouseX, int mouseY) {
        boolean hovered = enabled && inside(mouseX, mouseY, x, y, width, BUTTON_H);
        drawToggleButton(graphics, x, y, width, BUTTON_H, label, main, enabled, hovered);
    }

    /** The question line for the Village rules row, when this player may not rename. */
    static Component[] refusalTip(MayorStatsMenu menu) {
        String owner = ownerName(menu);
        return linesOf(owner.isEmpty()
                ? Tr.s("screen.dynamicvillages.mayor.name.op_only", "Only an operator can rename\na village nobody owns.")
                : Tr.s("screen.dynamicvillages.mayor.name.owner_only", "Only %s, the owner,\nor an operator can rename the village.", owner),
                ChatFormatting.GRAY);
    }

    private static String ownerName(MayorStatsMenu menu) {
        return MayorStatsScreen.ownerName(menu);
    }
}
