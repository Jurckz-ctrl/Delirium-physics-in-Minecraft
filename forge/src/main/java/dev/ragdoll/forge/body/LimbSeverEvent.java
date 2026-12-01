package dev.ragdoll.forge.body;

/** Server notification after a physical cut; cosmetic listeners need no native severing API. */
public final class LimbSeverEvent extends net.minecraftforge.event.entity.EntityEvent {
    private final dev.ragdoll.nm.NmBody body;
    private final int part;
    public LimbSeverEvent(net.minecraft.world.entity.Mob mob,dev.ragdoll.nm.NmBody body,int part) {
        super(mob);this.body=body;this.part=part;
    }
    public dev.ragdoll.nm.NmBody body() {return body;}
    public int part() {return part;}
}
