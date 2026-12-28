package com.alex.test.village.golem;

/**
 * What a village still needs before a statue in it can wake.
 *
 * @param full its Sculptors look after as many golems as they can already
 */
// No Minecraft types, so it can be tested.
public record GolemRuleSteps(boolean sculptor, boolean workshop, boolean caster, boolean full) {

    /** The step to name when there is room for one line only. */
    public enum Next { WORKSHOP, SCULPTOR, CASTER, SKILL, NOTHING }

    /** The workshop first: a Sculptor can only be hired once there is one. */
    public Next next() {
        return !workshop ? Next.WORKSHOP : !sculptor ? Next.SCULPTOR : !caster ? Next.CASTER : full ? Next.SKILL : Next.NOTHING;
    }
}
