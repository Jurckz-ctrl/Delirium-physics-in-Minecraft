package dev.ragdoll.forge.entity;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;

/** A real collectible item entity, with a dedicated full-model renderer and no idle bobbing. */
public final class DroppedWeaponEntity extends ItemEntity {
    public DroppedWeaponEntity(EntityType<? extends DroppedWeaponEntity> type, Level level) {super(type,level);}
    /** Pickup particles call ItemEntity.copy; vanilla loses the subclass but retains its entity type. */
    @Override public DroppedWeaponEntity copy() {
        var copy=new DroppedWeaponEntity(dev.ragdoll.forge.RagdollForge.DROPPED_WEAPON.get(),level());
        copy.setItem(getItem().copy());
        copy.copyPosition(this);
        copy.setDeltaMovement(getDeltaMovement());
        copy.tickCount=tickCount;
        copy.setOnGround(onGround());
        copy.lifespan=lifespan;
        return copy;
    }
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return net.minecraftforge.network.NetworkHooks.getEntitySpawningPacket(this);
    }
}
