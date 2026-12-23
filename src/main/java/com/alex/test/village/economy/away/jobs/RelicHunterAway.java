package com.alex.test.village.economy.away.jobs;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.building.DigSiteBuilding;
import com.alex.test.village.economy.AwayClock;
import com.alex.test.village.economy.away.AwayContext;
import com.alex.test.village.economy.away.AwayDigSites;
import com.alex.test.village.economy.away.AwayJob;
import com.alex.test.village.economy.away.AwayRun;
import com.alex.test.village.economy.away.AwayXp;
import com.alex.test.village.tokens.PlayerGear;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.miner.MinerBalance;
import com.alex.test.village.villagers.miner.PickaxeUtils;
import com.alex.test.village.villagers.miner.behavior.MinerActivity;
import com.alex.test.village.villagers.relichunter.BrushSupply;
import com.alex.test.village.villagers.relichunter.DigOrder;
import com.alex.test.village.villagers.relichunter.DigSites;
import com.alex.test.village.villagers.relichunter.DigWorld;
import com.alex.test.village.villagers.relichunter.FindTable;
import com.alex.test.village.villagers.relichunter.PickaxeSupply;
import com.alex.test.village.villagers.relichunter.RelicFinds;
import com.alex.test.village.villagers.relichunter.RelicHunterBalance;
import com.alex.test.village.villagers.relichunter.behavior.WorkshopWork;
import com.alex.test.village.villagers.relichunter.settings.RelicHunterSettingsSchema;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A Relic Hunter's away day, in the village's real Dig Sites ({@link AwayDigSites}):
 * the pit is brushed on from where it stands, block by block, so a dug-out
 * site gives nothing and the soil and finds are the ones really there.
 *
 * <p>Live rules it copies ({@code RelicHunterActivity}), and where they live:
 * <ul>
 *   <li>Checks: work on ({@code WORK_ENABLED}); a brush, from storage or the smith's stock
 *       ({@code BrushSupply.REQUIREMENT}); a Dig Site with something to dig.</li>
 *   <li>Stone (12-21): cut with a pickaxe while "Cutting Stone" is on, fetched when the next block is
 *       stone ({@code PickaxeSupply}: the Miners first). With only one of the two tools to be had it
 *       digs what that one digs.</li>
 *   <li>Ladder first ({@code DigWorld.missingRungs}, top down): carried ladders hung, else fetched,
 *       else made from 7 sticks at the site's table (3 ladders), else the day ends ("no ladders").</li>
 *   <li>Each block: {@code DigOrder.next} (top layer first), {@code brushTicks} by skill, the block kept
 *       ({@code DigWorld.blockItem}, Keep Finds), one find roll (two for a suspicious block,
 *       {@code FindTable.roll}, {@code RelicFinds.item}), a point of wear unless {@code noWearChance},
 *       the pay ({@code onRelicHunterWork}). Stone: the pickaxe's {@code mineTicks}, its drops
 *       ({@code DigWorld.stoneItems}), its wear and Mending, as the Miner's.</li>
 *   <li>Banks when the pack is full, and at the day's end.</li>
 * </ul>
 * Not done away: bricks, pots, flower pots and brick blocks (the workshop), pot sales (no merchant
 * visits a sleeping village), rare-find chat lines and diary lines (they would land on the real villager).
 * Druids refill dug-out pits on their own turn ({@code AwayFarm.druidHelp}).
 */
public final class RelicHunterAway implements AwayJob {

    public static final RelicHunterAway INSTANCE = new RelicHunterAway();

    private static final Logger LOGGER = LogUtils.getLogger();
    /** Ladders made from one batch of seven sticks, as the crafting recipe. */
    private static final int LADDERS_PER_CRAFT = 3;
    /** Ticks to hang one rung, as live (one every 10 ticks). */
    private static final int RUNG_TICKS = 10;

    private RelicHunterAway() {}

    @Override
    @Nullable
    public String cannotWork(AwayContext ctx) {
        if (!settings(ctx).getBool(RelicHunterSettingsSchema.WORK_ENABLED)) return "work off";
        if (ctx.digSites().sites().isEmpty()) return "no dig site";
        return null;
    }

    /** Which pickaxe it may take depends on the Miners' packs ({@code PickaxeSupply}). */
    @Override
    public boolean seesEveryCopy() {
        return true;
    }

    @Override
    public void workDay(AwayContext ctx) {
        new Shift(ctx).run();
    }

    private static ProfessionSettings settings(AwayContext ctx) {
        return ProfessionSettings.of(ctx.npc(), RelicHunterSettingsSchema.SCHEMA);
    }

    /** One Relic Hunter's day. */
    private static final class Shift {
        private final AwayContext ctx;
        private final NpcEntity npc;
        private final UUID id;
        private final InventoryManager pack;
        private final ServerLevel level;
        private final RandomSource random;
        private final AwayDigSites grid;
        private final ProfessionSettings settings;
        private long t;
        private final long end;
        @Nullable private DigSiteBuilding site;
        /** The last block dug, for the steps between blocks. */
        @Nullable private BlockPos face;
        private boolean storageFull;
        /** No brush, or no pickaxe (or "Cutting Stone" is off), and none to be had today. */
        private boolean noBrush;
        private boolean noPickaxe;
        @Nullable private String stop;
        private final Map<Item, Integer> gross = new LinkedHashMap<>();
        private int blocks;
        private int finds;
        private int rungs;
        private int ladderCrafts;
        private int brushesBroken;
        private int brushesFetched;
        private int cut;
        private int pickaxesBroken;
        private int pickaxesFetched;
        private int banks;
        private int trips;

        Shift(AwayContext ctx) {
            this.ctx = ctx;
            this.npc = ctx.npc();
            this.id = npc.getNpcId();
            this.pack = npc.getInventory();
            this.level = ctx.level;
            this.random = ctx.level.random;
            this.grid = ctx.digSites();
            this.settings = settings(ctx);
            this.end = Math.round(ctx.day.workTicks() * AwayClock.AWAY_PACE);
            this.noPickaxe = !PickaxeSupply.cutsStone(npc);
        }

        void run() {
            // Room for a tool first, as live: with a full pack none can be fetched, and the pit looked dug out.
            if (!pack.hasEmptySlot()) bankTrip();
            // A brush first, as live; without one it may still cut stone.
            if (BrushSupply.brushSlot(npc) < 0 && !fetchBrush()) noBrush = true;
            site = pickSite();
            if (site == null) {
                stop = outOfWork("every dig site dug out");
                finish();
                return;
            }
            t += AwayWalk.walk(Math.sqrt(npc.blockPosition().distSqr(site.getDoorPos())));
            work();
            if (!storageFull && AwayPack.depositable(ctx) > 0 && AwayPack.bank(ctx) > 0) banks++;
            finish();
        }

        /** The nearest site with something to dig, nearest first: {@link #next} fetches the tool for the one it takes. */
        @Nullable
        private DigSiteBuilding pickSite() {
            List<DigSiteBuilding> nearest = new ArrayList<>(grid.sites());
            nearest.sort(java.util.Comparator.comparingDouble(
                    candidate -> npc.blockPosition().distSqr(candidate.getDoorPos())));
            for (DigSiteBuilding candidate : nearest) {
                if (next(candidate).isPresent()) return candidate;
            }
            return null;
        }

        /** Why there is nothing it can dig: a tool it could not get, else {@code dugOut}. */
        private String outOfWork(String dugOut) {
            return noBrush ? "no brush" : noPickaxe && PickaxeSupply.cutsStone(npc) ? "no pickaxe for the stone" : dugOut;
        }

        /** The next block to dig, with the tool for it in the pack: fetched when it is not there yet. */
        private Optional<int[]> next(DigSiteBuilding on) {
            int x = face != null ? face.getX() : on.getDoorPos().getX();
            int z = face != null ? face.getZ() : on.getDoorPos().getZ();
            while (true) {
                Optional<int[]> next = DigOrder.next(grid.tools(!noBrush, !noPickaxe), on.pitCells(), on.pitCells(),
                        on.rimY(), DigSites.brushLimitY(ctx.mgr, on), x, z, DigWorld.ladder(level, on));
                if (next.isEmpty()) return next;
                BlockState state = grid.state(new BlockPos(next.get()[0], next.get()[1], next.get()[2]));
                if (state == null || DigWorld.isSoil(state)) {
                    if (BrushSupply.brushSlot(npc) >= 0 || fetchBrush()) return next;
                    noBrush = true;
                } else {
                    if (PickaxeSupply.slot(npc) >= 0 || fetchPickaxe()) return next;
                    noPickaxe = true;
                }
            }
        }

        private void work() {
            while (t < end) {
                if (!pack.hasEmptySlot() && !bankTrip()) {
                    stop = storageFull ? "pack full, storage full" : "pack full";
                    return;
                }
                List<BlockPos> missing = grid.missingRungs(site);
                if (!missing.isEmpty()) {
                    if (!hangRung(missing.get(0))) return;
                    continue;
                }
                Optional<int[]> next = next(site);
                if (next.isEmpty()) {
                    stop = outOfWork("dig site dug out");
                    return;
                }
                int[] cell = next.get();
                if (!dig(new BlockPos(cell[0], cell[1], cell[2]))) return;
            }
        }

        // ---------------------------------------------------------------------
        // Ladder
        // ---------------------------------------------------------------------

        /** One rung hung, fetching or making ladders first; false when the day ends here. */
        private boolean hangRung(BlockPos cell) {
            if (BrushSupply.ladders(npc) <= 0 && !getLadders()) {
                stop = "no ladders";
                return false;
            }
            if (!BrushSupply.consume(npc, Items.LADDER, 1)) {
                stop = "no ladders";
                return false;
            }
            grid.rung(site, cell);
            t += RUNG_TICKS;
            rungs++;
            return true;
        }

        private boolean getLadders() {
            int wanted = grid.missingRungs(site).size() + 4;
            if (ctx.countInStorage(Items.LADDER, Profession.RELIC_HUNTER) > 0) {
                for (ItemStack stack : ctx.takeFromStorage(Items.LADDER, wanted, Profession.RELIC_HUNTER)) {
                    if (!pack.addItem(stack)) ctx.store(stack);
                }
                t += AwayWalk.TRIP_TICKS;
                trips++;
                if (BrushSupply.ladders(npc) > 0) return true;
            }
            // Made at the site's own crafting table, as live WorkshopWork.
            if (!site.hasWorkshop() || ctx.countMaterial(Items.STICK, Profession.RELIC_HUNTER) < 7) return false;
            int sticks = 0;
            for (ItemStack stack : ctx.takeMaterial(Items.STICK, 7, Profession.RELIC_HUNTER)) sticks += stack.getCount();
            if (sticks < 7) {
                if (sticks > 0) ctx.store(VillageItemOwnership.produce(new ItemStack(Items.STICK, sticks), ctx.mgr));
                return false;
            }
            ItemStack made = VillageItemOwnership.produce(new ItemStack(Items.LADDER, LADDERS_PER_CRAFT), ctx.mgr);
            if (made.isEmpty()) return false;
            ctx.used(Items.STICK, 7);
            ctx.made(Items.LADDER, made.getCount());
            if (!pack.addItem(made)) ctx.store(made);
            t += AwayWalk.TRIP_TICKS + WorkshopWork.CRAFT_TICKS;
            trips++;
            ladderCrafts++;
            AwayXp.relicHunterBlock(ctx, RelicHunterBalance.WORKSHOP_JOBS);
            return BrushSupply.ladders(npc) > 0;
        }

        // ---------------------------------------------------------------------
        // Brushing earth, cutting stone
        // ---------------------------------------------------------------------

        /** Digs one block away ({@code finishBrush}); false when the day ends here. */
        private boolean dig(BlockPos at) {
            BlockState state = grid.state(at);
            if (state == null) {
                stop = "pit reaches ground not loaded";
                return false;
            }
            boolean stone = !DigWorld.isSoil(state);
            int slot = toolSlot(stone);
            if (slot < 0) return true; // the next look for work fetches one
            int skill = ctx.model().brain().relicHunterSkillLevel();
            int depth = RelicHunterBalance.depth(at.getY(), site.rimY());
            int ticks = RelicHunterBalance.brushTicks(skill);
            int experience = 0;
            List<ItemStack> kept;
            if (stone) {
                ItemStack pickaxe = pack.getSlot(slot);
                ticks = MinerBalance.mineTicks(pickaxe.getItem(), PickaxeUtils.efficiencyLevel(level, pickaxe));
                ItemStack working = PlayerGear.effective(pickaxe, random);
                if (MinerActivity.isOre(state) && !com.alex.test.village.villagers.miner.PlacedOre.givesNothing(level, at)) {
                    experience = state.getExpDrop(level, level.random, at,
                            EnchantmentHelper.getItemEnchantmentLevel(net.minecraft.world.item.enchantment.Enchantments.BLOCK_FORTUNE, working),
                            EnchantmentHelper.getItemEnchantmentLevel(net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH, working));
                }
                kept = DigWorld.stoneItems(level, at, state, npc, working, settings);
            } else {
                kept = List.of(DigWorld.blockItem(state, settings));
            }
            List<ItemStack> stacks = new ArrayList<>();
            for (ItemStack item : kept) {
                if (!item.isEmpty()) stacks.add(VillageItemOwnership.produce(item, ctx.mgr));
            }
            int rolls = DigWorld.isSuspicious(state) ? 2 : 1;
            int found = 0;
            List<ItemStack> foundStacks = new ArrayList<>();
            List<Boolean> foundRare = new ArrayList<>();
            for (int i = 0; i < rolls; i++) {
                FindTable.Kind kind = FindTable.roll(depth, skill, random.nextDouble());
                ItemStack find = RelicFinds.item(kind, random, stone);
                if (find.isEmpty()) continue;
                found++;
                foundStacks.add(find.copy());
                foundRare.add(RelicFinds.isRare(kind));
                stacks.add(VillageItemOwnership.produce(find, ctx.mgr));
            }
            stacks.removeIf(ItemStack::isEmpty);
            if (!AwayPack.fits(pack, stacks)) {
                if (!bankTrip() || !AwayPack.fits(pack, stacks)) {
                    stop = storageFull ? "storage full" : "pack full";
                    return false;
                }
                slot = toolSlot(stone);
                if (slot < 0) return true;
            }
            if (face != null) t += AwayWalk.walk(Math.max(0, face.distManhattan(at) - 1));
            t += ticks;
            for (ItemStack stack : stacks) {
                int count = stack.getCount();
                Item item = stack.getItem();
                if (pack.addItem(stack)) gross.merge(item, count, Integer::sum);
            }
            String who = com.alex.test.village.VillageManager.displayName(ctx.model());
            for (int i = 0; i < foundStacks.size(); i++) {
                grid.noteFind(site, ctx.day.calendarDay(), foundStacks.get(i), foundRare.get(i), who);
            }
            ItemStack brush = pack.getSlot(slot);
            if (stone) {
                cut++;
                if (PickaxeUtils.damageForBlock(level, pack, slot)) {
                    PickaxeUtils.repairFromExperience(level, pack.getSlot(slot), experience);
                } else {
                    pickaxesBroken++;
                }
            } else if (random.nextDouble() >= RelicHunterBalance.noWearChance(skill)) {
                // No entity: no break sound or event on the real body.
                if (brush.hurt(1, level.random, null)) {
                    brush.shrink(1);
                    brush.setDamageValue(0);
                    brushesBroken++;
                }
            }
            grid.brush(at);
            face = at.immutable();
            blocks++;
            finds += found;
            AwayXp.relicHunterBlock(ctx, 1f);
            return true;
        }

        private int toolSlot(boolean stone) {
            return stone ? PickaxeSupply.slot(npc) : BrushSupply.brushSlot(npc);
        }

        private boolean fetchBrush() {
            if (!ctx.restock(BrushSupply.REQUIREMENT) || BrushSupply.brushSlot(npc) < 0) return false;
            t += AwayWalk.TRIP_TICKS;
            trips++;
            brushesFetched++;
            return true;
        }

        private boolean fetchPickaxe() {
            if (!ctx.restock(PickaxeSupply.REQUIREMENT) || PickaxeSupply.slot(npc) < 0) return false;
            t += AwayWalk.TRIP_TICKS;
            trips++;
            pickaxesFetched++;
            return true;
        }

        /** Out of the pit to storage and back; false when storage takes nothing. */
        private boolean bankTrip() {
            if (storageFull || AwayPack.depositable(ctx) == 0) return pack.hasEmptySlot();
            t += AwayWalk.TRIP_TICKS;
            trips++;
            if (AwayPack.bank(ctx) == 0) {
                storageFull = true;
                return pack.hasEmptySlot();
            }
            banks++;
            return true;
        }

        private void finish() {
            grid.cutsStone(id, ctx.day.index(), !noPickaxe);
            gross.forEach(ctx::made);
            ctx.stoppedPartway(stop);
            LOGGER.info("[AwayRelicHunter] {} day {}: site {} dug {} block(s), {} of them stone, {} find(s), {} rung(s), "
                            + "{} ladder craft(s); {} brush(es) broke, {} fetched; {} pickaxe(s) broke, {} fetched; "
                            + "banked {}, trips {}; {} tick(s) left of {}; made {}{}",
                    id.toString().substring(0, 8), ctx.day.index() + 1,
                    site != null ? site.getDoorPos().toShortString() : "none", blocks, cut, finds, rungs, ladderCrafts,
                    brushesBroken, brushesFetched, pickaxesBroken, pickaxesFetched,
                    banks, trips, Math.max(0L, end - t), end, AwayRun.counts(gross),
                    stop == null ? "" : "; stopped: " + stop);
        }
    }
}
