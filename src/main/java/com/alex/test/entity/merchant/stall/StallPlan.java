package com.alex.test.entity.merchant.stall;

import java.util.List;
import java.util.Set;

/**
 * Where the merchant stands and faces, and how he lays out: {@code goods} are the world tiles his pieces cover (his
 * stand not counted), {@code keepClear} the tiles nothing may cover, {@code why} one line per layout tried.
 */
public record StallPlan(StallFrame frame, StallLayout layout, String variant, Set<Tile> goods, Set<Tile> keepClear,
                        List<String> why) {}
