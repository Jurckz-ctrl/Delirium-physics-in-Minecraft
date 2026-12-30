package dev.ragdoll.forge.body;

import net.minecraft.world.phys.Vec3;
import static dev.ragdoll.forge.body.CombatMotion.*;

/** Shared timing for a contact, including recovery after the strike. */
public enum BladeMotion {
    SWING, SLASH, CHOP, THRUST, SPEAR, PARRY;

    public boolean pierces() { return this == THRUST || this == SPEAR; }
    public boolean cuts() { return this == SWING || this == SLASH || this == CHOP; }
    public int duration() { return this == CHOP ? 9 : this == SPEAR ? 8 : 6; }

    public float drive(float age) {
        float t = Math.max(0, Math.min(1, age / duration()));
        float f = Math.min(1, Math.min(t * 4, (1-t)*2.5f));
        return f*f*(3-2*f);
    }

    public float twist(float age) {
        float angle = switch(this) {
            case SWING -> .38f;
            case SLASH -> -.56f;
            case CHOP -> .21f;
            case THRUST, SPEAR -> -.24f;
            case PARRY -> .32f;
        };
        return angle * drive(age);
    }

    public Frame pose(Frame base, float age) {
        float t = Math.max(0, Math.min(1, age / duration()));
        float d = drive(age);
        Arm main = switch(this) {
            case SWING -> new Arm(-2.1f+1.5f*t,.5f-1.1f*t,.32f-.65f*t,-.22f);
            case SLASH -> new Arm(-1.36f,-.83f+1.66f*t,-.46f+.92f*t,-.14f);
            case CHOP -> new Arm(-2.25f+1.28f*Math.min(1,t*2),-.18f,-.14f,-.55f+.4f*d);
            case THRUST, SPEAR -> new Arm(-.88f-.58f*d,-.24f,.03f,-.98f+.92f*d);
            case PARRY -> new Arm(-1.65f-.55f*d,.34f,.54f,-1.1f*d);
        };
        Arm support = this == SPEAR ? new Arm(-1.38f,-.44f,.12f,-.32f)
                : new Arm(-.48f,.23f,-.21f,-.78f);
        return blend(base, new Frame(main,support), Math.min(1, d*2));
    }

    // Relative velocity profile across the active portion of the blade path.
    public Vec3 offset(Vec3 forward, double phase) {
        Vec3 side = new Vec3(-forward.z,0,forward.x).normalize();
        return switch(this) {
            case SWING -> side.scale(-.59*phase).add(0,-.45*phase,0);
            case SLASH -> side.scale(.83*phase);
            case CHOP -> side.scale(-.42*phase).add(0,-.87*phase,0);
            case THRUST, SPEAR -> forward.scale(.68*phase);
            case PARRY -> Vec3.ZERO;
        };
    }
}
