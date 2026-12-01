package dev.ragdoll.forge.body;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.Direction;

/** Collision-top checks shared by cosmetic blood placement and headless regression tests. */
public final class BloodSurface {
    private BloodSurface() {}
    public static boolean supported(Level level,Vec3 point,Entity context) {
        var hit=level.clip(new ClipContext(point.add(0,.025,0),point.add(0,-.04,0),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,context));
        return hit.getType()==HitResult.Type.BLOCK && hit.getDirection()==Direction.UP && Math.abs(hit.getLocation().y-point.y)<.015;
    }
    public static boolean fits(Level level,Vec3 point,float radius,Entity context) {
        if(!supported(level,point,context))return false;
        for(int i=0;i<8;i++) {
            double angle=i*Math.PI/4;
            if(!supported(level,point.add(Math.cos(angle)*radius,0,Math.sin(angle)*radius),context))return false;
        }
        return true;
    }
}
