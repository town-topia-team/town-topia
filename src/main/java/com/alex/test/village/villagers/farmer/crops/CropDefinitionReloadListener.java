package com.alex.test.village.villagers.farmer.crops;

import com.google.gson.JsonElement;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Loads farmer crop definitions from {@code data/<namespace>/farmer_crops/*.json}
 * on every datapack (re)load, letting packs and dependent mods add or override
 * crop definitions without touching Java. One malformed entry is logged and
 * skipped rather than failing the whole reload.
 */
public final class CropDefinitionReloadListener extends SimpleJsonResourceReloadListener<JsonElement> {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String DIRECTORY = "farmer_crops";

    public CropDefinitionReloadListener() {
        // Raw JSON as before; the file is parsed by hand below.
        super(ExtraCodecs.JSON, FileToIdConverter.json(DIRECTORY));
    }

    @Override
    protected void apply(Map<Identifier, JsonElement> entries,
                          ResourceManager resourceManager, ProfilerFiller profiler) {
        Map<Identifier, CropDefinition> parsed = new LinkedHashMap<>();
        for (Map.Entry<Identifier, JsonElement> entry : entries.entrySet()) {
            try {
                CropDefinition definition = CropDefinitionParser.parse(
                        entry.getKey(), entry.getValue().getAsJsonObject());
                parsed.put(entry.getKey(), definition);
            } catch (Exception e) {
                LOGGER.error("Skipping invalid farmer crop definition {}: {}", entry.getKey(), e.getMessage());
            }
        }
        CropDefinitionRegistry.install(parsed);
        LOGGER.info("Loaded {} farmer crop definition(s)", parsed.size());
    }
}
