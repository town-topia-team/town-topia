package com.alex.test.village.villagers.relichunter;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.entity.visitor.VisitorEntity;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.ConverseActivity;
import com.alex.test.village.brain.ItemLossLog;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.economy.MarketMemory;
import com.alex.test.village.social.ConversationScript;
import com.alex.test.village.social.MemoryTopic;
import com.alex.test.village.social.ThoughtIcon;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.villagers.enchanter.FetchExactBookActivity;
import com.alex.test.village.villagers.tradesman.behavior.TradesmanActivity;
import com.alex.test.village.visitors.MerchantPricing;
import com.alex.test.village.visitors.MerchantTransactions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.PotDecorations;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import com.alex.test.util.Legacy;

/**
 * The Relic Hunter selling a decorated pot to the visiting merchant, in the
 * shape of the enchanter's book sale: fetch the pot, walk to the merchant,
 * show it, agree, emeralds into the pack (banked at the end of work).
 *
 * <p>Price: {@link PotPrice#of} its faces (1 to 6), moved by the pots this
 * village sold lately under its own market key, so a flood of pots fetches
 * less. Under half the base the pot waits for a later visit.
 */
public final class PotSale extends Activity {

    /** The market memory's key for every pot: one market. */
    public static final String MARKET_KEY = "towntopia:decorated_pot";
    /** A pot is one piece, priced like a full stack: two half-stack lots, as a book. */
    private static final double POT_LOTS = 2.0;
    private static final int FLOOR_PERCENT = 50;

    private static final int LINE_TICKS = 40;
    private static final double TALK_RANGE_SQ = 2.8 * 2.8;
    private static final int MAX_APPROACH_TICKS = 20 * 45;

    private enum Step { FETCH, APPROACH, TALK }

    private final ItemStack pot;
    @Nullable private Activity sub;
    @Nullable private MoveActivity move;
    @Nullable private ConverseActivity talk;
    @Nullable private VisitorEntity merchant;
    private Step step;
    private int approachTicks;
    private boolean sold;
    private int paid;

    private PotSale(ItemStack pot, boolean carried) {
        this.pot = pot.copyWithCount(1);
        this.step = carried ? Step.APPROACH : Step.FETCH;
    }

    /** The faces of a pot as {@link PotPrice} reads them: an item id per face, "" for a brick face. */
    public static List<String> faces(ItemStack pot) {
        PotDecorations decorations = pot.getOrDefault(DataComponents.POT_DECORATIONS, PotDecorations.EMPTY);
        List<String> faces = new ArrayList<>(4);
        for (Item item : Legacy.potFaces(decorations)) {
            faces.add(item == Items.BRICK ? "" : BuiltInRegistries.ITEM.getKey(item).toString());
        }
        while (faces.size() < 4) faces.add("");
        return faces;
    }

    public static int basePrice(ItemStack pot) {
        return PotPrice.of(faces(pot));
    }

    /** A sale to make now, or null: a merchant trading and free, a pot of the village's worth selling. */
    @Nullable
    public static PotSale next(Context ctx) {
        VisitorEntity merchant = MerchantTransactions.openMerchant(ctx.level(), ctx.mgr());
        if (merchant == null || !merchant.takesNewSale()) return null;
        NpcEntity partner = merchant.tradeTalkPartner(ctx.level().getGameTime());
        if (partner != null && partner != ctx.npc()) return null;
        InventoryManager inv = ctx.npc().getInventory();
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            ItemStack stack = inv.getSlot(i);
            if (forSale(ctx, stack) && inv.mayUse(stack) && worthSelling(ctx, merchant, stack))
                return new PotSale(stack, true);
        }
        if (!inv.hasEmptySlot()) return null;
        ItemStack best = ItemStack.EMPTY;
        for (Building building : ctx.mgr().getBuildings()) {
            if (!(building instanceof StorageBuilding storage) || !storage.isValid()) continue;
            for (var chest : storage.inventories(ctx.level())) {
                for (int i = 0; i < chest.size(); i++) {
                    ItemStack stack = chest.peek(i);
                    if (storage.mayUse(ctx.level(), stack) && forSale(ctx, stack)
                            && worthSelling(ctx, merchant, stack)
                            && (best.isEmpty() || basePrice(stack) > basePrice(best))) {
                        best = stack;
                    }
                }
            }
        }
        return best.isEmpty() ? null : new PotSale(best, false);
    }

    private static boolean forSale(Context ctx, ItemStack stack) {
        return stack.is(Items.DECORATED_POT) && VillageItemOwnership.mayTrade(stack, ctx.mgr());
    }

    private static int liveCents(Context ctx, @Nullable VisitorEntity merchant, ItemStack pot) {
        int base = basePrice(pot);
        int cents = MarketMemory.get(ctx.level().getServer())
                .liveCents(ctx.mgr().getVillageId(), MARKET_KEY, base, MerchantPricing.today(ctx.level()));
        if (merchant != null && merchant.isWelcomeVisit()) cents = Math.min(
                com.alex.test.village.economy.MarketPrices.ceiling(base) * 100, cents * 2);
        return cents;
    }

    private static boolean worthSelling(Context ctx, VisitorEntity merchant, ItemStack pot) {
        int base = basePrice(pot);
        int cents = liveCents(ctx, merchant, pot);
        return !MarketMemory.underFloor(cents, base, FLOOR_PERCENT)
                && merchant.canPay(MerchantPricing.wouldPay(ctx.level(), ctx.mgr(), cents));
    }

    @Override
    public String name() { return "sell_pot"; }

    @Override
    protected Status tick(Context ctx) {
        if (step == Step.FETCH) {
            if (sub == null) sub = new FetchExactBookActivity(pot, "fetch_pot_to_sell");
            Status status = sub.tickOuter(ctx);
            if (status == Status.RUNNING) return Status.RUNNING;
            sub.stop(ctx);
            sub = null;
            if (status == Status.FAILED || potSlot(ctx) < 0) return Status.FAILED;
            step = Step.APPROACH;
        }

        merchant = MerchantTransactions.openMerchant(ctx.level(), ctx.mgr());
        if (merchant == null || step == Step.APPROACH && !merchant.takesNewSale()) return Status.FAILED;
        long now = ctx.level().getGameTime();
        NpcEntity partner = merchant.tradeTalkPartner(now);
        if (partner != null && partner != ctx.npc()) {
            stopMove(ctx);
            return ++approachTicks > MAX_APPROACH_TICKS ? Status.FAILED : Status.RUNNING;
        }

        if (step == Step.APPROACH) {
            if (ctx.npc().distanceToSqr(merchant) <= TALK_RANGE_SQ
                    && ConverseActivity.wellPlaced(ctx.npc(), merchant) && ctx.npc().hasLineOfSight(merchant)) {
                stopMove(ctx);
                merchant.holdForTradeTalk(ctx.npc(), now + LINE_TICKS + 20);
                talk = ConverseActivity.business(merchant, script(), this::line);
                step = Step.TALK;
                ctx.npc().setActivityLabel("sell pot");
                return Status.RUNNING;
            }
            if (++approachTicks > MAX_APPROACH_TICKS) return Status.FAILED;
            if (move == null) {
                BlockPos spot = TradesmanActivity.spotBeside(ctx, merchant);
                if (spot == null) return Status.RUNNING;
                move = TradesmanActivity.stallMove(ctx, spot);
            }
            Status status = move.tickOuter(ctx);
            if (status != Status.RUNNING) stopMove(ctx);
            return Status.RUNNING;
        }

        merchant.holdForTradeTalk(ctx.npc(), now + LINE_TICKS + 20);
        if (talk != null && talk.tickOuter(ctx) == Status.RUNNING) return Status.RUNNING;
        if (talk != null) talk.stop(ctx);
        talk = null;
        merchant.letGo(ctx.npc());
        return sold ? Status.DONE : Status.FAILED;
    }

    /** Relic Hunter: hello, the pot, the price. Merchant: hello, a look, yes. */
    private static ConversationScript script() {
        return new ConversationScript(List.of(
                new ConversationScript.Line(true, ThoughtIcon.EMOTE_GREETING),
                new ConversationScript.Line(false, ThoughtIcon.EMOTE_GREETING),
                new ConversationScript.Line(true, ThoughtIcon.TOPIC_TRADING),
                new ConversationScript.Line(false, ThoughtIcon.EMOTE_SURPRISED),
                new ConversationScript.Line(true, ThoughtIcon.TOPIC_TRADING),
                new ConversationScript.Line(false, ThoughtIcon.EMOTE_AGREE),
                new ConversationScript.Line(true, ThoughtIcon.EMOTE_GRATITUDE)),
                LINE_TICKS, List.of(0, 6, 8, 20, 8, 12, 6), List.of("trading"));
    }

    private ThoughtIcon line(Context ctx, int index) {
        long until = ctx.level().getGameTime() + LINE_TICKS + 30;
        VisitorEntity buyer = merchant;
        switch (index) {
            case 2 -> ctx.npc().holdDisplayItem(pot, until);
            case 3 -> {
                ctx.npc().clearDisplayItem();
                if (buyer != null && (buyer.getMainHandItem().isEmpty()
                        || NpcEntity.isDisplayOnly(buyer.getMainHandItem()))) {
                    buyer.holdDisplayItem(pot, until + 20);
                }
            }
            case 5 -> {
                if (buyer != null && completeSale(ctx, buyer)) {
                    ctx.npc().holdDisplayItem(new ItemStack(Items.EMERALD), until);
                } else {
                    return ThoughtIcon.EMOTE_DISAGREE;
                }
            }
            default -> { }
        }
        return script().line(index).icon();
    }

    private boolean completeSale(Context ctx, VisitorEntity buyer) {
        int slot = potSlot(ctx);
        int cents = liveCents(ctx, buyer, pot);
        if (slot < 0 || cents <= 0 || !buyer.canPay(MerchantPricing.wouldPay(ctx.level(), ctx.mgr(), cents)))
            return false;
        ctx.npc().getInventory().reduceSlot(slot, 1);
        paid = MerchantPricing.payOut(ctx.level(), ctx.mgr(), cents);
        buyer.spend(paid);
        MarketMemory.get(ctx.level().getServer()).recordSale(ctx.mgr().getVillageId(), MARKET_KEY,
                POT_LOTS, cents, MerchantPricing.today(ctx.level()));
        if (paid > 0) {
            ItemStack payment = VillageItemOwnership.produce(new ItemStack(Items.EMERALD, paid), ctx.mgr());
            if (!ctx.npc().getInventory().addItem(payment)) ItemLossLog.drop(ctx, payment, "pot sale payment, pack full");
        }
        ctx.level().playSound(null, buyer.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.6f, 1.0f);
        ctx.brain().remember(MemoryTopic.TRADED, ctx.level());
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " RELIC sold a pot (" + String.join(",", faces(pot))
                + ") to the merchant, worth " + MerchantPricing.format(cents) + ", paid " + paid + " emerald(s)");
        sold = true;
        return true;
    }

    private int potSlot(Context ctx) {
        InventoryManager inv = ctx.npc().getInventory();
        for (int i = 0; i < InventoryManager.SIZE; i++) {
            if (ItemStack.isSameItemSameComponents(inv.getSlot(i), pot)) return i;
        }
        return -1;
    }

    private void stopMove(Context ctx) {
        if (move != null) {
            move.stop(ctx);
            move = null;
        }
    }

    public boolean sold() { return sold; }

    @Override
    public void stop(Context ctx) {
        if (sub != null) { sub.stop(ctx); sub = null; }
        stopMove(ctx);
        if (talk != null) { talk.stop(ctx); talk = null; }
        // At once: with a player at his window the merchant would count as taken for minutes.
        if (merchant != null) merchant.letGo(ctx.npc());
        ctx.npc().clearDisplayItem();
    }
}
