package com.alex.test.village.golem.workshop;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import javax.annotation.Nullable;

/**
 * One finished golem workshop.
 *
 * @param frame       the item frame that holds the token
 * @param plinth      the middle of the clear 3x3 floor golems are made and mended on: the air just above the floor
 * @param front       the way a golem on the plinth faces, away from the token's wall
 * @param stonecutter the workshop's stonecutter
 * @param anvil       an anvil in the workshop, or null
 */
public record GolemWorkshop(BlockPos frame, BlockPos plinth, Direction front, BlockPos stonecutter, @Nullable BlockPos anvil) {}
