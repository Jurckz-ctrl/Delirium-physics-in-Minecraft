package dev.ragdoll.forge;

import net.minecraftforge.common.ForgeConfigSpec;

public final class RagdollOptions {
    public enum SkeletonHitbox { HUMANOID, SLIM }

    public static final int DEFAULT_SIMULATION_DISTANCE = 64;
    public static final int MAX_SIMULATION_DISTANCE = 256;
    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.IntValue SIMULATION_DISTANCE;
    private static final ForgeConfigSpec.EnumValue<SkeletonHitbox> SKELETON_HITBOX;
    public static final ForgeConfigSpec.BooleanValue WALK_THROUGH_CORPSES;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("projectiles");
        SKELETON_HITBOX = builder
                .comment("Skeleton projectile hitboxes: HUMANOID uses the standard limb width, SLIM uses the skin width.")
                .defineEnum("skeletonHitbox", SkeletonHitbox.HUMANOID);
        builder.pop();
        builder.push("physics");
        SIMULATION_DISTANCE = builder
                .comment("Simulate ragdolls only within this distance of a player, in blocks. Use 0 for unlimited distance.")
                .defineInRange("simulationDistance", DEFAULT_SIMULATION_DISTANCE, 0, MAX_SIMULATION_DISTANCE);
        WALK_THROUGH_CORPSES = builder
                .comment("When true, living ragdolls walk straight through corpses without colliding or stepping over them.")
                .define("walkThroughCorpses", false);
        builder.pop();
        SPEC = builder.build();
    }

    private RagdollOptions() {}

    public static int simulationDistance() {
        return SPEC.isLoaded() ? SIMULATION_DISTANCE.get() : DEFAULT_SIMULATION_DISTANCE;
    }

    public static void saveSimulationDistance(int distance) {
        if (!SPEC.isLoaded() || distance == SIMULATION_DISTANCE.get()) return;
        SIMULATION_DISTANCE.set(distance);
        SPEC.save();
    }

    public static boolean walkThroughCorpses() {
        return SPEC.isLoaded() && WALK_THROUGH_CORPSES.get();
    }

    public static void saveWalkThroughCorpses(boolean value) {
        if (!SPEC.isLoaded() || value == WALK_THROUGH_CORPSES.get()) return;
        WALK_THROUGH_CORPSES.set(value);
        SPEC.save();
    }

    public static SkeletonHitbox skeletonHitbox() {
        return SPEC.isLoaded() ? SKELETON_HITBOX.get() : SkeletonHitbox.HUMANOID;
    }

    public static void saveSkeletonHitbox(SkeletonHitbox value) {
        if (!SPEC.isLoaded() || value == SKELETON_HITBOX.get()) return;
        SKELETON_HITBOX.set(value);
        SPEC.save();
    }
}
