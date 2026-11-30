package dev.ragdoll.entity;

import dev.ragdoll.physics.BipedSize;
import org.joml.Quaternionf;

/** Interpolated world transforms and proportions of a biped's render parts. */
public interface PoseSource {
    /** tOut = world translation, qOut = world rotation of part (L space -> world). */
    void lerpPart(int part, float tickDelta, double[] tOut, Quaternionf qOut);

    default BipedSize size() { return BipedSize.ADULT; }

    static PoseSource sized(PoseSource pose, BipedSize size) {
        if (pose.size() == size) return pose;
        return new PoseSource() {
            @Override public BipedSize size() { return size; }

            @Override public void lerpPart(int part, float delta, double[] t, Quaternionf q) {
                pose.lerpPart(part, delta, t, q);
            }
        };
    }
}
