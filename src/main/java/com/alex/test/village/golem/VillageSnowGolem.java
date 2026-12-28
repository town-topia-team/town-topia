package com.alex.test.village.golem;

import com.alex.test.DynamicVillages;
import com.alex.test.network.SnowGolemPayload;
import com.alex.test.village.VillageManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.SnowGolem;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import javax.annotation.Nullable;
import java.util.function.Supplier;

/**
 * What our side adds to a snow golem: its home, and for one woken by our people whose magic it was. Only those are ours
 * ({@link #isOurs}); one a player built outside a village keeps Minecraft's ways, melting and snow layers and all. The
 * golem itself stays Minecraft's. Server side; saved on the golem.
 */
public final class VillageSnowGolem implements SmallGolem {

    private static final String TAG = "dynamicvillages_snow_golem";
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, DynamicVillages.MODID);
    private static final Supplier<AttachmentType<VillageSnowGolem>> STATE = ATTACHMENTS.register("village_snow_golem",
            () -> AttachmentType.builder(golem -> new VillageSnowGolem((SnowGolem) golem)).build());

    private final SnowGolem golem;
    private final GolemHome home;
    private GolemWaker waker;
    private int seams;
    private boolean mending;

    // The move it is in, and where it is being mended. Not saved: loaded again, it simply stands there.
    private SnowMove move = SnowMove.NONE;
    private long moveBegan;
    @Nullable private MendPlace mendPlace;
    private boolean atItsPlace, called;
    private final SnowTrail trail;

    private VillageSnowGolem(SnowGolem golem) {
        this.golem = golem;
        this.home = new GolemHome(golem);
        CompoundTag saved = golem.getPersistentData().getCompound(TAG);
        waker = GolemWaker.byName(saved.getString("Waker"));
        seams = Math.max(0, saved.getInt("Seams"));
        trail = new SnowTrail(golem, this);
    }

    public static VillageSnowGolem of(SnowGolem golem) {
        return golem.getData(STATE);
    }

    /** Minecraft's own snow golem, woken by our people. */
    public static boolean isOurs(Entity entity) {
        return entity.getType() == EntityType.SNOW_GOLEM && entity instanceof SnowGolem golem && of(golem).waker != GolemWaker.NONE;
    }

    SnowTrail trail() {
        return trail;
    }

    GolemHome home() {
        return home;
    }

    /** The village it lives in, or null. */
    @Nullable
    public VillageManager village() {
        return home.current();
    }

    public GolemWaker waker() {
        return waker;
    }

    public int seams() {
        return seams;
    }

    /** Set once, when it wakes. Its health is saved with it. */
    void setMaking(GolemWaker by, int timesPutTogether) {
        waker = by;
        seams = timesPutTogether;
        AttributeInstance most = golem.getAttribute(Attributes.MAX_HEALTH);
        if (most != null) most.setBaseValue(SculptorBalance.SNOW_HEALTH);
        CompoundTag tag = new CompoundTag();
        tag.putString("Waker", waker.name());
        tag.putInt("Seams", seams);
        golem.getPersistentData().put(TAG, tag);
    }

    public SnowMove move() {
        if (move != SnowMove.NONE && move != SnowMove.PATTED && elapsed() >= move.ticks) move = SnowMove.NONE;
        return move;
    }

    int elapsed() {
        return (int) Math.min(Integer.MAX_VALUE, golem.level().getGameTime() - moveBegan);
    }

    /** From its first tick, on every client that sees it; {@link SnowMove#NONE} ends one that goes round. */
    public void play(SnowMove what) {
        move = what;
        moveBegan = golem.level().getGameTime();
        if (!golem.level().isClientSide()) PacketDistributor.sendToPlayersTrackingEntity(golem, payload());
    }

    SnowGolemPayload payload() {
        return new SnowGolemPayload(golem.getId(), (byte) waker.ordinal(), (byte) move().ordinal(), elapsed());
    }

    /** Where it is being mended or on its way to be, or null. */
    @Nullable
    public MendPlace mendPlace() {
        return mendPlace;
    }

    @Override
    public void setMendPlace(@Nullable MendPlace place, boolean isThere) {
        mendPlace = place;
        atItsPlace = place != null && isThere;
    }

    /** It stands there and holds still: the Sculptor can begin. */
    public boolean isAtItsPlace() {
        return atItsPlace;
    }

    /** The player calls it to be mended, at the workshop's window. */
    public void callHome(boolean now) {
        called = now;
    }

    public boolean isCalled() {
        return called;
    }

    int freezeTicks() {
        return waker == GolemWaker.MAGE ? SculptorBalance.FREEZE_TICKS_MAGE : SculptorBalance.FREEZE_TICKS;
    }

    int trailTicks() {
        return waker == GolemWaker.DRUID ? SculptorBalance.TRAIL_TICKS_DRUID : SculptorBalance.TRAIL_TICKS;
    }

    /** The one way it gets health back in a village: snow patted on by the Sculptor. */
    public void mend(float health) {
        mending = true;
        try {
            golem.heal(health);
        } finally {
            mending = false;
        }
    }

    @Override
    public boolean isWaking() {
        return move() == SnowMove.WAKE;
    }

    @Override
    public boolean isWhole() {
        return golem.getHealth() >= golem.getMaxHealth();
    }

    @Override
    public boolean needsCare() {
        return SculptorBalance.shouldGoHome(golem.getHealth(), golem.getMaxHealth(), golem.getTarget() != null);
    }

    @Override
    public boolean isFitAgain() {
        return golem.getHealth() >= golem.getMaxHealth() * SculptorBalance.FIT_AGAIN_FROM;
    }

    @Override
    public float condition() {
        return golem.getHealth();
    }

    @Override public void playSettled() { play(SnowMove.PATTED); }
    @Override public void playMended() { play(SnowMove.MENDED); }
    @Override public void stopSettled() { if (move() == SnowMove.PATTED) play(SnowMove.NONE); }

    public boolean isMending() {
        return mending;
    }
}
