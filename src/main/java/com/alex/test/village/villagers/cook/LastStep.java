package com.alex.test.village.villagers.cook;

/**
 * The last step onto the tile a cook works from. A route never ends on a tile somebody stands on,
 * so when the cook before him had not left yet as he set off, his walk ends beside it. Once the
 * tile is free he asks for the walk again; he used to stand there with the station taken until the
 * walk gave up (10 s), and then left everything he had planned for it. No Minecraft types.
 */
public final class LastStep {

    /** Times a walk is asked for again. After that the walk's own time limit decides, as before. */
    static final int TRIES = 3;

    private int asked;

    /** He sets off for a station. */
    public void setOff() {
        asked = 0;
    }

    /** Every tick he is not there yet. {@code walkOver}: his route is done; {@code tileFree}: nobody else stands on the tile. */
    public boolean askAgain(boolean walkOver, boolean tileFree) {
        if (!walkOver || !tileFree || asked >= TRIES) return false;
        asked++;
        return true;
    }
}
