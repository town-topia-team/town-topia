package com.alex.test.village.golem;

/**
 * The golem's moves the server asks for, with the moments it has to know: the pictures are the clients' own files
 * ({@code assets/towntopia/golem_clips}), and {@code GolemMoveTest} checks that both agree. Ticks.
 */
public enum GolemMove {
    FLOWER_OFFER("flower_offer"),
    FLOWER_KNEEL("flower_kneel"),
    FLOWER_PICK("flower_pick"),
    SIT("sit"),
    KNEEL_MEND("kneel_mend"),
    HEAD_NOD("head_nod"),
    WAKE_DRUID("wake_druid"),
    WAKE_MAGE("wake_mage"),
    DOOR_DOUBLE("door_double"),
    DOOR_SINGLE("door_single"),
    DOOR_BUMP("door_bump"),
    DOOR_DOUBLE_FAR("door_double_far"),
    DOOR_SINGLE_FAR("door_single_far"),
    DOOR_BUMP_FAR("door_bump_far"),
    SLAM("slam"),
    SWEEP("sweep"),
    CHARGE("charge"),
    THROW("throw"),
    DANCE("dance"),
    /** Stands still for the ones who work on it. */
    FITTED("fitted"),
    /** Swings the hip with the bell on it. */
    RING("ring"),
    /** Pushes the shield out in front of it. */
    BASH("bash"),
    /** Down behind its shield, while they shoot at it. */
    COVER("cover"),
    /** Kneels and holds its right hand low, for somebody to step up. */
    BOOST("boost"),
    /** Looks its new part over. */
    ADMIRE("admire"),
    /** Becomes a Colossus: curls up, shakes, unfolds, stamps and beats its chest. */
    GROW("grow"),
    /** A Colossus puts its foot down. */
    STOMP("stomp");

    public final String clip;

    GolemMove(String clip) {
        this.clip = clip;
    }

    /** Ticks until the move has got where it holds; the whole move for one without a hold. */
    public int reached() {
        return switch (this) {
            case FLOWER_OFFER -> 14;
            case FLOWER_KNEEL -> 24;
            case FLOWER_PICK -> 60;
            case SIT -> 40;
            case KNEEL_MEND -> 24;
            case HEAD_NOD -> 24;
            case WAKE_DRUID -> 88;
            case WAKE_MAGE -> 84;
            case SLAM -> 38;
            case SWEEP -> 32;
            case CHARGE -> 12;
            case THROW -> 40;
            case DANCE -> 26;
            case FITTED -> 16;
            case RING -> 48;
            case BASH -> 34;
            case COVER -> 12;
            case BOOST -> 44;
            case ADMIRE -> 88;
            case GROW -> 116;
            case STOMP -> 40;
            case DOOR_DOUBLE, DOOR_DOUBLE_FAR -> 68;
            case DOOR_SINGLE, DOOR_BUMP, DOOR_SINGLE_FAR, DOOR_BUMP_FAR -> 94;
        };
    }

    /** Ticks from being let go until it stands as before. */
    public int back() {
        return switch (this) {
            case FLOWER_OFFER -> 14;
            case FLOWER_KNEEL, FLOWER_PICK, KNEEL_MEND -> 24;
            case SIT -> 40;
            case CHARGE -> 14;
            case FITTED -> 16;
            case COVER -> 12;
            case DANCE -> 22;
            default -> 0;
        };
    }

    /** From when its hand is low enough to step on, ticks into the move. */
    static final int BOOST_UP = 13;

    /** One round of the tavern dance, ticks. */
    static final int DANCE_ROUND = 80;

    /** Whether a dance this many ticks old is where one round meets the next: let go anywhere else it would jump. */
    static boolean isDanceRoundOver(int danced) {
        return (danced - DANCE.reached()) % DANCE_ROUND == 0;
    }
}
