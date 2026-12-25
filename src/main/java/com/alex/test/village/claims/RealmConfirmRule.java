package com.alex.test.village.claims;

/** Realms: when a Hand over or Give up goes ahead (VillageClaims.realmConfirm). */
final class RealmConfirmRule {
    private RealmConfirmRule() {}

    /**
     * One confirm, never none. One town goes ahead when the screen already asked; more than one only on the second
     * press of the server's confirm. A press the screen sent without asking (its view had other towns going too) never
     * goes ahead, not as a second press either: it is a first click again, after a lag or in a reopened window.
     */
    static boolean goesAhead(int movingTowns, boolean screenConfirmed, boolean secondPress) {
        return screenConfirmed && (movingTowns <= 1 || secondPress);
    }
}
