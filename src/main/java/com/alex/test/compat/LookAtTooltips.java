package com.alex.test.compat;

import com.alex.test.ClientConfig;
import com.alex.test.DynamicVillages;
import com.alex.test.ClientConfig.LookAtLine;
import com.alex.test.ClientConfig.TrainedJobs;
import com.alex.test.Tr;
import com.alex.test.api.JobLevels;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.visitor.NomadEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.TownHallBuilding;
import com.alex.test.village.names.VillageNames;
import com.alex.test.village.tokens.ItemFrameTokenRegistry;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.guard.behavior.GuardPostRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.neoforged.fml.loading.FMLEnvironment;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * What the look-at tooltips show (Jade, WTHIT, The One Probe), in one place so all three say the same: for a
 * villager or nomad its job and level, village, home, food and mood and what it is doing; for a building token in an
 * item frame whether the building counts, and why not. The {@code *Data} methods run on the server and fill a tag;
 * the {@code *Lines} methods turn that tag into lines, each one switchable in the client config.
 *
 * <p>Nothing here touches the tooltip mods' own classes, so it loads with or without them.
 */
public final class LookAtTooltips {

    private LookAtTooltips() {}

    /** The village this villager lives in, or null for nomads and villagers without one. */
    @Nullable
    public static VillageManager villageOf(NpcEntity npc) {
        if (!(npc.level() instanceof ServerLevel level)) return null;
        VillageManager mgr = npc.resolveVillageManager(level);
        return mgr != null && mgr.getModel(npc.getNpcId()) != null ? mgr : null;
    }

    private static String villageName(VillageManager mgr) {
        return VillageNames.plain(mgr, VillageNames.Form.TITLE);
    }

    /**
     * The player's own choice for this line. On a dedicated server (The One Probe builds its lines there) the client
     * config is never loaded, so the first settings are used.
     */
    private static boolean shows(LookAtLine line) {
        return FMLEnvironment.getDist().isClient() ? ClientConfig.lookAt(line) : line.onAtFirst();
    }

    private static TrainedJobs trainedJobs() {
        return FMLEnvironment.getDist().isClient() ? ClientConfig.lookAtTrainedJobs() : TrainedJobs.NOMADS;
    }

    private static int trainedJobsShown() {
        return FMLEnvironment.getDist().isClient() ? ClientConfig.lookAtTrainedJobsShown() : 3;
    }

    private static boolean realJob(@Nullable Profession job) {
        return job != null && job != Profession.NONE && job != Profession.CHILD;
    }

    private static MutableComponent jobName(Profession job) {
        return Component.translatableWithFallback(job.translationKey(), job.displayName());
    }

    // ---- villagers ----

    /** Server side: what only the server knows about a villager. */
    public static void villagerData(NpcEntity npc, CompoundTag tag) {
        try {
            // every job it has trained in (level above 0), nomads too
            CompoundTag trained = new CompoundTag();
            for (var skill : npc.getProfessionSkills()) {
                if (skill.level() <= 0 || !realJob(skill.profession())) continue;
                int kept = JobLevels.of(npc, skill.profession()); // an add-on's own level for this job
                trained.putInt(skill.profession().name(), kept >= 0 ? kept : skill.level());
            }
            if (!trained.isEmpty()) tag.put("trained", trained);

            VillageManager mgr = villageOf(npc);
            if (mgr == null) {
                tag.putFloat("intelligence", npc.storedIntelligence());
                return;
            }
            var model = mgr.getModel(npc.getNpcId());
            tag.putString("village", villageName(mgr));
            tag.putFloat("intelligence", model.brain().skills().intelligence());
            var needs = model.brain().needs();
            tag.putFloat("hunger", needs.hunger);
            tag.putFloat("wellbeing", needs.wellbeing);
            tag.putBoolean("starving", needs.hungerRules().isCritical(needs));
            tag.putBoolean("hungry", needs.hungerRules().isLow(needs));

            Profession job = npc.getProfession();
            if (realJob(job)) {
                int level = -1;
                for (var skill : npc.getProfessionSkills()) {
                    if (skill.profession() == job) level = skill.level();
                }
                int kept = JobLevels.of(npc, job); // an add-on's own level, as on its villager screen
                if (kept >= 0) level = kept;
                if (level >= 0) tag.putInt("skill", level);
            }
            Building home = mgr.getAssignedBedBuilding(npc.getNpcId());
            if (home != null) {
                tag.putString("home", home.getDisplayName());
            } else if (job != Profession.CHILD) {
                List<String> why = mgr.explainNoBed(model);
                tag.putString("no_bed", why == null || why.isEmpty() ? "" : why.get(0));
            }
            if (model.stuckRepaths() > 2) tag.putBoolean("stuck", true);
        } catch (RuntimeException ignored) {
            // a villager half loaded or between villages: show what was gathered
        }
    }

    /** The villager's lines: job, level and health first, then trained jobs, village and home, needs, activity, warnings. */
    public static List<Component> villagerLines(NpcEntity npc, CompoundTag d) {
        List<Component> tip = new ArrayList<>();
        if (!shows(LookAtLine.VILLAGERS)) return tip;
        boolean nomad = npc instanceof NomadEntity;
        Profession job = npc.getProfession();

        // job, level, health
        MutableComponent line = Component.empty();
        if (shows(LookAtLine.JOB)) {
            MutableComponent name = nomad ? Tr.c("tooltip.dynamicvillages.look_at.nomad", "Nomad")
                    : realJob(job) || job == Profession.CHILD ? jobName(job)
                    : Tr.c("tooltip.dynamicvillages.look_at.no_job", "No job");
            line.append(name.withStyle(ChatFormatting.GOLD));
            if (!nomad && shows(LookAtLine.JOB_LEVEL) && d.contains("skill")) {
                line.append(Component.literal(" " + d.getIntOr("skill", 0)).withStyle(ChatFormatting.YELLOW));
            }
        }
        if (shows(LookAtLine.HEALTH)) {
            if (!line.getSiblings().isEmpty()) line.append(Component.literal("  "));
            float hp = npc.getHealth();
            float max = npc.getMaxHealth();
            ChatFormatting colour = hp <= max * 0.3f ? ChatFormatting.RED : hp < max ? ChatFormatting.GOLD : ChatFormatting.GREEN;
            line.append(Component.literal("\u2764 " + (int) Math.ceil(hp) + "/" + Math.round(max)).withStyle(colour));
        }
        if (!line.getSiblings().isEmpty()) tip.add(line);

        // trained jobs, highest first
        TrainedJobs who = trainedJobs();
        if (d.contains("trained") && (who == TrainedJobs.EVERYONE || (who == TrainedJobs.NOMADS && nomad))) {
            CompoundTag trained = d.getCompoundOrEmpty("trained");
            List<String> names = new ArrayList<>(trained.keySet());
            names.sort((a, b) -> Integer.compare(trained.getIntOr(b, 0), trained.getIntOr(a, 0)));
            MutableComponent jobs = Component.empty();
            int listed = 0;
            for (String n : names) {
                if (listed >= trainedJobsShown()) break;
                if (!nomad && job != null && n.equals(job.name())) continue; // already on the first line
                Profession p = Profession.byName(n);
                if (!realJob(p)) continue;
                if (listed > 0) jobs.append(", ");
                jobs.append(jobName(p)).append(" " + trained.getIntOr(n, 0));
                listed++;
            }
            if (listed > 0) {
                tip.add((nomad ? Tr.c("tooltip.dynamicvillages.look_at.trained", "Trained: %s", jobs)
                        : Tr.c("tooltip.dynamicvillages.look_at.also", "Also: %s", jobs)).withStyle(ChatFormatting.GRAY));
            }
        }
        if (shows(LookAtLine.INTELLIGENCE) && d.contains("intelligence")) {
            tip.add(Tr.c("tooltip.dynamicvillages.look_at.intelligence", "Intelligence %s",
                    Math.round(d.getFloatOr("intelligence", 0f))).withStyle(ChatFormatting.AQUA));
        }

        // village and home
        if (shows(LookAtLine.VILLAGE) && d.contains("village")) {
            tip.add(Component.literal(d.getStringOr("village", "")).withStyle(ChatFormatting.GRAY));
        }
        if (d.contains("home")) {
            if (shows(LookAtLine.HOME)) {
                tip.add(Tr.c("tooltip.dynamicvillages.look_at.home", "Home: %s", d.getStringOr("home", "")).withStyle(ChatFormatting.GRAY));
            }
        } else if (d.contains("no_bed") && shows(LookAtLine.NO_BED_WARNING)) {
            String why = d.getStringOr("no_bed", "");
            tip.add((why.isBlank() ? Tr.c("tooltip.dynamicvillages.look_at.no_bed", "No bed")
                    : Tr.c("tooltip.dynamicvillages.look_at.no_bed_why", "No bed: %s", why)).withStyle(ChatFormatting.RED));
        }

        // food and mood, on one line when both are on
        MutableComponent needs = Component.empty();
        if (shows(LookAtLine.FOOD) && d.contains("hunger")) {
            boolean starving = d.getBooleanOr("starving", false);
            boolean hungry = d.getBooleanOr("hungry", false);
            int hunger = Math.round(d.getFloatOr("hunger", 0f));
            MutableComponent state = starving ? Tr.c("tooltip.dynamicvillages.look_at.starving", "Starving %s%%", hunger)
                    : hungry ? Tr.c("tooltip.dynamicvillages.look_at.hungry", "Hungry %s%%", hunger)
                    : Tr.c("tooltip.dynamicvillages.look_at.fed", "Fed %s%%", hunger);
            needs.append(Tr.c("tooltip.dynamicvillages.look_at.food", "Food: ").withStyle(ChatFormatting.GRAY))
                    .append(state.withStyle(starving ? ChatFormatting.RED : hungry ? ChatFormatting.GOLD : ChatFormatting.GREEN));
        }
        if (shows(LookAtLine.MOOD) && d.contains("wellbeing")) {
            if (!needs.getSiblings().isEmpty()) needs.append(Component.literal("   "));
            int wellbeing = Math.round(d.getFloatOr("wellbeing", 0f));
            boolean sad = npc.isSad();
            needs.append(Tr.c("tooltip.dynamicvillages.look_at.mood", "Mood: ").withStyle(ChatFormatting.GRAY))
                    .append((sad ? Tr.c("tooltip.dynamicvillages.look_at.mood_sad", "%s%%, sad", wellbeing)
                            : Component.literal(wellbeing + "%")).withStyle(sad ? ChatFormatting.BLUE : ChatFormatting.WHITE));
        }
        if (!needs.getSiblings().isEmpty()) tip.add(needs);

        if (shows(LookAtLine.ACTIVITY)) {
            String status = npc.workStatus();
            if (status != null && !status.isBlank()) tip.add(Component.literal(status).withStyle(ChatFormatting.WHITE));
        }
        if (shows(LookAtLine.STUCK_WARNING) && d.getBooleanOr("stuck", false)) {
            tip.add(Tr.c("tooltip.dynamicvillages.look_at.stuck", "Having trouble getting somewhere").withStyle(ChatFormatting.RED));
        }
        return tip;
    }

    // ---- building tokens in item frames ----

    /** An item frame holding a TownTopia item (a building token, a guard post token, or something on show). */
    public static boolean isTokenFrame(Object entity) {
        return entity instanceof ItemFrame frame && !frame.getItem().isEmpty()
                && DynamicVillages.MODID.equals(BuiltInRegistries.ITEM.getKey(frame.getItem().getItem()).getNamespace());
    }

    /** Server side: the building this token frame belongs to, and whether it counts. */
    public static void buildingData(ItemFrame frame, CompoundTag tag) {
        if (!(frame.level() instanceof ServerLevel level)) return;
        try {
            var item = frame.getItem();
            VillageManagerRegistry villages = VillageManagerRegistry.get(level.getServer());
            // a guard post is never a building: say whether the post works instead
            if (ItemFrameTokenRegistry.isGuardPostToken(item)) {
                tag.putBoolean("post", true);
                VillageManager mgr = villages.findVillageAt(level, frame.blockPosition());
                if (mgr != null) tag.putString("village", villageName(mgr));
                tag.putBoolean("valid", GuardPostRegistry.get(level).isValidPost(level, frame.blockPosition()));
                return;
            }
            // trophies, tools, job tokens and other TownTopia items in a frame are only on show
            if (!ItemFrameTokenRegistry.isToken(item)) {
                tag.putBoolean("shown", true);
                return;
            }
            for (VillageManager mgr : villages.all()) {
                if (mgr.getLevel() != level) continue;
                for (Building b : mgr.getBuildings()) {
                    if (!frame.getUUID().equals(b.getItemFrameId()) && !frame.getPos().equals(b.getItemFramePos())) continue;
                    tag.putString("building", b.getDisplayName());
                    tag.putString("village", villageName(mgr));
                    tag.putBoolean("valid", b.isValid());
                    tag.putBoolean("shape", b.isShapeValid());
                    tag.putBoolean("access", b.isAccessValid());
                    if (b instanceof TownHallBuilding) tag.putInt("villagers", mgr.getVillagers().size());
                    return;
                }
            }
        } catch (RuntimeException ignored) {
            // a village loading or unloading: no lines this time
        }
    }

    /** The token frame's lines: the building and village, whether it works, and what to check when it does not. */
    public static List<Component> buildingLines(CompoundTag d) {
        List<Component> tip = new ArrayList<>();
        if (!shows(LookAtLine.BUILDING_TOKENS) || d.getBooleanOr("shown", false)) return tip;
        if (d.getBooleanOr("post", false)) {
            MutableComponent title = Tr.c("tooltip.dynamicvillages.look_at.guard_post", "Guard post").withStyle(ChatFormatting.GOLD);
            if (d.contains("village")) title.append(Component.literal("  " + d.getStringOr("village", "")).withStyle(ChatFormatting.GRAY));
            tip.add(title);
            if (d.getBooleanOr("valid", false)) {
                tip.add(Tr.c("tooltip.dynamicvillages.look_at.guard_post_working", "Working: guards keep watch here").withStyle(ChatFormatting.GREEN));
            } else {
                tip.add(Tr.c("tooltip.dynamicvillages.look_at.not_working", "Not working").withStyle(ChatFormatting.RED));
                tip.add((d.contains("village")
                        ? Tr.c("tooltip.dynamicvillages.look_at.guard_post_walk", "Can villagers walk to it from the village?")
                        : Tr.c("tooltip.dynamicvillages.look_at.guard_post_border", "Is it inside a village's border?"))
                        .withStyle(ChatFormatting.GRAY));
            }
            return tip;
        }
        if (!d.contains("building")) {
            tip.add(Tr.c("tooltip.dynamicvillages.look_at.not_registered", "Not registered as a building yet").withStyle(ChatFormatting.RED));
            tip.add(Tr.c("tooltip.dynamicvillages.look_at.not_registered_hint", "Is it inside a village's border, on or beside the door?")
                    .withStyle(ChatFormatting.GRAY));
            return tip;
        }
        tip.add(Component.literal(d.getStringOr("building", "")).withStyle(ChatFormatting.GOLD)
                .append(Component.literal("  " + d.getStringOr("village", "")).withStyle(ChatFormatting.GRAY)));
        if (d.getBooleanOr("valid", false)) {
            tip.add(Tr.c("tooltip.dynamicvillages.look_at.working", "Working").withStyle(ChatFormatting.GREEN));
        } else {
            tip.add(Tr.c("tooltip.dynamicvillages.look_at.not_working", "Not working").withStyle(ChatFormatting.RED));
            if (!d.getBooleanOr("shape", false)) {
                tip.add(Tr.c("tooltip.dynamicvillages.look_at.bad_shape", "The room isn't closed, or is missing what it needs")
                        .withStyle(ChatFormatting.GRAY));
            }
            if (!d.getBooleanOr("access", false)) {
                tip.add(Tr.c("tooltip.dynamicvillages.look_at.no_access", "Villagers can't walk in: check the door and floor")
                        .withStyle(ChatFormatting.GRAY));
            }
        }
        if (d.contains("villagers") && shows(LookAtLine.TOWN_HALL_VILLAGERS)) {
            tip.add(Tr.c("tooltip.dynamicvillages.look_at.villagers", "%s villagers", d.getIntOr("villagers", 0)).withStyle(ChatFormatting.GRAY));
        }
        return tip;
    }
}
