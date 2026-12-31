package com.alex.test.ui.screen;

import com.alex.test.network.BuildOrderPayloads;
import com.alex.test.ui.BuilderDeskMenu;
import com.alex.test.village.villagers.builder.blueprint.BlueprintMaterials;

import javax.annotation.Nullable;
import java.util.List;

/**
 * What the village has for the building picked on one of the desk's tabs. Asked while it is looked at: when it is picked,
 * soon after the orders changed, and every few seconds, for what comes into storage meanwhile.
 */
final class BuildingStock {
    private static final long AGAIN = 5000, SOON = 1000;

    private final BuilderDeskMenu menu;
    @Nullable private Object building;
    @Nullable private BuildOrderClient.Stock stock;
    private long asked;
    /** How many blocks under it were asked for with it. */
    private int below;
    /** The orders as they were when it was asked: they take their blocks first. */
    @Nullable private List<BuildOrderPayloads.ProjectRow> orders;

    BuildingStock(BuilderDeskMenu menu) {
        this.menu = menu;
    }

    /**
     * The newest answer about {@code building} (any object that stands for it); null while there is none.
     *
     * @param below so many blocks go under it on a slope, at the spot picked for it
     */
    @Nullable
    BuildOrderClient.Stock of(Object building, @Nullable BlueprintMaterials.Result materials, int below) {
        if (materials == null || materials.total() <= 0) return null;
        long now = System.currentTimeMillis();
        boolean other = this.building != building;
        if (other) stock = null;
        if (other || now - asked >= (orders != menu.projects() || below != this.below ? SOON : AGAIN)) {
            this.building = building;
            asked = now;
            this.below = below;
            orders = menu.projects();
            BuildOrderClient.stock(menu.villagerId(), materials, below, answer -> {
                if (this.building == building) stock = answer;
            });
        }
        return stock;
    }

    /** Orders are waiting that take their blocks out of storage first. */
    boolean ordersBefore() {
        return menu.projects() != null && menu.freeBy().isEmpty()
                && menu.projects().stream().anyMatch(row -> !row.finished() && !row.paused());
    }
}
