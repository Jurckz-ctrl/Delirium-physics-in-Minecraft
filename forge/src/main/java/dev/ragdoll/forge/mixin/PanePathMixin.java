package dev.ragdoll.forge.mixin;

import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.nm.NmSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraftforge.common.Tags;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WalkNodeEvaluator.class)
abstract class PanePathMixin {
    @Inject(method = "getBlockPathType(Lnet/minecraft/world/level/BlockGetter;IIILnet/minecraft/world/entity/Mob;)Lnet/minecraft/world/level/pathfinder/BlockPathTypes;", at = @At("RETURN"), cancellable = true)
    private void avoidPaneTop(BlockGetter level, int x, int y, int z, Mob mob,
                              CallbackInfoReturnable<BlockPathTypes> result) {
        if (result.getReturnValue() == BlockPathTypes.WALKABLE && NmSystem.ready()
                && level.getBlockState(new BlockPos(x, y - 1, z)).is(Tags.Blocks.GLASS_PANES)
                && BodyManager.isHost(mob) && !BodyManager.isAnimatedHost(mob)) {
            result.setReturnValue(BlockPathTypes.FENCE);
        }
    }
}
