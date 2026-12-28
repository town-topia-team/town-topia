package com.alex.test.village.villagers.blacksmith;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.tokens.VillageTokenBinding;
import com.alex.test.village.villagers.butcher.ButcherSword;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.farmer.behavior.GetFarmerAxeActivity;
import com.alex.test.village.villagers.farmer.behavior.GetHoeActivity;
import com.alex.test.village.villagers.guard.GuardArmorUtils;
import com.alex.test.village.villagers.guard.behavior.GetSwordActivity;
import com.alex.test.village.villagers.lumberjack.LumberjackBigTrees;
import com.alex.test.village.villagers.lumberjack.behavior.GetAxeActivity;
import com.alex.test.village.villagers.miner.behavior.GetPickaxeActivity;
import com.alex.test.village.villagers.relichunter.PickaxeSupply;
import com.alex.test.village.villagers.tools.ProfessionToolRequirement;
import com.alex.test.village.villagers.tools.ToolUpgradeHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * What the village owns and who needs what -- the facts the forge plans from.
 *
 * <p>The blacksmith used to work a fixed list and make the first line it could
 * afford, so what came off the anvil depended on what happened to be in the
 * chests that minute. {@code BlacksmithActivity} now builds a list of needs
 * from these numbers instead (no tool, wearing out, defenders' gear, upgrades,
 * one spare); this class only counts.
 *
 * <p>Everything is counted village-wide, chests and pockets and worn armour
 * together: a tool in a lumberjack's hand is a tool the village has.
 *
 * <p><b>Worn</b> tools (a quarter of their durability or less) still count as
 * owned at their tier -- the worker keeps using them until they break -- but
 * not as <i>fresh</i>. The smith uses the fresh count to have the replacement
 * waiting in storage before the old one snaps.
 */
public final class ForgeOrderBook {

    /** The four things a villager might work with. */
    public enum ToolKind {
        AXE(ItemTags.AXES),
        PICKAXE(ItemTags.PICKAXES),
        HOE(ItemTags.HOES),
        SWORD(ItemTags.SWORDS);

        private final TagKey<Item> tag;

        ToolKind(TagKey<Item> tag) {
            this.tag = tag;
        }

        public TagKey<Item> tag() {
            return tag;
        }
    }

    private static final ToolKind[] KINDS = ToolKind.values();

    /** Armour slots in the order the smith fills them. */
    public static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.CHEST, EquipmentSlot.HEAD, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    /** A tool at or below this share of its durability is wearing out. */
    public static final float WORN_FRACTION = 0.25f;

    private ForgeOrderBook() {}

    /**
     * What this profession works with, or {@code null} if it needs no forged
     * tool at all.
     *
     * <p>Deliberately explicit rather than derived from
     * {@code ProfessionSupplyRules.toolRequirements}: that map describes which
     * professions fetch a tool from storage on their own, which is a different
     * question from which professions a smith should be making tools for.
     */
    @Nullable
    public static ToolKind kindFor(Profession profession) {
        return switch (profession) {
            case LUMBERJACK -> ToolKind.AXE;
            case MINER -> ToolKind.PICKAXE;
            case FARMER -> ToolKind.HOE;
            case GUARD, CAPTAIN, BUTCHER -> ToolKind.SWORD;
            default -> null;
        };
    }

    /**
     * Professions that shear: the rancher's flock, and the farmer's berries, cocoa
     * and glow berries ({@link #stock} counts a farmer only while it grows them).
     */
    public static boolean usesShears(Profession profession) {
        return profession == Profession.FARMER || profession == Profession.RANCHER;
    }

    /**
     * Villagers who put armour on: guards and captains (the guard loop's armour
     * trips). Archers and mages never wear any, and every other job takes it off
     * ({@code NpcEntity.stowArmorUnlessGuard}); counting them forged sets nobody wore.
     */
    public static boolean wearsArmor(Profession profession) {
        return profession.isGuardLike();
    }

    /** True when a damageable stack is down to {@link #WORN_FRACTION} or less. */
    public static boolean isWorn(ItemStack stack) {
        if (!stack.isDamageableItem()) return false;
        int max = stack.getMaxDamage();
        if (max <= 0) return false;
        return (max - stack.getDamageValue()) <= max * WORN_FRACTION;
    }

    // =========================================================================
    // Stock
    // =========================================================================

    /**
     * The roster and everything the village owns, counted in one pass.
     *
     * <p>The planner asks dozens of questions of the same chests; each used to
     * walk every chest slot and every pocket on its own. Take one of these per
     * planning pass instead.
     */
    public static final class Stock {
        private final int[] users = new int[KINDS.length];
        /** Owned tools per kind, by {@link #tierOf} rank, worn or not. */
        private final int[][] byTier = new int[KINDS.length][TIER_NETHERITE + 1];
        /** Owned tools per kind that are not worn, any tier. */
        private final int[] fresh = new int[KINDS.length];
        /**
         * Of {@link #users}, those the smith makes nothing better than iron for: a Relic Hunter's pickaxe, a
         * Miner's whose settings allow neither diamond nor netherite, and the butcher's sword.
         */
        private final int[] ironUsers = new int[KINDS.length];
        /** Owned diamond and netherite tools per kind that are not worn and not in an iron user's pack. */
        private final int[] freshFine = new int[KINDS.length];
        /** Owned armour per {@link #ARMOR_SLOTS} index, by tier (leather = wood rank). */
        private final int[][] armor = new int[ARMOR_SLOTS.length][TIER_NETHERITE + 1];
        private final Map<Item, Integer> exact = new HashMap<>();
        private int defenders;
        private int shieldUsers;
        private int freshShields;
        private int shearsUsers;
        private int freshShears;
        private int brushUsers;
        private int freshBrushes;
        private final java.util.List<Recyclable> recyclables = new java.util.ArrayList<>();
        /** Who works with an axe, a hoe or a sword, and what each would put down for a better one. */
        private final java.util.List<Taker> takers = new java.util.ArrayList<>();
        /** Axes, hoes and swords nobody works with right now: in storage, or on their way there. */
        private final java.util.List<ItemStack> lying = new java.util.ArrayList<>();
        private int axesWaited;
        private final java.util.List<Worker> workers = new java.util.ArrayList<>();
        // The two below never change once counted, and are asked for again with every piece planned.
        private final Map<Item, Integer> wouldTake = new HashMap<>();
        private final Map<ToolKind, int[]> lyingByTier = new java.util.EnumMap<>(ToolKind.class);

        private Stock() {}

        /**
         * How many villagers would swap what they have for a new {@code item}, by the very rule they pick their
         * tools with: an enchanted iron sword beats a plain diamond one. Not for pickaxes.
         */
        public int wouldTake(ToolKind kind, Item item) {
            Integer known = wouldTake.get(item);
            if (known != null) return known;
            ItemStack made = new ItemStack(item);
            int count = 0;
            for (Taker taker : takers) if (taker.kind == kind && taker.wants(made)) count++;
            wouldTake.put(item, count);
            return count;
        }

        /** Axes, hoes or swords at a tier or better that lie ready for somebody who would swap for them. */
        public int lying(ToolKind kind, int minTier) {
            int[] byTier = lyingByTier.computeIfAbsent(kind, this::countLying);
            int count = 0;
            for (int tier = Math.max(0, minTier); tier <= TIER_NETHERITE; tier++) count += byTier[tier];
            return count;
        }

        private int[] countLying(ToolKind kind) {
            int[] byTier = new int[TIER_NETHERITE + 1];
            for (ItemStack stack : lying) {
                if (!stack.is(kind.tag())) continue;
                for (Taker taker : takers) {
                    if (taker.kind == kind && taker.wants(stack)) {
                        byTier[tierOf(stack.getItem())] += stack.getCount();
                        break;
                    }
                }
            }
            return byTier;
        }

        /** Everybody the smith makes gear for, in the village's order. */
        public java.util.List<Worker> workers() {
            return workers;
        }

        /** Lumberjacks who passed a big tree lately because it takes an iron axe, and may use one. */
        public int axesWaited() {
            return axesWaited;
        }

        private boolean roomToMelt(boolean cheap) {
            int listed = 0;
            for (Recyclable old : recyclables) {
                if (ForgeRecycling.salvageOf(old.stack().getItem()).cheap() == cheap) listed++;
            }
            return listed < MAX_RECYCLABLES;
        }

        /** Old tools in storage that have waited a day unclaimed, oldest scan order first. */
        public java.util.List<Recyclable> recyclables() {
            return recyclables;
        }

        /** How many villagers work with this kind of tool right now. */
        public int users(ToolKind kind) {
            return users[kind.ordinal()];
        }

        /**
         * Of {@link #users}, those a tool better than iron is made for: everybody but the Relic Hunters, who
         * cut stone with a pickaxe now and then and leave the diamonds to the Miners, the Miners who may not use one,
         * and the butcher.
         */
        public int fineUsers(ToolKind kind) {
            return users[kind.ordinal()] - ironUsers[kind.ordinal()];
        }

        /** Diamond and netherite tools of a kind for {@link #fineUsers}, with more than a quarter left. */
        public int freshFine(ToolKind kind) {
            return freshFine[kind.ordinal()];
        }

        /** How many villagers want a set of armour: guards and captains ({@link #wearsArmor}). */
        public int defenders() {
            return defenders;
        }

        /** How many guards and captains carry a shield into a fight. */
        public int shieldUsers() {
            return shieldUsers;
        }

        /** Shields that are not about to break. */
        public int freshShields() {
            return freshShields;
        }

        /** Ranchers, and farmers growing something shears pick. */
        public int shearsUsers() {
            return shearsUsers;
        }

        /** Shears that are not about to break. */
        public int freshShears() {
            return freshShears;
        }

        /** Relic Hunters: each brushes with one. */
        public int brushUsers() {
            return brushUsers;
        }

        /** Brushes that are not about to break. */
        public int freshBrushes() {
            return freshBrushes;
        }

        /** Everything of a kind at or above a given tier — see {@link #tierOf} — that somebody can work with. */
        public int ownedAtLeast(ToolKind kind, int minTier) {
            int total = 0, fine = 0;
            for (int tier = Math.max(0, minTier); tier <= TIER_NETHERITE; tier++) {
                total += byTier[kind.ordinal()][tier];
                if (tier > TIER_IRON) fine += byTier[kind.ordinal()][tier];
            }
            return minTier > TIER_IRON ? total : useful(kind, total, fine);
        }

        /** Tools of a kind, any tier, that still have more than a quarter left and somebody can work with. */
        public int fresh(ToolKind kind) {
            return useful(kind, fresh[kind.ordinal()], freshFine[kind.ordinal()]);
        }

        private int useful(ToolKind kind, int owned, int fine) {
            return ForgeOrder.useful(owned, fine, users[kind.ordinal()], ironUsers[kind.ordinal()]);
        }

        /** Armour pieces for a slot at or above a tier (leather and chain rank as wood). */
        public int armorAtLeast(int slotIndex, int minTier) {
            int total = 0;
            for (int tier = Math.max(0, minTier); tier <= TIER_NETHERITE; tier++) {
                total += armor[slotIndex][tier];
            }
            return total;
        }

        /** Tools and armour of exactly this item. */
        public int ownedExactly(Item item) {
            return exact.getOrDefault(item, 0);
        }

        private void add(ItemStack stack) {
            add(stack, null, isWorn(stack), false);
        }

        /**
         * @param ironOnly the kind its carrier needs no better than iron: a better pickaxe in a Relic Hunter's pack
         *                 counts as iron, it is not the Miners', and so does a butcher's sword
         * @param worn     about to break; not one its owner has mended soon ({@link GearMending#waits})
         * @param onBody   armour a guard has on
         */
        private void add(ItemStack stack, @Nullable ToolKind ironOnly, boolean worn, boolean onBody) {
            int tier = tierOf(stack.getItem());
            for (ToolKind kind : KINDS) {
                boolean ironUser = kind == ironOnly;
                if (stack.is(kind.tag())) {
                    byTier[kind.ordinal()][ironUser ? Math.min(tier, TIER_IRON) : tier] += stack.getCount();
                    if (!worn) fresh[kind.ordinal()] += stack.getCount();
                    if (!worn && !ironUser && tier > TIER_IRON) freshFine[kind.ordinal()] += stack.getCount();
                }
            }
            if (stack.getItem() instanceof ArmorItem armorItem) {
                int slot = slotIndex(armorItem.getEquipmentSlot());
                // A turtle shell or another mod's armour no guard would put on fills nobody's bare slot.
                if (slot >= 0 && (onBody || GuardArmorUtils.allowedArmorFor(armorItem.getEquipmentSlot()).contains(stack.getItem()))) {
                    armor[slot][tier] += stack.getCount();
                }
            }
            if (!worn && stack.is(Items.SHIELD)) freshShields += stack.getCount();
            if (!worn && stack.is(Items.SHEARS)) freshShears += stack.getCount();
            if (!worn && stack.is(Items.BRUSH)) freshBrushes += stack.getCount();
            exact.merge(stack.getItem(), stack.getCount(), Integer::sum);
        }
    }

    /**
     * One villager's axe, hoe or sword: which it may use, how it compares them, and how good its own is
     * ({@link Long#MIN_VALUE} without one).
     */
    private record Taker(ToolKind kind, Set<Item> allowed, java.util.function.ToLongFunction<ItemStack> quality, long own) {
        boolean wants(ItemStack stack) {
            return allowed.contains(stack.getItem()) && quality.applyAsLong(stack) > own;
        }
    }

    /** Somebody the smith makes gear for: the tools it works with; {@code guard}: a shield and armour as well. */
    public record Worker(VillagerModel model, java.util.List<ToolKind> tools, boolean guard) {}

    /**
     * What a {@link Worker} has of a thing it uses, or nothing; {@code wants}: what it would put that down for;
     * {@code mended}: worn, and it goes to the smith with it ({@link GearMending}).
     */
    public record Held(ForgeOrder.Thing thing, ItemStack stack, java.util.function.Predicate<Item> wants, boolean mended) {}

    /** Everything {@code worker} uses, with what it has of it, for the forge's window; nothing while it is not loaded. */
    public static java.util.List<Held> gear(Worker worker, VillageManager village, ServerLevel level) {
        NpcEntity npc = worker.model().puppet();
        if (npc == null || npc.getInventory() == null) return java.util.List.of();
        java.util.List<Held> gear = new java.util.ArrayList<>();
        Activity.Context his = new Activity.Context(worker.model().brain(), worker.model(), village, level, npc);
        for (ToolKind kind : worker.tools()) {
            ProfessionToolRequirement requirement = kind != ToolKind.PICKAXE ? requirement(npc.getProfession(), kind)
                    : npc.getProfession() == Profession.RELIC_HUNTER ? PickaxeSupply.REQUIREMENT : GetPickaxeActivity.PICKAXE_REQUIREMENT;
            if (requirement == null) continue;
            Set<Item> allowed = requirement.allowedTools(his);
            var quality = requirement.quality(his);
            int slot = ToolUpgradeHelper.workingToolSlot(his, requirement);
            ItemStack has = slot < 0 ? ItemStack.EMPTY : npc.getInventory().getSlot(slot);
            long own = has.isEmpty() ? Long.MIN_VALUE : quality.applyAsLong(has);
            gear.add(new Held(switch (kind) {
                case PICKAXE -> ForgeOrder.Thing.PICKAXE;
                case AXE -> ForgeOrder.Thing.AXE;
                case HOE -> ForgeOrder.Thing.HOE;
                case SWORD -> ForgeOrder.Thing.SWORD;
            }, has.copy(), item -> allowed.contains(item) && quality.applyAsLong(new ItemStack(item)) > own,
                    GearMending.isMended(his, has)));
        }
        if (worker.guard()) {
            ItemStack shield = ItemStack.EMPTY;
            for (int i = 0; i < InventoryManager.SIZE && shield.isEmpty(); i++) {
                if (npc.getInventory().getSlot(i).is(Items.SHIELD)) shield = npc.getInventory().getSlot(i);
            }
            boolean bare = shield.isEmpty();
            gear.add(new Held(ForgeOrder.Thing.SHIELD, shield.copy(), item -> bare, false));
            for (int slot : new int[]{1, 0, 2, 3}) {
                ItemStack worn = npc.getItemBySlot(ARMOR_SLOTS[slot]);
                int tier = worn.isEmpty() ? -1 : tierOf(worn.getItem());
                gear.add(new Held(switch (slot) {
                    case 0 -> ForgeOrder.Thing.CHESTPLATE;
                    case 1 -> ForgeOrder.Thing.HELMET;
                    case 2 -> ForgeOrder.Thing.LEGGINGS;
                    default -> ForgeOrder.Thing.BOOTS;
                }, worn.copy(), item -> tierOf(item) > tier, GearMending.isMended(his, worn)));
            }
        }
        return gear;
    }

    /** The rule a villager picks its {@code kind} with, or null when it works with none (or a pickaxe, see {@link Stock}). */
    @Nullable
    private static ProfessionToolRequirement requirement(Profession profession, ToolKind kind) {
        return switch (kind) {
            case AXE -> profession == Profession.LUMBERJACK ? GetAxeActivity.AXE_REQUIREMENT
                    : profession == Profession.FARMER ? GetFarmerAxeActivity.AXE_REQUIREMENT : null;
            case HOE -> profession == Profession.FARMER ? GetHoeActivity.HOE_REQUIREMENT : null;
            case SWORD -> profession.isGuardLike() ? GetSwordActivity.SWORD_REQUIREMENT
                    : profession == Profession.BUTCHER ? ButcherSword.REQUIREMENT : null;
            case PICKAXE -> null;
        };
    }

    /** A tool waiting to be melted down, and the storage room it sits in. */
    public record Recyclable(ItemStack stack, BlockPos storageDoor) {}

    /** At most this many old tools of a sort are listed per planning pass: wood and stone apart from the rest, or five wooden hoes hide the iron helmet. */
    private static final int MAX_RECYCLABLES = 4;

    /** Index into {@link #ARMOR_SLOTS}, or -1. */
    public static int slotIndex(EquipmentSlot slot) {
        for (int i = 0; i < ARMOR_SLOTS.length; i++) {
            if (ARMOR_SLOTS[i] == slot) return i;
        }
        return -1;
    }

    /**
     * Everything the village owns, at any tier: chests plus pockets, including
     * the villager inventory and worn armour.
     *
     * <p>Counting only storage would have the smith forge a second axe the
     * moment the lumberjack picked up the first.
     */
    /** {@code mended}: whether somebody mends worn gear now ({@link GearMending}); away nobody does. */
    public static Stock stock(Activity.Context ctx, boolean mended) {
        return stock(ctx.mgr(), ctx.level(), mended);
    }

    public static Stock stock(VillageManager village, ServerLevel level) {
        return stock(village, level, true);
    }

    private static Stock stock(VillageManager village, ServerLevel level, boolean mended) {
        Stock stock = new Stock();
        long now = level.getGameTime();
        // What the player keeps in the Stock tab is theirs, not the village's: it is
        // neither counted as owned nor melted down.
        Map<Item, Integer> keptLeft = new HashMap<>();
        var reserves = com.alex.test.village.economy.StockReserves.get(level.getServer());
        for (Item item : com.alex.test.village.economy.StockReserves.forgeItems()) {
            int kept = reserves.lockedAmount(village.getVillageId(), item);
            if (kept > 0) keptLeft.put(item, kept);
        }
        for (Building building : village.getBuildings()) {
            if (!(building instanceof StorageBuilding storage) || !storage.isValid()) continue;
            // Nothing in a room with no owner is usable; see VillageItemOwnership.
            VillageTokenBinding owner = storage.owner(level);
            if (owner == null) continue;
            for (var chest : storage.inventories(level)) {
                for (int i = 0; i < chest.size(); i++) {
                    ItemStack stack = chest.peek(i);
                    if (isTracked(stack) && VillageItemOwnership.mayUse(stack, owner)) {
                        int keep = keptLeft.getOrDefault(stack.getItem(), 0);
                        if (keep > 0) {
                            keptLeft.put(stack.getItem(), keep - stack.getCount());
                            continue;
                        }
                        stock.add(stack);
                        if (!stack.is(ItemTags.PICKAXES) && isTool(stack)) stock.lying.add(stack.copy());
                        // A player's tool or armor counts as stock, but is never melted down.
                        if (VillageItemOwnership.mayUseAsMaterial(stack, owner)
                                && ForgeRecycling.isRecyclable(stack, now)
                                && stock.roomToMelt(ForgeRecycling.salvageOf(stack.getItem()).cheap())) {
                            stock.recyclables.add(new Recyclable(stack.copyWithCount(1), storage.getDoorPos()));
                        }
                    }
                }
            }
        }
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive()) continue;
            java.util.List<ToolKind> tools = new java.util.ArrayList<>(2);
            ToolKind kind = kindFor(npc.getProfession());
            // A farmer set to only berries, cocoa or cane never uses a hoe.
            if (kind == ToolKind.HOE && !com.alex.test.village.villagers.farmer.FarmerManager.needsHoe(
                    com.alex.test.village.villagers.farmer.settings.FarmerSettings.of(npc))) kind = null;
            if (kind != null) {
                stock.users[kind.ordinal()]++;
                tools.add(kind);
            }
            boolean butcher = npc.getProfession() == Profession.BUTCHER;
            if (butcher) stock.ironUsers[ToolKind.SWORD.ordinal()]++;
            // A Miner set to neither diamond nor netherite would leave such a pickaxe lying (or to a Relic Hunter).
            if (npc.getProfession() == Profession.MINER && kind == ToolKind.PICKAXE && !mayUseFinePickaxe(npc)) {
                stock.ironUsers[kind.ordinal()]++;
            }
            // A farmer growing melons or pumpkins harvests them with an axe as well.
            if (npc.getProfession() == Profession.FARMER && kind != ToolKind.AXE
                    && village.farmers().wantsHarvestTool(npc,
                            com.alex.test.village.villagers.farmer.crops.HarvestTool.AXE)) {
                stock.users[ToolKind.AXE.ordinal()]++;
                tools.add(ToolKind.AXE);
            }
            if (wearsArmor(npc.getProfession())) stock.defenders++;
            if (npc.getProfession().isGuardLike()) stock.shieldUsers++;
            // A farmer only counts while it grows berries, cocoa or glow berries, as it fetches them:
            // counting every farmer kept a pair in storage for each one that never shears.
            if (usesShears(npc.getProfession()) && (npc.getProfession() != Profession.FARMER
                    || village.farmers().wantsHarvestTool(npc,
                            com.alex.test.village.villagers.farmer.crops.HarvestTool.SHEARS))) {
                stock.shearsUsers++;
            }
            boolean relicHunter = npc.getProfession() == Profession.RELIC_HUNTER;
            if (relicHunter) {
                stock.brushUsers++;
                // A pickaxe for the stone under the earth, iron at most.
                if (com.alex.test.village.villagers.relichunter.PickaxeSupply.cutsStone(npc)) {
                    stock.users[ToolKind.PICKAXE.ordinal()]++;
                    stock.ironUsers[ToolKind.PICKAXE.ordinal()]++;
                    tools.add(ToolKind.PICKAXE);
                }
            }
            boolean guard = wearsArmor(npc.getProfession());
            if (guard || !tools.isEmpty()) stock.workers.add(new Worker(model, tools, guard));
            InventoryManager inv = npc.getInventory();
            if (inv == null) continue;
            Activity.Context his = new Activity.Context(model.brain(), model, village, level, npc);
            int[] working = addTakers(stock, his);
            for (int i = 0; i < InventoryManager.SIZE; i++) {
                ItemStack stack = inv.getSlot(i);
                if (!isTracked(stack) || !inv.mayUse(stack)) continue;
                stock.add(stack, relicHunter ? ToolKind.PICKAXE : butcher ? ToolKind.SWORD : null,
                        isWorn(stack) && !(mended && GearMending.waits(his, stack)), false);
                // Fresh from the anvil, or an old one: on its way to storage, for whoever wants it.
                if (!stack.is(ItemTags.PICKAXES) && isTool(stack) && working[0] != i && working[1] != i) {
                    stock.lying.add(stack.copy());
                }
            }
            for (ItemStack worn : npc.getArmorSlots()) {
                if (isTracked(worn) && inv.mayUse(worn)) stock.add(worn, null, isWorn(worn), true);
            }
        }
        return stock;
    }

    /** Notes what this villager works with; the pack slots of those tools, -1 for none (a farmer may have two). */
    private static int[] addTakers(Stock stock, Activity.Context his) {
        int[] working = {-1, -1};
        int found = 0;
        for (ToolKind kind : KINDS) {
            ProfessionToolRequirement requirement = requirement(his.npc().getProfession(), kind);
            if (requirement == null) continue;
            Set<Item> allowed = requirement.allowedTools(his);
            if (allowed.isEmpty()) continue;
            int slot = ToolUpgradeHelper.workingToolSlot(his, requirement);
            var quality = requirement.quality(his);
            stock.takers.add(new Taker(kind, allowed, quality,
                    slot < 0 ? Long.MIN_VALUE : quality.applyAsLong(his.npc().getInventory().getSlot(slot))));
            if (slot >= 0) working[found++] = slot;
        }
        if (his.npc().getProfession() == Profession.LUMBERJACK
                && LumberjackBigTrees.waitingForAxe(his.npc(), his.level().getGameTime())
                && GetAxeActivity.AXE_REQUIREMENT.allowedTools(his).contains(Items.IRON_AXE)) stock.axesWaited++;
        return working;
    }

    private static boolean mayUseFinePickaxe(com.alex.test.entity.NpcEntity miner) {
        var settings = com.alex.test.village.villagers.settings.ProfessionSettings.of(miner,
                com.alex.test.village.villagers.miner.settings.MinerSettingsSchema.SCHEMA);
        String tiers = com.alex.test.village.villagers.miner.settings.MinerSettingsSchema.ALLOWED_PICKAXE_TIERS;
        return settings.isAllowed(tiers, com.alex.test.village.villagers.miner.settings.MinerSettingsSchema.TIER_DIAMOND)
                || settings.isAllowed(tiers, com.alex.test.village.villagers.miner.settings.MinerSettingsSchema.TIER_NETHERITE);
    }

    /**
     * Whether the book counts this stack at all. A tag lookup, so it runs
     * before the ownership check, which reads the stack's custom data.
     */
    private static boolean isTracked(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.getItem() instanceof ArmorItem || stack.is(Items.SHIELD)
                || stack.is(Items.SHEARS) || stack.is(Items.BRUSH)) return true;
        return isTool(stack);
    }

    private static boolean isTool(ItemStack stack) {
        for (ToolKind kind : KINDS) {
            if (stack.is(kind.tag())) return true;
        }
        return false;
    }

    // =========================================================================
    // Tiers
    // =========================================================================

    /** Material rank, used to decide whether a tool still wants upgrading. */
    public static final int TIER_WOOD = 0;
    public static final int TIER_STONE = 1;
    public static final int TIER_IRON = 2;
    public static final int TIER_DIAMOND = 3;
    public static final int TIER_NETHERITE = 4;

    private static final Set<Item> STONE = Set.of(
            Items.STONE_AXE, Items.STONE_PICKAXE, Items.STONE_HOE, Items.STONE_SWORD,
            Items.STONE_SHOVEL);
    private static final Set<Item> IRON = Set.of(
            Items.IRON_AXE, Items.IRON_PICKAXE, Items.IRON_HOE, Items.IRON_SWORD,
            Items.IRON_SHOVEL, Items.IRON_HELMET, Items.IRON_CHESTPLATE,
            Items.IRON_LEGGINGS, Items.IRON_BOOTS);
    private static final Set<Item> DIAMOND = Set.of(
            Items.DIAMOND_AXE, Items.DIAMOND_PICKAXE, Items.DIAMOND_HOE, Items.DIAMOND_SWORD,
            Items.DIAMOND_SHOVEL, Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE,
            Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS);
    private static final Set<Item> NETHERITE = Set.of(
            Items.NETHERITE_AXE, Items.NETHERITE_PICKAXE, Items.NETHERITE_HOE,
            Items.NETHERITE_SWORD, Items.NETHERITE_SHOVEL, Items.NETHERITE_HELMET,
            Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS);

    /** Where an item sits on the material ladder. */
    public static int tierOf(Item item) {
        if (NETHERITE.contains(item)) return TIER_NETHERITE;
        if (DIAMOND.contains(item)) return TIER_DIAMOND;
        if (IRON.contains(item)) return TIER_IRON;
        if (STONE.contains(item)) return TIER_STONE;
        return TIER_WOOD;
    }
}
