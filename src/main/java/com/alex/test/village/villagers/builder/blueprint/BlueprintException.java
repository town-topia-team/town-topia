package com.alex.test.village.villagers.builder.blueprint;

import com.alex.test.Tr;
import net.minecraft.network.chat.Component;

/**
 * A blueprint file that could not be read or is not allowed. The text is a
 * short plain sentence the Builder's desk shows the player as it is, so it says
 * what is wrong with the file, never which Java call failed. {@link #getMessage}
 * is that sentence in the language of the game it was made in; what the server
 * says to a player goes out as {@link #text}.
 */
public class BlueprintException extends Exception {
    private final transient Component text;

    /** For the log only: a player never sees this one. */
    public BlueprintException(String technical) {
        this(Component.literal(technical));
    }

    public BlueprintException(Component text) {
        super(text.getString());
        this.text = text;
    }

    public BlueprintException(Component text, Throwable cause) {
        super(text.getString(), cause);
        this.text = text;
    }

    public Component text() {
        return text;
    }

    // Said by more than one of the file readers.

    static Component damaged() {
        return Tr.c("screen.dynamicvillages.blueprint.damaged", "This file is damaged, so it can't be read.");
    }

    static Component noBlocks() {
        return Tr.c("screen.dynamicvillages.blueprint.no_blocks", "This blueprint has no blocks in it.");
    }

    static Component tooOld() {
        return Tr.c("screen.dynamicvillages.blueprint.too_old", "This file is from before Minecraft 1.13, so it can't be read.");
    }
}
