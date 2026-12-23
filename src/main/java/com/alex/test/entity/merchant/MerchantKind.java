package com.alex.test.entity.merchant;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.alex.test.entity.merchant.stall.StallLayout;
import com.alex.test.entity.merchant.stall.StallLayouts;

/**
 * The three merchant figures and the numbers their clips are made for
 * (docs/features/visitors/2026-12-07-merchant-animations.plan.md). No Minecraft here, so it is unit-tested.
 * The clip tool (tools/merchant/MerchantClips.java) keys the walks for these same walk speeds.
 */
public enum MerchantKind {
    /** Poor but neat: trudges bent under his pack. */
    MINI("mini_merchant", 1.5, List.of("beat_hitch", "beat_stumble"), List.of(), new int[] {1, 1}, 16,
            List.of("pack_box", "pack_blanket"), Map.of("bone6", "pack_box"),
            Map.of("pack_frame", MerchantKind.WHOLE_PACK)),
    /** Well-off: brisk and upright. */
    MID("mid_merchant", 1.8, List.of("beat_twirl", "beat_hat"), List.of("trade_wave"), new int[] {2, 1}, 0,
            List.of("pack_rug1", "pack_rug2", "pack_rug3", "pack_map", "pack_deedbox", "pack_trunk"), Map.of(),
            Map.of("straps for chest", "pack_trunk", "pack_frame", MerchantKind.WHOLE_PACK)),
    /** Richest: a slow, pompous stroll. */
    LARGE("large_merchant", 1.5, List.of("beat_watch", "beat_monocle"), List.of("trade_polish"), new int[] {3, 2}, 0,
            List.of("third chest", "chest two", "chest_four", "pack_one"),
            Map.of("bone7", "pack_one", "bone8", "third chest", "goods_turn", "third chest", "bone9", "third chest"),
            Map.of("pack_frame", MerchantKind.WHOLE_PACK));

    /** In {@link #ties}: the pack frame and its shoulder straps, on him while any piece is (user 12-07: no empty frame). */
    public static final String WHOLE_PACK = "*";

    /** Clips every merchant's animation file holds, besides his layouts' (see {@link #clips()}). */
    public static final List<String> BASE_CLIPS = List.of("idle", "walk", "walk_free", "idle_free", "trade_idle",
            "sign_up", "sign_down", "pack_down", "pick_up", "held_pack_down");
    /** Hanging or taking down his sign (1.5 s). */
    static final int SIGN_TICKS = 30;
    /** The walk clip's speed is kept between these, whatever the ground speed. Kept under 1 (user 12-21: at 1.5 he
     *  looked like he was sprinting), and 12-21 later "still a little too fast": 0.85. */
    static final double MIN_ANIM_SPEED = 0.6, MAX_ANIM_SPEED = 0.85;
    /** He covers this much more ground per step than the clip's own stride: a long, floaty glide at villager pace (12-21). */
    static final double GLIDE = 1.7;

    private final String model;
    private final double walkSpeed;
    private final List<String> walkBeats, tradeBeats;
    private final int[] footprint;
    private final int riseTicks;
    private final List<String> pieces;
    private final Map<String, String> parts, ties;

    MerchantKind(String model, double walkSpeed, List<String> walkBeats, List<String> tradeBeats, int[] footprint,
                 int riseTicks, List<String> pieces, Map<String, String> parts, Map<String, String> ties) {
        this.model = model;
        this.walkSpeed = walkSpeed;
        this.walkBeats = walkBeats;
        this.tradeBeats = tradeBeats;
        this.footprint = footprint;
        this.riseTicks = riseTicks;
        this.pieces = pieces;
        this.parts = parts;
        this.ties = ties;
    }

    /** The geo, texture and animation file name ({@code assets/towntopia/.../<model>.*}). */
    public String model() { return model; }

    /** Ground speed in blocks per second the walk clip is keyed for (feet planted at exactly this speed). */
    public double walkSpeed() { return walkSpeed; }

    /**
     * His hit box's height in blocks: under a door's 2 (the path finder takes him only through gaps taller than his box;
     * the Mini's 2.2, his hat, kept him out of every room). The hat may stand above the box.
     */
    public float boxHeight() { return 1.95F; }

    /** The two rare beats played now and then while walking. */
    public List<String> walkBeats() { return walkBeats; }

    /** Beats played now and then in the trading idle (none for the Mini). */
    public List<String> tradeBeats() { return tradeBeats; }

    /** Ground the unpacked goods may cover, centred in front of him: {wide, deep} in blocks. */
    public int[] footprint() { return footprint.clone(); }

    /** Getting up from his seat before he walks off from trading (the Mini off his box; 0: he trades standing). */
    public int riseTicks() { return riseTicks; }

    public int signTicks() { return SIGN_TICKS; }

    /** The pack parts his unpack sets out (with every {@code x_} piece but the watch, the stall pieces). */
    public List<String> pieces() { return pieces; }

    /** Plain bones hung under a piece (a box's sides, a chest's body, its goods): drawn with that piece, wherever it is. */
    public Map<String, String> parts() { return parts; }

    /**
     * Bones that hold a piece on his back (the Mid's trunk straps; {@link #WHOLE_PACK}: the pack frame, {@code pack_frame}
     * (tools/merchant/PackFrame.java), held by every piece): on him only while that piece (any piece) is, never on his display (nothing is strapped there). His
     * unpack clip scales them away as the piece (the last piece) leaves him.
     */
    public Map<String, String> ties() { return ties; }

    /** Every clip name the game asks this merchant's animation file for. */
    public List<String> clips() {
        List<String> all = new ArrayList<>(BASE_CLIPS);
        for (StallLayout l : StallLayouts.of(this)) {
            List<String> variants = l.variants().isEmpty() ? java.util.Collections.singletonList(null) : l.variants();
            for (String v : variants)
                all.addAll(List.of(StallLayouts.unpackClip(l, v), StallLayouts.packClip(l, v), StallLayouts.heldClip(l, v)));
        }
        if (riseTicks > 0) all.addAll(List.of("sit_down", "get_up"));
        all.addAll(walkBeats);
        all.addAll(tradeBeats);
        all.addAll(tidyBeats());
        for (StallLayout l : StallLayouts.of(this)) {
            List<String> variants = l.variants().isEmpty() ? java.util.Collections.singletonList(null) : l.variants();
            for (String v : variants) all.add(StallLayouts.tidyNudgeClip(l, v));
        }
        all.addAll(coinClips());
        all.addAll(auctionClips());
        for (MerchantTalk talk : MerchantTalk.values()) {
            all.add(talk.clip());
            if (riseTicks > 0) all.add(talk.clip() + TalkWord.STANDING);
        }
        return all;
    }

    /**
     * Tidying gestures played now and then while nobody is near his counter (docs/features/visitors/
     * 2026-12-19-merchant-rare-item-tidy.plan.md B): {@code tidy_wipe} wipes a free barrel top, {@code tidy_dust} brushes his
     * coat. The Mini trades seated on his box and has no free barrel: dust only. Each layout also has a nudge
     * ({@link StallLayouts#tidyNudgeClip}).
     */
    public List<String> tidyBeats() {
        return this == MINI ? List.of(TIDY_DUST) : List.of(TIDY_WIPE, TIDY_DUST);
    }

    public static final String TIDY_WIPE = "tidy_wipe", TIDY_DUST = "tidy_dust";
    /** The Large's coin flip (two endings) and auction calls (plans 2026-12-19-merchant-coin-flip-pets, -merchant-auction). */
    public static final String COIN_WIN = "beat_coin_win", COIN_LOSE = "beat_coin_lose",
            AUCTION_CALL = "auction_call", AUCTION_SOLD = "auction_sold";

    /** The coin flip's clips: his win (the player lost) and his loss; the Large only. */
    public List<String> coinClips() { return this == LARGE ? List.of(COIN_WIN, COIN_LOSE) : List.of(); }

    /** The auctioneer's calls; the Large only. */
    public List<String> auctionClips() { return this == LARGE ? List.of(AUCTION_CALL, AUCTION_SOLD) : List.of(); }

    /** Walk clip speed for a real ground speed (blocks/s): the steps follow his speed, stretched by {@link #GLIDE} so
     *  his feet glide a little, clamped so he never freezes or races. */
    public double animSpeed(double groundBlocksPerSecond) {
        return Math.max(MIN_ANIM_SPEED, Math.min(MAX_ANIM_SPEED, groundBlocksPerSecond / (walkSpeed * GLIDE)));
    }

    /** The kind of a preview entity type, by its registry path ({@code mini_merchant_preview} etc.). */
    public static MerchantKind byEntityPath(String path) {
        for (MerchantKind k : values()) if (path.equals(k.model + "_preview")) return k;
        throw new IllegalArgumentException("not a merchant preview: " + path);
    }
}
