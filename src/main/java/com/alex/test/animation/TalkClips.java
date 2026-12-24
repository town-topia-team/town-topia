package com.alex.test.animation;

import com.alex.test.DynamicVillages;
import com.alex.test.village.social.TalkMoves;
import com.alex.test.village.social.TalkMoves.Move;
import net.minecraft.resources.Identifier;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.cache.GeckoLibResources;
import software.bernie.geckolib.loading.object.BakedAnimations;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Client: the clips behind the talk states ({@link TalkMoves}), standing and on a chair, as far as the file has them. */
public final class TalkClips {

    /** The animation file as GeckoLib 5 names it: no folder, no ending. */
    public static final String FILE = "talk";
    /** The file itself under the mod's assets, for whoever reads it as plain text (the server does: only the client loads clips). */
    public static final String RESOURCE = "geckolib/animations/" + FILE + ".animation.json";
    private static final Identifier LOCATION = Identifier.fromNamespaceAndPath(DynamicVillages.MODID, FILE);

    private static final Map<VillagerAnimationState, RawAnimation> STANDING = new EnumMap<>(VillagerAnimationState.class);
    private static final Map<VillagerAnimationState, RawAnimation> SEATED = new EnumMap<>(VillagerAnimationState.class);
    private static final Set<String> NAMES = Arrays.stream(Move.values())
            .flatMap(move -> Stream.of(move.clip(), move.seatedClip())).collect(Collectors.toUnmodifiableSet());
    /** The loaded file the two maps are from; a resource reload brings another. */
    @Nullable private static BakedAnimations from;

    /** The clip for a talk state, or null while the file lacks it: then {@link #before} goes for it. */
    @Nullable
    public static RawAnimation clip(VillagerAnimationState state, boolean seated) {
        var cache = GeckoLibResources.getBakedAnimations();
        BakedAnimations baked = cache == null ? null : cache.cache().get(LOCATION);
        if (baked != from) read(baked);
        return (seated ? SEATED : STANDING).get(state);
    }

    private static void read(@Nullable BakedAnimations baked) {
        STANDING.clear();
        SEATED.clear();
        from = baked;
        if (baked == null) return;
        for (Move move : Move.values()) {
            VillagerAnimationState state = move.state();
            if (baked.getAnimation(move.clip()) != null) STANDING.put(state, raw(move, move.clip()));
            if (baked.getAnimation(move.seatedClip()) != null) SEATED.put(state, raw(move, move.seatedClip()));
        }
    }

    /** Whether a clip is one of these, by its name. The visiting merchants have a few of their own that begin the same. */
    public static boolean isTalk(String clip) {
        return NAMES.contains(clip);
    }

    private static RawAnimation raw(Move move, String clip) {
        return move.kind() == TalkMoves.Kind.LISTEN ? RawAnimation.begin().thenLoop(clip) : RawAnimation.begin().thenPlayAndHold(clip);
    }

    /** The gesture talks had before these moves, for a clip that is not there; IDLE: he just stands or sits. */
    public static VillagerAnimationState before(VillagerAnimationState state) {
        return switch (state) {
            case TALK_HELLO, TALK_BYE, PAIR_SHAKE, PAIR_FIVE, PAIR_HUG -> VillagerAnimationState.WAVE;
            case TALK_ASK, TALK_IDEA, TALK_CHAT_A, MIME_BOOK, MIME_MAGIC, MIME_WEATHER, MIME_SOW, MIME_BABY, TALK_LOVE,
                 TALK_GOSSIP -> VillagerAnimationState.THINK;
            case TALK_NO, TALK_PUZZLED, TALK_SORRY, TALK_SAD, TALK_SCARED, TALK_SHOCK, TALK_YUCK, TALK_TIRED, MIME_HUNGRY,
                 MIME_EMPTY, MIME_SLEEP -> VillagerAnimationState.SHRUG;
            case LISTEN_A, LISTEN_B, REACT_NOD, REACT_LAUGH, REACT_GASP, REACT_AWW -> VillagerAnimationState.IDLE;
            default -> VillagerAnimationState.ARM_ON_HIP;
        };
    }

    private TalkClips() {}
}
