package com.alex.test.village.letters;

import com.alex.test.Config;
import com.alex.test.town.MayorShop;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.RanchBuilding;
import com.alex.test.village.raid.RaidFrequency;
import com.alex.test.village.tokens.ItemFrameTokenRegistry.TokenType;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Reads a village once for the wishes. Looks only at what is loaded: a wish met stays met, so nothing is lost by it. */
final class VillageLook {

    /** Counting flowers walks the whole village, so an answer is kept this long. */
    private static final long FLOWERS_KEPT_TICKS = 1_200L;
    /** Nobody asks for more. */
    private static final int MOST_FLOWERS = 12;

    private record Flowers(long at, int count) {}

    private static final Map<UUID, Flowers> FLOWERS = new HashMap<>();
    /** The building types some wish names, with the token that makes each. */
    private static final Set<TokenType> ASKED = askedBuildings();

    private VillageLook() {}

    private static Set<TokenType> askedBuildings() {
        Set<TokenType> out = new HashSet<>();
        for (Newcomer who : Newcomer.values()) {
            for (Wish wish : who.wishes()) {
                if (wish.kind() == Wish.Kind.BUILDING) out.add(TokenType.valueOf(wish.what()));
            }
        }
        return Set.copyOf(out);
    }

    static VillageFacts at(VillageManager village, ServerLevel level, boolean countFlowers) {
        Set<String> buildings = new HashSet<>();
        int animals = 0;
        for (Building building : village.getBuildings()) {
            if (!building.isValid()) continue;
            for (TokenType type : ASKED) {
                if (MayorShop.isOfType(building, type)) buildings.add(type.name());
            }
            if (building instanceof RanchBuilding ranch) animals += ranch.animalsInside(level).size();
        }
        Map<String, Integer> workers = new HashMap<>();
        int children = 0;
        for (VillagerModel model : village.getVillagers()) {
            var npc = model.puppet();
            if (npc == null || !npc.isAlive()) continue;
            Profession job = npc.getProfession();
            if (job == Profession.CHILD) children++;
            else workers.merge(job.name(), 1, Integer::sum);
        }
        boolean raidsOff = !Config.raidsEnabled() || village.rules().raidFrequency() == RaidFrequency.OFF
                || level.getDifficulty() == Difficulty.PEACEFUL;
        return new VillageFacts(buildings, workers, village.getVillagers().size(), children, animals,
                countFlowers ? flowers(village, level) : 0, village.raids().raidsWon(), raidsOff,
                !village.breeding().birthsEnabled(), village.hasFreeBed());
    }

    private static int flowers(VillageManager village, ServerLevel level) {
        long now = level.getGameTime();
        Flowers kept = FLOWERS.get(village.getVillageId());
        if (kept != null && now >= kept.at() && now - kept.at() < FLOWERS_KEPT_TICKS) return kept.count();
        int count = countFlowers(village, level);
        FLOWERS.put(village.getVillageId(), new Flowers(now, count));
        return count;
    }

    /** Stops at twelve. A section without a flower in its palette costs one look. */
    private static int countFlowers(VillageManager village, ServerLevel level) {
        AABB box = village.borderBounds();
        if (box == null) return 0;
        int count = 0;
        for (int cx = (int) box.minX >> 4; cx <= (int) box.maxX - 1 >> 4; cx++) {
            for (int cz = (int) box.minZ >> 4; cz <= (int) box.maxZ - 1 >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (LevelChunkSection section : chunk.getSections()) {
                    if (section.hasOnlyAir() || !section.maybeHas(VillageLook::isFlower)) continue;
                    for (int i = 0; i < 4096; i++) {
                        if (!isFlower(section.getBlockState(i & 15, i >> 8, i >> 4 & 15))) continue;
                        if (++count >= MOST_FLOWERS) return count;
                    }
                }
            }
        }
        return count;
    }

    /** One per plant: a tall flower's upper half is not another flower. Cherry leaves are no flowers here. */
    private static boolean isFlower(BlockState state) {
        if (state.is(BlockTags.SMALL_FLOWERS)) return true;
        return state.is(BlockTags.TALL_FLOWERS)
                && state.getOptionalValue(DoublePlantBlock.HALF).orElse(DoubleBlockHalf.LOWER) == DoubleBlockHalf.LOWER;
    }

    /** The flowers within 'reach' blocks, a few of them. */
    static java.util.List<BlockPos> flowersNear(ServerLevel level, BlockPos at, int reach) {
        java.util.List<BlockPos> out = new java.util.ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-reach, -2, -reach), at.offset(reach, 2, reach))) {
            if (out.size() < MOST_FLOWERS && level.isLoaded(pos) && isFlower(level.getBlockState(pos))) out.add(pos.immutable());
        }
        return out;
    }

    /** The flower of this village nearest to {@code from}, or null. Looks once per visit. */
    @javax.annotation.Nullable
    static BlockPos nearestFlower(VillageManager village, ServerLevel level, BlockPos from) {
        AABB box = village.borderBounds();
        if (box == null) return null;
        BlockPos best = null;
        for (int cx = (int) box.minX >> 4; cx <= (int) box.maxX - 1 >> 4; cx++) {
            for (int cz = (int) box.minZ >> 4; cz <= (int) box.maxZ - 1 >> 4; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (int s = 0; s < chunk.getSectionsCount(); s++) {
                    LevelChunkSection section = chunk.getSection(s);
                    if (section.hasOnlyAir() || !section.maybeHas(VillageLook::isFlower)) continue;
                    int bottom = net.minecraft.core.SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(s));
                    for (int i = 0; i < 4096; i++) {
                        if (!isFlower(section.getBlockState(i & 15, i >> 8, i >> 4 & 15))) continue;
                        BlockPos pos = new BlockPos((cx << 4) + (i & 15), bottom + (i >> 8), (cz << 4) + (i >> 4 & 15));
                        if (best == null || pos.distSqr(from) < best.distSqr(from)) best = pos;
                    }
                }
            }
        }
        return best;
    }

    static void forgetAll() { FLOWERS.clear(); }
}
