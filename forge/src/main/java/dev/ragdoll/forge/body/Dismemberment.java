package dev.ragdoll.forge.body;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(modid="activeragdoll")
public final class Dismemberment {
   public static final String KEY="ActiveRagdollSevered";
   private Dismemberment() {}
   static void save(Mob mob,dev.ragdoll.nm.NmBody body) {
      if(body.severedMask()==0)return;
      var values=new net.minecraft.nbt.ListTag();
      for(double value:body.saveDetachedState()) values.add(net.minecraft.nbt.DoubleTag.valueOf(value));
      mob.getPersistentData().put(KEY+"Pose",values);
   }
   static void restore(Mob mob,dev.ragdoll.nm.NmBody body) {
      var values=mob.getPersistentData().getList(KEY+"Pose",net.minecraft.nbt.Tag.TAG_DOUBLE);
      double[] saved=new double[values.size()];for(int i=0;i<saved.length;i++)saved[i]=values.getDouble(i);
      body.restoreDetachedState(mob.getPersistentData().getInt(KEY),saved);
   }
   static void hit(Mob mob,DamageSource source,float damage) {
      if(!dev.ragdoll.forge.DismembermentOptions.ENABLED.get() || damage<6 || !(source.getDirectEntity() instanceof LivingEntity attacker)
         || !(attacker.getMainHandItem().getItem() instanceof SwordItem || attacker.getMainHandItem().getItem() instanceof AxeItem)) return;
      var host=BodyManager.ensure(mob,(ServerLevel)mob.level());if(host==null)return;
      var eye=attacker.getEyePosition();var look=attacker.getLookAngle();
      var hit=Wounds.entry(host.body.renderState(),new double[]{eye.x,eye.y,eye.z},new double[]{look.x,look.y,look.z},6,host.body.size());
      if(hit!=null && hit.part()!=1) cut(mob,hit.part()==0?0:hit.part()&~1,source);
   }
   public static boolean cut(Mob mob,int part) { return cut(mob,part,null); }

   private static boolean cut(Mob mob,int part,DamageSource ongoingHit) {
      if(!dev.ragdoll.forge.DismembermentOptions.ENABLED.get() || !HostTypes.eligible(mob) || !mob.isAlive() || !(mob.level() instanceof ServerLevel level))return false;
      var host=BodyManager.ensure(mob,level);if(host==null)return false;
      if(part!=0 && part!=2 && part!=4 && part!=6 && part!=8 || (host.body.severedMask()&(1<<part))!=0) return false;
      host.react();
      if(!(part==0?host.body.severHead():host.body.severLimb(part)))return false;

      mob.getPersistentData().putInt(KEY,host.body.severedMask());
      mob.stopUsingItem();mob.getNavigation().stop();
      if(part==2 || part==4) {
         boolean left=part==4;
         EquipmentSlot slot=(mob.getMainArm()==HumanoidArm.LEFT)==left?EquipmentSlot.MAINHAND:EquipmentSlot.OFFHAND;
         var item=mob.getItemBySlot(slot);
         if(!item.isEmpty()){mob.spawnAtLocation(item.copy());mob.setItemSlot(slot,net.minecraft.world.item.ItemStack.EMPTY);}
         // Bow/crossbow need both arms; drop them even when the string hand was lost.
         for(EquipmentSlot hand:new EquipmentSlot[]{EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND}) {
            var held=mob.getItemBySlot(hand);
            if(held.getItem() instanceof net.minecraft.world.item.BowItem || held.getItem() instanceof net.minecraft.world.item.CrossbowItem) {
               mob.spawnAtLocation(held.copy());mob.setItemSlot(hand,net.minecraft.world.item.ItemStack.EMPTY);
            }
         }
         if((host.body.severedMask()&0x3c)!=0x3c && slot==EquipmentSlot.MAINHAND) {
            var remaining=mob.getOffhandItem().copy();mob.setItemSlot(EquipmentSlot.OFFHAND,net.minecraft.world.item.ItemStack.EMPTY);
            mob.setLeftHanded(!left);mob.setItemSlot(EquipmentSlot.MAINHAND,remaining);
         }
      }
      save(mob,host.body);
      BodyIO.sendState(mob,host.body.renderState());
      if(part==0) {
         mob.setHealth(0);
         // During hurt(), vanilla will run death with the original attacker/source.
         // The admin command has no enclosing hurt call and must finish death here.
         if(ongoingHit==null) mob.die(level.damageSources().genericKill());
      }
      return true;
   }
   @SubscribeEvent public static void commands(RegisterCommandsEvent event) {
      event.getDispatcher().register(Commands.literal("ragdollsever").requires(s->s.hasPermission(2))
         .then(Commands.argument("target",EntityArgument.entity()).then(Commands.argument("limb",StringArgumentType.word())
         .suggests((context,builder)->net.minecraft.commands.SharedSuggestionProvider.suggest(new String[]{"head","right_arm","left_arm","right_leg","left_leg"},builder))
         .executes(context->{int part=switch(StringArgumentType.getString(context,"limb")){case "head"->0;case "right_arm"->2;case "left_arm"->4;case "right_leg"->6;case "left_leg"->8;default->-1;};
            return part>=0 && EntityArgument.getEntity(context,"target") instanceof Mob mob && cut(mob,part)?1:0;}))));
   }
}
