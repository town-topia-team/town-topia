package com.alex.test.village.villagers.blacksmith;

import com.alex.test.village.villagers.blacksmith.ForgeOrder.Piece;
import com.alex.test.village.villagers.blacksmith.ForgeOrder.Thing;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static com.alex.test.village.villagers.blacksmith.ForgeOrder.Thing.*;
import static org.junit.jupiter.api.Assertions.fail;

/** A made-up village for the smith's tests: tiers in hand per thing (-1: none), what lies in storage, and materials. */
class ForgeTown implements ForgeOrder.Village {
    static final int WOOD = 0, STONE = 1, IRON = 2, DIAMOND = 3, NETHERITE = 4;

    final List<List<Integer>> hands = new ArrayList<>();
    final List<List<Integer>> shelf = new ArrayList<>();
    final int[] worn = new int[Thing.values().length];
    final Set<Thing> off = EnumSet.noneOf(Thing.class);
    int iron, leather, diamonds, netherite, stone = 99, wood = 99, top = DIAMOND, axesWaited;
    boolean stoneOff;

    ForgeTown() {
        for (Thing t : Thing.values()) {
            hands.add(new ArrayList<>());
            shelf.add(new ArrayList<>());
        }
    }

    ForgeTown with(Thing thing, int... tiers) {
        for (int tier : tiers) hands.get(thing.ordinal()).add(tier);
        return this;
    }

    ForgeTown guards(int n, int sword, int shield, int armour) {
        for (int i = 0; i < n; i++) with(SWORD, sword).with(SHIELD, shield).with(CHESTPLATE, armour)
                .with(LEGGINGS, armour).with(BOOTS, armour).with(HELMET, armour);
        return this;
    }

    static int cost(Thing t) {
        return switch (t) {
            case PICKAXE, AXE -> 3;
            case SWORD, HOE -> 2;
            case SHIELD -> 1;
            case CHESTPLATE -> 8;
            case LEGGINGS -> 7;
            case BOOTS -> 4;
            case HELMET -> 5;
        };
    }

    private static int count(List<Integer> tiers, int tier) {
        return (int) tiers.stream().filter(t -> t >= tier).count();
    }

    @Override public int users(Thing thing, int tier) { return hands.get(thing.ordinal()).size(); }
    @Override public int fresh(Thing thing, int tier) { return atLeast(thing, tier) - worn[thing.ordinal()]; }
    @Override public int atLeast(Thing thing, int tier) { return count(hands.get(thing.ordinal()), tier) + lying(thing, tier); }
    @Override public int wouldTake(Thing thing, int tier) { return (int) hands.get(thing.ordinal()).stream().filter(t -> t < tier).count(); }
    @Override public int lying(Thing thing, int tier) { return count(shelf.get(thing.ordinal()), tier); }
    @Override public int axesWaited() { return axesWaited; }

    @Override public boolean mayMake(Piece p) {
        return p.tier() <= top && !off.contains(p.thing()) && !(stoneOff && p.tier() == STONE);
    }

    @Override public boolean lacksMaterial(Piece p) {
        int n = cost(p.thing());
        return switch (p.tier()) {
            case WOOD -> leather < n;
            case STONE -> stone < n;
            case IRON -> iron < n;
            case DIAMOND -> diamonds < n;
            default -> diamonds < n || netherite < 1;
        };
    }

    @Override public boolean canPay(Piece p) {
        int n = cost(p.thing());
        if ((p.thing().isTool() || p.thing() == SHIELD) && wood < 1) return false;
        return switch (p.tier()) {
            case WOOD -> leather >= n;
            case STONE -> stone >= n;
            case IRON -> iron >= n;
            case DIAMOND -> diamonds >= n;
            default -> diamonds >= n && netherite >= 1;
        };
    }

    void make(Piece p) {
        int n = cost(p.thing());
        if (p.thing().isTool() || p.thing() == SHIELD) wood--;
        switch (p.tier()) {
            case WOOD -> leather -= n;
            case STONE -> stone -= n;
            case IRON -> iron -= n;
            default -> diamonds -= n;
        }
        if (p.tier() == NETHERITE) netherite--;
        shelf.get(p.thing().ordinal()).add(p.tier());
    }

    /** Everything he makes from what is there, in order. */
    List<Piece> all(boolean workersFirst) {
        List<Piece> made = new ArrayList<>();
        while (made.size() < 60) {
            Piece p = ForgeOrder.atOnce(this, workersFirst);
            if (p == null) p = ForgeOrder.next(this, workersFirst, false).piece();
            if (p == null) return made;
            make(p);
            made.add(p);
        }
        return fail("never ends: " + made);
    }
}
