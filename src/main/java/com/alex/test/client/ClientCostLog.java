package com.alex.test.client;

/**
 * The client half of the cost log (1.21.11 port: off).
 *
 * <p>On 1.21.1 {@code /villagerfps log} timed each step of GeckoLib 4.8.4's villager drawing and wrote
 * {@code [ClientCost]} lines. GeckoLib 5 draws in other steps, so the timing was not ported; the calls left in the
 * limb code cost nothing.
 */
final class ClientCostLog {

    /** The parts the limb code still marks. */
    enum Part { LIMB_SETUP }

    private ClientCostLog() {}

    /** 0: not timing. */
    static long partStart() {
        return 0L;
    }

    static void partEnd(Part part, long start) {
    }
}
