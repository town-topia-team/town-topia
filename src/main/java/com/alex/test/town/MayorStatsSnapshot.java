package com.alex.test.town;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import com.alex.test.village.villagers.miner.settings.MinerSettingsSchema;

import java.util.List;

/** Complete read-only payload rendered by the Mayor statistics screen. */
public record MayorStatsSnapshot(
        int buildingCount,
        List<BuildingStatsEntry> buildings,
        /** Every building on its own, grouped by type in the order of {@link #buildings}. */
        List<BuildingInstanceEntry> buildingInstances,
        int villagerCount,
        List<VillagerStatsEntry> villagers,
        /** Villagers plus buildings, excluding the Town Hall — what prices scale on. */
        int villageSize,
        /** The Mayor's shop, priced for this village at the moment it was taken. */
        List<TradeOfferEntry> offers,
        /** Whether the village is currently allowed to have children. */
        boolean birthsEnabled,
        int minerSideBranchDistance,
        /** Village rule: when the player getting hurt rings the watchtower bell ({@code VillageRules.PlayerHurtBell} index). */
        int playerHurtBell,
        /** Village rule: a lookout's alarm ends once the village is clear of monsters. */
        boolean towerAlarmEndsWhenClear,
        /** Village rules and Professions: how the defenders split up to fight. */
        com.alex.test.village.DefenderTeamRules defenderTeams,
        /** For the Overview tab: what needs sorting out and the raid record. */
        OverviewFacts overview
) {
    /**
     * The Overview tab's numbers: villagers with no bed, villagers hungry enough to lose wellbeing
     * ({@code HungerSystem.LOW_HUNGER_WELLBEING_THRESHOLD}), and raids won and lost over the village's life.
     */
    public record OverviewFacts(int homeless, int hungry, int raidsWon, int raidsLost,
                                /** Days the food in the storages lasts; -1 when nobody lives here. */
                                int foodDays,
                                /** A raid now or on its way, in a few words, and the whole sentence; empty while quiet. */
                                Component raid, Component raidMore) {
        public static final OverviewFacts NONE =
                new OverviewFacts(0, 0, 0, 0, -1, Component.empty(), Component.empty());

        void write(RegistryFriendlyByteBuf buffer) {
            buffer.writeVarInt(homeless);
            buffer.writeVarInt(hungry);
            buffer.writeVarInt(raidsWon);
            buffer.writeVarInt(raidsLost);
            buffer.writeVarInt(foodDays);
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buffer, raid);
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buffer, raidMore);
        }

        static OverviewFacts read(RegistryFriendlyByteBuf buffer) {
            return new OverviewFacts(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
                    buffer.readVarInt(), ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buffer),
                    ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buffer));
        }
    }

    public static final MayorStatsSnapshot EMPTY =
            new MayorStatsSnapshot(0, List.of(), List.of(), 0, List.of(), 0, List.of(), true,
                    MinerSettingsSchema.DEFAULT_SIDE_BRANCH_DISTANCE,
                    com.alex.test.village.VillageRules.PlayerHurtBell.DEFAULT.ordinal(), true,
                    com.alex.test.village.DefenderTeamRules.DEFAULT, OverviewFacts.NONE);

    public void write(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(buildingCount);
        buffer.writeCollection(buildings, (buf, entry) -> entry.write((RegistryFriendlyByteBuf) buf));
        buffer.writeCollection(buildingInstances, (buf, entry) -> entry.write((RegistryFriendlyByteBuf) buf));
        buffer.writeVarInt(villagerCount);
        buffer.writeCollection(villagers, (buf, entry) -> entry.write((RegistryFriendlyByteBuf) buf));
        buffer.writeVarInt(villageSize);
        buffer.writeCollection(offers, (buf, entry) -> entry.write((RegistryFriendlyByteBuf) buf));
        buffer.writeBoolean(birthsEnabled);
        buffer.writeVarInt(minerSideBranchDistance);
        buffer.writeVarInt(playerHurtBell);
        buffer.writeBoolean(towerAlarmEndsWhenClear);
        defenderTeams.write(buffer);
        overview.write(buffer);
    }

    public static MayorStatsSnapshot read(RegistryFriendlyByteBuf buffer) {
        int buildingCount = buffer.readVarInt();
        List<BuildingStatsEntry> buildings =
                buffer.readList(buf -> BuildingStatsEntry.read((RegistryFriendlyByteBuf) buf));
        List<BuildingInstanceEntry> buildingInstances =
                buffer.readList(buf -> BuildingInstanceEntry.read((RegistryFriendlyByteBuf) buf));
        int villagerCount = buffer.readVarInt();
        List<VillagerStatsEntry> villagers =
                buffer.readList(buf -> VillagerStatsEntry.read((RegistryFriendlyByteBuf) buf));
        int villageSize = buffer.readVarInt();
        List<TradeOfferEntry> offers =
                buffer.readList(buf -> TradeOfferEntry.read((RegistryFriendlyByteBuf) buf));
        boolean birthsEnabled = buffer.readBoolean();
        int minerSideBranchDistance = buffer.readVarInt();
        int playerHurtBell = buffer.readVarInt();
        boolean towerAlarmEndsWhenClear = buffer.readBoolean();
        com.alex.test.village.DefenderTeamRules defenderTeams = com.alex.test.village.DefenderTeamRules.read(buffer);
        OverviewFacts overview = OverviewFacts.read(buffer);
        return new MayorStatsSnapshot(
                buildingCount, List.copyOf(buildings), List.copyOf(buildingInstances),
                villagerCount, List.copyOf(villagers),
                villageSize, List.copyOf(offers), birthsEnabled,
                minerSideBranchDistance, playerHurtBell, towerAlarmEndsWhenClear, defenderTeams, overview);
    }
}
