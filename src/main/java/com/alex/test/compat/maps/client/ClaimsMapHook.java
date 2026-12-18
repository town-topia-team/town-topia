package com.alex.test.compat.maps.client;

import com.alex.test.ClientConfig;
import com.alex.test.Tr;
import com.alex.test.compat.maps.MapPayloads;
import io.github.dioramaaddons.claims.network.StatePayload;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Diorama Claims add-on: villages shown on its claim map (only on chunks nobody claimed there), as other people's
 * claims, so they cannot be edited from that screen. Your own village is left off, so its owner can still claim its
 * land from the screen. Display only: nothing is sent to the server.
 * Not a public API: checked against Diorama Claims 0.3.0.
 */
public final class ClaimsMapHook {

    /** top half of the ids of our grid entries ("ttvillcm") */
    private static final long ID_TOP = 0x747476696C6C636DL;
    private static final byte OTHER = 2;

    private ClaimsMapHook() {}

    public static StatePayload withVillages(StatePayload s) {
        if (s == null || s.cells() == null || !ClientMaps.dioramaClaims() || !ClientConfig.mapVillageBorders() || ClientMaps.current().isEmpty()) return s;
        int size = 2 * s.radius() + 1;
        if (s.cells().length != size * size) return s;
        List<StatePayload.GridClaim> grid = new ArrayList<>(s.gridClaims());
        int[] cells = s.cells().clone();
        Map<UUID, Integer> index = new HashMap<>();
        boolean added = false;
        for (int row = 0; row < size; row++) {
            for (int col = 0; col < size; col++) {
                int i = row * size + col;
                if (cells[i] >= 0) continue;
                MapPayloads.Village v = ClientMaps.at(s.dimension(), s.centerX() - s.radius() + col, s.centerZ() - s.radius() + row);
                if (v == null || v.rank() == 0) continue;   // 0 = you own it
                Integer at = index.get(v.id());
                if (at == null) {
                    at = grid.size();
                    grid.add(new StatePayload.GridClaim(new UUID(ID_TOP, v.id().getMostSignificantBits() ^ v.id().getLeastSignificantBits()),
                            Tr.s("map.dynamicvillages.claims.village", "%s (TownTopia village)", v.name()), ClientMaps.rankName(v.rank()), OTHER));
                    index.put(v.id(), at);
                }
                cells[i] = at;
                added = true;
            }
        }
        if (!added) return s;
        return new StatePayload(s.dimension(), s.centerX(), s.centerZ(), s.radius(), grid, cells, s.manageable(), s.usedChunks(), s.maxChunks(),
                s.usedClaims(), s.maxClaims(), s.admin(), s.bypass(), s.onlinePlayers(), s.feedback());
    }
}
