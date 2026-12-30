package dev.ragdoll.forge.body;

import dev.ragdoll.forge.net.Net;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.pose.M;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingAttackEvent;

final class BladeContact {
    private BladeContact() {}

    private static boolean armed(LivingEntity entity) {
        var item = entity.getMainHandItem().getItem();
        return item instanceof SwordItem || item instanceof AxeItem;
    }

    private static LivingEntity attacker(DamageSource source) {
        if (!(source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK)
                || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO))) return null;
        return source.getDirectEntity() instanceof LivingEntity a && a == source.getEntity() && armed(a) ? a : null;
    }

    // Intercept only the early part of a facing counter-swing.
    static void clash(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof Mob defender) || !(defender.level() instanceof ServerLevel level)
                || !BodyManager.isHost(defender) || !armed(defender) || !defender.swinging
                || defender.swingTime < 0 || defender.swingTime > 2
                || defender.swingingArm != net.minecraft.world.InteractionHand.MAIN_HAND) return;
        LivingEntity a = attacker(event.getSource());
        if (a == null || a == defender || defender.distanceToSqr(a) > 5.76 || !defender.hasLineOfSight(a)) return;
        Vec3 axis = defender.position().subtract(a.position()).multiply(1,0,1).normalize();
        if (defender.getLookAngle().dot(axis) > -.55 || a.getLookAngle().dot(axis) < .55) return;
        event.setCanceled(true);
        Vec3 point = a.getEyePosition().lerp(defender.getEyePosition(), .5).add(0,-.32,0);
        level.sendParticles(ParticleTypes.CRIT, point.x, point.y, point.z, 9, .08,.06,.08,.14);
        level.playSound(null, point.x,point.y,point.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS,.32f,1.85f);
        a.knockback(.25, axis.x, axis.z);
        defender.knockback(.25, -axis.x, -axis.z);
    }

    // Local ray distance to the first outward face, converted back to world units.
    static double thickness(double[] point, double[] dir, double[] min, double[] max, double scale) {
        double exit = Double.POSITIVE_INFINITY;
        for (int i=0; i<3; i++) {
            if (Math.abs(dir[i]) < 1e-8) continue;
            double face = dir[i] > 0 ? max[i] : min[i];
            exit = Math.min(exit, (face - point[i]) / dir[i]);
        }
        return Double.isFinite(exit) ? Math.max(0, exit * scale) : 0;
    }

    static double depth(boolean axe, float damage, double distance) {
        return Math.max(0, Math.min((axe ? .11 : .46), Math.min(damage * .065, 1.55 - distance)));
    }

    static void strike(Entity target, NmBody body, DamageSource source, float damage, Wounds.Entry hit) {
        LivingEntity a = attacker(source);
        if (a == null || hit == null || !(target.level() instanceof ServerLevel)) return;
        boolean axe = a.getMainHandItem().getItem() instanceof AxeItem;
        int part = hit.part();
        double scale = body.size().part(part);
        double depth = depth(axe, damage, a.getBoundingBox().getCenter().distanceTo(HostEnvironment.vector(hit.world())));
        if (depth <= .01) return;
        double length = thickness(hit.local(), hit.localDir(), Skeleton.LMIN[part], Skeleton.LMAX[part], scale);
        if (!axe && length > .015 && depth > length + .025) {
            double[] state = body.renderState();
            int i = part * 7 + 3;
            double[] direction = M.rot(new double[]{state[i],state[i+1],state[i+2],state[i+3]}, hit.localDir());
            double[] exit = M.add(hit.world(), M.mul(direction, length));
            Wounds.bleed(target, exit, direction, .32);
        }
        if (a instanceof Mob) {
            double[] tip = M.add(hit.local(), M.mul(hit.localDir(), depth / scale));
            Net.toTracking(a, new Net.Blade(a.getId(),target.getId(),part,(float)tip[0],(float)tip[1],(float)tip[2]));
        }
    }
}
