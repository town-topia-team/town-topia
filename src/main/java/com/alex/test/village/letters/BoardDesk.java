package com.alex.test.village.letters;

import com.alex.test.Tr;
import com.alex.test.block.VillageBoardBlock;
import com.alex.test.entity.visitor.NomadEntity;
import com.alex.test.network.LettersPayloads;
import com.alex.test.network.LettersPayloads.Applicant;
import com.alex.test.network.LettersPayloads.Person;
import com.alex.test.network.LettersPayloads.Pin;
import com.alex.test.network.LettersPayloads.WishLine;
import com.alex.test.town.FirstStep;
import com.alex.test.town.MayorBookData;
import com.alex.test.town.MayorShop;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.PersonalityTraits;
import com.alex.test.village.claims.ClaimLock;
import com.alex.test.village.tokens.VillageTokenBinding;
import com.alex.test.village.names.VillageNames;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.core.ProfessionSkill;
import com.alex.test.village.villagers.registry.VillagerJobManager;
import com.alex.test.village.visitors.NomadRecruitment;
import com.alex.test.village.visitors.TravelerLifecycleRules;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;

/** The server's side of the Village Board window. Every click is checked here again; the window only asks. */
public final class BoardDesk {

    /** As far as a player may stand from the board, like from the Mayor. */
    private static final double REACH_SQR = 64.0;
    /** What the window has room for. */
    private static final int MOST_NAMES = 3;

    private BoardDesk() {}

    /** What a click did: the line for the window, and whether it is a refusal. */
    private record Answer(Component line, boolean bad) {
        static final Answer NONE = new Answer(Component.empty(), false);
        static Answer no(Component line) { return new Answer(line, true); }
        static Answer yes(Component line) { return new Answer(line, false); }
    }

    public static void open(ServerPlayer player, VillageManager village, BlockPos board) {
        send(player, village, board, true, Answer.NONE);
    }

    public static void act(ServerPlayer player, LettersPayloads.Act act) {
        ServerLevel level = player.serverLevel();
        BlockPos board = act.board();
        if (!level.isLoaded(board) || player.distanceToSqr(board.getX() + 0.5, board.getY() + 0.5, board.getZ() + 0.5) > REACH_SQR
                || !VillageBoardBlock.isMain(level.getBlockState(board))) return;
        VillageManager village = VillageManagerRegistry.get(level.getServer()).findVillageAt(level, board);
        if (village == null || village.getLevel() != level) return;
        send(player, village, board, false, answer(player, village, level, act));
    }

    private static Answer answer(ServerPlayer player, VillageManager village, ServerLevel level, LettersPayloads.Act act) {
        if (act.deed() == LettersPayloads.Deed.LOOK) return Answer.NONE;
        if (act.deed() == LettersPayloads.Deed.PAY) {
            Newcomer who = Newcomer.forJob(act.job());
            return who == null ? Answer.NONE : pay(player, village, level, who);
        }
        // The same right as giving somebody a job.
        if (!ClaimLock.mayIn(player, village, ClaimLock.Act.USE)) {
            return Answer.no(Tr.c("screen.dynamicvillages.board.no_right", "Only people %s trusts may do that here.",
                    village.claim().ownerName()));
        }
        return switch (act.deed()) {
            case INVITE -> invite(village, level, Newcomer.forJob(act.job()));
            case CANCEL -> cancel(village, level, Newcomer.forJob(act.job()));
            case PIN -> pin(player, village, level, job(act.job()));
            case UNPIN -> unpin(player, village, level, job(act.job()));
            case HIRE -> hire(player, village, level, job(act.job()), act.nomad());
            case LOOK, PAY -> Answer.NONE;
        };
    }

    // --- letters and jobs -------------------------------------------------------------------------------------------

    private static Answer invite(VillageManager village, ServerLevel level, @Nullable Newcomer who) {
        if (who == null) return Answer.NONE;
        LettersData data = LettersData.get(level.getServer());
        VillageLetters letters = data.of(village);
        if (letters.hasMet(who) || letters.invitation(who) != null) return Answer.NONE;
        if (!letters.canInvite(who)) {
            return Answer.no(Tr.c("screen.dynamicvillages.board.three_invited",
                    "Three invitations are open. Take one back first."));
        }
        boolean known = data.knownTo(village).contains(who);
        VillageFacts facts = VillageLook.at(village, level, true);
        letters.invite(who, facts, known);
        data.setDirty();
        LettersClock.look(village, level, data, who, facts, known, TravelerLifecycleRules.dayIndex(level.getDayTime()));
        return Answer.yes(Tr.c("screen.dynamicvillages.board.invited", "Your invitation to %s is on its way.", who.fullName()));
    }

    private static Answer cancel(VillageManager village, ServerLevel level, @Nullable Newcomer who) {
        if (who == null) return Answer.NONE;
        LettersData data = LettersData.get(level.getServer());
        if (!data.of(village).cancel(who)) return Answer.NONE;
        data.setDirty();
        return Answer.yes(Tr.c("screen.dynamicvillages.board.cancelled", "You took back your invitation to %s.", who.fullName()));
    }

    /** Opens a job for emeralds. Shared by the board's album and the Mayor's shop: same price, same right, same words. */
    private static Answer pay(ServerPlayer player, VillageManager village, ServerLevel level, Newcomer who) {
        if (!ClaimLock.mayIn(player, village, ClaimLock.Act.SHOP)) {
            return Answer.no(Component.literal(ClaimLock.shopRefusal(village)));
        }
        if (LettersData.get(level.getServer()).of(village).isOpen(who)) {
            return Answer.no(Tr.c("screen.dynamicvillages.board.already_open", "That job is already open here."));
        }
        if (!MayorShop.pay(player, village, who.price())) {
            return Answer.no(Tr.c("screen.dynamicvillages.board.too_few",
                    "That costs %s of this village's emeralds. You have %s.", who.price(),
                    MayorShop.villageEmeralds(player.getInventory(), village)));
        }
        OpenJobs.open(village, level, who, VillageLetters.Why.PAID);
        player.inventoryMenu.broadcastFullState();
        level.playSound(null, player.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 1F, 1F);
        Component line = Tr.c("chat.dynamicvillages.letters.paid", "The Mayor sells %s tokens from now on.", OpenJobs.jobName(who));
        LettersClock.tell(village, level, OpenJobs.villageLine(line));
        return Answer.yes(line);
    }

    /** From the Mayor's shop. The message for its result line. */
    public static MayorShop.Purchase payAtTheMayor(ServerPlayer player, VillageManager village, Newcomer who) {
        int before = MayorShop.villageEmeralds(player.getInventory(), village);
        Answer answer = pay(player, village, player.serverLevel(), who);
        int left = MayorShop.villageEmeralds(player.getInventory(), village);
        return new MayorShop.Purchase(!answer.bad(), answer.line().getString(), before - left, left);
    }

    // --- hiring -----------------------------------------------------------------------------------------------------

    @Nullable
    private static Profession job(String name) {
        for (Profession job : VillagerJobManager.eligibleProfessions()) if (job.name().equals(name)) return job;
        return null;
    }

    private static Answer pin(ServerPlayer player, VillageManager village, ServerLevel level, @Nullable Profession job) {
        if (job == null) return Answer.NONE;
        LettersData data = LettersData.get(level.getServer());
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (VillagerJobManager.professionForToken(stack) != job || !VillageTokenBinding.matches(stack, village)) continue;
            if (!data.of(village).pin(job.name())) {
                return Answer.no(Tr.c("screen.dynamicvillages.board.no_pin", "That job hangs here already, or the board is full."));
            }
            stack.shrink(1);
            player.inventoryMenu.broadcastFullState();
            data.setDirty();
            VillageBoards.changed(village, level);
            level.playSound(null, player.blockPosition(), SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 1F, 1F);
            return Answer.yes(Tr.c("screen.dynamicvillages.board.pinned", "Nomads who visit can put their name under it now."));
        }
        return Answer.no(Tr.c("screen.dynamicvillages.board.no_token",
                "You carry no such token of this village. The Mayor sells them."));
    }

    private static Answer unpin(ServerPlayer player, VillageManager village, ServerLevel level, @Nullable Profession job) {
        LettersData data = LettersData.get(level.getServer());
        if (job == null || !data.of(village).unpin(job.name())) return Answer.NONE;
        data.setDirty();
        ItemStack token = token(village, job);
        if (!player.getInventory().add(token)) player.drop(token, false);
        player.inventoryMenu.broadcastFullState();
        VillageBoards.changed(village, level);
        level.playSound(null, player.blockPosition(), SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 1F, 1F);
        return Answer.NONE;
    }

    private static ItemStack token(VillageManager village, Profession job) {
        ItemStack token = new ItemStack(VillagerJobManager.tokenItem(job));
        VillageTokenBinding.bind(token, village);
        return token;
    }

    private static Answer hire(ServerPlayer player, VillageManager village, ServerLevel level, @Nullable Profession job,
                               java.util.UUID nomadId) {
        LettersData data = LettersData.get(level.getServer());
        VillageLetters letters = data.of(village);
        if (job == null || !letters.pins().contains(job.name())) return Answer.NONE;
        if (!(level.getEntity(nomadId) instanceof NomadEntity nomad) || !canSign(nomad, village) || !letters.hasSigned(nomadId)) {
            return Answer.no(Tr.c("screen.dynamicvillages.board.gone", "They have left the village."));
        }
        Component name = nomad.getDisplayName();
        Component refusal = NomadRecruitment.hire(nomad, player, village, level, job, token(village, job));
        if (refusal != null) return Answer.no(refusal);
        letters.unpin(job.name());
        letters.signed.remove(nomadId);
        data.setDirty();
        VillageBoards.changed(village, level);
        return Answer.yes(Tr.c("screen.dynamicvillages.board.hired", "%s works for the village now.", name));
    }

    /** Somebody who may put their name down: a guest who is staying, and a newcomer only once they have shown their work. */
    static boolean canSign(NomadEntity nomad, VillageManager village) {
        return nomad.isAlive() && !nomad.isRemoved() && village.getVillageId().equals(nomad.getVillageId())
                && !nomad.isReturningHome() && !village.nomads().isOffended(nomad.getUUID())
                && (nomad.visit() == null || nomad.visit().isDone());
    }

    // --- what the window shows --------------------------------------------------------------------------------------

    private static void send(ServerPlayer player, VillageManager village, BlockPos board, boolean open, Answer answer) {
        ServerLevel level = player.serverLevel();
        LettersData data = LettersData.get(level.getServer());
        VillageLetters letters = data.of(village);
        Set<Newcomer> known = data.knownTo(village);
        VillageFacts facts = VillageLook.at(village, level, true);
        List<Person> people = new ArrayList<>();
        for (Newcomer who : Newcomer.values()) {
            VillageLetters.Invitation invitation = letters.invitation(who);
            List<WishLine> wishes = new ArrayList<>();
            for (int i = 0; i < who.wishes().size(); i++) {
                Wish asked = who.wishes().get(i);
                if (known.contains(who) && !who.asksKnownOwner(asked)) continue;
                Wish wish = asked.in(facts);
                boolean met = invitation != null && (invitation.metBits() & 1 << i) != 0 || wish.metBy(facts);
                wishes.add(new WishLine(wish.kind(), wish.what(), wish.need(), met ? wish.need() : wish.have(facts), met));
            }
            people.add(new Person(who, letters.hasMet(who), letters.isOpen(who), letters.letters().contains(who),
                    invitation != null, invitation != null && invitation.comesOn() >= 0, letters.isVisiting(who), wishes));
        }
        long working = 0L;
        for (VillagerModel model : village.getVillagers()) {
            if (model.puppet() != null && model.puppet().isAlive()) working |= 1L << model.puppet().getProfession().ordinal();
        }
        List<Pin> pins = new ArrayList<>();
        for (String name : letters.pins()) {
            Profession job = job(name);
            if (job != null) pins.add(new Pin(name, applicants(village, level, letters, job)));
        }
        PacketDistributor.sendToPlayer(player, new LettersPayloads.State(open, board, VillageNames.plain(village, VillageNames.Form.TITLE),
                letters.size().ordinal(), village.getVillagers().size(),
                ClaimLock.mayIn(player, village, ClaimLock.Act.USE), ClaimLock.mayIn(player, village, ClaimLock.Act.SHOP),
                MayorShop.villageEmeralds(player.getInventory(), village), working, nextStep(player, village),
                answer.line().getString(), answer.bad(), people, pins));
    }

    private static List<Applicant> applicants(VillageManager village, ServerLevel level, VillageLetters letters, Profession job) {
        List<Applicant> out = new ArrayList<>();
        for (java.util.UUID id : letters.signed) {
            if (out.size() >= MOST_NAMES) break;
            if (!(level.getEntity(id) instanceof NomadEntity nomad) || !canSign(nomad, village)) continue;
            Newcomer who = nomad.newcomer();
            if (who != null && OpenJobs.job(who) != job) continue;
            int skill = 1;
            for (ProfessionSkill one : nomad.getProfessionSkills()) if (one.profession() == job) skill = one.level();
            List<PersonalityTraits.Trait> traits = PersonalityTraits.of(nomad.personality());
            out.add(new Applicant(id, nomad.getId(), nomad.getDisplayName().getString(), skill,
                    traits.isEmpty() ? -1 : traits.get(0).ordinal()));
        }
        return out;
    }

    /** The first of the Mayor's first steps still open, or -1. */
    private static int nextStep(ServerPlayer player, VillageManager village) {
        int done = MayorBookData.get(player.server).tickSteps(village) | FirstStep.offIn(village);
        for (FirstStep step : FirstStep.values()) if ((done & step.bit()) == 0) return step.ordinal();
        return -1;
    }
}
