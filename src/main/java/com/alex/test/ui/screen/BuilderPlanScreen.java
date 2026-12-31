package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.network.BuilderPlanPayloads;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.alex.test.ui.screen.StorageUi.ACCENT;
import static com.alex.test.ui.screen.StorageUi.GOLD;
import static com.alex.test.ui.screen.StorageUi.MUTED;
import static com.alex.test.ui.screen.StorageUi.OUTER;
import static com.alex.test.ui.screen.StorageUi.PANEL;
import static com.alex.test.ui.screen.StorageUi.PANEL_BORDER;
import static com.alex.test.ui.screen.StorageUi.TEXT;
import static com.alex.test.ui.screen.StorageUi.inside;

/**
 * "Put Cottage here?": the small box a Builder's plan opens on sneak + right click.
 * Build it orders the blueprint here (the server ends the plan, or with "Place another" ticked the
 * house follows the look again); To desk puts the plan away
 * and opens the Builder's desk with the ghost at this spot; Move goes back to placing.
 * In survival, with some of the blocks in the inventory, a "Give my blocks" tick box hands
 * them to the Builder with the order. The game keeps running behind it.
 */
final class BuilderPlanScreen extends Screen {
    /** The box grows by {@link #GIVE_H} while the carried line and tick box show. */
    private static final int W = 240, H = 152, GIVE_H = 28, BUTTON_H = 20, GAP = 6;
    private enum Button { BUILD, DESK, MOVE }

    private static String label(Button button) {
        return switch (button) {
            case BUILD -> Tr.s("screen.dynamicvillages.builder_desk.plan_build", "Build it");
            case DESK -> Tr.s("screen.dynamicvillages.builder_desk.plan_desk", "To desk");
            case MOVE -> Tr.s("screen.dynamicvillages.builder_desk.plan_move", "Move");
        };
    }

    static String giveLabel() { return Tr.s("screen.dynamicvillages.builder_desk.give_mine", "Give my blocks"); }

    private static String anotherLabel() { return Tr.s("screen.dynamicvillages.builder_desk.another", "Place another"); }

    private final PlanWorldGhost ghost;
    @javax.annotation.Nullable private BuildOrderClient.Stock stock;
    /** Storage was asked, with so many blocks going under the building; -1 not yet. */
    private int askedBelow = -1;
    /** "Give my blocks" is ticked; starts off. */
    private boolean give;

    BuilderPlanScreen(PlanWorldGhost ghost) {
        super(Component.literal(Tr.s("screen.dynamicvillages.builder_desk.plan_title", "Builder's plan")));
        this.ghost = ghost;
        ask();
    }

    @Override
    public void tick() {
        ask();
    }

    /** Asks what storage has, once the ground under it is known, and again if that changes. */
    private void ask() {
        var materials = ghost.carried().materials();
        if (materials == null || materials.total() <= 0 || ghost.ground().busy()) return;
        int below = ghost.ground().below();
        if (below == askedBelow) return;
        askedBelow = below;
        BuildOrderClient.stock(ghost.carried().villagerId(), materials, below, answer -> stock = answer);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Blocks of the blueprint in the player's inventory. */
    private int carry() {
        return BuildOrderClient.youCarry(ghost.carried().materials(), stock);
    }

    private record Row(FormattedCharSequence text, int color) {}

    /** What has to be cleared away there, and what goes under it on a slope; each over two rows when it is long. */
    private List<Row> groundRows() {
        GroundScan ground = ghost.ground();
        List<Row> rows = new ArrayList<>();
        addRows(rows, ground.line(), ground.busy() ? MUTED : ground.any() ? GOLD : ACCENT);
        if (ground.below() > 0) {
            addRows(rows, ground.below() == 1 ? Tr.s("screen.dynamicvillages.builder_desk.goes_under_one", "1 block has to go under it, down to the ground")
                    : Tr.s("screen.dynamicvillages.builder_desk.goes_under", "%s blocks go under it, down to the ground", BuilderWords.n(ground.below())), TEXT);
        }
        if (ground.openLine() != null) addRows(rows, ground.openLine(), GOLD);
        return rows;
    }

    private void addRows(List<Row> rows, String text, int color) {
        font.split(Component.literal(text), W - 16).stream().limit(2).forEach(row -> rows.add(new Row(row, color)));
    }

    private int h() { return (carry() > 0 ? H + GIVE_H : H) + (groundRows().size() - 1) * 10; }
    private int left() { return (width - W) / 2; }
    private int top() { return (height - h()) / 2; }
    private int buttonY() { return top() + h() - 8 - BUTTON_H; }
    private int buttonW(Button button) { return font.width(label(button)) + 16; }
    private int tickX() { return left() + (W - StorageUi.tickBoxWidth(font, giveLabel())) / 2; }
    private int tickY() { return top() + 82 + (groundRows().size() - 1) * 10; }

    private boolean overTick(double mouseX, double mouseY) {
        return carry() > 0 && inside(mouseX, mouseY, tickX(), tickY(), StorageUi.tickBoxWidth(font, giveLabel()), 10);
    }

    // Over the buttons: the "Place another" tick box, and beside it how many orders the village has.
    private int anotherY() { return buttonY() - 15; }
    private int anotherX() {
        String orders = BuilderPlanClient.ordersLine();
        int beside = orders.isEmpty() ? 0 : 10 + font.width(orders);
        return left() + (W - StorageUi.tickBoxWidth(font, anotherLabel()) - beside) / 2;
    }

    private boolean overAnother(double mouseX, double mouseY) {
        return inside(mouseX, mouseY, anotherX(), anotherY(), StorageUi.tickBoxWidth(font, anotherLabel()), 10);
    }

    private int buttonX(Button button) {
        int total = buttonW(Button.BUILD) + buttonW(Button.DESK) + buttonW(Button.MOVE) + 2 * GAP;
        int x = left() + (W - total) / 2;
        if (button == Button.BUILD) return x;
        x += buttonW(Button.BUILD) + GAP;
        if (button == Button.DESK) return x;
        return x + buttonW(Button.DESK) + GAP;
    }

    private boolean canBuild() {
        return ghost.valid() && !BuildOrderClient.busy() && BuilderPlanClient.full() == null;
    }

    private void order() {
        onClose();
        BuilderPlanClient.order(give && carry() > 0, ghost.another);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int x = left(), y = top(), h = h();
        graphics.fill(x - 1, y - 1, x + W + 1, y + h + 1, OUTER);
        graphics.fill(x, y, x + W, y + h, PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + W - 1, y + h - 1, PANEL);
        graphics.drawCenteredString(font, StorageUi.trim(font, Tr.s("screen.dynamicvillages.builder_desk.put_here", "Put %s here?", ghost.name()), W - 16),
                x + W / 2, y + 8, TEXT);
        BlueprintGhost.Shape shape = ghost.shape();
        String facing = BuilderWords.faces(ghost.facing(), ghost.mirror() != net.minecraft.world.level.block.Mirror.NONE);
        if (shape != null) facing += " · " + shape.sizeX() + "×" + shape.sizeY() + "×" + shape.sizeZ();
        graphics.drawCenteredString(font, StorageUi.trim(font, facing, W - 16), x + W / 2, y + 22, MUTED);
        int groundY = y + 34;
        for (Row row : groundRows()) {
            graphics.drawCenteredString(font, row.text(), x + W / 2, groundY, row.color());
            groundY += 10;
        }
        // Everything below moves down with every row more.
        y += groundY - (y + 44);
        var materials = ghost.carried().materials();
        String total = materials == null ? "" : BuilderWords.n(materials.total() + ghost.ground().below());
        String cost = materials == null ? Tr.s("screen.dynamicvillages.builder_desk.counting", "Counting the blocks...")
                : stock == null ? Tr.s("screen.dynamicvillages.builder_desk.cost_checking", "Needs %s blocks, checking storage...", total)
                : stock.enough() ? Tr.s("screen.dynamicvillages.builder_desk.cost_all", "Needs %s blocks, storage has them all", total)
                : Tr.s("screen.dynamicvillages.builder_desk.cost_some", "Needs %s blocks, storage has %s", total, BuilderWords.n(stock.have()));
        int costColor = stock != null && stock.covered() ? ACCENT : stock != null ? GOLD : TEXT;
        graphics.drawCenteredString(font, StorageUi.trim(font, cost, W - 16), x + W / 2, y + 48, costColor);
        String missing = stock == null || stock.enough() ? null
                : stock.covered() ? Tr.s("screen.dynamicvillages.builder_desk.makes_rest", "The Builder can make the rest") : stock.missingLine();
        if (missing != null) {
            graphics.drawCenteredString(font, StorageUi.trim(font, missing, W - 16), x + W / 2, y + 58,
                    stock.covered() ? ACCENT : GOLD);
        }
        int carry = carry();
        int ly = y + 70;
        String help = Tr.s("screen.dynamicvillages.builder_desk.plan_help", "The Builder takes the blocks from the village storage. If some are missing, it waits until you bring them.");
        if (carry > 0) {
            graphics.drawCenteredString(font, Tr.s("screen.dynamicvillages.builder_desk.carry_of_them", "You carry %s of them", BuilderWords.n(carry)), x + W / 2,
                    y + 70, TEXT);
            StorageUi.tickBox(graphics, font, tickX(), tickY(), giveLabel(), give, overTick(mouseX, mouseY));
            help = Tr.s("screen.dynamicvillages.builder_desk.plan_help_give", "The Builder uses the village's blocks from storage. Tick Give my blocks to hand it yours too; they stay yours.");
            ly = y + 98;
        }
        String full = BuilderPlanClient.full();
        for (FormattedCharSequence part : font.split(Component.literal(full != null ? full : help), W - 20)) {
            if (ly > anotherY() - 10) break;
            graphics.drawCenteredString(font, part, x + W / 2, ly, full != null ? StorageUi.DENIED : MUTED);
            ly += 10;
        }
        StorageUi.tickBox(graphics, font, anotherX(), anotherY(), anotherLabel(), ghost.another, overAnother(mouseX, mouseY));
        graphics.drawString(font, BuilderPlanClient.ordersLine(), anotherX() + StorageUi.tickBoxWidth(font, anotherLabel()) + 10,
                anotherY() + 1, MUTED, false);
        for (Button button : Button.values()) {
            int bx = buttonX(button);
            StorageUi.button(graphics, font, bx, buttonY(), buttonW(button), BUTTON_H, label(button),
                    inside(mouseX, mouseY, bx, buttonY(), buttonW(button), BUTTON_H), button != Button.BUILD || canBuild());
        }
        if (overTick(mouseX, mouseY)) graphics.renderComponentTooltip(font, giveTooltip(), mouseX, mouseY);
        if (overAnother(mouseX, mouseY)) {
            graphics.renderComponentTooltip(font, BuilderWords.tip(anotherLabel(), Tr.s("screen.dynamicvillages.builder_desk.another_tip",
                    "The plan stays in your hand after this\norder: the same building again, turned\nthe same way. Good for a row of houses.")), mouseX, mouseY);
        }
    }

    /** The "Give my blocks" tick box's tooltip (the desk's Build tab shows it too). */
    static List<Component> giveTooltip() {
        return BuilderWords.tip(giveLabel(),
                Tr.s("screen.dynamicvillages.builder_desk.give_mine_tip", "Also hands the Builder the blocks this\norder needs from your inventory, and wood\nor blocks it can make the others from.\nThey stay yours. Take them back on its desk."));
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // No blur: the ghost behind the box stays in sight.
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return super.mouseClicked(mouseX, mouseY, button);
        if (overTick(mouseX, mouseY)) {
            give = !give;
            return true;
        }
        if (overAnother(mouseX, mouseY)) {
            ghost.another = !ghost.another;
            return true;
        }
        if (inside(mouseX, mouseY, buttonX(Button.BUILD), buttonY(), buttonW(Button.BUILD), BUTTON_H)) {
            if (!canBuild()) return true;
            order();
            return true;
        }
        if (inside(mouseX, mouseY, buttonX(Button.DESK), buttonY(), buttonW(Button.DESK), BUTTON_H)) {
            onClose();
            BuilderPlanClient.act(BuilderPlanPayloads.CONFIRM);
            return true;
        }
        if (inside(mouseX, mouseY, buttonX(Button.MOVE), buttonY(), buttonW(Button.MOVE), BUTTON_H)) {
            onClose();
            ghost.togglePin();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && canBuild()) {
            order();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
