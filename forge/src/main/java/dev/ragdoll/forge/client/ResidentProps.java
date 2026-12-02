package dev.ragdoll.forge.client;

import java.lang.reflect.Method;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Reads BetterWorld's client-side activity props without equipping the entity. */
final class ResidentProps {
    private ResidentProps() {}

    private record Access(Method item, Method activity, Method fallback) {}

    private static final ClassValue<Optional<Access>> ACCESS = new ClassValue<>() {
        @Override
        protected Optional<Access> computeValue(Class<?> type) {
            for (Class<?> c = type; c != null; c = c.getSuperclass()) {
                if (!c.getName().equals("com.BetterWorld.entity.custom.SteveEntity")) continue;
                try {
                    Method item = c.getMethod("getActivityDisplayItem");
                    Method activity = c.getMethod("getActivityState");
                    Method fallback = null;
                    try {
                        Class<?> layer = Class.forName("com.BetterWorld.entity.renderer.ActivityItemInHandLayer",
                                false, c.getClassLoader());
                        Method method = layer.getDeclaredMethod("displayItem", activity.getReturnType());
                        if (method.trySetAccessible()) fallback = method;
                    } catch (ReflectiveOperationException ignored) {
                        // Versions without default props can still supply the synchronized item.
                    }
                    return Optional.of(new Access(item, activity, fallback));
                } catch (NoSuchMethodException ignored) {
                    return Optional.empty();
                }
            }
            return Optional.empty();
        }
    };

    static ItemStack display(LivingEntity entity) {
        var access = ACCESS.get(entity.getClass()).orElse(null);
        if (access == null || !entity.isAlive()) return ItemStack.EMPTY;
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (entity.distanceToSqr(camera.x, camera.y, camera.z) > 32 * 32) return ItemStack.EMPTY;
        try {
            if (access.item.invoke(entity) instanceof ItemStack item && !item.isEmpty()) return item;
            if (access.fallback != null && access.fallback.invoke(null, access.activity.invoke(entity))
                    instanceof ItemStack fallback) return fallback;
        } catch (ReflectiveOperationException ignored) {
            // A missing optional presentation must not interrupt entity rendering.
        }
        return ItemStack.EMPTY;
    }
}
