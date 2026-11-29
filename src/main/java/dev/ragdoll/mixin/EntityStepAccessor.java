package dev.ragdoll.mixin;

import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Entity.class)
public interface EntityStepAccessor {
    @Invoker("adjustMovementForCollisions")
    Vec3d activeragdoll$resolveStep(Vec3d movement);
}
