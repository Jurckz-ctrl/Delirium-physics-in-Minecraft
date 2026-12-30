package dev.ragdoll.forge.body;

import net.minecraft.world.phys.Vec3;

/** All times in server ticks. The blade travels from the loaded pose to follow-through only in the active interval. */
public enum BladeMotion {
    SWING(5, 4, 7), SLASH(4, 4, 7), CHOP(7, 5, 9), THRUST(4, 3, 7), SPEAR(5, 4, 8),
    RIPOSTE(2, 3, 7), GUARD(2, 9, 3), EVADE(2, 5, 4), PARRY(1, 2, 5), STOP(0, 0, 0);

    public final int windup, end, total;
    BladeMotion(int load, int active, int recover) {
        windup = load;
        end = load + active;
        total = end + recover;
    }
    public boolean pierces() { return this == THRUST || this == SPEAR || this == RIPOSTE; }
    public boolean cuts() { return this == SWING || this == SLASH || this == CHOP; }
    public boolean attacks() { return pierces() || cuts(); }
    public boolean active(double age) { return age >= windup && age <= end; }
    public int duration() { return this == CHOP ? 9 : this == SPEAR ? 8 : 6; }

    static double ease(double t) {
        t = Math.max(0, Math.min(1, t));
        return t*t*(3-2*t);
    }

    /** Fallback for a vanilla player attack without a tracked weapon. */
    public Vec3 offset(Vec3 forward, double phase) {
        Vec3 side = new Vec3(-forward.z,0,forward.x).normalize();
        return switch(this) {
            case SWING -> side.scale(-.59*phase).add(0,-.45*phase,0);
            case SLASH -> side.scale(.83*phase);
            case CHOP -> side.scale(-.42*phase).add(0,-.87*phase,0);
            case THRUST, SPEAR, RIPOSTE -> forward.scale(.68*phase);
            default -> Vec3.ZERO;
        };
    }
}
