package dev.ragdoll.forge.body;

import dev.ragdoll.forge.net.Net;
import dev.ragdoll.nm.NmBody;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.pose.M;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.entity.player.Player;
import java.util.WeakHashMap;
import static dev.ragdoll.forge.body.BladeMotion.*;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingAttackEvent;

final class BladeContact {
    private BladeContact() {}

    static boolean armed(LivingEntity entity) {
        var item = entity.getMainHandItem().getItem();
        return item instanceof SwordItem || item instanceof AxeItem || item instanceof TridentItem;
    }

    private static LivingEntity attacker(DamageSource source) {
        if (!(source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK)
                || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO))) return null;
        return source.getDirectEntity() instanceof LivingEntity a && a == source.getEntity() && armed(a) ? a : null;
    }

    private record Link(int id, Item item, long start, BladeMotion motion, BladeHit hit,
                        Vec3 relative, Vec3 previous) {}
    private static final WeakHashMap<Mob,Link> links = new WeakHashMap<>();
    private static final WeakHashMap<LivingEntity,Long> interrupted = new WeakHashMap<>();
    private static final WeakHashMap<LivingEntity,Integer> swings = new WeakHashMap<>();

    static boolean staggered(Mob mob) {
        Link link=links.get(mob);
        return link!=null && mob.level().getGameTime()-link.start<4;
    }

    private static BladeMotion motion(LivingEntity a) {
        Item item = a.getMainHandItem().getItem();
        if (item instanceof TridentItem) return SPEAR;
        if (item instanceof AxeItem) return CHOP;
        if (a instanceof Player) return a.isSprinting() ? THRUST : a.isShiftKeyDown() ? SLASH : SWING;
        return switch (swings.getOrDefault(a,0)%3) {
            case 0 -> SWING;
            case 1 -> SLASH;
            default -> THRUST;
        };
    }

    private static Vec3 grip(LivingEntity a) {
        Vec3 f = a.getLookAngle();
        double hand = a.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT ? -.24 : .24;
        return a.getEyePosition().add(-f.z*hand,-a.getBbHeight()*.2,f.x*hand).add(f.scale(.37));
    }

    // Closest points on two finite segments, including parallel guards.
    static Vec3 crossing(Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
        Vec3 u=b.subtract(a), v=d.subtract(c), w=a.subtract(c);
        double uu=u.dot(u), vv=v.dot(v), uv=u.dot(v), uw=u.dot(w), vw=v.dot(w);
        if (uu < 1e-8 || vv < 1e-8) return null;
        double det=uu*vv-uv*uv;
        double t=det<1e-8 ? 0 : clamp((uv*vw-vv*uw)/det);
        double r=clamp((uv*t+vw)/vv);
        t=clamp((uv*r-uw)/uu);
        Vec3 p=a.lerp(b,t), q=c.lerp(d,r);
        return p.distanceToSqr(q) <= .0225 ? p.lerp(q,.5) : null;
    }
    private static double clamp(double v) { return Math.max(0,Math.min(1,v)); }

    private static Vec3 tip(LivingEntity a, Vec3 grip, BladeMotion move, double phase) {
        Vec3 look=a.getLookAngle();
        double reach=move==SPEAR?1.48:move==CHOP?.85:1.06;
        Vec3 center=a.getEyePosition().add(0,-a.getBbHeight()*.2,0).add(look.scale(1.4));
        return grip.add(center.subtract(grip).add(move.offset(look,phase)).normalize().scale(reach));
    }

    /** Players retain their vanilla swing. Sample its current phase instead of predicting a whole strike. */
    static DuelPose.Blade playerBlade(Player player, double phase) {
        Vec3 hand=grip(player);
        return new DuelPose.Blade(hand,tip(player,hand,motion(player),phase));
    }

    static void interrupt(Player player) {
        interrupted.put(player,player.level().getGameTime()+4);
        player.swinging=false;
        player.swingTime=0;
    }

    static void clash(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof Mob defender) || !(defender.level() instanceof ServerLevel level)
                || !(attacker(event.getSource()) instanceof Player player) || !BodyManager.isHost(defender)) return;
        if (interrupted.getOrDefault(player,0L)>level.getGameTime() || Duels.blocksPlayer(level,player,defender))
            event.setCanceled(true);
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

    static int cutPart(int part, double y, double depth, double speed, double transverse, float damage) {
        if (damage < 6 || depth < .075 || speed * transverse < 4.0) return -1;
        if (part == Skeleton.HEAD || part == Skeleton.BODY)
            return Math.abs(y) <= .095 && damage >= 8 ? Skeleton.HEAD : -1;
        return part & ~1;
    }

    record Impact(double[] direction, int cut, Vec3 incision) {}
    static Impact strike(Entity target, NmBody body, DamageSource source, float damage, Wounds.Entry hit, double[] incoming) {
        LivingEntity a=attacker(source);
        if (a==null || hit==null || !(target instanceof Mob mob) || !(target.level() instanceof ServerLevel)) return new Impact(incoming,-1,null);
        var strike=Duels.contact(a,target);
        BladeMotion move=strike==null ? motion(a) : strike.motion();
        swings.merge(a,1,Integer::sum);
        links.remove(mob);
        Vec3 point=HostEnvironment.vector(hit.world()), origin=strike==null ? grip(a) : strike.blade().hand();
        Vec3 forward=HostEnvironment.vector(incoming).normalize();
        int part=hit.part();
        double scale=body.size().part(part);
        double distance=origin.distanceTo(point);
        double depth=depth(move==CHOP,damage,distance-(move==SPEAR?.45:0));
        if (depth<=.01) return new Impact(incoming,-1,null);
        double[] state=body.renderState();
        int i=part*7+3;
        double[] q=strike!=null ? strike.rotation() : new double[]{state[i],state[i+1],state[i+2],state[i+3]};
        double length=thickness(hit.local(),hit.localDir(),Skeleton.LMIN[part],Skeleton.LMAX[part],scale);
        // First contact of a transverse cut has almost no length along the blade ray.
        // Measure its bite along the sweep, independently of axial thrust penetration.
        if (move.cuts()) depth=Math.min(depth,.16*scale);
        if (move.pierces() && length>.015 && depth>length+.025) {
            double[] exit=M.add(hit.world(),M.mul(M.rot(q,hit.localDir()),length));
            Wounds.bleed(target,exit,incoming,.32);
            Bleeding.blade(target,body,part,M.add(hit.local(),M.mul(hit.localDir(),length/scale)),
                    damage,Vec3.ZERO);
        }
        Vec3 velocity=strike!=null ? strike.velocity()
                : move.offset(forward,1).scale(20.0/(move.duration()*.30)).add(a.getDeltaMovement().scale(20));
        Vec3 edge=velocity.normalize();
        Vec3 local=HostEnvironment.vector(hit.local()).scale(scale);
        Vec3 inset=move.cuts() ? BladeHit.cutInset(part,local,scale,
                HostEnvironment.vector(M.rot(M.qConj(q),HostEnvironment.xyz(edge))),depth)
                : HostEnvironment.vector(hit.localDir()).scale(depth);
        int cut=-1;
        Vec3 incision=Vec3.ZERO;
        if (move.cuts()) {
            double[] tangent=M.rot(M.qConj(q),HostEnvironment.xyz(edge));
            int normal=0;
            double nearest=Double.MAX_VALUE;
            for(int k=0;k<3;k++) {
                double gap=Math.min(Math.abs(hit.local()[k]-Skeleton.LMIN[part][k]),Math.abs(hit.local()[k]-Skeleton.LMAX[part][k]));
                if(gap<nearest) { nearest=gap; normal=k; }
            }
            tangent[normal]=0;
            // Store one oriented wound in model pixels, with a single bleeding source.
            incision=HostEnvironment.vector(tangent).normalize().scale(Math.min(5,1.6+inset.length()*20/scale));
            if (incision.lengthSqr()<1e-6) incision=normal==1 ? new Vec3(1.6,0,0) : new Vec3(0,1.6,0);
            double across=Math.hypot(tangent[0],tangent[2]);
            cut=cutPart(part,hit.local()[1],inset.length(),velocity.length(),across,damage);

        }
        Vec3 impulse=forward.scale(.68).add(edge.scale(.78)).normalize();
        if (inset.length()>.02) {
            float phase=strike==null ? -1 : (float)strike.phase();
            float fraction=strike==null ? 1 : (float)Math.min(1,distance/strike.blade().hand().distanceTo(strike.blade().tip()));
            double power=Math.min(1.2,.48+.055*damage+.015*Math.min(15,velocity.length()));
            BladeHit hitData=new BladeHit(part,local,inset,impulse.scale(power),phase,fraction);
            long now=a.level().getGameTime();
            Net.toTracking(mob,new Net.Impact(a.getId(),mob.getId(),now,hitData));
            if (strike!=null || move.pierces() || move==CHOP) {
                links.put(mob,new Link(a.getId(),a.getMainHandItem().getItem(),now,
                        move,hitData,point.subtract(grip(a)),point));
            }
        }
        return new Impact(HostEnvironment.xyz(impulse),cut,incision);
    }

    static void tick(Mob mob,NmBody body) {
        Link link=links.remove(mob);
        if(link==null) return;
        long age=mob.level().getGameTime()-link.start;
        BladeHit hit=link.hit;
        boolean duel=hit.phase()>=0;
        double elapsed=age+(duel ? Math.ceil(hit.phase())-hit.phase() : 0);
        double duration=duel ? hit.release(link.motion) : link.motion.duration();
        if(!mob.isAlive() || age<0 || elapsed>=duration || (body.severedMask() & (1<<hit.part()))!=0
                || !(mob.level().getEntity(link.id) instanceof LivingEntity a) || !a.isAlive()
                || a.getMainHandItem().getItem()!=link.item || !a.hasLineOfSight(mob)) return;
        if (duel && (!(a instanceof Mob attacker) || !Duels.continuing(attacker,mob,link.start-(long)Math.ceil(hit.phase())))) return;
        double[] state=body.renderState();
        Vec3 point=HostEnvironment.vector(Bleeding.world(state,hit.part(),HostEnvironment.xyz(hit.local())));
        Vec3 hand=grip(a);
        if(point.distanceTo(hand)>(link.motion==SPEAR?2.2:1.75)) return;
        double t=elapsed/duration;
        double travel=link.motion==CHOP ? -.24*clamp((t-.48)*2.5) : (link.motion==SPEAR?.44:.19)*BladeMotion.ease(t*3)*BladeMotion.ease((1-t)*3);
        Vec3 goal=hand.add(link.relative).add(a.getLookAngle().scale(travel));
        if (duel) {
            Vec3 anchor=HostEnvironment.vector(Bleeding.world(state,hit.part(),HostEnvironment.xyz(hit.local().add(hit.inset()))));
            var frame=Duels.embedded((Mob)a,hit,anchor);
            goal=point.add(frame.blade().at(hit.fraction()).subtract(anchor));
            goal=goal.add(hit.force().scale(.10*BladeMotion.ease(t*4)*(1-BladeMotion.ease((t-.45)*2))));
            if (link.motion==SPEAR) goal=goal.add(a.getLookAngle().scale(travel));
            if (link.motion==CHOP) goal=goal.add(a.getLookAngle().scale(travel));
        }
        Vec3 error=goal.subtract(point);
        if(error.lengthSqr()>.85) return;
        Vec3 impulse=error.scale(48).subtract(point.subtract(link.previous).scale(20));
        // The pin acts on every tick. Keep its cumulative tug below a heavy impact on an upright defender.
        double limit=body.uprightAt(mob.getY()) ? 3.5 : 14;
        if(impulse.length()>limit) impulse=impulse.normalize().scale(limit);
        if(impulse.lengthSqr()>.01) body.shove(HostEnvironment.xyz(point),HostEnvironment.xyz(impulse),null);
        links.put(mob,new Link(link.id,link.item,link.start,link.motion,hit,link.relative,point));
    }
}
