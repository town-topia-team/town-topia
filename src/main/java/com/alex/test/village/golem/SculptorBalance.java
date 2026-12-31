package com.alex.test.village.golem;

/** Every number of the golems and their Sculptor in one place. No Minecraft types, so it can be tested. */
public final class SculptorBalance {

    public static final int WORKSHOP_PRICE = 30, SCULPTOR_PRICE = 8;

    /** One iron golem: blocks, or the same in ingots, and one carved pumpkin. */
    public static final int GOLEM_IRON_BLOCKS = 4, GOLEM_IRON_INGOTS = 36;
    /** Ticks of carving for one golem at level 1 and at level 100. With the walks to storage and his meals about a working day (8000) and half of one. */
    public static final int MAKE_TICKS_FIRST = 6000, MAKE_TICKS_BEST = 3000;

    /** One snow golem: two snow blocks and one carved pumpkin; carved in this share of an iron one's time. */
    public static final int GOLEM_SNOW_BLOCKS = 2;
    public static final double SNOW_MAKE_SHARE = 0.6;
    /** One copper golem: a block or its ingots, and a pumpkin; what its waking costs, and an ingot mends. */
    public static final int GOLEM_COPPER_INGOTS = 9, WAKE_COPPER_REAGENTS = 2, WAKE_COPPER_BONE_MEAL = 2, COPPER_MEND_TICKS = 100;
    public static final double COPPER_MAKE_SHARE = 0.4;
    public static final float HEALTH_PER_COPPER_INGOT = 6.0F, COPPER_HEALTH = 12.0F;
    /** How long the Sculptor scrapes at one step of green. */
    public static final int SCRAPE_TICKS = 136;
    public static final double SNOW_HEALTH = 20;
    public static final float HEALTH_PER_SNOW_BLOCK = 10.0F;
    public static final int SNOW_MEND_TICKS = 100;
    /** A snow golem of the village in a fight: a snowball every so often, an ice block now and then, and what they do. */
    public static final int SNOWBALL_EVERY = 30, ICE_EVERY = 240, SNOWBALL_SLOWS_TICKS = 60;
    public static final float SNOWBALL_DAMAGE = 1.0F;
    public static final int FREEZE_TICKS = 60, FREEZE_TICKS_MAGE = 80;
    /** How long the snow behind it lies, and how long somebody who treads on it is slow. */
    public static final int TRAIL_TICKS = 400, TRAIL_TICKS_DRUID = 700, TRAIL_SLOWS_TICKS = 40;
    /** What the Mage burns for one block of snow. */
    public static final int REAGENTS_PER_SNOW_BLOCK = 1;

    public static final int WAKE_MAGE_REAGENTS = 4, WAKE_DRUID_BONE_MEAL = 8;

    public static final float HEALTH_PER_INGOT = 25.0F;
    public static final int MEND_TICKS_PER_INGOT = 200, MEND_TICKS_PER_INGOT_ANVIL = 133;
    /** Shares of full health. */
    public static final float GOES_HOME_BELOW = 0.40F, LEAVES_FIGHT_BELOW = 0.25F, FIT_AGAIN_FROM = 0.90F;
    public static final float DRUID_MENDS_ITSELF_UP_TO = 0.50F;
    public static final float MAGE_DAMAGE = 1.10F;

    /** What a golem has from the villager who lent a hand. Push in blocks a tick on top of a blow's own. */
    public static final double SMITH_HEALTH = 30, SMITH_PACE = -0.10, RUNE_PUSH = 0.35, CLERIC_REACH = 6;
    public static final int CLERIC_HEALS_EVERY = 120;

    /** Pace as a share of the golem's own speed. */
    public static final double TOWN_PACE = 0.9, LIMP_PACE = 0.5;

    /** Upgrades: the Sculptor's level for a golem's first and second one and for the Colossus. */
    public static final int LEVEL_UPGRADE = 20, LEVEL_SECOND_UPGRADE = 60, LEVEL_COLOSSUS = 90;
    /** The alarm bell: how far such a golem sees, how far raiders are shown to players, for how long, and how often it rings. */
    public static final int BELL_SEES = 24, BELL_SHOWS = 48, BELL_SHOWS_TICKS = 60, BELL_EVERY = 620;
    /** The tower shield. Share of the pace it costs; how near an archer makes it plant the shield; how long it stands; who is safe behind it. */
    public static final double SHIELD_PACE = -0.05, SHIELD_FROM = 20, SHIELD_COVERS = 3.5;
    public static final int SHIELD_STANDS = 45, SHIELD_AGAIN = 100;
    /** The ring a slam sends out. */
    public static final double RING_REACH = 5, RING_PUSH = 0.55;
    public static final float RING_DAMAGE = 4;
    public static final double STRIDER_PACE = 0.20;
    /** The garden: crops this near may grow a step this often, and what it bears a day. */
    public static final int GARDEN_REACH = 2, GARDEN_EVERY = 200;
    /** The Colossus. */
    public static final double COLOSSUS_SCALE = 0.25, COLOSSUS_HEALTH = 100, COLOSSUS_DAMAGE = 0.25, COLOSSUS_PACE = -0.10;

    public static final int LEVEL_THIRD_GOLEM = 25, LEVEL_MENDS_IN_RAIDS = 50, LEVEL_FOURTH_GOLEM = 75, LEVEL_CHEAP_REBUILD = 100;

    private SculptorBalance() {}

    /**
     * What a golem's speed has to change by for it to cover {@code pace} more ground (-0.10 = a tenth less). A mob's pace goes with the square
     * of its speed: a fifth more speed would make it 44 % faster.
     */
    public static double speedFor(double pace) {
        return Math.sqrt(1 + pace) - 1;
    }

    /** How many golems of each kind a village's best Sculptor can look after. Golems above it stay, no new one is made. */
    public static int golemLimit(int level) {
        return level >= LEVEL_FOURTH_GOLEM ? 4 : level >= LEVEL_THIRD_GOLEM ? 3 : 2;
    }

    /**
     * Ingots that may be taken from storage when some must stay there. A block goes whole or not at all.
     */
    public static int ironToTake(int blocks, int ingots, int keep) {
        int free = Math.max(0, blocks * 9 + ingots - keep);
        int asBlocks = Math.min(blocks, free / 9) * 9;
        return asBlocks + Math.min(ingots, free - asBlocks);
    }

    public static int makeTicks(int level) {
        double t = Math.max(0, Math.min(1, (level - 1) / 99.0));
        return (int) Math.round(MAKE_TICKS_FIRST + (MAKE_TICKS_BEST - MAKE_TICKS_FIRST) * t);
    }

    public static int makeTicks(GolemKind kind, int level) {
        return (int) Math.round(makeTicks(level) * makeShare(kind));
    }

    /** How much work it is beside an iron one. */
    public static double makeShare(GolemKind kind) {
        return switch (kind) {
            case IRON -> 1;
            case SNOW -> SNOW_MAKE_SHARE;
            case COPPER -> COPPER_MAKE_SHARE;
        };
    }

    public static int wakeReagents(GolemKind kind) {
        return kind == GolemKind.COPPER ? WAKE_COPPER_REAGENTS : WAKE_MAGE_REAGENTS;
    }

    public static int wakeBoneMeal(GolemKind kind) {
        return kind == GolemKind.COPPER ? WAKE_COPPER_BONE_MEAL : WAKE_DRUID_BONE_MEAL;
    }

    public static int mendTicks(boolean anvil) {
        return anvil ? MEND_TICKS_PER_INGOT_ANVIL : MEND_TICKS_PER_INGOT;
    }

    /** Ingots to bring that much missing health back; the last one may be partly wasted. */
    public static int ingotsFor(float missing) {
        return missing <= 0 ? 0 : (int) Math.ceil(missing / HEALTH_PER_INGOT - 1e-4);
    }

    /** New blocks for one that fell; the rest are its own pieces. */
    public static int rebuildBlocks(GolemKind kind, int level) {
        return kind == GolemKind.IRON ? rebuildBlocks(level) : 1;
    }

    public static int rebuildBlocks(int level) {
        return level >= LEVEL_CHEAP_REBUILD ? 1 : 2;
    }

    public static boolean mendsDuringRaid(int level) {
        return level >= LEVEL_MENDS_IN_RAIDS;
    }

    public static boolean shouldGoHome(float health, float max, boolean fighting) {
        return health < max * (fighting ? LEAVES_FIGHT_BELOW : GOES_HOME_BELOW);
    }
}
