package com.alex.test.client;

import com.alex.test.ModItems;
import com.alex.test.Tr;
import com.alex.test.network.MayorBookPayloads;
import com.alex.test.town.MayorBook;
import com.alex.test.ui.screen.GuideBookScreen;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** The Mayor's Book on the player's own game: its key, the small mark on its icon, and its guide-only window. */
public final class MayorBookClient {

    /** Not B: that is "new waypoint" in Xaero's Minimap and JourneyMap, and one press would open both windows. */
    private static final KeyMapping OPEN = new KeyMapping("key.dynamicvillages.mayors_book", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_I, "key.categories.dynamicvillages");

    /** The mark's size, its dark edge included. */
    private static final int MARK_SIZE = 6;
    private static final int MARK_EDGE = 0xFF2A1D00;
    private static final int MARK_YELLOW = 0xFFFFD54A;
    private static final int MARK_SHINE = 0xFFFFF3B0;
    private static final int MARK_GREEN_EDGE = 0xFF0B2A10;
    private static final int MARK_GREEN = 0xFF5FD068;
    private static final int MARK_GREEN_SHINE = 0xFFC8F7C5;

    /** What the server last said; gone when leaving the world. */
    private static MayorBookPayloads.Mark mark = MayorBookPayloads.Mark.NONE;

    private MayorBookClient() {}

    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(OPEN);
    }

    /** The mark on the icon, wherever the game draws the book in a slot (hotbar, inventory, chest). */
    public static void registerMark(RegisterItemDecorationsEvent event) {
        event.register(ModItems.MAYORS_BOOK.get(), MayorBookClient::drawOnIcon);
    }

    public static void setMark(MayorBookPayloads.Mark now) {
        mark = now;
    }

    /** A problem in the village around the player that they have not seen: the Overview tab shows the mark too. */
    public static boolean hasProblem() {
        return mark.problem();
    }

    /** A first step was finished since they last read the list: the Guide tab shows the green mark too. */
    public static boolean hasStep() {
        return mark.step();
    }

    /** Whether this Mayor has a gift the player has not collected: {@link GiftMarkRenderer} hangs a mark above it. */
    public static boolean hasGift(net.minecraft.world.entity.Entity mayor) {
        return mark.giver() == mayor.getId();
    }

    /** One bead at a time: a problem comes before good news. */
    private static boolean drawOnIcon(GuiGraphics graphics, Font font, ItemStack stack, int x, int y) {
        if (!mark.problem() && !mark.step()) return false;
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 200.0F); // in front of the item, as vanilla does with the count
        drawMark(graphics, x + 16 - MARK_SIZE, y, !mark.problem());
        graphics.pose().popPose();
        return false;
    }

    /** A small bead with a dark edge, yellow or green; x and y are its top left corner. */
    public static void drawMark(GuiGraphics graphics, int x, int y, boolean green) {
        int end = MARK_SIZE;
        int edge = green ? MARK_GREEN_EDGE : MARK_EDGE;
        graphics.fill(x + 1, y, x + end - 1, y + end, edge);
        graphics.fill(x, y + 1, x + end, y + end - 1, edge);
        graphics.fill(x + 1, y + 1, x + end - 1, y + end - 1, green ? MARK_GREEN : MARK_YELLOW);
        graphics.fill(x + 1, y + 1, x + 3, y + 2, green ? MARK_GREEN_SHINE : MARK_SHINE);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft game = Minecraft.getInstance();
        while (OPEN.consumeClick()) {
            if (game.player != null && game.screen == null && MayorBook.carries(game.player)) {
                PacketDistributor.sendToServer(new MayorBookPayloads.Open());
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        mark = MayorBookPayloads.Mark.NONE;
    }

    /** The server cannot show a village here: the guide's pages, with the reason on top. */
    public static void openGuide(int reason) {
        Minecraft.getInstance().setScreen(new GuideBookScreen(switch (reason) {
            case MayorBookPayloads.MAYOR_AWAY -> Tr.s("guide.dynamicvillages.book.mayor_away",
                    "The Mayor is too far away. Go nearer to the Town Hall to see your village here.");
            case MayorBookPayloads.PAUSED -> Tr.s("guide.dynamicvillages.book.paused",
                    "Your village is paused. Hang its Town Hall token back in its frame, or talk to the Mayor.");
            case MayorBookPayloads.WAKING -> Tr.s("guide.dynamicvillages.book.waking",
                    "Your village is still waking up. Try again in a moment.");
            case MayorBookPayloads.HALL_BROKEN -> Tr.s("guide.dynamicvillages.book.hall_broken",
                    "Your Town Hall is not working. Check its walls, its door and its token.");
            default -> Tr.s("guide.dynamicvillages.book.outside",
                    "Open this book inside your village to see and manage it.");
        }));
    }
}
