package dev.ragdoll.forge.entity;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import org.joml.Quaternionf;

/** A real collectible item entity, with a dedicated full-model renderer and no idle bobbing. */
public final class DroppedWeaponEntity extends ItemEntity {
    private static final EntityDataAccessor<Boolean> LEFT = SynchedEntityData.defineId(DroppedWeaponEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> HAND_SCALE = SynchedEntityData.defineId(DroppedWeaponEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Quaternionf> INIT_ROT = SynchedEntityData.defineId(DroppedWeaponEntity.class, EntityDataSerializers.QUATERNION);

    public DroppedWeaponEntity(EntityType<? extends DroppedWeaponEntity> type, Level level) {super(type,level);}

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(LEFT, false);
        entityData.define(HAND_SCALE, 1f);
        entityData.define(INIT_ROT, new Quaternionf(0, 0, 0, 0));
    }

    public void setHandPresentation(boolean left, float scale) {
        entityData.set(LEFT, left);
        entityData.set(HAND_SCALE, scale);
    }

    public void setInitialOrientation(Quaternionf rotation) {
        entityData.set(INIT_ROT, rotation == null ? new Quaternionf(0, 0, 0, 0) : new Quaternionf(rotation));
    }

    public boolean leftHand() { return entityData.get(LEFT); }
    public float handScale() { return entityData.get(HAND_SCALE); }
    public Quaternionf initialOrientation() {
        Quaternionf q = entityData.get(INIT_ROT);
        return q.lengthSquared() > 0.5f && q.isFinite() ? new Quaternionf(q).normalize() : null;
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("RagdollLeftHand", leftHand());
        tag.putFloat("RagdollHandScale", handScale());
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setHandPresentation(tag.getBoolean("RagdollLeftHand"),
                net.minecraft.util.Mth.clamp(tag.contains("RagdollHandScale") ? tag.getFloat("RagdollHandScale") : 1f, .3f, 2f));
    }

    /** Pickup particles call ItemEntity.copy; vanilla loses the subclass but retains its entity type. */
    @Override public DroppedWeaponEntity copy() {
        var copy=new DroppedWeaponEntity(dev.ragdoll.forge.RagdollForge.DROPPED_WEAPON.get(),level());
        copy.setItem(getItem().copy());
        copy.copyPosition(this);
        copy.setDeltaMovement(getDeltaMovement());
        copy.tickCount=tickCount;
        copy.setOnGround(onGround());
        copy.lifespan=lifespan;
        copy.setHandPresentation(leftHand(), handScale());
        copy.setInitialOrientation(initialOrientation());
        return copy;
    }
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return net.minecraftforge.network.NetworkHooks.getEntitySpawningPacket(this);
    }
}
