package com.alex.test.entity.merchant;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * What a visiting merchant answers a seller with: his clip and how long it is, the same for all three merchants
 * (docs/features/tradesman/2026-12-21-tradesman-animations.plan.md). The standing Mini plays the same clip with
 * {@code _stand} behind its name. No Minecraft classes, so the JUnit tests can reach it.
 */
public enum MerchantTalk {
    GREET(40), LOOK(48), DOUBT(48), REFUSE(44),
    /**
     * Yes: he catches the good and flicks an emerald back. Only for the Tradesman's deal, which throws and catches
     * in step with it.
     */
    AGREE(76), AGREE_SHORT(44),
    /** A plain yes with nothing to catch, for every other sale. */
    NOD(32);

    /**
     * Ticks from the pose he stands in to an answer's first frame. A seller's own moves join in as many
     * ({@code TradeTalkTiming.JOIN}), so what the two throw and catch meets.
     */
    public static final int JOIN_TICKS = 6;
    /** Every answer's clip begins with this, and no other clip of his does. */
    public static final String CLIP_PREFIX = "talk_";

    private final int ticks;

    MerchantTalk(int ticks) {
        this.ticks = ticks;
    }

    public String clip() {
        return CLIP_PREFIX + name().toLowerCase(Locale.ROOT);
    }

    public int ticks() {
        return ticks;
    }

    /** He takes the good in it and pays: {@link DealHand} has what is in his hand when. */
    public boolean takesGood() {
        return this == AGREE || this == AGREE_SHORT;
    }

    /** His answer for the icon in his bubble (its id, {@code emote_greeting}); null when it has none. */
    @Nullable
    public static MerchantTalk forIcon(String icon) {
        return switch (icon) {
            case "emote_greeting" -> GREET;
            case "emote_question", "emote_surprised" -> LOOK;
            case "emote_doubt", "emote_confusion" -> DOUBT;
            case "emote_disagree" -> REFUSE;
            case "emote_agree", "emote_gratitude" -> NOD;
            default -> null;
        };
    }
}
