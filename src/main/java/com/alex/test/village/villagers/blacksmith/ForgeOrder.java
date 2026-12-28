package com.alex.test.village.villagers.blacksmith;

import javax.annotation.Nullable;

import static com.alex.test.village.villagers.blacksmith.ForgeOrder.Thing.*;

/**
 * What the smith makes next: a tool somebody lacks at once, then every material to those it helps most, and the
 * next piece waits for its material instead of a smaller one being made in between.
 *
 * <p>He used to make whatever the chests paid for that minute: short of a chestplate he made boots, so the iron for
 * the chestplate never came together, and diamonds became hoes. The order was tried on thousands of made-up villages
 * (tools/smith-sim/ForgeVillages.java, docs/features/blacksmith/2026-12-27-smith-chooses-better.plan.md).
 *
 * <p>No Minecraft types, so unit tests can load it: {@link Village} gives the numbers, live and away alike.
 */
public final class ForgeOrder {

    public enum Thing {
        PICKAXE, AXE, HOE, SWORD, SHIELD, CHESTPLATE, LEGGINGS, BOOTS, HELMET;

        /** Tools and swords: made of stone when somebody has none. */
        public boolean isTool() {
            return ordinal() <= SWORD.ordinal();
        }
    }

    /** A thing at a {@link ForgeOrderBook} tier (0 for armour: leather). */
    public record Piece(Thing thing, int tier) {}

    /**
     * @param piece  what he makes now, or null
     * @param saving the iron piece he keeps the iron for, or null
     * @param gaveUp whether {@code piece} is only made because he stopped waiting for a dearer one
     */
    public record Choice(@Nullable Piece piece, @Nullable Piece saving, boolean gaveUp) {}

    /** What the village has, needs and can pay. Every count includes what is planned already. */
    public interface Village {
        /** How many villagers a {@code thing} of this tier is made for. */
        int users(Thing thing, int tier);

        /** Things of this tier or better that are not wearing out. */
        int fresh(Thing thing, int tier);

        /** Things of this tier or better, worn ones too. */
        int atLeast(Thing thing, int tier);

        /** Villagers who would put down what they have for a new one of this tier. */
        int wouldTake(Thing thing, int tier);

        /** Things of this tier or better that lie ready for one of them. */
        int lying(Thing thing, int tier);

        /** Lumberjacks standing before a big tree without the iron axe it takes. */
        int axesWaited();

        /** Settings, level and stations: whether he can make it at all. */
        boolean mayMake(Piece piece);

        /** Whether the materials are there, on top of what is planned. */
        boolean canPay(Piece piece);

        /** Whether a piece he cannot pay lacks what it is made of, and not just the wood or the fuel for it. */
        boolean lacksMaterial(Piece piece);
    }

    /** One place in an order. {@code waitedFor}: only the axes lumberjacks wait for. */
    private record Step(Thing thing, boolean waitedFor) {}

    private static final Thing[] TOOLS = {PICKAXE, AXE, HOE, SWORD};
    private static final Thing[] ARMOUR = {CHESTPLATE, LEGGINGS, BOOTS, HELMET};
    private static final Step[] IRON = {new Step(PICKAXE, false), new Step(AXE, true), new Step(CHESTPLATE, false),
            new Step(SWORD, false), new Step(LEGGINGS, false), new Step(BOOTS, false), new Step(HELMET, false),
            new Step(AXE, false), new Step(HOE, false)};
    private static final Step[] IRON_WORKERS_FIRST = steps(PICKAXE, AXE, HOE, SWORD, CHESTPLATE, LEGGINGS, BOOTS, HELMET);
    /** Diamonds and netherite: a pickaxe digs twice as fast, a hoe is hardly better. */
    private static final Step[] FINE = steps(PICKAXE, SWORD, CHESTPLATE, LEGGINGS, BOOTS, HELMET, AXE, HOE);

    private ForgeOrder() {}

    private static Step[] steps(Thing... things) {
        Step[] steps = new Step[things.length];
        for (int i = 0; i < things.length; i++) steps[i] = new Step(things[i], false);
        return steps;
    }

    private static Step[] order(int tier, boolean workersFirst) {
        return tier > ForgeOrderBook.TIER_IRON ? FINE : workersFirst ? IRON_WORKERS_FIRST : IRON;
    }

    /**
     * A tool for somebody who has none, whose own wears out, or who works with wood: better than stone only when it
     * is that tool's turn. Null when nobody lacks one he can make.
     */
    @Nullable
    public static Piece atOnce(Village village, boolean workersFirst) {
        for (Thing tool : TOOLS) {
            int users = village.users(tool, ForgeOrderBook.TIER_STONE);
            boolean lacking = village.fresh(tool, ForgeOrderBook.TIER_WOOD) < users;
            if (!lacking && village.atLeast(tool, ForgeOrderBook.TIER_STONE) >= users) continue;
            for (int tier = ForgeOrderBook.TIER_NETHERITE; tier >= ForgeOrderBook.TIER_IRON; tier--) {
                if (tier > ForgeOrderBook.TIER_IRON && village.fresh(tool, tier) >= village.users(tool, tier)) continue;
                Piece piece = new Piece(tool, tier);
                if (makes(village, piece) && isItsTurn(village, tool, tier, workersFirst)) return piece;
            }
            // Out of turn: stone, and only for somebody without a tool the cheapest thing there is.
            for (int tier = ForgeOrderBook.TIER_STONE; tier <= (lacking ? ForgeOrderBook.TIER_NETHERITE : ForgeOrderBook.TIER_STONE); tier++) {
                Piece piece = new Piece(tool, tier);
                if (makes(village, piece)) return piece;
            }
        }
        return null;
    }

    private static boolean isItsTurn(Village village, Thing thing, int tier, boolean workersFirst) {
        for (Step step : order(tier, workersFirst)) {
            boolean wanted = wanted(village, step, tier) > 0;
            if (step.thing() == thing && (wanted || !step.waitedFor())) return true;
            if (wanted) return false;
        }
        return false;
    }

    /**
     * The next piece once nobody lacks a tool: shields, leather for bare slots, then the best material first, and iron
     * for a slot still bare before the iron list. A list
     * waits at the first piece the village has too little metal or gems for; the iron list only until {@code givenUp}
     * ({@link IronWatch}). Nothing waits for wood: there is still armour to make.
     */
    public static Choice next(Village village, boolean workersFirst, boolean givenUp) {
        Piece shield = new Piece(SHIELD, ForgeOrderBook.TIER_IRON);
        if (village.atLeast(SHIELD, ForgeOrderBook.TIER_IRON) < village.users(SHIELD, ForgeOrderBook.TIER_IRON)
                && makes(village, shield)) return new Choice(shield, null, false);
        for (Thing armour : ARMOUR) {
            Piece leather = new Piece(armour, ForgeOrderBook.TIER_WOOD);
            if (village.atLeast(armour, ForgeOrderBook.TIER_WOOD) < village.users(armour, ForgeOrderBook.TIER_WOOD)
                    && makes(village, leather)) return new Choice(leather, null, false);
        }
        for (int tier = ForgeOrderBook.TIER_NETHERITE; tier > ForgeOrderBook.TIER_IRON; tier--) {
            for (Step step : FINE) {
                Piece piece = new Piece(step.thing(), tier);
                if (wanted(village, step, tier) <= 0) continue;
                if (village.canPay(piece)) return new Choice(piece, null, false);
                if (village.lacksMaterial(piece)) break;
            }
        }
        // Somebody with nothing at all in a slot gets the first iron piece that can be paid, before any saving: in the
        // simulator that left far fewer villages worse off in their first month and with little iron.
        for (Thing armour : workersFirst ? new Thing[0] : ARMOUR) {
            Piece iron = new Piece(armour, ForgeOrderBook.TIER_IRON);
            if (village.atLeast(armour, ForgeOrderBook.TIER_WOOD) < village.users(armour, ForgeOrderBook.TIER_WOOD)
                    && makes(village, iron)) return new Choice(iron, null, false);
        }
        Piece saving = null;
        for (Step step : order(ForgeOrderBook.TIER_IRON, workersFirst)) {
            Piece piece = new Piece(step.thing(), ForgeOrderBook.TIER_IRON);
            if (wanted(village, step, ForgeOrderBook.TIER_IRON) <= 0) continue;
            if (village.canPay(piece)) return new Choice(piece, null, saving != null);
            if (saving == null && village.lacksMaterial(piece)) saving = piece;
            if (saving != null && !givenUp) break;
        }
        return new Choice(null, saving, false);
    }

    /** One of {@code tool} more than there are workers: of iron once the iron has nothing better to do, else of stone. */
    @Nullable
    public static Piece spare(Village village, Thing tool, boolean workersFirst) {
        int users = village.users(tool, ForgeOrderBook.TIER_STONE);
        if (users <= 0 || village.fresh(tool, ForgeOrderBook.TIER_WOOD) > users) return null;
        Piece iron = new Piece(tool, ForgeOrderBook.TIER_IRON);
        if (firstWanted(village, order(ForgeOrderBook.TIER_IRON, workersFirst), ForgeOrderBook.TIER_IRON) == null
                && makes(village, iron)) return iron;
        Piece stone = new Piece(tool, ForgeOrderBook.TIER_STONE);
        return makes(village, stone) ? stone : null;
    }

    /**
     * Of {@code owned} tools, those somebody can work with: {@code ironUsers} may use iron at most, so better ones
     * ({@code fine}) than there are others to use them leave these without.
     */
    public static int useful(int owned, int fine, int users, int ironUsers) {
        return ironUsers <= 0 ? owned : owned - Math.max(0, fine - (users - ironUsers));
    }

    @Nullable
    private static Piece firstWanted(Village village, Step[] order, int tier) {
        for (Step step : order) {
            if (wanted(village, step, tier) > 0) return new Piece(step.thing(), tier);
        }
        return null;
    }

    /** How many more of a thing he should make at a tier; none he cannot make at all. */
    private static int wanted(Village village, Step step, int tier) {
        Thing thing = step.thing();
        if (!village.mayMake(new Piece(thing, tier))) return 0;
        if (step.waitedFor()) return village.axesWaited() - village.lying(thing, tier);
        // An enchanted iron sword beats a plain diamond one, and nobody would swap. Not asked for pickaxes: the
        // Miners' enchanted ones wear out too, and counting them that way was slower in the tests.
        if (thing == AXE || thing == HOE || thing == SWORD) return village.wouldTake(thing, tier) - village.lying(thing, tier);
        return village.users(thing, tier) - village.atLeast(thing, tier);
    }

    private static boolean makes(Village village, Piece piece) {
        return village.mayMake(piece) && village.canPay(piece);
    }
}
