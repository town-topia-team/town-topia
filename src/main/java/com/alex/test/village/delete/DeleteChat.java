package com.alex.test.village.delete;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

/** Chat lines and click buttons of {@code /village delete}. */
final class DeleteChat {

    private DeleteChat() {}

    static int fail(CommandSourceStack source, String why) {
        source.sendFailure(Component.literal(why));
        return 0;
    }

    static void line(CommandSourceStack source, Component text) {
        source.sendSystemMessage(text);
    }

    static MutableComponent text(String text, ChatFormatting colour) {
        return Component.literal(text).withStyle(colour);
    }

    static String count(int n, String what) {
        return n + " " + what + (n == 1 ? "" : "s");
    }

    /** Puts {@code command} in the player's chat box; nothing happens until they send it. */
    static MutableComponent suggest(Component label, String command, Component hover) {
        return button(label, new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command), hover);
    }

    /** Runs {@code command} at once. */
    static MutableComponent run(Component label, String command, Component hover) {
        return button(label, new ClickEvent(ClickEvent.Action.RUN_COMMAND, command), hover);
    }

    private static MutableComponent button(Component label, ClickEvent click, Component hover) {
        return label.copy().withStyle(style -> style.withColor(ChatFormatting.AQUA).withUnderlined(true)
                .withClickEvent(click)
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, hover)));
    }
}
