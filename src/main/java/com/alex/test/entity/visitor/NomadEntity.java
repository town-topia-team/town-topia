package com.alex.test.entity.visitor;

import com.alex.test.DynamicVillages;
import com.alex.test.village.visitors.NomadLogic;
import com.alex.test.village.visitors.NomadRecruitment;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.letters.Newcomer;
import com.alex.test.village.stats.HungerSystem;
import com.alex.test.village.stats.VillagerStats;
import com.alex.test.village.stats.WellbeingSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import com.alex.test.ui.VillagerMenu;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.UUID;

/** An unassigned traveller which only becomes a resident through token recruitment. */
public final class NomadEntity extends AbstractTravelerEntity {
    private static final String TAG_VILLAGE = "NomadVillage";
    private static final String LEGACY_TAG_SPAWN_ORIGIN = "NomadSpawnOrigin";
    @Nullable private UUID villageId;
    /** The job of the newcomer this is (village/letters), by ordinal; -1 for an ordinary nomad. */
    private static final net.minecraft.network.syncher.EntityDataAccessor<Integer> NEWCOMER =
            net.minecraft.network.syncher.SynchedEntityData.defineId(NomadEntity.class,
                    net.minecraft.network.syncher.EntityDataSerializers.INT);
    private static final String TAG_NEWCOMER = "Newcomer";
    private static final String TAG_NEWCOMER_VISIT = "NewcomerVisit";
    /** Server: how far a newcomer's visit is; null for an ordinary nomad. */
    @Nullable private com.alex.test.village.letters.NewcomerVisit visit;
    private final com.alex.test.village.letters.BoardSigning signing = new com.alex.test.village.letters.BoardSigning(this);

    public NomadEntity(EntityType<? extends PathfinderMob> type, Level level) { super(type, level); }

    @Override
    protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(NEWCOMER, -1);
    }

    /** Who this is when it is somebody who wrote a letter, else null: an ordinary nomad. */
    @Nullable
    public Newcomer newcomer() {
        int id = entityData.get(NEWCOMER);
        return id >= 0 && id < Newcomer.values().length ? Newcomer.values()[id] : null;
    }

    /** Before it is added to the world: it is this person from the first moment anybody sees it. */
    public void becomeNewcomer(Newcomer who) {
        entityData.set(NEWCOMER, who.ordinal());
        if (visit == null) visit = new com.alex.test.village.letters.NewcomerVisit(this);
    }

    /** The first arrival: their name, and what they can do (their own job for sure, no better than any nomad's). */
    public void arriveAs(Newcomer who) {
        becomeNewcomer(who);
        setCustomName(Component.literal(who.fullName()));
        Profession job = com.alex.test.village.letters.OpenJobs.job(who);
        ensureProfessionSkillsInitialized();
        restoreProfessionSkills(com.alex.test.village.villagers.core.ProfessionSkills.appendAssignedProfession(
                getProfessionSkills(), job, java.util.concurrent.ThreadLocalRandom.current()));
        if (who == Newcomer.CLERIC) setHealth(getMaxHealth() * 0.4F);
    }

    /** One arrival in four has heard what the village's posters ask for: the first job they know is one of those. */
    public void arriveForPosters(java.util.List<String> wanted) {
        if (wanted.isEmpty() || getRandom().nextInt(4) != 0) return;
        Profession job = Profession.byName(wanted.get(getRandom().nextInt(wanted.size())));
        if (job == Profession.NONE || job == Profession.CHILD) return;
        ensureProfessionSkillsInitialized();
        java.util.random.RandomGenerator random = java.util.concurrent.ThreadLocalRandom.current();
        var skills = com.alex.test.village.villagers.core.ProfessionSkills.rollInitial(random,
                com.alex.test.village.villagers.registry.VillagerJobManager.eligibleProfessions(), job);
        restoreProfessionSkills(!skills.isEmpty() ? skills : com.alex.test.village.villagers.core.ProfessionSkills
                .appendAssignedProfession(skills, job, random));
    }

    /** Every nomad has a name; whoever is hired keeps it (NomadRecruitment). */
    private void ensureNamed(ServerLevel level) {
        if (getCustomName() != null) return;
        setCustomName(Component.literal(com.alex.test.village.names.VillagerNameBook.get(level.getServer())
                .newName(getRandom()::nextInt)));
    }

    @Nullable public com.alex.test.village.letters.NewcomerVisit visit() { return visit; }

    /** A newcomer waits as long as it takes and leaves by game time alone, days later. */
    @Override protected boolean leavesByTheClock() { return visit == null; }

    @Override
    protected void onSetOff(ServerLevel level) {
        super.onSetOff(level);
        if (visit != null) visit.setsOff(level);
    }

    /**
     * On the player's side a newcomer looks and moves like their job (skin, hat, clips). On the server a nomad has none:
     * nothing there may take a visitor for a worker.
     */
    @Override
    public Profession getProfession() {
        Newcomer who = level().isClientSide ? newcomer() : null;
        return who != null ? com.alex.test.village.letters.OpenJobs.job(who) : super.getProfession();
    }

    @Override
    public void die(net.minecraft.world.damagesource.DamageSource source) {
        if (visit != null && level() instanceof ServerLevel server) visit.died(server);
        super.die(source);
    }

    @Nullable public UUID getVillageId() { return villageId; }
    public void setVillageId(@Nullable UUID villageId) { this.villageId = villageId; }

    @Override
    protected void tickTraveler(ServerLevel level) {
        ensurePublicStats();
        ensureNamed(level);
        if (visit != null && visit.tick(level)) return;
        if (com.alex.test.village.visitors.TravelerNight.tick(this, level)) return;
        if (signing.tick(level)) return;
        NomadLogic.tick(this, level);
    }

    @Override
    protected void reconcileLifecycle(ServerLevel level) {
        VillageManagerRegistry registry = VillageManagerRegistry.get(level.getServer());
        VillageManager manager = villageId != null ? registry.get(villageId) : null;
        if (manager == null && villageId == null) {
            manager = registry.findVillageAt(level, getSpawnOrigin());
            if (manager == null) manager = registry.findVillageAt(level, blockPosition());
            if (manager != null) {
                villageId = manager.getVillageId();
                setDepartureAtGameTime(manager.nomads().registerLegacyNomad(
                        level, getUUID(), getDepartureAtGameTime()));
            }
        }
        if (manager == null) return;
        Long authoritativeDeparture = manager.nomads().departureFor(getUUID());
        if (authoritativeDeparture == null) {
            finishVisit(level, "stale or unregistered nomad");
        } else if (getDepartureAtGameTime() != authoritativeDeparture) {
            setDepartureAtGameTime(authoritativeDeparture);
        }
    }

    @Override
    protected void onVisitEnded(ServerLevel level, String reason) {
        if (villageId == null || level.getServer() == null) return;
        VillageManager manager = VillageManagerRegistry.get(level.getServer()).get(villageId);
        if (manager != null) manager.nomads().finishNomad(getUUID(), level.getGameTime(), reason);
        if (visit != null) visit.ended(level);
    }

    @Override protected String lifecycleName() { return "Nomad"; }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (level().isClientSide) return InteractionResult.CONSUME;
        if (com.alex.test.village.visitors.TravelerNight.isAsleep(this)) {
            player.sendSystemMessage(Component.literal("This nomad is asleep. Come back in the morning."));
            return InteractionResult.SUCCESS;
        }
        // Village claims 11a: no talk and no hiring for a player the village's owner listed as Hostile.
        if (player instanceof ServerPlayer serverPlayer && villageId != null && serverPlayer.getServer() != null) {
            VillageManager village = VillageManagerRegistry.get(serverPlayer.getServer()).get(villageId);
            if (com.alex.test.village.claims.ClaimLock.isHostileIn(serverPlayer, village)) {
                com.alex.test.village.claims.ClaimLock.tellTravellerRefused(serverPlayer, village, false);
                return InteractionResult.SUCCESS;
            }
        }
        InteractionResult recruitment = NomadRecruitment.handleProfessionTokenUse(this, player, hand);
        if (recruitment.consumesAction()) return recruitment;
        if (player instanceof ServerPlayer serverPlayer) {
            ensurePublicStats();
            markUiOpened(serverPlayer);
            serverPlayer.openMenu(this,
                    buffer -> VillagerMenu.writeOpeningData(buffer, this, serverPlayer));
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    @Override
    public Component getDisplayName() {
        Component custom = getCustomName();
        return custom != null ? custom : Component.translatable("entity." + DynamicVillages.MODID + ".nomad");
    }

    private void ensurePublicStats() {
        if (!getBrainData().contains(HungerSystem.TAG_HUNGER)) {
            getBrainData().putFloat(HungerSystem.TAG_HUNGER, 100f);
        }
        if (!getBrainData().contains(WellbeingSystem.TAG_WELLBEING)) {
            if (getBrainData().contains("happiness") || getBrainData().contains("motivation")) {
                VillagerStats migrated = new VillagerStats();
                migrated.load(getBrainData());
                migrated.save(getBrainData());
            } else {
                getBrainData().putFloat(WellbeingSystem.TAG_WELLBEING, 100f);
            }
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (villageId != null) tag.putUUID(TAG_VILLAGE, villageId);
        Newcomer who = newcomer();
        if (who != null) tag.putString(TAG_NEWCOMER, who.name());
        if (visit != null) tag.put(TAG_NEWCOMER_VISIT, visit.save());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        // A Nomad is a non-member by type. Clear any stale resident link from
        // an older/broken save rather than allowing the generic NPC loader to
        // revive it on the next server start.
        setVillageLink(null);
        setProfession(Profession.NONE);
        villageId = tag.hasUUID(TAG_VILLAGE) ? tag.getUUID(TAG_VILLAGE) : null;
        Newcomer who = Newcomer.forJob(tag.getString(TAG_NEWCOMER));
        if (who != null) {
            becomeNewcomer(who);
            visit.load(tag.getCompound(TAG_NEWCOMER_VISIT));
        }
        if (tag.contains(LEGACY_TAG_SPAWN_ORIGIN) && level() instanceof ServerLevel serverLevel) {
            setSpawnOrigin(serverLevel,
                    net.minecraft.core.BlockPos.of(tag.getLong(LEGACY_TAG_SPAWN_ORIGIN)));
        }
    }
}
