# Walking, zombie arms and animation hit geometry

Animated locomotion now samples a distance-driven gait with opposite arm/leg swing and knee flexion. It uses Entity.walkDist for phase on both client and server, rather than the client-only walkAnimation accumulator. AnimationFrames supplies the same pose to rendering, projectile intersections, blood anchors and the first physical frame.

Unarmed zombies with a live target acquire a physical body even when animatedLocomotion is enabled. Both arms follow separate reachable hand targets through native muscle constraints; they are not keyframed. A successful vanilla attack briefly increases that reach's muscle strength. The former visual ZOMBIE_READY/ZOMBIE_UNARMED overlays and the separate pointArm attack are bypassed for unarmed zombies. Weapon-bearing entities retain their existing weapon animations. Vanilla attack damage and timing remain unchanged.

Animated hosts participate in the existing arrow/TACZ per-part sweep without allocating native bodies merely for queries. The client suppresses speculative vanilla arrow hits for these hosts too. The first actual impact creates the body from AnimationFrames and applies the existing reaction. The physical rendering path does not blend through an older animated pose after impact.

NmBody.takeLocomotionPose retains the supplied current pose, transfers root movement measured from the entity's tick displacement, and limits relative limb linear/angular velocity from abrupt animation changes. Teleports and first-tick placement do not become incoming movement. The lower-level takeAnimationPose API remains available for callers that supply continuous sampled animation frames.

Regression coverage: LocomotionReactionTest checks gait arm swing and joint lengths, an abrupt clip/yaw transition at adult and baby sizes, and a physical reach responding to an impulse. LocomotionReactionGameTests checks a real arrow hitting an animated arm outside the vanilla AABB, plus native zombie reaching with no second single-arm attack. Test entities are cleaned up so the target villager cannot attract mobs from later navigation tests.

This does not add GTA IV walk clips, dynamic melee targeting outside Minecraft's selection box, or change the default-off animatedLocomotion setting. Client visual review, multiplayer timing and real TACZ compatibility still require in-game acceptance.

## Validation (2026-12-01)

The local Forge integration of this change passed build/reobfuscation and all 112 JUnit/native tests. Its original 43 GameTests and the two new animation GameTests passed in separate namespace runs. Combining all scenes changed shared layout/order and produced variable navigation failures, so combined runs are not reported as passing.

This upstream adaptation preserves AnimationOptions and upstream's renderer/build configuration. All upstream main/shared/Forge Java sources plus the changed files and tests passed compileJava and compileTestJava using the local pinned Forge 1.20.1 / 47.4.10 build configuration. The upstream Gradle setup and this adapted tree's game runtime were not separately run. Real TACZ and client visuals remain unverified.

Run the new isolated scenarios with `-PgameTestNamespaces=activeragdoll_animation`.
