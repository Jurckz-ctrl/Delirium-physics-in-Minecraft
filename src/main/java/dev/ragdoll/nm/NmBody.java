package dev.ragdoll.nm;

import com.sun.jna.Pointer;
import dev.ragdoll.pose.M;
import dev.ragdoll.pose.V3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.DoubleBinaryOperator;

/**
 * One Delirium (Euphoria) agent driving a Minecraft biped, in its own small NM world whose origin
 * sits at the block where it was taken over (NM runs in single precision).
 * Follows the "any engine, step by step" recipe of delirium-physics' modding guide.
 */
public final class NmBody {
    public enum Phase { ACTIVE, GETUP, DEAD }

    public static final float DT = 0.05f;               // one Minecraft tick = 3 NM substeps
    public static final double GETUP_TIME = 1.9, GETUP_BLEND = 0.35;
    private static final double HEALTHY_GETUP_SECONDS = 1.8;
    private static final double WOUNDED_GETUP_SECONDS = 2.1;
    /** Share of the fitted bind's shoulder twist (past GTA's range) left on the arm at rest. */
    private static final double SHOULDER_TWIST_KEPT = 0.15;

    private final NmSystem nm;
    private final NmLib L;
    private Pointer world, agent, rig;
    /** Minecraft world position of the NM origin. */
    public final double[] origin;
    public Phase phase = Phase.ACTIVE;
    public int ticks;
    public double health = 200;
    private float strength = 1;
    private final float[] poseBuf = new float[McRig.BONES * 4 + 3];
    private final float[] velocity = new float[3];
    private double[][] bones;
    private boolean bodyContact;
    private int idleArmTicks;
    /** Where the arms aim (MC world), or null; and whether the aiming hold is on. */
    private double[] aimMc;
    private boolean aimHeld;
    private final float[] gripParts = new float[21 * 7];
    private double[] leftGrip, rightGrip;
    private boolean ledgeCaught;
    private static final int NAVIGATION_LANDING_TICKS = 5;
    private double[][] landingFrom;
    private int landingTick;

    // get-up clip
    private double getupElapsed, getupDuration, getupYaw, groundZ;
    private boolean getupProne;
    private double[] getupHips;
    private double[][] getupStand;
    private float getupStandYaw;
    private double[][] getupFrom;
    private GetUpClips.Rise rise;

    private NmBody(NmSystem nm, double[] origin) {
        this.nm = nm;
        this.L = nm.lib;
        this.origin = origin;
    }

    /**
     * Takes a standing / walking biped over without a snap (nm_rig_take from its animated pose).
     *
     * @param feetMc    the entity's position (feet)
     * @param velMc     its velocity, blocks per second
     * @param armPitch  vanilla arm pitch (zombie arms forward: about -1.4; 0 arms down)
     */
    public static NmBody takeOver(NmSystem nm, double[] feetMc, double mcYaw, double limbPos, double limbSpeed,
                                  double armPitch, double[] velMc, List<double[]> terrain) {
        NmBody b = new NmBody(nm, new double[]{Math.floor(feetMc[0]), Math.floor(feetMc[1]), Math.floor(feetMc[2])});
        NmLib L = nm.lib;
        b.world = L.nm_world_create();
        L.nm_world_set_scale(b.world, nm.scale);
        b.setTerrain(terrain);
        double[] hips = b.toNm(new double[]{feetMc[0], feetMc[1] + 0.75, feetMc[2]});
        double[][] now = McRig.bipedPose(hips, mcYaw, limbPos, limbSpeed, armPitch);
        double[] dv = b.dirToNm(velMc);
        double[][] before = McRig.bipedPose(M.sub(hips, M.mul(dv, DT)), mcYaw, limbPos - limbSpeed, limbSpeed, armPitch);
        try {
            b.createAgent(now, before);
        } catch (RuntimeException e) {
            b.destroy();
            throw e;
        }
        return b;
    }

    /** A fresh agent + rig in this world, taken over from bone frames `now` (moving from `before`). */
    private void createAgent(double[][] now, double[][] before) {
        agent = L.nm_agent_create(nm.build, new float[]{0, 0, 0}, 0, (float) Math.random());
        if (agent == null) throw new IllegalStateException("nm_agent_create: " + nm.lastError());
        // parts exactly on the fitted build's pose (= our bind pose) before making the rig
        float[] pos = new float[3], rot = new float[4], zero = new float[3];
        for (int i = 0; i < 21; i++) {
            if (L.nm_build_part_frame(nm.build, i, pos, rot) >= 0) {
                // the build's frames are in NM's own (person-sized) metres; the agent takes host units
                for (int k = 0; k < 3; k++) pos[k] *= nm.scale;
                L.nm_agent_set_part_state(agent, i, pos, rot, zero, zero);
            }
        }
        // The fitted Minecraft bind pose can sit past the GTA shoulder's twist limit.
        // Turn the arms onto a twist inside it (and centre the range there) before the rig takes this pose as its bind.
        fitShoulderTwist(McRig.L_ARM, zero);
        fitShoulderTwist(McRig.R_ARM, zero);
        idleArmTicks = 0;
        aimHeld = false;
        rig = L.nm_rig_create(agent, McRig.BONES, nm.parents, McRig.bindFrames(), nm.map);
        if (rig == null) throw new IllegalStateException("nm_rig_create: " + nm.lastError());
        // the hips bone as an offset from the pelvis part (nm_rig_pose's hips place comes back unscaled)
        float[] t = new float[7];
        L.nm_agent_get_part_transforms(agent, t, 1);
        double[] pq = {t[3], t[4], t[5], t[6]};
        hipsOffset = M.rot(M.qConj(pq), M.sub(McRig.BIND[McRig.HIPS], new double[]{t[0], t[1], t[2]}));
        L.nm_rig_take(rig, agent, McRig.flatten(now), before != null ? McRig.flatten(before) : null, before != null ? DT : 0);
        bones = now;
    }

    private void fitShoulderTwist(int bone, float[] zero) {
        int part = nm.map[bone], forearm = nm.map[bone + 1], hand = nm.map[bone + 2];
        float[] angles = new float[3], limits = new float[3], shoulder = new float[3], elbow = new float[3];
        L.nm_agent_get_joint_angle(agent, part, angles);
        if (L.nm_agent_get_joint(agent, part, null, shoulder, null, limits, null) != 1) return;
        if (L.nm_agent_get_joint(agent, forearm, null, elbow, null, null, null) < 0) return;
        double twist = angles[2];
        if (Math.abs(twist) <= limits[2]) return;
        // Recentring the range on the bind pose itself (the whole twist) turns the elbow's hinge with it:
        // every behaviour's arm then bends the forearm in across the hips (hands on hips while walking).
        // Near GTA's own zero the elbow bends forward; the Minecraft bind is turned onto that twist instead.
        double target = twist * SHOULDER_TWIST_KEPT;
        double[] pivot = {shoulder[0], shoulder[1], shoulder[2]};
        double[] axis = M.norm(M.sub(new double[]{elbow[0], elbow[1], elbow[2]}, pivot));
        // Turn the whole arm about its own length (the elbow and wrist angles stay) until the shoulder
        // reads the target twist. Secant steps: the twist is close to linear in this turn.
        double a0 = 0, t0 = twist, a1 = 0.2;
        double t1 = turnArm(part, forearm, hand, pivot, axis, a1, zero);
        for (int i = 0; i < 4 && Math.abs(t1 - target) > 0.01 && Math.abs(t1 - t0) > 1e-4; i++) {
            double a2 = a1 + (target - t1) * (a1 - a0) / (t1 - t0);
            a0 = a1; t0 = t1; a1 = a2;
            t1 = turnArm(part, forearm, hand, pivot, axis, a1, zero);
        }
        // The twist range's middle and the behaviours' neutral twist go where the arm now is.
        // The rig is made from this pose, so this is also the untwisted Minecraft arm.
        nm.check(L.nm_agent_recentre_joint(agent, part), "fit the shoulder's twist range");
    }

    /** Puts an arm's parts on the build's pose turned by `angle` about `axis` through `pivot`; returns the shoulder twist. */
    private double turnArm(int shoulder, int forearm, int hand, double[] pivot, double[] axis, double angle, float[] zero) {
        double[] turn = M.qAxisAngle(axis, angle);
        float[] position = new float[3], rotation = new float[4];
        for (int part : new int[]{shoulder, forearm, hand}) {
            nm.check(L.nm_build_part_frame(nm.build, part, position, rotation), "read the arm bind frame");
            double[] p = M.add(pivot, M.rot(turn, M.sub(new double[]{position[0] * nm.scale, position[1] * nm.scale, position[2] * nm.scale}, pivot)));
            double[] q = M.qMul(turn, new double[]{rotation[0], rotation[1], rotation[2], rotation[3]});
            nm.check(L.nm_agent_set_part_state(agent, part, f(p), new float[]{(float) q[0], (float) q[1], (float) q[2], (float) q[3]}, zero, zero),
                    "turn the arm about its length");
        }
        float[] angles = new float[3];
        L.nm_agent_get_joint_angle(agent, shoulder, angles);
        return angles[2];
    }

    // ------------------------------------------------------------------ coordinates

    /**
     * Impulses here are given on the game's person scale (60 N s a solid shove, 200 knocks most
     * people down). A body run at scale s takes host impulses divided by s^3.5 (nm_size_scale), so
     * multiply by s^3.5 to keep that scale for the Minecraft-sized body.
     */
    private double imp(double ns) { return ns * Math.pow(nm.scale, 3.5); }
    private double[] imp(double[] v) { return M.mul(v, Math.pow(nm.scale, 3.5)); }

    public double[] toNm(double[] mc) { return new double[]{mc[0] - origin[0], -(mc[2] - origin[2]), mc[1] - origin[1]}; }
    public double[] toMc(double[] nmv) { return new double[]{nmv[0] + origin[0], nmv[2] + origin[1], -nmv[1] + origin[2]}; }
    public double[] dirToNm(double[] d) { return new double[]{d[0], -d[2], d[1]}; }
    public double[] dirToMc(double[] d) { return new double[]{d[0], d[2], -d[1]}; }
    private static float[] f(double[] v) { return new float[]{(float) v[0], (float) v[1], (float) v[2]}; }

    /** Test hook: a flat NM floor at a Minecraft height. */
    public void addFloor(double yMc) {
        L.nm_world_add_floor(world, 0, 0, (float) (yMc - origin[1]), 50);
    }

    private int lastTerrainHash;
    private StairGait stairGait;


    public boolean usingStepSupport() { return stairGait != null; }

    public void stepSupport(V3 feet, V3 direction, double speed, float yaw, DoubleBinaryOperator tread) {
        if (stairGait == null) {
            releaseIdleArms();
            stairGait = new StairGait(this, bones, direction);
            stopWalking();
            L.nm_agent_task_stop(agent);
            L.nm_msg_send_text(agent, world, "stopAllBehaviours");
            nm.check(L.nm_agent_keyframe(agent, "lb", 1), "guide stair walking legs");
            nm.check(L.nm_agent_keyframe(agent, "uk", 1), "guide the spine and neck on stairs");
            nm.check(L.nm_agent_hold(agent, "ua", 7, 1, 0.9f), "support physical arms on stairs");
            nm.check(L.nm_agent_follow(agent, "ua", 1), "guide the arm swing on stairs");
        }
        double[][] pose = stairGait.advance(this, feet, direction, speed, yaw, tread);
        nm.check(L.nm_rig_incoming(rig, agent, McRig.flatten(pose)), "guide stair foot placement");
    }

    public boolean stairFeetPlanted(V3 feet) {
        return stairGait != null && stairGait.onLevelTread(feet);
    }

    public void resumeFromStairs(V3 movement) {
        // Carry the last physical pose and a stable walking velocity into the dynamic balancer.
        double[][] previous = new double[bones.length][];
        double[] motion = dirToNm(new double[]{movement.x, 0, movement.z});
        for (int i = 0; i < bones.length; i++) {
            previous[i] = bones[i].clone();
            for (int axis = 0; axis < 3; axis++) previous[i][axis] -= motion[axis];
        }
        rebuildAndBalance(bones, previous);
    }

    public boolean finishStepSupport() {
        if (stairGait == null) return false;
        nm.check(L.nm_agent_keyframe(agent, "lb", 0), "release stair walking legs");
        nm.check(L.nm_agent_keyframe(agent, "uk", 0), "release the spine and neck");
        nm.check(L.nm_agent_hold(agent, "ua", 0, 0, 0), "release stair arm support");
        nm.check(L.nm_agent_follow(agent, "ua", 0), "clear stair arm targets");
        nm.check(L.nm_rig_incoming(rig, agent, null), "clear stair pose");
        stairGait = null;
        return true;
    }
    private int fallWallsUntil;
    private List<double[]> fallSurfaces = List.of();

    /**
     * Solid block boxes {minX,minY,minZ,maxX,maxY,maxZ} (MC world) as the NM level: an outward
     * wound triangle mesh (walls made of boxes don't let the balancer stand). Rebuilt only when the
     * blocks around changed, so a lying body's floor never jumps under it.
     */
    public void setTerrain(List<double[]> boxes) {
        if (boxes == null) return;
        int hash = 1;
        for (double[] b : boxes) for (double v : b) hash = hash * 31 + Double.hashCode(v);
        if (hash == lastTerrainHash) return;
        lastTerrainHash = hash;
        BlockMesh.Mesh mesh = BlockMesh.build(boxes);
        float[] pos = new float[mesh.verts.size() * 3];
        for (int i = 0; i < mesh.verts.size(); i++) {
            double[] p = toNm(mesh.verts.get(i));
            pos[i * 3] = (float) p[0]; pos[i * 3 + 1] = (float) p[1]; pos[i * 3 + 2] = (float) p[2];
        }
        int[] tri = new int[mesh.tris.size() * 3];
        for (int i = 0; i < mesh.tris.size(); i++) System.arraycopy(mesh.tris.get(i), 0, tri, i * 3, 3);
        nm.check(L.nm_world_set_mesh(world, 0, pos, mesh.verts.size(), tri, mesh.tris.size(), null), "terrain mesh");
    }

    public boolean needsFallTerrain(double verticalSpeed) {
        return verticalSpeed < -6 || !fallSurfaces.isEmpty();
    }

    /** The mesh supplies ground queries. Solid boxes catch a fast body that can cross a triangle in one step. */
    public void setFallTerrain(List<double[]> terrain, double[] motion) {
        boolean fast = motion[1] < -6;
        if (fast) fallWallsUntil = ticks + 8;
        if (!fast && fallSurfaces.isEmpty()) return;
        double[] hips = hipsMc();
        double x = hips[0], y = hips[1], z = hips[2];
        double dx = motion[0] * DT, dz = motion[2] * DT;
        double minY = y - 1.5 + Math.min(0, motion[1] * DT);
        float[] boxes = new float[terrain.size() * 10];
        List<double[]> surfaces = new ArrayList<>();
        if (ticks < fallWallsUntil) {
            for (double[] b : terrain) {
                if (b[4] < minY || b[4] > y + 0.02
                        || b[3] <= x + Math.min(0, dx) - 1 || b[0] >= x + Math.max(0, dx) + 1
                        || b[5] <= z + Math.min(0, dz) - 1 || b[2] >= z + Math.max(0, dz) + 1) continue;
                int i = surfaces.size() * 10;
                surfaces.add(b);
                double[] center = toNm(new double[]{(b[0] + b[3]) / 2, (b[1] + b[4]) / 2, (b[2] + b[5]) / 2});
                boxes[i] = (float) center[0];
                boxes[i + 1] = (float) center[1];
                boxes[i + 2] = (float) center[2];
                boxes[i + 6] = 1;
                boxes[i + 7] = (float) ((b[3] - b[0]) / 2);
                boxes[i + 8] = (float) ((b[5] - b[2]) / 2);
                boxes[i + 9] = (float) ((b[4] - b[1]) / 2);
            }
        }
        int count = surfaces.size();
        if (count > 0 || !fallSurfaces.isEmpty()) {
            nm.check(L.nm_world_set_walls(world, count == 0 ? null : boxes, count), "solid landing surfaces");
        }
        fallSurfaces = surfaces;
    }

    private int lastMovers;

    /**
     * Things that walk into the body (players): boxes {cx, cy, cz, hx, hy, hz, vx, vy, vz} in MC
     * world (centre, half size, velocity in blocks/s). The parts can't go into them and meet them at
     * their velocity, so a player walking into a ragdoll pushes it. Set before each tick.
     */
    public void setMovers(List<double[]> boxes) {
        if (boxes.isEmpty() && lastMovers == 0) return;
        float[] f = new float[boxes.size() * 13];
        for (int i = 0; i < boxes.size(); i++) {
            double[] b = boxes.get(i);
            double[] c = toNm(new double[]{b[0], b[1], b[2]});
            double[] v = dirToNm(new double[]{b[6], b[7], b[8]});
            int o = i * 13;
            f[o] = (float) c[0]; f[o + 1] = (float) c[1]; f[o + 2] = (float) c[2];
            f[o + 6] = 1;
            f[o + 7] = (float) b[3]; f[o + 8] = (float) b[5]; f[o + 9] = (float) b[4];
            f[o + 10] = (float) v[0]; f[o + 11] = (float) v[1]; f[o + 12] = (float) v[2];
        }
        nm.check(L.nm_world_set_boxes(world, boxes.isEmpty() ? null : f, boxes.size()), "moving boxes");
        lastMovers = boxes.size();
    }

    /** Keep the vehicle at index zero while native contact impulses are accumulating. */
    public void setHostMovers(List<double[]> players, double[] vehicle, boolean playerDriver) {
        List<double[]> boxes = new ArrayList<>(players.size() + 1);
        // Keep player contacts from being reassigned to a vehicle that enters later.
        boxes.add(vehicle != null ? vehicle : new double[]{
                origin[0], origin[1] + 1024, origin[2], 0.05, 0.05, 0.05, 0, 0, 0});
        boxes.addAll(players);
        setMovers(boxes);
        int[] kinds = new int[boxes.size()];
        Arrays.fill(kinds, 1); // NM_HIT_OBJECT
        kinds[0] = playerDriver ? 16 : 0; // NM_HIT_CAR | NM_HIT_PLAYER
        nm.check(L.nm_world_set_box_kinds(world, kinds, kinds.length), "moving box kinds");
    }

    // ------------------------------------------------------------------ stepping

    public void tick() {
        tick(true);
    }

    public void tick(boolean allowIdleArms) {
        ticks++;
        if (aimingNow()) {
            if (idleArmTicks > 0) releaseIdleArms();
            // Only the arms' muscles get targets; the spine and legs stay with the balancer.
            nm.check(L.nm_agent_hold(agent, "ua", 14, 1, 1), "hold the arms up to aim");
            nm.check(L.nm_agent_follow(agent, "ua", 1), "aim the arms");
            double[] aim = dirToNm(M.sub(aimMc, chestMc()));
            nm.check(L.nm_rig_incoming(rig, agent, McRig.flatten(McRig.aimingArms(bones, aim))), "set the aiming arm pose");
            aimHeld = true;
        } else if (allowIdleArms && phase == Phase.ACTIVE && !bodyContact && stairGait == null
                && landingFrom == null && leftGrip == null && settledStanding() && !taskRunning() && movingSlowly(0.30)) {
            if (aimHeld) releaseIdleArms();
            if (++idleArmTicks == 1) {
                nm.check(L.nm_agent_hold(agent, "ua", 6, 1, 0.9f), "support resting arms");
                nm.check(L.nm_agent_follow(agent, "ua", 1), "guide resting arms");
            }
            nm.check(L.nm_rig_incoming(rig, agent, McRig.flatten(McRig.restingArms(bones))), "set the resting arm pose");
        } else {
            releaseIdleArms();
        }
        bodyContact = false;
        if (phase == Phase.GETUP) {
            getupElapsed = Math.min(getupDuration, getupElapsed + DT);
            double clipTime = getUpClipDuration() * (getupElapsed / getupDuration);
            double[][] clip = getUpFrame(clipTime);
            if (clipTime < GETUP_BLEND) clip = McRig.blend(getupFrom, clip, M.smoothstep(0, 1, clipTime / GETUP_BLEND));
            L.nm_rig_incoming(rig, agent, McRig.flatten(clip));
        }
        double[] before = phase != Phase.GETUP && !fallSurfaces.isEmpty() ? hipsMc() : null;
        nm.check(L.nm_agent_step(agent, world, DT), "physics step");
        readPose();
        if (before != null) preventFloorCrossing(before, hipsMc());
        if (landingFrom != null && landingTick == NAVIGATION_LANDING_TICKS) {
            landingFrom = null;
            rebuildAndBalance(bones, null);
        }
    }

    public boolean idleArmsReady() { return idleArmTicks >= 16; }

    /**
     * Raise both arms toward `targetMc` (MC world), hands together in front (a drawn bow), from the next tick on;
     * null lowers them. Only while standing or walking on its own: falls, stairs, landings and grabs come first.
     */
    public void aimAt(double[] targetMc) {
        aimMc = targetMc == null ? null : targetMc.clone();
    }

    public boolean aiming() { return aimHeld; }

    private boolean aimingNow() {
        return aimMc != null && phase == Phase.ACTIVE && stairGait == null && landingFrom == null
                && leftGrip == null && !fallen();
    }

    private void releaseIdleArms() {
        if (idleArmTicks == 0 && !aimHeld) return;
        idleArmTicks = 0;
        aimHeld = false;
        nm.check(L.nm_agent_hold(agent, "ua", 0, 0, 0), "release resting arm support");
        nm.check(L.nm_agent_follow(agent, "ua", 0), "release resting arm targets");
        nm.check(L.nm_rig_incoming(rig, agent, null), "clear the resting arm pose");
    }

    public boolean navigationLanding() { return landingFrom != null; }

    public void startNavigationLanding() {
        releaseIdleArms();
        landingFrom = bones;
        landingTick = 0;
        nm.check(L.nm_agent_keyframe(agent, "fb", 1), "hold the physical landing pose");
    }

    /** Blend the airborne rig into a planted stance at the position resolved by navigation. */
    public void guideNavigationLanding(double[] feet, float yaw) {
        double[] root = toNm(new double[]{feet[0], feet[1] + 0.75, feet[2]});
        double[][] target = McRig.bipedPose(root, yaw, 0, 0, 0);
        double progress = M.smoothstep(0, 1, ++landingTick / (double) NAVIGATION_LANDING_TICKS);
        double[][] frame = McRig.blend(landingFrom, target, progress);
        double[] shift = M.sub(root, frame[McRig.HIPS]);
        for (double[] bone : frame) {
            for (int axis = 0; axis < 3; axis++) bone[axis] += shift[axis];
        }
        nm.check(L.nm_rig_incoming(rig, agent, McRig.flatten(frame)), "guide the physical landing pose");
    }

    public void cancelNavigationLanding() {
        if (landingFrom == null) return;
        landingFrom = null;
        L.nm_agent_keyframe(agent, "fb", 0);
        L.nm_rig_incoming(rig, agent, null);
    }

    /** Recover the body as a unit if its pelvis still crosses a landing surface in one tick. */
    private void preventFloorCrossing(double[] before, double[] after) {
        double descent = before[1] - after[1];
        if (!(descent > 0)) return;
        double floor = Double.NEGATIVE_INFINITY;
        for (double[] box : fallSurfaces) {
            double top = box[4];
            if (before[1] < top - 0.02 || after[1] >= top) continue;
            double t = Math.max(0, (before[1] - top) / descent);
            double x = before[0] + (after[0] - before[0]) * t;
            double z = before[2] + (after[2] - before[2]) * t;
            if (x >= box[0] && x <= box[3] && z >= box[2] && z <= box[5]) floor = Math.max(floor, top);
        }
        if (!Double.isFinite(floor)) return;
        shiftBody(new double[]{0, 0, floor + 0.14 - after[1]}, new double[3], true);
        fallWallsUntil = ticks + 8;
    }

    /** Keep the impulse's local limb motion when giving the body the host's outgoing velocity. */
    public void launch(double[] motion) {
        if (phase != Phase.DEAD) {
            L.nm_agent_task_stop(agent);
            L.nm_msg_send_text(agent, world, "stopAllBehaviours");
            nm.check(L.nm_agent_task_relax(agent, 2, 0.75f), "loosen the launched body");
        }
        nm.check(L.nm_agent_add_velocity(agent, f(dirToNm(M.sub(motion, motionMc())))), "transfer the launch velocity");
    }

    /** Follow the height resolved by vanilla while the limbs keep their physical motion. */
    public void followLaunchHeight(double hipsY, double speed) {
        double rise = hipsY - hipsMc()[1];
        double[] motion = motionMc();
        // Match the host's vertical collision and give horizontal knockback vanilla-like air drag.
        double[] change = {-motion[0] * 0.09, speed - motion[1], -motion[2] * 0.09};
        if (Math.abs(rise) > 1e-4 || M.dot(change, change) > 1e-4) {
            shiftBody(new double[]{0, 0, rise}, dirToNm(change), false);
        }
    }

    /** Follow a collision-resolved navigation position with the current physical pose and limb motion. */
    public void followNavigation(double[] targetHips, double[] targetMotion) {
        double[] offset = M.sub(targetHips, hipsMc());
        double[] change = M.sub(targetMotion, motionMc());
        shiftBody(dirToNm(offset), dirToNm(change), false);
    }

    private void shiftBody(double[] offset, double[] motionChange, boolean stopDescent) {
        int parts = 21;
        float[] transforms = new float[parts * 7];
        float[] states = new float[parts * 13];
        float[] angular = new float[3];
        nm.check(L.nm_agent_get_part_transforms(agent, transforms, parts), "body transforms");
        for (int i = 0; i < parts; i++) {
            int at = i * 13;
            System.arraycopy(transforms, i * 7, states, at, 7);
            nm.check(L.nm_agent_get_part_velocity(agent, i, velocity, angular), "part velocity");
            for (int axis = 0; axis < 3; axis++) {
                states[at + axis] += (float) offset[axis];
                states[at + 7 + axis] = velocity[axis] + (float) motionChange[axis];
            }
            if (stopDescent) states[at + 9] = Math.max(0, states[at + 9]);
            System.arraycopy(angular, 0, states, at + 10, 3);
        }
        nm.check(L.nm_agent_set_part_states(agent, states, parts), "move physical body");
        readPose();
    }

    private void readPose() {
        L.nm_rig_pose(rig, agent, poseBuf);
        L.nm_agent_get_part_transforms(agent, pelvisBuf, 1);
        double[] pq = {pelvisBuf[3], pelvisBuf[4], pelvisBuf[5], pelvisBuf[6]};
        double[] hips = M.add(new double[]{pelvisBuf[0], pelvisBuf[1], pelvisBuf[2]}, M.rot(pq, hipsOffset));
        int hb = McRig.BONES * 4;
        poseBuf[hb] = (float) hips[0]; poseBuf[hb + 1] = (float) hips[1]; poseBuf[hb + 2] = (float) hips[2];
        bones = McRig.fromRigPose(poseBuf);
        if (ledgeCaught) readGripParts();
    }

    private final float[] pelvisBuf = new float[7];
    private double[] hipsOffset = {0, 0, 0};

    public double[] renderState() {
        if (!ledgeCaught) return McRig.renderState(bones, origin);
        double[][] visible = bones.clone();
        // Rig FK keeps limb lengths fixed. The physical wrist can lie past it while a hand bears weight.
        // Keep shoulders attached to the torso and let the mesh bridge the elbow to the actual wrist.
        alignGrippingArm(visible, McRig.L_FORE, McRig.L_HAND, leftGrip);
        alignGrippingArm(visible, McRig.R_FORE, McRig.R_HAND, rightGrip);
        return McRig.renderState(visible, origin);
    }

    private void alignGrippingArm(double[][] visible, int forearm, int hand, double[] grip) {
        double[] physical = gripHand(hand);
        if (M.len(M.sub(physical, grip)) > 0.17) return;
        double[] offset = M.limit(M.sub(physical, boneMc(hand)), 0.44);
        visible[forearm] = bones[forearm].clone();
        double[] translation = dirToNm(offset);
        for (int axis = 0; axis < 3; axis++) visible[forearm][axis] += translation[axis];
    }

    /** Pelvis (hips bone) in MC world. */
    public double[] hipsMc() {
        return toMc(new double[]{bones[McRig.HIPS][0], bones[McRig.HIPS][1], bones[McRig.HIPS][2]});
    }

    public double[] headMc() {
        return toMc(new double[]{bones[McRig.HEAD_B][0], bones[McRig.HEAD_B][1], bones[McRig.HEAD_B][2]});
    }

    public boolean finite() {
        for (double[] b : bones) for (double v : b) if (!Double.isFinite(v)) return false;
        return true;
    }

    public boolean acceptsBodyContacts() {
        return agent != null && phase != Phase.GETUP && !navigationLanding();
    }

    public boolean hasPendingBodyContact() { return bodyContact; }

    BodyContacts.Part[] contactParts() {
        NmSystem.PartShape[] shapes = nm.contactShapes;
        float[] transforms = new float[shapes.length * 7];
        float[] linear = new float[3], angular = new float[3];
        nm.check(L.nm_agent_get_part_transforms(agent, transforms, shapes.length), "contact transforms");
        BodyContacts.Part[] parts = new BodyContacts.Part[shapes.length];
        for (int i = 0; i < shapes.length; i++) {
            int offset = i * 7;
            NmSystem.PartShape shape = shapes[i];
            double[] center = toMc(new double[]{transforms[offset], transforms[offset + 1], transforms[offset + 2]});
            double[] rotation = {transforms[offset + 3], transforms[offset + 4], transforms[offset + 5], transforms[offset + 6]};
            double[] axis = dirToMc(M.rot(rotation, new double[]{0, shape.halfLength(), 0}));
            nm.check(L.nm_agent_get_part_velocity(agent, i, linear, angular), "contact velocity");
            parts[i] = new BodyContacts.Part(i, vec(center), vec(axis),
                    new V3(linear[0], linear[2], -linear[1]), new V3(angular[0], angular[2], -angular[1]), shape);
        }
        return parts;
    }

    double inverseContactMass() { return nm.inverseBodyMass; }

    void applyBodyContact(int part, V3 point, V3 impulse) {
        // A jointed part transmits some momentum through the body, even when the contact is on a hand or foot.
        double local = BodyContacts.LOCAL_IMPULSE_SHARE;
        double bulk = (1 - local) * nm.inverseBodyMass;
        nm.check(L.nm_agent_apply_impulse(agent, part, f(toNm(new double[]{point.x, point.y, point.z})),
                new float[]{(float) (impulse.x * local), (float) (-impulse.z * local), (float) (impulse.y * local)}),
                "body contact impulse");
        nm.check(L.nm_agent_add_velocity(agent,
                new float[]{(float) (impulse.x * bulk), (float) (-impulse.z * bulk), (float) (impulse.y * bulk)}),
                "body contact momentum");
        bodyContact = true;
    }

    private static V3 vec(double[] v) { return new V3(v[0], v[1], v[2]); }

    // ------------------------------------------------------------------ state

    public boolean settledStanding() { return L.nm_agent_is_settled(agent) == 1; }
    public boolean balancing() { return L.nm_agent_is_balancing(agent) == 1 && L.nm_agent_has_fallen(agent) == 0; }
    public boolean fallen() { return L.nm_agent_has_fallen(agent) == 1; }
    public boolean taskRunning() { return L.nm_agent_task_running(agent) == 1; }
    public boolean shouldGetUp(float after) { return phase == Phase.ACTIVE && L.nm_agent_should_get_up(agent, after) == 1; }

    public boolean uprightAt(double floorY) {
        double hips = hipsMc()[1];
        return hips - floorY >= 0.52 && hips - floorY <= 0.95 && headMc()[1] - hips >= 0.58;
    }

    public boolean movingSlowly(double speed) {
        nm.check(L.nm_agent_get_com(agent, null, velocity), "body speed");
        return velocity[0] * velocity[0] + velocity[1] * velocity[1] + velocity[2] * velocity[2] <= speed * speed;
    }

    public double healthRatio() { return M.clamp(health / 200, 0, 1); }

    public void updateLivingHealth(double health) {
        this.health = health;
        if (phase != Phase.DEAD && L.nm_agent_is_dead(agent) == 1) {
            nm.check(L.nm_agent_set_dead(agent, 0), "keep the living host awake");
        }
    }
    public boolean getUpDone() { return phase == Phase.GETUP && getupElapsed >= getupDuration; }

    /** Which get-up is playing: GTA IV's clip ("front"/"back") or our own keyframes. */
    public String getUpName() {
        if (rise != null) return rise.clip() == GetUpClips.FRONT ? "gta get_up" : "gta get_up_back";
        return getupProne ? "own prone" : "own supine";
    }

    private double getUpClipDuration() { return rise != null ? nm.clips.duration[rise.clip()] : GETUP_TIME; }

    private double[][] getUpFrame(double t) {
        double[][] frame = rise != null ? nm.clips.at(rise, t)
                : McRig.getUpPose(getupProne, Math.min(1, t / GETUP_TIME), getupHips, groundZ, getupYaw);
        if (getupStand == null) return frame;
        double blend = M.smoothstep(getUpClipDuration() - 0.40, getUpClipDuration(), t);
        return blend > 0 ? McRig.blend(frame, getupStand, blend) : frame;
    }
    /** Minecraft body yaw the get-up clip ends facing. */
    public float getUpMcYaw() {
        return getupStand == null ? (float) -Math.toDegrees(getupYaw) : getupStandYaw;
    }

    public String check() {
        byte[] buf = new byte[2048];
        L.nm_agent_check(agent, buf, buf.length);
        return NmSystem.cstr(buf);
    }

    public String feedback() {
        StringBuilder sb = new StringBuilder();
        byte[] buf = new byte[128];
        int[] slot = new int[1];
        float[] v = new float[1];
        int n = L.nm_agent_feedback_count(agent);
        for (int i = 0; i < n; i++) {
            L.nm_agent_feedback_get(agent, i, buf, buf.length, slot, v);
            sb.append(NmSystem.cstr(buf)).append(' ');
        }
        return sb.toString().trim();
    }

    public void setStrength(double strength) {
        this.strength = (float) strength;
        nm.check(L.nm_agent_set_strength(agent, this.strength), "body strength");
    }

    public void setBurning(boolean burning) {
        if (L.nm_agent_is_burning(agent) == 1) {
            nm.check(L.nm_agent_set_on_fire(agent, burning ? 1 : 0, (float) health), "update fire");
        } else if (burning) {
            nm.check(L.nm_agent_task_on_fire(agent, world, (float) health), "start fire");
        }
    }

    public void startHighFall() {
        L.nm_msg_send_text(agent, world, "bodyBalance start=false");
        nm.check(L.nm_agent_task_high_fall(agent, world, "*", 0), "high fall");
    }

    public void catchFall() {
        L.nm_msg_send_text(agent, world, "highFall start=false");
        nm.check(L.nm_agent_task_catch_fall(agent, "*"), "catch fall");
    }

    public double[] shoulderMc(boolean left) { return boneMc(left ? McRig.L_ARM : McRig.R_ARM); }

    public boolean holdingLedge() {
        return ledgeCaught && (M.len(M.sub(gripHand(McRig.L_HAND), leftGrip)) <= 0.17
                || M.len(M.sub(gripHand(McRig.R_HAND), rightGrip)) <= 0.17);
    }

    private void readGripParts() {
        nm.check(L.nm_agent_get_part_transforms(agent, gripParts, gripParts.length / 7), "read ledge contact");
    }

    private double[] gripHand(int hand) {
        int at = nm.map[hand] * 7;
        return toMc(new double[]{gripParts[at], gripParts[at + 1], gripParts[at + 2]});
    }

    /** Bone world frames in NM space (tests). */
    double[][] bonePose() { return bones; }

    private double[] boneMc(int bone) {
        double[] b = bones[bone];
        return toMc(new double[]{b[0], b[1], b[2]});
    }

    public void braceHand(double[] point, double[] normal, boolean left) {
        String slot = left ? "pos2" : "pos1";
        String side = left ? "normalL" : "normalR";
        double[] palm = M.add(point, M.mul(normal, 0.04));
        double[] p = M.mul(toNm(palm), 1.0 / nm.scale);
        double[] n = dirToNm(normal);
        String message = "grab start=true justbrace=true useLeft=" + left + " useRight=" + !left
                + " grabDist=1.18 reachAngle=2.12 oneSideReachAngle=0.02 armStiffness=14"
                + " " + slot + "=" + p[0] + "," + p[1] + "," + p[2]
                + " " + side + "=" + n[0] + "," + n[1] + "," + n[2];
        nm.check(L.nm_msg_send_text(agent, world, message), "brace hand on block");
    }

    /** Turn the existing loose pose towards the lip, retaining its world-space linear momentum. */
    public void turnForLedge(double[] outward) {
        double[] goal = dirToNm(M.mul(outward, -1));
        double[] root = bones[McRig.HIPS];
        double[] forward = M.rot(new double[]{root[3], root[4], root[5], root[6]}, new double[]{0, -1, 0});
        double angle = Math.atan2(M.cross(forward, goal)[2], M.dot(forward, goal));
        if (Math.abs(angle) < 0.22) return;
        double[] rotation = McRig.qz(M.clamp(angle, -0.76, 0.76));
        double[] centre = {root[0], root[1], root[2]};
        int parts = nm.contactShapes.length;
        float[] transforms = new float[parts * 7], states = new float[parts * 13], angular = new float[3];
        nm.check(L.nm_agent_get_part_transforms(agent, transforms, parts), "ledge turn pose");
        for (int i = 0; i < parts; i++) {
            int from = i * 7, to = i * 13;
            double[] position = {transforms[from], transforms[from + 1], transforms[from + 2]};
            double[] pose = {transforms[from + 3], transforms[from + 4], transforms[from + 5], transforms[from + 6]};
            double[] moved = M.add(centre, M.rot(rotation, M.sub(position, centre)));
            double[] turned = M.qMul(rotation, pose);
            nm.check(L.nm_agent_get_part_velocity(agent, i, velocity, angular), "ledge turn velocity");
            for (int axis = 0; axis < 3; axis++) {
                states[to + axis] = (float) moved[axis];
                states[to + 7 + axis] = velocity[axis];
                states[to + 10 + axis] = angular[axis];
            }
            for (int axis = 0; axis < 4; axis++) states[to + 3 + axis] = (float) turned[axis];
        }
        nm.check(L.nm_agent_set_part_states(agent, states, parts), "turn towards a ledge");
        readPose();
    }

    /** Limit separation only while the hands are closing on a nearby ledge. */
    public void approachLedge(double[] edge, double[] outward) {
        double[] motion = motionMc();
        double separation = M.dot(M.sub(hipsMc(), edge), outward);
        double normalSpeed = M.dot(motion, outward);
        double targetSpeed = M.clamp((0.43 - separation) * 5, -1.5, 0.15);
        double adjustment = M.clamp(targetSpeed - normalSpeed, -2.1, 0);
        double braking = M.clamp(-2.7 - motion[1], 0, 0.85);
        if (adjustment < 0 || braking > 0) {
            double[] correction = M.add(M.mul(outward, adjustment), new double[]{0, braking, 0});
            nm.check(L.nm_agent_add_velocity(agent, f(dirToNm(correction))), "reach towards a ledge");
        }
    }

    public void grab(double[] left, double[] right, double[] normal, float seconds) {
        L.nm_msg_send_text(agent, world, "highFall start=false");
        // Give short fitted arms time to close on a reachable edge during the Minecraft fall.
        double braking = Math.max(0, -1.8 - verticalSpeed());
        if (braking > 0) L.nm_agent_add_velocity(agent, new float[]{0, 0, (float) braking});
        leftGrip = left.clone();
        rightGrip = right.clone();
        ledgeCaught = false;
        nm.check(L.nm_agent_task_grab(agent, world, holdPoint(left, normal), holdPoint(right, normal), seconds), "grab");
        nm.check(L.nm_msg_send_text(agent, world, "grab justbrace=false pullUpStrengthLeft=0.55 pullUpStrengthRight=0.55 pullUpTime=0.22"),
                "tune ledge hold");
    }

    private float[] holdPoint(double[] point, double[] normal) {
        double[] p = toNm(point), n = dirToNm(normal);
        return new float[]{(float) p[0], (float) p[1], (float) p[2], (float) n[0], (float) n[1], (float) n[2]};
    }

    public void supportHangingWeight(double edgeY) {
        // Give the fitted arms time to take the hanging load without stretching out of the rendered rig.
        double below = edgeY - hipsMc()[1];
        double desired = M.clamp((below - 1.04) * 7, -2.0, 1.4);
        double assist = M.clamp(desired - verticalSpeed(), 0, 1.0);
        if (assist > 0) nm.check(L.nm_agent_add_velocity(agent, new float[]{0, 0, (float) assist}), "take the ledge load");
    }

    public void releaseGrab() {
        ledgeCaught = false;
        leftGrip = rightGrip = null;
        L.nm_msg_send_text(agent, world, "grab start=false");
    }

    public boolean grabbed() {
        byte[] name = new byte[64];
        int[] slot = new int[1];
        int count = L.nm_agent_feedback_count(agent);
        for (int i = 0; i < count; i++) {
            L.nm_agent_feedback_get(agent, i, name, name.length, slot, null);
            if (slot[0] == 12 && NmSystem.cstr(name).contains("ArmGrab") && leftGrip != null) {
                ledgeCaught = true;
                readGripParts();
                return true;
            }
        }
        return false;
    }

    public double[] motionMc() {
        nm.check(L.nm_agent_get_part_velocity(agent, 0, velocity, null), "pelvis velocity");
        return new double[]{velocity[0], velocity[2], -velocity[1]};
    }

    public double verticalSpeed() {
        nm.check(L.nm_agent_get_part_velocity(agent, 0, velocity, null), "pelvis velocity");
        return velocity[2];
    }

    public void startBrace() {
        nm.check(L.nm_agent_task_brace(agent, world, "*"), "brace");
    }

    public void controlBrace(double[] center, double[] heading, double[] hit) {
        double[] p = toNm(center), forward = dirToNm(heading);
        float x = (float) forward[0], y = (float) forward[1];
        float[] matrix = {y, -x, 0, x, y, 0, 0, 0, 1, (float) p[0], (float) p[1], (float) p[2]};
        nm.check(L.nm_agent_task_brace_control(agent, world, matrix, f(toNm(hit)), null), "brace control");
    }

    public void stopBrace() {
        L.nm_msg_send_text(agent, world, "braceForImpact start=false");
    }

    public double vehicleImpact(int agility) {
        float[] damage = new float[1];
        int[] box = new int[1];
        int hit = nm.check(L.nm_agent_car_hit(agent, world, (float) health, agility, 0, damage, box), "vehicle contact");
        return hit == 1 && box[0] == 0 ? damage[0] : 0;
    }

    public void startWalking() {
        L.nm_agent_task_balance(agent, world, "*", null);
    }

    public void walk(double dx, double dz, double speed) {
        // Camera angle zero faces +Y in NM, which is -Z in Minecraft.
        double length = Math.hypot(dx, dz);
        if (length < 1e-6) {
            stopWalking();
            return;
        }
        float heading = (float) Math.atan2(-dx, -dz);
        double[] hip = bones[McRig.HIPS];
        double[] forward = M.rot(new double[]{hip[3], hip[4], hip[5], hip[6]}, new double[]{0, -1, 0});
        double alignment = (forward[0] * dx - forward[1] * dz) / length;
        double effort = 0.42 + 0.58 * M.clamp((alignment + 0.15) / 1.10, 0, 1);
        speed *= effort;
        nm.check(L.nm_agent_set_stick(agent, 1, 0, (float) effort, heading), "walking input");

        // A small horizontal acceleration keeps the fitted biped at the mob's navigation speed.
        // Delirium's balancer still chooses the stance and foot placement.
        nm.check(L.nm_agent_get_com(agent, null, velocity), "walking velocity");
        double x = (speed * dx / length - velocity[0]) * 0.18;
        double y = (-speed * dz / length - velocity[1]) * 0.18;
        double scale = 0.22 / Math.max(0.22, Math.hypot(x, y));
        nm.check(L.nm_agent_add_velocity(agent, new float[]{(float) (x * scale), (float) (y * scale), 0}), "walking acceleration");
    }

    public void stopWalking() {
        nm.check(L.nm_agent_set_stick(agent, 0, 0, 0, 0), "stop walking input");
    }

    // ------------------------------------------------------------------ hits (all in MC world units)

    /** The NM part a ray hits (or passes closest to) and where; part in [0], point in the array. */
    /** Where the last melee / shot struck the body (MC world). */
    public double[] lastHit;

    public int aim(double[] fromMc, double[] dirMc, double[] pointMcOut) {
        float[] p = new float[3];
        int part = L.nm_agent_aim_hit(agent, f(toNm(fromMc)), f(dirToNm(M.norm(dirMc))), p);
        double[] mc = toMc(new double[]{p[0], p[1], p[2]});
        System.arraycopy(mc, 0, pointMcOut, 0, 3);
        lastHit = mc.clone();
        return part;
    }

    /** Drive the attacking arm while the live balancer takes the weight of the strike. */
    public void attackSwing(double[] target, double[] direction, boolean lunge, boolean left) {
        releaseIdleArms();
        double[] aim = M.mul(toNm(target), 1.0 / nm.scale);
        nm.check(L.nm_msg_send_text(agent, world, "pointArm start=true useLeftArm=" + left + " armStiffness=16 armDamping=0.80"
                + " armStraightness=1.05 pointSwingLimit=2.4 target=" + aim[0] + "," + aim[1] + "," + aim[2]), "swing the attacking arm");
        if (lunge) {
            double[] right = {-direction[2], 0, direction[0]};
            double[] point = M.add(chestMc(), M.mul(right, left ? -0.14 : 0.14));
            double[] impulse = M.mul(direction, imp(58));
            nm.check(L.nm_agent_apply_push(agent, f(toNm(point)), f(dirToNm(impulse))), "shift weight into the strike");
        }
    }

    public void stopAttackSwing() {
        nm.check(L.nm_msg_send_text(agent, world, "pointArm start=false"), "release the attacking arm");
    }

    /** A punch / kick / melee weapon blow on the part the attacker's look ray hits (GTA IV's melee reaction). */
    public int melee(double[] eyeMc, double[] lookMc, double impulseNs) {
        double[] at = new double[3];
        int part = aim(eyeMc, lookMc, at);
        double[] imp = M.mul(M.norm(lookMc), imp(impulseNs));
        L.nm_agent_task_melee_hit(agent, world, f(toNm(at)), f(dirToNm(imp)), f(toNm(eyeMc)), 0);
        return part;
    }

    /** GTA IV's melee flinch (TaskNMFlinch, MELEE set) from a threat at `fromMc`: the arms come up to cover. */
    public void flinch(double[] fromMc) {
        releaseIdleArms();
        nm.check(L.nm_agent_task_flinch(agent, world, "MELEE", f(toNm(fromMc))), "flinch");
    }

    /** A projectile hit: the shot reaction on the struck part plus its push. */
    public int shot(double[] fromMc, double[] velMc, double health, double pushNs) {
        return shot(fromMc, velMc, health, pushNs, false);
    }

    public int shot(double[] fromMc, double[] velMc, double health, double pushNs, boolean livingHost) {
        double[] at = new double[3];
        int part = aim(fromMc, velMc, at);
        double[] dir = M.norm(velMc);
        this.health = health;
        // Delirium considers a ped dead below 50. Minecraft owns the living host's death state.
        // A standing zombie first gets the stagger used by a dummy. Momentum can still knock it down.
        double minimumHealth = livingHost && !fallen() && headMc()[1] - hipsMc()[1] > 0.55 ? 150 : 50;
        float reactionHealth = (float) (phase != Phase.DEAD && health > 0 ? Math.max(minimumHealth, health) : health);
        if (phase != Phase.DEAD) {
            L.nm_agent_task_shot(agent, world, "*", part, f(toNm(at)), f(dirToNm(dir)), reactionHealth);
            keepHandsOffHeadWound(part);
        }
        L.nm_agent_apply_push(agent, f(toNm(at)), f(dirToNm(M.mul(dir, imp(pushNs)))));
        return part;
    }

    /**
     * A living host shot in the head keeps the rest of GTA IV's shot reaction but not its reach for the wound: GTA's
     * head hit kills (nm_set_headshot_kills), so the game never shows it, and on Minecraft's big head the hand reaching
     * the head joint (at the jaw) reads as clutching the neck.
     */
    private void keepHandsOffHeadWound(int part) {
        if (part == HEAD_PART && health > 0) L.nm_msg_send_text(agent, world, "shot reachForWound=false");
    }

    // ------------------------------------------------------------------ guns (GTA IV's weapon reactions)

    /** Delirium's head part (a hit there is a headshot). */
    public static final int HEAD_PART = 12;

    private static boolean shotForceMissing, shotgunMissing;

    /** The reaction health for a hit: a living host on its feet never reacts as if dying. */
    private float reactionHealth(double health, boolean livingHost, double minimumStanding) {
        if (phase == Phase.DEAD || health <= 0) return (float) Math.max(0, health);
        boolean standing = !fallen() && headMc()[1] - hipsMc()[1] > 0.55;
        return (float) Math.max(livingHost && standing ? minimumStanding : 50, health);
    }

    /**
     * One bullet: GTA IV's shot reaction with the weapon's taskparams set (PISTOL_WEAPON, SMG_WEAPON,
     * POWERFUL_WEAPON, "*") and bullet force (weaponinfo's, GTA's default 400), plus the bullet's push
     * `pushNs` on the struck part. A dead body only takes the push.
     */
    public int gunShot(double[] fromMc, double[] dirMc, double health, double pushNs, String set, double force,
                       boolean livingHost) {
        double[] at = new double[3];
        int part = aim(fromMc, dirMc, at);
        double[] dir = M.norm(dirMc);
        this.health = health;
        {   // a corpse too: health 0 gives GTA IV's dying shot reaction (it jerks, then goes limp again)
            float h = reactionHealth(health, livingHost, 120);
            float[] nAt = f(toNm(at)), nDir = f(dirToNm(dir));
            if (!shotForceMissing) {
                try {
                    L.nm_agent_task_shot_force(agent, world, set, part, nAt, nDir, h, (float) Math.max(1, force));
                } catch (UnsatisfiedLinkError e) {
                    shotForceMissing = true;
                }
            }
            if (shotForceMissing) L.nm_agent_task_shot(agent, world, set, part, nAt, nDir, h);
            keepHandsOffHeadWound(part);
        }
        L.nm_agent_apply_push(agent, f(toNm(at)), f(dirToNm(M.mul(dir, imp(pushNs)))));
        return part;
    }

    /**
     * A shotgun blast (or any pellets arriving in one tick): each pellet {fromX, fromY, fromZ, dirX, dirY, dirZ}
     * (MC world) on the part it strikes, as one reaction (GTA IV's TaskNMShotgun), each pellet pushing
     * `pushNsPerPellet`. Returns how many pellets struck a part.
     */
    public int gunShotgun(List<double[]> pellets, double health, double pushNsPerPellet, String set, double force,
                          boolean livingHost) {
        if (pellets.isEmpty()) return 0;
        if (pellets.size() == 1 || shotgunMissing || phase == Phase.DEAD) {
            for (double[] p : pellets) {
                double[] from = {p[0], p[1], p[2]}, dir = {p[3], p[4], p[5]};
                if (phase == Phase.DEAD || pellets.size() == 1) gunShot(from, dir, health, pushNsPerPellet, set, force, livingHost);
                else {
                    double[] at = new double[3];
                    aim(from, dir, at);
                    L.nm_agent_apply_push(agent, f(toNm(at)), f(dirToNm(M.mul(M.norm(dir), imp(pushNsPerPellet)))));
                }
            }
            if (phase != Phase.DEAD && pellets.size() > 1) {
                double[] p = pellets.get(pellets.size() - 1);
                gunShot(new double[]{p[0], p[1], p[2]}, new double[]{p[3], p[4], p[5]}, health, 0, set, force, livingHost);
            }
            return pellets.size();
        }
        this.health = health;
        float[] hits = new float[pellets.size() * 7];
        double[] at = new double[3];
        for (int i = 0; i < pellets.size(); i++) {
            double[] p = pellets.get(i);
            double[] from = {p[0], p[1], p[2]}, dir = M.norm(new double[]{p[3], p[4], p[5]});
            int part = aim(from, dir, at);
            double[] nAt = toNm(at), nDir = dirToNm(dir);
            int o = i * 7;
            hits[o] = part;
            for (int k = 0; k < 3; k++) {
                hits[o + 1 + k] = (float) nAt[k];
                hits[o + 4 + k] = (float) nDir[k];
            }
        }
        float h = reactionHealth(health, livingHost, 120);
        try {
            nm.check(L.nm_agent_task_shotgun(agent, world, set, hits, pellets.size(), h, (float) Math.max(1, force)), "shotgun blast");
            for (int i = 0; i < pellets.size(); i++) {
                if ((int) hits[i * 7] == HEAD_PART) {
                    keepHandsOffHeadWound(HEAD_PART);
                    break;
                }
            }
        } catch (UnsatisfiedLinkError e) {
            shotgunMissing = true;
            return gunShotgun(pellets, health, pushNsPerPellet, set, force, livingHost);
        }
        for (int i = 0; i < pellets.size(); i++) {
            int o = i * 7;
            float[] nAt = {hits[o + 1], hits[o + 2], hits[o + 3]};
            double[] dir = dirToMc(new double[]{hits[o + 4], hits[o + 5], hits[o + 6]});
            L.nm_agent_apply_push(agent, nAt, f(dirToNm(M.mul(dir, imp(pushNsPerPellet)))));
        }
        return pellets.size();
    }

    /** A shove (or a body bump) at a point, then the game's balance task so it staggers on its own. */
    public void shove(double[] atMc, double[] impulseMc, double[] lookAtMc) {
        double[] at = atMc != null ? atMc : chestMc();
        L.nm_agent_apply_push(agent, f(toNm(at)), f(dirToNm(imp(impulseMc))));
        L.nm_agent_task_balance(agent, world, health < 140 ? "WEAK" : "*", lookAtMc != null ? f(toNm(lookAtMc)) : null);
    }

    public void explosion(double[] atMc, double radius, double speed) {
        L.nm_agent_task_explosion(agent, world, f(toNm(atMc)), (float) radius, (float) speed);
    }

    public double[] chestMc() {
        return toMc(new double[]{bones[McRig.SPINE2][0], bones[McRig.SPINE2][1], bones[McRig.SPINE2][2]});
    }

    /** Killed: limp, never gets up (the guide's kill recipe). */
    public void die() {
        releaseIdleArms();
        if (leftGrip != null) releaseGrab();
        cancelNavigationLanding();
        cancelGetUp();
        health = 0;
        L.nm_agent_task_stop(agent);
        L.nm_msg_send_text(agent, world, "stopAllBehaviours");
        L.nm_agent_set_dead(agent, 1);
        L.nm_agent_task_relax(agent, -1, -1);
        phase = Phase.DEAD;
    }

    // ------------------------------------------------------------------ get-up (our clip, the body keyframed on it)

    public void startGetUp() { startGetUp(null, Float.NaN); }

    public void startGetUp(double[] feetMc) { startGetUp(feetMc, Float.NaN); }

    /** Play the clip on the collision surface and plant its final stance at the approved feet. */
    public void startGetUp(double[] feetMc, float facing) {
        releaseIdleArms();
        float[] head = new float[3];
        int[] faceUp = new int[1];
        L.nm_agent_get_lying(agent, head, faceUp);
        getupProne = faceUp[0] == 0;
        double fx = getupProne ? head[0] : -head[0], fy = getupProne ? head[1] : -head[1];
        if (Math.hypot(fx, fy) < 1e-3) { fx = 0; fy = -1; }
        getupYaw = Math.atan2(fx, -fy);          // facing (sin, -cos) after a yaw about +Z from -Y
        getupHips = new double[]{bones[McRig.HIPS][0], bones[McRig.HIPS][1]};
        double low = 1e9;
        for (int j = 0; j < McRig.BONES; j++) low = Math.min(low, bones[j][2] - McRig.THICK[j]);
        double[] feet = feetMc != null ? toNm(feetMc) : null;
        groundZ = feet != null ? feet[2] : low;
        rise = nm.clips != null ? nm.clips.start(bones, groundZ) : null;
        if (rise != null) getupYaw = rise.yaw();
        getupStandYaw = Float.isFinite(facing) ? facing : (float) -Math.toDegrees(getupYaw);
        getupStand = feet != null ? McRig.bipedPose(new double[]{feet[0], feet[1], groundZ + 0.75},
                getupStandYaw, 0, 0, 0) : null;
        getupFrom = bones;
        // Pick the duration once per attempt, from the living host's current health.
        getupDuration = feetMc != null ? M.lerp(WOUNDED_GETUP_SECONDS, HEALTHY_GETUP_SECONDS, healthRatio())
                : getUpClipDuration();
        getupElapsed = 0;
        phase = Phase.GETUP;
        L.nm_agent_task_stop(agent);
        L.nm_msg_send_text(agent, world, "stopAllBehaviours");
        L.nm_agent_keyframe(agent, "fb", 1);
    }

    /** Release the current frame to the solver without rewinding the rise or changing its pose. */
    public void cancelGetUp() {
        if (phase != Phase.GETUP) return;
        nm.check(L.nm_agent_keyframe(agent, "fb", 0), "release the get-up pose");
        nm.check(L.nm_rig_incoming(rig, agent, null), "clear the get-up target");
        phase = Phase.ACTIVE;
        getupFrom = null;
        getupStand = null;
    }

    /**
     * The old agent still counts as fallen after the clip. Keep the clip's last physical pose
     * when rebuilding the agent so the balancer can resume from the same frame.
     */
    public void finishGetUpAndBalance() {
        rebuildAndBalance(getUpFrame(getUpClipDuration()), null);
        phase = Phase.ACTIVE;
        getupFrom = null;
        getupStand = null;
    }

    public void resumeWalking() {
        if (fallen()) {
            double[][] previous = new double[bones.length][];
            double[] movement = dirToNm(M.mul(motionMc(), DT));
            for (int i = 0; i < bones.length; i++) {
                previous[i] = bones[i].clone();
                for (int axis = 0; axis < 3; axis++) previous[i][axis] -= movement[axis];
            }
            rebuildAndBalance(bones, previous);
        } else if (!balancing()) {
            startWalking();
        }
    }

    private void rebuildAndBalance(double[][] pose, double[][] previous) {
        L.nm_rig_destroy(rig);
        rig = null;
        L.nm_agent_destroy(agent);
        agent = null;
        createAgent(pose, previous);
        setStrength(strength);
        L.nm_agent_task_balance(agent, world, health < 140 ? "WEAK" : "*", null);
    }

    public void destroy() {
        if (rig != null) { L.nm_rig_destroy(rig); rig = null; }
        if (agent != null) { L.nm_agent_destroy(agent); agent = null; }
        if (world != null) { L.nm_world_destroy(world); world = null; }
    }
}
