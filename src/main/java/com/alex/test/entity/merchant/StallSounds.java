package com.alex.test.entity.merchant;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.merchant.stall.StallLayout;
import com.alex.test.entity.merchant.stall.StallLayouts;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Client side: plays the sounds of a merchant setting up and packing up his stall ({@link StallCues}). Timed from when this
 * client saw the step begin, as his clip is ({@link StallSignClock}). One per merchant, ticked every client tick. If he breaks
 * off (flees) the rest is not played.
 *
 * <p>The sounds are played by this client only, so they need no entry in {@code ModSounds}: sounds.json is enough.
 */
public final class StallSounds {

    /** For trying out ({@code /merchantsounds}, not saved): times every volume, and ticks later (or earlier, below 0). */
    public static float loudness = 1.0F;
    public static int shift = 0;

    private static final Map<String, SoundEvent> EVENTS = new HashMap<>();

    private StallRoutine.Phase seen = StallRoutine.Phase.NONE;
    private int since;

    /** Once a client tick. */
    public <T extends LivingEntity & MerchantFigure> void tick(T m) {
        StallRoutine.Phase phase = m.phase();
        if (phase != seen) {
            seen = phase;
            since = m.tickCount;
        }
        boolean unpack = phase == StallRoutine.Phase.UNPACK;
        if (!unpack && phase != StallRoutine.Phase.PACK_UP) return;
        StallLayout layout = m.layout();
        if (layout == null || layout == StallLayouts.FALLBACK) return;          // his pack stays on him
        // the unpack clips start after a blend in, the pack-up clips at once
        int into = m.tickCount - since, clipStart = (unpack ? MerchantAnimator.BLEND_TICKS : 0) + shift;
        List<StallCues.Cue> cues = StallCues.of(m.kind(), unpack, layout.name(), m.variant());
        for (StallCues.Cue cue : cues) {
            if (Math.max(0, clipStart + cue.startTick()) != into) continue;
            m.level().playLocalSound(m.getX(), m.getY() + 0.5, m.getZ(), event(cue.piece().name()), SoundSource.NEUTRAL,
                    cue.piece().volume() * loudness, 1.0F, false);
        }
    }

    private static SoundEvent event(String piece) {
        return EVENTS.computeIfAbsent(piece, name -> SoundEvent.createVariableRangeEvent(
                ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "merchant_" + name)));
    }
}
