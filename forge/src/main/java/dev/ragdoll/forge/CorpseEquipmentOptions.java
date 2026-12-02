package dev.ragdoll.forge;

import net.minecraftforge.common.ForgeConfigSpec;

public final class CorpseEquipmentOptions {
    public static final ForgeConfigSpec SERVER;
    public static final ForgeConfigSpec.DoubleValue RELEASE_CHANCE;
    static {
        var builder = new ForgeConfigSpec.Builder();
        RELEASE_CHANCE = builder.comment("Independent chance for each held stack to slip from a corpse's hand at death. 0 keeps both hands, 1 releases both.")
                .defineInRange("heldItemReleaseChance", .8, 0, 1);
        SERVER = builder.build();
    }
    private CorpseEquipmentOptions() {}
}
