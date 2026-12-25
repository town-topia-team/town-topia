package com.alex.test.village.claims;

/** Realms: when a Hand over or Give up goes ahead (VillageClaims.realmConfirm). */
final class RealmConfirmRule {
    private RealmConfirmRule() {}

    /**
     * One confirm, never none. One town goes ahead when the screen already asked; more than one only on the second
     * press of the server's confirm. A press the screen sent without asking (its view had other towns going too) is
     * asked here, even if those towns have left since.
     */
    static boolean goesAhead(int movingTowns, boolean screenConfirmed, boolean secondPress) {
        return secondPress || movingTowns <= 1 && screenConfirmed;
    }
}
