package com.alex.test.village.villagers.blacksmith;

import com.alex.test.village.villagers.blacksmith.ForgeOrder.Piece;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * What the player is told would have the smith make more or better gear ({@code ForgeOutlook}). Each "and if there
 * were plenty of iron?" is answered by {@link ForgeOrder} itself, so a tip never promises a piece he would not make.
 * No Minecraft types.
 */
public final class ForgeTips {

    /** The first thing to do first: what the plainest tools take, then the fire and iron, and what is only better last. */
    public enum Kind {
        WOOD, STONE, FUEL, IRON, LEATHER,
        /** A smithing table, for the netherite that lies there. */
        TABLE,
        BLAST_FURNACE, SMITH, DIAMONDS,
        /** The smith's settings: iron and diamonds left for the player, products switched off, the best material. */
        RESERVE, PRODUCTS, MATERIAL
    }

    /** {@code pieces}: how many more, or better ones, he would make; for more hands or a faster fire how many wait. */
    public record Tip(Kind kind, int pieces) {}

    /** Pieces are counted no further than this. */
    public static final int MOST_PIECES = 32;
    /** About what a new smith makes in a day: 200 ticks at the anvil, as many at the furnace, and his share of the walking. */
    public static final int DAY_LOAD = 16;
    private static final int MOST_TIPS = 5;

    private ForgeTips() {}

    /**
     * Everything the materials pay for, in his order, at most {@link #MOST_PIECES}: what he would wait to make is
     * passed over. {@code make} takes each piece out of {@code village}'s materials and counts it as there.
     */
    public static List<Piece> pieces(ForgeOrder.Village village, boolean workersFirst, Consumer<Piece> make) {
        List<Piece> pieces = new ArrayList<>();
        while (pieces.size() < MOST_PIECES) {
            Piece piece = ForgeOrder.atOnce(village, workersFirst);
            if (piece == null) piece = ForgeOrder.next(village, workersFirst, true).piece();
            if (piece == null) break;
            make.accept(piece);
            pieces.add(piece);
        }
        return pieces;
    }

    /** How many of {@code with} are not in {@code now}: more pieces, or as many of a better material. */
    public static int gain(List<Piece> now, List<Piece> with) {
        List<Piece> more = new ArrayList<>(with);
        now.forEach(more::remove);
        return more.size();
    }

    /**
     * The tips worth showing, the first thing to do first.
     *
     * @param now          pieces the materials pay for as it is
     * @param gains        pieces gained by each change that was tried
     * @param blastFurnace whether the forge has one
     * @param smiths       smiths at work in the village
     */
    public static List<Tip> pick(int now, Map<Kind, Integer> gains, boolean blastFurnace, int smiths) {
        List<Tip> tips = new ArrayList<>();
        for (Kind kind : Kind.values()) {
            // More hands or a faster fire only help when the materials for more than he gets done lie there.
            int pieces = switch (kind) {
                case BLAST_FURNACE -> !blastFurnace && now >= DAY_LOAD / 2 ? now : 0;
                case SMITH -> now >= DAY_LOAD * Math.max(1, smiths) ? now : 0;
                default -> gains.getOrDefault(kind, 0);
            };
            if (pieces > 0 && tips.size() < MOST_TIPS) tips.add(new Tip(kind, pieces));
        }
        return tips;
    }
}
