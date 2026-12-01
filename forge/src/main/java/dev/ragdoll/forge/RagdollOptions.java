package dev.ragdoll.forge;

import net.minecraftforge.common.ForgeConfigSpec;

public final class RagdollOptions {
    public enum SkeletonHitbox { HUMANOID, SLIM }

    public static final ForgeConfigSpec SPEC;
    private static final ForgeConfigSpec.EnumValue<SkeletonHitbox> SKELETON_HITBOX;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();
        builder.push("projectiles");
        SKELETON_HITBOX = builder
                .comment("Skeleton projectile hitboxes: HUMANOID uses the standard limb width, SLIM uses the skin width.")
                .defineEnum("skeletonHitbox", SkeletonHitbox.HUMANOID);
        builder.pop();
        SPEC = builder.build();
    }

    private RagdollOptions() {}

    public static SkeletonHitbox skeletonHitbox() {
        return SPEC.isLoaded() ? SKELETON_HITBOX.get() : SkeletonHitbox.HUMANOID;
    }

    public static void saveSkeletonHitbox(SkeletonHitbox value) {
        if (!SPEC.isLoaded() || value == SKELETON_HITBOX.get()) return;
        SKELETON_HITBOX.set(value);
        SPEC.save();
    }
}
