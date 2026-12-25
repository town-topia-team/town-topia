package com.alex.test.village.visitors;

import com.alex.test.Tr;
import com.alex.test.entity.peddler.PeddlerWares;
import com.alex.test.entity.visitor.VisitorEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.claims.VillageClaims;
import com.alex.test.village.economy.MarketPrices;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * A forged letter handed to a merchant (docs/features/visitors/2026-12-21-night-peddler-wares-crow-letter.md): he stands and
 * reads it, then either believes it (pays a tenth more for goods this visit, and has a third more to spend) or spots the fake
 * (pays a tenth less). One letter a merchant. It takes the place of the rumour that the village dealt with the Night
 * Peddler ({@link VisitorEntity#heardRumour}), never on top of it. The odds and sums are in {@link PeddlerWares}.
 */
public final class MerchantLetter {

    private MerchantLetter() {}

    public enum Verdict { NONE, BELIEVED, SPOTTED }

    /** He reads this long (2.5 s) before he says what he thinks. */
    static final int READ_TICKS = 50;
    /** Players this near hear him (blocks), as they hear the rumour. */
    private static final double HEARD = 48;

    /**
     * {@code player} hands him the letter in {@code held}; used up unless he already had one, or the player is not one
     * of {@code village}'s own people (VillageClaims.belongsTo): one spotted costs the whole village, so a player
     * from elsewhere may not try it on them.
     */
    public static void hand(ServerPlayer player, VisitorEntity merchant, ItemStack held, VillageManager village) {
        if (!VillageClaims.belongsTo(player, village)) {
            player.displayClientMessage(Tr.c("chat.dynamicvillages.merchant.letter.outsider",
                    "\"Letters for this village come from its own people, friend.\""), true);
            return;
        }
        if (merchant.isReadingLetter()) {
            stillReading(player);
            return;
        }
        if (merchant.hasLetter()) {
            player.displayClientMessage(Tr.c("chat.dynamicvillages.merchant.letter.again",
                    "\"One letter is enough for me, friend.\""), true);
            return;
        }
        ServerLevel level = player.serverLevel();
        merchant.holdDisplayItem(held, level.getGameTime() + READ_TICKS + 20);
        held.consume(1, player);
        merchant.takeLetter(PeddlerWares.letterBelieved(merchant.getRandom()::nextInt) ? Verdict.BELIEVED : Verdict.SPOTTED,
                READ_TICKS);
        pageTurn(level, merchant);
        player.displayClientMessage(Tr.c("chat.dynamicvillages.merchant.letter.reading",
                "The merchant breaks the seal and reads slowly..."), true);
    }

    /** He will not trade or take another letter until he is done. */
    public static void stillReading(ServerPlayer player) {
        player.displayClientMessage(Tr.c("chat.dynamicvillages.merchant.letter.busy", "He is still reading."), true);
    }

    /** Each tick he reads, {@code left} ticks to go: eyes down on the page. */
    public static void read(ServerLevel level, VisitorEntity merchant, int left) {
        Vec3 ahead = Vec3.directionFromRotation(0, merchant.yBodyRot);
        merchant.getLookControl().setLookAt(merchant.getX() + ahead.x, merchant.getY() + 0.9, merchant.getZ() + ahead.z, 30, 40);
        if (left == READ_TICKS / 2) pageTurn(level, merchant);
    }

    private static void pageTurn(ServerLevel level, VisitorEntity merchant) {
        level.playSound(null, merchant.getX(), merchant.getY() + 1, merchant.getZ(), SoundEvents.BOOK_PAGE_TURN,
                SoundSource.NEUTRAL, 1.0F, 1.0F);
    }

    /** He has read it: what he thinks, for everyone near. From here on it counts. */
    public static void tell(ServerLevel level, VisitorEntity merchant, Verdict verdict) {
        boolean believed = verdict == Verdict.BELIEVED;
        int more = believed ? PeddlerWares.letterPurse(merchant.purse()) : 0;
        if (more > 0) merchant.setPurse(merchant.purse() + more);
        Component says = believed
                ? Tr.c("chat.dynamicvillages.merchant.letter.believed",
                        "The merchant smiles: \"A good word from my guild! Then I can pay a little more today.\"")
                : Tr.c("chat.dynamicvillages.merchant.letter.spotted",
                        "The merchant frowns: \"My guild master writes better than this. It is a fake!\"");
        Component means = (!believed ? Tr.c("chat.dynamicvillages.merchant.letter.less", "He pays 10%% less for goods this visit.")
                : more > 0 ? Tr.c("chat.dynamicvillages.merchant.letter.more_purse",
                        "He pays 10%% more for goods this visit and has %s more emeralds to spend.", more)
                : Tr.c("chat.dynamicvillages.merchant.letter.more", "He pays 10%% more for goods this visit."))
                .withStyle(ChatFormatting.GRAY);
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(merchant) > HEARD * HEARD) continue;
            p.sendSystemMessage(says);
            p.sendSystemMessage(means);
        }
        level.sendParticles(believed ? ParticleTypes.HAPPY_VILLAGER : ParticleTypes.ANGRY_VILLAGER,
                merchant.getX(), merchant.getY() + 1.8, merchant.getZ(), believed ? 8 : 4, 0.4, 0.3, 0.4, 0);
        level.playSound(null, merchant.getX(), merchant.getY() + 1.6, merchant.getZ(),
                believed ? SoundEvents.VILLAGER_YES : SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0F, 1.0F);
    }

    /** {@code cents} for a good with base price {@code basePrice} after his letter, or else the rumour he heard. */
    static int price(VisitorEntity merchant, int cents, int basePrice) {
        return switch (merchant.letter()) {
            case BELIEVED -> PeddlerWares.letterMore(cents, MarketPrices.ceiling(basePrice) * 100);
            case SPOTTED -> PeddlerWares.tenthLess(cents);
            case NONE -> merchant.heardRumour() ? PeddlerWares.tenthLess(cents) : cents;
        };
    }
}
