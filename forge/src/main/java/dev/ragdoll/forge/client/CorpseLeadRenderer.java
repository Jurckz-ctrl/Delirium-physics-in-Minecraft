package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ragdoll.forge.body.CorpseLead;
import dev.ragdoll.forge.entity.RagdollEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Two crossed ribbon strips, anchored on the same local surface point as the server rope. */
final class CorpseLeadRenderer {
    private CorpseLeadRenderer() {}

    static void draw(RagdollEntity corpse, float delta, PoseStack poses, MultiBufferSource buffers, int light) {
        for (var data : CorpseLead.entries(corpse.leadData())) drawRope(corpse, data, delta, poses, buffers, light);
    }

    private static void drawRope(RagdollEntity corpse, net.minecraft.nbt.CompoundTag data, float delta,
            PoseStack poses, MultiBufferSource buffers, int light) {
        if (data.isEmpty()) return;
        Vec3 target = CorpseLead.target(corpse, data, delta);
        if (target == null) return;
        int part = data.getInt("Part");
        double[] position = new double[3];
        Quaternionf rotation = new Quaternionf();
        corpse.lerpPart(part, delta, position, rotation);
        Vector3f local = new Vector3f((float)data.getDouble("Local0"), (float)data.getDouble("Local1"),
                (float)data.getDouble("Local2")).mul((float)corpse.size().part(part)).rotate(rotation);
        Vec3 start = new Vec3(position[0] + local.x, position[1] + local.y, position[2] + local.z);
        Vec3 origin = new Vec3(Mth.lerp(delta, corpse.xOld, corpse.getX()),
                Mth.lerp(delta, corpse.yOld, corpse.getY()), Mth.lerp(delta, corpse.zOld, corpse.getZ()));
        Vec3 line = target.subtract(start);
        Vec3 side = new Vec3(-line.z, 0, line.x).normalize().scale(.0125);
        if (side.lengthSqr() < 1e-8) side = new Vec3(.0125, 0, 0);
        double sag = Math.min(.6, Math.max(0, CorpseLead.length(data, corpse.level().getGameTime()+delta) - line.length()) * .5);
        var consumer = buffers.getBuffer(RenderType.leash());
        Vec3 cross = line.normalize().cross(side).normalize().scale(.0125);
        if (cross.lengthSqr() < 1e-8) cross = new Vec3(0, 0, .0125);
        // Separate the crossed ribbons in the triangle strip with two repeated vertices.
        vertex(consumer, poses, start.add(side).subtract(origin), .7f, light);
        for (int strip = 0; strip < 2; strip++) {
            Vec3 width = strip == 0 ? side : cross;
            for (int step = 0; step <= 24; step++) {
                double t = strip == 0 ? step / 24.0 : 1 - step / 24.0;
                Vec3 point = start.add(line.scale(t)).add(0, -sag * 4 * t * (1-t), 0).subtract(origin);
                float shade = ((step + strip) % 2 == 0) ? .7f : 1;
                if (strip == 1 && step == 0) {
                    vertex(consumer, poses, point.subtract(side), .7f, light);
                    vertex(consumer, poses, point.add(width), shade, light);
                }
                vertex(consumer, poses, point.add(width), shade, light);
                vertex(consumer, poses, point.subtract(width), shade, light);
            }
        }
        vertex(consumer, poses, start.subtract(cross).subtract(origin), 1, light);
    }

    private static void vertex(VertexConsumer consumer, PoseStack poses, Vec3 p, float shade, int light) {
        consumer.vertex(poses.last().pose(), (float)p.x, (float)p.y, (float)p.z)
                .color(.5f * shade, .4f * shade, .3f * shade, 1).uv2(light).endVertex();
    }
}
