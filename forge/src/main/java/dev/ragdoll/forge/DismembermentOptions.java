package dev.ragdoll.forge;
import net.minecraftforge.common.ForgeConfigSpec;
public final class DismembermentOptions {
 public static final ForgeConfigSpec SERVER;
 public static final ForgeConfigSpec.BooleanValue ENABLED;
 static {var b=new ForgeConfigSpec.Builder();ENABLED=b.comment("Allow new severing events. Existing saved detached parts still restore when disabled.").define("dismemberment",false);SERVER=b.build();}
 private DismembermentOptions() {}
}
