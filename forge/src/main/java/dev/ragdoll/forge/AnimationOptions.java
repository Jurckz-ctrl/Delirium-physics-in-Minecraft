package dev.ragdoll.forge;
import net.minecraftforge.common.ForgeConfigSpec;
public final class AnimationOptions {
 public static final ForgeConfigSpec SERVER;
 public static final ForgeConfigSpec.BooleanValue ENABLED;
 static {var b=new ForgeConfigSpec.Builder();ENABLED=b.comment("Experimental: use animation until impact, fall or vehicle interaction. Default retains physical walking.").define("animatedLocomotion",false);SERVER=b.build();}
 private AnimationOptions(){}
}
