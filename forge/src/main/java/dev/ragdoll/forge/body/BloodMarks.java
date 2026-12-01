package dev.ragdoll.forge.body;

import dev.ragdoll.forge.net.Net;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.nbt.*;
import net.minecraft.world.entity.Entity;

/** Permanent cosmetic marks are separate from expiring wound timers. */

public final class BloodMarks {
    public static final int WOUND_LIFETIME=2400;
    public static final String KEY="RagdollBloodMarks";
    public static final int MAX=24;
    private BloodMarks() {}
    public static void add(Entity owner,int part,double[] local,double scale,boolean cut) {
        add(owner,part,local,scale,cut,"blood");
    }
    public static void add(Entity owner,int part,double[] local,double scale,boolean cut,String kind) {
        if(part<0 || part>=10 || !Double.isFinite(local[0]+local[1]+local[2]))return;
        var marks=owner.getPersistentData().getList(KEY,Tag.TAG_COMPOUND);
        while(marks.size()>=MAX)marks.remove(0);
        var mark=new CompoundTag();mark.putInt("Part",part);
        mark.putDouble("X",-local[0]*16/scale);mark.putDouble("Y",-local[1]*16/scale);mark.putDouble("Z",local[2]*16/scale);
        mark.putFloat("Radius",cut?2.1f:1.4f);mark.putLong("Born",owner.level().getGameTime());mark.putLong("Seed",owner.level().random.nextLong());
        if(!kind.equals("blood")){mark.putString("Kind",kind);mark.putFloat("Radius",kind.equals("slash")?2.2f:1.3f);}
        marks.add(mark);owner.getPersistentData().put(KEY,marks);

        stainArmor(owner,mark);
        send(owner);
    }
    public static net.minecraft.world.entity.EquipmentSlot slot(int part) {
        return part==0?net.minecraft.world.entity.EquipmentSlot.HEAD:part<6?net.minecraft.world.entity.EquipmentSlot.CHEST
            :part==7||part==9?net.minecraft.world.entity.EquipmentSlot.FEET:net.minecraft.world.entity.EquipmentSlot.LEGS;
    }
    public static net.minecraft.world.item.ItemStack equipment(Entity owner,net.minecraft.world.entity.EquipmentSlot slot) {
        return owner instanceof net.minecraft.world.entity.LivingEntity living?living.getItemBySlot(slot)
            :owner instanceof dev.ragdoll.forge.entity.RagdollEntity corpse?corpse.equipment(slot):net.minecraft.world.item.ItemStack.EMPTY;
    }
    public static CompoundTag data(Entity owner) {var tag=new CompoundTag();tag.put("Marks",owner.getPersistentData().getList(KEY,Tag.TAG_COMPOUND).copy());return tag;}
    public static void send(Entity owner) {Net.toTracking(owner,new Net.Marks(owner.getId(),data(owner)));}
    public static void transfer(Entity from,Entity to) {
        if(from.getPersistentData().contains(KEY)) {to.getPersistentData().put(KEY,from.getPersistentData().getList(KEY,Tag.TAG_COMPOUND).copy());send(to);}
    }
    private static void stainArmor(Entity owner,CompoundTag mark) {
        var slot=slot(mark.getInt("Part"));
        var stack=equipment(owner,slot);
        if(!(stack.getItem() instanceof net.minecraft.world.item.ArmorItem armor) || armor.getEquipmentSlot()!=slot)return;
        var copy=stack.copy();var list=copy.getOrCreateTag().getList(KEY,Tag.TAG_COMPOUND);
        while(list.size()>=MAX)list.remove(0);
        var stain=mark.copy();stain.remove("Kind");stain.putBoolean("Armor",true);list.add(stain);copy.getOrCreateTag().put(KEY,list);
        if(owner instanceof net.minecraft.world.entity.LivingEntity living)living.setItemSlot(slot,copy);
        else if(owner instanceof dev.ragdoll.forge.entity.RagdollEntity corpse)corpse.setBloodEquipment(slot,copy);
    }
}

