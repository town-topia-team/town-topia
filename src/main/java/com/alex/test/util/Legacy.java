package com.alex.test.util;

import java.util.ArrayList;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.Holder;
import java.util.Collection;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamDecoder;
import net.minecraft.network.codec.StreamEncoder;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.server.permissions.PermissionSetSupplier;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.ARGB;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/** Small 1.21.1 calls that 1.21.2-1.21.11 reshaped, kept with their old meaning (see each method). */
public final class Legacy {
    private Legacy() {
    }

    /**
     * 1.21.1 {@code hasPermission(level)} / {@code hasPermissions(level)}: op level 1 moderator, 2 game master,
     * 3 admin, 4 owner; 0 is everyone.
     */
    public static boolean hasPermission(PermissionSetSupplier who, int level) {
        return hasPermission(who.permissions(), level);
    }

    /** The same for a player (1.21.11's {@code Player} has {@code permissions()} but is no {@code PermissionSetSupplier}). */
    public static boolean hasPermission(Player player, int level) {
        return hasPermission(player.permissions(), level);
    }

    private static boolean hasPermission(PermissionSet set, int level) {
        Permission p = switch (level) {
            case 0 -> null;
            case 1 -> Permissions.COMMANDS_MODERATOR;
            case 2 -> Permissions.COMMANDS_GAMEMASTER;
            case 3 -> Permissions.COMMANDS_ADMIN;
            default -> Permissions.COMMANDS_OWNER;
        };
        return p == null || set.hasPermission(p);
    }

    /**
     * 1.21.1 {@code EntityType.create(level)}: no spawn checks (1.21.11's {@code create(level, reason)} makes none either).
     */
    public static <T extends Entity> @Nullable T create(EntityType<T> type, Level level) {
        return type.create(level, EntitySpawnReason.MOB_SUMMONED);
    }

    /** 1.21.1 {@code BlockState.blocksMotion()}, which villagers' walking map relies on. */
    public static boolean blocksMotion(BlockState state) {
        Block block = state.getBlock();
        return block != Blocks.COBWEB && block != Blocks.BAMBOO_SAPLING && state.isSolid();
    }

    /** 1.21.1 {@code LivingEntity.swing(hand)}: the default arm swing, sent to watchers but not the swinger. */
    public static void swing(LivingEntity entity, InteractionHand hand) {
        entity.swing(hand);
    }

    /** 1.21.1 {@code LivingEntity.swing(hand, updateSelf)}: true also sends it to the swinger. */
    public static void swing(LivingEntity entity, InteractionHand hand, boolean updateSelf) {
        entity.swing(hand, updateSelf);
    }

    /** 1.21.1 {@code FriendlyByteBuf.writeCollection}: a var-int count, then each element (same bytes as before). */
    public static <B extends FriendlyByteBuf, T> void writeCollection(B buf, Collection<T> collection, StreamEncoder<? super B, T> writer) {
        buf.writeVarInt(collection.size());
        for (T t : collection) {
            writer.encode(buf, t);
        }
    }

    /** 1.21.1 {@code FriendlyByteBuf.readList}. */
    public static <B extends FriendlyByteBuf, T> List<T> readList(B buf, StreamDecoder<? super B, T> reader) {
        int n = buf.readVarInt();
        List<T> out = new ArrayList<>(Math.min(n, 65536));
        for (int i = 0; i < n; i++) {
            out.add(reader.decode(buf));
        }
        return out;
    }

    /**
     * 1.21.1 {@code player.drop(stack, includeThrowerName)}: an item thrown from the player's eyes (toss event
     * fired), with the player as thrower when asked.
     */
    public static @Nullable ItemEntity drop(Player player, ItemStack stack, boolean includeThrowerName) {
        return player.drop(stack, includeThrowerName);
    }

    /** 1.21.1 {@code Player.displayClientMessage(message, actionBar)}. */
    public static void message(Player player, Component message, boolean actionBar) {
        player.displayClientMessage(message, actionBar);
    }

    /**
     * 1.21.1 {@code ItemTags.DIRT}: dirt, grass block, podzol, mycelium, moss, mud. 1.21.11 cut that list down to the three
     * dirts; its block list {@code SUBSTRATE_OVERWORLD} is the old one, but has no item twin, so the item is asked
     * through its block.
     */
    public static boolean isDirt(net.minecraft.world.item.ItemStack stack) {
        return stack.getItem() instanceof net.minecraft.world.item.BlockItem item
                && item.getBlock().defaultBlockState().is(net.minecraft.tags.BlockTags.DIRT);
    }

    /** 1.21.1 {@code BlockTags.TALL_FLOWERS}, a list 1.21.11 no longer has: its five blocks. */
    public static boolean isTallFlower(net.minecraft.world.level.block.state.BlockState state) {
        return state.is(net.minecraft.world.level.block.Blocks.SUNFLOWER) || state.is(net.minecraft.world.level.block.Blocks.LILAC)
                || state.is(net.minecraft.world.level.block.Blocks.PEONY) || state.is(net.minecraft.world.level.block.Blocks.ROSE_BUSH)
                || state.is(net.minecraft.world.level.block.Blocks.PITCHER_PLANT);
    }

    /** 1.21.1 {@code new PotDecorations(back, left, right, front)}. */
    public static net.minecraft.world.level.block.entity.PotDecorations potDecorations(Item back, Item left, Item right, Item front) {
        return new net.minecraft.world.level.block.entity.PotDecorations(back, left, right, front);
    }

    /** 1.21.1 {@code PotDecorations.ordered()}: back, left, right, front; a brick for a face without a sherd. */
    public static List<Item> potFaces(net.minecraft.world.level.block.entity.PotDecorations decorations) {
        return decorations.ordered();
    }

    /** 1.21.1 {@code ServerPlayer.playNotifySound}: a sound only this player hears, at where they stand. */
    public static void notifySound(net.minecraft.server.level.ServerPlayer player,
                                   net.minecraft.core.Holder<net.minecraft.sounds.SoundEvent> sound,
                                   net.minecraft.sounds.SoundSource source, float volume, float pitch) {
        player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(sound, source,
                player.getX(), player.getY(), player.getZ(), volume, pitch, player.getRandom().nextLong()));
    }

    /** 1.21.1 {@code Item.getDescription()}: the item's plain name. */
    public static Component itemName(Item item) {
        return Component.translatable(item.getDescriptionId());
    }

    /** 1.21.1 {@code new DustParticleOptions(Vector3f rgb, scale)}; 1.21.11 takes a packed colour. */
    public static DustParticleOptions dust(Vector3f rgb, float scale) {
        return new DustParticleOptions(ARGB.colorFromFloat(1f, rgb.x(), rgb.y(), rgb.z()) & 0xFFFFFF, scale);
    }

    /**
     * 1.21.1 {@code stack.getItem() instanceof ArmorItem}: a helmet, chestplate, leggings or boots (the class is gone;
     * the four vanilla armour tags hold exactly those).
     */
    public static boolean isArmor(ItemStack stack) {
        return stack.is(ItemTags.HEAD_ARMOR) || stack.is(ItemTags.CHEST_ARMOR) || stack.is(ItemTags.LEG_ARMOR)
                || stack.is(ItemTags.FOOT_ARMOR);
    }

    /** 1.21.1 {@code ((ArmorItem) item).getEquipmentSlot()}: where an armour piece is worn; null for anything else. */
    public static @Nullable EquipmentSlot armorSlot(ItemStack stack) {
        if (!isArmor(stack)) return null;
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        return equippable == null ? null : equippable.slot();
    }

    /**
     * 1.21.1 {@code ArmorItem.getDefense()}: the piece's armour points. 1.21.11 keeps them only as the item's attribute
     * modifiers; the item's own (not the stack's) are read, as 1.21.1 read the item's material. 0 for non-armour.
     */
    public static int armorDefense(ItemStack stack) {
        return (int) armorAttribute(stack, Attributes.ARMOR);
    }

    /** 1.21.1 {@code ArmorItem.getToughness()}, read the same way as {@link #armorDefense}. */
    public static float armorToughness(ItemStack stack) {
        return (float) armorAttribute(stack, Attributes.ARMOR_TOUGHNESS);
    }

    private static double armorAttribute(ItemStack stack, Holder<Attribute> attribute) {
        EquipmentSlot slot = armorSlot(stack);
        if (slot == null) return 0.0;
        return stack.getItem().components().getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY)
                .compute(attribute, 0.0, slot);
    }

    /**
     * 1.21.1 {@code ServerPlayer.teleportTo(level, x, y, z, yaw, pitch)}: off any mount, the camera back on the player,
     * then to that spot and facing (another dimension too).
     */
    public static void teleport(net.minecraft.server.level.ServerPlayer player, net.minecraft.server.level.ServerLevel level,
                                double x, double y, double z, float yaw, float pitch) {
        player.stopRiding();
        player.teleportTo(level, x, y, z, java.util.Set.of(), yaw, pitch, true);
    }

    /** 1.21.1 {@code EntityType.byString(id)}: the type of that id, empty for an unknown or malformed one. */
    public static java.util.Optional<EntityType<?>> entityType(String id) {
        net.minecraft.resources.Identifier key = net.minecraft.resources.Identifier.tryParse(id);
        return key == null ? java.util.Optional.empty()
                : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(key);
    }

    /** 1.21.1 {@code mob.getArmorSlots()}: the four armour slots' stacks, feet first (EMPTY where nothing is worn). */
    public static List<ItemStack> armorSlots(LivingEntity entity) {
        return List.of(entity.getItemBySlot(EquipmentSlot.FEET), entity.getItemBySlot(EquipmentSlot.LEGS),
                entity.getItemBySlot(EquipmentSlot.CHEST), entity.getItemBySlot(EquipmentSlot.HEAD));
    }

    /**
     * 1.21.1 {@code target.knockback(power, x, z)}: vanilla's push, with NeoForge's knockback event.
     */
    public static void knockback(LivingEntity target, double power, double x, double z) {
        target.knockback(power, x, z);
    }

    /** 1.21.1 {@code arrow.getBaseDamage()} (gone from 26.3): the damage the arrow saves, 2 unless set. */
    public static double arrowBaseDamage(net.minecraft.world.entity.projectile.arrow.AbstractArrow arrow) {
        return LegacyNbt.saveEntity(arrow).getDoubleOr("damage", 2.0);
    }

    /**
     * 1.21.1 {@code ComposterBlock.getValue(stack)}: the chance an item adds a layer (0 = not compostable), from
     * NeoForge's compostables data map as 1.21.1's read it.
     */
    public static float compostChance(ItemStack stack) {
        net.neoforged.neoforge.registries.datamaps.builtin.Compostable compostable =
                stack.getItemHolder().getData(net.neoforged.neoforge.registries.datamaps.builtin.NeoForgeDataMaps.COMPOSTABLES);
        return compostable == null ? 0.0F : compostable.chance();
    }
}
