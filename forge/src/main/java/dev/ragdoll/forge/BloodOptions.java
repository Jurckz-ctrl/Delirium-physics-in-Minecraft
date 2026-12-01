package dev.ragdoll.forge;
import net.minecraftforge.common.ForgeConfigSpec;
/** Local cosmetic setting, never affects hit detection or server physics. */
public final class BloodOptions {
 public static final ForgeConfigSpec CLIENT, SERVER;
 public static final ForgeConfigSpec.BooleanValue GROUND_BLOOD, BODY_BLOOD, ARMOR_BLOOD, NEARBY_SPLASHES, WOUNDS;
 public static final ForgeConfigSpec.IntValue SPLASH_BUDGET;
 static {var b=new ForgeConfigSpec.Builder();GROUND_BLOOD=b.comment("Display falling blood droplets and ground stains.").define("groundBlood",true);BODY_BLOOD=b.comment("Display blood marks on entity skin.").define("bodyBlood",true);ARMOR_BLOOD=b.define("armorBlood",true);WOUNDS=b.define("woundTextures",true);CLIENT=b.build();var server=new ForgeConfigSpec.Builder();NEARBY_SPLASHES=server.comment("Enable bounded cosmetic splash queries on nearby entities.").define("nearbySplashes",false);SPLASH_BUDGET=server.defineInRange("splashBurstsPerTick",4,0,12);SERVER=server.build();}
 private BloodOptions() {}
}
