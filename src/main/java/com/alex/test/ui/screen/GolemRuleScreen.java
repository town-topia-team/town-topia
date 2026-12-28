package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.network.GolemRulePayload;
import com.alex.test.village.golem.GolemRule;
import com.alex.test.village.golem.GolemRuleSteps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.List;

import static com.alex.test.ui.screen.StorageUi.ACCENT;
import static com.alex.test.ui.screen.StorageUi.MUTED;
import static com.alex.test.ui.screen.StorageUi.OUTER;
import static com.alex.test.ui.screen.StorageUi.PANEL;
import static com.alex.test.ui.screen.StorageUi.PANEL_BORDER;
import static com.alex.test.ui.screen.StorageUi.TEXT;
import static com.alex.test.ui.screen.StorageUi.inside;

/** Shown once, the first time a player's iron golem stays a statue in a village: why, and what the village still needs. */
public final class GolemRuleScreen extends Screen {
    private static final int W = 250, PAD = 12, LINE = 10, GAP = 8, STEP = 15, BUTTON_W = 70, BUTTON_H = 20;

    private final GolemRuleSteps steps;
    private final boolean inWorkshop;
    private List<FormattedCharSequence> heading = List.of(), why = List.of(), last = List.of();
    private int tall;

    private GolemRuleScreen(GolemRulePayload payload) {
        super(Tr.c("screen.dynamicvillages.golem.rule.title", "A golem for %s", payload.village()));
        steps = payload.steps();
        inWorkshop = payload.inWorkshop();
    }

    /** With a window open already (a dispenser made the statue), the short line does instead of closing it. */
    public static void show(GolemRulePayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen == null) minecraft.setScreen(new GolemRuleScreen(payload));
        else minecraft.gui.setOverlayMessage(GolemRule.shortLine(payload.steps(), payload.inWorkshop()), false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private boolean ready() { return inWorkshop && steps.next() == GolemRuleSteps.Next.NOTHING; }
    private int left() { return (width - W) / 2; }
    private int top() { return (height - tall) / 2; }
    private int buttonX() { return left() + (W - BUTTON_W) / 2; }
    private int buttonY() { return top() + tall - 10 - BUTTON_H; }

    @Override
    protected void init() {
        int room = W - 2 * PAD;
        heading = font.split(title, room);
        why = font.split(inWorkshop ? Tr.c("screen.dynamicvillages.golem.rule.why",
                "In a village a golem has to be woken by magic. Until then your blocks stay here as a statue.")
                : Tr.c("screen.dynamicvillages.golem.rule.why_workshop",
                "In a village golems are built in a Golem Workshop and woken by magic. Anywhere else your blocks are only blocks."), room);
        last = font.split(ready()
                ? Tr.c("screen.dynamicvillages.golem.rule.ready", "All done! Your Golem Sculptor will have it woken.")
                : !inWorkshop && steps.workshop()
                ? Tr.c("screen.dynamicvillages.golem.rule.build_there", "Take the blocks and build it in your Golem Workshop.")
                : steps.next() == GolemRuleSteps.Next.SKILL
                ? Tr.c("screen.dynamicvillages.golem.rule.skill", "Your Golem Sculptor can't look after more golems yet. The more it works, the more it can.")
                : Tr.c("screen.dynamicvillages.golem.rule.waiting", "The Mayor's Shop has what you need."), room);
        tall = PAD + heading.size() * LINE + GAP + why.size() * LINE + GAP + 3 * STEP + GAP / 2 + last.size() * LINE
                + GAP + BUTTON_H + 10;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int x = left(), y = top();
        graphics.fill(x - 1, y - 1, x + W + 1, y + tall + 1, OUTER);
        graphics.fill(x, y, x + W, y + tall, PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + W - 1, y + tall - 1, PANEL);
        y += PAD;
        for (FormattedCharSequence line : heading) {
            graphics.drawCenteredString(font, line, x + W / 2, y, TEXT);
            y += LINE;
        }
        y += GAP;
        y = lines(graphics, why, x + PAD, y, MUTED) + GAP;
        y = step(graphics, y, Tr.s("screen.dynamicvillages.golem.rule.workshop", "Build a Golem Workshop"), steps.workshop());
        y = step(graphics, y, Tr.s("screen.dynamicvillages.golem.rule.sculptor", "Hire a Golem Sculptor"), steps.sculptor());
        y = step(graphics, y, Tr.s("screen.dynamicvillages.golem.rule.caster", "Have a Druid or a Mage"), steps.caster());
        lines(graphics, last, x + PAD, y + GAP / 2, ready() ? ACCENT : MUTED);
        StorageUi.button(graphics, font, buttonX(), buttonY(), BUTTON_W, BUTTON_H,
                Tr.s("screen.dynamicvillages.golem.rule.ok", "Got it"), overButton(mouseX, mouseY), true);
    }

    private int lines(GuiGraphics graphics, List<FormattedCharSequence> text, int x, int y, int colour) {
        for (FormattedCharSequence line : text) {
            graphics.drawString(font, line, x, y, colour, false);
            y += LINE;
        }
        return y;
    }

    private int step(GuiGraphics graphics, int y, String label, boolean done) {
        StorageUi.tickBox(graphics, font, left() + PAD, y, label, done, false);
        return y + STEP;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // No blur: the statue stays in sight.
    }

    private boolean overButton(double mouseX, double mouseY) {
        return inside(mouseX, mouseY, buttonX(), buttonY(), BUTTON_W, BUTTON_H);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && overButton(mouseX, mouseY)) {
            onClose();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
