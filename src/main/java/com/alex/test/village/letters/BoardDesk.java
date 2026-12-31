package com.alex.test.village.letters;

import com.alex.test.Tr;
import com.alex.test.block.VillageBoardBlock;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.entity.visitor.NomadEntity;
import com.alex.test.network.LettersPayloads;
import com.alex.test.network.LettersPayloads.Guest;
import com.alex.test.network.LettersPayloads.JobLine;
import com.alex.test.network.LettersPayloads.Person;
import com.alex.test.network.LettersPayloads.Skill;
import com.alex.test.network.LettersPayloads.Space;
import com.alex.test.network.LettersPayloads.WishLine;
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
import com.alex.test.village.visitors.TravelerNight;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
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
    /** Of the village's own people without a job: enough to choose from. */
    private static final int MOST_OWN = 30;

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
        Answer answer = answer(player, village, level, act);
        // Only noted down: the window knows what it has shown.
        if (act.deed() != LettersPayloads.Deed.SEEN) send(player, village, board, false, answer);
    }

    private static Answer answer(ServerPlayer player, VillageManager village, ServerLevel level, LettersPayloads.Act act) {
        if (act.deed() == LettersPayloads.Deed.LOOK) return Answer.NONE;
        if (act.deed() == LettersPayloads.Deed.PAY) {
            Newcomer who = Newcomer.forJob(act.job());
            return who == null ? Answer.NONE : pay(player, village, level, who);
        }
        if (act.deed() == LettersPayloads.Deed.SEEN) {
            LettersData data = LettersData.get(level.getServer());
            Newcomer who = Newcomer.forJob(act.job());
            if (who != null && data.of(village).sawOpen(player.getUUID(), who)) data.setDirty();
            return Answer.NONE;
        }
        // The same right as giving somebody a job.
        if (!ClaimLock.mayIn(player, village, ClaimLock.Act.USE)) {
            return Answer.no(Tr.c("screen.dynamicvillages.board.no_right", "Only people %s trusts may do that here.",
                    village.claim().ownerName()));
        }
        return switch (act.deed()) {
            case INVITE -> invite(village, level, Newcomer.forJob(act.job()));
            case CANCEL -> cancel(village, level, Newcomer.forJob(act.job()));
            case HANG -> hang(player, village, level, job(act.job()));
            case TAKE_DOWN -> takeDown(player, village, level, job(act.job()));
            case HIRE -> hire(player, village, level, act);
            case BANNER -> banner(player, village, level, BoardPath.byName(act.job()));
            case LOOK, PAY, SEEN -> Answer.NONE;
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
        boolean brings = BuildingSale.brings(village, level, who);
        letters.invite(who, facts, known);
        data.setDirty();
        if (brings) BuildingSale.tellNew(village, level, who);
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

    /** Opens a job for emeralds. */
    private static Answer pay(ServerPlayer player, VillageManager village, ServerLevel level, Newcomer who) {
        if (!ClaimLock.mayIn(player, village, ClaimLock.Act.SHOP)) {
            return Answer.no(Component.literal(ClaimLock.shopRefusal(village)));
        }
        if (LettersData.get(level.getServer()).of(village).isOpen(who)) {
            return Answer.no(Tr.c("screen.dynamicvillages.board.already_open", "That job is already open here."));
        }
        if (!MayorShop.hasTownHall(village)) return noTownHall();
        if (!MayorShop.pay(player, village, who.price())) return tooFew(player, village, who.price());
        boolean brings = BuildingSale.brings(village, level, who);
        OpenJobs.open(village, level, who, VillageLetters.Why.PAID);
        player.inventoryMenu.broadcastFullState();
        level.playSound(null, player.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 1F, 1F);
        Component line = Tr.c("chat.dynamicvillages.letters.paid", "The Mayor sells %s tokens from now on.", OpenJobs.jobName(who));
        LettersClock.tell(village, level, OpenJobs.villageLine(line));
        if (brings) BuildingSale.tellNew(village, level, who);
        return Answer.yes(line);
    }

    // --- hiring -----------------------------------------------------------------------------------------------------

    @Nullable
    private static Profession job(String name) {
        for (Profession job : VillagerJobManager.eligibleProfessions()) if (job.name().equals(name)) return job;
        return null;
    }

    /** Free. Whoever visits and knows the job may sign it, and a few come because of it (NomadEntity.arriveForPosters). */
    private static Answer hang(ServerPlayer player, VillageManager village, ServerLevel level, @Nullable Profession job) {
        if (job == null || !MayorShop.jobPrices(village, player).containsKey(job)) return Answer.NONE;
        if (!OpenJobs.isOpen(village, job)) return notOpen();
        LettersData data = LettersData.get(level.getServer());
        if (!data.of(village).hangPoster(job.name())) {
            return Answer.no(Tr.c("screen.dynamicvillages.board.no_poster", "That poster hangs here already, or the board is full."));
        }
        data.setDirty();
        VillageBoards.changed(village, level);
        level.playSound(null, player.blockPosition(), SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 1F, 1F);
        return Answer.yes(Tr.c("screen.dynamicvillages.board.hung", "The poster hangs. Nomads who know the job will see it."));
    }

    private static Answer notOpen() {
        return Answer.no(Tr.c("screen.dynamicvillages.board.not_open", "Nobody here knows that job yet. The People page says who does."));
    }

    /** One that was paid for with a token gives the token back. */
    private static Answer takeDown(ServerPlayer player, VillageManager village, ServerLevel level, @Nullable Profession job) {
        LettersData data = LettersData.get(level.getServer());
        VillageLetters letters = data.of(village);
        if (job == null) return Answer.NONE;
        boolean paid = letters.isPaid(job.name());
        if (!letters.takePosterDown(job.name())) return Answer.NONE;
        BoardSigning.forgetOld(village, level, letters);
        data.setDirty();
        if (paid) {
            ItemStack token = token(village, job);
            give(player, token);
            player.inventoryMenu.broadcastFullState();
        }
        VillageBoards.changed(village, level);
        level.playSound(null, player.blockPosition(), SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 1F, 1F);
        return Answer.yes(Tr.c("screen.dynamicvillages.board.taken_down", "The poster is down."));
    }

    /** Into the pockets, else at the feet. Minecraft lets a stack vanish that finds no place with a creative player. */
    private static void give(ServerPlayer player, ItemStack stack) {
        boolean vanishes = player.hasInfiniteMaterials() && player.getInventory().getFreeSlot() < 0;
        if (vanishes || !player.getInventory().add(stack)) player.drop(stack, false);
    }

    private static ItemStack token(VillageManager village, Profession job) {
        ItemStack token = new ItemStack(VillagerJobManager.tokenItem(job));
        VillageTokenBinding.bind(token, village);
        return token;
    }

    /** This village's token for the job in the player's pockets; empty without one. */
    private static ItemStack carried(ServerPlayer player, VillageManager village, Profession job) {
        Item wanted = VillagerJobManager.tokenItem(job);
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.is(wanted) && VillageTokenBinding.matches(stack, village)) return stack;
        }
        return ItemStack.EMPTY;
    }

    /**
     * Gives somebody a job: with the token that hangs there, else with one the player carries, else for the Mayor's price.
     * Everything is asked first and paid last, so a refusal costs nothing.
     */
    private static Answer hire(ServerPlayer player, VillageManager village, ServerLevel level, LettersPayloads.Act act) {
        Profession job = job(act.job());
        if (job == null) return Answer.NONE;
        if (!(level.getEntity(act.person()) instanceof NpcEntity person)) return gone();
        NomadEntity nomad = person instanceof NomadEntity guest ? guest : null;
        if (nomad != null ? !canSign(nomad, village) : !isFree(person, village)) return gone();
        if (nomad != null && !village.contains(nomad.blockPosition())) {
            return Answer.no(Tr.c("screen.dynamicvillages.board.outside", "%s is outside the village right now.", nomad.getDisplayName()));
        }
        if (nomad != null && TravelerNight.isAsleep(nomad)) {
            return Answer.no(Tr.c("screen.dynamicvillages.board.asleep", "%s is asleep. Come back in the morning.", nomad.getDisplayName()));
        }
        LettersData data = LettersData.get(level.getServer());
        VillageLetters letters = data.of(village);
        ItemStack token = letters.isPaid(job.name()) ? token(village, job) : carried(player, village, job);
        int price = 0;
        if (token.isEmpty()) {
            if (!OpenJobs.isOpen(village, job)) return notOpen();
            if (!ClaimLock.mayIn(player, village, ClaimLock.Act.SHOP)) return Answer.no(Component.literal(ClaimLock.shopRefusal(village)));
            if (!MayorShop.hasTownHall(village)) return noTownHall();
            Integer asked = MayorShop.jobPrices(village, player).get(job);
            if (asked == null) return Answer.no(Tr.c("screen.dynamicvillages.board.not_sold", "The Mayor does not sell that token."));
            price = asked;
            // The village grew, or the token the window counted on is gone: nobody pays more than they were shown.
            if (price > act.price()) {
                return Answer.no(Tr.c("screen.dynamicvillages.board.price_now", "The price is %s emeralds now. Nothing was paid.", price));
            }
            if (MayorShop.villageEmeralds(player.getInventory(), village) < price) return tooFew(player, village, price);
            token = token(village, job);
        }
        Component name = person.getDisplayName();
        Component refusal = nomad != null ? NomadRecruitment.hire(nomad, player, village, level, job, token)
                : VillagerJobManager.giveJob(person, player, village, level, job, token);
        if (refusal != null) return Answer.no(refusal);
        if (price > 0) MayorShop.pay(player, village, price);
        // A free poster came down with the token (OpenJobs.tokenUsed); a paid one has paid for this.
        letters.takePosterDown(job.name());
        letters.signed.remove(act.person());
        BoardSigning.forgetOld(village, level, letters);
        data.setDirty();
        player.inventoryMenu.broadcastFullState();
        VillageBoards.changed(village, level);
        return Answer.yes(Tr.c("screen.dynamicvillages.board.hired", "%s works for the village now.", name));
    }

    private static Answer gone() {
        return Answer.no(Tr.c("screen.dynamicvillages.board.gone", "They have left the village."));
    }

    private static Answer noTownHall() {
        return Answer.no(Tr.c("screen.dynamicvillages.board.no_town_hall", "The Mayor sells nothing while the Town Hall does not work."));
    }

    private static Answer tooFew(ServerPlayer player, VillageManager village, int price) {
        return Answer.no(Tr.c("screen.dynamicvillages.board.too_few", "That costs %s of this village's emeralds. You have %s.", price,
                MayorShop.villageEmeralds(player.getInventory(), village)));
    }

    /** Somebody who may put their name down: a guest who is staying, and a newcomer only once they have shown their work. */
    static boolean canSign(NomadEntity nomad, VillageManager village) {
        return nomad.isAlive() && !nomad.isRemoved() && village.getVillageId().equals(nomad.getVillageId())
                && !nomad.isReturningHome() && !village.nomads().isOffended(nomad.getUUID())
                && (nomad.visit() == null || nomad.visit().isDone());
    }

    /** One of the village's own grown people with nothing to do. */
    private static boolean isFree(@Nullable NpcEntity npc, VillageManager village) {
        return npc != null && npc.isAlive() && !npc.isRemoved() && npc.isVillageMember() && !(npc instanceof MayorEntity)
                && npc.getProfession() == Profession.NONE && npc.knockedDown() == null && village.getModel(npc.getNpcId()) != null;
    }

    /** A complete path's banner, once for the whole village. */
    private static Answer banner(ServerPlayer player, VillageManager village, ServerLevel level, @Nullable BoardPath path) {
        LettersData data = LettersData.get(level.getServer());
        if (path == null) return Answer.NONE;
        if (data.of(village).hasBanner(path)) {
            return Answer.no(Tr.c("screen.dynamicvillages.board.banner.taken", "The village has this banner already."));
        }
        if (!data.of(village).takeBanner(path)) return Answer.NONE;
        data.setDirty();
        ItemStack banner = PathBanner.of(path, VillageNames.plain(village, VillageNames.Form.IN_SENTENCE), level.registryAccess());
        give(player, banner);
        player.inventoryMenu.broadcastFullState();
        level.playSound(null, player.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.5F, 1F);
        return Answer.yes(Tr.c("screen.dynamicvillages.board.banner.got", "The banner is yours to hang up in the village."));
    }

    // --- what the window shows --------------------------------------------------------------------------------------

    private static void send(ServerPlayer player, VillageManager village, BlockPos board, boolean open, Answer answer) {
        ServerLevel level = player.serverLevel();
        LettersData data = LettersData.get(level.getServer());
        VillageLetters letters = data.of(village);
        Set<Newcomer> known = data.knownTo(village);
        VillageFacts facts = VillageLook.at(village, level, true);
        Set<Newcomer> notSold = BuildingSale.notSold(village, level);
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
                    invitation != null, invitation != null && invitation.comesOn() >= 0, letters.isVisiting(who), notSold.contains(who), wishes));
        }
        long working = 0L;
        for (VillagerModel model : village.getVillagers()) {
            if (model.puppet() != null && model.puppet().isAlive()) working |= 1L << model.puppet().getProfession().ordinal();
        }
        if (!letters.hasLooked(player.getUUID())) data.setDirty();
        int fresh = 0, banners = 0;
        for (Newcomer who : letters.freshFor(player.getUUID())) fresh |= 1 << who.ordinal();
        for (BoardPath path : BoardPath.values()) if (letters.hasBanner(path)) banners |= 1 << path.ordinal();
        NomadRecruitment.Space space = NomadRecruitment.space(village, level);
        PacketDistributor.sendToPlayer(player, new LettersPayloads.State(open, board, VillageNames.plain(village, VillageNames.Form.TITLE),
                letters.size().ordinal(), village.getVillagers().size(),
                ClaimLock.mayIn(player, village, ClaimLock.Act.USE), ClaimLock.mayIn(player, village, ClaimLock.Act.SHOP),
                MayorShop.villageEmeralds(player.getInventory(), village), working,
                answer.line().getString(), answer.bad(), people, letters.wanted(), letters.paidPosters(),
                guests(village, level, letters), jobs(player, village, letters), new Space(space.freeBeds(), space.food(), space.more()),
                fresh, banners, VillageBoards.everybodySeen(village)));
    }

    /** Everybody who can be hired today: the nomads first, then the village's own people without a job. */
    private static List<Guest> guests(VillageManager village, ServerLevel level, VillageLetters letters) {
        List<Guest> out = new ArrayList<>();
        long now = level.getGameTime(), clock = level.getDayTime();
        for (NomadEntity nomad : village.nomads().currentNomads(level)) {
            if (!canSign(nomad, village)) continue;
            Newcomer who = nomad.newcomer();
            long leavesOn = TravelerLifecycleRules.dayIndex(clock + Math.max(0L, nomad.getDepartureAtGameTime() - now));
            out.add(guest(nomad, who, (int) Math.clamp(leavesOn - TravelerLifecycleRules.dayIndex(clock), 0L, 99L), false,
                    letters.hasSigned(nomad.getUUID())));
        }
        int own = 0;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (own >= MOST_OWN || !isFree(npc, village)) continue;
            out.add(guest(npc, null, 0, true, false));
            own++;
        }
        return out;
    }

    private static Guest guest(NpcEntity npc, @Nullable Newcomer who, int leaves, boolean own, boolean signed) {
        List<Skill> skills = new ArrayList<>();
        for (ProfessionSkill one : npc.getProfessionSkills()) {
            // Somebody who came for one job takes no other.
            if (who == null || one.profession() == OpenJobs.job(who)) skills.add(new Skill(one.profession().name(), one.level()));
        }
        List<Integer> traits = new ArrayList<>();
        for (PersonalityTraits.Trait trait : PersonalityTraits.of(npc.personality())) traits.add(trait.ordinal());
        return new Guest(npc.getUUID(), npc.getDisplayName().getString(), who == null ? -1 : who.ordinal(), leaves, own, signed, skills, traits);
    }

    /** Every job the Mayor sells, or that can be given with a token that is there already. */
    private static List<JobLine> jobs(ServerPlayer player, VillageManager village, VillageLetters letters) {
        var prices = MayorShop.jobPrices(village, player);
        List<JobLine> out = new ArrayList<>();
        for (Profession job : VillagerJobManager.eligibleProfessions()) {
            boolean free = letters.isPaid(job.name()) || !carried(player, village, job).isEmpty();
            Integer price = prices.get(job);
            if (price != null || free) out.add(new JobLine(job.name(), price == null ? -1 : price, OpenJobs.isOpen(village, job), free,
                    VillagerJobManager.workplaceRefusal(village, job, null) == null));
        }
        return out;
    }
}
