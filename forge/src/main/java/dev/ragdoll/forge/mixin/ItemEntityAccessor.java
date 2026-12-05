package dev.ragdoll.forge.mixin;

import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.UUID;

@Mixin(ItemEntity.class)
public interface ItemEntityAccessor {
    @Accessor("age")
    void activeragdoll$setAge(int age);

    @Accessor("pickupDelay")
    int activeragdoll$pickupDelay();

    @Accessor("target")
    UUID activeragdoll$target();
}
