package com.alex.test.ui.screen.mayor;

import com.alex.test.DynamicVillages;
import com.alex.test.Tr;
import com.alex.test.client.VillagerGeoModel;
import com.alex.test.client.VillagerTheme;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.ui.render.GuiScene;
import com.alex.test.ui.render.ViewBlocks;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.GeoRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Quaternionf;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Villagers made on this computer for the Theme tab and never put in a world: one per job and skin
 * ({@link #ENTRIES}), drawn like the player in the inventory while a skin set is forced for that one drawing
 * ({@link VillagerTheme#drawAs}). Only the ones on screen are made; one spare villager answers which skins a set
 * has painted. Their own clock ({@link NpcEntity#setPreviewClock}) keeps the idle clip smooth. The guards' and the
 * captain's armor ({@link #ARMORS}) is shown on one of each, dressed in the {@link Material} picked.
 *
 * <p>The villager drawing code needed no "is a preview" guard: a drawing scaled up like this keeps every detail
 * (DetailCull reads no distance, so no crowd or far-away shortcut), these villagers have no name, thought bubble
 * or alert glow, and they are not drawn in the world's entity pass (no crowd batching). If a drawing still fails,
 * previews stop for this window and the tab shows an item instead.
 */
final class VillagerPreview {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** One job and one of its skins; or ({@code armor}) that job's armor, shown on its first skin. */
    record Entry(Profession job, int variant, int variants, boolean armor) {
        /** "Guard 2 of 4", or just "Cook"; "Guard armor". */
        String label() {
            String name = job.shownName();
            if (armor) return Tr.s("screen.dynamicvillages.mayor.theme.armor_name", "%s armor", name);
            return variants > 1
                    ? Tr.s("screen.dynamicvillages.mayor.theme.variant", "%s %s of %s", name, variant + 1, variants)
                    : name;
        }

        /** "Guard 2", or just "Cook": under a small villager in a set's grid. */
        String shortLabel() {
            String name = job.shownName();
            return variants > 1
                    ? Tr.s("screen.dynamicvillages.mayor.theme.variant_short", "%s %s", name, variant + 1)
                    : name;
        }

        /** Its name in the player's changes (guard_2, guard_armor). The captain's is Guard 1's: it wears that skin. */
        String skinKey() {
            if (armor) return job == Profession.CAPTAIN ? VillagerTheme.CAPTAIN_ARMOR : VillagerTheme.GUARD_ARMOR;
            return VillagerGeoModel.skinKey(job, variant);
        }
    }

    /** What the armor can be made of, only to look at here: every guard in the world wears what it was given. */
    enum Material {
        LEATHER(Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS),
        CHAINMAIL(Items.CHAINMAIL_HELMET, Items.CHAINMAIL_CHESTPLATE, Items.CHAINMAIL_LEGGINGS, Items.CHAINMAIL_BOOTS),
        IRON(Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS),
        GOLD(Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS),
        DIAMOND(Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS),
        NETHERITE(Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS);

        final Item helmet;
        final Item chestplate;
        final Item leggings;
        final Item boots;

        Material(Item helmet, Item chestplate, Item leggings, Item boots) {
            this.helmet = helmet;
            this.chestplate = chestplate;
            this.leggings = leggings;
            this.boots = boots;
        }

        String label() {
            return switch (this) {
                case LEATHER -> Tr.s("screen.dynamicvillages.mayor.theme.leather", "leather");
                case CHAINMAIL -> Tr.s("screen.dynamicvillages.mayor.theme.chainmail", "chainmail");
                case IRON -> Tr.s("screen.dynamicvillages.mayor.theme.iron", "iron");
                case GOLD -> Tr.s("screen.dynamicvillages.mayor.theme.gold", "gold");
                case DIAMOND -> Tr.s("screen.dynamicvillages.mayor.theme.diamond", "diamond");
                case NETHERITE -> Tr.s("screen.dynamicvillages.mayor.theme.netherite", "netherite");
            };
        }
    }

    /** The small villagers' turn (cards and grid), and the big one's before the player turns it: a little to the side. */
    static final float SIDE_TURN = -20F;

    /** The jobs in the order the arrows step through them. Not children: they wear the jobless skin, only smaller. */
    private static final Profession[] ORDER = {
            Profession.FARMER, Profession.LUMBERJACK, Profession.GUARD, Profession.CAPTAIN, Profession.ARCHER,
            Profession.MAGE, Profession.RANCHER, Profession.COOK, Profession.BLACKSMITH, Profession.BUTCHER,
            Profession.MINER, Profession.RELIC_HUNTER, Profession.BUILDER, Profession.BARD, Profession.CLERIC,
            Profession.DRUID, Profession.ENCHANTER, Profession.TEACHER, Profession.TRADESMAN,
            Profession.CARTOGRAPHER, Profession.NONE};

    /** Every job and skin, in arrow order. */
    static final List<Entry> ENTRIES = entries();

    /** The two armors every set has, the guards' and the captain's. */
    static final List<Entry> ARMORS = List.of(new Entry(Profession.GUARD, 0, 1, true), new Entry(Profession.CAPTAIN, 0, 1, true));

    /** A card's strip: this many villagers, jobs the set has painted first, then these, one of each job. */
    static final int STRIP_SIZE = 6;
    private static final List<Profession> STRIP_ORDER = stripOrder();

    private static List<Entry> entries() {
        List<Entry> out = new ArrayList<>();
        for (Profession job : ORDER) {
            if (!job.isOpen()) continue;
            // A captain wears the guard's skins (and its cape): one is enough to show.
            int variants = job == Profession.CAPTAIN ? 1 : VillagerGeoModel.skinVariants(job);
            for (int i = 0; i < variants; i++) out.add(new Entry(job, i, variants, false));
        }
        return List.copyOf(out);
    }

    private static List<Profession> stripOrder() {
        Set<Profession> order = new LinkedHashSet<>(List.of(Profession.FARMER, Profession.GUARD, Profession.BARD,
                Profession.MINER, Profession.LUMBERJACK, Profession.COOK));
        order.addAll(List.of(ORDER));
        order.removeIf(job -> !job.isOpen());
        return List.copyOf(order);
    }

    /**
     * Model pixels from the feet to the top of the job's highest hat (geo/base_villager.json, measured 10-22). The
     * villager's box is only 30.4 high (1.9 blocks); sized by that, every hat was cut off at the top of the frame.
     */
    private static float drawnHeightPx(Entry entry) {
        if (entry.armor()) return 40.5F;  // the Victorian captains' plume
        return switch (entry.job()) {
            case ENCHANTER -> 48F;        // the cone hat's tip
            case COOK -> 40.5F;           // the tall hat
            case GUARD, CAPTAIN -> 38.8F; // the Victorian custodian helmet's rose
            default -> 37.6F;             // the rancher's hat; other hats and heads are lower
        };
    }

    /** Ids for the villagers made here: negative, never a server entity's, so GeckoLib cannot mix one up with a real villager. */
    private static int nextId = -1_000_000;

    private final Map<Entry, NpcEntity> made = new HashMap<>();
    /** What the armor is shown in now. */
    private Material material = Material.IRON;
    @Nullable private ClientLevel madeIn;
    /** One spare villager, dressed as each entry in turn only to ask which file it would wear; never drawn. */
    @Nullable private NpcEntity probe;
    /** Set when the spare villager failed: every skin then reads as not painted, with no more tries. */
    private boolean probeFailed;
    private static final byte UNKNOWN = 0;
    private static final byte PAINTED = 1;
    private static final byte NOT_PAINTED = 2;
    /** {@link #paintedIn}'s answers by set and entry; cleared when {@link VillagerTheme#filesVersion} changes. */
    private final byte[][] painted = new byte[VillagerTheme.values().length][ENTRIES.size()];
    private int paintedVersion = Integer.MIN_VALUE;
    private final Map<VillagerTheme, List<Entry>> strips = new EnumMap<>(VillagerTheme.class);
    private int stripsVersion = Integer.MIN_VALUE;
    @Nullable private List<Entry> lookStrip;
    private int lookStripKey;
    /** Client ticks while the tab showed: the preview villagers' clock. */
    private int ticks;
    /** Set at the first error: no more previews in this window. */
    private boolean broken;

    /** False once a preview failed in this window: the tab then shows no villagers. */
    boolean working() {
        return !broken;
    }

    /** Every client tick while the tab shows. */
    void tick() {
        ticks++;
        for (NpcEntity npc : made.values()) npc.tickCount++;
    }

    /** The world the villagers are made in; a new world drops the old ones. Null without a world. */
    @Nullable
    private ClientLevel level() {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != madeIn) {
            made.clear();
            probe = null;
            probeFailed = false;
            madeIn = level;
        }
        return level;
    }

    /** This entry's villager, made the first time it is drawn; null without a world or after an error. */
    @Nullable
    private NpcEntity villager(Entry entry) {
        if (broken) return null;
        ClientLevel level = level();
        if (level == null) return null;
        NpcEntity npc = made.get(entry);
        if (npc == null) {
            npc = make(level);
            if (npc == null) return null;
            dress(npc, entry);
            made.put(entry, npc);
        }
        if (entry.armor()) {
            wear(npc, EquipmentSlot.HEAD, material.helmet);
            wear(npc, EquipmentSlot.CHEST, material.chestplate);
            wear(npc, EquipmentSlot.LEGS, material.leggings);
            wear(npc, EquipmentSlot.FEET, material.boots);
        }
        return npc;
    }

    private static void wear(NpcEntity npc, EquipmentSlot slot, Item item) {
        if (!npc.getItemBySlot(slot).is(item)) npc.setItemSlot(slot, new ItemStack(item));
    }

    Material material() {
        return material;
    }

    void showIn(Material material) {
        this.material = material;
    }

    @Nullable
    private NpcEntity make(ClientLevel level) {
        try {
            NpcEntity npc = new NpcEntity(DynamicVillages.NPC.get(), level);
            npc.setId(nextId--);
            return npc;
        } catch (RuntimeException e) {
            fail(e);
            return null;
        }
    }

    /** Its job and skin. Guards and archers pick their skin from the UUID's hash: (0, n) hashes to n. */
    private static void dress(NpcEntity npc, Entry entry) {
        npc.setUUID(new UUID(0L, entry.variant()));
        npc.setProfession(entry.job());
        npc.setPreviewSkin(entry.variant());
    }

    /**
     * Whether {@code set} has its own picture for this entry's skin; Classic has them all. Each answer is kept until
     * the next resource reload: a set's grid asks for every small villager in sight, every frame.
     */
    boolean paintedIn(Entry entry, VillagerTheme set) {
        // Every set has its armor.
        if (set == VillagerTheme.CLASSIC || entry.armor()) return true;
        if (paintedVersion != VillagerTheme.filesVersion()) {
            for (byte[] answers : painted) Arrays.fill(answers, UNKNOWN);
            paintedVersion = VillagerTheme.filesVersion();
        }
        int index = ENTRIES.indexOf(entry);
        byte known = index < 0 ? UNKNOWN : painted[set.ordinal()][index];
        if (known != UNKNOWN) return known == PAINTED;
        boolean answer = askPainted(entry, set);
        // Not kept without a world or after the spare villager failed: those answers are "no" only for now.
        if (index >= 0 && level() != null && !probeFailed) painted[set.ordinal()][index] = answer ? PAINTED : NOT_PAINTED;
        return answer;
    }

    private boolean askPainted(Entry entry, VillagerTheme set) {
        ClientLevel level = level();
        if (level == null || probeFailed) return false;
        try {
            if (probe == null) {
                // Made apart from the drawn ones, so the answers stay right after previews stopped.
                probe = new NpcEntity(DynamicVillages.NPC.get(), level);
                probe.setId(nextId--);
            }
            dress(probe, entry);
            // By the picture's folder: a set with no picture of its own hands out Classic's.
            return VillagerTheme.setOf(texture(probe, set)) == set;
        } catch (RuntimeException e) {
            probeFailed = true;
            probe = null;
            LOGGER.warn("[Theme tab] Could not tell which skins a set has painted", e);
            return false;
        }
    }

    /** The set whose picture {@code theme} shows for this skin: its own, or Classic's while it has none. */
    VillagerTheme looksLike(Entry entry, VillagerTheme theme) {
        return paintedIn(entry, theme) ? theme : VillagerTheme.CLASSIC;
    }

    /** The set this skin is drawn from instead while the set in use is in use, by the player's change; null: none. */
    @Nullable
    static VillagerTheme changeOf(Entry entry) {
        return VillagerTheme.changeOf(VillagerTheme.current(), entry.skinKey());
    }

    /**
     * The set whose picture villagers with this skin wear in the world now: the set in use and the player's changes.
     * An armor nobody picked goes with the clothes: the set those of the guard shown are from.
     */
    VillagerTheme worn(Entry entry) {
        VillagerTheme from = changeOf(entry);
        if (entry.armor()) return from != null ? from : clothesSet(entry);
        return looksLike(entry, from != null ? from : VillagerTheme.current());
    }

    /** The set the clothes under an armor here are from in the world now: asked of the villager shown itself. */
    private VillagerTheme clothesSet(Entry armor) {
        NpcEntity npc = villager(armor);
        if (npc == null) return VillagerTheme.current();
        try {
            return VillagerTheme.setOf(texture(npc));
        } catch (RuntimeException e) {
            // On 26.3 the picture is read from a render state, which can fail like a drawing can.
            fail(e);
            return VillagerTheme.current();
        }
    }

    /**
     * Whether the player gave some of those who wear this armor the clothes of another set: armor nobody picked then
     * differs between them. Captains share the guards' clothes, but not in a set with a captain's own skin.
     */
    static boolean clothesChanged(Entry armor) {
        if (armor.job() == Profession.CAPTAIN && VillagerGeoModel.ownCaptainSkin()) return false;
        for (Entry entry : ENTRIES) {
            if (entry.job() == Profession.GUARD && changeOf(entry) != null) return true;
        }
        return false;
    }

    /** The picture the villager wears in {@code set}. */
    private static Identifier texture(NpcEntity npc, VillagerTheme set) {
        VillagerTheme.drawAs(set);
        try {
            return texture(npc);
        } finally {
            VillagerTheme.drawAs(null);
        }
    }

    /** The picture the villager wears as things stand: GeckoLib 5 picks it from the villager's render state. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Identifier texture(NpcEntity npc) {
        EntityRenderer renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(npc);
        if (!(renderer instanceof GeoRenderer geo)) throw new IllegalStateException("not a GeckoLib renderer: " + renderer);
        EntityRenderState state = renderer.createRenderState(npc, 1F);
        return geo.getTextureLocation((GeoRenderState) state);
    }

    /** The villagers on a set's card: jobs it has painted first, then the others in strip order, one of each job. */
    List<Entry> strip(VillagerTheme set) {
        if (stripsVersion != VillagerTheme.filesVersion()) {
            strips.clear();
            stripsVersion = VillagerTheme.filesVersion();
        }
        List<Entry> picked = strips.get(set);
        if (picked == null) {
            picked = pickStrip(set);
            strips.put(set, picked);
        }
        return picked;
    }

    /**
     * The villagers on the "Your look" card: skins the player changed first, then the set in use's painted ones, then
     * the others, one of each job. Picked again when the set in use, the changes or the files change.
     */
    List<Entry> lookStrip() {
        int key = VillagerTheme.current().ordinal() + 31 * (VillagerTheme.changesVersion() + 31 * VillagerTheme.filesVersion());
        if (lookStrip == null || lookStripKey != key) {
            VillagerTheme inUse = VillagerTheme.current();
            lookStrip = pickStrip(entry -> changeOf(entry) != null, entry -> paintedIn(entry, inUse), entry -> true);
            lookStripKey = key;
        }
        return lookStrip;
    }

    private List<Entry> pickStrip(VillagerTheme set) {
        return pickStrip(entry -> paintedIn(entry, set), entry -> true);
    }

    /** Up to {@link #STRIP_SIZE} entries, one of each job in strip order: those {@code passes[0]} takes first, and so on. */
    @SafeVarargs
    private static List<Entry> pickStrip(Predicate<Entry>... passes) {
        List<Entry> picked = new ArrayList<>(STRIP_SIZE);
        Set<Profession> jobs = EnumSet.noneOf(Profession.class);
        for (Predicate<Entry> pass : passes) {
            for (Profession job : STRIP_ORDER) {
                if (picked.size() == STRIP_SIZE) return List.copyOf(picked);
                if (jobs.contains(job)) continue;
                for (Entry entry : ENTRIES) {
                    if (entry.job() != job || !pass.test(entry)) continue;
                    picked.add(entry);
                    jobs.add(job);
                    break;
                }
            }
        }
        return List.copyOf(picked);
    }

    /**
     * Draws the entry's villager in {@code set}, feet to hat top as tall as the box allows, clipped to the box:
     * {@code turn} degrees round (0 faces you, more turns its face to your left), the whole villager tipped
     * {@code tilt} degrees round its middle (more shows it from above). Head and body face the same way, eyes ahead.
     * For an armor, {@code set} is the armor's set and its own guard wears it. False when nothing was drawn (no world,
     * or previews are off).
     */
    boolean drawTurned(GuiGraphicsExtractor graphics, Entry entry, VillagerTheme set, int x1, int y1, int x2, int y2,
                       float turn, float tilt) {
        return draw(graphics, entry, set, set, x1, y1, x2, y2, turn, tilt);
    }

    /**
     * The same as villagers in the world look now. An armor's guard or captain is drawn with nothing forced, so its
     * clothes and the armor over them are found just as in the world.
     */
    boolean drawWorn(GuiGraphicsExtractor graphics, Entry entry, int x1, int y1, int x2, int y2, float turn, float tilt) {
        VillagerTheme worn = entry.armor() ? null : worn(entry);
        return draw(graphics, entry, worn, worn, x1, y1, x2, y2, turn, tilt);
    }

    private boolean draw(GuiGraphicsExtractor graphics, Entry entry, @Nullable VillagerTheme set, @Nullable VillagerTheme armor,
                         int x1, int y1, int x2, int y2, float turn, float tilt) {
        NpcEntity npc = villager(entry);
        if (npc == null) return false;
        // A pixel of air over the highest hat, and a little room for the tilt.
        float drawn = (drawnHeightPx(entry) + 1F) / 16F;
        int scale = Math.max(1, (int) ((y2 - y1) * 0.92F / drawn));
        // Vanilla puts the middle of the villager's box in the middle; this lifts it so feet to hat top is centred.
        float yOffset = (drawn - npc.getBbHeight()) / 2F;
        // Vanilla passes a whole tick: the frame's part of a tick goes in the villager's own clock instead
        // (true: still moving while /tick freeze holds the world).
        npc.setPreviewClock(ticks + ViewBlocks.partialTick() - 1F);
        // 26.3 draws the GUI after this pass (a 3D picture per villager, GuiScene): the villager is read into its
        // render state now and handed in, both wearing the clothes and the armor this drawing forces.
        EntityRenderState state;
        VillagerTheme.drawAs(set, armor);
        try {
            state = extractTurned(npc, turn);
        } catch (RuntimeException e) {
            fail(e);
            return false;
        } finally {
            VillagerTheme.drawAs(null);
        }
        graphics.enableScissor(x1, y1, x2, y2);
        GuiScene.draw(graphics, x1, y1, x2, y2, new Turned(this, state, set, armor, (x1 + x2) / 2F, (y1 + y2) / 2F,
                scale, yOffset, tilt, npc.getBbHeight(), npc.getScale()));
        graphics.disableScissor();
        return true;
    }

    /**
     * The villager's render state with body, head and eyes all facing {@code turn} (NeoForge's
     * {@code renderEntityInInventoryFollowsAngle} with the player's turn in place of the mouse's). The villager's own
     * angles are put back at once.
     */
    private static EntityRenderState extractTurned(NpcEntity npc, float turn) {
        float bodyRot = npc.yBodyRot;
        float yRot = npc.getYRot();
        float xRot = npc.getXRot();
        float headRotO = npc.yHeadRotO;
        float headRot = npc.yHeadRot;
        float bodyRotO = npc.yBodyRotO;
        float yRotO = npc.yRotO;
        float xRotO = npc.xRotO;
        float facing = 180F + turn;
        npc.yBodyRot = facing;
        npc.yBodyRotO = facing;
        npc.setYRot(facing);
        npc.yRotO = facing;
        npc.setXRot(0F);
        npc.xRotO = 0F;
        npc.yHeadRot = facing;
        npc.yHeadRotO = facing;
        try {
            EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
            // GeckoLib 5 takes the clip's time from the age in the render state (age in ticks + this part of a tick);
            // 1.21.1 gave it through getTick. The frame's own part keeps the clip smooth; a whole tick, as vanilla's
            // window drawing passes, would move it 20 times a second. Last tick's angles are set too, so the part of a
            // tick turns nothing.
            // PORT-CHECK: look at the Theme tab: the villager moves smoothly and faces the way the player turned him.
            EntityRenderState state = dispatcher.extractEntity(npc, ViewBlocks.partialTick());
            state.shadowPieces.clear();
            state.nameTag = null;
            state.outlineColor = 0;
            state.lightCoords = LightCoordsUtil.FULL_BRIGHT;
            return state;
        } finally {
            npc.yBodyRot = bodyRot;
            npc.yBodyRotO = bodyRotO;
            npc.setYRot(yRot);
            npc.yRotO = yRotO;
            npc.setXRot(xRot);
            npc.xRotO = xRotO;
            npc.yHeadRotO = headRotO;
            npc.yHeadRot = headRot;
        }
    }

    /**
     * One turned villager as a 3D picture: vanilla's inventory entity drawing (scale, flip, light, camera turn), with
     * the tip going round the villager's middle rather than its feet, so it stays in the middle of the box. It has its
     * own depth now, so a villager tipped back no longer sinks behind the window.
     */
    private record Turned(VillagerPreview owner, EntityRenderState state, @Nullable VillagerTheme set,
                          @Nullable VillagerTheme armor, float centerX, float centerY,
                          int scale, float yOffset, float tilt, float height, float entityScale)
            implements GuiScene.Painter {
        @Override
        public void submit(GuiScene.Frame frame) {
            // Vanilla tips the villager back for a mouse above it, so "seen from above" is the other way round.
            float tip = -tilt * Mth.DEG_TO_RAD;
            Quaternionf tipped = new Quaternionf().rotateX(tip);
            Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI).mul(tipped);
            // Vanilla puts the feet this far under the box's middle; turned with the tip, it keeps the villager's middle there.
            float lift = height / 2F + yOffset * entityScale;
            float size = scale / entityScale;
            PoseStack pose = frame.pose;
            pose.pushPose();
            pose.translate(centerX, centerY, 50F);
            pose.scale(size, size, -size);
            pose.translate(0F, lift * Mth.cos(tip), -lift * Mth.sin(tip));
            pose.rotate(rotation);
            frame.entityLights();
            CameraRenderState camera = new CameraRenderState();
            camera.orientation = tipped.conjugate(new Quaternionf()).rotateY((float) Math.PI);
            VillagerTheme.drawAs(set, armor);
            try {
                Minecraft.getInstance().getEntityRenderDispatcher().submit(state, camera, 0, 0, 0, pose, frame.collector);
            } catch (RuntimeException e) {
                owner.fail(e);
            } finally {
                VillagerTheme.drawAs(null);
                pose.popPose();
            }
        }
    }

    private void fail(RuntimeException e) {
        broken = true;
        made.clear();
        LOGGER.warn("[Theme tab] A preview villager could not be made or drawn; previews are off in this window", e);
    }
}
