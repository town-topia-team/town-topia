package com.alex.test.village.golem;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.network.GolemStatePayload;
import com.alex.test.village.RouteDoorHandler;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.GolemWorkshopBuilding;
import com.alex.test.village.golem.upgrade.GolemFitting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import javax.annotation.Nullable;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * What our side adds to one iron golem: its home, its friend, the flower it likes, and the move it is in. The golem
 * itself stays Minecraft's. Server side; saved on the golem, so it goes wherever the golem goes.
 */
public final class VillageGolem {

    private static final String TAG = "dynamicvillages_golem";
    /** Kept on the golem itself, so it goes when the golem goes. What has to outlast a save is in the golem's own data. */
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, DynamicVillages.MODID);
    private static final Supplier<AttachmentType<VillageGolem>> STATE = ATTACHMENTS.register("village_golem",
            () -> AttachmentType.builder(golem -> new VillageGolem((IronGolem) golem)).build());
    private static final ResourceLocation MAGE_STRENGTH = ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "mage_golem");
    private static final ResourceLocation SMITH_PLATES = ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "smith_golem");
    /** Ticks it looks for a way out by the door before it is simply put outside. */
    private static final int LOCKED_IN_TICKS = 1200;
    /** Further than this from the door it went in by, it is not in that room any more. */
    private static final int ROOM_REACH = 24;

    private final IronGolem golem;
    private final GolemHome home;
    /** The villager it likes best; null until it gave its first flower. */
    @Nullable private UUID friend;
    /** The same villager as the village knows it, to notice that it is gone. */
    @Nullable private UUID friendInVillage;
    private Item flower = Items.POPPY;
    /** The village day it last gave a flower, and how many that day. */
    private long flowerDay = -1;
    private int flowersThatDay;
    private int flowersGiven;
    private GolemWaker waker = GolemWaker.NONE;
    private GolemHelper helper = GolemHelper.NONE;
    private int seams;
    /** The old one a Delver dug up: it wears the moss it lay in. */
    private boolean ancient;
    /** What was added to it ({@link GolemUpgrade#bits}); its record in the book has the last word. */
    private int upgrades;
    /** The day a Farmer last picked something from the garden on its back. */
    private long pickedDay = -1;
    /** The day the old one was last at the Dig Site. */
    private long digSiteDay = -1;
    /** The upgrade that is being fitted and how much of it is on. Not saved: the village knows. */
    @Nullable private GolemUpgrade fitting;
    private int fittingStage;

    // The move it is in. Not saved: loaded again, it simply stands there.
    @Nullable private GolemMove move;
    private long moveBegan, moveReleased = -1;
    private boolean flowerInHand;
    private boolean mending;
    /** Where it sits, or is going to sit, to be mended. */
    @Nullable private MendPlace mendPlace;

    private VillageGolem(IronGolem golem) {
        this.golem = golem;
        this.home = new GolemHome(golem);
        CompoundTag saved = golem.getPersistentData().getCompound(TAG);
        if (saved.hasUUID("Friend")) friend = saved.getUUID("Friend");
        if (saved.hasUUID("FriendId")) friendInVillage = saved.getUUID("FriendId");
        if (saved.contains("Flower")) {
            ResourceLocation id = ResourceLocation.tryParse(saved.getString("Flower"));
            Item item = id == null ? Items.AIR : BuiltInRegistries.ITEM.get(id);
            if (item != Items.AIR) flower = item;
        }
        if (saved.contains("FlowerDay")) flowerDay = saved.getLong("FlowerDay");
        flowersThatDay = saved.getInt("FlowersThatDay");
        flowersGiven = saved.getInt("FlowersGiven");
        waker = GolemWaker.byName(saved.getString("Waker"));
        helper = GolemHelper.byName(saved.getString("Helper"));
        seams = Math.max(0, saved.getInt("Seams"));
        upgrades = saved.getInt("Upgrades");
        ancient = saved.getBoolean("Ancient");
        pickedDay = saved.contains("GardenPicked") ? saved.getLong("GardenPicked") : -1;
        digSiteDay = saved.contains("AtDigSite") ? saved.getLong("AtDigSite") : -1;
        loadDoors();
    }

    public static VillageGolem of(IronGolem golem) {
        return golem.getData(STATE);
    }

    /** Minecraft's own iron golem; another mod's golem made from it keeps to its own ways. */
    public static boolean isIronGolem(Entity entity) {
        return entity.getType() == EntityType.IRON_GOLEM;
    }

    private void save() {
        CompoundTag tag = new CompoundTag();
        if (friend != null) tag.putUUID("Friend", friend);
        if (friendInVillage != null) tag.putUUID("FriendId", friendInVillage);
        tag.putString("Flower", BuiltInRegistries.ITEM.getKey(flower).toString());
        tag.putLong("FlowerDay", flowerDay);
        tag.putInt("FlowersThatDay", flowersThatDay);
        tag.putInt("FlowersGiven", flowersGiven);
        tag.putString("Waker", waker.name());
        if (helper != GolemHelper.NONE) tag.putString("Helper", helper.name());
        tag.putInt("Seams", seams);
        if (upgrades != 0) tag.putInt("Upgrades", upgrades);
        if (ancient) tag.putBoolean("Ancient", true);
        if (pickedDay >= 0) tag.putLong("GardenPicked", pickedDay);
        if (digSiteDay >= 0) tag.putLong("AtDigSite", digSiteDay);
        golem.getPersistentData().put(TAG, tag);
    }

    GolemHome home() {
        return home;
    }

    /** The village it lives in, or null. */
    @Nullable
    public VillageManager village() {
        return home.current();
    }

    /** Its pace about town; badly hurt it limps. */
    double pace() {
        return SculptorBalance.shouldGoHome(golem.getHealth(), golem.getMaxHealth(), false) ? SculptorBalance.LIMP_PACE : SculptorBalance.TOWN_PACE;
    }

    /** The one way an iron golem in a village gets health back (see {@link GolemRule#onlySculptorMends}). */
    public void mend(float health) {
        mending = true;
        try {
            golem.heal(health);
        } finally {
            mending = false;
        }
    }

    boolean isMending() {
        return mending;
    }

    @Nullable
    public MendPlace mendPlace() {
        return mendPlace;
    }

    void setMendPlace(@Nullable MendPlace place) {
        mendPlace = place;
    }

    // ---- what it likes --------------------------------------------------------------------------------------------

    @Nullable
    public UUID friend() {
        return friend;
    }

    @Nullable
    UUID friendInVillage() {
        return friendInVillage;
    }

    public void setFriend(@Nullable NpcEntity villager) {
        friend = villager == null ? null : villager.getUUID();
        friendInVillage = villager == null ? null : villager.getNpcId();
        save();
    }

    /** A friend who died or moved away is let go, so the next flower can make it a new one. */
    private void lookAfterFriend() {
        VillageManager village = village();
        // Fell before the book kept who its friend is to the village (12-30), and was not in sight since: far away is not gone.
        if (friend != null && friendInVillage == null && golem.level() instanceof ServerLevel level) {
            if (level.getEntity(friend) instanceof NpcEntity villager) setFriend(villager);
            else if (village != null) {
                boolean unsure = false;
                for (VillagerModel one : village.getVillagers()) {
                    if (one.puppet() == null) unsure = true;
                    else if (one.puppet().getUUID().equals(friend)) friendInVillage = one.npcId;
                }
                if (friendInVillage == null && !unsure) setFriend(null);
            }
        }
        if (friendInVillage != null && village != null && village.getModel(friendInVillage) == null) setFriend(null);
    }

    /** A golem put together again likes what it liked before. */
    void remember(ServerLevel level, @Nullable UUID friendBefore, @Nullable UUID inVillage, String flowerBefore) {
        ResourceLocation id = ResourceLocation.tryParse(flowerBefore);
        Item item = id == null || flowerBefore.isEmpty() ? Items.AIR : BuiltInRegistries.ITEM.get(id);
        if (item != Items.AIR) flower = item;
        if (friendBefore != null) {
            if (level.getEntity(friendBefore) instanceof NpcEntity villager) setFriend(villager);
            else {
                friend = friendBefore;
                friendInVillage = inVillage;
            }
        }
        save();
    }

    public Item flower() {
        return flower;
    }

    public void setFlower(Item item) {
        flower = item;
        save();
    }

    public int flowersGiven() {
        return flowersGiven;
    }

    boolean isPickedOn(long day) {
        return pickedDay == day;
    }

    void picked(long day) {
        pickedDay = day;
        save();
    }

    boolean isAtTheDigSiteOn(long day) {
        return digSiteDay == day;
    }

    void wasAtTheDigSite(long day) {
        digSiteDay = day;
        save();
    }

    /** Druids' golems give twice as many flowers. */
    boolean hasFlowerLeft(long day) {
        return day != flowerDay || flowersThatDay < (waker == GolemWaker.DRUID ? 2 : 1);
    }

    void gaveFlower(long day, NpcEntity villager) {
        lookAfterFriend();
        flowersThatDay = day == flowerDay ? flowersThatDay + 1 : 1;
        flowerDay = day;
        flowersGiven++;
        if (friend == null) setFriend(villager);
        else save();
    }

    /** What a test or the workshop's window asks of it; done once, then forgotten. */
    public enum Wish { NONE, FLOWER, VISIT, MEND, LOGS }

    private Wish wish = Wish.NONE;

    public void wish(Wish next) {
        wish = next;
    }

    boolean wishes(Wish what) {
        return wish == what;
    }

    public String describe() {
        return "home " + (village() != null) + ", friend " + friend + ", flower " + BuiltInRegistries.ITEM.getKey(flower).getPath()
                + ", given " + flowersGiven + ", move " + move + ", indoors " + (indoors != null) + ", small " + small
                + String.format(java.util.Locale.ROOT, ", at %.2f %.2f %.2f, health %.0f", golem.getX(), golem.getY(), golem.getZ(), golem.getHealth());
    }

    // ---- how it was made ------------------------------------------------------------------------------------------

    public GolemWaker waker() {
        return waker;
    }

    public int seams() {
        return seams;
    }

    /** Who lent a hand when it was made. */
    public GolemHelper helper() {
        return helper;
    }

    /** From setting out until it is up again: it may cross the ring of a Dig Site, and that is no room to be led out of meanwhile. */
    boolean isOffToTheDigSite() { return offToTheDigSite; }

    void setOffToTheDigSite(boolean off) { offToTheDigSite = off; }

    private boolean offToTheDigSite;

    public boolean isAncient() {
        return ancient;
    }

    /** Set once, before {@link #setMaking}, which writes it down. */
    void setAncient(boolean old) {
        ancient = old;
    }

    /** Set once, when it wakes: whose magic it was, who lent a hand and how often it was put together again. */
    public void setMaking(GolemWaker by, GolemHelper hand, int goldSeams) {
        waker = by;
        helper = hand;
        seams = goldSeams;
        AttributeInstance damage = golem.getAttribute(Attributes.ATTACK_DAMAGE);
        if (damage != null) {
            damage.removeModifier(MAGE_STRENGTH);
            if (by == GolemWaker.MAGE) damage.addPermanentModifier(new AttributeModifier(MAGE_STRENGTH,
                    SculptorBalance.MAGE_DAMAGE - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        change(Attributes.MAX_HEALTH, hand == GolemHelper.BLACKSMITH ? SculptorBalance.SMITH_HEALTH : 0, AttributeModifier.Operation.ADD_VALUE);
        smithPace();
        if (golem.getHealth() > golem.getMaxHealth()) golem.setHealth(golem.getMaxHealth());
        save();
        send();
    }

    public int upgrades() {
        return upgrades;
    }

    public boolean has(GolemUpgrade one) {
        return (upgrades & one.bit()) != 0;
    }

    /** What it wears from now on, with all that comes of it. */
    public void setUpgrades(int bits) {
        if (bits == upgrades) return;
        float share = golem.getHealth() / golem.getMaxHealth();
        upgrades = bits;
        boolean big = has(GolemUpgrade.COLOSSUS);
        upgradePace();
        bonus(Attributes.MAX_HEALTH, "colossus", big ? SculptorBalance.COLOSSUS_HEALTH : 0, AttributeModifier.Operation.ADD_VALUE);
        bonus(Attributes.ATTACK_DAMAGE, "colossus", big ? SculptorBalance.COLOSSUS_DAMAGE : 0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
        bonus(Attributes.SCALE, "colossus", big ? SculptorBalance.COLOSSUS_SCALE * grown() : 0, AttributeModifier.Operation.ADD_VALUE);
        golem.setHealth(Math.max(1, Math.min(golem.getMaxHealth(), share * golem.getMaxHealth())));
        save();
        send();
    }

    private void smithPace() {
        change(Attributes.MOVEMENT_SPEED, SculptorBalance.speedFor(helper == GolemHelper.BLACKSMITH ? SculptorBalance.SMITH_PACE : 0), AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }

    private void upgradePace() {
        pace("shield", GolemUpgrade.SHIELD, SculptorBalance.SHIELD_PACE);
        pace("striders", GolemUpgrade.STRIDERS, SculptorBalance.STRIDER_PACE);
        pace("colossus", GolemUpgrade.COLOSSUS, SculptorBalance.COLOSSUS_PACE);
    }

    private void pace(String name, GolemUpgrade one, double by) {
        bonus(Attributes.MOVEMENT_SPEED, name, has(one) ? SculptorBalance.speedFor(by) : 0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }

    /** Ticks since the magic landed that makes a Colossus of it, or -1. Its strength is there at once, only its size takes a while. */
    private int growing = -1;
    private static final int GROWS_FROM = 14, GROWS_FOR = 34;

    /** The Colossus it is about to become grows before everybody's eyes. */
    public void growsSlowly() {
        growing = 0;
    }

    private double grown() {
        double share = growing < 0 ? 1 : Math.max(0, Math.min(1, (growing - GROWS_FROM) / (double) GROWS_FOR));
        return share * share * (3 - 2 * share);
    }

    /** Every tick. */
    void growTick() {
        if (growing < 0) return;
        if (++growing > GROWS_FROM + GROWS_FOR) growing = -1;
        if (growing < 0 || growing > GROWS_FROM) size();
    }

    /**
     * When it joins the world: saved in the middle of growing it would stay as small as it was, and one saved before 12-30 still has the
     * speeds that counted twice.
     */
    void fullSize() {
        size();
        smithPace();
        upgradePace();
    }

    private void size() {
        if (has(GolemUpgrade.COLOSSUS)) bonus(Attributes.SCALE, "colossus", SculptorBalance.COLOSSUS_SCALE * grown(), AttributeModifier.Operation.ADD_VALUE);
    }

    private void bonus(net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> what, String name, double by, AttributeModifier.Operation how) {
        AttributeInstance value = golem.getAttribute(what);
        if (value == null) return;
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "golem_" + name);
        value.removeModifier(id);
        if (by != 0) value.addPermanentModifier(new AttributeModifier(id, by, how));
    }

    /** What is being fitted, for the players who look on; null when it is over. */
    public void showFitting(@Nullable GolemUpgrade one, int stage) {
        if (fitting == one && fittingStage == stage) return;
        fitting = one;
        fittingStage = stage;
        send();
    }

    /** The sitting it is wanted at or stands in, or null. */
    @Nullable
    public GolemFitting wantedAt() {
        return GolemFitting.of(golem);
    }

    private void change(net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> what, double by, AttributeModifier.Operation how) {
        AttributeInstance value = golem.getAttribute(what);
        if (value == null) return;
        value.removeModifier(SMITH_PLATES);
        if (by != 0) value.addPermanentModifier(new AttributeModifier(SMITH_PLATES, by, how));
    }

    // ---- doors ----------------------------------------------------------------------------------------------------

    /** Where it is indoors, for the way out: the door and the spot outside. */
    record Indoors(String dimension, BlockPos door, Direction into, Vec3 outside) {
        /** The same way measured again from the blocks as they are now; null while it can't be used. */
        @Nullable
        GolemDoorWay again(ServerLevel level) {
            return GolemDoorWay.again(level, door, into);
        }
    }

    private static final String CROSSING = "dynamicvillages_golem_crossing", INDOORS = "dynamicvillages_golem_indoors";
    @Nullable private Indoors indoors;
    /** The door it is walking through right now. */
    @Nullable private GolemDoorWay passing;
    private boolean small;
    /** Since when it finds no way out, or -1. */
    private long lockedInSince = -1;

    @Nullable
    Indoors indoors() {
        return indoors;
    }

    /**
     * Whether it is still in the room it went into. A golem that came out another way (a hole in the wall, led, a portal,
     * a command) forgets the room where it stands.
     */
    public boolean isStillIndoors(ServerLevel level) {
        if (indoors == null) return false;
        BlockPos door = indoors.door();
        boolean left = !indoors.dimension().equals(level.dimension().location().toString())
                || !door.closerToCenterThan(golem.position(), ROOM_REACH) || !level.isLoaded(door);
        if (!left && !isInRoom(door)) {
            Vec3 in = golem.position().subtract(Vec3.atBottomCenterOf(door));
            boolean beforeTheDoor = in.x * indoors.into().getStepX() + in.z * indoors.into().getStepZ() < 0;
            left = beforeTheDoor || level.canSeeSky(golem.blockPosition().above(2));
        }
        if (left) endCrossing(null);
        return !left;
    }

    /** It woke up here: in a room with a door it knows the way out by that. */
    void wokeUp(ServerLevel level, VillageManager in) {
        for (Building building : in.getBuildings()) {
            if (building instanceof GolemWorkshopBuilding workshop && workshop.isYard() || !building.isInRoom(golem.blockPosition())) continue;
            GolemDoorWay way = GolemDoorWay.into(level, building);
            // Things stand about in there: out it only needs a spot by the door, not the straight walk.
            if (way == null) way = GolemDoorWay.again(level, building.getDoorPos(), building.getInteriorDirection());
            if (way != null) endCrossing(way);
            return;
        }
    }

    private boolean isInRoom(BlockPos door) {
        VillageManager village = village();
        if (village == null) return false;
        for (Building building : village.getBuildings())
            if (door.equals(building.getDoorPos()) && building.isInRoom(golem.blockPosition())) return true;
        return false;
    }

    /** It wanted out and could not: after a while it is simply put outside. */
    void foundNoWayOut() {
        long now = golem.level().getGameTime();
        if (lockedInSince < 0) lockedInSince = now;
        else if (now - lockedInSince > LOCKED_IN_TICKS) putOutside();
    }

    /** Only looks: asked while a golem is still being made, when it has no state yet. */
    static boolean isInDoorway(IronGolem golem) {
        return golem.hasData(STATE) && golem.getData(STATE).small;
    }

    /** From its first step into a doorway to its last out of it. */
    boolean isInADoorway() {
        return small || passing != null;
    }

    boolean isSmall() {
        return small;
    }

    /** From here until {@link #endCrossing} a save remembers the spot outside: loaded again, it stands there. */
    void beginCrossing(GolemDoorWay way) {
        passing = way;
        CompoundTag tag = way.save();
        tag.putString("Dimension", golem.level().dimension().location().toString());
        golem.getPersistentData().put(CROSSING, tag);
    }

    /** It is through, or back where it came from. {@code nowInside}: the way it went in by, or null when it is outside. */
    void endCrossing(@Nullable GolemDoorWay nowInside) {
        passing = null;
        golem.getPersistentData().remove(CROSSING);
        lockedInSince = -1;
        String dimension = golem.level().dimension().location().toString();
        indoors = nowInside == null ? null : new Indoors(dimension, nowInside.door(), nowInside.into(), nowInside.outside());
        if (nowInside == null) {
            golem.getPersistentData().remove(INDOORS);
            return;
        }
        CompoundTag tag = nowInside.save();
        tag.putString("Dimension", dimension);
        golem.getPersistentData().put(INDOORS, tag);
    }

    /** The door it stood in when it was last saved: open still, for nobody has shut it. */
    @Nullable private BlockPos leftOpen;

    /** Back in the world and with the ground around it there: it shuts the door it had left open. */
    void shutTheDoorBehindIt() {
        if (leftOpen == null || !(golem.level() instanceof ServerLevel level) || !level.isLoaded(leftOpen)) return;
        RouteDoorHandler.shutDoorAt(level, leftOpen, golem);
        leftOpen = null;
    }

    /** It fell in a doorway: nobody else would shut the door it opened. */
    void shutItsDoor(ServerLevel level) {
        if (passing != null) passing.shut(level, golem);
        passing = null;
    }

    void setSmall(boolean now) {
        if (small == now) return;
        small = now;
        golem.refreshDimensions();
    }

    /** The last resort: out of a room with no way out. Walled up on the outside too, it stays where it is. */
    private void putOutside() {
        if (indoors != null && golem.level() instanceof ServerLevel level && GolemDoorWay.fits(level, indoors.outside())) golem.moveTo(indoors.outside().x, indoors.outside().y, indoors.outside().z, golem.getYRot(), 0);
        endCrossing(null);
    }

    /** Joining a world: a golem saved in a doorway stands outside, one saved indoors knows its way out. */
    private void loadDoors() {
        CompoundTag data = golem.getPersistentData();
        if (data.contains(CROSSING)) {
            CompoundTag tag = data.getCompound(CROSSING);
            Vec3 out = GolemDoorWay.savedOutside(tag);
            // Taken to another dimension in the middle of it, that spot means nothing.
            if (tag.getString("Dimension").equals(golem.level().dimension().location().toString())) {
                golem.setPos(out.x, out.y, out.z);
                leftOpen = NbtUtils.readBlockPos(tag, "Door").orElse(null);
            }
            data.remove(CROSSING);
            data.remove(INDOORS);
        } else if (data.contains(INDOORS)) {
            CompoundTag tag = data.getCompound(INDOORS);
            NbtUtils.readBlockPos(tag, "Door").ifPresent(door ->
                    indoors = new Indoors(tag.getString("Dimension"), door, GolemDoorWay.savedInto(tag), GolemDoorWay.savedOutside(tag)));
        }
    }

    // ---- moves ----------------------------------------------------------------------------------------------------

    /** Where the walk through a door it is in began; only means something during one. */
    @Nullable private GolemStatePayload.Door door;

    @Nullable
    public GolemMove move() {
        // A move without a hold is over by itself; a walk through a door when the crossing says so.
        if (move != null && move.back() == 0 && door == null && golem.level().getGameTime() - moveBegan >= move.reached()) move = null;
        // A game can be over all at once, with nobody left to see it let go of the rope.
        if (move == GolemMove.TUG && moveReleased >= 0 && golem.level().getGameTime() - Math.max(moveReleased, moveBegan + move.reached()) >= move.back()) move = null;
        return move;
    }

    /** How long it has been in its move, ticks. */
    int moveAge() {
        return (int) (golem.level().getGameTime() - moveBegan);
    }

    boolean isReleased() {
        return moveReleased >= 0;
    }

    /** Waking up: nothing walks it out of that. */
    boolean staysPut() {
        GolemMove now = move();
        return now == GolemMove.WAKE_DRUID || now == GolemMove.WAKE_MAGE || now == GolemMove.WAKE_ANCIENT || now == GolemMove.RING || now == GolemMove.ADMIRE || now == GolemMove.GROW;
    }

    private long bellAt = -1;
    private float bellLoud;

    /** Three strokes; with {@code room} for it, it stops and swings its hip for them. */
    void ringBell(boolean room) {
        if (room) {
            golem.getNavigation().stop();
            play(GolemMove.RING);
        }
        strikes(2.0F);
    }

    /** The bell strikes at its moments from now on. */
    public void strikes(float loud) {
        bellAt = golem.level().getGameTime();
        bellLoud = loud;
    }

    /** Every tick, from the goal that never sleeps. */
    void bellTick(net.minecraft.server.level.ServerLevel level) {
        if (bellAt < 0) return;
        int at = (int) (level.getGameTime() - bellAt);
        for (int strike : GolemBellGoal.STRIKES) if (at == strike) GolemBellGoal.strike(level, golem, bellLoud);
        if (at > GolemBellGoal.STRIKES[2]) bellAt = -1;
    }

    public void play(GolemMove next) {
        play(next, 0);
    }

    /** Starts a move with {@code late} ticks of it already past, to go on from another without a gap. */
    void play(GolemMove next, int late) {
        move = next;
        moveBegan = golem.level().getGameTime() - late;
        moveReleased = -1;
        door = null;
        send();
    }

    /** A walk through a door: every client has to know where it began and which way it goes, for the move holds the way too. */
    void playDoor(GolemMove next, Vec3 start, float yaw, float pace) {
        move = next;
        moveBegan = golem.level().getGameTime();
        moveReleased = -1;
        door = new GolemStatePayload.Door(start.x, start.z, yaw, pace);
        send();
    }

    /** Lets the move it holds play out. */
    public void release() {
        if (move == null || moveReleased >= 0) return;
        moveReleased = golem.level().getGameTime();
        send();
    }

    /** Breaks the move off: every player's golem eases back to standing. */
    public void stop() {
        if (move == null && !flowerInHand) return;
        move = null;
        door = null;
        moveReleased = -1;
        flowerInHand = false;
        send();
    }

    /** The wood of the trunk it handles. */
    private net.minecraft.world.level.block.Block wood = net.minecraft.world.level.block.Blocks.OAK_LOG;

    /** For the next {@link GolemMove#LOG_CARRY}. */
    void carry(net.minecraft.world.level.block.Block wood) {
        this.wood = wood;
    }

    void showFlower(boolean shown) {
        if (flowerInHand == shown) return;
        flowerInHand = shown;
        send();
    }

    private GolemStatePayload payload() {
        GolemMove move = move();
        long now = golem.level().getGameTime();
        return new GolemStatePayload(golem.getId(), move == null ? "" : move.clip, move == null ? 0 : (int) (now - moveBegan),
                moveReleased < 0 ? -1 : (int) (now - moveReleased), (byte) waker.ordinal(), (byte) helper.ordinal(), (byte) Math.min(seams, 100),
                flowerInHand ? BuiltInRegistries.ITEM.getKey(flower).toString() : "", upgrades,
                (byte) (fitting == null ? -1 : fitting.ordinal()), (byte) fittingStage, move == null ? null : door, ancient,
                move == GolemMove.LOG_CARRY ? BuiltInRegistries.BLOCK.getKey(wood).toString() : "");
    }

    private void send() {
        if (!golem.level().isClientSide && golem.isAddedToLevel()) PacketDistributor.sendToPlayersTrackingEntity(golem, payload());
    }

    /** A player who comes near sees it as it is now, also in the middle of a move. */
    void sendTo(ServerPlayer player) {
        if (move() != null || waker != GolemWaker.NONE || helper != GolemHelper.NONE || seams > 0 || flowerInHand || upgrades != 0 || fitting != null || ancient) PacketDistributor.sendToPlayer(player, payload());
    }
}
