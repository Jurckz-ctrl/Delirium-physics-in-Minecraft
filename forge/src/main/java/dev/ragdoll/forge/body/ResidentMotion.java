package dev.ragdoll.forge.body;

import java.lang.reflect.Method;
import java.util.Optional;
import net.minecraft.world.entity.Mob;

/** Samples BetterWorld's synchronized activity on either logical side. */
final class ResidentMotion {
    private ResidentMotion() {}

    private static final ClassValue<Optional<Method>> ACTIVITY = new ClassValue<>() {
        @Override
        protected Optional<Method> computeValue(Class<?> type) {
            for (Class<?> c = type; c != null; c = c.getSuperclass()) {
                if (!c.getName().equals("com.BetterWorld.entity.custom.SteveEntity")) continue;
                try {
                    return Optional.of(c.getMethod("getActivityState"));
                } catch (NoSuchMethodException ignored) {
                    return Optional.empty();
                }
            }
            return Optional.empty();
        }
    };

    static CombatMotion.Frame sample(Mob mob, float delta) {
        var method = ACTIVITY.get(mob.getClass());
        if (method.isEmpty()) return null;
        Object value;
        try {
            value = method.get().invoke(mob);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
        if (!(value instanceof Enum<?> activity)) return null;
        // Use world time so a late-tracking client starts at the server's phase.
        long tick = mob.level().getGameTime() + (mob.getId() & 31);
        String name = activity.name();
        // BetterWorld publishes an actual hand swing for each harvest stroke and seed placement.
        float phase = switch (name) {
            case "FARM_HARVESTING", "FARM_PLANTING" -> mob.getAttackAnim(delta);
            default -> (Math.floorMod(tick, 20) + delta) / 20;
        };
        return sample(name, phase);
    }

    static CombatMotion.Frame sample(String activity, float phase) {
        var rest = new CombatMotion.Arm(-0.12f, 0, 0.03f, -0.23f);
        return switch (activity) {
            case "FARM_PLANTING" -> {
                var ready = new CombatMotion.Frame(new CombatMotion.Arm(-0.34f, -0.22f, 0.04f, -1.12f), rest);
                var place = new CombatMotion.Frame(new CombatMotion.Arm(-0.38f, -0.12f, 0.02f, -0.06f), rest);
                if (phase < 0.18f) yield CombatMotion.blend(ready, place, phase / 0.18f);
                yield phase < 0.48f ? place
                        : CombatMotion.blend(place, ready, (phase - 0.48f) / 0.52f);
            }
            case "FARM_TILLING", "FARM_HARVESTING", "WORKSHOP_CRAFTING",
                 "RESOURCE_GATHERING", "CONSTRUCTION_BUILDING", "REPAIRING" -> {
                var raised = new CombatMotion.Frame(new CombatMotion.Arm(-1.15f, -0.12f, 0.14f, -0.95f), rest);
                var contact = new CombatMotion.Frame(new CombatMotion.Arm(-0.49f, -0.16f, 0.02f, -0.18f), rest);
                // Short downward stroke followed by a slower lift.
                yield phase < 0.32f ? CombatMotion.blend(raised, contact, phase / 0.32f)
                    : CombatMotion.blend(contact, raised, (phase - 0.32f) / 0.68f);
            }
            case "FARM_DELIVERING", "WORKSHOP_FETCHING", "WORKSHOP_DELIVERING", "RESOURCE_FETCHING",
                 "RESOURCE_DELIVERING", "MERCHANT_RESTOCKING", "CONSTRUCTION_FETCHING", "CONSTRUCTION_DELIVERING",
                 "BANK_COUNTING_CURRENCY", "HOUSEHOLD_STORAGE" -> {
                var grip = new CombatMotion.Arm(-0.45f, -0.22f, 0.08f, -0.92f);
                yield new CombatMotion.Frame(grip, grip);
            }
            case "CONSTRUCTION_INSPECTING", "OFFICIAL_SIGNING_IN", "OFFICIAL_INSPECTING",
                 "OFFICIAL_READING_REPORT", "READING", "BANK_REVIEWING_ACCOUNT", "BANK_REVIEWING_LOAN",
                 "BANK_SETTLING_BOOKS", "OWNER_INSPECTING_INVENTORY", "OWNER_REVIEWING_LEDGER",
                 "OWNER_INSPECTING_PRODUCTION", "OWNER_DAILY_SETTLEMENT", "CIVIC_ERRAND", "MARKET_BROWSING" ->
                    new CombatMotion.Frame(new CombatMotion.Arm(-0.28f, -0.32f, 0.04f, -1.04f),
                            new CombatMotion.Arm(-0.30f, -0.42f, 0.06f, -1.03f));
            case "EATING" -> {
                float bite = (float) Math.cos(phase * Math.PI * 2);
                yield new CombatMotion.Frame(new CombatMotion.Arm(-0.86f, -0.36f, 0, -1.65f + 0.12f * bite), rest);
            }
            default -> null;
        };
    }
}
