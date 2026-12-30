package dev.ragdoll.forge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ragdoll.entity.PoseSource;
import dev.ragdoll.forge.BloodOptions;
import dev.ragdoll.forge.body.BloodMarks;
import dev.ragdoll.forge.body.HostTypes;
import dev.ragdoll.forge.body.ImpactMaterial;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

public final class BodyBlood {
    private static final ResourceLocation BLOOD_TEXTURE = new ResourceLocation("activeragdoll", "textures/effect/blood.png");
    private static final ResourceLocation WHITE_TEXTURE = new ResourceLocation("minecraft", "textures/misc/white.png");
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };
    private static final Map<Integer, ListTag> MARKS = new HashMap<>();
    private static final int MAX_FLOWS = 4096;
    private static final Map<Long, PixelBlood.Flow> FLOWS = new LinkedHashMap<>(64, .75f, true);

    private BodyBlood() {}

    public static void receive(int id, CompoundTag tag) {
        if (tag == null) return;
        ListTag list = tag.getList("Marks", Tag.TAG_COMPOUND).copy();
        while (list.size() > BloodMarks.MAX) list.remove(list.size() - 1);
        MARKS.put(id, list);
    }

    public static void remove(int id) { MARKS.remove(id); }
    public static void clear() { MARKS.clear(); FLOWS.clear(); }

    public static void draw(PoseSource pose, Entity entity, float delta, PoseStack matrices, MultiBufferSource buffers, int light) {
        if (entity.isInvisible()) return;
        ListTag marks = new ListTag();
        var skin = MARKS.get(entity.getId());
        if (skin != null && BloodOptions.BODY_BLOOD.get()) marks.addAll(skin);
        boolean armorBlood = BloodOptions.ARMOR_BLOOD.get();
        if (armorBlood) {
            for (EquipmentSlot slot : ARMOR_SLOTS) {
                var stack = BloodMarks.equipment(entity, slot);
                if (stack.getItem() instanceof ArmorItem armor && armor.getEquipmentSlot() == slot && stack.hasTag()) {
                    marks.addAll(stack.getTag().getList(BloodMarks.KEY, Tag.TAG_COMPOUND));
                }
            }
        }
        if (marks.isEmpty()) return;

        boolean skeleton = ImpactMaterial.skeletonModel(entity);
        boolean boneMode = ImpactMaterial.of(entity).isBone();
        boolean piglin = HostTypes.piglinModel(entity);
        boolean illager = HostTypes.illagerModel(HostTypes.appearanceType(entity));
        boolean pixelStyle = BloodOptions.STYLE.get() == BloodOptions.Style.PIXEL;
        boolean showWounds = BloodOptions.WOUNDS.get();
        boolean leggings = armorBlood && wearsArmor(entity, EquipmentSlot.LEGS);
        boolean boots = armorBlood && wearsArmor(entity, EquipmentSlot.FEET);
        int severed = ClientBodies.severed(entity.getId());
        long now = entity.level().getGameTime();
        Vec3 origin = new Vec3(Mth.lerp(delta, entity.xOld, entity.getX()), Mth.lerp(delta, entity.yOld, entity.getY()),
                Mth.lerp(delta, entity.zOld, entity.getZ()));
        PoseSource sampled = PoseSource.sized((part, ignored, p, q) -> pose.lerpPart(part, delta, p, q), pose.size());
        for (int i = 0; i < marks.size(); i++) {
            CompoundTag mark = marks.getCompound(i);
            int part = mark.getInt("Part");
            if (part < 0 || part >= Skeleton.PARTS) continue;
            if (boneMode && mark.getBoolean("Runoff")) continue;
            String kind = mark.getString("Kind");
            boolean wound = kind.equals("gun") || kind.equals("arrow") || kind.equals("slash");
            long age = Math.max(0, now - mark.getLong("Born"));
            float woundOpacity = wound && showWounds ? (mark.getBoolean("Dried") ? .65f : 1) : 0;
            Surface surface = Surface.at(sampled, origin, matrices.last(), light, mark, part, skeleton, piglin, illager);
            if (surface == null) continue;
            if (boneMode || mark.getBoolean("Bone")) {
                if (showWounds) drawBoneScar(surface, buffers.getBuffer(BloodRenderLayer.layer(WHITE_TEXTURE)), mark, pixelStyle);
                continue;
            }
            Waist waist = part == Skeleton.BODY && surface.axis != 1 && !skeleton && !illager && !mark.getBoolean("Armor")
                    ? new Waist(surface, sampled, severed, leggings, boots)
                    : null;
            float fresh = mark.contains("WetUntil")
                    ? Math.max(0,1-Math.max(0,now-mark.getLong("WetUntil"))/800f)
                    : Math.max(0, 1 - age / 1200f);
            long seed = mark.getLong("Seed");
            if(mark.getBoolean("Runoff")) {
                float radius=Mth.clamp(mark.getFloat("Radius"),.3f,1.5f)*(1+1.15f*absorption(mark,age));
                drawSoakedPatch(surface,buffers,seed,radius,fresh,pixelStyle,false);
                continue;
            }
            if(mark.contains("BleedFor")) {
                // The wound keeps soaking cloth after the leading tip moves on.
                drawSoakedPatch(surface,buffers,seed,1.25f+2.15f*absorption(mark,age),fresh,pixelStyle,true);
            }
            if (mark.contains("CutX") && !mark.getBoolean("Armor")) {
                var vertices=buffers.getBuffer(BloodRenderLayer.layer(WHITE_TEXTURE));
                drawIncision(surface,vertices,mark,age,fresh,showWounds,pixelStyle);
                if (!mark.contains("BleedFor")) drawFlow(surface,waist,vertices,kind,seed,age,fresh,true);
                continue;
            }
            if (pixelStyle) {
                var vertices = buffers.getBuffer(BloodRenderLayer.layer(WHITE_TEXTURE));
                float spread = mark.getBoolean("Trauma") ? Mth.clamp(mark.getFloat("Radius") / 1.45f, .55f, 2.2f) : 1;
                drawPixels(surface, waist, vertices, kind, seed, age, fresh, woundOpacity, spread);
                if (wound && !mark.contains("BleedFor")) drawFlow(surface, waist, vertices, kind, seed, age, fresh, true);
            } else {
                float radius = Mth.clamp(mark.getFloat("Radius"), .5f, 3f) * (1 + Math.min(1, age / 100f) * .3f);
                drawDetailed(surface, waist, buffers, wound, kind, seed, radius, fresh, woundOpacity);
                if (wound && !mark.contains("BleedFor") && age >= PixelBlood.FLOW_START && PixelBlood.flowLength(seed) > 0) {
                    drawFlow(surface, waist, buffers.getBuffer(BloodRenderLayer.layer(BLOOD_TEXTURE)), kind, seed, age, fresh, false);
                }
            }
        }
    }

    /** A tapered slit or a single puncture on the contacted face. Surface clips at the joint. */
    private static void drawIncision(Surface s,VertexConsumer vertices,CompoundTag mark,long age,
                                     float fresh,boolean wound,boolean pixel) {
        double[] cut={mark.getFloat("CutX"),mark.getFloat("CutY"),mark.getFloat("CutZ")};
        double du=cut[s.u], dv=cut[s.v];
        double extent=Math.min(6,Math.hypot(du,dv));
        if (!Double.isFinite(extent)) return;
        boolean stab=extent<.1;
        double sweep=Math.min(1,(age+1)/3.0);
        int steps=stab ? 0 : (int)Math.ceil(extent*(pixel ? 2 : 4));
        double wet=Math.min(1,age/12.0)*fresh;
        for (int k=0;k<=steps;k++) {
            double t=stab ? 0 : (double)k/steps;
            double along=(t-.2)*sweep;
            double u=s.point[s.u]+du*along, v=s.point[s.v]+dv*along;
            if (pixel) { u=s.texelU(u)+.5; v=s.texelV(v)+.5; }
            double taper=stab ? 1 : .42+.58*Math.sin(Math.PI*t);
            double width=(pixel ? .5 : stab ? .48 : .29)*taper;
            double rim=width+.25+.38*wet*taper;
            s.quad(vertices,u-rim,v-rim,u+rim,v+rim,.031,.24f+.35f*fresh,.012f,.014f,.78f);
            if (wound) s.quad(vertices,u-width,v-width,u+width,v+width,.042,.105f,.004f,.009f,.98f);
        }
    }

    private static void drawBoneScar(Surface surface, VertexConsumer vertices, CompoundTag mark, boolean pixel) {
        double u = Mth.clamp(surface.point[surface.u], surface.min[surface.u] + .28, surface.max[surface.u] - .28);
        double v = Mth.clamp(surface.point[surface.v], surface.min[surface.v] + .28, surface.max[surface.v] - .28);
        double radius = Mth.clamp(mark.getFloat("Radius"), .65f, 3.2f);
        double sign = (mark.getLong("Seed") & 1) == 0 ? 1 : -1;
        for (int step = -1; step <= 1; step++) {
            double x = u + step * .46 * radius;
            double y = v + step * sign * .30 * radius;
            if (pixel) {
                x = surface.texelU(x) + .5;
                y = surface.texelV(y) + .5;
            }
            double width = pixel ? .5 : radius * (step == 0 ? .48 : .29);
            double height = pixel ? .5 : radius * (step == 0 ? .36 : .22);
            float shade = step == 0 ? .012f : .038f;
            surface.quad(vertices, x - width, y - height, x + width, y + height, .007 + (step + 1) * .004,
                    shade, shade, shade, step == 0 ? .96f : .82f);
        }
    }

    private static float absorption(CompoundTag mark,long age) {
        long fed=Math.min(age,Math.max(0,mark.getLong("WetUntil")-mark.getLong("Born")));
        return Math.min(1,fed/100f);
    }

    /** Connected irregular saturation patches with an absorbed edge and darker wet centre. */
    private static void drawSoakedPatch(Surface surface,MultiBufferSource buffers,long seed,float radius,
                                        float fresh,boolean pixelStyle,boolean source) {
        double u=surface.point[surface.u],v=surface.point[surface.v];
        var random=RandomSource.create(seed);
        if(pixelStyle) {
            u = PixelBlood.texel(u, surface.min[surface.u], surface.max[surface.u]);
            v = PixelBlood.texel(v, surface.min[surface.v], surface.max[surface.v]);
            var vertices=buffers.getBuffer(BloodRenderLayer.layer(WHITE_TEXTURE));
            int reach=(int)Math.ceil(radius);
            for(int x=-reach;x<=reach;x++)for(int y=-reach;y<=reach;y++) {
                double distance=(x*x+y*y)/(radius*radius);
                double edge=.78+random.nextDouble()*.35;
                if(distance>edge || !surface.hasTexel(u+x,v+y))continue;
                surface.pixel(vertices,u+x,v+y,.24f+.23f*fresh,distance<.35?.88f:.64f,true);
            }
            return;
        }
        var vertices=buffers.getBuffer(BloodRenderLayer.layer(BLOOD_TEXTURE));
        for(int lobe=0;lobe<(source?5:3);lobe++) {
            double x=u+(lobe==0?0:(random.nextDouble()-.5)*radius*1.25);
            double y=v+(lobe==0?0:(random.nextDouble()-.5)*radius*1.25);
            double r=radius*(lobe==0?1.22:.62+random.nextDouble()*.22);
            surface.quad(vertices,x-r,y-r,x+r,y+r,.008+lobe*.004,
                    .24f+.25f*fresh,.008f,.015f,lobe==0?.58f:.78f);
        }
        double core=radius*.55;
        surface.quad(vertices,u-core,v-core,u+core,v+core,.035,.19f+.20f*fresh,.004f,.009f,.90f);
    }

    private static boolean wearsArmor(Entity owner, EquipmentSlot slot) {
        return BloodMarks.equipment(owner, slot).getItem() instanceof ArmorItem armor && armor.getEquipmentSlot() == slot;
    }

    private static void drawPixels(Surface surface, Waist waist, VertexConsumer vertices, String kind, long seed,
                                   long age, float fresh, float woundOpacity, float spacing) {
        double centerU = PixelBlood.texel(surface.point[surface.u], surface.min[surface.u], surface.max[surface.u]);
        double centerV = PixelBlood.texel(surface.point[surface.v], surface.min[surface.v], surface.max[surface.v]);
        float stainRed = .44f + .17f * fresh;
        var spread = PixelBlood.cells(kind);
        for (PixelBlood.Cell cell : spread) {
            if (cell.delay() > age) continue;
            double u = centerU + Math.round(cell.u(seed) * spacing), v = centerV + Math.round(cell.v(seed) * spacing);
            Surface target = pixelSurface(surface, waist, u, v);
            if (target == null) continue;
            float core = target == surface && cell.core() ? woundOpacity : 0;
            float red = Mth.lerp(core, stainRed, .26f + .10f * fresh);
            float alpha = Mth.lerp(core, .70f, .93f);
            target.pixel(vertices, u, v, red, alpha, true);
        }
    }

    private static void drawFlow(Surface surface, Waist waist, VertexConsumer vertices, String kind, long seed,
                                 long age, float fresh, boolean pixelStyle) {
        if (age < PixelBlood.FLOW_START) return;
        int length = PixelBlood.flowLength(seed);
        if (length == 0) return;
        PixelBlood.Flow flow = FLOWS.computeIfAbsent(seed, key -> new PixelBlood.Flow(length));
        if (FLOWS.size() > MAX_FLOWS) FLOWS.remove(FLOWS.keySet().iterator().next());
        double centerU = PixelBlood.texel(surface.point[surface.u], surface.min[surface.u], surface.max[surface.u]);
        double centerV = PixelBlood.texel(surface.point[surface.v], surface.min[surface.v], surface.max[surface.v]);
        if (flow.due(age)) {
            PixelBlood.Height height = waist == null ? (u, v) -> {
                double x = centerU + u, y = centerV + v;
                return surface.hasTexel(x, y) ? surface.texelWorldY(x, y) : Double.POSITIVE_INFINITY;
            } : waist.gravity(centerU, centerV);
            flow.advance(PixelBlood.cells(kind), seed, age, height);
        }
        float red = (.44f + .17f * fresh) * .87f;
        for (PixelBlood.Point point : flow.trail) {
            double u = centerU + point.u(), v = centerV + point.v();
            Surface target = pixelSurface(surface, waist, u, v);
            if (target != null) target.pixel(vertices, u, v, red, .61f, pixelStyle);
        }
    }

    private static Surface pixelSurface(Surface surface, Waist waist, double u, double v) {
        return waist != null ? waist.at(u, v) : surface.hasTexel(u, v) ? surface : null;
    }

    private static void drawDetailed(Surface surface, Waist waist, MultiBufferSource buffers, boolean wound, String kind,
                                     long seed, float radius, float fresh, float woundOpacity) {
        // Deterministic lobes expand existing marks without extra NBT records or packets.
        var random = RandomSource.create(seed);
        for (int patch = 0; patch < 4; patch++) {
            boolean detail = wound && patch == 3;
            if (detail && woundOpacity == 0) continue;
            ResourceLocation texture = detail ? new ResourceLocation("activeragdoll", "textures/effect/wound_" + kind + ".png") : BLOOD_TEXTURE;
            var vertices = buffers.getBuffer(BloodRenderLayer.layer(texture));
            float patchRadius = radius * (detail ? 1 : patch == 0 ? 1.75f : .65f);
            boolean lobe = patch == 1 || patch == 2;
            double u = surface.point[surface.u] + (lobe ? (random.nextDouble() - .5) * radius * 2.4 : 0);
            double v = surface.point[surface.v] + (lobe ? (random.nextDouble() - .35) * radius * 2.8 : 0);
            double u0 = u - patchRadius, v0 = v - patchRadius, u1 = u + patchRadius, v1 = v + patchRadius;
            float red = detail ? 1 : .28f + .3f * fresh;
            float alpha = detail ? .98f * woundOpacity : patch == 0 ? .82f : .9f;
            double depth = patch * .006;
            surface.quad(vertices, u0, v0, u1, v1, depth, red, detail ? 1 : .008f, detail ? 1 : .015f, alpha);
            if (!detail && waist != null && waist.modelY(u1, v1) > Waist.SEAM) {
                for (int part = Skeleton.R_THIGH; part < Skeleton.PARTS; part++) {
                    Surface leg = waist.leg(part);
                    if (leg != null) leg.quad(vertices, u0, v0, u1, v1, depth, red, .008f, .015f, alpha);
                }
            }
        }
    }

    /** The torso's UV plane continued down the adjacent leg faces in model space. */
    static final class Waist {
        private static final double SEAM = Skeleton.BOX_MAX[Skeleton.BODY][1];
        private final Surface torso;
        private final PoseSource pose;
        private final int severed;
        private final boolean leggings, boots;
        private final Surface[] legs = new Surface[4];

        Waist(Surface torso, PoseSource pose, int severed, boolean leggings, boolean boots) {
            this.torso = torso;
            this.pose = pose;
            this.severed = severed;
            this.leggings = leggings;
            this.boots = boots;
        }

        double modelY(double u, double v) { return torso.u == 1 ? u : v; }

        Surface at(double u, double v) {
            if (torso.hasTexel(u, v)) return torso;
            double y = modelY(u, v);
            if (y < SEAM || y >= Skeleton.BOX_MAX[Skeleton.L_SHIN][1]) return null;
            boolean left = torso.axis == 0 ? torso.sign > 0 : u + .5 >= 0;
            int part = left ? Skeleton.L_THIGH : Skeleton.R_THIGH;
            if (y >= Skeleton.BOX_MAX[part][1]) part++;
            Surface leg = leg(part);
            return leg != null && leg.hasTexel(u + .5, v + .5) ? leg : null;
        }

        Surface leg(int part) {
            boolean left = part >= Skeleton.L_THIGH;
            if ((severed & 1 << part) != 0 || torso.axis == 0 && left != (torso.sign > 0)) return null;
            int index = part - Skeleton.R_THIGH;
            if (legs[index] == null) {
                boolean shin = part == Skeleton.R_SHIN || part == Skeleton.L_SHIN;
                double[] min = Skeleton.BOX_MIN[part].clone(), max = Skeleton.BOX_MAX[part].clone();
                // Both thighs slightly overlap the midline in the bind pose.
                if (left) min[0] = Math.max(0, min[0]);
                else max[0] = Math.min(0, max[0]);
                double pad = (shin ? boots : leggings) ? (shin ? 1.02 : .52) : .27;
                legs[index] = Surface.onFace(pose, torso.origin, torso.matrices, torso.light, part, min, max,
                        new double[3], torso.axis, torso.sign, pad);
            }
            return legs[index];
        }

        PixelBlood.Height gravity(double centerU, double centerV) {
            return new PixelBlood.Height() {
                @Override public double worldY(int u, int v) {
                    double x = centerU + u, y = centerV + v;
                    Surface target = at(x, y);
                    return target == null ? Double.POSITIVE_INFINITY : target.texelWorldY(x, y);
                }

                @Override public boolean connects(PixelBlood.Point from, PixelBlood.Point to) {
                    double fromU = centerU + from.u(), fromV = centerV + from.v();
                    double toU = centerU + to.u(), toV = centerV + to.v();
                    return torso.axis == 0 || modelY(fromU, fromV) < SEAM || modelY(toU, toV) < SEAM
                            || (fromU + .5 < 0) == (toU + .5 < 0);
                }
            };
        }
    }

    record Surface(int part, Vec3 origin, PoseStack.Pose matrices, int light, LimbMesh.Skin skin, float scale,
                           int axis, int sign, int u, int v, double[] point, double[] min, double[] max,
                           double[] position, Quaternionf rotation, Vector3f normal) {
        static Surface at(PoseSource pose, Vec3 origin, PoseStack.Pose matrices, int light, CompoundTag mark, int part,
                          boolean skeleton, boolean piglin, boolean illager) {
            double[] point = {mark.getDouble("X"), mark.getDouble("Y"), mark.getDouble("Z")};
            if (!Double.isFinite(point[0] + point[1] + point[2])) return null;
            double[] min = Skeleton.BOX_MIN[part].clone(), max = Skeleton.BOX_MAX[part].clone();
            boolean armored = mark.getBoolean("Armor");
            if (illager && !armored) {
                if (part == Skeleton.HEAD) min[1] -= 2;
                if (part == Skeleton.BODY) { min[2]--; max[2]++; }
            }
            if (skeleton && part >= 2 && !armored) {
                min[0]++;
                max[0]--;
                min[2]++;
                max[2]--;
            }
            int axis = 0, sign = 1;
            double nearest = Double.MAX_VALUE;
            for (int a = 0; a < 3; a++) {
                for (int side = -1; side <= 1; side += 2) {
                    double distance = Math.abs(point[a] - (side < 0 ? min[a] : max[a]));
                    if (distance < nearest) {
                        nearest = distance;
                        axis = a;
                        sign = side;
                    }
                }
            }
            if(mark.contains("Face") && mark.getInt("Face")>=0 && mark.getInt("Face")<3 && Math.abs(mark.getInt("Side"))==1) {
                axis=mark.getInt("Face");sign=mark.getInt("Side");
            }
            double pad = skeleton ? 0 : part == 0 ? (piglin ? .02 : .52) : .27;
            if (illager) pad = part == Skeleton.BODY ? .52 : .02;
            if (armored) pad = BloodMarks.slot(part) == EquipmentSlot.LEGS ? .52 : 1.02;
            return onFace(pose, origin, matrices, light, part, min, max, point, axis, sign, pad);
        }

        private static Surface onFace(PoseSource pose, Vec3 origin, PoseStack.Pose matrices, int light, int part,
                                      double[] min, double[] max, double[] point, int axis, int sign, double pad) {
            point[axis] = (sign < 0 ? min[axis] - pad : max[axis] + pad) + sign * .018;
            double[] position = new double[3];
            Quaternionf rotation = new Quaternionf();
            pose.lerpPart(part, 0, position, rotation);
            Vector3f normal = new Vector3f(axis == 0 ? -sign : 0, axis == 1 ? -sign : 0, axis == 2 ? sign : 0).rotate(rotation);
            return new Surface(part, origin, matrices, light, part < 2 ? null : LimbMesh.decalSkin(pose, (part - 2) / 2),
                    (float) pose.size().part(part) / 16, axis, sign, (axis + 1) % 3, (axis + 2) % 3,
                    point, min, max, position, rotation, normal);
        }

        boolean hasTexel(double x, double y) {
            return x >= min[u] && x < max[u] && y >= min[v] && y < max[v];
        }

        double texelWorldY(double x, double y) {
            double[] local = point.clone();
            local[u] = Math.min(texelU(x) + .5, max[u]);
            local[v] = Math.min(texelV(y) + .5, max[v]);
            return world(local)[1];
        }

        private double texelU(double x) { return PixelBlood.texel(x + .5, min[u], max[u]); }
        private double texelV(double y) { return PixelBlood.texel(y + .5, min[v], max[v]); }

        void pixel(VertexConsumer vertices, double x, double y, float red, float alpha, boolean pixelStyle) {
            double left = texelU(x), top = texelV(y);
            double edge = pixelStyle ? 0 : .18;
            quad(vertices, left - edge, top - edge, left + 1 + edge, top + 1 + edge,
                    pixelStyle ? 0 : .025, red, .025f, .022f, alpha);
        }

        private double[] world(double[] p) {
            if (skin != null) return skin.apply(p[0], p[1], p[2]);
            Vector3f offset = new Vector3f((float) -p[0], (float) -p[1], (float) p[2]).mul(scale).rotate(rotation);
            return new double[]{position[0] + offset.x, position[1] + offset.y, position[2] + offset.z};
        }

        void quad(VertexConsumer vertices, double u0, double v0, double u1, double v1, double depth,
                  float red, float green, float blue, float alpha) {
            if (u1 <= min[u] || u0 >= max[u] || v1 <= min[v] || v0 >= max[v]) return;
            double[] p = new double[3];
            p[axis] = point[axis] + sign * depth;
            for (int corner = 0; corner < 4; corner++) {
                boolean left = corner == 0 || corner == 3, top = corner < 2;
                p[u] = Mth.clamp(left ? u0 : u1, min[u], max[u]);
                p[v] = Mth.clamp(top ? v0 : v1, min[v], max[v]);
                double[] world = world(p);
                vertices.vertex(matrices.pose(), (float) (world[0] - origin.x), (float) (world[1] - origin.y), (float) (world[2] - origin.z))
                        .color(red, green, blue, alpha).uv((float) ((p[u] - u0) / (u1 - u0)), (float) ((p[v] - v0) / (v1 - v0)))
                        .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                        .normal(matrices.normal(), normal.x, normal.y, normal.z).endVertex();
            }
        }
    }
}
