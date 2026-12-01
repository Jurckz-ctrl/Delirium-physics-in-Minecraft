package dev.ragdoll.forge.body;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleBinaryOperator;

/** Nearby corpse geometry for swing clearance. The terrain probe still chooses the landing surface. */
final class CorpseSteps {
    private static final double MAX_RISE = 0.63;
    private static final double MAX_CORPSE_SPEED = 0.65;

    record Probe(List<AABB> parts, boolean blocked) implements DoubleBinaryOperator {
        @Override
        public double applyAsDouble(double x, double z) {
            double height = Double.NEGATIVE_INFINITY;
            for (AABB box : parts) {
                if (box.minX <= x && x <= box.maxX && box.minZ <= z && z <= box.maxZ) {
                    height = Math.max(height, box.maxY);
                }
            }
            return height;
        }
    }

    private record Snapshot(List<AABB> parts, boolean settled) {}

    private final ServerLevel level;
    private final boolean hasCorpses;
    private final Map<RagdollEntity, Snapshot> snapshots = new IdentityHashMap<>();

    CorpseSteps(ServerLevel level, boolean hasCorpses) {
        this.level = level;
        this.hasCorpses = hasCorpses;
    }

    Probe ahead(Vec3 feet, Vec3 direction, double scale) {
        if (!hasCorpses) return null;
        Vec3 end = feet.add(direction.scale(0.86 * scale));
        AABB lane = new AABB(feet.add(0, -0.06, 0), end.add(0, MAX_RISE * scale + 0.10, 0))
                .inflate(0.23 * scale, 0, 0.23 * scale);
        List<AABB> parts = new ArrayList<>();
        boolean blocked = false;
        int corpses = 0;
        for (RagdollEntity corpse : level.getEntities(RagdollForge.RAGDOLL.get(), lane,
                r -> r.isAlive() && r.isCorpse() && r.physicsBody() != null)) {
            Snapshot snapshot = snapshots.computeIfAbsent(corpse, CorpseSteps::snapshot);
            boolean inLane = false;
            for (AABB part : snapshot.parts()) {
                if (!lane.intersects(part) || part.maxY <= feet.y + 0.06 * scale) continue;
                inLane = true;
                if (part.maxY > feet.y + MAX_RISE * scale) blocked = true;
                parts.add(part);
            }
            if (inLane) {
                corpses++;
                if (!snapshot.settled()) blocked = true;
            }
        }
        return parts.isEmpty() ? null : new Probe(parts, blocked || corpses > 1);
    }

    private static Snapshot snapshot(RagdollEntity corpse) {
        var body = corpse.physicsBody();
        double[] pose = body.renderState();
        List<AABB> boxes = new ArrayList<>(Skeleton.PARTS);
        for (int part = 0; part < Skeleton.PARTS; part++) {
            boxes.add(BodyIO.partBounds(pose, body.size(), part).inflate(0.03, 0, 0.03));
        }
        return new Snapshot(boxes, body.movingSlowly(MAX_CORPSE_SPEED));
    }
}
