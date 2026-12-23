package com.alex.test.compat.maps.client;

import com.alex.test.ClientConfig;
import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;

/** What a map shows when you hover a villager: name, job and what they are doing. */
public final class HoverInfo {

    private HoverInfo() {}

    public static List<Component> lines(Entity entity) {
        if (!(entity instanceof NpcEntity npc) || !ClientConfig.mapHoverInfo()) return null;
        List<Component> out = new ArrayList<>();
        out.add(npc.getDisplayName().copy().withStyle(ChatFormatting.WHITE));
        Profession job = npc.getProfession();
        String jobName = job == null || job == Profession.NONE ? Tr.s("map.dynamicvillages.no_job", "No job") : job.shownName();
        out.add(Component.literal(jobName).withStyle(ChatFormatting.GOLD));
        String status = npc.workStatus();
        if (status != null && !status.isBlank()) out.add(Component.literal(status).withStyle(ChatFormatting.GRAY));
        return out;
    }

    /** One line, for maps that show only one: "Ada - Farmer - Harvesting wheat". */
    public static Component line(Entity entity) {
        List<Component> lines = lines(entity);
        if (lines == null) return null;
        var out = lines.get(0).copy();
        for (int i = 1; i < lines.size(); i++) out.append(Component.literal(" - ").withStyle(ChatFormatting.DARK_GRAY)).append(lines.get(i));
        return out;
    }
}
