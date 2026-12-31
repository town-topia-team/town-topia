package com.alex.test.animation;

import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.druid.DruidMoves;
import com.alex.test.village.villagers.lumberjack.LumberPreviewTree;
import com.alex.test.village.villagers.teacher.TeachMoves;
import software.bernie.geckolib.animation.RawAnimation;

import java.util.List;

/** Work clips for stationary command previews, with lengths from the shipped animation JSON. */
public final class ProfessionAnimationPreview {
    public static final int LOOPS_PER_CLIP = 3;
    public static final float MIN_SPEED = 0.25f;
    public static final float MAX_SPEED = 3f;

    public record Clip(VillagerAnimationState state, RawAnimation animation, double seconds) {
        Clip(VillagerAnimationState state, String name, double seconds) {
            this(state, RawAnimation.begin().thenLoop(name), seconds);
        }

        public int previewTicks(float speed) {
            // The miner: one block, and straight on with the next.
            if (this == MINER_SWING) {
                return Math.max(Math.round(MINER_HITS * MinerSwing.TICKS / speed), MinerSwing.hitTick(MINER_HITS, speed) + 1);
            }
            // One tile or one melon.
            if (clipName().startsWith(FarmMove.PREFIX)) return (int) Math.ceil((seconds * 20.0 + 6) / speed);
            if (blow() != null) return (int) Math.ceil((GuardSwing.CHAIN_BLEND + GuardSwing.CLIP_TICKS + 1) / speed);
            if (GUARD_SHOW.contains(this)) return (int) Math.ceil(seconds * 20.0);
            if (state == VillagerAnimationState.LUMBER_CHOP) return (int) Math.ceil(seconds * 20.0 / speed);
            // One blow, one cut, at the length the butcher's work gives it; the walk with the lead once, hauling as below.
            if (state.isButcherWork() && state != VillagerAnimationState.BUTCHER_LEAD_PULL)
                return (int) Math.ceil(VillagerAnimationState.cycleTicks(state) / speed);
            // One block each, the next move following straight on, as at work.
            if (state.isBuilderWork()) return (int) Math.ceil((seconds * 20.0 + 1) / speed);
            // Each of the Tradesman's once, the next one following straight on, as in a talk.
            if (state.isTrade()) return (int) Math.ceil(
                    (VillagerAnimationState.GESTURE_BLEND_TICKS + VillagerAnimationState.cycleTicks(state)) / speed);
            // The Teacher's once each, straight on from the last where the two meet in the same pose (his list's order).
            if (state.isTeacherWork()) return (int) Math.ceil(((state.isTeacherLesson() && this != TEACHER_CLIPS.getFirst()
                    ? TeachMoves.JOIN : VillagerAnimationState.WORK_BLEND_TICKS) + VillagerAnimationState.cycleTicks(state)) / speed);
            // The druid's moves run into each other as at work; its two rock loops are left at the same spot as there.
            if (state.isDruidWork()) return (int) Math.ceil(DruidMoves.showTicks(state) / speed);
            // The enchanter's moves hang together: each once (the loops twice), at once on to the next.
            if (state.isEnchanterWork()) return (int) Math.ceil((com.alex.test.village.villagers.enchanter.EnchanterMoves.leadIn(state)
                    + (state.isEnchanterLoop() ? 2 : 1) * VillagerAnimationState.cycleTicks(state)) / speed);
            if (state.isClericWork() || state.isClericPatient()) return (int) Math.ceil((VillagerAnimationState.WORK_BLEND_TICKS
                    + (state.isClericLoop() ? 2 : 1) * VillagerAnimationState.cycleTicks(state)) / speed);
            // The Sculptor's once each, a loop twice.
            if (state.isSculptMove()) return (int) Math.ceil((VillagerAnimationState.WORK_BLEND_TICKS
                    + (state.isSculptorLoop() ? 2 : 1) * VillagerAnimationState.cycleTicks(state)) / speed);
            if (state.isRelicBrush()) return (int) Math.ceil((VillagerAnimationState.WORK_BLEND_TICKS + BrushShow.TICKS) / speed);
            // One job, as the working smith does it.
            if (state.isSmithProps() && state != VillagerAnimationState.SMITH_TEND)
                return (int) Math.ceil((VillagerAnimationState.WORK_BLEND_TICKS + seconds * 20.0) / speed);
            return VillagerAnimationState.WORK_BLEND_TICKS + 2
                    + (int) Math.ceil(LOOPS_PER_CLIP * seconds * 20.0 / speed);
        }

        private String clipName() {
            return animation.getAnimationStages().getFirst().animationName();
        }

        /** What the villager's name tag says; a guard's clips by their own names, since most share a state. */
        public String label() {
            return clipName().startsWith(GuardClips.PREFIX) ? clipName().substring(GuardClips.PREFIX.length()).replace('_', ' ')
                    : state.name().toLowerCase(java.util.Locale.ROOT);
        }

        /** The guard's blow this is, or null. */
        @javax.annotation.Nullable
        public GuardSwing blow() {
            for (GuardSwing swing : GuardSwing.values()) if (swing.clip.equals(clipName())) return swing;
            return null;
        }

        /** The guard's shield is up in this one. */
        public boolean shieldUp() { return this == GUARD_CLOSE || this == GUARD_HIGH; }

        /** It is up against arrows, over the brow. */
        public boolean shieldHigh() { return this == GUARD_HIGH; }
    }

    private static final Clip IDLE = new Clip(VillagerAnimationState.IDLE, "mixamo_idle", 9.9333);
    /** A whole little oak each, every chop once; they differ in the ending (LumberPreviewTree.ending, same order). */
    private static final List<Clip> LUMBER_TREES = List.of(lumberTree("lumber_plant_on", 0), lumberTree("lumber_rest", 1),
            lumberTree("lumber_plant", 2), lumberTree("lumber_away", 3));

    private static Clip lumberTree(String lastMove, int index) {
        return new Clip(VillagerAnimationState.LUMBER_CHOP, lastMove,
                LumberPreviewTree.ticks(LumberPreviewTree.ending(index), 1f) / 20.0);
    }

    /** The Relic Hunter at a dig: his brush at each height (another of its four ways each time round, as at work). */
    private static final List<Clip> BRUSH_CLIPS = java.util.stream.Stream.of(VillagerAnimationState.RELIC_BRUSH_LOW,
                    VillagerAnimationState.RELIC_BRUSH_MID, VillagerAnimationState.RELIC_BRUSH_HIGH)
            .map(s -> new Clip(s, BrushShow.clip(s, 0), BrushShow.TICKS / 20.0)).toList();

    /** The Delver at his workshop and with his finds (tools/delver), each named as its state in lower case. */
    private static final List<Clip> DELVER_CLIPS = java.util.Arrays.stream(VillagerAnimationState.values())
            .filter(VillagerAnimationState::isRelicProps)
            .map(s -> new Clip(s, s.name().toLowerCase(java.util.Locale.ROOT), VillagerAnimationState.cycleTicks(s) / 20.0)).toList();

    /** Every kind of job a farmer does, each put together anew as at work (FarmShow). */
    private static final List<Clip> FARM_JOBS = java.util.stream.Stream.of(VillagerAnimationState.TILL, VillagerAnimationState.HARVEST_CHOP,
            VillagerAnimationState.PLANT, VillagerAnimationState.FARM_MEAL, VillagerAnimationState.HARVEST, VillagerAnimationState.FARM_GATHER,
            VillagerAnimationState.PICK_LOW, VillagerAnimationState.PICK_BUSH, VillagerAnimationState.PICK, VillagerAnimationState.PICK_HIGH,
            VillagerAnimationState.FARM_POD_LOW, VillagerAnimationState.FARM_POD, VillagerAnimationState.FARM_POD_HIGH, VillagerAnimationState.FARM_CANE,
            VillagerAnimationState.FARM_COMPOST, VillagerAnimationState.FARM_SCOOP, VillagerAnimationState.FARM_DIP, VillagerAnimationState.FARM_POUR,
            VillagerAnimationState.FARM_BAIL).map(ProfessionAnimationPreview::farmJob).toList();

    /** How long a farmer's job takes in his preview: a tile or a melon, a plant, a few things into the composter, one bucket. */
    public static int farmTicks(VillagerAnimationState state) {
        return switch (state) {
            case TILL, HARVEST_CHOP -> 200;
            case FARM_COMPOST -> 48;
            case FARM_SCOOP -> 32;
            case FARM_DIP, FARM_POUR, FARM_BAIL -> 26;
            default -> 140;
        };
    }

    private static Clip farmJob(VillagerAnimationState state) {
        return new Clip(state, FarmMove.PREFIX + state.name().toLowerCase(java.util.Locale.ROOT), farmTicks(state) / 20.0);
    }

    /** The miner's swing (tools/mine), and how many hits the stone in his preview takes: as many as with an iron pickaxe. */
    private static final Clip MINER_SWING = new Clip(VillagerAnimationState.MINE, MinerSwing.CLIP, MinerSwing.TICKS / 20.0);
    public static final int MINER_HITS = 10;
    private static final Clip CRAFT = new Clip(VillagerAnimationState.CRAFTING, "mixamo_attack_down", 2.2667);
    private static final Clip CRAFT_TABLE = new Clip(VillagerAnimationState.CRAFT_TABLE, "craft_table", 6.0);

    /** The smith's clips in id order (tools/smith), each named as its state in lower case. */
    private static final List<Clip> SMITH_CLIPS = java.util.Arrays.stream(VillagerAnimationState.values())
            .filter(VillagerAnimationState::isSmithProps)
            .map(s -> new Clip(s, s.name().toLowerCase(java.util.Locale.ROOT), VillagerAnimationState.cycleTicks(s) / 20.0))
            .toList();
    /** The Golem Sculptor's clips in id order (tools/sculptor), each named as its state in lower case. */
    private static final List<Clip> SCULPTOR_CLIPS = java.util.Arrays.stream(VillagerAnimationState.values())
            .filter(s -> s.isSculptMove() && s.getId() < VillagerAnimationState.MAGE_WAKING.getId())
            .map(s -> new Clip(s, s.name().toLowerCase(java.util.Locale.ROOT), VillagerAnimationState.cycleTicks(s) / 20.0))
            .toList();
    private static final Clip WASH = new Clip(VillagerAnimationState.WASH, "farmer_wash", 11.2);
    private static final Clip GUARD_READY = new Clip(VillagerAnimationState.GUARD_STANCE, "guard_ready", 3.6);
    private static final Clip GUARD_CLOSE = new Clip(VillagerAnimationState.GUARD_STANCE, "guard_close_hold", 3.6);
    private static final Clip GUARD_HIGH = new Clip(VillagerAnimationState.GUARD_STANCE, "guard_high_hold", 3.6);
    private static final Clip GUARD_CUT_LEFT = blow(GuardSwing.CUT_LEFT);
    /**
     * The guard's and the captain's moves (12-22, tools/guard): the two cuts, the sweep and the cut back, the thrust, the bash,
     * both shields with a blow landing on them, then the duty gestures. They play on his own tracks, as in a fight
     * (NpcEntity.beginGuardPreview); the speed changes the blows only.
     */
    private static final List<Clip> GUARD_SHOW = List.of(GUARD_READY, blow(GuardSwing.CUT_RIGHT), GUARD_CUT_LEFT, GUARD_READY,
            blow(GuardSwing.SWEEP), GUARD_CUT_LEFT, blow(GuardSwing.THRUST), blow(GuardSwing.BASH), GUARD_READY,
            GUARD_CLOSE, GUARD_HIGH, gesture(VillagerAnimationState.KICK, "guard_kick"),
            gesture(VillagerAnimationState.POWER_UP, "guard_cry"), gesture(VillagerAnimationState.SALUTE, "guard_salute"),
            gesture(VillagerAnimationState.LOOK_AROUND, "guard_look"));

    private static Clip blow(GuardSwing swing) {
        return new Clip(VillagerAnimationState.ATTACK, swing.clip, GuardSwing.CLIP_TICKS / 20.0);
    }

    private static Clip gesture(VillagerAnimationState state, String clip) {
        return new Clip(state, clip, VillagerAnimationState.getDuration(state) / 20.0);
    }
    private static final Clip DANCE = new Clip(VillagerAnimationState.DANCE, "rok_dance", 1.8667);
    private static final Clip BASS_PLAY = new Clip(VillagerAnimationState.BASS_PLAY, "bard_bass_play", 3.2);
    private static final Clip BASS_JAM = new Clip(VillagerAnimationState.BASS_JAM, "bard_bass_jam", 3.2);
    private static final Clip VIOLIN_PLAY = new Clip(VillagerAnimationState.VIOLIN_PLAY, "bard_violin_play", 3.2);
    private static final Clip VIOLIN = new Clip(VillagerAnimationState.PLAY_VIOLIN, "bard_violin_walk", 3.2);
    private static final Clip VIOLIN_DANCE = new Clip(VillagerAnimationState.VIOLIN_DANCE, "bard_violin_dance", 2.4);
    private static final Clip FLUTE_PLAY = new Clip(VillagerAnimationState.FLUTE_PLAY, "bard_flute_play", 2.0);
    private static final Clip FLUTE = new Clip(VillagerAnimationState.PLAY_FLUTE, "bard_flute_walk", 3.2);
    private static final Clip FLUTE_DANCE = new Clip(VillagerAnimationState.FLUTE_DANCE, "bard_flute_dance", 3.2);
    private static final Clip GUITAR_PLAY = new Clip(VillagerAnimationState.GUITAR_PLAY, "bard_guitar_play", 4.8);
    private static final Clip GUITAR = new Clip(VillagerAnimationState.PLAY_GUITAR, "bard_guitar_walk", 3.2);
    private static final Clip GUITAR_JAM = new Clip(VillagerAnimationState.GUITAR_JAM, "bard_guitar_jam", 6.4);
    private static final Clip BONGOS_PLAY = new Clip(VillagerAnimationState.BONGOS_PLAY, "bard_bongos_play", 2.5763);
    private static final Clip BONGOS_JAM = new Clip(VillagerAnimationState.BONGOS_JAM, "bard_bongos_jam", 5.1526);
    private static final Clip THINK = new Clip(VillagerAnimationState.THINK, "mixamo_think", 4.2333);
    private static final Clip READ = new Clip(VillagerAnimationState.READ, "lib_calm", 16.0);
    private static final Clip AIM = new Clip(VillagerAnimationState.AIM, "ki_bow_shot", 1.64);
    private static final Clip MAGE_BOLT = new Clip(VillagerAnimationState.MAGE_BOLT, "mixamo_mage_bolt", 2.2);
    private static final Clip MAGE_NOVA = new Clip(VillagerAnimationState.MAGE_NOVA, "mixamo_mage_nova", 2.9667);
    private static final Clip MAGE_CHAIN = new Clip(VillagerAnimationState.MAGE_CHAIN, "mixamo_mage_chain", 2.7);
    private static final Clip MAGE_WARD = new Clip(VillagerAnimationState.MAGE_WARD, "mixamo_mage_ward", 2.2667);
    private static final Clip MAGE_STARFALL =
            new Clip(VillagerAnimationState.MAGE_STARFALL, "mixamo_mage_starfall", 2.1667);
    /**
     * The enchanter's day in order (12-22, tools/enchanter): paper, a binding, reading up, a whole book from laying it out to
     * the seal; then a book with the trance; then a book fitted onto a tool.
     */
    private static final List<Clip> ENCHANTER_CLIPS = java.util.stream.Stream.of(
            VillagerAnimationState.ENCH_PAPER, VillagerAnimationState.ENCH_BIND, VillagerAnimationState.ENCH_PULL,
            VillagerAnimationState.ENCH_STUDY, VillagerAnimationState.ENCH_AHA, VillagerAnimationState.ENCH_LAY_OUT,
            VillagerAnimationState.ENCH_CRUSH, VillagerAnimationState.ENCH_WRITE, VillagerAnimationState.ENCH_REACH,
            VillagerAnimationState.ENCH_WRITE, VillagerAnimationState.ENCH_PAGE, VillagerAnimationState.ENCH_WRITE,
            VillagerAnimationState.ENCH_STRUGGLE, VillagerAnimationState.ENCH_WRITE, VillagerAnimationState.ENCH_SEAL,
            VillagerAnimationState.ENCH_LAY_OUT, VillagerAnimationState.ENCH_CRUSH,
            VillagerAnimationState.ENCH_WRITE, VillagerAnimationState.ENCH_OMEN, VillagerAnimationState.ENCH_WRITE,
            VillagerAnimationState.ENCH_TAKEN, VillagerAnimationState.ENCH_HOLLOW, VillagerAnimationState.ENCH_TWITCH,
            VillagerAnimationState.ENCH_HOLLOW, VillagerAnimationState.ENCH_DROPPED, VillagerAnimationState.ENCH_WRITE,
            VillagerAnimationState.ENCH_TAKEN, VillagerAnimationState.ENCH_HOLLOW, VillagerAnimationState.ENCH_SLAM,
            VillagerAnimationState.ENCH_FIT)
            .map(s -> new Clip(s, s.name().toLowerCase(java.util.Locale.ROOT), VillagerAnimationState.cycleTicks(s) / 20.0))
            .toList();
    /**
     * The cook's clips in id order (tools/chef), each named as its state in lower case and as
     * long as {@link VillagerAnimationState#cycleTicks}.
     */
    private static final List<Clip> COOK_CLIPS = java.util.Arrays.stream(VillagerAnimationState.values())
            .filter(VillagerAnimationState::isCookProps)
            .map(s -> new Clip(s, s.name().toLowerCase(java.util.Locale.ROOT), VillagerAnimationState.cycleTicks(s) / 20.0))
            .toList();
    /**
     * The rancher's clips in id order (tools/rancher), named the same way; the preview's animal is RanchPreviewAnimal's. Then the
     * four of the lead, which it shares with the butcher, on ButcherPreviewAnimal's.
     */
    private static final List<Clip> RANCH_CLIPS = java.util.stream.Stream.concat(
            java.util.Arrays.stream(VillagerAnimationState.values()).filter(VillagerAnimationState::isRanchWork)
                    .map(s -> new Clip(s, s.name().toLowerCase(java.util.Locale.ROOT), VillagerAnimationState.cycleTicks(s) / 20.0)),
            java.util.stream.Stream.of(VillagerAnimationState.BUTCHER_LEAD_ON, VillagerAnimationState.BUTCHER_LEAD_WALK,
                    VillagerAnimationState.BUTCHER_LEAD_PULL, VillagerAnimationState.BUTCHER_LEAD_ON_LOW)
                    .map(ProfessionAnimationPreview::butcherClip))
            .toList();

    /**
     * The butcher's moves (tools/butcher) in the order of its day: the lead, the four kinds of animal, each with a level 50
     * butcher's single stroke after it, then the chopping block and the grindstone. The animal is ButcherPreviewAnimal's.
     */
    private static final List<Clip> BUTCHER_CLIPS = java.util.stream.Stream.of(VillagerAnimationState.BUTCHER_LEAD_ON,
                    VillagerAnimationState.BUTCHER_LEAD_WALK, VillagerAnimationState.BUTCHER_LEAD_PULL,
                    VillagerAnimationState.BUTCHER_LEAD_ON_LOW,
                    VillagerAnimationState.BUTCHER_BLOW_TALL, VillagerAnimationState.BUTCHER_BLOW_TALL,
                    VillagerAnimationState.BUTCHER_CLEAN_COW,
                    VillagerAnimationState.BUTCHER_BLOW_SHEEP, VillagerAnimationState.BUTCHER_BLOW_SHEEP,
                    VillagerAnimationState.BUTCHER_CLEAN_SHEEP,
                    VillagerAnimationState.BUTCHER_BLOW_PIG, VillagerAnimationState.BUTCHER_BLOW_PIG,
                    VillagerAnimationState.BUTCHER_CLEAN_PIG,
                    VillagerAnimationState.BUTCHER_BLOW_CHICKEN, VillagerAnimationState.BUTCHER_BLOW_CHICKEN,
                    VillagerAnimationState.BUTCHER_CLEAN_CHICKEN,
                    VillagerAnimationState.BUTCHER_GATHER, VillagerAnimationState.BUTCHER_STEEL,
                    VillagerAnimationState.BUTCHER_CUT_BIG, VillagerAnimationState.BUTCHER_CUT_CHICKEN,
                    VillagerAnimationState.BUTCHER_FINISH, VillagerAnimationState.BUTCHER_GRIND,
                    VillagerAnimationState.BUTCHER_CHECK_EDGE)
            .map(ProfessionAnimationPreview::butcherClip)
            .toList();

    private static Clip butcherClip(VillagerAnimationState s) {
        String name = s.name().toLowerCase(java.util.Locale.ROOT);
        return new Clip(s, s.isButcherLoop() ? RawAnimation.begin().thenLoop(name) : RawAnimation.begin().thenPlayAndHold(name),
                VillagerAnimationState.cycleTicks(s) / 20.0);
    }

    /**
     * The Builder's moves (tools/builder), as a little job: the plan, a low row on his knee, up again, the wall, the ceiling,
     * the throws, the small things, and a look at it all.
     */
    private static final List<Clip> BUILDER_CLIPS = java.util.stream.Stream.of(VillagerAnimationState.BUILDER_PLAN,
                    VillagerAnimationState.BUILDER_KNEEL_DOWN, VillagerAnimationState.BUILDER_SET_LEFT,
                    VillagerAnimationState.BUILDER_SET_AHEAD, VillagerAnimationState.BUILDER_SET_RIGHT,
                    VillagerAnimationState.BUILDER_SET_BELOW, VillagerAnimationState.BUILDER_STAND_UP,
                    VillagerAnimationState.BUILDER_PRESS_R, VillagerAnimationState.BUILDER_PRESS_L,
                    VillagerAnimationState.BUILDER_PUSH_AHEAD, VillagerAnimationState.BUILDER_PUSH_ABOVE,
                    VillagerAnimationState.BUILDER_HEAVE_R, VillagerAnimationState.BUILDER_HEAVE_L,
                    VillagerAnimationState.BUILDER_TOSS_R, VillagerAnimationState.BUILDER_TOSS_L,
                    VillagerAnimationState.BUILDER_FIX_LOW, VillagerAnimationState.BUILDER_FIX_MID,
                    VillagerAnimationState.BUILDER_FIX_HIGH, VillagerAnimationState.BUILDER_DIG_UP,
                    VillagerAnimationState.BUILDER_KNOCK, VillagerAnimationState.BUILDER_PROUD)
            .map(s -> new Clip(s, RawAnimation.begin().thenPlayAndHold(s.name().toLowerCase(java.util.Locale.ROOT)),
                    VillagerAnimationState.cycleTicks(s) / 20.0))
            .toList();

    /** The druid's work in the order it does it: a whole tree, a bit of a mine, a bit of a Dig Site, then its dance at a crop. */
    private static final List<Clip> DRUID_SHOW = java.util.stream.Stream.concat(DruidMoves.SHOW.stream()
            .map(s -> new Clip(s, s.name().toLowerCase(java.util.Locale.ROOT), VillagerAnimationState.cycleTicks(s) / 20.0)),
            java.util.stream.Stream.of(DANCE)).toList();

    /**
     * The Tradesman's moves (tools/trade): a sale from hello to thanks with every way to praise and to haggle, one that falls
     * through, then what he does alone. They play on his own gesture track, as in a real talk.
     */
    private static final List<Clip> TRADE_CLIPS = java.util.stream.Stream.of(VillagerAnimationState.TRADE_GREET,
                    VillagerAnimationState.TRADE_PRESENT, VillagerAnimationState.TRADE_LISTEN,
                    VillagerAnimationState.TRADE_PRICE, VillagerAnimationState.TRADE_HEART,
                    VillagerAnimationState.TRADE_SECRET, VillagerAnimationState.TRADE_WALKAWAY,
                    VillagerAnimationState.TRADE_PROUD, VillagerAnimationState.TRADE_DEAL,
                    VillagerAnimationState.TRADE_KNOCK, VillagerAnimationState.TRADE_SNIFF,
                    VillagerAnimationState.TRADE_POLISH, VillagerAnimationState.TRADE_DEAL_SHORT,
                    VillagerAnimationState.TRADE_THANKS, VillagerAnimationState.TRADE_NOSALE,
                    VillagerAnimationState.TRADE_RUMMAGE, VillagerAnimationState.TRADE_PAYIN,
                    VillagerAnimationState.TRADE_RUMMAGE_LOW, VillagerAnimationState.TRADE_PAYIN_LOW,
                    VillagerAnimationState.TRADE_LOADUP, VillagerAnimationState.TRADE_WAIT,
                    VillagerAnimationState.TRADE_SORT, VillagerAnimationState.TRADE_LEDGER)
            .map(s -> {
                String name = s.name().toLowerCase(java.util.Locale.ROOT);
                return new Clip(s, s.isTradeLoop() ? RawAnimation.begin().thenLoop(name) : RawAnimation.begin().thenPlayAndHold(name),
                        VillagerAnimationState.cycleTicks(s) / 20.0);
            })
            .toList();

    /** The Cartographer's clips in id order (tools/cartographer), named and as long as the cook's above. */
    private static final List<Clip> CARTO_CLIPS = java.util.Arrays.stream(VillagerAnimationState.values())
            .filter(VillagerAnimationState::isCartoWork)
            .map(s -> new Clip(s, s.name().toLowerCase(java.util.Locale.ROOT), VillagerAnimationState.cycleTicks(s) / 20.0))
            .toList();

    /**
     * The Teacher's moves (tools/teacher): a lesson with every job acted out and the field trip, one straight after the other as
     * in class; then his books, a child, the bell and recess.
     */
    /** The cleric's moves in a fight and at somebody's side, then what the patients do (tools/cleric). */
    private static final List<Clip> CLERIC_CLIPS = java.util.Arrays.stream(VillagerAnimationState.values())
            .filter(s -> s.isClericWork() || s.isClericPatient())
            .map(s -> {
                String name = s.name().toLowerCase(java.util.Locale.ROOT);
                return new Clip(s, s.isClericLoop() ? RawAnimation.begin().thenLoop(name) : RawAnimation.begin().thenPlayAndHold(name),
                        VillagerAnimationState.cycleTicks(s) / 20.0);
            })
            .toList();
    private static final List<Clip> TEACHER_CLIPS = java.util.stream.Stream.of(VillagerAnimationState.TEACH_SHOW,
                    VillagerAnimationState.TEACH_EXPLAIN, VillagerAnimationState.TEACH_POINT, VillagerAnimationState.TEACH_ACT_SWING,
                    VillagerAnimationState.TEACH_TRIP, VillagerAnimationState.TEACH_ACT_SWORD, VillagerAnimationState.TEACH_ACT_BOW,
                    VillagerAnimationState.TEACH_ACT_FOOD, VillagerAnimationState.TEACH_ACT_SMALL, VillagerAnimationState.TEACH_QUESTION,
                    VillagerAnimationState.TEACH_READ_ALOUD, VillagerAnimationState.TEACH_READ_QUIET, VillagerAnimationState.TEACH_MARK,
                    VillagerAnimationState.TEACH_MARK_OWN, VillagerAnimationState.TEACH_LEAN_IN, VillagerAnimationState.TEACH_WAKE,
                    VillagerAnimationState.TEACH_LEAN_IN_STAND, VillagerAnimationState.TEACH_WAKE_STAND,
                    VillagerAnimationState.TEACH_BELL, VillagerAnimationState.TEACH_WATCH, VillagerAnimationState.TEACH_BELL_HOME)
            .map(s -> {
                String name = s.name().toLowerCase(java.util.Locale.ROOT);
                return new Clip(s, s.isTeacherLoop() ? RawAnimation.begin().thenLoop(name) : RawAnimation.begin().thenPlayAndHold(name),
                        VillagerAnimationState.cycleTicks(s) / 20.0);
            })
            .toList();

    private ProfessionAnimationPreview() {}

    /** Core job animations; professions without a dedicated work pose show their existing idle pose. */
    public static List<Clip> clips(Profession profession) {
        return switch (profession) {
            case FARMER -> java.util.stream.Stream.concat(FARM_JOBS.stream(), java.util.stream.Stream.of(WASH)).toList();
            case LUMBERJACK -> LUMBER_TREES;
            case RANCHER -> RANCH_CLIPS;
            case MINER -> List.of(MINER_SWING, CRAFT_TABLE);
            case BLACKSMITH -> SMITH_CLIPS;
            case COOK -> COOK_CLIPS;
            case ENCHANTER -> ENCHANTER_CLIPS;
            case BUTCHER -> BUTCHER_CLIPS;
            case ARCHER -> List.of(AIM);
            case GUARD, CAPTAIN -> GUARD_SHOW;
            case CLERIC -> CLERIC_CLIPS;
            case MAGE -> List.of(MAGE_BOLT, MAGE_NOVA, MAGE_CHAIN, MAGE_WARD, MAGE_STARFALL);
            case RELIC_HUNTER -> java.util.stream.Stream.of(BRUSH_CLIPS, List.of(MINER_SWING), DELVER_CLIPS, List.of(CRAFT_TABLE)).flatMap(List::stream).toList();
            case SCULPTOR -> SCULPTOR_CLIPS;
            case DRUID -> DRUID_SHOW;
            case BARD -> List.of(VIOLIN_PLAY, VIOLIN, VIOLIN_DANCE, FLUTE_PLAY, FLUTE, FLUTE_DANCE, BASS_PLAY, BASS_JAM,
                    GUITAR_PLAY, GUITAR, GUITAR_JAM, BONGOS_PLAY, BONGOS_JAM, DANCE);
            case TEACHER -> TEACHER_CLIPS;
            case CARTOGRAPHER -> CARTO_CLIPS;
            case TRADESMAN -> TRADE_CLIPS;
            case CHILD -> List.of(READ);
            case BUILDER -> BUILDER_CLIPS;
            case NONE -> List.of(IDLE);
            // A job an add-on adds: its standing pose, as for the jobless.
            default -> List.of(IDLE);
        };
    }
}
