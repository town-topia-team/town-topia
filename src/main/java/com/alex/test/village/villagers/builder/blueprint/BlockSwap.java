package com.alex.test.village.villagers.builder.blueprint;

import com.alex.test.DynamicVillages;
import com.alex.test.Tr;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * "Use another": which wood and which colors a building is built in, for every one its file has. So a house of birch
 * instead of oak, with white beds instead of red ones. The building is always made anew from the one in the file
 * ({@link #on(Blueprint)}), so what became the same (all of it birch) can still be told apart and put back.
 *
 * <p>A wood goes as a whole: planks, logs, stairs, doors, fences and the mod's own chairs. A color goes by the kind of
 * block: all red beds, all white carpets. Only Minecraft's own woods, each block by its full id (never by a piece of a
 * name: "oak" is in "dark_oak" too), and only to a block of the same shape: every setting of the old one is kept.
 *
 * @param now every wood and color of the file to what it is built in: "wood/oak" to "birch", "bed/red" to "red"
 */
public record BlockSwap(Map<String, String> now) {
    /** An order's name is no longer than this (BuildOrderPayloads). */
    private static final int NAME = 64;
    private static final String WOOD = "wood";
    private static final List<String> WOODS = List.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove",
            "cherry", "bamboo", "crimson", "warped");
    private static final List<String> COLORS = Arrays.stream(DyeColor.values()).map(DyeColor::getName).toList();
    private static final List<String> WOOD_PARTS = List.of("planks", "stairs", "slab", "fence", "fence_gate", "door", "trapdoor",
            "pressure_plate", "button", "sign", "wall_sign", "hanging_sign", "wall_hanging_sign", "log", "wood", "stripped_log",
            "stripped_wood", "chair", "small_chair");
    private static final List<String> COLORED = List.of("bed", "wool", "carpet", "concrete", "concrete_powder", "terracotta",
            "glazed_terracotta", "stained_glass", "stained_glass_pane", "candle", "banner", "wall_banner", "shulker_box");

    public BlockSwap {
        now = Map.copyOf(now);
    }

    /** One block of a set: {@code group} is "wood" or the colored kind, {@code part} "stairs", {@code of} "oak" or "red". */
    private record Member(String group, String part, String of) {
        String set() {
            return group + "/" + of;
        }
    }

    /** Every block that can be exchanged; made on first use, when all blocks are there. */
    private static final class Table {
        static final Map<Block, Member> MEMBERS = new HashMap<>();
        static final Map<Member, Block> BLOCKS = new HashMap<>();

        static {
            for (String wood : WOODS) {
                for (String part : WOOD_PARTS) put(new Member(WOOD, part, wood), woodId(part, wood));
            }
            for (String color : COLORS) {
                // A banner on a wall is the same item as one that stands: they change together.
                for (String kind : COLORED) {
                    put(new Member(kind.equals("wall_banner") ? "banner" : kind, kind, color),
                            ResourceLocation.withDefaultNamespace(color + "_" + kind));
                }
            }
        }

        private static void put(Member member, ResourceLocation id) {
            Block block = BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
            if (block == null) return;
            BLOCKS.put(member, block);
            // A block of bamboo is its log and its bark all round: of a file's bamboo comes the log.
            MEMBERS.putIfAbsent(block, member);
        }
    }

    private static ResourceLocation woodId(String part, String wood) {
        boolean nether = wood.equals("crimson") || wood.equals("warped"), bamboo = wood.equals("bamboo"), oak = wood.equals("oak");
        return switch (part) {
            case "log" -> ResourceLocation.withDefaultNamespace(bamboo ? "bamboo_block" : wood + (nether ? "_stem" : "_log"));
            case "wood" -> ResourceLocation.withDefaultNamespace(bamboo ? "bamboo_block" : wood + (nether ? "_hyphae" : "_wood"));
            case "stripped_log", "stripped_wood" -> woodId(part.substring("stripped_".length()), wood).withPrefix("stripped_");
            case "chair" -> own(oak ? "wooden_chair" : wood + "_wooden_chair");
            // The oak one is called tall, the others small: the same chair.
            case "small_chair" -> own(oak ? "tall_wooden_chair" : wood + "_small_wooden_chair");
            default -> ResourceLocation.withDefaultNamespace(wood + "_" + part);
        };
    }

    private static ResourceLocation own(String path) {
        return ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, path);
    }

    // =========================================================================
    // What can be picked
    // =========================================================================

    /** The wood or color this item is of, "wood/oak" or "bed/red"; null when there is no other one of it. */
    @Nullable
    public static String set(Item item) {
        Member member = Table.MEMBERS.get(Block.byItem(item));
        return member == null ? null : member.set();
    }

    public static boolean isWood(String set) {
        return group(set).equals(WOOD);
    }

    /** Every wood, or every color. */
    public static List<String> choices(String set) {
        return isWood(set) ? WOODS : COLORS;
    }

    /** What a choice looks like: the planks of a wood, the bed of a color. */
    public static Item picture(String set, String choice) {
        Block block = Table.BLOCKS.get(new Member(group(set), isWood(set) ? "planks" : group(set), choice));
        return block == null ? net.minecraft.world.item.Items.AIR : block.asItem();
    }

    private static String group(String set) {
        return set.substring(0, set.indexOf('/'));
    }

    /** "oak" of "wood/oak". */
    public static String of(String set) {
        return set.substring(set.indexOf('/') + 1);
    }

    /** "Dark Oak" or "Light Blue"; {@code set} says only whether it is a wood or a color. */
    public static String name(String set, String choice) {
        if (!isWood(set)) return Component.translatable("color.minecraft." + choice).getString();
        return switch (choice) {
            case "oak" -> Tr.s("screen.dynamicvillages.builder_desk.wood_oak", "Oak");
            case "spruce" -> Tr.s("screen.dynamicvillages.builder_desk.wood_spruce", "Spruce");
            case "birch" -> Tr.s("screen.dynamicvillages.builder_desk.wood_birch", "Birch");
            case "jungle" -> Tr.s("screen.dynamicvillages.builder_desk.wood_jungle", "Jungle");
            case "acacia" -> Tr.s("screen.dynamicvillages.builder_desk.wood_acacia", "Acacia");
            case "dark_oak" -> Tr.s("screen.dynamicvillages.builder_desk.wood_dark_oak", "Dark Oak");
            case "mangrove" -> Tr.s("screen.dynamicvillages.builder_desk.wood_mangrove", "Mangrove");
            case "cherry" -> Tr.s("screen.dynamicvillages.builder_desk.wood_cherry", "Cherry");
            case "bamboo" -> Tr.s("screen.dynamicvillages.builder_desk.wood_bamboo", "Bamboo");
            case "crimson" -> Tr.s("screen.dynamicvillages.builder_desk.wood_crimson", "Crimson");
            default -> Tr.s("screen.dynamicvillages.builder_desk.wood_warped", "Warped");
        };
    }

    // =========================================================================
    // Picking
    // =========================================================================

    /** The building as its file has it. */
    public static BlockSwap of(Blueprint plain) {
        BitSet used = new BitSet(plain.palette().size());
        for (int i = 0; i < plain.volume(); i++) {
            int p = plain.paletteIndex(i);
            if (p != Blueprint.VOID) used.set(p);
        }
        Map<String, String> now = new HashMap<>();
        for (int p = used.nextSetBit(0); p >= 0; p = used.nextSetBit(p + 1)) {
            Member member = Table.MEMBERS.get(plain.palette().get(p).getBlock());
            if (member != null) now.put(member.set(), member.of());
        }
        return new BlockSwap(now);
    }

    /** This file with what was picked for it before; null: nothing was. */
    public BlockSwap keeping(@Nullable BlockSwap picked) {
        Map<String, String> then = new HashMap<>();
        for (String own : now.keySet()) then.put(own, picked == null ? of(own) : picked.now.getOrDefault(own, of(own)));
        return new BlockSwap(then);
    }

    /** All that is {@code shown} now becomes {@code to}, whatever it is in the file; null: what the file has. */
    public BlockSwap with(String shown, @Nullable String to) {
        Map<String, String> then = new HashMap<>(now);
        then.replaceAll((own, as) -> !is(own, as, shown) ? as : to == null ? of(own) : to);
        return new BlockSwap(then);
    }

    /** Something of the building is of this wood or color now, so another one can be picked for it. */
    public boolean has(String shown) {
        return now.entrySet().stream().anyMatch(each -> is(each.getKey(), each.getValue(), shown));
    }

    /** Something that is {@code shown} now is something else in the file. */
    public boolean changed(String shown) {
        return now.entrySet().stream().anyMatch(each -> is(each.getKey(), each.getValue(), shown) && !each.getKey().equals(shown));
    }

    /** Everything is as the file has it. */
    public boolean plain() {
        return now.entrySet().stream().allMatch(each -> of(each.getKey()).equals(each.getValue()));
    }

    private static boolean is(String own, String as, String shown) {
        return as.equals(of(shown)) && group(own).equals(group(shown));
    }

    // =========================================================================
    // Changing
    // =========================================================================

    /** The file's building in the picked woods and colors, "Tavern (Birch)"; the same one when nothing was picked. */
    public Blueprint on(Blueprint plain) {
        if (plain()) return plain;
        // The wood first, then the colors, always in the same order.
        Set<String> woods = new LinkedHashSet<>(), colors = new LinkedHashSet<>();
        new TreeMap<>(now).forEach((own, as) -> {
            if (!of(own).equals(as)) (isWood(own) ? woods : colors).add(name(own, as));
        });
        woods.addAll(colors);
        return plain.withBlocks(named(plain.name(), woods), this::on);
    }

    private BlockState on(BlockState state) {
        Member member = Table.MEMBERS.get(state.getBlock());
        String to = member == null ? null : now.get(member.set());
        if (to == null || to.equals(member.of())) return state;
        Block other = Table.BLOCKS.get(new Member(member.group(), member.part(), to));
        return other == null ? state : other.withPropertiesOf(state);
    }

    /** The name with what was picked behind it. What does not fit gives way: later colors first, then the name's end. */
    static String named(String name, Set<String> picked) {
        String more = "";
        for (String each : picked) {
            String longer = more.isEmpty() ? each : more + ", " + each;
            if (!more.isEmpty() && longer.length() > NAME / 2) break;
            more = longer;
        }
        more = " (" + more + ")";
        int room = Math.max(0, NAME - more.length());
        return (name.length() > room ? name.substring(0, room).stripTrailing() : name) + more;
    }
}
