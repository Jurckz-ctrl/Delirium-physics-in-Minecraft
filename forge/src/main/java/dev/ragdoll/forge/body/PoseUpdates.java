package dev.ragdoll.forge.body;

import dev.ragdoll.forge.net.Net;

/** Equality at the network precision, including the combat state delivered with the pose. */
final class PoseUpdates {
    private PoseUpdates() {}

    static boolean identical(Net.State previous, double[] current, boolean combatAllowed, int shotAge) {
        if (previous == null || previous.combatAllowed() != combatAllowed || previous.shotAge() != shotAge) return false;
        double[] state = previous.state();
        if (state.length != current.length) return false;
        for (int i = 0; i < current.length; i++) {
            if (i % 7 < 3) {
                if (Double.doubleToLongBits(state[i]) != Double.doubleToLongBits(current[i])) return false;
            } else if (Float.floatToIntBits((float) state[i]) != Float.floatToIntBits((float) current[i])) {
                return false;
            }
        }
        return true;
    }
}
