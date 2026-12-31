package com.alex.test.ui.screen;

import com.alex.test.Tr;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Item;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Item names as someone would write them in a sentence (diary characters round 5): "cookies", "24 oak logs", "three
 * loaves of bread" instead of "cookie", "24 oak log", "3 bread". The rules are English; any other language gets the
 * item's own name unchanged.
 */
final class DiaryNames {

    private DiaryNames() {}

    /** Last words of names that have no plural: "some bread", "64 cobblestone". */
    private static final Set<String> UNCOUNTED = Set.of("bread", "beef", "mutton", "pork", "rabbit", "cod", "salmon", "fish",
            "stew", "soup", "flesh", "kelp", "honey", "milk", "wool", "leather", "string", "coal", "charcoal", "redstone",
            "wheat", "sugar", "bamboo", "sand", "gravel", "dirt", "cobblestone", "stone", "clay", "flint", "iron", "gold",
            "copper", "chicken", "pufferfish", "lazuli", "dust", "gunpowder", "meal", "deepslate", "andesite", "diorite", "granite", "tuff",
            "calcite", "obsidian", "ice", "snow", "glass", "sandstone", "basalt", "netherrack", "mud", "moss", "wax",
            "paper", "quartz", "rice", "pasta", "cheese", "butter", "salad", "jam", "juice", "tea", "coffee", "bacon",
            "ham", "meat", "dough", "flour", "salt", "corn", "popcorn", "chocolate", "porridge", "curry", "toast", "tofu",
            "cane", "blackstone", "dripstone", "terracotta", "concrete", "powder", "debris", "seagrass", "grass", "wood", "steel");

    /** Things that come as a pair: "one pair of shears", "three pairs of iron boots". */
    private static final Set<String> PAIRS = Set.of("shears", "boots", "leggings", "pants", "trousers");

    static boolean english() {
        return Minecraft.getInstance().getLanguageManager().getSelected().startsWith("en");
    }

    /** The name for "some ...": "cookies", "bread", "rabbit stew". */
    static String some(Item item) {
        String name = item.getDescription().getString();
        return english() ? plural(name.toLowerCase(Locale.ROOT)) : name;
    }

    /** One tool or piece of armour: "an iron axe", "a shield", "iron boots", "shears". */
    static String a(Item item) {
        String name = item.getDescription().getString();
        if (!english() || name.isEmpty()) return name;
        name = name.toLowerCase(Locale.ROOT);
        if (name.endsWith("s")) return name;
        return ("aeiou".indexOf(name.charAt(0)) >= 0 ? "an " : "a ") + name;
    }

    /** A job in the middle of a sentence: "lumberjack". */
    static String job(com.alex.test.village.villagers.core.Profession job) {
        String name = net.minecraft.network.chat.Component.translatableWithFallback(job.translationKey(), job.displayName()).getString();
        return english() ? name.toLowerCase(Locale.ROOT) : name;
    }

    /** An amount of it, small numbers in words: "24 steaks", "one steak", "three loaves of bread". */
    static String amount(Item item, int count) {
        String name = item.getDescription().getString();
        if (!english()) return count + " " + name;
        name = name.toLowerCase(Locale.ROOT);
        String number = number(count);
        if (PAIRS.contains(lastWord(name))) return number + (count == 1 ? " pair of " : " pairs of ") + name;
        if (name.contains(" of ")) return number + " " + (count == 1 ? name : plural(name));
        // "Oak planks" is what one of them is called, too.
        if (count == 1 && (name.endsWith(" planks") || name.endsWith(" bricks") || name.endsWith(" tiles"))) return number + " " + name.substring(0, name.length() - 1);
        if (name.endsWith("bread")) return number + (count == 1 ? " loaf of " : " loaves of ") + name;
        if (name.endsWith(" stew") || name.endsWith(" soup")) return number + (count == 1 ? " bowl of " : " bowls of ") + name;
        if (uncounted(name)) return number + (count == 1 ? " piece of " : " pieces of ") + name;
        return number + " " + (count == 1 ? name : plural(name));
    }

    /** What stands after a number of this thing: "loaves of bread" after 43, "wheat" after 64. */
    static String counted(Item item) {
        String name = some(item);
        if (!english()) return name;
        if (name.endsWith("bread")) return "loaves of " + name;
        if (PAIRS.contains(lastWord(name))) return "pairs of " + name;
        return name.endsWith(" stew") || name.endsWith(" soup") ? "bowls of " + name : name;
    }

    /** One to twelve in words, above that in digits. */
    static String number(int count) {
        String[] words = DiaryVoice.lines(DiaryDayWords.numbers());
        return count >= 1 && count <= words.length ? words[count - 1] : Integer.toString(count);
    }

    /** "once", "twice", "three times" ... and "many, many times" past the list. */
    static String times(int count) {
        String[] words = DiaryVoice.lines(DiaryDayWords.times());
        return words.length == 0 ? Integer.toString(count) : words[Math.clamp(count, 1, words.length) - 1];
    }

    /** "cookies", "cookies and bread", "cookies, carrots and bread", "cookies, carrots, bread and more". */
    static String list(List<String> names) {
        return switch (names.size()) {
            case 0 -> "";
            case 1 -> names.get(0);
            case 2 -> Tr.s("screen.dynamicvillages.diary.list.two", "%s and %s", names.get(0), names.get(1));
            case 3 -> Tr.s("screen.dynamicvillages.diary.list.three", "%s, %s and %s", names.get(0), names.get(1), names.get(2));
            default -> Tr.s("screen.dynamicvillages.diary.list.more", "%s, %s, %s and more", names.get(0), names.get(1), names.get(2));
        };
    }

    private static String lastWord(String name) {
        return name.substring(name.lastIndexOf(' ') + 1);
    }

    private static boolean uncounted(String name) {
        return UNCOUNTED.contains(lastWord(name));
    }

    /** English plural of a lower case item name: "blocks of iron", "carrots on a stick", "books and quills". */
    static String plural(String name) {
        int of = name.contains(" of ") ? name.indexOf(" of ") : name.indexOf(" on a ");
        if (of > 0) return plural(name.substring(0, of)) + name.substring(of);
        int and = name.indexOf(" and ");
        if (and > 0) return plural(name.substring(0, and)) + " and " + plural(name.substring(and + 5));
        if (name.isEmpty() || uncounted(name)) return name;
        char last = name.charAt(name.length() - 1);
        char before = name.length() > 1 ? name.charAt(name.length() - 2) : ' ';
        if (name.endsWith("ss") || name.endsWith("us") || name.endsWith("sh") || name.endsWith("ch") || last == 'x') return name + "es";
        if (last == 's') return name;
        if (last == 'y' && "aeiou".indexOf(before) < 0) return name.substring(0, name.length() - 1) + "ies";
        if (name.endsWith("loaf") || name.endsWith("shelf")) return name.substring(0, name.length() - 1) + "ves";
        if (name.endsWith("knife")) return name.substring(0, name.length() - 2) + "ves";
        if (name.endsWith("potato") || name.endsWith("tomato")) return name + "es";
        return name + "s";
    }
}
