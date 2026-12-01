package dev.ragdoll.forge.body;
import java.util.*;
import net.minecraft.world.entity.*;
/** Register humanoid hosts during setup, before renderer layers are created. */
public final class HostTypes {
    public record Profile(double hitArmPitch,boolean autoWalkingTakeover) {
        public Profile {if(!Double.isFinite(hitArmPitch))throw new IllegalArgumentException("Nonfinite arm pitch");}
    }
    private static final Map<EntityType<? extends Mob>,Profile> PROFILES=new LinkedHashMap<>();
    static {register(EntityType.ZOMBIE,new Profile(-1.4,true));register(EntityType.SKELETON,new Profile(0,true));}
    private HostTypes() {}
    public static synchronized void register(EntityType<? extends Mob> type,Profile profile) {
        Objects.requireNonNull(type);Objects.requireNonNull(profile);
        if(PROFILES.putIfAbsent(type,profile)!=null)throw new IllegalArgumentException("Host already registered: "+type);
    }
    public static synchronized Profile profile(Entity entity) {return PROFILES.get(entity.getType());}
    public static synchronized Set<EntityType<? extends Mob>> types() {return Set.copyOf(PROFILES.keySet());}
    public static boolean eligible(Entity entity) {return entity instanceof Mob && profile(entity)!=null && !entity.isPassenger();}
}
