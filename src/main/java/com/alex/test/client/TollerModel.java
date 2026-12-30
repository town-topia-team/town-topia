package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerMath;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.model.data.EntityModelData;

/** The Toller's model, skins (one for each crack in the bell) and clips, all written by tools/toller/TollerBuild.java. */
public final class TollerModel extends GeoModel<Toller> {

    static final ResourceLocation GEO = file("geo/entity/toller.geo.json");
    private static final ResourceLocation CLIPS = file("animations/entity/toller.animation.json");
    /** Whole, four cracks, and in act two a piece more missing each time. */
    static final ResourceLocation[] SKINS = new ResourceLocation[2 * TollerMath.CLANGS + 1];
    /** Furthest his head turns after somebody, and nods (degrees). */
    private static final float MAX_YAW = 45, MAX_PITCH = 25;

    static {
        for (int i = 0; i < SKINS.length; i++) SKINS[i] = file("textures/entity/toller/toller_" + i + ".png");
    }

    private static ResourceLocation file(String path) {
        return ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, path);
    }

    @Override public ResourceLocation getModelResource(Toller toller) { return GEO; }
    @Override public ResourceLocation getAnimationResource(Toller toller) { return CLIPS; }

    @Override
    public ResourceLocation getTextureResource(Toller toller) {
        // The player's own CLANG cracks it at once, before the server's word.
        return SKINS[Math.min(2 * TollerMath.CLANGS, toller.cracks() + (toller.show().isForetold() && toller.act() != com.alex.test.village.raid.toller.TollerAct.THREE ? 1 : 0))];
    }

    /** Without the bones under it: each of them is said on its own. */
    private void shows(String name, boolean seen) {
        GeoBone bone = getAnimationProcessor().getBone(name);
        if (bone == null) return;
        bone.setHidden(!seen);
    }

    /** The Falling Bell is where it falls, not where the clip alone has it; the bone hangs from the root, so a shift does it. */
    private void thrown(Toller toller, float partialTick) {
        GeoBone bell = getAnimationProcessor().getBone("bell2");
        Vec3 off = bell == null ? null : toller.bellOff(toller.show().clipTime(toller.tickCount + partialTick));
        if (off == null) return;
        Vector3f at = off.toVector3f().rotateY(-(180 - Mth.rotLerp(partialTick, toller.yBodyRotO, toller.yBodyRot)) * Mth.DEG_TO_RAD).mul(16);
        bell.setPosX(bell.getPosX() - at.x);
        bell.setPosY(bell.getPosY() + at.y);
        bell.setPosZ(bell.getPosZ() + at.z);
    }

    /** On top of the clip; every clip sets the bones touched here anew each frame, so nothing piles up. */
    @Override
    public void setCustomAnimations(Toller toller, long instanceId, AnimationState<Toller> state) {
        TollerBody body = TollerBody.of(toller, state.getPartialTick());
        shows("staff", body.staff() || body.bellOnStaff());
        shows("crook_end", body.crookEnd());
        shows("bell", body.bellOnStaff());
        shows("bell2", body.bellOnChain());
        thrown(toller, state.getPartialTick());
        GeoBone head = getAnimationProcessor().getBone("head"), chest = getAnimationProcessor().getBone("chest");
        if (head == null || chest == null) return;
        // A blow on him: a small jerk back.
        float hurt = Math.max(0, toller.hurtTime - state.getPartialTick()) / 10F, jerk = hurt * hurt * Mth.sin(hurt * 5) * 0.22F;
        chest.setRotX(chest.getRotX() + jerk);
        head.setRotX(head.getRotX() + jerk * 1.4F);
        EntityModelData data = state.getData(DataTickets.ENTITY_MODEL_DATA);
        float share = toller.lookShare(state.getPartialTick());
        if (data == null || share <= 0) return;
        head.setRotX(head.getRotX() + Mth.clamp(data.headPitch(), -MAX_PITCH, MAX_PITCH) * Mth.DEG_TO_RAD * share);
        head.setRotY(head.getRotY() + Mth.clamp(Mth.wrapDegrees(data.netHeadYaw()), -MAX_YAW, MAX_YAW) * Mth.DEG_TO_RAD * share);
    }
}
