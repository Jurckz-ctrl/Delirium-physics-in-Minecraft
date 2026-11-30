package dev.ragdoll.forge.compat;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * Timeless and Classics Zero (TACZ), reached by reflection so the mod runs with or without it.
 * Its bullets are ordinary Projectile entities (com.tacz.guns.entity.EntityKineticBullet): what this
 * adds is which gun fired one (its type: pistol, smg, rifle, sniper, shotgun, mg, rpg), how many
 * pellets the gun fires, the bullet's damage, and TACZ's own headshot verdict.
 */
public final class Tacz {
    private Tacz() {}

    /**
     * How a gun type reacts in GTA IV's terms: the taskparams set, the bullet's push (N s, on a GTA
     * man's scale: 60 a firm shove), the shot task's bullet force, and the damage the push is set for.
     */
    public record Profile(String type, String set, double push, double force, double referenceDamage, boolean shotgun) {
        /** The push for a bullet of this damage: heavier rounds push harder, within limits. */
        public double pushFor(float damage) {
            double k = Math.sqrt(Math.max(0.1, damage) / referenceDamage);
            return push * Math.max(0.7, Math.min(1.6, k));
        }
    }

    private static final Profile PISTOL = new Profile("pistol", "PISTOL_WEAPON", 30, 400, 6, false);
    private static final Profile SMG = new Profile("smg", "SMG_WEAPON", 25, 400, 5, false);
    private static final Profile MG = new Profile("mg", "SMG_WEAPON", 35, 500, 7, false);
    private static final Profile RIFLE = new Profile("rifle", "POWERFUL_WEAPON", 45, 600, 8, false);
    private static final Profile SNIPER = new Profile("sniper", "POWERFUL_WEAPON", 80, 900, 22, false);
    private static final Profile SHOTGUN = new Profile("shotgun", "POWERFUL_WEAPON", 22, 400, 4, true);
    private static final Profile OTHER = new Profile("other", "POWERFUL_WEAPON", 40, 500, 8, false);

    private static boolean loaded;
    private static Class<?> bulletClass;
    private static Field explosive;
    private static Constructor<?> entityResult;
    private static Method resultEntity, resultPos;
    private static Method getGunId, getDamage, getCommonGunIndex, indexType, indexBulletData, bulletAmount;
    private static final Map<ResourceLocation, Profile> PROFILES = new HashMap<>();
    private static final Set<Entity> HEADSHOTS = Collections.newSetFromMap(new WeakHashMap<>());

    public static boolean loaded() { return loaded; }

    /**
     * A TACZ class, looked up without running its static initialiser: TACZ's bullet class creates its entity type
     * there, which must happen in TACZ's own registration ("Registry is already frozen" from our constructor).
     */
    private static Class<?> find(String name) throws ClassNotFoundException {
        return Class.forName(name, false, Tacz.class.getClassLoader());
    }

    public static void register(IEventBus bus) {
        if (!ModList.get().isLoaded("tacz")) return;
        // Only the bullet class is essential: recognising bullets keeps them off the arrow reaction (whose push goes
        // with speed and would throw the body). Everything else refines the hit and falls back to defaults if this
        // TACZ version names it differently.
        try {
            bulletClass = find("com.tacz.guns.entity.EntityKineticBullet");
            loaded = true;
        } catch (ReflectiveOperationException | LinkageError e) {
            RagdollForge.LOG.warn("TACZ found but not its bullet class: gun hits use the generic projectile reaction", e);
            return;
        }
        getGunId = method(bulletClass, "getGunId");
        getDamage = method(bulletClass, "getDamage", Vec3.class);
        try {
            explosive = bulletClass.getDeclaredField("explosion");
            explosive.setAccessible(true);
            Class<?> result = find(bulletClass.getName() + "$EntityResult");
            resultEntity = result.getMethod("getEntity");
            resultPos = result.getMethod("getHitPos");
            entityResult = result.getConstructor(Entity.class, Vec3.class, boolean.class);
        } catch (ReflectiveOperationException | LinkageError e) {
            RagdollForge.LOG.warn("TACZ rocket collision integration unavailable in this version", e);
        }
        try {
            getCommonGunIndex = method(find("com.tacz.guns.api.TimelessAPI"), "getCommonGunIndex", ResourceLocation.class);
            Class<?> index = find("com.tacz.guns.resource.index.CommonGunIndex");
            indexType = method(index, "getType");
            indexBulletData = method(index, "getBulletData");
            bulletAmount = method(find("com.tacz.guns.resource.pojo.data.gun.BulletData"), "getBulletAmount");
        } catch (ReflectiveOperationException | LinkageError e) {
            RagdollForge.LOG.warn("TACZ gun index not found: every gun gets the default reaction", e);
        }
        if (getGunId == null || getCommonGunIndex == null || indexType == null) {
            RagdollForge.LOG.warn("TACZ gun types unavailable in this version: every gun gets the default reaction");
        }
        try {
            Class<?> pre = find("com.tacz.guns.api.event.common.EntityHurtByGunEvent$Pre");
            Method getBullet = pre.getMethod("getBullet"), isHeadShot = pre.getMethod("isHeadShot"),
                    getHurt = pre.getMethod("getHurtEntity");
            listen(bus, pre, event -> {
                try {
                    Entity bullet = (Entity) getBullet.invoke(event);
                    if (bullet == null || bullet.level().isClientSide) return;
                    Entity hurt = (Entity) getHurt.invoke(event);
                    // A ragdolled body is hit where it is drawn, not where its upright vanilla box stands.
                    if (hurt != null && !isExplosive(bullet) && !hitFilter.test(hurt, bullet)
                            && event instanceof Event e && e.isCancelable()) {
                        e.setCanceled(true);
                        return;
                    }
                    if ((Boolean) isHeadShot.invoke(event)) HEADSHOTS.add(bullet);
                } catch (ReflectiveOperationException ignored) {
                    // the hit goes ahead as TACZ judged it
                }
            });
        } catch (ReflectiveOperationException | LinkageError e) {
            RagdollForge.LOG.warn("TACZ hurt event not found: bullets hit the vanilla hitbox only", e);
        }
    }

    private static java.util.function.BiPredicate<Entity, Entity> hitFilter = (hurt, bullet) -> true;

    /** `filter(hurt, bullet)` false: TACZ's hit on that entity is cancelled (no damage, the bullet stops). */
    public static void setHitFilter(java.util.function.BiPredicate<Entity, Entity> filter) {
        hitFilter = filter;
    }

    /** A public method, or null if this TACZ version has none by that name. */
    private static Method method(Class<?> owner, String name, Class<?>... args) {
        try {
            return owner.getMethod(name, args);
        } catch (ReflectiveOperationException | LinkageError e) {
            RagdollForge.LOG.warn("TACZ has no {}.{}: using a default for it", owner.getSimpleName(), name);
            return null;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void listen(IEventBus bus, Class<?> type, Consumer<Object> handler) {
        bus.addListener(EventPriority.LOWEST, false, (Class) type, (Consumer<Event>) handler::accept);
    }

    public static boolean isBullet(Entity e) {
        return loaded && e != null && bulletClass.isInstance(e);
    }

    public static boolean isExplosive(Entity bullet) {
        if (!isBullet(bullet) || explosive == null) return false;
        try {
            return explosive.getBoolean(bullet);
        } catch (IllegalAccessException e) {
            return false;
        }
    }

    /** Substitute the drawn collision in TACZ's sweep, so its own hit path still detonates the projectile. */
    public static Object explosiveHit(Projectile bullet, Entity candidate, Vec3 from, Vec3 to, Object original) {
        if (bullet.level().isClientSide) return original;
        if (entityResult == null || !isExplosive(bullet)) return original;
        try {
            EntityHitResult vanilla = original == null ? null
                    : new EntityHitResult((Entity) resultEntity.invoke(original), (Vec3) resultPos.invoke(original));
            EntityHitResult hit = candidate == null ? BodyManager.explosiveHit(bullet, from, to, vanilla)
                    : BodyManager.explosiveCandidate(candidate, from, to, vanilla);
            if (hit == vanilla) return original;
            return hit == null ? null : entityResult.newInstance(hit.getEntity(), hit.getLocation(), false);
        } catch (ReflectiveOperationException e) {
            RagdollForge.LOG.warn("Could not supply the drawn rocket hit to TACZ", e);
            entityResult = null;
            return original;
        }
    }

    /** TACZ's own verdict (its upright head box), for a bullet that hurt something this tick. */
    public static boolean headshot(Entity bullet) {
        return HEADSHOTS.contains(bullet);
    }

    /** The bullet's damage at a point (TACZ's distance falloff included), or `fallback`. */
    public static float damage(Entity bullet, Vec3 at, float fallback) {
        try {
            return (Float) getDamage.invoke(bullet, at);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return fallback;
        }
    }

    /** The reaction profile of the gun that fired `bullet`. */
    public static Profile profile(Entity bullet) {
        if (!isBullet(bullet)) return OTHER;
        ResourceLocation gun;
        try {
            gun = (ResourceLocation) getGunId.invoke(bullet);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return OTHER;
        }
        if (gun == null) return OTHER;
        return PROFILES.computeIfAbsent(gun, Tacz::lookUp);
    }

    private static Profile lookUp(ResourceLocation gun) {
        String type = "";
        int pellets = 1;
        try {
            Optional<?> index = (Optional<?>) getCommonGunIndex.invoke(null, gun);
            if (index.isPresent()) {
                Object i = index.get();
                type = String.valueOf(indexType.invoke(i)).toLowerCase(Locale.ROOT);
                Object data = indexBulletData.invoke(i);
                if (data != null) pellets = (Integer) bulletAmount.invoke(data);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            RagdollForge.LOG.debug("No TACZ gun index for {}", gun, e);
        }
        Profile p = switch (type) {
            case "pistol" -> PISTOL;
            case "smg" -> SMG;
            case "mg" -> MG;
            case "rifle" -> RIFLE;
            case "sniper" -> SNIPER;
            case "shotgun" -> SHOTGUN;
            default -> pellets > 1 ? SHOTGUN : OTHER;
        };
        if (pellets > 1 && !p.shotgun()) p = SHOTGUN;
        RagdollForge.LOG.info("TACZ gun {}: type '{}', {} pellet(s) -> {} reaction", gun, type, pellets, p.type());
        return p;
    }
}
