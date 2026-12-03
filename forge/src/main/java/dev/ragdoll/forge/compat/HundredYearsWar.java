package dev.ragdoll.forge.compat;

import dev.ragdoll.forge.body.HostTypes;
import java.lang.reflect.Method;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;

/** Optional integration with the common-side skin catalogue in Hundred Years War 0.6.4r. */
public final class HundredYearsWar {
    private HundredYearsWar() {}

    private record Catalog(Method target, Method humanoid, Method assigned, Method entryForEntity, Method entryPath, Method defaultPath, Method texture) {
        ResourceLocation skin(Mob mob) {
            try {
                String path = (String) assigned.invoke(mob);
                if (path.startsWith("builtin:")) path = path.substring("builtin:".length());
                if (path.isBlank() || path.contains(":")) {
                    Object entry = entryForEntity.invoke(null, mob);
                    path = (String) (entry == null ? defaultPath.invoke(null, mob) : entryPath.invoke(entry));
                }
                return (ResourceLocation) texture.invoke(null, path);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Cannot resolve soldier skin", e);
            }
        }
    }

    private static final ClassValue<Optional<Catalog>> CATALOG = new ClassValue<>() {
        @Override protected Optional<Catalog> computeValue(Class<?> type) {
            for (Class<?> base = type; base != null; base = base.getSuperclass()) {
                if (!base.getName().equals("ydmsama.hundred_years_war.main.entity.entities.BaseCombatEntity")) continue;
                try {
                    Class<?> catalog = Class.forName("ydmsama.hundred_years_war.main.entity.skin.EntitySkinCatalog",
                            false, base.getClassLoader());
                    Class<?> packs = Class.forName("ydmsama.hundred_years_war.main.entity.skin.EntitySkinPackCatalog", false, base.getClassLoader());
                    Method entry = packs.getMethod("getDefaultEntryForEntity", base);
                    return Optional.of(new Catalog(base.getMethod("getHywTarget"), catalog.getMethod("usesHumanoidSkinLayout", base),
                            base.getMethod("getAssignedPackSkinId"), entry, entry.getReturnType().getMethod("texturePath"),
                            catalog.getMethod("getDefaultTextureRelativePath", base),
                            catalog.getMethod("toBuiltInResourceLocation", String.class)));
                } catch (ReflectiveOperationException e) {
                    dev.ragdoll.forge.RagdollForge.LOG.warn("Unsupported Hundred Years War skin API", e);
                    return Optional.empty();
                }
            }
            return Optional.empty();
        }
    };

    private static final HostTypes.Profile SOLDIER = new HostTypes.Profile(0, true,
            mob -> CATALOG.get(mob.getClass()).orElseThrow().skin(mob));

    private record GunState(Method hasGun, Method aiming) {}
    private static final ClassValue<Optional<GunState>> GUN_STATE = new ClassValue<>() {
        @Override protected Optional<GunState> computeValue(Class<?> type) {
            for (Class<?> base = type; base != null; base = base.getSuperclass()) {
                if (!base.getName().endsWith(".main.entity.entities.BaseTaczCombatEntity")) continue;
                try {
                    var loader = base.getClassLoader();
                    var integration = Class.forName("ydmsama.hundred_years_war.main.utils.TaczIntegration", false, loader);
                    var operator = Class.forName("com.tacz.guns.api.entity.IGunOperator", false, loader);
                    return Optional.of(new GunState(integration.getMethod("isGunItem", net.minecraft.world.item.ItemStack.class),
                            operator.getMethod("getSynIsAiming")));
                } catch (ReflectiveOperationException ignored) { return Optional.empty(); }
            }
            return Optional.empty();
        }
    };

    public static boolean holdingGun(Mob mob) {
        var state = GUN_STATE.get(mob.getClass());
        if (state.isEmpty()) return false;
        try {
            return Boolean.TRUE.equals(state.get().hasGun.invoke(null, mob.getMainHandItem()));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot identify soldier weapon", e);
        }
    }

    public static boolean aimingGun(Mob mob) {
        var state = GUN_STATE.get(mob.getClass());
        if (state.isEmpty()) return false;
        try {
            return Boolean.TRUE.equals(state.get().hasGun.invoke(null, mob.getMainHandItem()))
                    && Boolean.TRUE.equals(state.get().aiming.invoke(mob));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot read TACZ soldier aim", e);
        }
    }

    // Combat AI may clear its selected target before the end-of-level physics step.
    private record RecentTarget(java.lang.ref.WeakReference<net.minecraft.world.entity.LivingEntity> entity, long tick) {}
    private static final java.util.Map<Mob, RecentTarget> RECENT = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    public static void rememberTarget(Mob mob, net.minecraft.world.entity.LivingEntity target) {
        RECENT.put(mob, new RecentTarget(new java.lang.ref.WeakReference<>(target), mob.level().getGameTime()));
    }

    public static net.minecraft.world.entity.LivingEntity aimTarget(Mob mob) {
        var current = target(mob);
        if (current != null && current.isAlive()) return current;
        var recent = RECENT.get(mob);
        if (recent == null || mob.level().getGameTime() - recent.tick() > 4 || !aimingGun(mob)) return null;
        var last = recent.entity().get();
        return last != null && last.isAlive() && last.level() == mob.level() ? last : null;
    }

    public static net.minecraft.world.entity.LivingEntity target(Mob mob) {
        var catalog = CATALOG.get(mob.getClass());
        if (catalog.isPresent()) {
            try {
                var target = (net.minecraft.world.entity.LivingEntity) catalog.get().target.invoke(mob);
                if (target != null && target.isAlive()) return target;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("Cannot read soldier target", e);
            }
        }
        return mob.getTarget();
    }

    public static HostTypes.Profile profile(Mob mob) {
        var catalog = CATALOG.get(mob.getClass());
        if (catalog.isEmpty()) return null;
        try {
            return Boolean.TRUE.equals(catalog.get().humanoid().invoke(null, mob)) ? SOLDIER : null;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot determine soldier model", e);
        }
    }
}
