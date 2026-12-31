package com.alex.test.network;

import com.alex.test.DynamicVillages;
import com.alex.test.village.golem.GolemRuleSteps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server to one player, the first time a golem of theirs stays blocks: the window that says what it needs.
 *
 * @param inWorkshop built on a workshop's floor: a statue now; anywhere else only blocks
 * @param invite the Mayor does not sell a Golem Workshop there yet: it comes with Magda on the Village Board
 */
public record GolemRulePayload(Component village, GolemRuleSteps steps, boolean inWorkshop, boolean invite) implements CustomPacketPayload {

    public static final Type<GolemRulePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "golem_rule"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GolemRulePayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, p.village);
                buf.writeBoolean(p.steps.sculptor());
                buf.writeBoolean(p.steps.workshop());
                buf.writeBoolean(p.steps.caster());
                buf.writeBoolean(p.steps.full());
                buf.writeBoolean(p.inWorkshop);
                buf.writeBoolean(p.invite);
            },
            buf -> new GolemRulePayload(ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf),
                    new GolemRuleSteps(buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean()), buf.readBoolean(), buf.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
