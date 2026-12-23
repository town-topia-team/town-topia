package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.ModSounds;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.NpcEntity.DruidCast;
import com.alex.test.village.villagers.druid.behavior.DruidSounds;
import com.alex.test.village.villagers.druid.behavior.DruidTune;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * What a druid sounds like while it dances a sapling into a tree, tends a
 * crop or regrows a mine: it hums a little tune of villager voices
 * ({@link DruidTune}), short phrases with rests between them, and as it
 * starts, that job's magic sound plays once and fades out under the first
 * phrase. Started on this client for the nearest druids whose
 * {@link NpcEntity#getDruidCast()} is set; follows the druid, and goes quiet
 * when that goes off (a moment before a tree or ripe crop, as the finish
 * sound takes over), when the druid stops dancing or is gone, or when the
 * player walks away.
 *
 * <p>The magic files used to play on repeat for the whole job, and the same
 * 9.7 s heard over and over grated. Each druid keeps its own place in its
 * tune ({@link DruidTune.Singer}) from one job to the next, so a rest carries
 * over a short walk to the next crop, and only one of the druids heard sings
 * a phrase at a time: one that is due waits for the other to finish, then
 * answers it.
 */
@Mod.EventBusSubscriber(modid = DynamicVillages.MODID, value = Dist.CLIENT)
public final class DruidCastSound {
    /** Started within this range: the magic sound itself is heard 12 blocks (sounds.json). */
    private static final double START_RANGE = 12.0;
    /** Dropped past this, so a player walking off does not keep it running silent. */
    private static final double STOP_RANGE = 16.0;
    /** Druids heard at once, whatever they work on: the nearest two, so a forest full of druids is not a choir. */
    private static final int MAX_HUMS = 2;
    private static final int FADE_IN_TICKS = 20;
    /** As long as the tree finish sound's default lead, so the hum is gone as the tree appears. */
    private static final int FADE_OUT_TICKS = 10;
    private static final int SCAN_INTERVAL = 10;
    /** The magic sound plays at full for 2 s, then fades out by 4 s, under the first phrase. */
    private static final int ACCENT_HOLD_TICKS = 40;
    private static final int ACCENT_TICKS = 80;
    /**
     * A note's recording runs on this long past the note while it fades, so
     * the notes join up; the voices are longer than a quick note (0.4 to
     * 1 s), and left to ring they blurred into each other.
     */
    private static final int NOTE_TAIL_TICKS = 3;
    /** A druid not heard for this long starts its tune afresh next time: 30 s. */
    private static final long SINGER_FORGET_TICKS = 600L;

    /** Which magic sound each job starts with, and how loud. */
    private enum Kind {
        TREE(DruidCast.TREE, ModSounds.DRUID_CASTING_TREE, DruidSounds::loopPercent),
        CROPS(DruidCast.CROPS, ModSounds.DRUID_CASTING_CROPS, DruidSounds::cropLoopPercent),
        MINE(DruidCast.MINE, ModSounds.DRUID_CASTING_SHAFT, DruidSounds::mineLoopPercent);

        final DruidCast cast;
        final Supplier<SoundEvent> sound;
        final IntSupplier percent;

        Kind(DruidCast cast, Supplier<SoundEvent> sound, IntSupplier percent) {
            this.cast = cast;
            this.sound = sound;
            this.percent = percent;
        }

        static Kind of(DruidCast cast) {
            for (Kind kind : values()) {
                if (kind.cast == cast) return kind;
            }
            return null;
        }
    }

    private static final Map<UUID, Hum> HUMS = new HashMap<>();
    /** Each druid's place in its tune, kept between its jobs; forgotten after {@link #SINGER_FORGET_TICKS}. */
    private static final Map<UUID, Kept> SINGERS = new HashMap<>();

    private DruidCastSound() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.isPaused()) return;
        ClientLevel level = minecraft.level;
        LocalPlayer player = minecraft.player;
        if (level == null || player == null) {
            stopAll();
            return;
        }
        if (level.getGameTime() % SCAN_INTERVAL == 0) scan(level, player);
        for (Iterator<Hum> it = HUMS.values().iterator(); it.hasNext(); ) {
            Hum hum = it.next();
            if (!hum.tick(minecraft, level, player, !someoneElseSinging(hum))) {
                hum.drop();
                it.remove();
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        stopAll();
    }

    private static void stopAll() {
        for (Hum hum : HUMS.values()) hum.done = true;
        HUMS.clear();
        SINGERS.clear();
    }

    /** Dancing on a crop or in one of its own moves on a job, and that job's finish sound has not started yet. */
    private static boolean isHumming(NpcEntity npc) {
        return npc.getDruidCast() != DruidCast.NONE
                && (npc.getAnimation() == VillagerAnimationState.DANCE || npc.getAnimation().isDruidWork());
    }

    /** Another druid heard here is mid-phrase. */
    private static boolean someoneElseSinging(Hum hum) {
        for (Hum other : HUMS.values()) {
            if (other != hum && other.kept.singer.singing()) return true;
        }
        return false;
    }

    /**
     * Picks the nearest humming druids. One already heard keeps its place out
     * to {@link #STOP_RANGE}; a new one has to come within {@link #START_RANGE}.
     * A druid that changes job keeps its place; its old hum fades out and the
     * new one starts at the next scan after.
     */
    private static void scan(ClientLevel level, LocalPlayer player) {
        List<NpcEntity> near = level.getEntitiesOfClass(NpcEntity.class,
                player.getBoundingBox().inflate(STOP_RANGE), npc -> {
                    if (!isHumming(npc)) return false;
                    double range = HUMS.containsKey(npc.getUUID()) ? STOP_RANGE : START_RANGE;
                    return npc.distanceToSqr(player) <= range * range;
                });
        near.sort(Comparator.comparingDouble(npc -> npc.distanceToSqr(player)));
        Set<UUID> chosen = new HashSet<>();
        long now = level.getGameTime();
        for (NpcEntity npc : near) {
            if (chosen.size() >= MAX_HUMS) break;
            Kind kind = Kind.of(npc.getDruidCast());
            if (kind == null) continue;
            chosen.add(npc.getUUID());
            HUMS.computeIfAbsent(npc.getUUID(), id -> new Hum(npc, level, kind,
                    SINGERS.computeIfAbsent(id, key -> new Kept(key))));
        }
        for (Hum hum : HUMS.values()) hum.chosen = chosen.contains(hum.druidId);
        SINGERS.entrySet().removeIf(entry -> !HUMS.containsKey(entry.getKey())
                && (now - entry.getValue().heardAt > SINGER_FORGET_TICKS || entry.getValue().heardAt > now));
    }

    /** One druid's tune, and when this client last heard it. */
    private static final class Kept {
        final DruidTune.Singer singer;
        long heardAt;

        Kept(UUID druidId) {
            singer = new DruidTune.Singer(druidId.getMostSignificantBits()
                    ^ druidId.getLeastSignificantBits() ^ System.nanoTime());
        }
    }

    /** One druid's sound on one job: its fade, where it plays from, its magic sound and its notes. */
    private static final class Hum {
        final UUID druidId;
        final int entityId;
        final ClientLevel level;
        final Kind kind;
        final Kept kept;
        /** One of the nearest humming druids at the last scan. */
        boolean chosen = true;
        /** Set once dropped; its sounds stop on their next tick. */
        boolean done;
        /** 0..1; climbs while wanted, falls once not. */
        float fade;
        float accentVolume;
        float noteVolume;
        int ticks;
        boolean accentStarted;
        double x, y, z;

        Hum(NpcEntity druid, ClientLevel level, Kind kind, Kept kept) {
            this.druidId = druid.getUUID();
            this.entityId = druid.getId();
            this.level = level;
            this.kind = kind;
            this.kept = kept;
            follow(druid);
        }

        /**
         * One tick; false once it has faded out or the druid is gone.
         *
         * @param mayStart no other druid heard here is mid-phrase
         */
        boolean tick(Minecraft minecraft, ClientLevel current, LocalPlayer player, boolean mayStart) {
            Entity entity = level.getEntity(entityId);
            if (current != level || !(entity instanceof NpcEntity druid) || !druid.isAlive()
                    || !druid.getUUID().equals(druidId)) {
                return false;
            }
            follow(druid);
            boolean wanted = chosen && isHumming(druid) && druid.getDruidCast() == kind.cast
                    && druid.distanceToSqr(player) <= STOP_RANGE * STOP_RANGE;
            // A one-tick blip in the flag only dips the hum and holds the tune
            // back a tick; it does not restart either.
            if (wanted) {
                fade = Math.min(1.0f, fade + 1.0f / FADE_IN_TICKS);
            } else {
                fade -= 1.0f / FADE_OUT_TICKS;
                if (fade <= 0.0f) return false;
            }
            ticks++;
            accentVolume = kind.percent.getAsInt() / 100.0f * fade * accentShape(ticks);
            noteVolume = DruidSounds.tunePercent() / 100.0f * fade;
            if (!accentStarted) {
                accentStarted = true;
                // Once per job, at its start; none if the volume is set to 0.
                if (kind.percent.getAsInt() > 0) minecraft.getSoundManager().play(new Accent(this));
            }
            kept.heardAt = current.getGameTime();
            DruidTune.Note note = kept.singer.tick(wanted, mayStart);
            if (note != null && noteVolume > 0.0f) {
                minecraft.getSoundManager().play(new Sung(this, note, kept.singer.voiceSeed()));
            }
            return true;
        }

        /** Dropped: its sounds stop, and a phrase cut off here is not picked up again on the next job. */
        void drop() {
            done = true;
            kept.singer.interrupt();
        }

        void follow(NpcEntity druid) {
            x = druid.getX();
            y = druid.getY() + 1.2;
            z = druid.getZ();
        }
    }

    /** The magic sound's level over its life: full, then down to nothing by {@link #ACCENT_TICKS}. */
    private static float accentShape(int ticks) {
        if (ticks <= ACCENT_HOLD_TICKS) return 1.0f;
        return Math.max(0.0f, 1.0f - (ticks - ACCENT_HOLD_TICKS) / (float) (ACCENT_TICKS - ACCENT_HOLD_TICKS));
    }

    private static SoundEvent voice(DruidTune.Voice voice) {
        return switch (voice) {
            case HMM -> SoundEvents.VILLAGER_AMBIENT;
            case HUH -> SoundEvents.VILLAGER_TRADE;
            case YES -> SoundEvents.VILLAGER_YES;
        };
    }

    /** The job's magic sound, once, following its hum; ends when faded out or the hum is dropped. */
    private static final class Accent extends AbstractTickableSoundInstance {
        private final Hum hum;

        Accent(Hum hum) {
            super(hum.kind.sound.get(), SoundSource.NEUTRAL, RandomSource.create());
            this.hum = hum;
            this.looping = false;
            this.delay = 0;
            copyHum();
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            if (hum.done || hum.ticks >= ACCENT_TICKS) {
                stop();
                return;
            }
            copyHum();
        }

        private void copyHum() {
            x = hum.x;
            y = hum.y;
            z = hum.z;
            volume = hum.accentVolume;
        }
    }

    /**
     * One hummed note: a villager voice at the note's pitch, faded out once
     * the note's time is up. Every note of a phrase is seeded alike, so all
     * of them pick the same recording of their voice.
     */
    private static final class Sung extends AbstractTickableSoundInstance {
        private final Hum hum;
        private final int length;
        private int age;

        Sung(Hum hum, DruidTune.Note note, long voiceSeed) {
            super(voice(note.voice()), SoundSource.NEUTRAL, RandomSource.create(voiceSeed));
            this.hum = hum;
            this.length = note.ticks();
            this.pitch = note.pitch();
            this.looping = false;
            this.delay = 0;
            copyHum(1.0f);
        }

        @Override
        public void tick() {
            if (hum.done || ++age >= length + NOTE_TAIL_TICKS) {
                stop();
                return;
            }
            copyHum(age < length ? 1.0f : 1.0f - (age - length + 1) / (float) (NOTE_TAIL_TICKS + 1));
        }

        private void copyHum(float tail) {
            x = hum.x;
            y = hum.y;
            z = hum.z;
            volume = hum.noteVolume * tail;
        }
    }
}
