package com.alex.test.client;

import com.alex.test.network.VillagerDiaryPayloads;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Diary book pages the server sent (villager screen, Diary tab), until the open book takes them ({@link #next}); every
 * one of them, so two that come in one frame are both seen. The inside of the cover is kept until the next one comes.
 */
public final class ClientVillagerDiary {

    /** Pages waiting at most: nobody takes them once the screen is closed. */
    private static final int MOST_WAITING = 8;
    private static final Deque<VillagerDiaryPayloads.Page> PAGES = new ArrayDeque<>();
    @Nullable private static VillagerDiaryPayloads.Cover cover;

    private ClientVillagerDiary() {}

    public static void set(VillagerDiaryPayloads.Page answer) {
        if (PAGES.size() >= MOST_WAITING) PAGES.removeFirst();
        PAGES.addLast(answer);
    }

    /** The next page that came for this villager, oldest first; null for none. Pages of another one's book are let go. */
    @Nullable
    public static VillagerDiaryPayloads.Page next(int villagerId) {
        VillagerDiaryPayloads.Page page;
        do page = PAGES.pollFirst();
        while (page != null && page.villagerId() != villagerId);
        return page;
    }

    /** A book is opened: whatever came for an earlier one is of no use any more. */
    public static void newBook() {
        PAGES.clear();
        cover = null;
    }

    /** The inside of the cover and the ribbons: they come just before the first page. */
    public static void set(VillagerDiaryPayloads.Cover answer) {
        cover = answer;
    }

    @Nullable
    public static VillagerDiaryPayloads.Cover coverOf(int villagerId) {
        return cover != null && cover.villagerId() == villagerId ? cover : null;
    }
}
