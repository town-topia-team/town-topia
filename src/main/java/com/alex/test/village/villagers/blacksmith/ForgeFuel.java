package com.alex.test.village.villagers.blacksmith;

/**
 * What the smith burns, and what he fetches for a furnace load: enough for the whole load, coal
 * before wood, never the wood he carries for handles.
 *
 * <p>He used to ask for "two fuel" and was handed two logs, three or four ingots' worth; and any log
 * in his pack counted as fuel, so the handle wood he had just fetched went into the furnace.
 *
 * <p>Pure numbers, no Minecraft types, so unit tests can load it.
 */
public final class ForgeFuel {

    /** Fuel worth of one log or plank, as a share of a coal: 1.5 smelts of 8. */
    public static final float WOOD_SHARE = 1.5f / 8f;
    /** Coal and charcoal left in storage for torches, as the cook leaves them, while there is wood to burn. */
    public static final int KEEP_COAL = 4;
    /** Logs and planks left in storage: what the Builder leaves too. */
    public static final int KEEP_WOOD = 32;
    /** With no more than that in storage, the wood he still takes so the forge never stands still. */
    private static final int SMALL_LOAD_WOOD = 2;

    public enum Wood { PLANK, LOG, NONE }

    /** One trip's fuel: coal and charcoal, or logs and planks, never both. */
    public record Fetch(int coal, int wood) {
        public static final Fetch NONE = new Fetch(0, 0);

        public boolean none() {
            return coal <= 0 && wood <= 0;
        }
    }

    private ForgeFuel() {}

    /**
     * The next trip for fuel for {@code load} smelts, or {@link Fetch#NONE}: he goes with what he has.
     *
     * @param credit     smelts the fire still pays for
     * @param coal       coal and charcoal carried
     * @param wood       logs and planks carried that no handle needs ({@link #burnable})
     * @param coalStored coal and charcoal in storage he can reach and may take
     * @param woodStored logs and planks in storage he can reach and may take
     */
    public static Fetch fetch(int load, float credit, float perCoal, int coal, int wood, int coalStored, int woodStored) {
        float perWood = perCoal * WOOD_SHARE;
        float have = credit + coal * perCoal + wood * perWood;
        float missing = load - have;
        if (missing <= 0f) return Fetch.NONE;
        int coalFree = coalStored - KEEP_COAL;
        if (coalFree > 0) return new Fetch(Math.min(coalFree, ceil(missing / perCoal)), 0);
        int woodFree = woodStored - KEEP_WOOD;
        if (woodFree > 0) return new Fetch(0, Math.min(woodFree, ceil(missing / perWood)));
        if (have >= 1f) return Fetch.NONE;
        if (woodStored > 0) return new Fetch(0, Math.min(Math.min(SMALL_LOAD_WOOD, woodStored), ceil(missing / perWood)));
        return coalStored > 0 ? new Fetch(1, 0) : Fetch.NONE;
    }

    /** {@link #fetch} for ore that is only sold: never the last coal and wood, however small the load. */
    public static Fetch fetchToSpare(int load, float credit, float perCoal, int coal, int wood, int coalStored, int woodStored) {
        return coalStored > KEEP_COAL || woodStored > KEEP_WOOD
                ? fetch(load, credit, perCoal, coal, wood, coalStored, woodStored) : Fetch.NONE;
    }

    /** Ingots he can smelt of ore that is only sold: with what he carries, and storage above its last coal and wood. */
    public static int toSpare(float credit, float perCoal, int coal, int wood, int coalStored, int woodStored) {
        return smelts(credit, perCoal, coal + Math.max(0, coalStored - KEEP_COAL), wood + Math.max(0, woodStored - KEEP_WOOD));
    }

    /** Ingots all of this smelts, whole ones. */
    public static int smelts(float credit, float perCoal, int coal, int wood) {
        return (int) (credit + coal * perCoal + wood * perCoal * WOOD_SHARE);
    }

    /** Logs and planks the furnace may have when {@code handles} are still to be paid (a log each, or two planks). */
    public static int burnable(int logs, int planks, int handles) {
        int planksKept = Math.min(planks, Math.max(0, 2 * (handles - logs)));
        int logsKept = Math.min(logs, Math.max(0, handles - planksKept / 2));
        return planks - planksKept + logs - logsKept;
    }

    /** What goes into the fire next: planks before logs, they pay half a handle and burn as long. */
    public static Wood nextWood(int logs, int planks, int handles) {
        if (planks > 0 && logs + (planks - 1) / 2 >= handles) return Wood.PLANK;
        if (logs > 0 && logs - 1 + planks / 2 >= handles) return Wood.LOG;
        return Wood.NONE;
    }

    /**
     * Whether he may set off for fuel once more for one load. One trip brings one kind of wood from one chest, which
     * may be a single odd plank: more than two only while nothing he has would smelt an ingot.
     */
    public static boolean mayFetch(int trips, boolean canSmelt) {
        return trips < (canSmelt ? 2 : 6);
    }

    /**
     * The handles he keeps wood for at the furnace: all he has planned, or only that of the piece he is on
     * ({@code piece}) when the rest would leave him nothing to burn.
     */
    public static int handlesKept(int logs, int planks, int planned, int piece) {
        return burnable(logs, planks, planned) > 0 ? planned : Math.min(planned, piece);
    }

    /** Whether coal burns next with that much left (away, where nothing is fetched): the last {@link #KEEP_COAL} only without wood. */
    public static boolean burnsCoal(int coal, int wood) {
        return coal > KEEP_COAL || coal > 0 && wood <= 0;
    }

    /**
     * Whether {@code raw} iron can be smelted besides paying {@code handles}: from the fire, the coal and the wood
     * the village has. What he cannot smelt he does not start.
     */
    public static boolean pays(int raw, float credit, float perCoal, int coal, int logs, int planks, int handles) {
        return raw <= 0 || smelts(credit, perCoal, coal, burnable(logs, planks, handles)) >= raw;
    }

    private static int ceil(float value) {
        return (int) Math.ceil(value - 1e-4f);
    }
}
