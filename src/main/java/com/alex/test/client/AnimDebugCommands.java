package com.alex.test.client;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import org.slf4j.Logger;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.manager.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;

import javax.annotation.Nullable;
import java.util.Locale;

/**
 * {@code /animdebug}: what each animation channel of the nearest villager is
 * doing, for the "stiff limbs after pressing Escape" report (10-08). Run it
 * once before pausing and once after.
 *
 * <p>Per channel it shows the clip our code last asked for ("asked") next to
 * the clip GeckoLib is really playing ("playing"). When those differ on a
 * running channel the switch got stuck half done, which is the suspect. The
 * last line counts how many villagers within 32 blocks have such a channel.
 * Everything also goes to the log. Client side, read only.
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class AnimDebugCommands {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final double RANGE = 32;

    private AnimDebugCommands() {}

    @SubscribeEvent
    public static void registerCommands(RegisterClientCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("animdebug")
                .executes(ctx -> report(ctx.getSource()));
        event.getDispatcher().register(root);
    }

    private static int report(CommandSourceStack source) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null) return 0;

        Entity nearest = null;
        double nearestDist = Double.MAX_VALUE;
        int villagers = 0;
        int stuckVillagers = 0;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof GeoEntity)) continue;
            double dist = entity.distanceToSqr(player);
            if (dist > RANGE * RANGE) continue;
            villagers++;
            if (countStuck(entity, null) > 0) stuckVillagers++;
            if (dist < nearestDist) {
                nearestDist = dist;
                nearest = entity;
            }
        }
        if (nearest == null) {
            source.sendSystemMessage(Component.literal("No villager within 32 blocks.").withStyle(ChatFormatting.GRAY));
            return 0;
        }

        StringBuilder text = new StringBuilder();
        AnimatableManager<?> manager = manager(nearest);
        text.append(String.format(Locale.ROOT, "%s (id %d) tick %d, paused %s",
                nearest.getName().getString(), nearest.getId(), nearest.tickCount, mc.isPaused()));
        countStuck(nearest, text);
        text.append(String.format(Locale.ROOT, "\nNearby: %d of %d villagers have a stuck channel",
                stuckVillagers, villagers));

        LOGGER.info("[animdebug] {}", text);
        source.sendSystemMessage(Component.literal(text.toString()));
        return 1;
    }

    /** GeckoLib 4's state names for a track (every villager track is a FastController). */
    private static com.alex.test.animation.FastController.State stateOf(AnimationController<?> controller) {
        if (controller instanceof com.alex.test.animation.FastController<?> fast) return fast.getAnimationState();
        return controller.getPlayState() == software.bernie.geckolib.animation.object.PlayState.STOP
                ? com.alex.test.animation.FastController.State.STOPPED : com.alex.test.animation.FastController.State.RUNNING;
    }

    /** Stuck channels on this entity; with {@code out}, one line per channel is added to it. */
    private static int countStuck(Entity entity, @Nullable StringBuilder out) {
        int stuck = 0;
        for (AnimationController<?> controller : manager(entity).getAnimationControllers().values()) {
            RawAnimation asked = controller.getCurrentRawAnimation();
            software.bernie.geckolib.animation.state.AnimationPoint playing = controller.getCurrentAnimationPoint();
            String playingName = playing == null ? null : playing.animation().name();
            com.alex.test.animation.FastController.State state = stateOf(controller);
            boolean mismatch = state != com.alex.test.animation.FastController.State.STOPPED
                    && asked != null && playingName != null && !asks(asked, playingName);
            if (mismatch) stuck++;
            if (out == null) continue;
            if (state == com.alex.test.animation.FastController.State.STOPPED && !mismatch) {
                out.append("\n ").append(controller.getName()).append(": stopped");
                continue;
            }
            out.append(String.format(Locale.ROOT, "\n %s%s: %s, asked %s, playing %s, clip time %.2f s, timeline %.2f s",
                    mismatch ? "STUCK " : "", controller.getName(), state,
                    names(asked), playingName, controller.getCurrentAnimationTime(), controller.getCurrentTimelineTime()));
        }
        return stuck;
    }

    private static AnimatableManager<?> manager(Entity entity) {
        return ((GeoEntity) entity).getAnimatableInstanceCache().getManagerForId(entity.getId());
    }

    private static boolean asks(RawAnimation raw, String name) {
        for (RawAnimation.Stage stage : raw.getAnimationStages()) {
            if (stage.animationName().equals(name)) return true;
        }
        return false;
    }

    private static String names(@Nullable RawAnimation raw) {
        if (raw == null) return "nothing";
        StringBuilder names = new StringBuilder();
        for (RawAnimation.Stage stage : raw.getAnimationStages()) {
            if (!names.isEmpty()) names.append('+');
            names.append(stage.animationName());
        }
        return names.toString();
    }
}
