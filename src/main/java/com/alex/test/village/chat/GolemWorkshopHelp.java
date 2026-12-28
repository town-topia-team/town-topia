package com.alex.test.village.chat;

import com.alex.test.Tr;
import com.alex.test.village.building.GolemWorkshopBuilding;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The Golem Workshop's part of {@link PlacementHelp}: what is missing, where, and how to put it right. Its room
 * messages say "make a yard instead" where the Archery Range's speak of a fence and a gate.
 */
final class GolemWorkshopHelp {

    private GolemWorkshopHelp() {}

    /** The plain words for a failure, or null for one that is not about the workshop itself. */
    static PlacementHelp.Problem problem(RegistrationFailure reason, BlockPos at, int count, int required) {
        String where = at.getX() + ", " + at.getY() + ", " + at.getZ();
        return switch (reason) {
            case GOLEM_TOKEN_FLAT -> new PlacementHelp.Problem(
                    Tr.c("chat.dynamicvillages.placement.golem_token_flat", "the token lies flat, so it points at no yard"),
                    Tr.c("chat.dynamicvillages.placement.golem_token_flat.fix", "Hang it on the side of a wall or a post. The 7 by 7 blocks in front of it are the yard."));
            case GOLEM_YARD_TOO_FEW -> new PlacementHelp.Problem(
                    Tr.c("chat.dynamicvillages.placement.golem_yard_small", "there is too little open ground in front of the token"),
                    Tr.c("chat.dynamicvillages.placement.golem_yard_small.fix", "The yard is the 7 by 7 square in front of the token. Villagers can walk on %1$s blocks of it now, and it needs %2$s. Clear and level the ground, open a way in, or hang the token on another side.", count, required));
            case GOLEM_YARD_UNREACHABLE -> new PlacementHelp.Problem(
                    Tr.c("chat.dynamicvillages.placement.golem_yard_unreachable", "villagers can't get to the yard"),
                    Tr.c("chat.dynamicvillages.placement.golem_yard_unreachable.fix", "Make a path from the village to the ground in front of the token."));
            case GOLEM_NO_PLINTH -> new PlacementHelp.Problem(
                    Tr.c("chat.dynamicvillages.placement.golem_no_plinth", "there is no flat 3 by 3 floor to make golems on"),
                    Tr.c("chat.dynamicvillages.placement.golem_no_plinth.fix", "Leave a flat floor of 3 by 3 whole blocks free (no slabs, stairs or carpet), with 4 blocks of air above it."));
            case GOLEM_PLINTH_BLOCKED -> new PlacementHelp.Problem(
                    Tr.c("chat.dynamicvillages.placement.golem_plinth_blocked", "something is in the way where golems are made"),
                    Tr.c("chat.dynamicvillages.placement.golem_plinth_blocked.fix", "Take away the block at %s (red sparkles). The 3 by 3 floor needs 4 blocks of air above it. If it is the roof, build the roof higher.", where));
            case GOLEM_PLINTH_HOLE -> new PlacementHelp.Problem(
                    Tr.c("chat.dynamicvillages.placement.golem_plinth_hole", "the 3 by 3 floor where golems are made has a hole"),
                    Tr.c("chat.dynamicvillages.placement.golem_plinth_hole.fix", "Put a whole block back at %s (red sparkles).", where));
            case GOLEM_NO_STONECUTTER -> new PlacementHelp.Problem(
                    Tr.c("chat.dynamicvillages.placement.golem_no_stonecutter", "it has no stonecutter"),
                    Tr.c("chat.dynamicvillages.placement.golem_no_stonecutter.fix", "Put a stonecutter inside, next to the 3 by 3 floor (green sparkles) but not on it."));
            case GOLEM_STONECUTTER_BOXED_IN -> new PlacementHelp.Problem(
                    Tr.c("chat.dynamicvillages.placement.golem_stonecutter_boxed", "villagers can't stand next to the stonecutter"),
                    Tr.c("chat.dynamicvillages.placement.golem_stonecutter_boxed.fix", "Leave a free block of floor beside the stonecutter at %s, at the same height.", where));
            case GOLEM_SHARED -> new PlacementHelp.Problem(
                    Tr.c("chat.dynamicvillages.placement.golem_shared", "another Golem Workshop already uses this floor"),
                    Tr.c("chat.dynamicvillages.placement.golem_shared.fix", "The other token is at %s. Give each workshop its own 3 by 3 floor.", where));
            case ROOM_NO_CEILING -> new PlacementHelp.Problem(
                    Tr.c("chat.dynamicvillages.placement.golem_no_roof", "the room behind the door has no roof"),
                    Tr.c("chat.dynamicvillages.placement.golem_no_roof.fix", "Close the roof. Or make a yard: hang the token on a wall or post in front of open ground and put the stonecutter there."));
            case ROOM_OPEN_TO_OUTSIDE -> new PlacementHelp.Problem(
                    Tr.c("chat.dynamicvillages.placement.room_hole", "the room has a hole in its walls or roof"),
                    Tr.c("chat.dynamicvillages.placement.golem_room_hole.fix", "Close the hole. Or make a yard: hang the token on a wall or post in front of open ground and put the stonecutter there."));
            case ROOM_TOO_LARGE -> new PlacementHelp.Problem(
                    Tr.c("chat.dynamicvillages.placement.room_too_large", "the room is too big"),
                    Tr.c("chat.dynamicvillages.placement.golem_room_large.fix", "Make it smaller, or make a yard: hang the token on a wall or post in front of open ground."));
            case ROOM_NOT_ASSIGNED -> new PlacementHelp.Problem(
                    Tr.c("chat.dynamicvillages.placement.room_taken", "another building's door already uses this room"),
                    Tr.c("chat.dynamicvillages.placement.golem_room_taken.fix", "Give the workshop its own room and its own door, or make a yard outside."));
            default -> null;
        };
    }

    static Component recipe() {
        return Tr.c("chat.dynamicvillages.placement.recipe.golem_workshop",
                "How to build a Golem Workshop:\n1. Hang the token in an item frame on a wall or post. The %1$s by %1$s blocks in front of it are the yard.\n"
                        + "2. Leave a flat 3 by 3 floor free there, with 4 blocks of air above it.\n"
                        + "3. Put a stonecutter beside that floor.\n"
                        + "Indoors works too: a room at least 4 blocks high, with the token next to its door.",
                GolemWorkshopBuilding.YARD_SIZE).withStyle(ChatFormatting.YELLOW);
    }

    /** A ready workshop: where golems are made, the anvil, and who is missing. */
    static List<Component> ready(GolemWorkshopBuilding workshop, boolean noSculptor) {
        List<Component> lines = new ArrayList<>();
        lines.add((workshop.isYard()
                ? Tr.c("chat.dynamicvillages.building.golem_workshop.yard", "[Village] Your golem yard is ready!")
                : Tr.c("chat.dynamicvillages.building.golem_workshop.hall", "[Village] Your golem hall is ready!"))
                .withStyle(ChatFormatting.GREEN));
        lines.add(Tr.c("chat.dynamicvillages.building.golem_workshop.plinth",
                "Golems are made on the green sparkles. Keep that 3 by 3 floor and the 4 blocks above it free.")
                .withStyle(ChatFormatting.GRAY));
        lines.add(anvil(workshop));
        if (noSculptor) {
            lines.add(Tr.c("chat.dynamicvillages.building.golem_workshop.no_sculptor",
                    "Nobody works here yet. You need a Golem Sculptor: buy a Golem Sculptor token from the Mayor.")
                    .withStyle(ChatFormatting.GOLD));
        }
        lines.add(Tr.c("chat.dynamicvillages.building.golem_workshop.window",
                "Right click the token to see your golems.").withStyle(ChatFormatting.GRAY));
        return lines;
    }

    static Component anvil(GolemWorkshopBuilding workshop) {
        return (workshop.anvil() != null
                ? Tr.c("chat.dynamicvillages.building.golem_workshop.anvil", "It has an anvil, so hurt golems are mended faster.")
                : Tr.c("chat.dynamicvillages.building.golem_workshop.no_anvil", "Tip: with an anvil inside, hurt golems are mended faster."))
                .withStyle(ChatFormatting.GRAY);
    }
}
