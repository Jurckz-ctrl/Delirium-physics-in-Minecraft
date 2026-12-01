package dev.ragdoll.body;

import dev.ragdoll.RagdollMod;
import dev.ragdoll.entity.RagdollEntity;
import dev.ragdoll.nm.BodyContacts;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.nm.NmSystem;
import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.pose.M;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Arm;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;

import java.nio.file.Path;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Drives living humanoids with Delirium, retaining the mob's vanilla goals, health and lifecycle. */
public final class BodyManager {
    private BodyManager() {}

    public static final Set<EntityType<?>> HOST_TYPES = Set.of(EntityType.ZOMBIE);
    // impulses in N s (kg m/s). The guide: 60 is a solid shove, 200 knocks most people down.
    public static final double PUNCH_BASE = 35, PUNCH_PER_DAMAGE = 6, SPRINT_BONUS = 40;
    public static final double ARROW_PUSH_PER_SPEED = 0.8;     // * projectile speed (blocks/s)
    public static final double BUMP_IMPULSE = 30, BUMP_MIN_SPEED = 2.5;
    public static final int BUMP_COOLDOWN = 50, TERRAIN_INTERVAL = 5;
    private static final int RECOVERY_STILL_TICKS = 35;
    private static final int LEDGE_REACH_TICKS = 10, LEDGE_HANG_TICKS = 22;
    private static final int ATTACK_SWING_TICKS = 6, ATTACK_BALANCE_TICKS = 15;
    private static final double CORPSE_LAUNCH_VERTICAL = 0.48, CORPSE_LAUNCH_HORIZONTAL = 0.28;
    private static final int HEALTHY_GETUP_WAIT_TICKS = 32, WOUNDED_GETUP_WAIT_TICKS = 56;

    private enum Air { NONE, LAUNCHED, HIGH_FALL, REACHING, HANGING, CATCH_FALL }
    private enum StepWalk { NONE, BALANCE, GUIDED }

    static final class Host {
        final MobEntity mob;
        final NmBody body;
        int terrainTimer, reactionTick, stableTicks, slowWalkTicks, airTick, braceTick, vehicleHitTick = -20;
        int walkResumeAt, playerContactUntil, lowStepUntil;
        int handSupportUntil, handSupportReadyAt;
        int attackSwingUntil, attackBalanceUntil;
        boolean locomotion, walking, guided, airborneGuidance, burning, bracing, triedGrab;
        double guidedHipHeight;
        double launchHipHeight = Double.NaN;
        Vec3d lastFeet;
        Vec3d riseFeet;
        ArrowImpact lethalArrow;
        Air air = Air.NONE;
        HostEnvironment.Ledge ledge;
        HostEnvironment.HandSupport handSupport;
        Entity vehicle;

        Host(MobEntity mob, NmBody body) {
            this.mob = mob;
            this.body = body;
            lastFeet = mob.getPos();
        }

        void releaseHandSupport() {
            if (handSupport == null) return;
            body.releaseGrab();
            handSupport = null;
        }

        void releaseLedge() {
            if (ledge == null) return;
            body.releaseGrab();
            ledge = null;
        }

        void stopAttackSwing() {
            if (attackSwingUntil == 0) return;
            body.stopAttackSwing();
            attackSwingUntil = 0;
        }

        void react() {
            stopAttackSwing();
            attackBalanceUntil = 0;
            releaseHandSupport();
            if (ledge != null) {
                releaseLedge();
                air(Air.HIGH_FALL);
            }
            body.finishStepSupport();
            lowStepUntil = 0;
            body.cancelNavigationLanding();
            body.cancelGetUp();
            riseFeet = null;
            stableTicks = 0;
            body.resetGetUpWait();
            mob.getNavigation().stop();
            stopMovementInput(mob);
            if (walking) {
                body.stopWalking();
                walking = false;
            }
            locomotion = false;
            guided = false;
            airborneGuidance = false;
            reactionTick = body.ticks;
        }

        boolean followingLaunch() { return Double.isFinite(launchHipHeight); }

        void air(Air next) {
            air = next;
            airTick = body.ticks;
        }
    }

    private static final Map<MobEntity, Host> ACTIVE = new IdentityHashMap<>();
    // The golem adds its vertical velocity after the damage call has already spawned the corpse.
    private static final Map<MobEntity, RagdollEntity> GOLEM_CORPSES = new WeakHashMap<>();
    private static final Map<Entity, Integer> LAST_BUMP = new WeakHashMap<>();
    private static final Map<MobEntity, Integer> WALK_RETRY = new WeakHashMap<>();

    public static Path configDir() {
        return FabricLoader.getInstance().getConfigDir().resolve("activeragdoll");
    }

    /** Delirium, or null (and logged once) when it can't run here. */
    public static NmSystem nm() {
        if (NmSystem.failure() != null) return null;
        try {
            return NmSystem.get(configDir());
        } catch (RuntimeException e) {
            RagdollMod.LOG.error("Delirium Physics could not start - ragdolls are off. Check config/activeragdoll", e);
            return null;
        }
    }

    public static void register() {
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if (entity instanceof MobEntity m) {
                GOLEM_CORPSES.remove(m);
                Host h = ACTIVE.remove(m);
                if (h != null) h.body.destroy();
            }
        });
        ServerTickEvents.END_WORLD_TICK.register(BodyManager::tickWorld);
        net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents.START_TRACKING.register((entity, player) -> {
            if (Wounds.has(entity)) Wounds.send(entity, List.of(player));
            if (entity instanceof MobEntity mob && isHost(mob) && mob.isAlive()) {
                try {
                    Host h = ensure(mob, player.getServerWorld(), true);
                    if (h != null) BodyIO.sendState(mob.getId(), h.body.renderState(), List.of(player));
                } catch (RuntimeException e) {
                    RagdollMod.LOG.error("Could not start physical rendering for {}", mob, e);
                }
            }
        });
    }

    static boolean isHost(Entity e) {
        return HOST_TYPES.contains(e.getType()) && e instanceof MobEntity m && !m.hasVehicle();
    }

    /** Moving carts and boats normally seat a mob the instant they touch it. */
    public static boolean blocksVehicleMount(Entity rider, Entity vehicle) {
        if (!(rider instanceof MobEntity mob) || !isHost(mob) || rider.getWorld().isClient
                || !HostEnvironment.isVehicle(vehicle) || nm() == null) return false;
        Host h = ACTIVE.get(mob);
        HostEnvironment.Vehicle box = HostEnvironment.vehicle(vehicle);
        return box.approaching(mob.getBoundingBox()) || (h != null && h.vehicle == vehicle);
    }

    public static boolean pauseAi(MobEntity mob) {
        if (mob.getWorld().isClient) return false;
        Host h = ACTIVE.get(mob);
        if (h == null || h.locomotion) return false;
        stopMovementInput(mob);
        return true;
    }

    public static boolean walkingOnStairs(MobEntity mob) {
        Host h = ACTIVE.get(mob);
        return h != null && h.body.usingStepSupport();
    }

    public static boolean walkInsteadOfJump(MobEntity mob, double x, double y, double z) {
        Host h = ACTIVE.get(mob);
        if (h == null || !h.locomotion || !(mob.getWorld() instanceof ServerWorld world)
                || mob.isTouchingWater() || mob.isInLava() || mob.isClimbing()) return false;
        HostEnvironment.Step step = HostEnvironment.stepAhead(world, mob, x, z);
        // MoveControl also tests the highest part of the current block, even on an open lower tread.
        return step.rises()
                || (step != HostEnvironment.Step.BLOCKED && y - mob.getY() <= HostEnvironment.lowStepHeight(mob)
                    && HostEnvironment.onStairTread(world, mob));
    }

    private static void stopMovementInput(MobEntity mob) {
        mob.setJumping(false);
        mob.setForwardSpeed(0);
        mob.setSidewaysSpeed(0);
        mob.setUpwardSpeed(0);
    }

    /** The host's actual health, scaled to Delirium's range. */
    private static double nmHealth(LivingEntity e) {
        return 200.0 * Math.max(0, e.getHealth()) / Math.max(1, e.getMaxHealth());
    }

    /** The mob's physical body, creating it if needed for the reaction. */
    static Host ensure(MobEntity mob, ServerWorld world) {
        return ensure(mob, world, false);
    }

    private static Host ensure(MobEntity mob, ServerWorld world, boolean locomotion) {
        Host h = ACTIVE.get(mob);
        if (h != null) return h;
        NmSystem nm = nm();
        if (nm == null) return null;
        double[] feet = {mob.getX(), mob.getY(), mob.getZ()};
        Vec3d v = mob.getVelocity();
        double armPitch = !locomotion && mob instanceof ZombieEntity ? -1.4 : 0;
        double vy = mob.isOnGround() ? 0 : v.y;
        NmBody body = NmBody.takeOver(nm, feet, mob.bodyYaw, mob.limbAnimator.getPos(),
                locomotion ? 0 : mob.limbAnimator.getSpeed(), armPitch, new double[]{v.x * 20, vy * 20, v.z * 20},
                BodyIO.collectTerrain(world, feet), mob.isBaby() ? BipedSize.BABY : BipedSize.ADULT);
        body.health = nmHealth(mob);
        body.setStrength(1 + 0.6 * mob.getAttributeValue(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE));
        h = new Host(mob, body);
        h.locomotion = locomotion;
        if (locomotion) body.startWalking();
        h.terrainTimer = TERRAIN_INTERVAL;
        ACTIVE.put(mob, h);
        return h;
    }

    // ------------------------------------------------------------------ tick

    // A server player's getVelocity() is about zero (the client moves it): measure it from its moves.
    private static final Map<PlayerEntity, Vec3d> LAST_POS = new WeakHashMap<>();
    private static final Map<PlayerEntity, Vec3d> PLAYER_VEL = new WeakHashMap<>();

    /** A player's velocity in blocks per tick, from where it was last tick. */
    public static Vec3d velocity(PlayerEntity p) {
        return PLAYER_VEL.getOrDefault(p, Vec3d.ZERO);
    }

    private static void trackPlayers(ServerWorld world) {
        for (ServerPlayerEntity p : world.getPlayers()) {
            Vec3d now = p.getPos(), last = LAST_POS.put(p, now);
            Vec3d d = last == null ? Vec3d.ZERO : now.subtract(last);
            PLAYER_VEL.put(p, d.lengthSquared() > 4 ? Vec3d.ZERO : d);   // a teleport isn't a move
        }
    }

    /**
     * Players near `area` as moving boxes for a body's world: {centre, half size, velocity in blocks/s}
     * (MC world), so walking into a ragdoll pushes it with your body.
     */
    public static List<double[]> playerBoxes(ServerWorld world, Box area) {
        List<double[]> out = new java.util.ArrayList<>();
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (p.isSpectator() || !p.getBoundingBox().intersects(area)) continue;
            Box b = p.getBoundingBox();
            Vec3d v = velocity(p).multiply(20);
            Vec3d c = b.getCenter();
            out.add(new double[]{c.x, c.y, c.z, b.getXLength() / 2, b.getYLength() / 2, b.getZLength() / 2, v.x, v.y, v.z});
        }
        return out;
    }

    private static void tickWorld(ServerWorld world) {
        if (nm() == null) return;
        trackPlayers(world);
        discoverHosts(world);
        bumps(world);
        List<Host> hosts = new java.util.ArrayList<>();
        List<NmBody> bodies = new java.util.ArrayList<>();
        for (Host h : List.copyOf(ACTIVE.values())) {
            MobEntity mob = h.mob;
            if (mob.getWorld() != world || ACTIVE.get(mob) != h) continue;
            if (!mob.isAlive() || !isHost(mob) || !world.shouldTickEntity(mob.getBlockPos())
                    || mob.getPos().squaredDistanceTo(h.lastFeet) > 36) {
                release(h);
                continue;
            }
            hosts.add(h);
            bodies.add(h.body);
        }
        List<? extends RagdollEntity> ragdolls = world.getEntitiesByType(RagdollMod.RAGDOLL,
                r -> r.isAlive() && r.physicsBody() != null && world.shouldTickEntity(r.getBlockPos()));
        for (RagdollEntity ragdoll : ragdolls) bodies.add(ragdoll.physicsBody());
        try {
            BodyContacts.resolve(bodies);
        } catch (RuntimeException e) {
            RagdollMod.LOG.error("Could not resolve ragdoll contacts", e);
        }

        // Damage during a tick can transfer the body to a corpse through onDeath.
        for (Host h : hosts) {
            MobEntity mob = h.mob;
            if (ACTIVE.get(mob) != h) continue;
            try {
                if (!tickHost(world, h)) release(h);
            } catch (RuntimeException e) {
                RagdollMod.LOG.error("Ragdoll of {} failed", mob, e);
                release(h);
            }
        }
        for (RagdollEntity ragdoll : ragdolls) ragdoll.tickPhysics(world);
    }

    /** Physics pairs receive their impulses from the same snapshot at the end of the tick. */
    public static boolean handlesBodyPush(Entity first, Entity second) {
        if (first.getWorld().isClient) return false;
        Host left = ACTIVE.get(first), right = ACTIVE.get(second);
        if (left != null && right != null) {
            return first.isAlive() && second.isAlive()
                    && left.body.acceptsBodyContacts() && right.body.acceptsBodyContacts();
        }
        Host host = left != null ? left : right;
        Entity other = left != null ? second : first;
        return host != null && host.mob.isAlive() && host.body.acceptsBodyContacts()
                && other instanceof ServerPlayerEntity player && !player.isSpectator();
    }

    private static void discoverHosts(ServerWorld world) {
        for (MobEntity mob : world.getEntitiesByType(EntityType.ZOMBIE,
                e -> e.isAlive() && isHost(e) && world.shouldTickEntity(e.getBlockPos()) && !ACTIVE.containsKey(e))) {
            try {
                HostEnvironment.Vehicle threat = HostEnvironment.threat(world, mob);
                if (mob.isOnFire() || longFall(world, mob, mob.getVelocity().y) || threat != null) {
                    Host h = ensure(mob, world);
                    if (h != null && threat != null) h.vehicle = threat.entity();
                } else if (mob.age >= WALK_RETRY.getOrDefault(mob, 0) && HostEnvironment.walking(mob)) {
                    ensure(mob, world, true);
                }
            } catch (RuntimeException e) {
                RagdollMod.LOG.error("Could not take over {}", mob, e);
                WALK_RETRY.put(mob, mob.age + 60);
            }
        }
    }

    /** Take over before vanilla clamps the movement on impact and resets the fall distance. */
    public static void beforeFallMove(MobEntity mob, double downwardSpeed) {
        if (!(mob.getWorld() instanceof ServerWorld world) || !mob.isAlive() || !isHost(mob)) return;
        Host h = ACTIVE.get(mob);
        if (h != null && (h.body.phase != NmBody.Phase.ACTIVE || (h.air != Air.NONE && h.air != Air.HIGH_FALL))) return;
        if ((h == null || h.air == Air.NONE) && !longFall(world, mob, downwardSpeed)) return;
        try {
            if (h == null) h = ensure(mob, world);
            if (h == null) return;
            if (h.air == Air.NONE) beginFall(h);
            tryLedge(world, h, downwardSpeed);
        } catch (RuntimeException e) {
            RagdollMod.LOG.error("Could not start a fall reaction for {}", mob, e);
            if (h != null) release(h);
        }
    }

    private static boolean longFall(ServerWorld world, MobEntity mob, double verticalSpeed) {
        if (verticalSpeed > -0.16 || mob.isOnGround() || mob.isTouchingWater() || mob.isInLava() || mob.isClimbing()) {
            return false;
        }
        // The drop must exceed a regular jump or a single-block step, including the distance already fallen.
        double remaining = 1.5 - mob.fallDistance;
        return remaining <= 0 || HostEnvironment.floorDistance(world, mob, mob.getBoundingBox(), remaining) >= remaining;
    }

    private static void beginFall(Host h) {
        h.react();
        h.air(Air.HIGH_FALL);
        h.body.startHighFall();
    }

    private static boolean tryLedge(ServerWorld world, Host h, double downwardSpeed) {
        MobEntity mob = h.mob;
        if (h.triedGrab || h.burning || downwardSpeed > -0.15 || mob.isOnGround()
                || mob.isTouchingWater() || mob.isInLava() || mob.isClimbing()) return false;
        NmBody b = h.body;
        Vec3d shoulders = HostEnvironment.vector(b.shoulderMc(true)).lerp(HostEnvironment.vector(b.shoulderMc(false)), 0.5);
        // Look ahead through the next fraction of the drop. At speed the shoulders can skip the reach window in one tick.
        Vec3d projected = shoulders.add(0, Math.max(-0.33, downwardSpeed * 1.4), 0);
        HostEnvironment.Ledge ledge = HostEnvironment.ledge(world, mob, projected);
        if (ledge == null) return false;
        h.react();
        h.launchHipHeight = Double.NaN;
        h.ledge = ledge;
        h.triedGrab = true;
        h.air(Air.REACHING);
        b.turnForLedge(HostEnvironment.xyz(ledge.outward()));
        b.approachLedge(HostEnvironment.xyz(ledge.centre()), HostEnvironment.xyz(ledge.outward()));
        b.grab(HostEnvironment.xyz(ledge.left()), HostEnvironment.xyz(ledge.right()),
                HostEnvironment.xyz(ledge.outward()), 1.2f);
        return true;
    }

    /** One server tick using vanilla health and vertical collision on the live mob. */
    private static boolean tickHost(ServerWorld world, Host h) {
        MobEntity mob = h.mob;
        NmBody b = h.body;
        Vec3d vanillaFeet = mob.getPos();
        Vec3d movement = vanillaFeet.subtract(h.lastFeet);
        boolean refreshMesh = --h.terrainTimer <= 0 || h.air != Air.NONE || (h.guided && !mob.isOnGround());
        BodyIO.refreshTerrain(world, b, refreshMesh);
        if (refreshMesh) h.terrainTimer = TERRAIN_INTERVAL;
        if (!h.locomotion || h.walking || movement.lengthSquared() > 0.0004) catchArrows(world, h);
        if (ACTIVE.get(mob) != h) return false;

        b.updateLivingHealth(nmHealth(mob));
        if (h.riseFeet != null && !HostEnvironment.canStandAt(world, mob, h.riseFeet)) h.react();
        if (b.phase == NmBody.Phase.ACTIVE) {
            updateFire(h);
            updateFall(world, h);
        }
        HostEnvironment.Vehicle vehicle = updateVehicle(world, h);

        double[] previousPose = b.renderState();
        Box bodyBounds = BodyIO.bounds(previousPose, b.size());
        List<double[]> players = playerBoxes(world, bodyBounds.expand(1.5));
        if (HostEnvironment.movingPlayerContact(players, bodyBounds)) h.playerContactUntil = mob.age + 5;
        boolean playerContact = mob.age < h.playerContactUntil;
        boolean bodyContact = b.hasPendingBodyContact() || playerContact;
        boolean yieldMovement = b.hasPendingBodyImpact() || playerContact;
        if (h.attackSwingUntil != 0 && (b.ticks >= h.attackSwingUntil || h.air != Air.NONE)) h.stopAttackSwing();
        boolean attackBalance = h.attackBalanceUntil > b.ticks && mob.isOnGround() && h.air == Air.NONE;
        updateHandSupport(world, h, bodyContact);
        StepWalk step = h.locomotion && !yieldMovement ? walkingStep(world, h, movement) : StepWalk.NONE;
        boolean lowStep = step == StepWalk.GUIDED;
        boolean followBalance = yieldMovement || (attackBalance && !lowStep);
        if (!lowStep && b.finishStepSupport()) {
            h.lowStepUntil = 0;
            if (yieldMovement) b.startWalking();
            else b.resumeFromStairs(HostEnvironment.v3(movement));
        }
        Vec3d walkingDirection = Vec3d.ZERO;
        if (lowStep) {
            guideLowStep(world, h, vanillaFeet, movement);
        } else if (h.locomotion) {
            if (followBalance && mob.isOnGround() && !h.airborneGuidance && !b.navigationLanding()) {
                // Keep the balancer active and let the contact choose the next step.
                if (h.walking) b.stopWalking();
                h.walking = false;
            } else {
                walkingDirection = prepareLocomotion(h, movement, step == StepWalk.BALANCE);
            }
        }
        boolean landing = b.navigationLanding();
        if (landing) b.guideNavigationLanding(HostEnvironment.xyz(vanillaFeet), mob.bodyYaw);
        boolean idle = h.locomotion && !h.walking && !lowStep && !landing && !followBalance && h.attackSwingUntil == 0
                && h.handSupport == null && !h.burning && !h.bracing && h.air == Air.NONE && mob.isOnGround()
                && movement.lengthSquared() < 1e-6 && vehicle == null;
        if (idle && !bodyContact && players.isEmpty() && b.idleArmsReady() && b.settledStanding()) return true;
        b.setHostMovers(players, vehicle == null ? null : vehicle.mover(), vehicle != null && vehicle.playerDriven());
        b.tick(idle);
        if (!b.finite()) throw new IllegalStateException("non-finite physics pose");

        if (vehicle != null && b.phase == NmBody.Phase.ACTIVE) {
            int agility = mob.getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED) < 0.20 ? 2 : 3;
            double damage = b.vehicleImpact(agility);
            if (damage > 0) {
                h.react();
                h.bracing = false;
                h.vehicleHitTick = b.ticks;
                mob.damage(world.getDamageSources().flyIntoWall(), (float) (damage * mob.getMaxHealth() / 200));
                if (ACTIVE.get(mob) != h) return false;
            }
        }

        if (h.followingLaunch()) b.followLaunchHeight(vanillaFeet.y + h.launchHipHeight, mob.getVelocity().y * 20);
        Vec3d hips = HostEnvironment.vector(b.hipsMc());
        if (h.locomotion && !lowStep && !landing && !h.airborneGuidance && mob.isOnGround()
                && (b.fallen() || b.headMc()[1] - hips.y < 0.40 * b.size().body)) {
            h.react();
        }
        if (h.locomotion) {
            if (!landing && !lowStep) moveWithLocomotion(world, h, vanillaFeet, movement, hips,
                    walkingDirection, followBalance, step == StepWalk.BALANCE);
        } else {
            mob.getNavigation().stop();
            double y = h.riseFeet != null ? h.riseFeet.y : mob.getY();
            double vy = h.riseFeet != null ? -0.08 : mob.getVelocity().y;
            if (h.air == Air.REACHING && b.grabbed()) {
                h.air(Air.HANGING);
                mob.fallDistance = 0;
            }
            Vec3d feet = new Vec3d(hips.x, y, hips.z);
            if (h.ledge != null && h.air != Air.NONE) {
                feet = h.ledge.keepOutside(feet, mob.getWidth() / 2 + 0.02);
            }
            if (h.air == Air.HANGING) {
                feet = new Vec3d(feet.x, hips.y - b.standingHipHeight(), feet.z);
                mob.fallDistance = 0;
                vy = b.verticalSpeed() / 20;
            } else if (h.air != Air.NONE && !mob.isOnGround() && !h.followingLaunch()) {
                vy = Math.min(-0.08, b.verticalSpeed() / 20);
            }
            mob.setVelocity(0, vy, 0);
            mob.setPosition(feet.x, feet.y, feet.z);
            if (h.riseFeet != null) mob.setOnGround(true);
        }
        updateRecovery(world, h, hips);
        h.lastFeet = mob.getPos();
        BodyIO.sendState(mob.getId(), b.renderState(), PlayerLookup.tracking(mob));
        return true;
    }

    private static void updateRecovery(ServerWorld world, Host h, Vec3d hips) {
        NmBody b = h.body;
        MobEntity mob = h.mob;
        if (b.phase == NmBody.Phase.GETUP) {
            if (!b.getUpDone()) return;
            Vec3d feet = h.riseFeet;
            float yaw = b.getUpMcYaw();
            b.finishGetUpAndBalance();
            mob.setPosition(feet.x, feet.y, feet.z);
            mob.setYaw(yaw);
            mob.setBodyYaw(yaw);
            mob.setHeadYaw(yaw);
            mob.setVelocity(0, -0.08, 0);
            mob.setOnGround(true);
            h.riseFeet = null;
            h.reactionTick = b.ticks;
            return;
        }
        if (h.locomotion || h.burning || h.air != Air.NONE || h.bracing || h.handSupport != null) {
            b.resetGetUpWait();
            return;
        }
        Vec3d feet = HostEnvironment.standingSpot(world, mob, hips);
        if (feet == null) {
            h.stableTicks = 0;
            b.resetGetUpWait();
            return;
        }
        int recovering = b.ticks - h.reactionTick;
        boolean upright = b.uprightAt(feet.y);
        boolean readyToRise = b.readyToGetUp(feet.y, getUpWaitTicks(b.healthRatio()));
        boolean ready = upright && b.balancing()
                && (b.settledStanding() || !b.taskRunning() && b.movingSlowly(1.0));
        h.stableTicks = ready ? h.stableTicks + 1 : 0;
        if (recovering >= 8 && h.stableTicks >= 4) {
            mob.setPosition(feet.x, feet.y, feet.z);
            mob.setOnGround(true);
            h.locomotion = true;
        } else if (readyToRise) {
            h.riseFeet = feet;
            LivingEntity target = mob.getTarget();
            Vec3d toward = target != null && target.isAlive() ? target.getPos().subtract(feet) : Vec3d.ZERO;
            float facing = toward.horizontalLengthSquared() < 0.25 ? Float.NaN
                    : (float) Math.toDegrees(Math.atan2(-toward.x, toward.z));
            b.startGetUp(HostEnvironment.xyz(feet), facing);
        } else if (upright && recovering >= RECOVERY_STILL_TICKS && !b.taskRunning()
                && !b.balancing() && b.movingSlowly(0.75)) {
            b.resumeWalking();
        }
    }

    private static int getUpWaitTicks(double healthRatio) {
        return (int) Math.round(MathHelper.lerp(healthRatio, WOUNDED_GETUP_WAIT_TICKS, HEALTHY_GETUP_WAIT_TICKS));
    }

    private static StepWalk walkingStep(ServerWorld world, Host h, Vec3d movement) {
        MobEntity mob = h.mob;
        if (h.airborneGuidance || h.body.navigationLanding() || mob.getVelocity().y > 0.1
                || mob.isTouchingWater() || mob.isInLava() || mob.isClimbing() || mob.getNavigation().isIdle()) return StepWalk.NONE;
        boolean canBalance = !h.body.usingStepSupport() && mob.age >= h.lowStepUntil
                && h.body.ticks >= h.walkResumeAt;
        double maxStep = HostEnvironment.lowStepHeight(mob);
        if (movement.y > 0.02) {
            if (movement.y > maxStep || !HostEnvironment.canStandAt(world, mob, mob.getPos())) return StepWalk.NONE;
            return canBalance && NmBody.canBalanceStep(movement.y, h.body.size().body) ? StepWalk.BALANCE : StepWalk.GUIDED;
        }
        if (movement.y < -0.02) {
            double travelled = Math.max(-movement.y, mob.fallDistance);
            if (travelled > maxStep) return StepWalk.NONE;
            double remaining = maxStep - travelled;
            double below = mob.isOnGround() ? 0 : HostEnvironment.floorDistance(world, mob, mob.getBoundingBox(), remaining);
            if (!mob.isOnGround() && below >= remaining) return StepWalk.NONE;
            return canBalance && NmBody.canBalanceStep(-travelled - below, h.body.size().body) ? StepWalk.BALANCE : StepWalk.GUIDED;
        }
        if (mob.isOnGround() && (mob.age < h.lowStepUntil
                || h.body.usingStepSupport() && movement.horizontalLengthSquared() > 0.0001
                    && !h.body.stairFeetPlanted(HostEnvironment.v3(mob.getPos())))) return StepWalk.GUIDED;
        var move = mob.getMoveControl();
        HostEnvironment.Step step = HostEnvironment.stepAhead(world, mob, move.getTargetX(), move.getTargetZ());
        return switch (step) {
            case BALANCE_UP, BALANCE_DOWN -> canBalance ? StepWalk.BALANCE : StepWalk.GUIDED;
            case UP, DOWN -> StepWalk.GUIDED;
            case LEVEL, BLOCKED -> StepWalk.NONE;
        };
    }

    private static void guideLowStep(ServerWorld world, Host h, Vec3d feet, Vec3d movement) {
        MobEntity mob = h.mob;
        if (Math.abs(movement.y) > 0.02) h.lowStepUntil = mob.age + 5;
        Vec3d forward = movement.multiply(1, 0, 1);
        Vec3d direction = forward.lengthSquared() > 0.0004 ? forward.normalize()
                : mob.getRotationVector().multiply(1, 0, 1).normalize();
        h.body.stepSupport(HostEnvironment.v3(feet), HostEnvironment.v3(direction), forward.horizontalLength(), mob.bodyYaw,
                (x, z) -> HostEnvironment.treadHeight(world, mob, x, z));
        h.walking = true;
        h.guided = false;
        h.slowWalkTicks = 0;
    }

    private static Vec3d prepareLocomotion(Host h, Vec3d movement, boolean balanceStep) {
        NmBody b = h.body;
        if (!h.mob.isOnGround() && !balanceStep) {
            b.cancelNavigationLanding();
            h.airborneGuidance = true;
        } else if (h.airborneGuidance) {
            h.airborneGuidance = false;
            b.startNavigationLanding();
            h.guidedHipHeight = b.standingHipHeight();
        }
        if (!h.airborneGuidance && !b.navigationLanding() && b.ticks >= h.walkResumeAt
                && (balanceStep || HostEnvironment.walking(h.mob))) {
            Vec3d direction = h.mob.getNavigation().getCurrentPath().getNodePosition(h.mob)
                    .subtract(h.lastFeet).multiply(1, 0, 1).normalize();
            if (balanceStep && direction.horizontalLengthSquared() < 0.5) direction = movement.multiply(1, 0, 1).normalize();
            if (direction.horizontalLengthSquared() > 0.5) {
                if (!h.walking) b.resumeWalking();
                h.walking = true;
                h.guided = false;
                b.walk(direction.x, direction.z, MathHelper.clamp(movement.horizontalLength() * 20, 0.75, 2.4));
                return direction;
            }
        }
        beginGuidance(h);
        return Vec3d.ZERO;
    }

    private static void beginGuidance(Host h) {
        if (h.guided) return;
        if (h.walking) h.body.stopWalking();
        h.slowWalkTicks = 0;
        h.walking = false;
        h.guided = true;
        double scale = h.body.size().body;
        h.guidedHipHeight = MathHelper.clamp(h.body.hipsMc()[1] - h.lastFeet.y, 0.65 * scale, 0.79 * scale);
    }

    private static void moveWithLocomotion(ServerWorld world, Host h, Vec3d feet, Vec3d movement,
                                            Vec3d hips, Vec3d walkingDirection, boolean followBalance,
                                            boolean balanceStep) {
        Vec3d next = new Vec3d(hips.x, feet.y, hips.z);
        if (followBalance && h.mob.isOnGround()) {
            h.slowWalkTicks = 0;
            Vec3d root = HostEnvironment.safeWalk(world, h.mob, next) ? next : h.lastFeet;
            h.mob.setPosition(root.x, feet.y, root.z);
            return;
        }
        if (h.walking) {
            double progress = next.subtract(h.lastFeet).dotProduct(walkingDirection);
            Vec3d root = next;
            if (balanceStep) {
                // Put the host hitbox on the terrain under the physical root as the feet cross the edge.
                double scale = h.body.size().body;
                double height = h.body.groundHeight(hips.x, hips.z, h.lastFeet.y - NmBody.BALANCE_STEP_DOWN * scale - 0.02,
                        h.lastFeet.y + NmBody.BALANCE_STEP_UP * scale + 0.02);
                root = Double.isFinite(height) && NmBody.canBalanceStep(height - h.lastFeet.y, scale)
                        ? new Vec3d(hips.x, height, hips.z) : null;
            }
            boolean safe = root != null && HostEnvironment.safeWalk(world, h.mob, root);
            h.slowWalkTicks = progress < 0.02 || balanceStep && !safe ? h.slowWalkTicks + 1 : 0;
            if (!h.body.fallen() && h.slowWalkTicks <= 12 && (safe || balanceStep)) {
                if (safe) {
                    h.mob.setPosition(root.x, root.y, root.z);
                    if (balanceStep) {
                        h.mob.setOnGround(true);
                        h.mob.fallDistance = 0;
                    }
                }
                return;
            }
            beginGuidance(h);
            h.walkResumeAt = h.body.ticks + 10;
            if (balanceStep) return;
        }
        // Vanilla is standing still: the balancer's own steps move the body, and the mob goes with the pelvis.
        // Pinning the pelvis to the mob here leaves it stepping on the spot, never regaining its balance.
        if (h.mob.isOnGround() && movement.horizontalLengthSquared() < 1e-6
                && next.subtract(feet).horizontalLengthSquared() < 0.25 && HostEnvironment.safeWalk(world, h.mob, next)) {
            h.mob.setPosition(next.x, feet.y, next.z);
            return;
        }
        Vec3d target = feet.add(0, h.guidedHipHeight, 0);
        if (hips.squaredDistanceTo(target) > 0.0004 || movement.lengthSquared() > 0.0004) {
            Vec3d motion = movement.multiply(20);
            if (h.mob.isOnGround()) motion = motion.multiply(1, 0, 1);
            h.body.followNavigation(HostEnvironment.xyz(target), HostEnvironment.xyz(motion));
        }
    }

    private static void updateFire(Host h) {
        boolean onFire = h.mob.isOnFire();
        if (onFire && !h.burning) h.react();
        if (onFire || h.burning) h.body.setBurning(onFire);
        h.burning = onFire;
    }

    private static void updateFall(ServerWorld world, Host h) {
        MobEntity mob = h.mob;
        NmBody b = h.body;
        int elapsed = b.ticks - h.airTick;
        if (h.air == Air.LAUNCHED) {
            if (mob.getVelocity().y > 0 && !mob.isTouchingWater() && !mob.isClimbing()) return;
            h.air(Air.HIGH_FALL);
            if (!mob.isOnGround()) b.startHighFall();
        }
        if (h.air == Air.HANGING && elapsed < LEDGE_HANG_TICKS && h.ledge.remains(world, mob)
                && (elapsed < 8 || b.holdingLedge())) {
            b.supportHangingWeight(h.ledge.centre().y);
            return;
        }
        if (h.air != Air.NONE && (mob.isOnGround() || mob.isTouchingWater() || mob.isClimbing())) {
            h.releaseLedge();
            if (h.air != Air.CATCH_FALL) b.catchFall();
            h.triedGrab = false;
            h.launchHipHeight = Double.NaN;
            h.air(Air.NONE);
            return;
        }
        if (h.air == Air.NONE && longFall(world, mob, mob.getVelocity().y)) beginFall(h);
        if (h.air == Air.HIGH_FALL && tryLedge(world, h, mob.getVelocity().y)) return;
        if (h.air == Air.REACHING && elapsed < LEDGE_REACH_TICKS && h.ledge.remains(world, mob)) {
            if (elapsed > 0) {
                b.turnForLedge(HostEnvironment.xyz(h.ledge.outward()));
                b.approachLedge(HostEnvironment.xyz(h.ledge.centre()), HostEnvironment.xyz(h.ledge.outward()));
            }
            return;
        }
        if (h.air == Air.HANGING || h.air == Air.REACHING) {
            h.releaseLedge();
            h.air(Air.HIGH_FALL);
            b.startHighFall();
        }
        if (h.air == Air.HIGH_FALL) {
            Vec3d feet = HostEnvironment.vector(b.hipsMc()).add(0, -0.7 * b.size().body, 0);
            double depth = MathHelper.clamp(-b.verticalSpeed() * 0.10, 0.45, 5.0);
            if (HostEnvironment.nearLanding(world, mob, feet, depth)) {
                b.catchFall();
                h.air(Air.CATCH_FALL);
            }
        }
    }

    private static void updateHandSupport(ServerWorld world, Host h, boolean bodyContact) {
        NmBody b = h.body;
        MobEntity mob = h.mob;
        if (h.air != Air.NONE || h.burning || h.bracing || h.attackSwingUntil != 0 || b.phase != NmBody.Phase.ACTIVE || !mob.isOnGround()) {
            h.releaseHandSupport();
            return;
        }
        if (h.handSupport != null) {
            if (b.ticks >= h.handSupportUntil || !h.handSupport.remains(world, mob)) h.releaseHandSupport();
            return;
        }
        boolean staggering = !h.locomotion && b.ticks - h.reactionTick <= 18;
        if ((staggering || bodyContact) && b.ticks >= h.handSupportReadyAt) {
            HostEnvironment.HandSupport support = HostEnvironment.handSupport(world, mob, b);
            if (support == null) return;
            b.braceHand(HostEnvironment.xyz(support.point()), HostEnvironment.xyz(support.normal()), support.left());
            h.handSupport = support;
            h.handSupportUntil = b.ticks + 10;
            h.handSupportReadyAt = b.ticks + 22;
        }
    }

    private static HostEnvironment.Vehicle updateVehicle(ServerWorld world, Host h) {
        Box box = h.mob.getBoundingBox();
        HostEnvironment.Vehicle vehicle = null;
        if (h.vehicle != null && h.vehicle.isAlive() && h.vehicle.getWorld() == world
                && h.vehicle.getBoundingBox().intersects(box.expand(4))) {
            vehicle = HostEnvironment.vehicle(h.vehicle);
        } else {
            vehicle = HostEnvironment.threat(world, h.mob);
            h.vehicle = vehicle == null ? null : vehicle.entity();
        }
        boolean approaching = vehicle != null && vehicle.approaching(box)
                && h.body.phase == NmBody.Phase.ACTIVE && h.air == Air.NONE && !h.burning
                && h.body.ticks - h.vehicleHitTick >= 20;
        if (approaching) {
            if (!h.bracing) {
                h.react();
                h.bracing = true;
                h.body.startBrace();
            }
            h.body.controlBrace(HostEnvironment.xyz(vehicle.center()),
                    HostEnvironment.xyz(vehicle.velocity().multiply(1, 0, 1).normalize()),
                    HostEnvironment.xyz(box.getCenter()));
            h.braceTick = h.body.ticks;
        } else if (h.bracing && h.body.ticks - h.braceTick > 5) {
            h.body.stopBrace();
            h.bracing = false;
        }
        return vehicle;
    }

    private static void release(Host h) {
        if (!ACTIVE.remove(h.mob, h)) return;
        BodyIO.sendDrop(h.mob.getId(), PlayerLookup.tracking(h.mob));
        h.body.destroy();
    }

    /** Walking into a standing mob shoves it (the guide's "Bumps": past 2.5 m/s, within 0.7 m, moving toward it). */
    private static void bumps(ServerWorld world) {
        for (ServerPlayerEntity p : world.getPlayers()) {
            if (p.isSpectator()) continue;
            Vec3d pv = velocity(p);
            double speed = Math.hypot(pv.x, pv.z) * 20;
            if (speed < BUMP_MIN_SPEED) continue;
            for (MobEntity mob : world.getEntitiesByClass(MobEntity.class, p.getBoundingBox().expand(0.5, 0, 0.5), BodyManager::isHost)) {
                Vec3d to = mob.getPos().subtract(p.getPos()).multiply(1, 0, 1);
                if (to.length() > 1.0 || to.length() < 1e-3) continue;
                if (to.normalize().dotProduct(new Vec3d(pv.x, 0, pv.z).normalize()) < 0.5) continue;
                // Tracked zombies and dummies already get the same player-box impulse.
                if (ACTIVE.containsKey(mob)) continue;
                Integer last = LAST_BUMP.get(mob);
                if (last != null && mob.age - last < BUMP_COOLDOWN) continue;
                LAST_BUMP.put(mob, mob.age);
                Host h = ensure(mob, world);
                if (h == null || h.body.phase != NmBody.Phase.ACTIVE) continue;
                h.react();
                double k = BUMP_IMPULSE * Math.min(2.0, speed / 4.3);
                Vec3d dir = new Vec3d(pv.x, 0, pv.z).normalize().multiply(k);
                h.body.shove(null, new double[]{dir.x, dir.y, dir.z}, new double[]{p.getX(), p.getEyeY(), p.getZ()});
            }
        }
    }

    // ------------------------------------------------------------------ hits

    /** Animate a successful vanilla attack on the attacker's rig. The hit has already been applied. */
    public static void meleeAttack(MobEntity attacker, Entity target) {
        if (!attacker.isAlive() || !isHost(attacker) || !(attacker.getWorld() instanceof ServerWorld world)) return;
        Host h = ACTIVE.get(attacker);
        try {
            if (h == null) h = ensure(attacker, world, true);
            if (h == null) return;
            NmBody b = h.body;
            if (!h.locomotion || h.air != Air.NONE || b.phase != NmBody.Phase.ACTIVE || b.navigationLanding()
                    || b.fallen() || h.burning || attacker.isTouchingWater() || attacker.isClimbing()) return;

            Vec3d point = target.getBoundingBox().getCenter().add(0, target.getHeight() * 0.14, 0);
            Vec3d toward = point.subtract(HostEnvironment.vector(b.hipsMc())).multiply(1, 0, 1).normalize();
            if (toward.horizontalLengthSquared() < 0.5) return;
            h.releaseHandSupport();
            boolean lunge = attacker.isOnGround() && !b.usingStepSupport();
            if (lunge) {
                b.resumeWalking();
                b.stopWalking();
                h.walking = false;
                h.guided = false;
                h.attackBalanceUntil = b.ticks + ATTACK_BALANCE_TICKS;
            }
            boolean left = attacker.getMainArm() == Arm.LEFT && !attacker.getMainHandStack().isEmpty();
            b.attackSwing(HostEnvironment.xyz(point), HostEnvironment.xyz(toward), lunge, left);
            h.attackSwingUntil = b.ticks + ATTACK_SWING_TICKS;
        } catch (RuntimeException e) {
            RagdollMod.LOG.error("Could not animate the physical attack for {}", attacker, e);
            if (h != null) release(h);
        }
    }

    public static void golemLaunch(Entity target) {
        if (!(target instanceof ZombieEntity zombie) || !(target.getWorld() instanceof ServerWorld) || !isHost(zombie)) return;
        Vec3d speed = zombie.getVelocity();
        RagdollEntity corpse = GOLEM_CORPSES.remove(zombie);
        if (speed.y <= 0.04) return;
        Host h = ACTIVE.get(zombie);
        try {
            if (corpse != null) {
                if (!corpse.isRemoved() && corpse.physicsBody() != null) {
                    // Tune against the vanilla throw since corpses use Delirium gravity and damping.
                    Vec3d throwSpeed = speed.multiply(CORPSE_LAUNCH_HORIZONTAL, CORPSE_LAUNCH_VERTICAL,
                            CORPSE_LAUNCH_HORIZONTAL).multiply(20);
                    corpse.physicsBody().launch(HostEnvironment.xyz(throwSpeed));
                }
                return;
            }
            if (h == null || !zombie.isAlive()) return;
            h.react();
            h.triedGrab = false;
            h.air(Air.LAUNCHED);
            h.launchHipHeight = MathHelper.clamp(h.body.hipsMc()[1] - zombie.getY(), 0.18, 0.82);
            h.body.launch(HostEnvironment.xyz(speed.multiply(20)));
        } catch (RuntimeException e) {
            RagdollMod.LOG.error("Could not launch the physics body for {}", zombie, e);
            if (h != null) release(h);
        }
    }

    public static void damageApplied(MobEntity mob, DamageSource source, float amount) {
        if (amount <= 0 || !isHost(mob) || !(mob.getWorld() instanceof ServerWorld world)) return;
        Host h = ACTIVE.get(mob);
        boolean rising = h != null && h.body.phase == NmBody.Phase.GETUP;
        boolean physical = isPhysicalHit(source);
        if (!physical && !rising) return;
        try {
            if (h == null) h = ensure(mob, world);
            if (h == null) return;
            boolean onFeet = rising && h.body.interruptGetUpForHit();
            h.react();
            if (source.getSource() instanceof PersistentProjectileEntity arrow && mob.getHealth() <= 0) {
                h.lethalArrow = arrowImpact(h.body, arrow);
            } else if (physical) {
                applyHit(mob, h.body, source, amount, nmHealth(mob));
            } else {
                Vec3d direction = source.getPosition() == null ? mob.getRotationVector().multiply(-1, 0, -1)
                        : mob.getPos().subtract(source.getPosition()).multiply(1, 0, 1).normalize();
                Vec3d impulse = direction.multiply(18 + 3 * amount);
                h.body.shove(null, HostEnvironment.xyz(impulse), null);
                if (!onFeet) h.body.catchFall();
            }
        } catch (RuntimeException e) {
            RagdollMod.LOG.error("Could not apply a physical hit to {}", mob, e);
            if (h != null) release(h);
        }
    }

    static boolean isPhysicalHit(DamageSource s) {
        return s.isIn(DamageTypeTags.IS_EXPLOSION) || s.getSource() instanceof ProjectileEntity
                || (s.getAttacker() != null && s.getAttacker() == s.getSource());
    }

    /** A damage source on a body: the right GTA IV reaction on the right part. */
    public static void applyHit(Entity owner, NmBody b, DamageSource source, float amount, double health) {
        Entity direct = source.getSource();
        Entity attacker = source.getAttacker();
        b.health = health;
        if (source.isIn(DamageTypeTags.IS_EXPLOSION)) {
            Vec3d pos = source.getPosition() != null ? source.getPosition() : (direct != null ? direct.getPos() : null);
            if (pos != null) b.explosion(new double[]{pos.x, pos.y, pos.z}, 5, 15);
        } else if (direct instanceof ProjectileEntity proj) {
            projectileHit(owner, b, proj, health);
        } else if (attacker != null && attacker == direct) {
            Vec3d eye = attacker.getEyePos();
            Vec3d look = attacker.getRotationVec(1.0f);
            if (attacker instanceof IronGolemEntity && isHost(owner)) {
                Vec3d chest = HostEnvironment.vector(b.chestMc());
                eye = new Vec3d(attacker.getX(), chest.y - 0.32, attacker.getZ());
                look = chest.subtract(eye).normalize();
            }
            double k = PUNCH_BASE + PUNCH_PER_DAMAGE * amount;
            if (attacker instanceof PlayerEntity p && p.isSprinting()) k += SPRINT_BONUS;
            double[] e = {eye.x, eye.y, eye.z}, l = {look.x, look.y, look.z};
            double[] state = b.renderState();
            b.melee(e, l, k);
            if (owner.getWorld() instanceof ServerWorld sw) Wounds.bleedAt(sw, state, e, l, b.lastHit, 0.4, b.size());
        }
    }

    private record ArrowImpact(PersistentProjectileEntity arrow, Wounds.Entry contact, Vec3d start, Vec3d velocity) {}

    private static ArrowImpact arrowImpact(NmBody body, PersistentProjectileEntity arrow) {
        Vec3d from = arrow.getPos();
        Vec3d velocity = arrow.getVelocity();
        Wounds.Entry hit = Wounds.entry(body.renderState(), HostEnvironment.xyz(from), HostEnvironment.xyz(velocity),
                velocity.length(), body.size());
        return new ArrowImpact(arrow, hit, from, velocity.multiply(20));
    }

    public static void finishArrowDamage(MobEntity mob, DamageSource source) {
        Host h = ACTIVE.get(mob);
        if (h == null || h.lethalArrow == null || h.lethalArrow.arrow() != source.getSource()) return;
        ArrowImpact impact = h.lethalArrow;
        h.lethalArrow = null;
        if (mob.isAlive()) applyArrowImpact(mob, h.body, impact, nmHealth(mob));
    }

    /** A projectile on a body: the shot reaction, impulse, and visible wound. */
    public static void projectileHit(Entity owner, NmBody body, ProjectileEntity projectile, double health) {
        if (projectile instanceof PersistentProjectileEntity arrow) {
            applyArrowImpact(owner, body, arrowImpact(body, arrow), health);
        } else {
            applyProjectileImpact(owner, body, projectile.getPos(), projectile.getVelocity().multiply(20), health, false);
        }
    }

    private static void applyArrowImpact(Entity owner, NmBody body, ArrowImpact impact, double health) {
        if (impact.velocity().lengthSquared() < 1e-6) return;
        boolean stickArrow = impact.arrow().getPierceLevel() == 0;
        Wounds.Entry hit = impact.contact();
        if (hit == null) {
            applyProjectileImpact(owner, body, impact.start(), impact.velocity(), health, stickArrow);
            return;
        }
        double[] direction = HostEnvironment.xyz(impact.velocity());
        body.shotAtRenderPart(hit.part(), hit.world(), direction, health, impact.velocity().length() * ARROW_PUSH_PER_SPEED,
                isHost(owner));
        if (stickArrow) Wounds.addArrow(owner, hit);
        if (owner.getWorld() instanceof ServerWorld world) Wounds.bleed(world, hit.world(), direction, 1.0);
    }

    private static void applyProjectileImpact(Entity owner, NmBody body, Vec3d point, Vec3d velocity, double health,
                                              boolean stickArrow) {
        if (velocity.lengthSquared() < 1e-6) return;
        Vec3d back = point.subtract(velocity.normalize().multiply(3));
        double[] from = HostEnvironment.xyz(back), dir = HostEnvironment.xyz(velocity);
        double[] state = body.renderState();
        body.shot(from, dir, health, velocity.length() * ARROW_PUSH_PER_SPEED, isHost(owner));
        if (stickArrow) Wounds.addArrow(owner, state, from, dir, body.size());
        if (owner.getWorld() instanceof ServerWorld world) Wounds.bleedAt(world, state, from, dir, body.lastHit, 1.0, body.size());
    }

    /**
     * Arrows that cross a ragdolled host's drawn body but miss its vanilla hitbox (which stays an
     * upright box at the hips while the body lies on the ground): hit it through the normal damage path.
     */
    private static void catchArrows(ServerWorld world, Host h) {
        double[] state = h.body.renderState();
        Box area = BodyIO.bounds(state, h.body.size()).expand(4);
        for (net.minecraft.entity.projectile.PersistentProjectileEntity arrow :
                world.getEntitiesByClass(net.minecraft.entity.projectile.PersistentProjectileEntity.class, area, Entity::isAlive)) {
            if (((dev.ragdoll.mixin.PersistentProjectileAccessor) arrow).activeragdoll$isInGround()) continue;
            if (arrow.getOwner() == h.mob) continue;
            Vec3d v = arrow.getVelocity();
            double len = v.length();
            if (len < 0.1) continue;
            Wounds.Entry e = Wounds.entry(state, new double[]{arrow.getX(), arrow.getY(), arrow.getZ()}, new double[]{v.x, v.y, v.z}, len + 0.3,
                    h.body.size());
            if (e == null) continue;
            if (h.mob.getBoundingBox().expand(0.3).raycast(arrow.getPos(), arrow.getPos().add(v)).isPresent()) continue; // vanilla takes it
            float dmg = (float) Math.ceil(MathHelper.clamp(len * arrow.getDamage(), 0, Integer.MAX_VALUE));
            h.mob.damage(world.getDamageSources().arrow(arrow, arrow.getOwner()), dmg);
            world.playSound(null, arrow.getX(), arrow.getY(), arrow.getZ(), SoundEvents.ENTITY_ARROW_HIT, SoundCategory.NEUTRAL, 1.0f, 1.1f);
            arrow.discard();
            if (!h.mob.isAlive()) return;
        }
    }

    /** Debug: shove every host mob / dummy near a point. */
    public static int shoveNear(ServerWorld world, Vec3d at, Vec3d dir, double strength, Vec3d lookAt) {
        int n = 0;
        double[] imp = {dir.x * strength, dir.y * strength, dir.z * strength};
        double[] look = {lookAt.x, lookAt.y, lookAt.z};
        for (MobEntity mob : world.getEntitiesByClass(MobEntity.class, new net.minecraft.util.math.Box(at, at).expand(6), BodyManager::isHost)) {
            Host h = ensure(mob, world);
            if (h != null && h.body.phase == NmBody.Phase.ACTIVE) {
                h.react();
                h.body.shove(null, imp, look);
                n++;
            }
        }
        for (RagdollEntity r : world.getEntitiesByType(RagdollMod.RAGDOLL, e -> e.getPos().squaredDistanceTo(at) < 36)) {
            if (r.shove(imp, look)) n++;
        }
        return n;
    }

    // ------------------------------------------------------------------ death

    /** The mob died: its body (taken over now if it had none) goes limp and becomes a corpse entity. */
    public static boolean onDeath(LivingEntity host, DamageSource source, ServerWorld world) {
        if (!(host instanceof MobEntity mob)) return false;
        PersistentProjectileEntity arrow = source.getSource() instanceof PersistentProjectileEntity hit ? hit : null;
        Host h = ACTIVE.get(mob);
        if (h == null) {
            h = ensure(mob, world);
            if (h == null) return false;
            if (arrow == null && isPhysicalHit(source)) applyHit(mob, h.body, source, 4f, 0);
        }
        ArrowImpact impact = arrow == null ? null : h.lethalArrow != null && h.lethalArrow.arrow() == arrow
                ? h.lethalArrow : arrowImpact(h.body, arrow);
        ACTIVE.remove(mob);
        h.body.die();
        RagdollEntity r = new RagdollEntity(RagdollMod.RAGDOLL, world);
        r.initFromBody(h.body, true);
        r.captureEquipment(host);
        if (!world.spawnEntity(r)) {
            h.body.destroy();
            BodyIO.sendDrop(mob.getId(), PlayerLookup.tracking(mob));
            return false;
        }
        Wounds.transfer(mob, r);
        if (impact != null) {
            applyArrowImpact(r, h.body, impact, 0);
            h.body.carryArrowImpact(HostEnvironment.xyz(impact.velocity()));
        }
        if (source.getSource() instanceof IronGolemEntity) GOLEM_CORPSES.put(mob, r);
        return true;
    }

    public static List<Host> active() {
        return List.copyOf(ACTIVE.values());
    }
}
