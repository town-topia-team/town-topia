package com.alex.test.ui.screen.mayor;

import com.alex.test.village.letters.Newcomer;

import java.util.List;

/** Which colour somebody has on the Village Board and who is shown first. No Minecraft in here ({@code BoardPeopleTest}). */
final class BoardPeople {

    private BoardPeople() {}

    /** One colour per state: frame, and what is behind the face. */
    enum Look {
        UNKNOWN(0xFF8A9096, 0xFF262A2E),
        WROTE(0xFFE8B84A, 0xFF5A4520),
        INVITED(0xFF62B4E8, 0xFF1F4560),
        OPEN(0xFF6DBF74, 0xFF2C5233);

        final int line;
        final int back;

        Look(int line, int back) {
            this.line = line;
            this.back = back;
        }
    }

    /**
     * Somebody as the board knows them.
     *
     * @param met  the village knows them; {@code open} without it: the Mayor was paid, they may still visit
     * @param done how many of their {@code wishes} are there
     */
    record Standing(Newcomer who, boolean open, boolean met, boolean letter, boolean invited, boolean coming, boolean here,
                    int done, int wishes) {
        Look look() { return open ? Look.OPEN : invited || here ? Look.INVITED : letter ? Look.WROTE : Look.UNKNOWN; }

        /** Their picture is only known from a letter, an invitation or a visit. */
        boolean isShape() { return !met && !letter && !invited && !here; }

        /** They still ask for something, so the small blocks under the face say how far it is. */
        boolean isWaiting() { return !met && !here && (letter || invited); }
    }

    /**
     * Who the window opens with: a writer who only waits for an invitation, else whoever is closest among those invited
     * or writing, else who comes next, else the first not known here.
     */
    static Newcomer first(List<Standing> people) {
        Newcomer best = null;
        double bestShare = -1;
        for (Standing one : people) {
            boolean ready = one.done >= one.wishes;
            if (!one.isWaiting() || ready && one.invited) continue;
            double share = ready ? 2 : one.done / (double) one.wishes + (one.invited ? 0.01 : 0);
            if (share <= bestShare) continue;
            bestShare = share;
            best = one.who;
        }
        if (best != null) return best;
        for (Standing one : people) if (one.here || one.coming) return one.who;
        for (Standing one : people) if (!one.open) return one.who;
        for (Standing one : people) if (!one.met) return one.who;
        return people.get(0).who;
    }
}
