package com.alex.test.client;

import com.alex.test.network.VillagerDiaryPayloads;

import javax.annotation.Nullable;

/**
 * The last diary book page the server sent (villager screen, Diary tab), kept until the next one.
 * {@link #version} goes up with every answer so the tab knows to redraw.
 */
public final class ClientVillagerDiary {

    @Nullable private static VillagerDiaryPayloads.Page page;
    @Nullable private static VillagerDiaryPayloads.Cover cover;
    private static int version;

    private ClientVillagerDiary() {}

    public static void set(VillagerDiaryPayloads.Page answer) {
        page = answer;
        version++;
    }

    /** The inside of the cover and the ribbons: they come just before the first page. */
    public static void set(VillagerDiaryPayloads.Cover answer) {
        cover = answer;
    }

    @Nullable
    public static VillagerDiaryPayloads.Cover coverOf(int villagerId) {
        return cover != null && cover.villagerId() == villagerId ? cover : null;
    }

    @Nullable public static VillagerDiaryPayloads.Page page() { return page; }
    public static int version() { return version; }
}
