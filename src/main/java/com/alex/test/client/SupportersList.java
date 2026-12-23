package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import org.slf4j.Logger;

import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The people who make and support TownTopia, read from {@code assets/towntopia/supporters.json} inside the mod
 * (no internet: a new name comes with the next mod update). Read again each time the Mayor's Credits page opens,
 * so a resource reload (F3+T) picks up an edited file. A missing or broken file gives empty lists and one log line.
 */
public final class SupportersList {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation FILE = new ResourceLocation(DynamicVillages.MODID, "supporters.json");

    /** One kind of work on the mod ("Artists"), its card's item icon id ("" = none given), and who did it. */
    public record Role(String role, String icon, List<String> names) {}

    /** Each list in the file's order, plus the two donation links ("" when not set). */
    public record Names(List<Role> team, List<String> patreon, List<String> kofi, String patreonLink, String kofiLink) {
        public static final Names EMPTY = new Names(List.of(), List.of(), List.of(), "", "");

        public boolean isEmpty() {
            return team.isEmpty() && patreon.isEmpty() && kofi.isEmpty();
        }
    }

    private static Names cached;

    private SupportersList() {}

    /** The names as last read; reads the file the first time. */
    public static Names get() {
        if (cached == null) cached = read();
        return cached;
    }

    /** Reads the file again (the Credits page calls this when it opens). */
    public static Names reload() {
        cached = read();
        return cached;
    }

    private static Names read() {
        try {
            Optional<Resource> file = Minecraft.getInstance().getResourceManager().getResource(FILE);
            if (file.isEmpty()) return Names.EMPTY;
            try (Reader reader = file.get().openAsReader()) {
                JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
                JsonObject links = root.has("links") && root.get("links").isJsonObject()
                        ? root.getAsJsonObject("links") : new JsonObject();
                return new Names(team(root), names(root, "patreon"), names(root, "kofi"),
                        link(links, "patreon"), link(links, "kofi"));
            }
        } catch (Exception e) {
            LOGGER.warn("TownTopia: could not read {}, the Credits page stays empty: {}", FILE, e.toString());
            return Names.EMPTY;
        }
    }

    /** {@code "team": [{"role": "Artists", "icon": "minecraft:painting", "names": [...]}]}; a role with no names is left out. */
    private static List<Role> team(JsonObject root) {
        List<Role> out = new ArrayList<>();
        if (!root.has("team") || !root.get("team").isJsonArray()) return out;
        for (JsonElement each : root.getAsJsonArray("team")) {
            if (!each.isJsonObject()) continue;
            JsonObject role = each.getAsJsonObject();
            List<String> names = names(role, "names");
            if (!names.isEmpty()) out.add(new Role(text(role, "role"), text(role, "icon"), names));
        }
        return List.copyOf(out);
    }

    private static List<String> names(JsonObject root, String key) {
        List<String> out = new ArrayList<>();
        if (!root.has(key) || !root.get(key).isJsonArray()) return out;
        JsonArray array = root.getAsJsonArray(key);
        for (JsonElement each : array) {
            if (!each.isJsonPrimitive()) continue;
            String name = each.getAsString().strip();
            if (!name.isEmpty()) out.add(name);
        }
        return List.copyOf(out);
    }

    private static String text(JsonObject object, String key) {
        return object.has(key) && object.get(key).isJsonPrimitive() ? object.get(key).getAsString().strip() : "";
    }

    /** Only http(s) addresses count, so a typo cannot open something odd. */
    private static String link(JsonObject links, String key) {
        String url = text(links, key);
        return url.startsWith("https://") || url.startsWith("http://") ? url : "";
    }
}
