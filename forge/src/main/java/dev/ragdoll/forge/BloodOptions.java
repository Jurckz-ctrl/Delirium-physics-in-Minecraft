package dev.ragdoll.forge;
import net.minecraftforge.common.ForgeConfigSpec;
/** Local cosmetic setting, never affects hit detection or server physics. */
public final class BloodOptions {
 public static final ForgeConfigSpec CLIENT;
 public static final ForgeConfigSpec.BooleanValue GROUND_BLOOD;
 static {var b=new ForgeConfigSpec.Builder();GROUND_BLOOD=b.comment("Display falling blood droplets and ground stains.").define("groundBlood",true);CLIENT=b.build();}
 private BloodOptions() {}
}
