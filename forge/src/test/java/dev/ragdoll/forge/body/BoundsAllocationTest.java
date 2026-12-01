package dev.ragdoll.forge.body;

import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.pose.M;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BoundsAllocationTest {
    @Test
    void optimizedBoundsMatchEveryTransformedCornerIncludingDistantPositions() {
        Random random = new Random(9271);
        for (int trial = 0; trial < 200; trial++) {
            double[] state = new double[Skeleton.PARTS * 7];
            for (int part = 0; part < Skeleton.PARTS; part++) {
                int offset = part * 7;
                state[offset] = (trial % 2 == 0 ? 1e7 : 0) + random.nextDouble() * 4;
                state[offset + 1] = random.nextDouble() * 100;
                state[offset + 2] = -state[offset];
                double[] rotation = M.qNorm(new double[]{random.nextDouble() - .5, random.nextDouble() - .5,
                        random.nextDouble() - .5, random.nextDouble() - .5});
                System.arraycopy(rotation, 0, state, offset + 3, 4);
            }
            for (BipedSize size : BipedSize.values()) {
                assertEquals(referenceBounds(state, size, 0, Skeleton.PARTS), BodyIO.bounds(state, size));
                for (int part = 0; part < Skeleton.PARTS; part++) {
                    assertEquals(referenceBounds(state, size, part, part + 1), BodyIO.partBounds(state, size, part));
                }
            }
        }
    }

    private static AABB referenceBounds(double[] state, BipedSize size, int start, int end) {
        double[] min = {1e18, 1e18, 1e18}, max = {-1e18, -1e18, -1e18};
        for (int part = start; part < end; part++) {
            int offset = part * 7;
            double[] q = {state[offset + 3], state[offset + 4], state[offset + 5], state[offset + 6]};
            double[] u = {q[0], q[1], q[2]};
            for (double[] bind : Skeleton.BIND[part]) {
                double[] corner = M.mul(bind, size.part(part));
                double[] t = M.mul(M.cross(u, corner), 2);
                double[] rotated = M.add(M.add(corner, M.mul(t, q[3])), M.cross(u, t));
                for (int axis = 0; axis < 3; axis++) {
                    double world = state[offset + axis] + rotated[axis];
                    min[axis] = Math.min(min[axis], world);
                    max[axis] = Math.max(max[axis], world);
                }
            }
        }
        return new AABB(min[0], min[1], min[2], max[0], max[1], max[2]);
    }
}
