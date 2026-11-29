package dev.ragdoll.entity;

import org.joml.Quaternionf;

/** Anything that can provide interpolated world transforms for the 6 body parts. */
public interface PoseSource {
    /** tOut = world translation, qOut = world rotation of part (L space -> world). */
    void lerpPart(int part, float tickDelta, double[] tOut, Quaternionf qOut);
}
