package dev.ragdoll.forge.body;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.pose.M;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.IdentityHashMap;
import java.util.Map;

/** Server-owned point grips for the gravity gun. No grip is saved with an entity. */
public final class GravityGun {
    private static final double REACH = 24;
    private static final double MAX_HELD_DISTANCE = 40;
    private static final double HOLD_DISTANCE = 2.7;
    private static final double PUSH_SPEED = 52;
    private static final double MAX_SWING_SPEED = 28;
    private static final DustParticleOptions BEAM = new DustParticleOptions(new Vector3f(.24f, .78f, 1), .8f);
    private static final Map<Player, Grip> HOLDERS = new IdentityHashMap<>();
    private static final Map<Entity, Grip> HELD = new IdentityHashMap<>();

    private GravityGun() {}

    public enum Action { GRAB, DROP, PUSH }

    record Pick(Entity target, Wounds.Entry hit) {}

    private static final class Grip {
        final Player owner;
        final Entity target;
        final NmBody body;
        final int part;
        final double[] local;
        Vec3 lastAim;
        Vec3 swingVelocity = Vec3.ZERO;
        boolean obstructed;

        Grip(Player owner, Entity target, NmBody body, Wounds.Entry hit) {
            this.owner = owner;
            this.target = target;
            this.body = body;
            part = hit.part();
            local = hit.local();
            lastAim = aimAnchor(owner);
        }

        Vec3 attachment() {
            return point(body, part, local);
        }

        void sampleSwing(Vec3 aim) {
            Vec3 velocity = aim.subtract(lastAim).scale(20);
            velocity = velocity.scale(Math.min(1, MAX_SWING_SPEED / Math.max(1, velocity.length())));
            swingVelocity = swingVelocity.lerp(velocity, .65);
            lastAim = aim;
        }
    }

    public static boolean use(Player player, Action action) {
        if (!(player.level() instanceof ServerLevel level)) return false;
        Grip grip = HOLDERS.get(player);
        if (action != Action.GRAB) {
            if (grip == null) return false;
            try {
                if (canUse(player) && grip.target.isAlive() && player.level() == grip.target.level()
                        && (grip.body.severedMask() & (1 << grip.part)) == 0
                        && player.getEyePosition().distanceTo(grip.attachment()) <= MAX_HELD_DISTANCE) {
                    propel(grip, action == Action.PUSH);
                    level.playSound(null, player.blockPosition(), action == Action.PUSH
                            ? SoundEvents.TRIDENT_THROW : SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, .6f, 1.2f);
                }
            } finally {
                release(grip);
            }
            return true;
        }
        if (grip != null || !canUse(player) || player.getCooldowns().isOnCooldown(RagdollForge.GRAVITY_GUN.get())) return false;
        // Consume attempts too so misses and repeated packets are bounded.
        player.getCooldowns().addCooldown(RagdollForge.GRAVITY_GUN.get(), 4);
        Pick pick = pick(player);
        if (pick == null || isHeld(pick.target())
                || pick.target() instanceof RagdollEntity ragdoll && !ragdoll.leadData().isEmpty()) return false;
        NmBody body = pick.target() instanceof RagdollEntity ragdoll ? ragdoll.physicsBody()
                : BodyManager.gravityBody((Mob) pick.target(), level);
        if (body == null) return false;
        Vec3 at = point(body, pick.hit().part(), pick.hit().local());
        if (!body.startGravityGrip(pick.hit().part(), HostEnvironment.xyz(at))) return false;
        Grip started = new Grip(player, pick.target(), body, pick.hit());
        HOLDERS.put(player, started);
        HELD.put(pick.target(), started);
        level.playSound(null, player.blockPosition(), SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.PLAYERS, .65f, 1.55f);
        return true;
    }

    private static void propel(Grip grip, boolean push) {
        Vec3 motion = HostEnvironment.vector(grip.body.motionMc());
        if (push) {
            double share = Math.min(.22, 5 / Math.max(1, motion.length()));
            Vec3 velocity = grip.owner.getLookAngle().scale(PUSH_SPEED).add(motion.scale(share));
            grip.body.launch(HostEnvironment.xyz(velocity));
            return;
        }
        Vec3 aim = aimAnchor(grip.owner);
        if (aim.distanceToSqr(grip.lastAim) > .0025) grip.sampleSwing(aim);
        if (!grip.obstructed && grip.swingVelocity.lengthSqr() > .5) {
            Vec3 velocity = motion.lerp(grip.swingVelocity, .68);
            grip.body.launch(HostEnvironment.xyz(velocity));
        }
    }

    static Pick pick(Player player) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = clip(player, eye, eye.add(player.getLookAngle().scale(REACH))).getLocation();
        Pick closest = null;
        double distance = eye.distanceToSqr(end);
        for (Entity target : player.level().getEntities(player, new AABB(eye, end).inflate(2),
                candidate -> candidate.isAlive() && !candidate.isPassenger() && !candidate.isSpectator()
                        && (candidate instanceof RagdollEntity ragdoll && ragdoll.physicsBody() != null
                        || candidate instanceof Mob mob && BodyManager.isHost(mob)))) {
            var hit = Wounds.entry(BodyManager.bloodPose(target), eye, end, HostTypes.size(target));
            if (hit == null) continue;
            double at = eye.distanceToSqr(HostEnvironment.vector(hit.world()));
            if (at < distance) {
                closest = new Pick(target, hit);
                distance = at;
            }
        }
        return closest;
    }

    public static boolean isHeld(Entity target) {
        return HELD.containsKey(target);
    }

    /** Called before the target's native step, after its terrain has been refreshed. */
    public static boolean update(Entity target, NmBody body) {
        Grip grip = HELD.get(target);
        if (grip == null) return false;
        Player player = grip.owner;
        if (!canUse(player) || player.level() != target.level()) {
            release(grip);
            return false;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 at = grip.attachment();
        double distance = eye.distanceTo(at);
        if (distance > MAX_HELD_DISTANCE || target.isPassenger()
                || (body.severedMask() & (1 << grip.part)) != 0) {
            release(grip);
            return false;
        }
        grip.obstructed = clip(player, eye, at).getLocation().distanceTo(eye) < distance - .2;
        Vec3 wanted = aimAnchor(player);
        grip.sampleSwing(wanted);
        if (!body.moveGravityGrip(HostEnvironment.xyz(wanted))) {
            release(grip);
            return false;
        }
        if (target.tickCount % 2 == 0 && target.level() instanceof ServerLevel level) {
            Vec3 muzzle = eye.add(player.getLookAngle().scale(.48)).add(0, -.23, 0);
            int particles = Math.max(5, Math.min(12, (int) Math.ceil(distance)));
            for (int i = 1; i <= particles; i++) {
                Vec3 mote = muzzle.lerp(at, i / (double) particles);
                level.sendParticles(BEAM, mote.x, mote.y, mote.z, 1, 0, 0, 0, 0);
            }
        }
        return true;
    }

    static void releaseBy(Player player) {
        Grip grip = HOLDERS.get(player);
        if (grip != null) release(grip);
    }

    public static void releaseTarget(Entity target) {
        Grip grip = HELD.get(target);
        if (grip != null) release(grip);
    }

    private static void release(Grip grip) {
        HOLDERS.remove(grip.owner, grip);
        HELD.remove(grip.target, grip);
        grip.body.stopGravityGrip();
        if (grip.target instanceof Mob mob) BodyManager.gravityReleased(mob, grip.body);
    }

    private static boolean canUse(Player player) {
        return player.isAlive() && !player.isSpectator() && player.getMainHandItem().is(RagdollForge.GRAVITY_GUN.get());
    }

    private static BlockHitResult clip(Player player, Vec3 from, Vec3 to) {
        return player.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
    }

    private static Vec3 aimAnchor(Player player) {
        Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
        Vec3 target = eye.add(look.scale(HOLD_DISTANCE));
        BlockHitResult hit = clip(player, eye, target);
        if (hit.getType() == HitResult.Type.MISS) return target;
        double room = Math.max(0, eye.distanceTo(hit.getLocation()) - .35);
        return eye.add(look.scale(room));
    }

    private static Vec3 point(NmBody body, int part, double[] local) {
        double[] pose = body.renderState();
        int offset = part * 7;
        double[] q = {pose[offset + 3], pose[offset + 4], pose[offset + 5], pose[offset + 6]};
        double[] rotated = M.rot(q, M.mul(local, body.size().part(part)));
        return new Vec3(pose[offset] + rotated[0], pose[offset + 1] + rotated[1], pose[offset + 2] + rotated[2]);
    }
}
