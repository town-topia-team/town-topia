package com.alex.test.client;

import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * A baked rig's bones in one list, parents before children, with what never changes about each looked up once
 * (12-26, {@code /villagerfps walk new|before}; docs/features/performance/2026-12-25-cheaper-villagers-next.plan.md,
 * step 2). {@link NpcGeoRenderer} draws a villager from it: {@link #look} goes over the list once and marks which bones
 * draw something, or have such a bone under them, and which stand exactly as they were built. Only the marked ones are
 * visited, and one that stands as built (every piece of clothing does: no clip moves one) is drawn in the frame of the
 * bone it hangs on.
 *
 * <p>The marks are for the villager being drawn and are set anew for every one. Render thread only.
 */
final class OutfitRig {

    /** {@code /villagerfps walk new|before}. */
    static volatile boolean on = true;

    /** One rig per bone that hangs on no other. By identity: rigs share bone names. */
    private static final Map<GeoBone, OutfitRig> RIGS = new IdentityHashMap<>();

    static final class Node {
        final GeoBone bone;
        final Node parent;
        /** The first bone in the list that is not under this one. */
        int end;
        final boolean limb;
        /** {@link DetailCull#kindOf}. */
        final int detail;
        final boolean boxes;
        /** Render layers that draw on it, for {@link OutfitRig#layersOf} at {@link OutfitRig#layersVersion}. */
        List<GeoRenderLayer<com.alex.test.entity.NpcEntity>> layers = List.of();

        /** For the villager being drawn: this bone or one under it has something to draw. */
        boolean visit;
        /** Its own boxes show (not hidden by the job, not left out for size, not squashed to nothing). */
        boolean shows;
        /** It stands exactly as built: its frame is its parent's. */
        boolean still;
        /** GeckoLib draws it: other code wants its place, or it is squashed unevenly. */
        boolean special;
        private boolean reached;

        private Node(GeoBone bone, Node parent) {
            this.bone = bone;
            this.parent = parent;
            this.limb = BentLimb.isLimbBone(bone.getName());
            this.detail = DetailCull.kindOf(bone.getName());
            this.boxes = limb || !bone.getCubes().isEmpty();
        }
    }

    final Node[] nodes;
    /** Whose render layers the bones hold ({@link Node#layers}), and as of when. */
    Object layersOf;
    int layersVersion;

    private OutfitRig(GeoBone top) {
        List<Node> all = new ArrayList<>();
        add(top, null, all);
        nodes = all.toArray(new Node[0]);
    }

    private static void add(GeoBone bone, Node parent, List<Node> all) {
        Node node = new Node(bone, parent);
        all.add(node);
        for (GeoBone child : bone.getChildBones()) add(child, node, all);
        node.end = all.size();
    }

    /** The list for {@code top} (a bone that hangs on no other) and all under it; made once per baked rig. */
    static OutfitRig of(GeoBone top) {
        OutfitRig known = RIGS.get(top);
        if (known == null) {
            if (RIGS.size() > 2048) RIGS.clear();
            known = new OutfitRig(top);
            RIGS.put(top, known);
        }
        return known;
    }

    /** The models were read anew: the old rigs are gone. */
    static void forget() {
        RIGS.clear();
    }

    /** The place of {@code bone} in the list, or -1. */
    int find(GeoBone bone) {
        for (int i = 0; i < nodes.length; i++) if (nodes[i].bone == bone) return i;
        return -1;
    }

    /**
     * Marks every bone for the villager as posed and dressed now. The layers of each bone must be up to date
     * ({@link Node#layers}).
     */
    void look() {
        Node[] all = nodes;
        for (int i = 0; i < all.length; i++) {
            Node node = all[i];
            GeoBone bone = node.bone;
            node.visit = false;
            node.reached = node.parent == null || node.parent.reached && !node.parent.bone.isHidingChildren();
            if (!node.reached) continue;
            float sx = bone.getScaleX(), sy = bone.getScaleY(), sz = bone.getScaleZ();
            node.special = bone.isTrackingMatrices() || sx != sy || sy != sz;
            node.still = !node.special && sx == 1f && bone.getRotX() == 0f && bone.getRotY() == 0f && bone.getRotZ() == 0f
                    && bone.getPosX() == 0f && bone.getPosY() == 0f && bone.getPosZ() == 0f;
            boolean hidden = bone.isHidden(), small = !hidden && DetailCull.hidesKind(node.detail);
            if (small) VillagerFrameStats.detailBone();
            node.shows = node.boxes && !hidden && !small;
            if (node.shows && CubeWriter.squashed(bone)) {
                VillagerFrameStats.squashedBone();
                node.shows = false;
            }
            // A hidden arm still tells BentLimb so: the thing in its hand must not get the last villager's bend.
            node.shows |= node.limb && hidden;
            node.visit = node.shows && !hidden || !node.layers.isEmpty() || bone.isTrackingMatrices();
        }
        for (int i = all.length - 1; i > 0; i--)
            if (all[i].visit) all[i].parent.visit = true;
    }
}
