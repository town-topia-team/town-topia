package com.alex.test.animation;

public enum VillagerAnimationState {
    IDLE(0),
    WAVE(1),
    EAT(2),
    ATTACK(3),
    WALK(4),
    CHOP(5),
    SITDOWN(6),
    SLEEP_SITTING_DOWN(7),
    SITUP(8),
    SLEEP_LYING_DOWN(9),
    THINK(10),
    ARM_ON_HIP(11),
    SHRUG(12),
    CRAFTING(13),
    /**
     * Working the soil with a hoe. Folded into CHOP before there was a clip for
     * it; the mocap set has one (act_till / mixamo_till), so the state exists and
     * is used by the farmer for its distinct tilling action.
     */
    TILL(14),
    /**
     * Pressing a seed into the soil (farmer_plant_sow, farmer_plant_press, baked in
     * tools/field): a low squat, the fist goes into the soil and the seed stays there.
     * Each job plays one of the two, picked on the client (NpcEntity.plantClip). Also
     * planting cane and berry bushes, and bone meal.
     */
    PLANT(15),
    /**
     * Pulling up a crop that grows in the ground ({@link #farmKind}); grain is {@link #FARM_GATHER}.
     */
    HARVEST(16),
    /**
     * One capture, two jobs. The take is a two-handed overhead hammer swing, which is
     * what mining a block and beating metal on an anvil both look like from outside;
     * they get separate states only so the call sites read as what the villager is
     * doing rather than as a borrowed animation.
     */
    MINE(17),
    FORGE(18),
    /** The cleric and druid dance. */
    DANCE(19),
    /** The hand-keyed salute; WAVE is the mocap cheer. */
    SALUTE(20),
    /** Held chair pose used by the stationary villager spawned with /villager sit. */
    CHAIR_SIT(21),
    /**
     * The violin on the move (bard_violin_walk): head, arms and bow only, over the
     * ordinary walk, so the walk's own torso carries the violin. The violin and bow hang
     * off the hips like the arms do, and the hands were solved onto them
     * (tools/violin/ViolinTool.java). Two bars of 150 BPM, the bow turning on every beat.
     */
    PLAY_VIOLIN(22),
    /** The violin at a stop with "dance at stops" on (bard_violin_dance): Mixamo's Charleston, six beats. */
    VIOLIN_DANCE(23),
    /**
     * The flute played on the move (bard_flute_walk): head and arms only, over the walk's
     * own legs and torso (tools/flute/FluteTool.java). Two bars of 150 BPM.
     */
    PLAY_FLUTE(24),
    /** The flute at a stop with "dance at stops" on (bard_flute_dance): Mixamo's Maraschino Step, eight beats. */
    FLUTE_DANCE(25),
    /** Holding an open book to read, standing or seated; the book prop shows only in this state. */
    READ(26),
    /**
     * Archer shooting: draws, holds at full draw, looses and follows through
     * (ki_bow_shot, base rig); the arrow leaves at {@link #AIM_RELEASE_TICKS}.
     */
    AIM(27),
    /**
     * Farmer picking fruit one block up: the
     * left hand steadies the plant, the shears snip twice, the left hand catches and
     * pockets. Put together from loose pieces ({@link FarmShow}).
     * Also cane one block up, and a cocoa bean set on a log. {@link #PICK_LOW},
     * {@link #PICK_BUSH} and {@link #PICK_HIGH} are the same pick at the feet and two up.
     */
    PICK(28),
    // 29 was the cleric's orb throw (until 12-26); its number stays free.
    /**
     * A defender psyching itself up at the barracks drill (mixamo_power_up,
     * Mixamo's Sword And Shield Power Up): crouches, flexes and roars.
     */
    POWER_UP(30),
    /**
     * A captain's front kick, at its armor stand or into a guard's shield
     * (mixamo_kick, Mixamo's Sword And Shield Kick); lands at {@link #KICK_CONTACT_TICKS}.
     */
    KICK(31),
    /**
     * The tavern kick line, as the dancer with its partner on its RIGHT
     * (mixamo_jazz_pair_r, Mixamo's Jazz Dancing): right arm across the
     * partner's upper back, left arm straight out, kicking in step.
     */
    JAZZ_PAIR_R(32),
    /** The same, as the dancer with its partner on its LEFT (mixamo_jazz_pair_l). */
    JAZZ_PAIR_L(33),
    /**
     * A guard at its post scanning the area (mixamo_look_around, Mixamo's
     * Looking): turns its head and shoulders about 40 degrees to its left, then
     * about 50 to its right, and back. The guard's real view direction follows
     * the head through {@code GuardLookAround}.
     */
    LOOK_AROUND(34),
    /**
     * A guard or captain standing ready with sword and shield between the cuts of a barracks drill
     * (guard_ready, the stance it holds before an enemy). DrillActivity renews it every tick.
     */
    GUARD_STANCE(220),
    /** A guard over somebody who was knocked down: wide and low, shield out, looking left and right (guard_stand_over, looped). */
    GUARD_STAND_OVER(555),
    /**
     * Mage casting an Arcane Bolt (mixamo_mage_bolt, Mixamo's Standing 1H Magic
     * Attack 02): the casting hand winds back past the hip and flicks forward,
     * and the bolt leaves at {@link #BOLT_RELEASE_TICKS}. Bare-handed, like
     * every mage clip: the spell is light gathered in the hands.
     */
    MAGE_BOLT(35),
    /**
     * Frost Nova (mixamo_mage_nova, Standing 2H Magic Area Attack 01): both
     * arms rise and slam down; the nova bursts at {@link #NOVA_RELEASE_TICKS}.
     */
    MAGE_NOVA(36),
    /**
     * Chain Spark (mixamo_mage_chain, Standing 2H Magic Attack 01): both hands
     * draw back and thrust forward; the spark leaves at {@link #CHAIN_RELEASE_TICKS}.
     */
    MAGE_CHAIN(37),
    /**
     * Ward (mixamo_mage_ward, Standing 1H Cast Spell 01): one hand rises
     * calmly; the ward goes out at the top, {@link #WARD_RELEASE_TICKS}.
     */
    MAGE_WARD(38),
    /**
     * Starfall (mixamo_mage_starfall, Standing 2H Cast Spell 01): both arms
     * go up to the sky; the stars are called at {@link #STARFALL_RELEASE_TICKS}.
     */
    MAGE_STARFALL(39),
    /**
     * Enchanter writing a book (mixamo_enchant_weave, Mixamo's Two Hand Spell
     * Casting, the whole take looped): both hands gather and weave in front.
     */
    ENCHANT_WEAVE(40),
    /** A calmer stretch of writing (mixamo_enchant_ponder, Standing Idle 03's first 3.7 s, looped). */
    ENCHANT_PONDER(41),
    /**
     * Book done (mixamo_enchant_finish, Standing 2H Magic Attack 05 from 1.47 s):
     * rises, hands up, one clap at {@link #FINISH_CLAP_TICKS}.
     */
    ENCHANT_FINISH(42),
    /** Trance start (mixamo_enchant_seize, Zombie Agonizing 0.5-2.17 s): grabs the head, doubles over. */
    ENCHANT_SEIZE(43),
    /** Trance hold (mixamo_enchant_trance, a slowed copy of mixamo_mage_starfall): arms to the sky, head back. */
    ENCHANT_TRANCE(44),
    /** Trance end (mixamo_enchant_release, a copy of mixamo_mage_nova from 0.8 s): hands thrust to the ground. */
    ENCHANT_RELEASE(45),
    /**
     * The bard's upright bass (bard_bass_play), played standing: the body is
     * Mixamo's "Guitar Playing" at a calmer sway, the head "Lengthy Head Nod", the
     * hands solved onto the neck and the strings (tools/bass/BassTool.java). Two bars
     * of 150 BPM; the string lets go on every beat, {@link #BASS_BEAT_TICKS} apart.
     */
    BASS_PLAY(46),
    /** The same, livelier: the bass at stops with "dance at stops" on, and in the tavern set (bard_bass_jam). */
    BASS_JAM(47),
    /**
     * The violin played standing (bard_violin_play): the body is Mixamo's "Playing The
     * Violin", the head rests on the chinrest and holds still. At stops with "dance at
     * stops" off, and for the violin serenade.
     */
    VIOLIN_PLAY(48),
    /**
     * The flute played standing (bard_flute_play): the body is Mixamo's "Happy Idle", five
     * beats. At stops with "dance at stops" off.
     */
    FLUTE_PLAY(49),

    /*
     * The Cartographer's clips (tools/cartographer, 12-22), standing; at the table that is the full block right in front
     * of him, on the road and at the post the tile right in front. Everything he holds or has on the table is drawn by
     * client CartographerProps along baked paths, with its clock and id x 10 on the bone pick_item_r (ids 440 to 449 are
     * kept for him). Start each with NpcEntity.startWorkAnimation(state, 1f): the blend in is WORK_BLEND_TICKS.
     */
    /** Out at a survey stop: the spyglass up, a slow sweep, leaning after something, then a hand over the eyes ({@link #CARTO_LOOK_TICKS}, loop). */
    CARTO_LOOK(440),
    /** Right after: the spyglass away, a board on the left arm, two strokes, a long line and a dot ({@link #CARTO_NOTE_TICKS}, once). */
    CARTO_NOTE(441),
    /** Drawing the map at the table with quill and ink ({@link #CARTO_DRAW_TICKS}, loop). */
    CARTO_DRAW(442),
    /** The map is done: held up, rolled, tapped, into the tube on his back ({@link #CARTO_ROLL_TICKS}, once). */
    CARTO_ROLL(443),
    /** Going over the map on the table with a finger ({@link #CARTO_STUDY_TICKS}, loop). */
    CARTO_STUDY(444),
    /** Laying a road one tile ahead: digs and turns the soil, pats it flat; any shovel in his main hand ({@link #CARTO_SHOVEL_TICKS}, loop). */
    CARTO_SHOVEL(445),
    /** Setting a marker post one tile ahead; the fence in his main hand ({@link #CARTO_POST_TICKS}, once). */
    CARTO_POST(446),
    /**
     * The guitar strummed on the move (bard_guitar_walk): head and arms only, over the walk's
     * own legs and torso (tools/guitar/GuitarTool.java). Two bars of 150 BPM.
     */
    PLAY_GUITAR(50),
    /** The guitar at a stop with "dance at stops" on (bard_guitar_jam): Mixamo's bass guitar take, stepping, sixteen beats. */
    GUITAR_JAM(51),
    /** The guitar played standing (bard_guitar_play): Mixamo's calmer "Guitar Playing", twelve beats. */
    GUITAR_PLAY(52),
    /**
     * Working at a crafting table (craft_table, hand keyed in tools/crafting/CraftTool.java):
     * leaning in, a piece from the hip, three taps on the grid, the pieces worked together,
     * two knocks, a look at the result and setting it down; six seconds. Only for crafting
     * tables: everything else that works in place keeps {@link #CRAFTING}.
     */
    CRAFT_TABLE(53),

    /**
     * The farmer washing at a cauldron (farmer_wash, baked from the sketch in
     * tools/wash/farmer-wash-v1.html): sleeves up, a step in, two scoops, water to
     * the face and a head shake, each forearm and the hands scrubbed, a rinse, each
     * boot rubbed on the other calf, a step back, hands shaken dry and wiped on the
     * tunic; 11.2 s, played once and held. The body is drawn 2.5 px nearer the
     * cauldron while leaning in. WashActivity times its splashes to the clip.
     */
    WASH(54),

    /**
     * The lumberjack felling a tree, from sizing it up to planting the next one: a whole row of
     * moves ({@link LumberMove}, animations/lumberjack.animation.json, made in tools/lumber), worked out from
     * one synced number ({@link LumberShow}) and started with {@code NpcEntity.startLumberShow}, never bare.
     * The axe follows the boxless axe_hold bone (HeldItemGeoLayer); the arms were solved
     * onto its handle. The body is drawn turned side-on and about 6 px left of the hitbox,
     * which still faces the trunk. No job plays {@link #CHOP} any more (the rancher did until 12-22).
     */
    LUMBER_CHOP(55),

    /**
     * A farmer of level 50 or more tilling: the same moves as {@link #TILL} ({@link #farmKind}), fewer of them.
     */
    TILL_SKILLED(56),

    /** Picking fruit level with the feet, with the shears ({@link #farmKind}). */
    PICK_LOW(57),

    /**
     * A farmer below {@code FarmerActivity.SKILLED_PICK_LEVEL} picking a berry bush: as
     * {@link #PICK_LOW}, but careful of the thorns.
     */
    PICK_BUSH(58),

    /** Picking fruit two blocks up, on his toes. */
    PICK_HIGH(59),

    /** Cutting a melon or pumpkin off its stem with the axe: {@link FarmShow}. */
    HARVEST_CHOP(60),

    /**
     * The tavern band's bongos (bard_bongos_play), played seated on a low stool with the drums in
     * front of the shins (tools/bongos/BongosTool.java): the right hand on the big drum, the left on
     * the small one, two bars of the band song's 6/8. Clip time 0 is song time 0: BardActivity starts
     * it so it lines up with the song ({@link #BONGOS_PLAY_TICKS}).
     */
    BONGOS_PLAY(68),
    /** The same, joyful (bard_bongos_jam): sways, nods, taps a foot, a right-hand flourish every fourth bar. */
    BONGOS_JAM(69),
    /**
     * Sitting down with the back to a wall (wall_sitdown, baked in tools/wallsleep): slides back
     * onto the seat, knees up and apart, hands over the knees, eyes shut at the end. Held on its
     * last frame, which is wall_sleep's first. Stand on the tile middle, back to the wall.
     */
    WALL_SITDOWN(70),
    /** Asleep against the wall (wall_sleep): slow breathing, head dropped to one side, eyes shut. */
    WALL_SLEEP(71),
    /** Standing up from the wall (wall_situp): eyes open, arms swing forward, up onto the feet. Held. */
    WALL_SITUP(72),

    /** By a campfire in free time, any villager: arms folded, weight shifts, a look down at the fire (cook_camp_wait, 4.0 s loop; ids 73-97 were the cook's first clips, gone since 12-22). */
    COOK_CAMP_WAIT(92),

    // Tavern guests (TavernLife, tools/tavern, 12-19). Played by the gesture controller; NpcEntity.gestureClip picks
    // tavern_<x> on a chair (hips, head, arms and legs, the sit keeps the positions) or tavern_<x>_stand (no legs).
    /** A drink: the elbow leads the tankard up, head back, a swallow, down with a look at it (tavern_sip, 2.6 s once). */
    TAVERN_SIP(99),
    /** Brings the tankard up to the belly, rocks it in the light, an approving nod (tavern_look, 3.5 s once). */
    TAVERN_LOOK(100),
    /** Head back, shoulders bounce, two slaps on the knee (the hip standing), a stamp (tavern_laugh, 3.0 s once). */
    TAVERN_LAUGH(101),
    /** A story: leans in, the free hand shows how big it was, twice, pulls in, ends on a flick (tavern_story, 4.0 s once). */
    TAVERN_STORY(102),
    /** A mood, on a chair only: slides forward, leans back, legs out, the tankard on the belly (tavern_lean_back_in, then the
     *  tavern_lean_back loop, 6 s). TavernLife ends it with TAVERN_LEAN_BACK_END; the duration is only a safety stop. */
    TAVERN_LEAN_BACK(103),
    /** Sits up out of the lean back (tavern_lean_back_out, 1.5 s once). */
    TAVERN_LEAN_BACK_END(104),
    /** A mood, on a chair only: head propped on the left fist, the tankard on the knee, slow blinks (tavern_chin_in, then the
     *  tavern_chin loop, 6 s). Ended with TAVERN_CHIN_END. */
    TAVERN_CHIN(105),
    /** Lifts the head off the hand (tavern_chin_out, 1.3 s once). */
    TAVERN_CHIN_END(106),
    /** Stretch, a big yawn, a shake of the head (tavern_yawn, 3.0 s once). */
    TAVERN_YAWN(107),
    /** On a chair, late: nods off, jerks awake, looks round (tavern_doze, 8.0 s once). */
    TAVERN_DOZE(108),
    /** Cheers on a chair with the friend on the left: lifts the tankard toward them, chin up, a nod, drinks (tavern_cheers_left, 3.6 s). */
    TAVERN_CHEERS_LEFT(109),
    /** The same with the friend on the right (tavern_cheers_right). */
    TAVERN_CHEERS_RIGHT(110),
    /** Cheers to a friend on the chair across (tavern_cheers_across). */
    TAVERN_CHEERS_ACROSS(111),
    /** Standing face to face: the tankards clink in the middle, then both drink (tavern_cheers_stand, 3.6 s). */
    TAVERN_CHEERS_STAND(112),
    /** A song ended: the tankard raised to the room at chin height, the free hand open, a deep drink, the sleeve across the mouth (tavern_toast, 3.6 s). */
    TAVERN_TOAST(113),
    /** Applause: the free hand beats the knee (the hip standing) five times, the tankard lifted on each beat, head nodding (tavern_clap, 2.5 s). */
    TAVERN_CLAP(114),
    /** Standing side-on at a bar counter: the left forearm on the top, hip against it, far foot crossed behind; a look round,
     *  a toe tap and a sip in its 8 s loop (tavern_counter_lean_in_stand, then the tavern_counter_lean_stand loop). TavernLife
     *  ends it with TAVERN_COUNTER_LEAN_END; the duration is only a safety stop. */
    TAVERN_COUNTER_LEAN(115),
    /** Pushes off the counter (tavern_counter_lean_out_stand, 1 s). */
    TAVERN_COUNTER_LEAN_END(116),
    /** A guest walked in: the tankard lifted toward it, chin up, a nod (tavern_raise, 1.5 s). */
    TAVERN_RAISE(117),
    /** R7 arm wrestling, seated across a table: the tankard set down beside the chair, elbows planted, the grip
     *  (tavern_wrestle_lock, 2 s), then the strain (tavern_wrestle_strain loop, 2 s). TavernMoments ends it for both guests
     *  on one tick with WIN / LOSE; the duration is only a safety stop. */
    TAVERN_WRESTLE(118),
    /** Slams the other's hand down to its own left, a fist pump, the tankard picked up again (tavern_wrestle_win, 3 s). */
    TAVERN_WRESTLE_WIN(119),
    /** Forced down to its own right, shakes the hand out, the tankard picked up again (tavern_wrestle_lose, 3 s). */
    TAVERN_WRESTLE_LOSE(120),
    /** R8 dice round a table, seated only (TavernDice switches all players on one tick; durations are safety stops): leans in
     *  over the table, then watches (tavern_dice_in, then a watch loop). */
    TAVERN_DICE_IN(121),
    /** Watching the others throw, after its own throw (tavern_dice_watch or _b, 6 s loops). */
    TAVERN_DICE_WATCH(122),
    /** Rattles the die by the ear, throws it on the table, reads it, picks it up (tavern_dice_throw, 4.6 s). */
    TAVERN_DICE_THROW(123),
    /** The round's winner: the fist pumped three times, a nod to itself (tavern_dice_win, 2.9 s). */
    TAVERN_DICE_WIN(124),
    /** The others: the head back, then down into the hand (tavern_dice_groan, 3.3 s). */
    TAVERN_DICE_GROAN(125),

    /*
     * The cook's work clips (tools/chef/CONTRACT.md, 12-21): real things in his hands and on the block, drawn by client
     * CookProps along baked paths. CookActivity owns them all; CookMoves plans which play when. Each clip carries its own clock and id x 10 on the bone pick_item_r.
     */
    /** The first half of a stew: chops vegetables on a board ({@link #COOK_STEW_CHOP_TICKS}, loop). */
    COOK_STEW_CHOP(126),
    /** The second half: stirs the big bowl on the table ({@link #COOK_STEW_STIR_TICKS}, loop). */
    COOK_STEW_STIR(127),
    /** Bread: leans the heels of both hands into the dough, folds it, turns it (loop). */
    COOK_DOUGH_KNEAD(128),
    /** Cookies, pumpkin pie and sugar: rolls the dough (or the cane) flat with a rolling pin (loop). */
    COOK_DOUGH_ROLL(129),
    /** Golden apple and golden carrot: rubs it bright with a cloth, turns it to the light (loop). */
    COOK_POLISH(130),
    /** Bowls and planks: long knife strokes over the wood, curls fall off (loop). */
    COOK_CARVE(131),
    /** Fuel into the low mouth of a furnace or smoker; in at {@link #COOK_FUEL_IN_AT_TICKS} (once). */
    COOK_FUEL_IN(132),
    /** Food slid into the furnace on a short wooden peel (once). */
    COOK_PEEL_IN(133),
    /** The food out again on the peel, ends on the batch end (once). */
    COOK_PEEL_OUT(134),
    /** Waiting at the heat: bends down for a look inside (once). */
    COOK_HEAT_PEEK(135),
    /** Waiting at the heat or for a busy station: arms folded, a foot taps (loop). */
    COOK_HEAT_STAND(136),
    /** Waiting at a smoker: waves the smoke out of his face (once). */
    COOK_SMOKE_WAVE(137),
    /** Campfire: shakes the frying pan over the fire (loop). */
    COOK_PAN_SHAKE(138),
    /** Campfire: tosses the food over in the pan; starts and ends in the shake's first pose (once). */
    COOK_PAN_FLIP(139),
    /** Last batch of a showpiece: holds it up on a plate with both hands (once). */
    COOK_SHOW_PLATE(190),
    /** The batch after a bonus dish: a taste off the spoon and a chef's kiss (once). */
    COOK_CHEFS_KISS(191),

    /*
     * The smith's clips (tools/smith/CONTRACT.md, ids 180-189 and 192-195), its hammer, tongs and work drawn like the
     * cook's things. Each is a whole job played once and held; the anvil's come with three, two or one set of blows,
     * and SmithClips picks the one nearest to the job's length and paces it to end with the job.
     */
    /** Makes a metal tool: hot bar on the anvil, sets of blows, the finished tool held up. */
    SMITH_MAKE_3(180), SMITH_MAKE_2(181), SMITH_MAKE_1(182),
    /** Light work on a cold piece lying on the anvil: armour, shears, buckets, stone tools. */
    SMITH_LIGHT_3(183), SMITH_LIGHT_2(184), SMITH_LIGHT_1(185),
    /** Breaks an old tool up on the anvil and sweeps up the pieces. */
    SMITH_MELT_3(186), SMITH_MELT_2(187), SMITH_MELT_1(188),
    /** At the smithing table: a diamond piece becomes a netherite one. */
    SMITH_NETHERITE(189),
    /** At the furnace: ore goes in, he tends the fire (loop), the ingot comes out. */
    SMITH_STOKE(192), SMITH_TEND(193), SMITH_TAKE_OUT(194),
    /** Works an enchanted book into a tool on the anvil. */
    SMITH_BOOK(195),

    /*
     * The butcher's clips (tools/butcher/CONTRACT.md, ids 210-219, 221-229; the order here is what isButcherWork and its
     * kin go by, so new ones go in their group). Blows and grindstone: the sword it really holds, turned
     * in its fist by the bone axe_hold (HeldItemGeoLayer). The rest: an empty hand and 3D things drawn along baked paths like
     * the cook's ({@link #isButcherProps}). Played once and held but for the two led-walk ones; ButcherMoves and
     * ButcherActivity own how long they last.
     */
    /** One blow at an animal as tall as a cow, {@link #BUTCHER_BLOW_TICKS} long, landing on tick 13. */
    BUTCHER_BLOW_TALL(210),
    /** A visit to the grindstone, {@link #BUTCHER_GRIND_TICKS} long. */
    BUTCHER_GRIND(211),
    /** One blow at a sheep, timed as {@link #BUTCHER_BLOW_TALL}. */
    BUTCHER_BLOW_SHEEP(212),
    /** One blow at a pig. */
    BUTCHER_BLOW_PIG(213),
    /** One blow at a chicken. */
    BUTCHER_BLOW_CHICKEN(214),
    /** The stroke of a butcher whose every blow is a perfect one (ButcherBalance.alwaysCrit), at a cow. */
    BUTCHER_CLEAN_COW(215),
    BUTCHER_CLEAN_SHEEP(216),
    BUTCHER_CLEAN_PIG(217),
    BUTCHER_CLEAN_CHICKEN(218),
    /** Tries the edge after the grindstone, {@link #BUTCHER_CHECK_TICKS} long. */
    BUTCHER_CHECK_EDGE(219),
    /** Cleaver along the steel before the first cut of a shift. From here on but the led walk: {@link #isButcherProps}. Id 220 is the guard's. */
    BUTCHER_STEEL(229),
    /** Cuts beef, pork or mutton up on the chopping block. */
    BUTCHER_CUT_BIG(221),
    /** Quarters a chicken on the chopping block. */
    BUTCHER_CUT_CHICKEN(222),
    /** Leaves the cleaver standing in the block and wipes its hands: the shift is done. */
    BUTCHER_FINISH(223),
    /** Gathers what the animal dropped off the floor; the drops go at {@link #BUTCHER_GATHER_TAKE}. */
    BUTCHER_GATHER(224),
    /** Puts the lead on a cow or a sheep, rope there from {@link #BUTCHER_LEAD_ON_ROPE} on. */
    BUTCHER_LEAD_ON(225),
    /** Walking with an animal on the lead: only the right arm, the walk keeps the rest (loop). The real lead stays in its hand. */
    BUTCHER_LEAD_WALK(226),
    /** Standing and hauling on the lead of an animal that will not come (loop). */
    BUTCHER_LEAD_PULL(227),
    /** {@link #BUTCHER_LEAD_ON} for a pig or a chicken, crouched. */
    BUTCHER_LEAD_ON_LOW(228),

    /*
     * The druid's clips (tools/druid, ids 140-155): the sapling, the mine's mouth or the Dig Site's rim a block in
     * front of it. DruidMoves lays them out in a step so that a hit ({@link #druidHitTick}) lands as the thing grows;
     * DruidActivity owns how long they last. Crops keep {@link #DANCE}.
     */
    /** Down on one knee at the sapling, the hands round it (once). */
    DRUID_TREE_KNEEL(140),
    /** On its knee, coaxing the sapling up with both hands, a breath at a time (loop). */
    DRUID_TREE_COAX(141),
    /** Leans in and whispers to it, listens (once). */
    DRUID_TREE_WHISPER(142),
    /** Presses the soil down round it, two pats (once). */
    DRUID_TREE_SOIL(143),
    /** Up off its knee, drawing the sapling up between the hands (once). */
    DRUID_TREE_RISE(144),
    /** Pulls the tree up out of the ground hand over hand (loop). */
    DRUID_TREE_DRAW(145),
    /** Arms out like branches, sways in the wind (once). */
    DRUID_TREE_SWAY(146),
    /** Wipes its brow and shakes the hands out (once). */
    DRUID_TREE_BREATHER(147),
    /** Sinks deep and heaves: the tree stands on its hit (once). */
    DRUID_TREE_BURST(148),
    /** Looks the new tree up to its crown, hand on hip, a nod (once). */
    DRUID_TREE_PROUD(149),
    /** Sets its feet wide and feels for the rock with both palms (once). */
    DRUID_MINE_BRACE(150),
    /** Hauls stone up out of the deep hand over hand (loop). */
    DRUID_MINE_HAUL(151),
    /** Winds up and slams the rock shut: the blocks stand on its hit (once). */
    DRUID_MINE_SLAM(152),
    /** Rolls the shoulders, shakes the hands out (once). */
    DRUID_MINE_SHRUG(153),
    /** Scoops earth up from both sides at a pit's rim and lets it pour (loop). */
    DRUID_PIT_SCOOP(154),
    /** Presses the earth down with both palms: the block stands on its hit (once). Ids 140 to here are {@link #isDruidWork}. */
    DRUID_PIT_TAMP(155),

    /*
     * The farmer's own (tools/farm): with PLANT, HARVEST and the picks they say which of his moves he is at ({@link #farmKind});
     * each job is put together anew from loose pieces ({@link FarmShow}).
     */
    /** Bone meal over a growing crop. */
    FARM_MEAL(156),
    /** Ripe grain, gathered in. */
    FARM_GATHER(157),
    /** A cocoa bean pressed onto its log. */
    FARM_POD(158),
    /** Sugar cane snapped off by hand. */
    FARM_CANE(159),
    /** Tipping things into a composter, one every {@link FarmShow#ITEM_TICKS}. */
    FARM_COMPOST(160),
    /** Pressing a full composter down and scooping the bone meal out. */
    FARM_SCOOP(161),
    /** Dipping a bucket at the water, pouring it into a cauldron, and bailing a dirty one out. */
    FARM_DIP(162),
    FARM_POUR(163),
    FARM_BAIL(164),
    /** {@link #FARM_POD} at his feet, and as high as he reaches. */
    FARM_POD_LOW(165),
    FARM_POD_HIGH(166),

    /*
     * The rancher's clips (tools/rancher/CONTRACT.md, ids 200-209): the animal in front of it, real things in its
     * fists, drawn along baked paths like the cook's. All {@link #RANCH_TICKS} long; the job itself happens at the
     * clip's {@link #ranchMoment}. RancherActivity owns how long they last.
     */
    /** Shears a sheep, its left hand in the wool. */
    RANCH_SHEAR(200),
    /** Milks a cow into the pail under its middle. */
    RANCH_MILK(201),
    /** Picks the egg up beside the hen. */
    RANCH_EGG(202),
    /** Holds food out to a cow or a sheep, head on. */
    RANCH_FEED_TALL(203),
    /** The same for a pig, crouched. */
    RANCH_FEED_PIG(204),
    /** The same for a hen: seeds on the open hand. */
    RANCH_FEED_HEN(205),
    /** Brushes a cow for its loose hide. Ids 200 to here are {@link #isRanchWork}. */
    RANCH_BRUSH(206),

    /*
     * The enchanter's clips (tools/enchanter/CONTRACT.md, ids 230-248): a real book, lapis and glyphs drawn along baked
     * paths like the cook's. EnchanterMoves picks the ones from ENCH_PULL to ENCH_SEAL; the client alone picks the
     * trance's, from ENCH_OMEN on (EnchanterTranceClient).
     */
    /** Reading at a shelf: takes a book out and blows the dust off (once). */
    ENCH_PULL(230),
    /** Reads it, a finger on the line, now and then a page over (loop). */
    ENCH_STUDY(231),
    /** Has it: finger up, the book snapped shut and back in the shelf (once). */
    ENCH_AHA(232),
    /** Lets the blank book go over the table; it stays in the air (once). */
    ENCH_LAY_OUT(233),
    /** Crushes the lapis, blows the dust over the book, the book falls open (once). */
    ENCH_CRUSH(234),
    /** Writes in the air over the page (loop; its half way is the same pose, {@link #ENCH_WRITE_LINE_TICKS}). */
    ENCH_WRITE(235),
    /** Catches a word out of the air from the shelves and presses it in (once). */
    ENCH_REACH(236),
    /** Turns the page without touching it (once). */
    ENCH_PAGE(237),
    /** The book bucks and is wrestled still (once). */
    ENCH_STRUGGLE(238),
    /** Slams the finished book shut at {@link #ENCH_SEAL_SHUT_TICKS}, holds it up, tucks it away (once). */
    ENCH_SEAL(239),
    /** Three canes flattened into paper (once, the whole job). */
    ENCH_PAPER(240),
    /** Paper and leather sewn into a book (once, the whole job). */
    ENCH_BIND(241),
    /** A book's writing swept onto a tool, where no forge does it (once, the whole job). */
    ENCH_FIT(242),
    /** Trance: it notices you, the head snaps round (once). */
    ENCH_OMEN(243),
    /** Trance: the book takes it (once). */
    ENCH_TAKEN(244),
    /** Trance: hangs from the book, the hand scribbling by itself (loop). */
    ENCH_HOLLOW(245),
    /** Trance: a shudder, the neck cracks (once). */
    ENCH_TWITCH(246),
    /** Trance: let go, it falls onto its feet and comes to (once). */
    ENCH_DROPPED(247),
    /** Trance: the book is done, slams itself shut at {@link #ENCH_SLAM_SHUT_TICKS}, and it smiles at you (once). */
    ENCH_SLAM(248),

    /*
     * The Builder's clips (tools/builder, ids 260-280): one fitting move for every place a block can go, picked by
     * BuilderMove from where the block really is. The client draws the block itself (client BuilderProps): in his hands,
     * then in its cell. BuilderPoses (server) starts them and ends them.
     */
    /** Down on the right knee, for the low rows (once, held; the kneeling clips follow on). */
    BUILDER_KNEEL_DOWN(260),
    /** Kneeling: a block set on the ground at his left, ahead, at his right (once each). */
    BUILDER_SET_LEFT(261), BUILDER_SET_AHEAD(262), BUILDER_SET_RIGHT(263),
    /** Kneeling: a block let down ahead of him, lower than his feet. */
    BUILDER_SET_BELOW(264),
    /** Up again from the knee. */
    BUILDER_STAND_UP(265),
    /** Chest height: leaned into the wall with his weight. */
    BUILDER_PRESS_R(266), BUILDER_PRESS_L(267),
    /** Just over his head: into the wall ahead, or a ceiling right above him. */
    BUILDER_PUSH_AHEAD(268), BUILDER_PUSH_ABOVE(269),
    /** Higher than he reaches: swung low and thrown up. */
    BUILDER_HEAVE_R(270), BUILDER_HEAVE_L(271),
    /** Too far to reach: an underhand lob. */
    BUILDER_TOSS_R(272), BUILDER_TOSS_L(273),
    /** Small things (a torch, a lantern, a flower), with one hand: on the ground, on the wall, high up. */
    BUILDER_FIX_LOW(274), BUILDER_FIX_MID(275), BUILDER_FIX_HIGH(276),
    /** Breaks a block above him: the tool swung upward. */
    BUILDER_DIG_UP(277),
    /** Reads the plan before an order's first block, knocks on a wall at an inspection, stands back from a finished build. */
    BUILDER_PLAN(278), BUILDER_KNOCK(279), BUILDER_PROUD(280),

    /*
     * The Tradesman's clips (tools/trade, ids 300-322; 323-329 are kept for more of his): the good and his own things
     * drawn along baked paths like the cook's, played on the gesture track. The sale first, TradeMoves picks from it.
     */
    /** Listens to the merchant, the good in his hand: between any two of his moves (looped). */
    TRADE_LISTEN(300),
    /** The big show of the first good. */
    TRADE_PRESENT(301),
    /** Names his price. */
    TRADE_PRICE(302),
    /** The price breaks his heart. */
    TRADE_HEART(303),
    /** Sold: throws the good over, catches the emerald. */
    TRADE_DEAL(304),
    /** The same in short, from the second good on. */
    TRADE_DEAL_SHORT(305),
    /** "At your service!": a sweeping bow, his hands empty. */
    TRADE_GREET(306),
    /** Praises a good: knocks on wood, stone or metal, sniffs at food, polishes anything else. */
    TRADE_KNOCK(307), TRADE_SNIFF(308), TRADE_POLISH(309),
    /** Haggles: behind his hand, thumbs in his straps, or walking away with it. */
    TRADE_SECRET(310), TRADE_PROUD(311), TRADE_WALKAWAY(312),
    /** A bow and a small hop at the end of a talk. */
    TRADE_THANKS(313),
    /** The merchant said no after all. */
    TRADE_NOSALE(314),
    /** At an open barrel: digs a good out, counts his emeralds in. */
    TRADE_RUMMAGE(315), TRADE_PAYIN(316),
    /** Hoists his pack before he sets off. */
    TRADE_LOADUP(317),
    /** Waits for the merchant with folded arms (looped). */
    TRADE_WAIT(318),
    /** Goes through his goods while he waits, writes a sale into his small book. */
    TRADE_SORT(319), TRADE_LEDGER(320),
    /** At an open barrel lying on its side, on his knees: as TRADE_RUMMAGE and TRADE_PAYIN. */
    TRADE_RUMMAGE_LOW(321), TRADE_PAYIN_LOW(322),

    // The Teacher's own moves (tools/teacher, 12-22): clips named like the state in lower case. 361 to 369 are kept for him.
    /** In front of the class with the lesson's thing in his left hand and his stick in the right: holds the thing up. */
    TEACH_SHOW(340),
    /** Explains it, again and again (looped). */
    TEACH_EXPLAIN(341),
    /** Points at somebody in the class. */
    TEACH_POINT(342),
    /** Acts the job out with its thing: a tool, a sword, a bow, food, anything small. */
    TEACH_ACT_SWING(343), TEACH_ACT_SWORD(344), TEACH_ACT_BOW(345), TEACH_ACT_FOOD(346), TEACH_ACT_SMALL(347),
    /** Reads a story aloud and acts it; reads quietly while the class works (looped). */
    TEACH_READ_ALOUD(348), TEACH_READ_QUIET(349),
    /** Marks work at his lectern (looped): with a book of his own on it; {@link #TEACH_MARK_OWN} when one lies there already. */
    TEACH_MARK(350),
    /** Hears a child's question and answers it. */
    TEACH_QUESTION(351),
    /** Beside a child on its chair: helps it, or wakes it from a daydream. */
    TEACH_LEAN_IN(352), TEACH_WAKE(353),
    /** The hand bell: three strokes, or one and a wave goodbye. */
    TEACH_BELL(354), TEACH_BELL_HOME(355),
    /** Watches the children play (looped). */
    TEACH_WATCH(356),
    /** On a field trip: shows the class who works there. */
    TEACH_TRIP(357),
    TEACH_MARK_OWN(358),
    /** The same as {@link #TEACH_WAKE} and {@link #TEACH_LEAN_IN} beside a child that stands. */
    TEACH_WAKE_STAND(359), TEACH_LEAN_IN_STAND(360),

    /** The moves of a talk (tools/talk), one for each thing a bubble can say; what they are and how long: village/social/TalkMoves. */
    TALK_HELLO(380), TALK_BYE(381), TALK_CHAT_A(382), TALK_CHAT_B(383), TALK_ASK(384), TALK_IDEA(385), TALK_PUZZLED(386),
    TALK_YES(387), TALK_NO(388), TALK_LAUGH(389), TALK_ANGRY(390), TALK_SORRY(391), TALK_THANKS(392), TALK_RELIEF(393),
    TALK_LOVE(394), TALK_SAD(395), TALK_SHOCK(396), TALK_SCARED(397), TALK_GOSSIP(398), TALK_PROUD(399), TALK_CHEER(400),
    TALK_YUCK(401), TALK_TIRED(402),
    /** ... the subject, acted out with empty hands. */
    MIME_HUNGRY(403), MIME_EAT(404), MIME_SLEEP(405), MIME_HOUSE(406), MIME_CHOP(407), MIME_DIG(408), MIME_HAMMER(409),
    MIME_EMPTY(410), MIME_SOW(411), MIME_ANIMAL(412), MIME_COINS(413), MIME_BOOK(414), MIME_FIDDLE(415), MIME_SWORD(416),
    MIME_BOW(417), MIME_MAGIC(418), MIME_BANDAGE(419), MIME_MAYOR(420), MIME_BABY(421), MIME_WEATHER(422),
    /** ... and what the other one does meanwhile: two ways of listening (looped), four short answers. */
    LISTEN_A(423), LISTEN_B(424), REACT_NOD(425), REACT_LAUGH(426), REACT_GASP(427), REACT_AWW(428),
    /** ... and what the two do together (village/social/TalkTouch): PAT comforts, PATTED is comforted. */
    PAIR_SHAKE(430), PAIR_FIVE(431), PAIR_PAT(432), PAIR_PATTED(433), PAIR_HUG(434),

    /** A reader in the library (tools/library), at the shelf: looks along it, takes a book out, the wrong one first, puts it back. */
    LIB_BROWSE(450), LIB_PULL_HIGH(451), LIB_PULL_LOW(452), LIB_WRONG(453), LIB_PUT_HIGH(454), LIB_PUT_LOW(455),
    /** ... walks with the shut book: only the left arm, over the walk. */
    LIB_CARRY(456),
    /** ... reads, standing or on a chair (a clip of its own, {@code _sit}); how long, and what follows what: village/brain/LibraryMoves. */
    LIB_SETTLE(457), LIB_CALM(458), LIB_DEEP(459), LIB_EASY(460), LIB_THINK(461), LIB_LOST(462), LIB_STRETCH(463),
    /** ... what is in the book. */
    LIB_FUNNY(464), LIB_SCARY(465), LIB_ADVENTURE(466), LIB_SAD(467), LIB_CLEVER(468), LIB_DULL(469),
    LIB_DONE(470),
    /** ... two on chairs side by side: L toward the reader's own left. SHOW_L goes with LEAN_R. */
    LIB_SHOW_L(471), LIB_SHOW_R(472), LIB_LEAN_L(473), LIB_LEAN_R(474),
    /** ... "shh!" to somebody on its left or right. */
    LIB_SHH_L(475), LIB_SHH_R(476),
    /** ... at the shelf again: a book at its feet that sticks, and gives all at once. It needs the block behind it. */
    LIB_PULL_STUCK(477),
    /** ... LIB_CALM begun at its half, the page turns soon: who stopped there goes on with it (BookReader). */
    LIB_CALM_LATE(478),
    /** ... three small moves: a finger along the line, shifting in the seat, a look round the room. */
    LIB_LINE(503), LIB_SHIFT(504), LIB_ROUND(505),

    /**
     * Asleep in a bed, the other ways to lie (tools/bed; which one when: village/brain/SleepStyle). On the back is
     * {@link #SLEEP_LYING_DOWN}, the id saved worlds know. "Is it asleep in a bed?" asks {@link #isBedSleep()}, never one state.
     */
    BED_SIDE_L(480), BED_SIDE_R(481), BED_CURLED(482), BED_SPRAWL(483), BED_BELLY(484),

    /**
     * Getting out of bed (village/brain/BedMoves; GoHomeActivity runs it). The four BED_WAKE states are played lying in
     * the bed's frame ({@link #isBedWake()}); then, in one tick, the villager stands beside the bed and BED_UP plays
     * standing (BED_UP_LOW after BED_WAKE_LOW, a bed with a block right above it; both: {@link #isBedUp()}). A waking
     * villager is not asleep ({@link #isBedSleep()} is false) but its body still lies in the bed: what draws or moves
     * the body asks {@link #isInBed()}. Id 494 is kept for the yawn on the walk home.
     */
    BED_WAKE(485), BED_WAKE_SPRING(486), BED_WAKE_SLOW(487), BED_UP(489), BED_WAKE_LOW(493), BED_UP_LOW(497),

    /**
     * Getting into bed (bed plan round 6; village/brain/BedMoves, GoHomeActivity runs it). BED_READY or, for a weary
     * one, BED_READY_TIRED plays standing on the tile beside the bed ({@link #isBedReady()}): it ends in a hop. Then,
     * in one tick, the villager lies in the bed and BED_IN plays in the bed's frame: lands sitting, swings back,
     * shuts its eyes. Then it is asleep in tonight's way. BED_IN is a body in a bed ({@link #isInBed()}), not asleep.
     */
    BED_READY(490), BED_READY_TIRED(491), BED_IN(492),

    /**
     * Over the bed's edge (village/brain/BedEdge): out of it (BED_OFF, after a wake move that ends sitting up; one of
     * {@link #isBedUp()}) and into it (BED_ON, after the yawn of BED_READY; {@link #isBedOn()}; BED_LIE_BACK follows in
     * the bed). One per edge: the long side on the sitter's left, on its right, the foot end. The villager stands on
     * its tile the whole time, the clip holds the body over the mattress. BED_WAKE_BRISK: a wake move like BED_WAKE.
     */
    BED_OFF_L(520), BED_OFF_R(521), BED_OFF_F(522), BED_ON_L(523), BED_ON_R(524), BED_ON_F(525), BED_WAKE_BRISK(526),
    /** The same over a long side of a bed with a block right above it: slides out flat after BED_WAKE_LOW, and in, straight to sleep. */
    BED_OFF_LOW_L(527), BED_OFF_LOW_R(528), BED_ON_LOW_L(529), BED_ON_LOW_R(530),

    /**
     * Woken by a scare at night (round 10): BED_JOLT, startled bolt upright in the bed (upright at
     * BedMoves.JOLT_UPRIGHT, then a tail that is held), and BED_LIE_BACK, lying back down from there. Both lie in the
     * bed's frame ({@link #isInBed()}).
     */
    BED_JOLT(488), BED_LIE_BACK(498),
    /** A happy child sitting in its bed gets up on its feet, bounces twice and lands sitting; BED_LIE_BACK follows. */
    BED_BOUNCE(531),
    /** A child's bad dream: sits up, hugs its knees, lies down again, all in its bed. */
    BED_KID_DREAM(532),

    // The Cleric's own moves (tools/cleric, 12-26): clips named like the state in lower case, how long: village/villagers/cleric/ClericMoves.
    /** At the aid post between two jobs: low, a hand on his satchel, his eyes on the fight (looped). */
    CLERIC_READY(533),
    /** Throws a healing bottle: big and overhand, quick from the hip, or with two steps and a hop. */
    CLERIC_THROW_LOB(534), CLERIC_THROW_TOSS(535), CLERIC_THROW_HOP(536),
    /** Waves a hurt one in and drops to a knee; takes him over; wraps the bandage, presses on it (both looped); ties off, sends him back. */
    CLERIC_TEND_CALL(537), CLERIC_TEND_TAKE(538), CLERIC_TEND_WRAP(539), CLERIC_TEND_PRESS(540), CLERIC_TEND_DONE(541),
    /** Turns away and drinks a bottle himself. */
    CLERIC_DRINK(542),
    /** Reads the battle blessing from his book and sweeps his arm at the guards. */
    CLERIC_BLESSING(543),
    /** An arrow hit him: ducks, arms over his head. */
    CLERIC_FLINCH(544),
    /** Holds the totem up in both hands: somebody was saved from death. */
    CLERIC_ANGEL(545),
    /** On his knees over somebody who was knocked down; pulls him up by the arm. */
    CLERIC_RESCUE_WORK(546), CLERIC_RESCUE_UP(547),
    /** The one he tends, any villager: down on a knee, holding still (looped), up again. In step with CLERIC_TEND_*. */
    PATIENT_KNEEL(548), PATIENT_HOLD(549), PATIENT_UP(550),
    /** Knocked down in a fight: falls, props himself up and reaches out (looped), is worked on, is pulled up. In step with CLERIC_RESCUE_*. */
    DOWN_FALL(551), DOWN_HOLD(552), DOWN_TENDED(553), DOWN_UP(554),
    /**
     * His day: at the brewing stand he pours a bottle in, shakes one, smells it, holds it to the light, packs two in his satchel;
     * _HIGH when the stand is one block up. Looks somebody over, hands a bottle over, ends the morning prayer.
     */
    CLERIC_BREW_POUR(556), CLERIC_BREW_POUR_HIGH(557), CLERIC_BREW_SHAKE(558), CLERIC_BREW_SNIFF(559), CLERIC_BREW_LIGHT(560),
    CLERIC_BREW_PACK(561), CLERIC_BREW_PACK_HIGH(562), CLERIC_EXAMINE(563), CLERIC_GIVE(564), CLERIC_PRAYER_BLESS(565),
    /** The one he gives a bottle to, any villager: takes it and drinks it. In step with CLERIC_GIVE. */
    PATIENT_TAKE(566),
    /**
     * In his Infirmary (tools/cleric/Ward.java): at the bedside, the bed on his left, on his right, or from its foot end; hands food over;
     * drops wart and melon in the stand (_HIGH: one block up); a potion on the shelf; throws one at a monster.
     */
    CLERIC_BED_TEND_L(567), CLERIC_BED_TEND_R(568), CLERIC_BED_TEND_F(569), CLERIC_BED_FEED(570),
    CLERIC_BREW_DROP(571), CLERIC_BREW_DROP_HIGH(572), CLERIC_SHELF(573), CLERIC_THROW_HARD(574),
    /** Standing, before a fight: drinks a potion of strength. */
    PATIENT_GULP(575),
    /**
     * Awake in a sick bed ({@link #isPatientInBed()}), all in the bed's frame: lies back from sitting on its edge, looks about, sighs,
     * tries his arm, sits up again; is tended and fed, in step with CLERIC_BED_TEND_* and CLERIC_BED_FEED.
     */
    PATIENT_BED_IN(576), PATIENT_BED_LOOK(577), PATIENT_BED_SIGH(578), PATIENT_BED_TRY(579), PATIENT_BED_OUT(580),
    PATIENT_BED_TENDED_L(581), PATIENT_BED_TENDED_R(582), PATIENT_BED_TENDED_F(583),
    PATIENT_BED_FED_L(584), PATIENT_BED_FED_R(585), PATIENT_BED_FED_F(586),

    /**
     * At home in the evening (rounds 8 and 9; {@link #isHomeMoment()}): standing in front of a fire or a furnace
     * warming its hands, standing at a window looking out, and HOME_TUCK_IN, standing beside the pillow of a child's
     * bed, bent over it to tuck the child in (its own quiet clip, no book). Played once, standing, as a gesture is.
     */
    HOME_WARM(495), HOME_WINDOW(496), HOME_TUCK_IN(499),

    /**
     * Looking at a building ({@code AdmireTownActivity}): nodding up along it, or a step back to see it whole. Played once,
     * standing, on the gesture track (tools/everyday, {@link #ADMIRE_TICKS}).
     */
    ADMIRE_NOD(510), ADMIRE_BACK(511),

    /**
     * Awake by the campfire in the evening (bed plan round 11, tools/bed/CONTRACT.md 9.14; {@link #isCampSeat()};
     * village/visitors/TravelerNight runs it for nomads): sitting down on the ground, the loop sitting there, getting
     * up again. A seat, never a sleep: the eyes stay open, and nothing that means "asleep" lists these. The sleepers'
     * seat is SITDOWN / SLEEP_SITTING_DOWN / SITUP, whose sit-down shuts the eyes.
     */
    CAMP_SITDOWN(500), CAMP_SIT(501), CAMP_SITUP(502),

    /**
     * The Golem Sculptor (tools/sculptor, animations/sculptor.animation.json), square to the block he works on, the middle of his
     * tile one block from its middle. Low, mid, high = the block at his feet, at his chest, over his head. A block of the statue goes in ...
     */
    SCULPT_SET_LOW(600), SCULPT_SET_MID(601), SCULPT_SET_HIGH(602),
    /** ... carving, looped: ways that take turns at each height ... */
    SCULPT_CARVE_LOW_A(603), SCULPT_CARVE_LOW_B(604), SCULPT_CARVE_MID_A(605), SCULPT_CARVE_MID_B(606), SCULPT_CARVE_MID_C(607),
    SCULPT_CARVE_HIGH_A(608), SCULPT_CARVE_HIGH_B(609),
    /** ... a short break between two of those: blows the dust off, steps back and judges, wipes his brow ... */
    SCULPT_PAUSE_LOW(610), SCULPT_PAUSE_MID(611), SCULPT_PAUSE_HIGH(612),
    /** ... mending a golem that sits before him: a plate hammered on (looped), an ingot rubbed into a crack (looped), a pat at the end ... */
    SCULPT_MEND_PLATE(613), SCULPT_MEND_INGOT(614), SCULPT_MEND_PAT(615),
    /** ... before the finished statue. */
    SCULPT_PROUD(616),
    /** A statue wakes: three on one clock, 12.0 s, the golem there at {@link #WAKING_GOLEM_TICKS}. Where their hands are: WakingHands. */
    SCULPTOR_WAKING(617), MAGE_WAKING(618), DRUID_WAKING(619),
    /** Who lends him a hand with a statue, each its own craft, looped (GolemHelpActivity). */
    HELP_SMITH(620), HELP_RUNE(621), HELP_BLESS(622), HELP_HUM(623),
    /** Mending a snow golem, looped: snow patted on with both hands, then stroked smooth. Bare hands, no props. */
    SCULPT_SNOW_PAT(624), SCULPT_SNOW_SMOOTH(625),
    /** Those who work on an upgrade of a golem, looped (GolemFittingActivity): hauls a strap tight, nails a board on, beds moss and plants it. */
    HELP_STRAP(626), HELP_PEG(627), HELP_PLANT(628),
    /** One of the eight round a golem that is to become a Colossus: palms held out to it, looped (ColossusRite). */
    GOLEM_RING(629),
    /** A copper golem before him, down on one knee: dents knocked out (looped), the green scraped off with the chisel (looped). */
    SCULPT_COPPER_KNOCK(630), SCULPT_COPPER_SCRAPE(631),
    /** {@link #SCULPTOR_WAKING} for a statue only two blocks high. */
    SCULPTOR_WAKING_LOW(632),
    /** The Delver brushing earth away: the floor beside him on one knee, a block before his knees, one before his chest ({@link BrushShow}, looped). */
    RELIC_BRUSH_LOW(633), RELIC_BRUSH_MID(634), RELIC_BRUSH_HIGH(635),
    /** The Delver lifts a piece of the old golem out of the ground and holds it up (tools/sculptor, AncientClips). */
    RELIC_LIFT(636),
    /** Golem day: a villager on the rope against a golem (tools/sculptor, TugClips), the golem to his left; the second six with it to his right. */
    TUG_TAKE(637), TUG_HEAVE(638), TUG_DIG(639), TUG_SLIP(640), TUG_LOSE(641), TUG_WIN(642),
    TUG_TAKE_MIRRORED(643), TUG_HEAVE_MIRRORED(644), TUG_DIG_MIRRORED(645), TUG_SLIP_MIRRORED(646), TUG_LOSE_MIRRORED(647), TUG_WIN_MIRRORED(648),
    /** The Delver at the grindstone (tools/delver, {@link DelverShow}): the stone in both hands on the wheel, in three orders, and what came of it. */
    RELIC_GRIND_A(649), RELIC_GRIND_B(650), RELIC_GRIND_C(651), RELIC_GRIND_DONE(652),
    /** At the crafting table: a pot, side by side; and a ladder, flower pot or brick block out of its sticks or bricks. Two ways each. */
    RELIC_POT_A(653), RELIC_POT_B(654), RELIC_CRAFT_A(655), RELIC_CRAFT_B(656),
    /** At the furnace: the clay in, three ways to wait, and a brick out; in and out again for where it stands at the furnace's side. */
    RELIC_KILN_IN(680), RELIC_KILN_WAIT_A(681), RELIC_KILN_WAIT_B(682), RELIC_KILN_WAIT_C(683), RELIC_KILN_OUT(684), RELIC_KILN_IN_SIDE(685), RELIC_KILN_OUT_SIDE(686),
    /** In the pit: something small out of the block, three ways; something rare, two ways. */
    RELIC_FIND_SMALL_A(687), RELIC_FIND_SMALL_B(688), RELIC_FIND_SMALL_C(689), RELIC_FIND_RARE_A(690), RELIC_FIND_RARE_B(691),
    /** Golem day: a child in a snowball contest (tools/sculptor, SnowballClips). */
    SNOW_SCOOP(657), SNOW_OVER(658), SNOW_UNDER(659), SNOW_DODGE(660), SNOW_HIT(661), SNOW_HOP(662),
    /** A worker hands goods down to a copper golem, three ways (tools/sculptor, GoodsClips); they lie in his right hand until it has them. */
    GIVE_GOODS_BOTH(663), GIVE_GOODS_KNEEL(664), GIVE_GOODS_SWING(665),
    /** A snow golem has just put him out (golems release G, 12-30): two ways to get rid of the snow. */
    SNOW_SHIVER(666), SNOW_SHAKE_OFF(667),
    /** On the ground, taken up by an iron golem, in its arms (looped) and laid down again (12-30): a = from behind his back, b = from before him. In step with GolemMove RESCUE_*. */
    DOWN_LIFTED_A(668), DOWN_LIFTED_B(669), DOWN_CARRIED_A(670), DOWN_CARRIED_B(671), DOWN_LAID_A(672), DOWN_LAID_B(673),
    /** Beside its bed: a guard takes a piece of its armor off, or puts it on ({@link #armorPiece()}, village/brain/ArmorDressing; tools/bed). */
    ARMOR_OFF_HEAD(700), ARMOR_OFF_CHEST(701), ARMOR_OFF_LEGS(702), ARMOR_OFF_FEET(703),
    ARMOR_ON_HEAD(704), ARMOR_ON_CHEST(705), ARMOR_ON_LEGS(706), ARMOR_ON_FEET(707),
    /** Beside its bed: a guard leans its shield and sword against the wall, or takes them up again ({@link #gearKind()}, village/brain/BedsideGear; tools/bed). */
    GEAR_DOWN_WALL(708), GEAR_DOWN_FAR(709), GEAR_DOWN_FLOOR(710), GEAR_UP_WALL(711), GEAR_UP_FAR(712), GEAR_UP_FLOOR(713);

    private final int id;

    /** GeckoLib transition used by the shared work controller. */
    public static final int WORK_BLEND_TICKS = 8;

    /** In the clips of the waking: the tick the statue is a golem, from the clip's own time 0 (the blend in, WORK_BLEND_TICKS, comes before it). */
    public static final int WAKING_GOLEM_TICKS = 160;

    /** The butcher's new clips at normal pace, their blend in counted. */
    public static final int BUTCHER_BLOW_TICKS = 28, BUTCHER_BLOW_HIT = 13, BUTCHER_GRIND_TICKS = 80;
    /** The butcher's other clips, each as long as its bake (tools/butcher/CONTRACT.md) with the blend in on top. */
    public static final int BUTCHER_CHECK_TICKS = 56, BUTCHER_STEEL_TICKS = 40, BUTCHER_CUT_BIG_TICKS = 88,
            BUTCHER_CUT_CHICKEN_TICKS = 64, BUTCHER_FINISH_TICKS = 80, BUTCHER_GATHER_TICKS = 40, BUTCHER_LEAD_ON_TICKS = 38;
    /** Ticks into gathering when the drops go, and into putting the lead on when the rope is there: the clips' own moments. */
    public static final int BUTCHER_GATHER_TAKE = 22, BUTCHER_LEAD_ON_ROPE = 23;

    /**
     * Where mixamo_mage_bolt lets the bolt go, in clip ticks after the blend:
     * the hand is back by the hip at 1.00 s and snaps forward fastest at
     * 1.30-1.35 s, coming level with the chest at 1.35 s.
     */
    public static final int BOLT_RELEASE_TICKS = 27;

    // The other mage casts' release frames, in clip ticks after the blend, read
    // off the shipped clips by forward kinematics (tools/mocap/render_anim.py
    // pose(), forearm ends): where the hands do the thing the spell is.

    /** mixamo_mage_nova: both hands come down fastest at 1.23-1.27 s and bottom out at 1.30 s. */
    public static final int NOVA_RELEASE_TICKS = 26;
    /** mixamo_mage_chain: both hands thrust forward fastest at 1.13 s, level with the chest at 1.17 s. */
    public static final int CHAIN_RELEASE_TICKS = 23;
    /** mixamo_mage_ward: the right hand rises fastest at 0.57 s and is highest at 0.87 s. */
    public static final int WARD_RELEASE_TICKS = 17;
    /** mixamo_mage_starfall: both arms rise fastest at 1.23-1.27 s and are highest at 1.50 s. */
    public static final int STARFALL_RELEASE_TICKS = 30;
    /** mixamo_enchant_finish: the hands meet at 0.73 s. */
    public static final int FINISH_CLAP_TICKS = 15;

    /** cook_fuel_in: the fuel goes into the low mouth at 1.40 s. */
    public static final int COOK_FUEL_IN_AT_TICKS = 28;

    /** The new cook clips' lengths: 2.8 s and 2.4 s. Change them here when a clip is baked longer or shorter. */
    public static final int COOK_STEW_CHOP_TICKS = 56, COOK_STEW_STIR_TICKS = 48;
    /** The rest of the new cook clips' lengths, as in tools/chef/CONTRACT.md. A planned wait at the heat is one HEAT_WAIT; arms folded goes on after it, its loop is two. */
    public static final int COOK_DOUGH_KNEAD_TICKS = 56, COOK_DOUGH_ROLL_TICKS = 48, COOK_POLISH_TICKS = 64, COOK_CARVE_TICKS = 52,
            COOK_FUEL_IN_TICKS = 48, COOK_PEEL_IN_TICKS = 48, COOK_PEEL_OUT_TICKS = 52, COOK_HEAT_WAIT_TICKS = 64, COOK_HEAT_STAND_TICKS = 128,
            COOK_PAN_SHAKE_TICKS = 48, COOK_PAN_FLIP_TICKS = 33, COOK_SHOW_PLATE_TICKS = 56, COOK_CHEFS_KISS_TICKS = 48;

    /** ench_write is two lines of this many ticks; between them it is in its first pose again. */
    public static final int ENCH_WRITE_LINE_TICKS = 48;
    /** When the covers meet, in clip ticks after the blend in: ench_seal (1.2 s) and ench_slam (0.6 s), both 3.0 s long. */
    public static final int ENCH_SEAL_SHUT_TICKS = 24, ENCH_SLAM_SHUT_TICKS = 12;
    /** The tap in ench_fit after which the tool is enchanted, in clip ticks. */
    public static final int ENCH_FIT_TAP_TICKS = 73;

    /** builder_plan, builder_knock and builder_proud, as baked (tools/builder): 3.0 s each. */
    public static final int BUILDER_PLAN_TICKS = 60, BUILDER_KNOCK_TICKS = 60, BUILDER_PROUD_TICKS = 60;

    /** How long every ranch clip is: 3.0 s. */
    public static final int RANCH_TICKS = 60;

    /** The Cartographer's clips' lengths. The blend in comes on top, before the clip's first frame. */
    public static final int CARTO_LOOK_TICKS = 200, CARTO_NOTE_TICKS = 80, CARTO_DRAW_TICKS = 120, CARTO_ROLL_TICKS = 72,
            CARTO_STUDY_TICKS = 160, CARTO_SHOVEL_TICKS = 40, CARTO_POST_TICKS = 60;

    // The moments things touch in them, in clip ticks after the blend (add WORK_BLEND_TICKS to count from
    // startWorkAnimation; in a loop, add whole loops).

    /** carto_shovel: the blade digs in and turns the soil at 0.60 s, and pats it flat at 1.60 s. */
    public static final int CARTO_SHOVEL_DIG_TICKS = 12, CARTO_SHOVEL_PAT_TICKS = 32;
    /** carto_post: the post stands on the ground at 0.80 s (the fence block goes there now), the fist knocks on it at 1.60 and 2.00 s. */
    public static final int CARTO_POST_DOWN_TICKS = 16, CARTO_POST_KNOCK_TICKS = 32, CARTO_POST_KNOCK_2_TICKS = 40;
    /** carto_draw: the quill touches the paper at 0.20 s, is in the ink at 2.05 s and he blows the ink dry from 5.00 s. */
    public static final int CARTO_DRAW_PEN_TICKS = 4, CARTO_DRAW_DIP_TICKS = 41, CARTO_DRAW_BLOW_TICKS = 100;
    /** carto_roll: the sheet leaves the table at 0.30 s, is rolled up from 1.50 s, its end taps the table at 2.45 and 2.60 s, and it drops into the tube at 3.30 s. */
    public static final int CARTO_ROLL_LIFT_TICKS = 6, CARTO_ROLL_UP_TICKS = 30, CARTO_ROLL_TAP_TICKS = 49,
            CARTO_ROLL_TAP_2_TICKS = 52, CARTO_ROLL_TUBE_TICKS = 66;

    /**
     * Gesture states (salute, power-up, kick) blend in over this many ticks
     * before their clip starts; matches NpcEntity's gesture controller.
     */
    public static final int GESTURE_BLEND_TICKS = 6;
    /** A tavern mood (lean back, head in hand, counter lean) left running ends after this: past the longest one (the lean, 80 s) and its start. */
    public static final int TAVERN_MOOD_SAFETY_TICKS = 1700;

    /** mixamo_power_up from start to end, its blend in included (2.37 s clip). */
    public static final int POWER_UP_TICKS = GESTURE_BLEND_TICKS + 47;

    /** The power-up's yell: 0.7 s in, as the arms finish throwing out into the roar. */
    public static final int POWER_UP_YELL_TICKS = GESTURE_BLEND_TICKS + 14;

    /** mixamo_look_around from start to end, its blend in included (8 s clip). */
    public static final int LOOK_AROUND_TICKS = GESTURE_BLEND_TICKS + 160;

    /** mixamo_attack_down's length (2.27 s), without its blend: the butcher's chop. */
    public static final int ATTACK_DOWN_TICKS = 45;

    /**
     * Where mixamo_attack_down's blade lands, as a share of the clip: the arm is
     * overhead at 0.67 s, drops fastest from there and is down by 0.80 s.
     */
    public static final float ATTACK_DOWN_CONTACT = 0.80f / 2.2667f;

    /** mixamo_kick from start to end, its blend in included (1.2 s clip). */
    public static final int KICK_TICKS = GESTURE_BLEND_TICKS + 24;

    /** When the kicking foot is out at full reach: 0.6 s into the clip. */
    public static final int KICK_CONTACT_TICKS = GESTURE_BLEND_TICKS + 12;

    /**
     * Where ki_bow_shot lets the string go: the drawing hand is still on frame 21
     * (0.84 s) and has sprung back by frame 22 (0.88 s).
     */
    public static final int AIM_RELEASE_TICKS = 17;

    /** ki_bow_shot's exact length (1.64 s), for following it through loops. */
    public static final float AIM_CLIP_TICKS = 32.8f;

    /**
     * How far ki_bow_shot has drawn the string, as clip ticks -> 0..1: the gap
     * between the two hands in the take, from the hand taking the string (39 cm)
     * to full draw (84 cm). Vanilla's bow shows its middle sprite from 0.65 and
     * the full one from 0.9.
     */
    private static final float[] AIM_DRAW_AT = {2.4f, 3.2f, 4.0f, 4.8f, 5.6f, 6.4f, 7.2f};
    private static final float[] AIM_DRAW = {0f, 0.04f, 0.14f, 0.44f, 0.83f, 0.96f, 1f};

    /** How far the string is drawn {@code clipTicks} into ki_bow_shot, 0..1. */
    public static float aimDraw(float clipTicks) {
        if (clipTicks <= AIM_DRAW_AT[0]) return AIM_DRAW[0];
        for (int i = 1; i < AIM_DRAW_AT.length; i++) {
            if (clipTicks < AIM_DRAW_AT[i]) {
                float u = (clipTicks - AIM_DRAW_AT[i - 1]) / (AIM_DRAW_AT[i] - AIM_DRAW_AT[i - 1]);
                return AIM_DRAW[i - 1] + (AIM_DRAW[i] - AIM_DRAW[i - 1]) * u;
            }
        }
        return 1f;
    }

    VillagerAnimationState(int id) {
        this.id = id;
    }

    public int getId() {
        return id;
    }

    /**
     * Ticks between plucks in the bass clips: 150 BPM, the bard's tempo. The clip
     * lets the string go on its beats at 0.0, 0.4, 0.8 ... s.
     */
    public static final int BASS_BEAT_TICKS = 8;

    /** The bard playing its bass: the bass is drawn and the hands are empty. */
    public boolean isBass() {
        return this == BASS_PLAY || this == BASS_JAM;
    }

    /** The bard playing its violin: violin and bow are drawn and the hands are empty. */
    public boolean isViolin() {
        return this == PLAY_VIOLIN || this == VIOLIN_DANCE || this == VIOLIN_PLAY;
    }

    /** The bard playing its flute: the flute is drawn at the mouth and the hands are empty. */
    public boolean isFlute() {
        return this == PLAY_FLUTE || this == FLUTE_DANCE || this == FLUTE_PLAY;
    }

    /** The bard playing its guitar: the guitar is drawn across the front and the hands are empty. */
    public boolean isGuitar() {
        return this == PLAY_GUITAR || this == GUITAR_JAM || this == GUITAR_PLAY;
    }

    /** The bard at the bongos: seated, the stool and the drums are drawn and the hands are empty. */
    public boolean isBongos() {
        return this == BONGOS_PLAY || this == BONGOS_JAM;
    }

    /**
     * Length of the bongo clips in ticks: 12 and 24 eighths of the band song (0.21469 s an eighth,
     * fitted to the recording). Not whole ticks: the band song is not a whole number of them either.
     */
    public static final float BONGOS_PLAY_TICKS = 51.526f, BONGOS_JAM_TICKS = 103.05f;

    /** A bard clip whose bow strokes, plucks, strums or steps land on the beat: it plays at its own tempo. */
    public boolean isOnTheBeat() {
        return isBass() || isViolin() || isFlute() || isGuitar() || isBongos();
    }

    /**
     * Work, a blow, a shot or a spell aimed at one thing, whose job turns him to it at once ({@code setYRot}). Standing
     * still, the drawn body comes round while the clip blends in; by Minecraft's own rule it would wait half a second
     * for the head first, and the clip began facing the wrong way. The jobs named one by one in
     * {@code NpcEntity.createBodyControl} are not in here.
     */
    public boolean isAimedWork() {
        return switch (this) {
            case ATTACK, CRAFTING, CRAFT_TABLE, MINE, FORGE, PLANT, AIM, LUMBER_CHOP, SALUTE -> true;
            default -> isMageCast() || isCookProps() || isSmithProps() || isCartoWork() || isRelicBrush();
        };
    }

    /** How far a tavern guest's head goes after what he looks at during this clip: 0 where the clip needs it for itself (a drink, a doze). */
    public float tavernLook() {
        return switch (this) {
            case IDLE, CHAIR_SIT, WALK -> 1f;
            case TAVERN_STORY, TAVERN_LAUGH, TAVERN_RAISE, TAVERN_CLAP -> 0.8f;
            default -> 0f;
        };
    }

    /** One of the mage's casts: paced to its release frame, so sadness never slows it. */
    public boolean isMageCast() {
        return this == MAGE_BOLT || this == MAGE_NOVA || this == MAGE_CHAIN
                || this == MAGE_WARD || this == MAGE_STARFALL;
    }

    /** The farmer's picking clips (shears snip, left hand catches): one, two up, at the feet, at a bush. */
    public boolean isFarmerPick() {
        return this == PICK || this == PICK_LOW || this == PICK_BUSH || this == PICK_HIGH;
    }

    /** The blacksmith's clips (tools/smith), whose hammer, tongs and bar the client draws along baked paths (client CookProps). */
    public boolean isSmithProps() {
        return id >= SMITH_MAKE_3.id && id <= SMITH_NETHERITE.id || id >= SMITH_STOKE.id && id <= SMITH_BOOK.id;
    }

    /**
     * The job whose things the client draws along baked paths in this clip (client CookProps: tracks in
     * {@code <job>_props/}, models in {@code models/<job>_prop/}); null for every other clip.
     */
    @javax.annotation.Nullable
    public String propJob() {
        return isCookProps() ? "cook" : isSmithProps() ? "smith" : isRanchWork() ? "rancher"
                : isEnchanterWork() ? "enchanter" : isButcherProps() ? "butcher" : isTrade() ? "trade"
                : isTeacherWork() && this != TEACH_WATCH ? "teacher"
                : isLibraryMove() && this != LIB_BROWSE || this == READ ? "library"
                : isClericProps() ? "cleric"
                : isSculptorProps() ? "sculptor"
                : isRelicProps() ? "relic" : null;
    }

    /** Any clip of tools/sculptor: the Golem Sculptor's own, the Mage's and the Druid's in the waking, his helpers'; and the Delver's at his workshop, played the same way. */
    public boolean isSculptMove() {
        return id >= SCULPT_SET_LOW.id && id <= SCULPTOR_WAKING_LOW.id || this == RELIC_LIFT || isOnARope() || isRelicProps() || isSnowballMove() || isGivingGoods() || isSnowedOn();
    }

    /** Gets rid of the snow a snow golem put him out with. */
    public boolean isSnowedOn() {
        return this == SNOW_SHIVER || this == SNOW_SHAKE_OFF;
    }

    /** Goods in his right hand, down to a copper golem. */
    public boolean isGivingGoods() {
        return id >= GIVE_GOODS_BOTH.id && id <= GIVE_GOODS_SWING.id;
    }

    /** A child throwing snowballs. */
    public boolean isSnowballMove() {
        return id >= SNOW_SCOOP.id && id <= SNOW_HOP.id;
    }

    /** From when to when, in ticks of the clip, there is a ball in the hand; the same moments as in SnowballClips. */
    public boolean hasSnowballAt(float clip) {
        return this == SNOW_SCOOP ? clip >= 27 : (this == SNOW_OVER || this == SNOW_UNDER) && clip < 16;
    }

    /** The Delver at his grindstone, table and furnace or with a find (tools/delver): each plays once, its things along baked paths (client CookProps). */
    public boolean isRelicProps() {
        return id >= RELIC_GRIND_A.id && id <= RELIC_CRAFT_B.id || id >= RELIC_KILN_IN.id && id <= RELIC_FIND_RARE_B.id;
    }

    /** Pulling a rope against a golem. */
    public boolean isOnARope() {
        return id >= TUG_TAKE.id && id <= TUG_WIN_MIRRORED.id;
    }

    /** The same move for one with the golem to his right. */
    public VillagerAnimationState mirroredOnTheRope() {
        return id >= TUG_TAKE.id && id <= TUG_WIN.id ? byId(id + TUG_TAKE_MIRRORED.id - TUG_TAKE.id) : this;
    }

    /** A Sculptor's clip with a hammer, a chisel, a plate or an ingot in it, drawn along baked paths (client CookProps). */
    public boolean isSculptorProps() {
        return id >= SCULPT_CARVE_LOW_A.id && id <= SCULPTOR_WAKING.id && this != SCULPT_MEND_PAT || this == HELP_SMITH || this == HELP_PEG || id >= SCULPT_COPPER_KNOCK.id && id <= SCULPTOR_WAKING_LOW.id;
    }

    /** A Sculptor's clip that loops until something ends it; the others play once and hold their last frame. */
    public boolean isSculptorLoop() {
        return id >= SCULPT_CARVE_LOW_A.id && id <= SCULPT_CARVE_HIGH_B.id || this == SCULPT_MEND_PLATE || this == SCULPT_MEND_INGOT || id >= HELP_SMITH.id && id <= SCULPT_COPPER_SCRAPE.id
                || this == TUG_HEAVE || this == TUG_DIG || this == TUG_HEAVE_MIRRORED || this == TUG_DIG_MIRRORED;
    }

    /** The Sculptor putting a block of the statue in, or a Delver lifting one: a block in both hands (client BuilderProps). */
    public boolean isSculptorSetting() {
        return id >= SCULPT_SET_LOW.id && id <= SCULPT_SET_HIGH.id || this == RELIC_LIFT;
    }

    /** The tick the block is in the world and leaves his hands, from the clip's own time 0 (the blend in comes before it); -1 for the others. */
    public int sculptorBlockTick() {
        return switch (this) {
            case SCULPT_SET_LOW -> 36;   // 1.8000s
            case SCULPT_SET_MID -> 35;   // 1.7500s
            case SCULPT_SET_HIGH -> 39;  // 1.9500s
            default -> -1;
        };
    }

    /** The Delver's brush on a block of earth ({@link BrushShow}). */
    public boolean isRelicBrush() {
        return id >= RELIC_BRUSH_LOW.id && id <= RELIC_BRUSH_HIGH.id;
    }

    /** One of the three figures while a statue wakes. */
    public boolean isWaking() {
        return id >= SCULPTOR_WAKING.id && id <= DRUID_WAKING.id;
    }

    /** Any of the Cleric's own clips (tools/cleric). */
    public boolean isClericWork() {
        return id >= CLERIC_READY.id && id <= CLERIC_RESCUE_UP.id || id >= CLERIC_BREW_POUR.id && id <= CLERIC_PRAYER_BLESS.id
                || id >= CLERIC_BED_TEND_L.id && id <= CLERIC_THROW_HARD.id;
    }

    /** One he works on, whatever that one's job is: on a knee or on the ground. Not in a sick bed: {@link #isPatientInBed()}. */
    public boolean isClericPatient() {
        return id >= PATIENT_KNEEL.id && id <= DOWN_UP.id || this == PATIENT_TAKE || this == PATIENT_GULP || isInGolemsArms();
    }

    /** An iron golem takes him up, carries him or lays him down. */
    public boolean isInGolemsArms() {
        return id >= DOWN_LIFTED_A.id && id <= DOWN_LAID_B.id;
    }

    /** The Cleric and the one he helps move together, or the patient alone on the server's own clock: a sad one keeps the pace too, or the hands miss. */
    public boolean isCareMove() {
        return id >= CLERIC_TEND_CALL.id && id < CLERIC_DRINK.id || isInGolemsArms() || id >= CLERIC_RESCUE_WORK.id && id <= DOWN_UP.id
                || this == CLERIC_GIVE || this == PATIENT_TAKE || this == PATIENT_GULP
                || id >= CLERIC_BED_TEND_L.id && id < CLERIC_BREW_DROP.id || isPatientInBed();
    }

    /** Awake in a sick bed: a body in a bed ({@link #isBedLyingMove()}) with a clip of the Cleric's file. */
    public boolean isPatientInBed() {
        return id >= PATIENT_BED_IN.id && id <= PATIENT_BED_FED_F.id;
    }

    /** A clip of the two above that loops until something ends it; the others play once and hold their last frame. */
    public boolean isClericLoop() {
        return this == CLERIC_READY || this == CLERIC_TEND_WRAP || this == CLERIC_TEND_PRESS || this == PATIENT_HOLD || this == DOWN_HOLD || this == DOWN_CARRIED_A || this == DOWN_CARRIED_B;
    }

    /** The bottle, bandage, book or totem is drawn along the clip's baked path. */
    private boolean isClericProps() {
        return (isClericWork() || isClericPatient() || isPatientInBed()) && this != CLERIC_READY && this != CLERIC_TEND_CALL && this != CLERIC_FLINCH
                && this != CLERIC_RESCUE_UP && this != DOWN_FALL && this != DOWN_HOLD && !isInGolemsArms() && this != CLERIC_EXAMINE && this != CLERIC_PRAYER_BLESS;
    }

    /** A move of a reader with a book from the library (tools/library), at the shelf or with the book. READ shows LIB_CALM's clip. */
    public boolean isLibraryMove() {
        return id >= LIB_BROWSE.id && id <= LIB_CALM_LATE.id || isLibrarySmall();
    }

    /** The small moves of a reader, whose ids lie apart from the others'. */
    private boolean isLibrarySmall() {
        return this == LIB_LINE || this == LIB_SHIFT || this == LIB_ROUND;
    }

    /** A library clip that loops until something ends it; the others play once and hold their last frame. */
    public boolean isLibraryLoop() {
        return this == LIB_BROWSE || this == LIB_CARRY || this == LIB_CALM || this == LIB_CALM_LATE;
    }

    /** Standing square to a bookshelf. */
    public boolean isLibraryShelf() {
        return id >= LIB_BROWSE.id && id <= LIB_PUT_LOW.id || this == LIB_PULL_STUCK;
    }

    /** The book is open and it reads in it or acts out what it read: this time counts as reading. */
    public boolean isReadingPose() {
        return this == READ || this == LIB_CALM_LATE || isLibrarySmall() || id >= LIB_SETTLE.id && id <= LIB_SHH_R.id && this != LIB_DONE;
    }

    /** A move, an answer or the listening of a villager in a talk, alone or with the other one (village/social/TalkMoves). */
    public boolean isTalk() {
        return id >= TALK_HELLO.id && id <= PAIR_HUG.id;
    }

    /** Any of the Teacher's own clips (tools/teacher). */
    public boolean isTeacherWork() {
        return id >= TEACH_SHOW.id && id <= TEACH_LEAN_IN_STAND.id;
    }

    /** A Teacher's clip that loops until something ends it; the others play once and hold their last frame. */
    public boolean isTeacherLoop() {
        return this == TEACH_EXPLAIN || this == TEACH_READ_ALOUD || this == TEACH_READ_QUIET || this == TEACH_MARK
                || this == TEACH_MARK_OWN || this == TEACH_WATCH;
    }

    /**
     * A Teacher's clip that begins and ends (a loop: at its seam) in the pose he explains in, the lesson's thing in his left
     * hand and the stick in his right: one of these follows another without a blend.
     */
    public boolean isTeacherLesson() {
        return id >= TEACH_SHOW.id && id <= TEACH_ACT_SMALL.id || this == TEACH_TRIP;
    }

    /** A Teacher's clip with the lesson's thing in it ({@code NpcEntity.setCookProp}); the others bring a book or a bell of their own. */
    public boolean showsLessonThing() {
        return isTeacherLesson() || this == TEACH_QUESTION;
    }

    /** Any of the Tradesman's own clips (tools/trade), selling or alone. */
    public boolean isTrade() {
        return id >= TRADE_LISTEN.id && id <= TRADE_PAYIN_LOW.id;
    }

    /** A Tradesman's clip that loops until something ends it; the others play once and hold their last frame. */
    public boolean isTradeLoop() {
        return this == TRADE_LISTEN || this == TRADE_WAIT;
    }

    /** Any of the enchanter's own clips, the trance's too; all of them bring their book (client CookProps). */
    public boolean isEnchanterWork() {
        return id >= ENCH_PULL.id && id <= ENCH_SLAM.id;
    }

    /** An enchanter clip that loops; the others play once and hold their last frame. */
    public boolean isEnchanterLoop() {
        return this == ENCH_STUDY || this == ENCH_WRITE || this == ENCH_HOLLOW;
    }

    /** The enchanter at its table, writing a book: from laying it out until just before it is shut. */
    public boolean isEnchanterWriting() {
        return id >= ENCH_LAY_OUT.id && id <= ENCH_STRUGGLE.id;
    }

    /** Writing with the book open in the air before it, which is when a trance can start. */
    public boolean isEnchanterBookOpen() {
        return id >= ENCH_WRITE.id && id <= ENCH_STRUGGLE.id;
    }

    /** Which of the farmer's moves this is, or null. The Builder and others show some of these states too, with clips of their own. */
    @javax.annotation.Nullable
    public FarmMove.Kind farmKind() {
        return switch (this) {
            case TILL, TILL_SKILLED -> FarmMove.Kind.HOE;
            case HARVEST_CHOP -> FarmMove.Kind.AXE;
            case PLANT -> FarmMove.Kind.SOW;
            case FARM_MEAL -> FarmMove.Kind.MEAL;
            case HARVEST -> FarmMove.Kind.ROOT;
            case FARM_GATHER -> FarmMove.Kind.GATHER;
            case PICK_LOW -> FarmMove.Kind.SNIP_LOW;
            case PICK_BUSH -> FarmMove.Kind.THORN;
            case PICK -> FarmMove.Kind.SNIP_MID;
            case PICK_HIGH -> FarmMove.Kind.SNIP_HIGH;
            case FARM_POD -> FarmMove.Kind.POD;
            case FARM_CANE -> FarmMove.Kind.CANE;
            case FARM_POD_LOW -> FarmMove.Kind.POD_LOW;
            case FARM_POD_HIGH -> FarmMove.Kind.POD_HIGH;
            case FARM_COMPOST -> FarmMove.Kind.COMPOST;
            case FARM_SCOOP -> FarmMove.Kind.SCOOP;
            case FARM_DIP -> FarmMove.Kind.DIP;
            case FARM_POUR -> FarmMove.Kind.POUR;
            case FARM_BAIL -> FarmMove.Kind.TIP;
            default -> null;
        };
    }

    /** A farmer at the soil or a plant: tilling, planting, harvesting, picking, cutting a melon. */
    public boolean isFarmWork() {
        return this == TILL || this == TILL_SKILLED || this == PLANT || this == HARVEST
                || this == HARVEST_CHOP || isFarmerPick() || id >= FARM_MEAL.id && id <= FARM_CANE.id
                || this == FARM_POD_LOW || this == FARM_POD_HIGH;
    }

    /** Sitting down against a wall, asleep there, or getting up from it (tools/wallsleep clips). */
    public boolean isWallSleep() {
        return this == WALL_SITDOWN || this == WALL_SLEEP || this == WALL_SITUP;
    }

    /**
     * Sitting awake on the ground by a campfire: sitting down there, the loop, getting up (CAMP_SITDOWN, CAMP_SIT,
     * CAMP_SITUP). Whatever asks "is it seated" (no walking legs, no turning to a player, stood up when the night's
     * poses end) asks this as well as the sleepers' seat; whatever asks "is it asleep" does not.
     */
    public boolean isCampSeat() {
        return this == CAMP_SITDOWN || this == CAMP_SIT || this == CAMP_SITUP;
    }

    /**
     * The clip of a state of the camp seat in animations/bed.animation.json (tools/bed); null for any other state.
     * Shown only when the file has all three (animation/BedClips.camp); else the sit-down and the get-up there were
     * before, with the eyes kept open (client/CampEyes).
     */
    @javax.annotation.Nullable
    public String campClip() {
        return switch (this) {
            case CAMP_SITDOWN -> com.alex.test.village.brain.BedMoves.CAMP_SITDOWN_CLIP;
            case CAMP_SIT -> com.alex.test.village.brain.BedMoves.CAMP_SIT_CLIP;
            case CAMP_SITUP -> com.alex.test.village.brain.BedMoves.CAMP_SITUP_CLIP;
            default -> null;
        };
    }

    /**
     * Asleep lying in a bed, whichever way: on the back ({@link #SLEEP_LYING_DOWN}, which the Mayor and travellers
     * always use) or one of the other five. A new state of a villager lying in its bed goes in here, so that no
     * check forgets it.
     */
    public boolean isBedSleep() {
        return this == SLEEP_LYING_DOWN || id >= BED_SIDE_L.id && id <= BED_BELLY.id;
    }

    /** The state that shows a way to lie in bed. */
    public static VillagerAnimationState bedSleep(com.alex.test.village.brain.SleepStyle.Pose pose) {
        return switch (pose) {
            case BACK -> SLEEP_LYING_DOWN;
            case SIDE_L -> BED_SIDE_L;
            case SIDE_R -> BED_SIDE_R;
            case CURLED -> BED_CURLED;
            case SPRAWL -> BED_SPRAWL;
            case BELLY -> BED_BELLY;
        };
    }

    /**
     * The loop of a way to lie in bed, in animations/bed.animation.json (tools/bed); null for any other state.
     * A game without that clip shows {@code sleep_lying_down} instead (animation/BedClips).
     */
    @javax.annotation.Nullable
    public String bedLoopClip() {
        return switch (this) {
            case SLEEP_LYING_DOWN -> "bed_back";
            case BED_SIDE_L -> "bed_side_l";
            case BED_SIDE_R -> "bed_side_r";
            case BED_CURLED -> "bed_curled";
            case BED_SPRAWL -> "bed_sprawl";
            case BED_BELLY -> "bed_belly";
            default -> null;
        };
    }

    /** Waking up, still lying in the bed's frame: the first half of getting out of bed. */
    public boolean isBedWake() {
        return this == BED_WAKE || this == BED_WAKE_SPRING || this == BED_WAKE_BRISK || this == BED_WAKE_SLOW || this == BED_WAKE_LOW;
    }

    /**
     * The body lies in a bed's frame: asleep ({@link #isBedSleep()}) or in a move played lying there
     * ({@link #isBedLyingMove()}). Whatever draws, holds or moves the body asks this; "is it asleep?" (snoring, the
     * sleeping loops, the pose refresh) asks {@link #isBedSleep()}.
     */
    public boolean isInBed() {
        return isBedSleep() || isBedLyingMove();
    }

    /**
     * A move played once lying in a bed's frame, by a villager that is not asleep: waking up ({@link #isBedWake()}),
     * getting in (BED_IN), startled upright (BED_JOLT), lying back down (BED_LIE_BACK), a child bouncing (BED_BOUNCE).
     * A new move played lying in a
     * bed goes in here, and so into {@link #isInBed()}.
     */
    public boolean isBedLyingMove() {
        return isBedWake() || this == BED_IN || this == BED_JOLT || this == BED_LIE_BACK || this == BED_BOUNCE || this == BED_KID_DREAM
                || isPatientInBed();
    }

    /** Beside its bed, about to get in: the first half of getting into bed (it stands, and ends in a hop). Not a body in a bed. */
    public boolean isBedReady() {
        return this == BED_READY || this == BED_READY_TIRED;
    }

    /** The state that shows a way to get ready for bed. */
    public static VillagerAnimationState bedReady(com.alex.test.village.brain.BedMoves.Ready ready) {
        return ready == com.alex.test.village.brain.BedMoves.Ready.TIRED ? BED_READY_TIRED : BED_READY;
    }

    /** Looking at a building: one of its two moves is on. */
    public boolean isAdmiring() {
        return this == ADMIRE_NOD || this == ADMIRE_BACK;
    }

    /** How long both last: the gesture track's 6 ticks of blend, then the clip's 3.4 s (EverydayClipsTest compares). */
    public static final int ADMIRE_TICKS = 6 + 68;

    /** A moment at home in the evening, played once standing in front of the thing (a fire, a window, a child's bed). */
    public boolean isHomeMoment() {
        return this == HOME_WARM || this == HOME_WINDOW || this == HOME_TUCK_IN;
    }

    /**
     * A move of the bed file played once standing, on the gesture track: the stretch out of bed
     * ({@link #isBedUp()}), getting ready for bed ({@link #isBedReady()}), a home moment ({@link #isHomeMoment()}).
     * Made with empty hands, and each keys the whole body.
     */
    public boolean isBedStandingMove() {
        return isBedUp() || isBedReady() || isBedOn() || isHomeMoment() || isBedsideMove();
    }

    /** A guard beside its bed with its armor ({@link #armorPiece()}) or its shield and sword ({@link #gearKind()}). */
    public boolean isBedsideMove() {
        return armorPiece() != null || gearKind() != null;
    }

    /** Where shield and sword go, or come from, in this move beside the bed; null for any other state. */
    @javax.annotation.Nullable
    public com.alex.test.village.brain.BedsideGear.Kind gearKind() {
        return switch (this) {
            case GEAR_DOWN_WALL, GEAR_UP_WALL -> com.alex.test.village.brain.BedsideGear.Kind.WALL;
            case GEAR_DOWN_FAR, GEAR_UP_FAR -> com.alex.test.village.brain.BedsideGear.Kind.FAR;
            case GEAR_DOWN_FLOOR, GEAR_UP_FLOOR -> com.alex.test.village.brain.BedsideGear.Kind.FLOOR;
            default -> null;
        };
    }

    /** Of the moves with a {@link #gearKind()}: it puts them down. */
    public boolean putsGearDown() {
        return this == GEAR_DOWN_WALL || this == GEAR_DOWN_FAR || this == GEAR_DOWN_FLOOR;
    }

    /** The state that shows shield and sword put down or taken up. */
    public static VillagerAnimationState gearMove(com.alex.test.village.brain.BedsideGear.Kind kind, boolean putsDown) {
        return switch (kind) {
            case WALL -> putsDown ? GEAR_DOWN_WALL : GEAR_UP_WALL;
            case FAR -> putsDown ? GEAR_DOWN_FAR : GEAR_UP_FAR;
            case FLOOR -> putsDown ? GEAR_DOWN_FLOOR : GEAR_UP_FLOOR;
        };
    }

    /** The piece of armor this move takes off or puts on beside the bed; null for any other state. */
    @javax.annotation.Nullable
    public com.alex.test.village.brain.ArmorDressing.Piece armorPiece() {
        return switch (this) {
            case ARMOR_OFF_HEAD, ARMOR_ON_HEAD -> com.alex.test.village.brain.ArmorDressing.Piece.HEAD;
            case ARMOR_OFF_CHEST, ARMOR_ON_CHEST -> com.alex.test.village.brain.ArmorDressing.Piece.CHEST;
            case ARMOR_OFF_LEGS, ARMOR_ON_LEGS -> com.alex.test.village.brain.ArmorDressing.Piece.LEGS;
            case ARMOR_OFF_FEET, ARMOR_ON_FEET -> com.alex.test.village.brain.ArmorDressing.Piece.FEET;
            default -> null;
        };
    }

    /** Of the moves with an {@link #armorPiece()}: it takes it off. */
    public boolean takesArmorOff() {
        return this == ARMOR_OFF_HEAD || this == ARMOR_OFF_CHEST || this == ARMOR_OFF_LEGS || this == ARMOR_OFF_FEET;
    }

    /** The state that shows a piece of armor taken off or put on. */
    public static VillagerAnimationState armorMove(com.alex.test.village.brain.ArmorDressing.Piece piece, boolean takesOff) {
        return switch (piece) {
            case HEAD -> takesOff ? ARMOR_OFF_HEAD : ARMOR_ON_HEAD;
            case CHEST -> takesOff ? ARMOR_OFF_CHEST : ARMOR_ON_CHEST;
            case LEGS -> takesOff ? ARMOR_OFF_LEGS : ARMOR_ON_LEGS;
            case FEET -> takesOff ? ARMOR_OFF_FEET : ARMOR_ON_FEET;
        };
    }

    /**
     * How many ticks a standing move of the bed file eases in from the stand before its own first picture
     * ({@link #isBedStandingMove()}; 0 for any other state). The stretch out of bed is a cut (the hop), the others
     * blend; whoever times one of them waits these ticks and then the clip's ({@link #cycleTicks}).
     */
    public static int bedStandingBlend(VillagerAnimationState state) {
        if (state.isBedReady()) return com.alex.test.village.brain.BedMoves.READY_BLEND;
        if (state.isBedOn()) return com.alex.test.village.brain.BedMoves.ON_BLEND;
        if (state.isHomeMoment()) return com.alex.test.village.brain.BedMoves.HOME_BLEND;
        if (state.armorPiece() != null) return com.alex.test.village.brain.ArmorDressing.BLEND;
        if (state.gearKind() != null) return com.alex.test.village.brain.BedsideGear.BLEND;
        return 0;
    }

    /** The state that shows a way to wake up in bed. */
    public static VillagerAnimationState bedWake(com.alex.test.village.brain.BedMoves.Wake wake) {
        return switch (wake) {
            case NORMAL -> BED_WAKE;
            case SPRING -> BED_WAKE_SPRING;
            case BRISK -> BED_WAKE_BRISK;
            case SLOW -> BED_WAKE_SLOW;
            case LOW -> BED_WAKE_LOW;
        };
    }

    /** Getting out of bed, its place on the tile beside it: the second half of getting up. Not a body in a bed. */
    public boolean isBedUp() {
        return this == BED_UP || this == BED_UP_LOW || this == BED_OFF_L || this == BED_OFF_R || this == BED_OFF_F
                || this == BED_OFF_LOW_L || this == BED_OFF_LOW_R;
    }

    /** Getting into bed over its edge, its place still on the tile: after the yawn, before lying back. Not a body in a bed. */
    public boolean isBedOn() {
        return this == BED_ON_L || this == BED_ON_R || this == BED_ON_F || isBedOnLow();
    }

    /** {@link #isBedOn} under a block right above the bed: it ends flat on the back, eyes shut. */
    public boolean isBedOnLow() {
        return this == BED_ON_LOW_L || this == BED_ON_LOW_R;
    }

    /** The edge of the bed this state goes over, out or in; null for any other state. */
    @javax.annotation.Nullable
    public com.alex.test.village.brain.BedEdge bedEdge() {
        return switch (this) {
            case BED_OFF_L, BED_ON_L, BED_OFF_LOW_L, BED_ON_LOW_L -> com.alex.test.village.brain.BedEdge.LEFT;
            case BED_OFF_R, BED_ON_R, BED_OFF_LOW_R, BED_ON_LOW_R -> com.alex.test.village.brain.BedEdge.RIGHT;
            case BED_OFF_F, BED_ON_F -> com.alex.test.village.brain.BedEdge.FOOT;
            default -> null;
        };
    }

    /** The state that follows a way to wake up, cut to with no blend. {@code edge}: for a wake that sits, the edge it gets out over. */
    public static VillagerAnimationState bedUp(com.alex.test.village.brain.BedMoves.Wake wake,
                                               @javax.annotation.Nullable com.alex.test.village.brain.BedEdge edge) {
        if (wake == com.alex.test.village.brain.BedMoves.Wake.LOW) {
            return edge == com.alex.test.village.brain.BedEdge.LEFT ? BED_OFF_LOW_L
                    : edge == com.alex.test.village.brain.BedEdge.RIGHT ? BED_OFF_LOW_R : BED_UP_LOW;
        }
        if (!wake.sits() || edge == null) return BED_UP;
        return switch (edge) {
            case LEFT -> BED_OFF_L;
            case RIGHT -> BED_OFF_R;
            case FOOT -> BED_OFF_F;
        };
    }

    /** The state of getting into bed over this edge. {@code low}: under a block right above it (a long side only). */
    public static VillagerAnimationState bedOn(com.alex.test.village.brain.BedEdge edge, boolean low) {
        if (low && edge.low()) return edge == com.alex.test.village.brain.BedEdge.LEFT ? BED_ON_LOW_L : BED_ON_LOW_R;
        return switch (edge) {
            case LEFT -> BED_ON_L;
            case RIGHT -> BED_ON_R;
            case FOOT -> BED_ON_F;
        };
    }

    /**
     * The clip of a move around the bed that is played once, in animations/bed.animation.json (tools/bed); null for
     * any other state. A game without that clip: animation/BedClips says what shows instead.
     */
    @javax.annotation.Nullable
    public String bedMoveClip() {
        return switch (this) {
            case BED_WAKE -> com.alex.test.village.brain.BedMoves.Wake.NORMAL.clip;
            case BED_WAKE_SPRING -> com.alex.test.village.brain.BedMoves.Wake.SPRING.clip;
            case BED_WAKE_BRISK -> com.alex.test.village.brain.BedMoves.Wake.BRISK.clip;
            case BED_OFF_L, BED_OFF_R, BED_OFF_F -> bedEdge().offClip;
            case BED_ON_L, BED_ON_R, BED_ON_F -> bedEdge().onClip;
            case BED_OFF_LOW_L, BED_OFF_LOW_R -> bedEdge().offLowClip;
            case BED_ON_LOW_L, BED_ON_LOW_R -> bedEdge().onLowClip;
            case BED_WAKE_SLOW -> com.alex.test.village.brain.BedMoves.Wake.SLOW.clip;
            case BED_WAKE_LOW -> com.alex.test.village.brain.BedMoves.Wake.LOW.clip;
            case BED_UP -> com.alex.test.village.brain.BedMoves.UP_CLIP;
            case BED_UP_LOW -> com.alex.test.village.brain.BedMoves.UP_LOW_CLIP;
            case BED_READY -> com.alex.test.village.brain.BedMoves.Ready.NORMAL.clip;
            case BED_READY_TIRED -> com.alex.test.village.brain.BedMoves.Ready.TIRED.clip;
            case BED_IN -> com.alex.test.village.brain.BedMoves.IN_CLIP;
            case BED_JOLT -> com.alex.test.village.brain.BedMoves.JOLT_CLIP;
            case BED_LIE_BACK -> com.alex.test.village.brain.BedMoves.LIE_BACK_CLIP;
            case BED_BOUNCE -> com.alex.test.village.brain.BedMoves.BOUNCE_CLIP;
            case BED_KID_DREAM -> com.alex.test.village.brain.BedMoves.KID_DREAM_CLIP;
            case HOME_WARM -> com.alex.test.village.brain.BedMoves.HOME_WARM_CLIP;
            case HOME_WINDOW -> com.alex.test.village.brain.BedMoves.HOME_WINDOW_CLIP;
            case HOME_TUCK_IN -> com.alex.test.village.brain.BedMoves.TUCK_IN_CLIP;
            case ARMOR_OFF_HEAD, ARMOR_OFF_CHEST, ARMOR_OFF_LEGS, ARMOR_OFF_FEET, ARMOR_ON_HEAD, ARMOR_ON_CHEST, ARMOR_ON_LEGS, ARMOR_ON_FEET ->
                    com.alex.test.village.brain.ArmorDressing.clip(armorPiece(), takesArmorOff());
            case GEAR_DOWN_WALL, GEAR_DOWN_FAR, GEAR_DOWN_FLOOR, GEAR_UP_WALL, GEAR_UP_FAR, GEAR_UP_FLOOR ->
                    com.alex.test.village.brain.BedsideGear.clip(gearKind(), putsGearDown());
            default -> null;
        };
    }

    /** Any clip of the cook's work, and the campfire wait everyone plays. */
    public boolean isCookWork() {
        return isCookProps() || this == COOK_CAMP_WAIT;
    }

    /** The cook's clips, whose props the client draws along baked paths (client CookProps). */
    public boolean isCookProps() {
        return id >= COOK_STEW_CHOP.id && id <= COOK_PAN_FLIP.id || this == COOK_SHOW_PLATE || this == COOK_CHEFS_KISS;
    }

    /** Any of the Cartographer's own clips, whose things client CartographerProps draws. */
    public boolean isCartoWork() {
        return id >= CARTO_LOOK.id && id <= CARTO_POST.id;
    }

    /** A Cartographer clip that loops; the others play once and hold their last frame. */
    public boolean isCartoLoop() {
        return this == CARTO_LOOK || this == CARTO_DRAW || this == CARTO_STUDY || this == CARTO_SHOVEL;
    }

    /** Any of the butcher's own clips (tools/butcher). By their order above, not by id: the guard's 220 lies among them. */
    public boolean isButcherWork() {
        return compareTo(BUTCHER_BLOW_TALL) >= 0 && compareTo(BUTCHER_LEAD_ON_LOW) <= 0;
    }

    /** The butcher at an animal with its sword: one blow, a perfect one's clean stroke too. */
    public boolean isButcherBlow() {
        return isButcherWork() && this != BUTCHER_GRIND && compareTo(BUTCHER_CLEAN_CHICKEN) <= 0;
    }

    /** The butcher's clips that turn the sword in its fist: the blows, the grindstone, the look at the edge. */
    public boolean isButcherSword() {
        return isButcherWork() && compareTo(BUTCHER_CHECK_EDGE) <= 0;
    }

    /** The butcher's clips whose tools, meat and rope the client draws along baked paths (client CookProps). */
    public boolean isButcherProps() {
        return isButcherWork() && !isButcherSword() && this != BUTCHER_LEAD_WALK;
    }

    /** Putting the lead on an animal: the rope is there from {@link #BUTCHER_LEAD_ON_ROPE} on. */
    public boolean isButcherLeadOn() {
        return this == BUTCHER_LEAD_ON || this == BUTCHER_LEAD_ON_LOW;
    }

    /** The butcher has the cleaver off its belt and in its hand (client VillagerGeoModel hides the one on the belt). */
    public boolean isButcherCleaver() {
        return this == BUTCHER_STEEL || this == BUTCHER_CUT_BIG || this == BUTCHER_CUT_CHICKEN || this == BUTCHER_FINISH;
    }

    /** The butcher's two clips that loop, with an animal on the lead. */
    public boolean isButcherLoop() {
        return this == BUTCHER_LEAD_WALK || this == BUTCHER_LEAD_PULL;
    }

    /** How many times faster than written a clip plays at normal pace: the butcher's blows, so their blend in takes 4 ticks. */
    public float clipPace() {
        return isButcherBlow() ? 2f : 1f;
    }

    /** Any of the druid's own clips, at a tree, a mine or a Dig Site; at a crop it dances ({@link #DANCE}). */
    public boolean isDruidWork() {
        return id >= DRUID_TREE_KNEEL.id && id <= DRUID_PIT_TAMP.id;
    }

    /** A druid clip that loops; the others play once and hold their last frame. */
    public boolean isDruidLoop() {
        return this == DRUID_TREE_COAX || this == DRUID_TREE_DRAW || this == DRUID_MINE_HAUL || this == DRUID_PIT_SCOOP;
    }

    /** The moment a druid's hit lands, in clip ticks from its first frame; -1 for a clip without one. */
    public int druidHitTick() {
        return switch (this) {
            case DRUID_TREE_BURST -> 26;                // 1.3000s
            case DRUID_MINE_SLAM, DRUID_PIT_TAMP -> 22; // 1.1000s
            default -> -1;
        };
    }

    /** Any of the Builder's own clips (tools/builder). */
    public boolean isBuilderWork() {
        return id >= BUILDER_KNEEL_DOWN.id && id <= BUILDER_PROUD.id;
    }

    /** The Builder down on his knee: the clips that follow on from {@link #BUILDER_KNEEL_DOWN}. */
    public boolean isBuilderKneeling() {
        return id >= BUILDER_KNEEL_DOWN.id && id <= BUILDER_SET_BELOW.id;
    }

    /**
     * A Builder clip that ends as his next move begins (upright and at rest, or on his knee), so that one follows on with no
     * blend. Not the get-up, which he walks off from early, nor the moments around the work.
     */
    public boolean builderLeadsOn() {
        return isBuilderWork() && this != BUILDER_STAND_UP && id < BUILDER_PLAN.id;
    }

    /** The Builder putting one block or small thing in its place, which the client draws (client BuilderProps). */
    public boolean isBuilderPlacing() {
        return id >= BUILDER_SET_LEFT.id && id <= BUILDER_FIX_HIGH.id && this != BUILDER_STAND_UP;
    }

    /** The rancher at an animal in its new clips (tools/rancher), whose things the client draws along baked paths. */
    public boolean isRanchWork() {
        return id >= RANCH_SHEAR.id && id <= RANCH_BRUSH.id;
    }

    /**
     * The moment in a ranch clip when the job is done, in clip ticks from its first frame: the wool comes off, the milk
     * or the egg is there, the animal eats. As in tools/rancher/CONTRACT.md; the pictures change at the same frame.
     */
    public int ranchMoment() {
        return switch (this) {
            case RANCH_SHEAR -> 40;
            case RANCH_MILK -> 42;
            case RANCH_EGG -> 30;
            case RANCH_FEED_TALL, RANCH_FEED_PIG, RANCH_FEED_HEN -> 32;
            case RANCH_BRUSH -> 36;
            default -> 0;
        };
    }

    /** A cook clip that loops: the table dishes, the shaken pan, arms folded, the campfire wait. */
    public boolean isCookLoop() {
        return isCookTable() || this == COOK_CAMP_WAIT || this == COOK_HEAT_STAND || this == COOK_PAN_SHAKE;
    }

    /** The cook working a dish at the table (cook_stew_chop .. cook_carve). */
    public boolean isCookTable() {
        return id >= COOK_STEW_CHOP.id && id <= COOK_CARVE.id;
    }

    /** Every state at its id: asked many times per villager and frame. */
    private static final VillagerAnimationState[] BY_ID;
    static {
        int highest = 0;
        for (VillagerAnimationState state : values()) highest = Math.max(highest, state.id);
        BY_ID = new VillagerAnimationState[highest + 1];
        for (VillagerAnimationState state : values()) if (BY_ID[state.id] == null) BY_ID[state.id] = state;
    }

    public static VillagerAnimationState byId(int id) {
        if (id >= 0 && id < BY_ID.length && BY_ID[id] != null) return BY_ID[id];
        return IDLE;
    }

    public static float getDuration(VillagerAnimationState state){
        if (state.isTalk()) return cycleTicks(state) + com.alex.test.village.social.TalkMoves.BLEND_TICKS + 2;
        if (state.isClericWork() || state.isClericPatient()) return Float.POSITIVE_INFINITY; // the cleric who plays them ends them, for both (Tending, ClericSolo)
        if (state.isLibraryMove()) return Float.POSITIVE_INFINITY; // LibraryActivity and BookReader own them
        if (state.isInBed()) return Float.POSITIVE_INFINITY;       // whoever lays it in the bed gets it up again
        if (state.isCampSeat()) return Float.POSITIVE_INFINITY;    // TravelerNight sits it down and gets it up again
        // GoHomeActivity ends the stretch beside the bed after BedMoves.UP ticks; this only catches one nobody ends.
        if (state == BED_UP) return com.alex.test.village.brain.BedMoves.UP + 10;
        if (state == BED_UP_LOW) return com.alex.test.village.brain.BedMoves.UP_LOW + 10;
        if (state.isBedUp()) return com.alex.test.village.brain.BedMoves.OFF + 10;
        // Getting ready for bed: GoHomeActivity lays it in the bed after the blend and the clip; a home moment:
        // whoever started it ends it then. This only catches one nobody ends (each ends as the stand, or in the hop).
        // A child climbs in for longer than the state's own ticks.
        if (state.isBedOn()) return com.alex.test.village.brain.BedMoves.onTicks(true, state.isBedOnLow()) + 10;
        if (state.isBedReady() || state.isHomeMoment() || state.isBedsideMove()) return bedStandingBlend(state) + cycleTicks(state) + 10;
        if (state.isAdmiring()) return ADMIRE_TICKS;
        if (state.isSculptMove() || state.isRelicBrush()) return Float.POSITIVE_INFINITY; // whoever plays them ends them
        switch (state){
            case CARTO_LOOK, CARTO_NOTE, CARTO_DRAW, CARTO_ROLL, CARTO_STUDY, CARTO_SHOVEL, CARTO_POST -> {
                return Float.POSITIVE_INFINITY; } // CartographerActivity owns them
            case IDLE -> {
                return Float.POSITIVE_INFINITY;
            }
            case EAT -> {
                return Float.POSITIVE_INFINITY; // EatActivity manages its own lifetime
            }
            case WAVE -> {
                // mixamo_cheer is 2.9 s (58 ticks) plus the 6-tick blend in. The clip
                // is held on its last frame, which has both arms up, so any longer
                // and the villager froze with its hands in the air.
                return 64;
            }
            case SALUTE -> {
                return 60; // 3 s: 1 s to raise the hand, then held
            }
            case ATTACK -> {
                return 30;
            }
            case WALK -> {
                return Float.POSITIVE_INFINITY;
            }
            case CHOP, RANCH_SHEAR, RANCH_MILK, RANCH_EGG, RANCH_FEED_TALL, RANCH_FEED_PIG, RANCH_FEED_HEN, RANCH_BRUSH -> {
                // Whoever plays them ends them (RancherActivity the ranch ones). CHOP used to end after 20 ticks, a third into its first swing.
                return Float.POSITIVE_INFINITY;
            }
            case LUMBER_CHOP -> {
                // ChopTreeActivity renews it every tick; it ends by itself soon after nobody does.
                return 40;
            }
            case TILL, TILL_SKILLED -> {
                return Float.POSITIVE_INFINITY; // FarmerActivity owns the full work bout
            }
            case SITDOWN, SITUP, SLEEP_SITTING_DOWN, SLEEP_LYING_DOWN, CHAIR_SIT,
                 WALL_SITDOWN, WALL_SLEEP, WALL_SITUP -> {
                return Float.POSITIVE_INFINITY;
            }
            case MINE, FORGE -> { return 60; }   // 3 s
            case DANCE       -> { return 60; }   // 3 s
            case PLAY_VIOLIN, VIOLIN_DANCE, VIOLIN_PLAY, PLAY_FLUTE, FLUTE_DANCE, FLUTE_PLAY,
                 PLAY_GUITAR, GUITAR_JAM, GUITAR_PLAY -> {
                return Float.POSITIVE_INFINITY;
            }
            case PLANT, HARVEST, PICK, PICK_LOW, PICK_BUSH, PICK_HIGH, HARVEST_CHOP, FARM_MEAL, FARM_GATHER, FARM_POD, FARM_CANE,
                 FARM_COMPOST, FARM_SCOOP, FARM_DIP, FARM_POUR, FARM_BAIL, FARM_POD_LOW, FARM_POD_HIGH -> {
                return Float.POSITIVE_INFINITY; // FarmerActivity owns the full work bout
            }
            case THINK       -> { return 70; }   // 3.5 s
            // the clip and the 6-tick blend in; held on its last frame, which is the sitting or standing pose
            case TAVERN_SIP   -> { return 52 + GESTURE_BLEND_TICKS; }
            case TAVERN_LOOK  -> { return 70 + GESTURE_BLEND_TICKS; }
            case TAVERN_LAUGH -> { return 60 + GESTURE_BLEND_TICKS; }
            case TAVERN_STORY -> { return 80 + GESTURE_BLEND_TICKS; }
            case TAVERN_YAWN  -> { return 60 + GESTURE_BLEND_TICKS; }
            case TAVERN_DOZE  -> { return 160 + GESTURE_BLEND_TICKS; }
            case TAVERN_CHEERS_LEFT, TAVERN_CHEERS_RIGHT, TAVERN_CHEERS_ACROSS, TAVERN_CHEERS_STAND -> { return 72 + GESTURE_BLEND_TICKS; }
            case TAVERN_TOAST -> { return 72 + GESTURE_BLEND_TICKS; }
            case TAVERN_CLAP -> { return 50 + GESTURE_BLEND_TICKS; }
            case TAVERN_COUNTER_LEAN -> { return TAVERN_MOOD_SAFETY_TICKS; }
            case TAVERN_COUNTER_LEAN_END -> { return 20 + GESTURE_BLEND_TICKS; }
            case TAVERN_RAISE -> { return 30 + GESTURE_BLEND_TICKS; }
            // the bout ends it (at most 2 s lock + 10 s strain); this only stops one it lost track of
            case TAVERN_WRESTLE -> { return 300; }
            case TAVERN_WRESTLE_WIN, TAVERN_WRESTLE_LOSE -> { return 60 + GESTURE_BLEND_TICKS; }
            // the dice game switches these itself; this only stops one it lost track of
            case TAVERN_DICE_IN, TAVERN_DICE_WATCH -> { return 600; }
            case TAVERN_DICE_THROW, TAVERN_DICE_WIN, TAVERN_DICE_GROAN -> { return 160; }
            case TAVERN_LEAN_BACK_END -> { return 30 + GESTURE_BLEND_TICKS; }
            case TAVERN_CHIN_END      -> { return 26 + GESTURE_BLEND_TICKS; }
            // TavernLife ends a mood (20-60 s) itself; this only stops one it lost track of
            case TAVERN_LEAN_BACK, TAVERN_CHIN -> { return TAVERN_MOOD_SAFETY_TICKS; }
            case ARM_ON_HIP  -> { return 80; }   // 4 s
            case SHRUG       -> { return 40; }   // 2 s
            case CRAFTING, CRAFT_TABLE, WASH -> { return Float.POSITIVE_INFINITY; }
            case BUTCHER_BLOW_TALL, BUTCHER_GRIND, BUTCHER_BLOW_SHEEP, BUTCHER_BLOW_PIG, BUTCHER_BLOW_CHICKEN,
                 BUTCHER_CLEAN_COW, BUTCHER_CLEAN_SHEEP, BUTCHER_CLEAN_PIG, BUTCHER_CLEAN_CHICKEN, BUTCHER_CHECK_EDGE,
                 BUTCHER_STEEL, BUTCHER_CUT_BIG, BUTCHER_CUT_CHICKEN, BUTCHER_FINISH, BUTCHER_GATHER, BUTCHER_LEAD_ON,
                 BUTCHER_LEAD_WALK, BUTCHER_LEAD_PULL, BUTCHER_LEAD_ON_LOW -> {
                return Float.POSITIVE_INFINITY; // whoever plays them ends them (ButcherActivity, ButcherMoves)
            }
            case SMITH_MAKE_3, SMITH_MAKE_2, SMITH_MAKE_1,
                 SMITH_LIGHT_3, SMITH_LIGHT_2, SMITH_LIGHT_1, SMITH_MELT_3, SMITH_MELT_2, SMITH_MELT_1, SMITH_NETHERITE,
                 SMITH_STOKE, SMITH_TEND, SMITH_TAKE_OUT, SMITH_BOOK -> { return Float.POSITIVE_INFINITY; } // BlacksmithActivity / BookFitting own it
            case READ        -> { return Float.POSITIVE_INFINITY; } // LibraryActivity owns the session
            case AIM         -> { return 80; }   // the shot and its follow-through
            case POWER_UP    -> { return POWER_UP_TICKS + 2; }
            case KICK        -> { return KICK_TICKS + 2; }
            case LOOK_AROUND -> { return LOOK_AROUND_TICKS + 2; }
            case GUARD_STANCE -> { return 6; }   // DrillActivity renews it
            case GUARD_STAND_OVER -> { return 100; }   // GuardActivity.tickStandOver renews it
            case MAGE_BOLT   -> { return 60; }   // the cast and its follow-through
            // MageActivity ends each cast itself; these only bound a cast left running.
            case MAGE_NOVA   -> { return 70; }
            case MAGE_CHAIN  -> { return 64; }
            case MAGE_WARD   -> { return 54; }
            case MAGE_STARFALL -> { return 52; }
            // EnchanterActivity owns the writing loops; the trance ones are picked on the client.
            case ENCHANT_WEAVE, ENCHANT_PONDER, ENCHANT_TRANCE -> { return Float.POSITIVE_INFINITY; }
            case ENCHANT_FINISH  -> { return 64; } // EnchanterActivity ends it: 45 with its blend in, 60 when sad
            case ENCHANT_SEIZE   -> { return 36; }
            case ENCHANT_RELEASE -> { return 32; }
            // EnchanterActivity and BookFitting own them.
            case ENCH_PULL, ENCH_STUDY, ENCH_AHA, ENCH_LAY_OUT, ENCH_CRUSH, ENCH_WRITE, ENCH_REACH, ENCH_PAGE, ENCH_STRUGGLE,
                 ENCH_SEAL, ENCH_PAPER, ENCH_BIND, ENCH_FIT, ENCH_OMEN, ENCH_TAKEN, ENCH_HOLLOW, ENCH_TWITCH, ENCH_DROPPED,
                 ENCH_SLAM -> { return Float.POSITIVE_INFINITY; }
            case DRUID_TREE_KNEEL, DRUID_TREE_COAX, DRUID_TREE_WHISPER, DRUID_TREE_SOIL, DRUID_TREE_RISE, DRUID_TREE_DRAW,
                 DRUID_TREE_SWAY, DRUID_TREE_BREATHER, DRUID_TREE_BURST, DRUID_TREE_PROUD, DRUID_MINE_BRACE, DRUID_MINE_HAUL,
                 DRUID_MINE_SLAM, DRUID_MINE_SHRUG, DRUID_PIT_SCOOP, DRUID_PIT_TAMP -> { return Float.POSITIVE_INFINITY; } // DruidActivity owns them
            case JAZZ_PAIR_R, JAZZ_PAIR_L -> { return Float.POSITIVE_INFINITY; } // PairDanceActivity ends it
            case BASS_PLAY, BASS_JAM -> { return Float.POSITIVE_INFINITY; } // BardActivity holds it
            case BONGOS_PLAY, BONGOS_JAM -> { return Float.POSITIVE_INFINITY; } // BardActivity holds it
            case COOK_CAMP_WAIT, COOK_STEW_CHOP, COOK_STEW_STIR, COOK_DOUGH_KNEAD, COOK_DOUGH_ROLL, COOK_POLISH, COOK_CARVE,
                 COOK_FUEL_IN, COOK_PEEL_IN, COOK_PEEL_OUT, COOK_HEAT_PEEK, COOK_HEAT_STAND, COOK_SMOKE_WAVE,
                 COOK_PAN_SHAKE, COOK_PAN_FLIP, COOK_SHOW_PLATE, COOK_CHEFS_KISS -> { return Float.POSITIVE_INFINITY; } // CookActivity owns them
            // BuilderPoses starts the next one or ends them; this only stops one it lost track of (a pause, an interrupt).
            // Long enough for a sad Builder: his work ticks run at three quarters pace, this counter does not, and a kneel that
            // ran out before his next look at the block would send him down on his knee for ever.
            case BUILDER_KNEEL_DOWN, BUILDER_SET_LEFT, BUILDER_SET_AHEAD, BUILDER_SET_RIGHT, BUILDER_SET_BELOW, BUILDER_STAND_UP,
                 BUILDER_PRESS_R, BUILDER_PRESS_L, BUILDER_PUSH_AHEAD, BUILDER_PUSH_ABOVE,
                 BUILDER_FIX_LOW, BUILDER_FIX_MID, BUILDER_FIX_HIGH, BUILDER_DIG_UP,
                 BUILDER_PLAN, BUILDER_KNOCK, BUILDER_PROUD -> { return cycleTicks(state) * 2 + 8; }
            // A long throw flies on after the clip, and a thrown tool has to come back (BuilderMove.flightExtra).
            // With slow hands too (25 ticks a block for the slowest beginner).
            case BUILDER_HEAVE_R, BUILDER_HEAVE_L, BUILDER_TOSS_R, BUILDER_TOSS_L -> { return cycleTicks(state) * 2 + 75; }
            case TEACH_SHOW, TEACH_EXPLAIN, TEACH_POINT, TEACH_ACT_SWING, TEACH_ACT_SWORD, TEACH_ACT_BOW, TEACH_ACT_FOOD,
                 TEACH_ACT_SMALL, TEACH_READ_ALOUD, TEACH_READ_QUIET, TEACH_MARK, TEACH_MARK_OWN, TEACH_QUESTION, TEACH_LEAN_IN,
                 TEACH_LEAN_IN_STAND, TEACH_WAKE, TEACH_WAKE_STAND, TEACH_BELL, TEACH_BELL_HOME, TEACH_WATCH,
                 TEACH_TRIP -> { return Float.POSITIVE_INFINITY; } // TeacherActivity owns them
            case TRADE_LISTEN, TRADE_WAIT -> { return Float.POSITIVE_INFINITY; } // whoever plays them ends them
            case TRADE_PRESENT, TRADE_PRICE, TRADE_HEART, TRADE_DEAL, TRADE_DEAL_SHORT, TRADE_GREET, TRADE_KNOCK, TRADE_SNIFF,
                 TRADE_POLISH, TRADE_SECRET, TRADE_PROUD, TRADE_WALKAWAY, TRADE_THANKS, TRADE_NOSALE, TRADE_RUMMAGE,
                 TRADE_PAYIN, TRADE_LOADUP, TRADE_SORT, TRADE_LEDGER, TRADE_RUMMAGE_LOW, TRADE_PAYIN_LOW ->
                    { return cycleTicks(state) + GESTURE_BLEND_TICKS + 2; }
            default -> {
                return 60;
            }
        }

    }

    /**
     * {@code ticks} rounded to a whole number of loops of {@code state}'s clip,
     * never shorter than one loop.
     *
     * <p>A work bout that is not a whole number of loops cuts the clip off
     * part-way and then restarts it from frame zero for the next bout, which
     * reads as the villager snapping back mid-movement. It is worst where the
     * bout is shorter than the clip: the druid's 30-tick tend against a
     * 39-tick dance never once reached the end of the loop, and got further
     * from it the faster the druid worked, since {@code workTicks} divides the
     * bout by work speed.
     *
     * <p>Nearest rather than up, so rounding does not quietly change a
     * profession's work rate; one full loop is the floor.
     */
    public static int wholeCycles(VillagerAnimationState state, int ticks) {
        int cycle = cycleTicks(state);
        return Math.max(cycle, Math.round((float) ticks / cycle) * cycle);
    }

    /** Full clip length from the shipped villager animation JSON, rounded to ticks. */
    public static int cycleTicks(VillagerAnimationState state) {
        if (state.isClericWork() || state.isClericPatient() || state.isPatientInBed()) return com.alex.test.village.villagers.cleric.ClericMoves.ticks(state);
        if (state.isTalk()) return com.alex.test.village.social.TalkMoves.of(state).ticks();
        if (state.isLibraryMove()) return com.alex.test.village.brain.LibraryMoves.ticks(state, false);
        return switch (state) {
            // sculpt_* and *_waking: as long as tools/sculptor bakes them
            case SCULPT_SET_LOW, SCULPT_SET_MID, SCULPT_CARVE_LOW_A, SCULPT_CARVE_MID_A, SCULPT_CARVE_MID_B, SCULPT_CARVE_HIGH_A, SCULPT_COPPER_SCRAPE -> 64;
            case SCULPT_SET_HIGH -> 68;
            case SCULPT_CARVE_LOW_B, SCULPT_PAUSE_LOW -> 56;
            case SCULPT_CARVE_MID_C, SCULPT_CARVE_HIGH_B, SCULPT_PAUSE_MID, SCULPT_PAUSE_HIGH -> 60;
            case SCULPT_MEND_PLATE -> 72;
            case SCULPT_MEND_INGOT, SCULPT_PROUD -> 80;
            case RELIC_LIFT -> 92;
            case RELIC_GRIND_A, RELIC_GRIND_B, RELIC_GRIND_C -> DelverShow.GRIND_TICKS;
            case RELIC_GRIND_DONE -> DelverShow.GRIND_DONE_TICKS;
            case RELIC_POT_A, RELIC_POT_B, RELIC_CRAFT_A, RELIC_CRAFT_B -> DelverShow.CRAFT_TICKS;
            case RELIC_KILN_IN, RELIC_KILN_OUT, RELIC_KILN_IN_SIDE, RELIC_KILN_OUT_SIDE -> DelverShow.KILN_TICKS;
            case RELIC_KILN_WAIT_A, RELIC_KILN_WAIT_B, RELIC_KILN_WAIT_C -> DelverShow.KILN_WAIT_TICKS;
            case RELIC_FIND_SMALL_A, RELIC_FIND_SMALL_B, RELIC_FIND_SMALL_C -> DelverShow.FIND_TICKS;
            case RELIC_FIND_RARE_A, RELIC_FIND_RARE_B -> DelverShow.FIND_RARE_TICKS;
            case TUG_TAKE, TUG_TAKE_MIRRORED -> 40;
            case TUG_HEAVE, TUG_DIG, TUG_SLIP, TUG_WIN, TUG_HEAVE_MIRRORED, TUG_DIG_MIRRORED, TUG_SLIP_MIRRORED, TUG_WIN_MIRRORED -> 96;
            case TUG_LOSE, TUG_LOSE_MIRRORED -> 88;
            case SNOW_SCOOP -> 40;
            case SNOW_OVER, SNOW_UNDER, SNOW_HOP -> 32;
            case SNOW_DODGE -> 30;
            case SNOW_HIT -> 44;
            case GIVE_GOODS_BOTH, GIVE_GOODS_KNEEL, GIVE_GOODS_SWING -> 34;
            case SNOW_SHIVER, SNOW_SHAKE_OFF -> 40;
            case SCULPT_MEND_PAT -> 52;
            case SCULPTOR_WAKING, SCULPTOR_WAKING_LOW, MAGE_WAKING, DRUID_WAKING -> 240;
            case HELP_SMITH, HELP_RUNE, HELP_BLESS, HELP_HUM, HELP_STRAP, HELP_PEG, HELP_PLANT, GOLEM_RING -> 100;
            case SCULPT_SNOW_PAT, SCULPT_SNOW_SMOOTH, SCULPT_COPPER_KNOCK -> 48;
            case CARTO_LOOK -> CARTO_LOOK_TICKS;     // carto_look 10.0000s, looped
            case CARTO_NOTE -> CARTO_NOTE_TICKS;     // carto_note 4.0000s, held
            case CARTO_DRAW -> CARTO_DRAW_TICKS;     // carto_draw 6.0000s, looped
            case CARTO_ROLL -> CARTO_ROLL_TICKS;     // carto_roll 3.6000s, held
            case CARTO_STUDY -> CARTO_STUDY_TICKS;   // carto_study 8.0000s, looped
            case CARTO_SHOVEL -> CARTO_SHOVEL_TICKS; // carto_shovel 2.0000s, looped
            case CARTO_POST -> CARTO_POST_TICKS;     // carto_post 3.0000s, held
            case BUILDER_SET_LEFT, BUILDER_SET_AHEAD, BUILDER_SET_RIGHT, BUILDER_SET_BELOW, BUILDER_PRESS_R, BUILDER_PRESS_L,
                 BUILDER_PUSH_AHEAD, BUILDER_PUSH_ABOVE, BUILDER_HEAVE_R, BUILDER_HEAVE_L, BUILDER_TOSS_R, BUILDER_TOSS_L,
                 BUILDER_FIX_LOW, BUILDER_FIX_MID, BUILDER_FIX_HIGH, BUILDER_DIG_UP, BUILDER_STAND_UP -> 20;   // builder_* 1.0000s each
            case BUILDER_KNEEL_DOWN -> 14;    // builder_kneel_down 0.7000s
            case BUILDER_PLAN -> BUILDER_PLAN_TICKS;
            case BUILDER_KNOCK -> BUILDER_KNOCK_TICKS;
            case BUILDER_PROUD -> BUILDER_PROUD_TICKS;
            case CHOP    -> 48;   // rok_chop     2.4000s
            case LUMBER_CHOP -> (int) LumberMove.SIDE.ticks; // one swing; a tree is a row of them (LumberShow)
            case TILL, TILL_SKILLED -> 35;   // one stroke of a tile's time (FarmerBalance)
            case PLANT   -> 43;   // farmer_plant_sow / _press 2.1500s
            case RELIC_BRUSH_LOW, RELIC_BRUSH_MID, RELIC_BRUSH_HIGH -> BrushShow.TICKS; // relic_brush_* 8.0000s
            case HARVEST -> 43;   // one stroke of a harvest's time
            // one stroke of a pick's time (FarmerBalance)
            case PICK, PICK_LOW, PICK_BUSH, PICK_HIGH, FARM_POD, FARM_CANE, FARM_POD_LOW, FARM_POD_HIGH -> 44;
            case FARM_COMPOST -> FarmShow.ITEM_TICKS;
            case FARM_SCOOP -> 24;
            case FARM_DIP, FARM_POUR, FARM_BAIL -> 20;
            case FARM_MEAL, FARM_GATHER -> 43;
            case HARVEST_CHOP -> ATTACK_DOWN_TICKS; // mixamo_attack_down 2.2667s
            case MINE, FORGE -> 50;   // what the miner's block times are counted in (MinerBalance), not his clip's length (MinerSwing)
            case CRAFTING -> 45;      // mixamo_attack_down 2.2667s
            case CRAFT_TABLE -> 120;  // craft_table 6.0000s
            case WASH -> 224;         // farmer_wash 11.2000s, played once
            case DANCE   -> 37;   // rok_dance    1.8667s (nearest whole tick)
            // the druid's own, as long as tools/druid bakes them (DruidClipsTest compares); the loops first
            case DRUID_TREE_COAX, DRUID_TREE_DRAW -> 80; // 4.0000s
            case DRUID_MINE_HAUL, DRUID_PIT_SCOOP -> 37; // 1.8500s, a dance's length: every step is whole dances (DruidMoves)
            case DRUID_TREE_KNEEL, DRUID_TREE_RISE -> 36;
            case DRUID_TREE_WHISPER -> 72;
            case DRUID_TREE_SOIL, DRUID_TREE_BREATHER -> 64;
            case DRUID_TREE_SWAY -> 88;
            case DRUID_TREE_BURST -> 49;
            case DRUID_TREE_PROUD -> 56;
            case DRUID_MINE_BRACE -> 40;
            case DRUID_MINE_SLAM, DRUID_PIT_TAMP -> 34;
            case DRUID_MINE_SHRUG -> 29;
            case PLAY_FLUTE, FLUTE_DANCE -> 64; // bard_flute_walk / _dance 3.2000s, eight beats
            case FLUTE_PLAY -> 40;              // bard_flute_play 2.0000s, five beats
            case PLAY_GUITAR -> 64;             // bard_guitar_walk 3.2000s, eight beats
            case GUITAR_PLAY -> 96;             // bard_guitar_play 4.8000s, twelve beats
            case GUITAR_JAM -> 128;             // bard_guitar_jam 6.4000s, sixteen beats
            case PLAY_VIOLIN, VIOLIN_PLAY -> 64; // bard_violin_walk / _play 3.2000s, eight beats
            case VIOLIN_DANCE -> 48;            // bard_violin_dance 2.4000s, six beats
            case ATTACK  -> 33;   // mixamo_slash 1.6667s
            case AIM     -> 33;   // ki_bow_shot  1.6400s
            case POWER_UP -> 47;  // mixamo_power_up 2.3667s
            case KICK    -> 24;   // mixamo_kick 1.2000s
            case MAGE_BOLT -> 44; // mixamo_mage_bolt 2.2000s
            case MAGE_NOVA -> 59; // mixamo_mage_nova 2.9667s
            case MAGE_CHAIN -> 54; // mixamo_mage_chain 2.7000s
            case MAGE_WARD -> 45; // mixamo_mage_ward 2.2667s
            case MAGE_STARFALL -> 43; // mixamo_mage_starfall 2.1667s
            case ENCHANT_WEAVE -> 69;   // mixamo_enchant_weave 3.4333s
            case ENCHANT_PONDER -> 73;  // mixamo_enchant_ponder 3.6667s
            case ENCHANT_FINISH -> 37;  // mixamo_enchant_finish 1.8333s
            case ENCHANT_SEIZE -> 33;   // mixamo_enchant_seize 1.6667s
            case ENCHANT_TRANCE -> 64;  // mixamo_enchant_trance 3.2000s
            case ENCHANT_RELEASE -> 29; // mixamo_enchant_release 1.4667s
            case TAVERN_SIP -> 52;               // tavern_sip / _stand 2.6000s, once
            case TAVERN_LOOK -> 70;              // tavern_look / _stand 3.5000s, once
            case TAVERN_LAUGH -> 60;             // tavern_laugh / _stand 3.0000s, once
            case TAVERN_STORY -> 80;             // tavern_story / _stand 4.0000s, once
            case TAVERN_LEAN_BACK, TAVERN_CHIN -> 120; // tavern_lean_back / tavern_chin loops 6.0000s (after a 2.0 / 1.5 s _in)
            case TAVERN_LEAN_BACK_END -> 30;     // tavern_lean_back_out 1.5000s, once
            case TAVERN_CHIN_END -> 26;          // tavern_chin_out 1.3000s, once
            case TAVERN_YAWN -> 60;              // tavern_yawn / _stand 3.0000s, once
            case TAVERN_DOZE -> 160;             // tavern_doze 8.0000s, once
            case TAVERN_CHEERS_LEFT, TAVERN_CHEERS_RIGHT, TAVERN_CHEERS_ACROSS, TAVERN_CHEERS_STAND -> 72; // tavern_cheers_* 3.6000s, once
            case TAVERN_TOAST -> 72;             // tavern_toast 3.6000s, once
            case TAVERN_CLAP -> 50;              // tavern_clap 2.5000s, once
            case TAVERN_COUNTER_LEAN -> 160;     // tavern_counter_lean_stand loops 8.0000s (after a 1.2 s _in)
            case TAVERN_COUNTER_LEAN_END -> 20;  // tavern_counter_lean_out_stand 1.0000s, once
            case TAVERN_RAISE -> 30;             // tavern_raise 1.5000s, once
            case TAVERN_WRESTLE -> 40;           // tavern_wrestle_strain loops 2.0000s (after the 2.0 s tavern_wrestle_lock)
            case TAVERN_WRESTLE_WIN, TAVERN_WRESTLE_LOSE -> 60; // tavern_wrestle_win / _lose 3.0000s, once
            case TAVERN_DICE_IN, TAVERN_DICE_WATCH -> 120; // tavern_dice_watch(_b) loops 6.0000s
            case TAVERN_DICE_THROW -> 92;        // tavern_dice_throw 4.6000s, once
            case TAVERN_DICE_WIN -> 58;          // tavern_dice_win 2.9000s, once
            case TAVERN_DICE_GROAN -> 66;        // tavern_dice_groan 3.3000s, once
            case JAZZ_PAIR_R, JAZZ_PAIR_L -> 36; // mixamo_jazz_pair_* 1.8000s, one left and one right kick
            case BASS_PLAY, BASS_JAM -> 64;      // bard_bass_* 3.2000s, eight beats
            case BONGOS_PLAY -> 52;              // bard_bongos_play 2.5763s (BONGOS_PLAY_TICKS)
            case BONGOS_JAM -> 103;              // bard_bongos_jam 5.1526s (BONGOS_JAM_TICKS)
            case WALL_SITDOWN -> 44;             // wall_sitdown 2.2000s, held
            case WALL_SLEEP -> 160;              // wall_sleep 8.0000s
            case WALL_SITUP -> 48;               // wall_situp 2.4000s, held
            // bed_wake*, bed_up: held; the lengths live in BedMoves (BedMovesTest holds them against the clips)
            case BED_WAKE -> com.alex.test.village.brain.BedMoves.WAKE;
            case BED_WAKE_SPRING -> com.alex.test.village.brain.BedMoves.WAKE_SPRING;
            case BED_WAKE_BRISK -> com.alex.test.village.brain.BedMoves.WAKE_BRISK;
            case BED_OFF_L, BED_OFF_R, BED_OFF_F -> com.alex.test.village.brain.BedMoves.OFF;
            case BED_ON_L, BED_ON_R, BED_ON_F -> com.alex.test.village.brain.BedMoves.ON;
            case BED_OFF_LOW_L, BED_OFF_LOW_R -> com.alex.test.village.brain.BedMoves.OFF_LOW;
            case BED_ON_LOW_L, BED_ON_LOW_R -> com.alex.test.village.brain.BedMoves.ON_LOW;
            case BED_WAKE_SLOW -> com.alex.test.village.brain.BedMoves.WAKE_SLOW;
            case BED_WAKE_LOW -> com.alex.test.village.brain.BedMoves.WAKE_LOW;
            case BED_UP -> com.alex.test.village.brain.BedMoves.UP;
            case BED_UP_LOW -> com.alex.test.village.brain.BedMoves.UP_LOW;
            // bed_ready*, bed_in, bed_lie_back, bed_home_*: held, lengths in BedMoves as well
            case BED_READY -> com.alex.test.village.brain.BedMoves.READY;
            case BED_READY_TIRED -> com.alex.test.village.brain.BedMoves.READY_TIRED;
            case BED_IN -> com.alex.test.village.brain.BedMoves.IN;
            case BED_LIE_BACK -> com.alex.test.village.brain.BedMoves.LIE_BACK;
            case BED_BOUNCE -> com.alex.test.village.brain.BedMoves.BOUNCE;
            case BED_KID_DREAM -> com.alex.test.village.brain.BedMoves.KID_DREAM;
            case HOME_WARM -> com.alex.test.village.brain.BedMoves.HOME_WARM;
            case HOME_WINDOW -> com.alex.test.village.brain.BedMoves.HOME_WINDOW;
            case HOME_TUCK_IN -> com.alex.test.village.brain.BedMoves.TUCK_IN;
            case ARMOR_OFF_HEAD, ARMOR_OFF_CHEST, ARMOR_OFF_LEGS, ARMOR_OFF_FEET, ARMOR_ON_HEAD, ARMOR_ON_CHEST, ARMOR_ON_LEGS, ARMOR_ON_FEET ->
                    com.alex.test.village.brain.ArmorDressing.TICKS;
            case GEAR_DOWN_WALL, GEAR_DOWN_FAR, GEAR_DOWN_FLOOR, GEAR_UP_WALL, GEAR_UP_FAR, GEAR_UP_FLOOR ->
                    com.alex.test.village.brain.BedsideGear.TICKS;
            // bed_jolt: the tick it sits bolt upright; the clip goes on after it (a tail the game holds or cuts)
            case BED_JOLT -> com.alex.test.village.brain.BedMoves.JOLT_UPRIGHT;
            // bed_camp_*: the awake seat by a campfire; sit-down and get-up held, lengths in BedMoves as well
            case CAMP_SITDOWN -> com.alex.test.village.brain.BedMoves.CAMP_SITDOWN;
            case CAMP_SIT -> 160;               // bed_camp_sit 8.0000s, looped
            case CAMP_SITUP -> com.alex.test.village.brain.BedMoves.CAMP_SITUP;
            case COOK_CAMP_WAIT -> 80;          // cook_camp_wait 4.0000s, looped
            // smith_*: as long as tools/smith bakes them (CONTRACT.md); only smith_tend is looped
            case SMITH_MAKE_3 -> 201;
            case SMITH_MAKE_2 -> 145;
            case SMITH_MAKE_1 -> 91;
            case SMITH_LIGHT_3 -> 160;
            case SMITH_LIGHT_2 -> 116;
            case SMITH_LIGHT_1 -> 72;
            case SMITH_MELT_3 -> 166;
            case SMITH_MELT_2 -> 122;
            case SMITH_MELT_1 -> 85;
            case SMITH_NETHERITE -> 88;
            case SMITH_STOKE -> 48;
            case SMITH_TAKE_OUT -> 56;
            case SMITH_TEND -> 96;
            case SMITH_BOOK -> 100;
            case COOK_STEW_CHOP -> COOK_STEW_CHOP_TICKS; // cook_stew_chop, looped
            case COOK_STEW_STIR -> COOK_STEW_STIR_TICKS; // cook_stew_stir, looped
            case COOK_DOUGH_KNEAD -> COOK_DOUGH_KNEAD_TICKS;
            case COOK_DOUGH_ROLL -> COOK_DOUGH_ROLL_TICKS;
            case COOK_POLISH -> COOK_POLISH_TICKS;
            case COOK_CARVE -> COOK_CARVE_TICKS;
            case COOK_FUEL_IN -> COOK_FUEL_IN_TICKS;
            case COOK_PEEL_IN -> COOK_PEEL_IN_TICKS;
            case COOK_PEEL_OUT -> COOK_PEEL_OUT_TICKS;
            case COOK_HEAT_PEEK, COOK_SMOKE_WAVE -> COOK_HEAT_WAIT_TICKS;
            case COOK_HEAT_STAND -> COOK_HEAT_STAND_TICKS;
            case COOK_PAN_SHAKE -> COOK_PAN_SHAKE_TICKS;
            case COOK_PAN_FLIP -> COOK_PAN_FLIP_TICKS;
            case COOK_SHOW_PLATE -> COOK_SHOW_PLATE_TICKS;
            case COOK_CHEFS_KISS -> COOK_CHEFS_KISS_TICKS;
            // ench_*: as long as tools/enchanter bakes them (CONTRACT.md); study, write and hollow are looped
            case ENCH_PULL, ENCH_REACH, ENCH_STRUGGLE, ENCH_SEAL, ENCH_SLAM -> 60;
            case ENCH_STUDY -> 96;
            case ENCH_WRITE -> 2 * ENCH_WRITE_LINE_TICKS;
            case ENCH_AHA -> 52;
            case ENCH_LAY_OUT -> 56;
            case ENCH_CRUSH -> 64;
            case ENCH_PAGE, ENCH_TAKEN -> 40;
            case ENCH_PAPER -> 152;
            case ENCH_BIND -> 112;
            case ENCH_FIT -> 100;
            case ENCH_OMEN -> 48;
            case ENCH_HOLLOW -> 120;
            case ENCH_TWITCH -> 24;
            case ENCH_DROPPED -> 44;
            case RANCH_SHEAR, RANCH_MILK, RANCH_EGG, RANCH_FEED_TALL, RANCH_FEED_PIG, RANCH_FEED_HEN,
                 RANCH_BRUSH -> RANCH_TICKS;     // ranch_*, looped
            // butcher_*: played once, their blend in counted; the led walk and the pull are looped
            case BUTCHER_BLOW_TALL, BUTCHER_BLOW_SHEEP, BUTCHER_BLOW_PIG, BUTCHER_BLOW_CHICKEN, BUTCHER_CLEAN_COW,
                 BUTCHER_CLEAN_SHEEP, BUTCHER_CLEAN_PIG, BUTCHER_CLEAN_CHICKEN -> BUTCHER_BLOW_TICKS;
            case BUTCHER_GRIND -> BUTCHER_GRIND_TICKS;
            case BUTCHER_CHECK_EDGE -> BUTCHER_CHECK_TICKS;
            case BUTCHER_STEEL -> BUTCHER_STEEL_TICKS;
            case BUTCHER_CUT_BIG -> BUTCHER_CUT_BIG_TICKS;
            case BUTCHER_CUT_CHICKEN -> BUTCHER_CUT_CHICKEN_TICKS;
            case BUTCHER_FINISH -> BUTCHER_FINISH_TICKS;
            case BUTCHER_GATHER -> BUTCHER_GATHER_TICKS;
            case BUTCHER_LEAD_ON, BUTCHER_LEAD_ON_LOW -> BUTCHER_LEAD_ON_TICKS;
            case BUTCHER_LEAD_WALK -> 144;
            case BUTCHER_LEAD_PULL -> 32;
            // trade_*: as long as tools/trade bakes them (TradesmanClipsTest compares); TradeMoves reads them here
            case TRADE_LISTEN, TRADE_SORT -> 80;
            case TRADE_PRESENT, TRADE_HEART, TRADE_SNIFF, TRADE_SECRET, TRADE_PAYIN, TRADE_PAYIN_LOW -> 52;
            case TRADE_PRICE, TRADE_LOADUP -> 40;
            case TRADE_DEAL -> 76;
            case TRADE_DEAL_SHORT -> 44;
            case TRADE_GREET, TRADE_KNOCK, TRADE_POLISH, TRADE_PROUD, TRADE_THANKS, TRADE_NOSALE -> 48;
            case TRADE_WALKAWAY -> 64;
            case TRADE_RUMMAGE, TRADE_RUMMAGE_LOW, TRADE_LEDGER -> 60;
            case TRADE_WAIT -> 100;
            // teach_*: as long as tools/teacher bakes them (CONTRACT.md); TeacherClipsTest compares
            case TEACH_SHOW -> 60;
            case TEACH_POINT, TEACH_BELL_HOME -> 50;
            case TEACH_EXPLAIN -> 120;
            case TEACH_ACT_SWING, TEACH_ACT_SWORD, TEACH_ACT_BOW, TEACH_ACT_FOOD, TEACH_ACT_SMALL -> 80;
            case TEACH_READ_ALOUD, TEACH_READ_QUIET, TEACH_MARK, TEACH_MARK_OWN, TEACH_WATCH -> 160;
            case TEACH_QUESTION -> 70;
            case TEACH_LEAN_IN, TEACH_LEAN_IN_STAND, TEACH_WAKE, TEACH_WAKE_STAND -> 112;
            case TEACH_BELL -> 60;
            case TEACH_TRIP -> 140;
            default      -> 20;
        };
    }
}
