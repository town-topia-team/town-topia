package com.alex.test.ui.screen;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.network.GolemRulePayload;
import com.alex.test.village.golem.CopperBlocks;
import com.alex.test.village.golem.GolemRule;
import com.alex.test.village.golem.GolemRuleSteps;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.lwjgl.glfw.GLFW;

import java.util.List;

import static com.alex.test.ui.screen.StorageUi.ACCENT;
import static com.alex.test.ui.screen.StorageUi.GOLD;
import static com.alex.test.ui.screen.StorageUi.MUTED;
import static com.alex.test.ui.screen.StorageUi.OUTER;
import static com.alex.test.ui.screen.StorageUi.PANEL;
import static com.alex.test.ui.screen.StorageUi.PANEL_BORDER;
import static com.alex.test.ui.screen.StorageUi.TEXT;
import static com.alex.test.ui.screen.StorageUi.inside;

/** Shown once, the first time a player's golem stays blocks in a village: those blocks, why, and what the village still needs, the next step lit up with how to do it. */
public final class GolemRuleScreen extends Screen {
    private static final int W = 264, PAD = 12, LINE = 10, GAP = 8, STEP = 20, STEP_GAP = 2, BUTTON_W = 70, BUTTON_H = 20;
    /** The frame with the blocks in it, and where the words of a step begin. */
    private static final int PIC_W = 50, PIC_H = 54, INDENT = 24;

    private final GolemRuleSteps steps;
    private final boolean inWorkshop;
    private final boolean invite;
    /** What the player just built. */
    private BlockState body = Blocks.IRON_BLOCK.defaultBlockState(), head = Blocks.CARVED_PUMPKIN.defaultBlockState();
    private List<FormattedCharSequence> heading = List.of(), why = List.of(), how = List.of(), last = List.of();
    private int tall;

    private GolemRuleScreen(GolemRulePayload payload) {
        super(Tr.c("screen.dynamicvillages.golem.rule.title", "A golem for %s", payload.village()));
        steps = payload.steps();
        inWorkshop = payload.inWorkshop();
        invite = payload.invite();
        look();
    }

    /** The golem's blocks nearest to the player; iron when none are found. */
    private void look() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) return;
        BlockPos here = minecraft.player.blockPosition();
        double nearest = Double.MAX_VALUE;
        for (BlockPos at : BlockPos.betweenClosed(here.offset(-7, -5, -7), here.offset(7, 7, 7))) {
            BlockState top = minecraft.level.getBlockState(at);
            if (!top.is(Blocks.CARVED_PUMPKIN) && !top.is(Blocks.JACK_O_LANTERN)) continue;
            BlockState under = minecraft.level.getBlockState(at.below());
            double far = at.distToCenterSqr(minecraft.player.getEyePosition());
            if (far >= nearest || !under.is(Blocks.IRON_BLOCK) && !under.is(Blocks.SNOW_BLOCK) && !CopperBlocks.isOne(under)) continue;
            nearest = far;
            body = under;
            head = top;
        }
    }

    /** With a window open already (a dispenser made the statue), the short line does instead of closing it. */
    public static void show(GolemRulePayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen == null) minecraft.setScreen(new GolemRuleScreen(payload));
        else minecraft.gui.setOverlayMessage(GolemRule.shortLine(payload.steps(), payload.inWorkshop(), payload.invite()), false);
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
        int room = W - 2 * PAD, beside = room - PIC_W - GAP;
        heading = font.split(title, beside);
        why = font.split(inWorkshop ? Tr.c("screen.dynamicvillages.golem.rule.why",
                "In a village a golem has to be woken by magic. Until then your blocks stay here as a statue.")
                : Tr.c("screen.dynamicvillages.golem.rule.why_workshop",
                "In a village golems are built in a Golem Workshop and woken by magic. Anywhere else your blocks are only blocks."), beside);
        Component next = switch (steps.next()) {
            case WORKSHOP -> invite ? Tr.c("screen.dynamicvillages.golem.rule.invite", "Invite Magda on the Village Board, and the Mayor sells a Golem Workshop.")
                    : Tr.c("screen.dynamicvillages.golem.rule.how_workshop", "Buy its token in the Mayor's Shop and hang it up by a yard with a stonecutter.");
            case SCULPTOR -> Tr.c("screen.dynamicvillages.golem.rule.how_sculptor", "Buy the token in the Mayor's Shop and give it to a villager without a job.");
            case CASTER -> Tr.c("screen.dynamicvillages.golem.rule.how_caster", "Buy a Druid Token in the Mayor's Shop. If there is none yet, invite Old Fennel on the Village Board.");
            case SKILL, NOTHING -> null;
        };
        how = next == null ? List.of() : font.split(next, room - INDENT - 6);
        Component end = !inWorkshop ? steps.workshop() ? Tr.c("screen.dynamicvillages.golem.rule.build_there", "Take the blocks and build it in your workshop.") : null
                : steps.next() == GolemRuleSteps.Next.SKILL
                ? Tr.c("screen.dynamicvillages.golem.rule.skill", "Your Golem Sculptor can't look after more golems yet. The more it works, the more it can.")
                : ready() ? Tr.c("screen.dynamicvillages.golem.rule.ready", "All done! Your Golem Sculptor will have it woken.") : null;
        last = end == null ? List.of() : font.split(end, room - 2);
        tall = PAD + topTall() + GAP + 3 * (STEP + STEP_GAP) + howTall() + (last.isEmpty() ? 0 : last.size() * LINE + GAP) + GAP - STEP_GAP + BUTTON_H + 10;
    }

    /** The picture, or the words beside it when those are longer. */
    private int topTall() { return Math.max(PIC_H, (heading.size() + why.size()) * LINE + 4); }
    private int howTall() { return how.isEmpty() ? 0 : how.size() * LINE + 3; }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int x = left(), y = top();
        graphics.fill(x - 1, y - 1, x + W + 1, y + tall + 1, OUTER);
        graphics.fill(x, y, x + W, y + tall, PANEL_BORDER);
        graphics.fill(x + 1, y + 1, x + W - 1, y + tall - 1, PANEL);
        y += PAD;
        WorkRoomLook.face(graphics, x + PAD, y, PIC_W, PIC_H);
        blocks(graphics, x + PAD + PIC_W / 2, y + PIC_H / 2);
        int text = x + PAD + PIC_W + GAP;
        lines(graphics, why, text, lines(graphics, heading, text, y, GOLD) + 4, MUTED);
        y += topTall() + GAP;
        GolemRuleSteps.Next next = steps.next();
        y = step(graphics, y, ModItems.GOLEM_WORKSHOP.get(), Tr.s("screen.dynamicvillages.golem.rule.workshop", "Build a Golem Workshop"), steps.workshop(), next == GolemRuleSteps.Next.WORKSHOP);
        y = step(graphics, y, ModItems.SCULPTOR_TOKEN.get(), Tr.s("screen.dynamicvillages.golem.rule.sculptor", "Hire a Golem Sculptor"), steps.sculptor(), next == GolemRuleSteps.Next.SCULPTOR);
        // Either will do, so they take turns, as in the recipe book.
        y = step(graphics, y, Util.getMillis() / 1500 % 2 == 0 ? ModItems.DRUID_TOKEN.get() : ModItems.MAGE_TOKEN.get(), Tr.s("screen.dynamicvillages.golem.rule.caster", "Have a Druid or a Mage"), steps.caster(), next == GolemRuleSteps.Next.CASTER);
        lines(graphics, last, x + PAD + 2, y + GAP - STEP_GAP, ready() ? ACCENT : TEXT);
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

    /** One step with its token; the lit one has how to do it right below its name. */
    private int step(GuiGraphics graphics, int y, Item token, String label, boolean done, boolean lit) {
        int x = left() + PAD, room = W - 2 * PAD, high = STEP + (lit ? howTall() : 0);
        StorageUi.row(graphics, x, y, room, high, lit, false);
        graphics.renderFakeItem(new ItemStack(token), x + 4, y + 2);
        graphics.drawString(font, StorageUi.trim(font, label, room - INDENT - 20), x + INDENT, y + 6, lit ? TEXT : MUTED, false);
        StorageUi.tickBox(graphics, font, x + room - 15, y + 5, "", done, false);
        if (lit) lines(graphics, how, x + INDENT, y + STEP - 1, TEXT);
        return y + high + STEP_GAP;
    }

    /** The golem's blocks as they stand, seen from the front and a little from the side; x, y is the middle of the picture. */
    private void blocks(GuiGraphics graphics, int x, int y) {
        boolean iron = body.is(Blocks.IRON_BLOCK);
        int high = iron || body.is(Blocks.SNOW_BLOCK) ? 3 : 2;
        float size = high == 3 ? 13 : 17;
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 100);
        pose.scale(size, -size, size);
        pose.mulPose(Axis.XP.rotationDegrees(18));
        pose.mulPose(Axis.YP.rotationDegrees(-25));
        pose.translate(-0.5F, -high / 2F, -0.5F);
        block(graphics, body, 0, 0);
        if (high == 3) block(graphics, body, 0, 1);
        if (iron) {
            block(graphics, body, -1, 1);
            block(graphics, body, 1, 1);
        }
        block(graphics, head.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.SOUTH), 0, high - 1);
        graphics.flush();
        pose.popPose();
    }

    private static void block(GuiGraphics graphics, BlockState state, int x, int y) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(state, graphics.pose(), graphics.bufferSource(),
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ModelData.EMPTY, null);
        graphics.pose().popPose();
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
