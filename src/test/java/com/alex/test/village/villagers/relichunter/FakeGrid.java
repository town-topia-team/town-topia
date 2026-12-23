package com.alex.test.village.villagers.relichunter;

import java.util.HashSet;
import java.util.Set;

/**
 * A small world for the dig and refill tests: everything below y 64 is stone
 * unless it was made soil, open or water. A pit is soil from y 50 to 60 with
 * open air from 61 to 63; the rim's feet height is 64.
 */
final class FakeGrid implements DigGrid {

    static final int RIM_Y = 64;

    private record P(int x, int y, int z) {}

    private final Set<P> soil = new HashSet<>();
    private final Set<P> open = new HashSet<>();
    private final Set<P> water = new HashSet<>();
    private final Set<P> built = new HashSet<>();
    private final Set<P> loose = new HashSet<>();
    private boolean brush = true, pickaxe;

    /** What the tools at hand dig: earth, natural stone (all that is not soil, open, water or built). */
    FakeGrid tools(boolean brush, boolean pickaxe) {
        this.brush = brush;
        this.pickaxe = pickaxe;
        return this;
    }

    /** A block no tool digs (cobblestone). */
    FakeGrid built(int x, int y, int z) {
        stone(x, y, z);
        built.add(new P(x, y, z));
        return this;
    }

    /** Gravel: soil that drops when nothing is under it. */
    FakeGrid gravel(int x, int y, int z) {
        P p = new P(x, y, z);
        soil.add(p);
        open.remove(p);
        loose.add(p);
        return this;
    }

    @Override
    public boolean falls(int x, int y, int z) {
        P p = new P(x, y, z);
        return loose.contains(p) && !open.contains(p);
    }

    private boolean earth(P p) {
        return soil.contains(p);
    }

    private boolean stone(P p) {
        return p.y() < RIM_Y && !soil.contains(p) && !open.contains(p) && !water.contains(p) && !built.contains(p);
    }

    /** A pit column: soil from {@code bottom} to {@code top}, open above it to the rim. */
    FakeGrid column(int x, int z, int bottom, int top) {
        for (int y = bottom; y <= top; y++) soil.add(new P(x, y, z));
        for (int y = top + 1; y < RIM_Y; y++) open.add(new P(x, y, z));
        return this;
    }

    FakeGrid clear(int x, int y, int z) {
        P p = new P(x, y, z);
        soil.remove(p);
        open.add(p);
        return this;
    }

    FakeGrid water(int x, int y, int z) {
        P p = new P(x, y, z);
        soil.remove(p);
        open.remove(p);
        water.add(p);
        return this;
    }

    FakeGrid stone(int x, int y, int z) {
        P p = new P(x, y, z);
        soil.remove(p);
        open.remove(p);
        return this;
    }

    @Override
    public boolean soil(int x, int y, int z) {
        P p = new P(x, y, z);
        return brush && earth(p) || pickaxe && stone(p);
    }

    @Override
    public boolean ground(int x, int y, int z) {
        P p = new P(x, y, z);
        return earth(p) || stone(p);
    }

    @Override
    public int standBelow(int x, int y, int z) {
        return earth(new P(x, y, z)) ? 2 : 3;
    }

    @Override
    public boolean floor(int x, int y, int z) {
        return !water.contains(new P(x, y, z));
    }

    @Override
    public boolean open(int x, int y, int z) {
        return y >= RIM_Y || open.contains(new P(x, y, z));
    }

    @Override
    public boolean hazard(int x, int y, int z) {
        return water.contains(new P(x, y, z));
    }

    /** A square pit of {@code size} columns a side at 0..size-1, soil 50 to 60. */
    static FakeGrid squarePit(int size, Set<Long> pitOut) {
        FakeGrid grid = new FakeGrid();
        for (int x = 0; x < size; x++) {
            for (int z = 0; z < size; z++) {
                grid.column(x, z, 50, 60);
                pitOut.add(Columns.key(x, z));
            }
        }
        return grid;
    }
}
