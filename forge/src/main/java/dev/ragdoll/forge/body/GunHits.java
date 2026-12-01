package dev.ragdoll.forge.body;

import dev.ragdoll.forge.compat.Tacz;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Collect TACZ damage components once per projectile, then group shotgun pellets before physics steps. */
final class GunHits {
    record Pellet(Vec3 from, Vec3 direction, float damage, boolean headshot, BodyManager.ProjectileContact contact) {}

    record Batch(Tacz.Profile profile, List<Pellet> pellets, boolean killing) {
        float damage() {
            float damage = 0;
            for (Pellet pellet : pellets) damage += pellet.damage();
            return damage;
        }
    }

    /** Shotgun pellets from the same shooter and gun in one tick share a reaction. */
    private record Shot(Tacz.Weapon weapon, int source, long tick) {}

    private record PendingPellet(Shot shot, Pellet pellet) {}

    static final class TargetHits {
        private final Map<Integer, PendingPellet> projectiles = new LinkedHashMap<>();
        private Entity killingProjectile;

        List<Batch> batches() {
            Map<Shot, Batch> groups = new LinkedHashMap<>();
            PendingPellet lethal = killingProjectile == null ? null : projectiles.get(killingProjectile.getId());
            for (PendingPellet hit : projectiles.values()) {
                Shot shot = hit.shot();
                Batch batch = groups.computeIfAbsent(shot, key ->
                        new Batch(key.weapon().profile(), new ArrayList<>(), lethal != null && key.equals(lethal.shot())));
                batch.pellets().add(hit.pellet());
            }
            return List.copyOf(groups.values());
        }
    }

    private final Map<Level, Map<Entity, TargetHits>> pending = new IdentityHashMap<>();

    void add(Entity target, Entity projectile, Entity shooter, float damage, Vec3 fallbackFrom, Tacz.Weapon weapon,
             boolean headshot, BodyManager.ProjectileContact contact) {
        TargetHits hits = pending.computeIfAbsent(target.level(), world -> new IdentityHashMap<>())
                .computeIfAbsent(target, entity -> new TargetHits());
        int id = projectile.getId();
        PendingPellet existing = hits.projectiles.get(id);
        if (existing != null) {
            Pellet hit = existing.pellet();
            hits.projectiles.put(id, new PendingPellet(existing.shot(),
                    new Pellet(hit.from(), hit.direction(), hit.damage() + damage, hit.headshot(), hit.contact())));
            return;
        }
        Vec3 velocity = projectile.getDeltaMovement();
        if (velocity.lengthSqr() < 1e-6) {
            Vec3 origin = fallbackFrom != null ? fallbackFrom : projectile.position();
            velocity = target.getBoundingBox().getCenter().subtract(origin);
            if (velocity.lengthSqr() < 1e-6) velocity = new Vec3(0, 0, 1);
        }
        Vec3 direction = velocity.normalize();
        Vec3 from = projectile.position().subtract(direction.scale(1.5));
        int source = weapon.profile().shotgun() && weapon.id() != null && shooter != null ? shooter.getId() : id;
        Shot shot = new Shot(weapon, source, target.level().getGameTime());
        hits.projectiles.put(id, new PendingPellet(shot, new Pellet(from, direction, damage, headshot, contact)));
    }

    /** Move the queued reactions to the corpse. Only the lethal shot can add whole-body momentum. */
    void transfer(Entity from, Entity corpse, Entity killingProjectile) {
        Map<Entity, TargetHits> world = pending.get(from.level());
        if (world == null) return;
        TargetHits hits = world.remove(from);
        if (hits == null) return;
        hits.killingProjectile = killingProjectile;
        TargetHits corpseHits = world.put(corpse, hits);
        if (corpseHits != null) corpseHits.projectiles.forEach(hits.projectiles::putIfAbsent);
    }

    Map<Entity, TargetHits> drain(Level level) {
        Map<Entity, TargetHits> hits = pending.remove(level);
        return hits == null ? Map.of() : hits;
    }

    void discard(Level level) {
        pending.remove(level);
    }
}
