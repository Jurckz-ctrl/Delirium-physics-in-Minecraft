package dev.ragdoll.forge.body;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("activeragdoll_duel")
@PrefixGameTestTemplate(false)
public final class DuelGameTests {
    private static Zombie fighter(GameTestHelper h, int z) {
        for(int x=0;x<5;x++) for(int k=0;k<5;k++) h.setBlock(new BlockPos(x,0,k),Blocks.STONE);
        Zombie a=h.spawn(EntityType.ZOMBIE,new BlockPos(2,1,z));
        a.setBaby(false);
        // Keep AI fixtures from acquiring targets in neighbouring GameTest structures.
        a.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE).setBaseValue(4);
        a.setNoAi(true);
        a.setOnGround(true);
        a.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_SWORD));
        a.setYRot(z==1 ? 0 : 180);
        a.yBodyRot=a.yBodyRotO=a.getYRot();
        return a;
    }

    @GameTest(template="empty5x5",timeoutTicks=45)
    public static void contactOccursAfterWindup(GameTestHelper h) {
        Zombie a=fighter(h,1);
        var b=h.spawn(EntityType.COW,new BlockPos(2,1,3));
        b.setNoAi(true);
        float initial=b.getHealth();
        h.runAfterDelay(3,()->{
            a.doHurtTarget(b);
            h.assertTrue(b.getHealth()==initial,"immediate vanilla hit");
        });
        h.runAfterDelay(6,()->h.assertTrue(b.getHealth()==initial,"damage during windup"));
        h.runAfterDelay(13,()->{
            h.assertTrue(b.getHealth()<initial,"blade never connected");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=45)
    public static void retreatAvoidsCommittedSwing(GameTestHelper h) {
        Zombie a=fighter(h,1);
        var b=h.spawn(EntityType.COW,new BlockPos(2,1,3));
        b.setNoAi(true);
        float initial=b.getHealth();
        h.runAfterDelay(3,()->a.doHurtTarget(b));
        h.runAfterDelay(5,()->b.setPos(b.getX()+1.55,b.getY(),b.getZ()));
        h.runAfterDelay(18,()->{
            h.assertTrue(b.getHealth()==initial,"committed swing tracked a sidestep");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=45)
    public static void simultaneousThrustsBind(GameTestHelper h) {
        Zombie a=fighter(h,1), b=fighter(h,3);
        h.runAfterDelay(3,()->{
            Duels.begin(a,b,BladeMotion.THRUST);
            Duels.begin(b,a,BladeMotion.THRUST);
        });
        h.runAfterDelay(11,()->{
            h.assertTrue(a.getHealth()==a.getMaxHealth() && b.getHealth()==b.getMaxHealth(),"clash dealt damage");
            h.assertTrue(Duels.current(a)==BladeMotion.PARRY && Duels.current(b)==BladeMotion.PARRY,"missing recoil");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=45,batch="duelGuard")
    public static void guardCreatesCounterWindow(GameTestHelper h) {
        Zombie a=fighter(h,1), b=fighter(h,3);
        b.setPos(b.getX(),b.getY(),b.getZ()-.25);
        h.runAfterDelay(3,()->{
            b.setNoAi(false);
            b.setTarget(a);
            Duels.begin(b,a,BladeMotion.HIGH_GUARD);
            Duels.begin(a,b,BladeMotion.SWING);
        });
        h.succeedWhen(()->{
            h.assertTrue(b.getHealth()==b.getMaxHealth(),"guard failed");
            h.assertTrue(Duels.current(b)==BladeMotion.RIPOSTE,"guard did not counter, target="+b.getTarget()+" distance="+a.distanceTo(b));
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=45,batch="axeBind")
    public static void risingAxeCatchesFasterSword(GameTestHelper h) {
        Zombie a=fighter(h,1), b=fighter(h,3);
        b.setPos(b.getX(),b.getY(),b.getZ()-.5);
        b.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_AXE));
        h.runAfterDelay(3,()->{
            a.doHurtTarget(b);
            b.doHurtTarget(a);
        });
        h.runAfterDelay(11,()->{
            h.assertTrue(Duels.current(a)==BladeMotion.PARRY && Duels.current(b)==BladeMotion.PARRY,
                    "sword passed through raised axe");
            h.assertTrue(a.getHealth()==a.getMaxHealth() && b.getHealth()==b.getMaxHealth(),"early axe damage");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=45,batch="axeReply")
    public static void lateAxeRaisesGuardAndAnswersSword(GameTestHelper h) {
        Zombie a=fighter(h,1), b=fighter(h,3);
        b.setPos(b.getX(),b.getY(),b.getZ()-.45);
        b.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_AXE));
        b.setItemSlot(EquipmentSlot.OFFHAND,new ItemStack(Items.SHIELD));
        h.runAfterDelay(3,()->a.doHurtTarget(b));
        h.runAfterDelay(5,()->{
            b.setNoAi(false);
            b.setTarget(a);
            b.setYRot(180);
            b.setYHeadRot(180);
            b.startUsingItem(net.minecraft.world.InteractionHand.OFF_HAND);
            b.doHurtTarget(a);
            h.assertTrue(Duels.current(b)==BladeMotion.HIGH_GUARD,"late axe ignored the incoming sword");
        });
        h.runAfterDelay(11,()->{
            h.assertTrue(Duels.current(a)==BladeMotion.PARRY && Duels.current(b)==BladeMotion.PARRY,
                    "weapons did not bind");
            h.assertTrue(a.getHealth()==a.getMaxHealth() && b.getHealth()==b.getMaxHealth(),"bind did damage");
        });
        h.runAfterDelay(15,()->{
            h.assertTrue(Duels.current(b)==BladeMotion.CHOP,"axe did not take the opening");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=45)
    public static void losingWeaponCancelsAttack(GameTestHelper h) {
        Zombie a=fighter(h,1);
        var b=h.spawn(EntityType.COW,new BlockPos(2,1,3));
        b.setNoAi(true);
        h.runAfterDelay(3,()->a.doHurtTarget(b));
        h.runAfterDelay(5,()->a.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY));
        h.runAfterDelay(12,()->{
            h.assertTrue(b.getHealth()==b.getMaxHealth(),"disarmed strike still landed");
            h.assertTrue(Duels.current(a)==BladeMotion.STOP,"stale turn after disarm");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=45)
    public static void wallClipsCommittedStrike(GameTestHelper h) {
        Zombie a=fighter(h,1);
        var b=h.spawn(EntityType.COW,new BlockPos(2,1,3));
        b.setNoAi(true);
        h.runAfterDelay(3,()->a.doHurtTarget(b));
        h.runAfterDelay(5,()->h.setBlock(new BlockPos(2,2,2),Blocks.STONE));
        h.runAfterDelay(13,()->{
            h.assertTrue(b.getHealth()==b.getMaxHealth(),"strike passed through a new wall");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=45,batch="duelGuard")
    public static void opposingCutsBindWithoutDodging(GameTestHelper h) {
        Zombie a=fighter(h,1), b=fighter(h,3);
        b.setPos(b.getX(),b.getY(),b.getZ()-.45);
        double start=b.getX();
        h.runAfterDelay(3,()->{
            b.setNoAi(false);
            b.setTarget(a);
            Duels.begin(b,a,BladeMotion.SWING);
            Duels.begin(a,b,BladeMotion.SWING);
        });
        h.succeedWhen(()->{
            h.assertTrue(Duels.current(a)==BladeMotion.PARRY && Duels.current(b)==BladeMotion.PARRY,
                    "opposing swings never made blade contact");
            h.assertTrue(Math.abs(b.getX()-start)<.05,"defender strafed out of the exchange");
            h.assertTrue(b.getHealth()==b.getMaxHealth() && a.getHealth()==a.getMaxHealth(),"bind dealt damage");
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=45,batch="duelGuard")
    public static void closeFightersHoldTheirLine(GameTestHelper h) {
        Zombie a=fighter(h,1), b=fighter(h,2);
        double x=b.getX(), z=b.getZ();
        h.runAfterDelay(3,()->{
            b.setNoAi(false);
            b.setTarget(a);
            Duels.steer(b);
            h.assertTrue(b.xxa==0 && b.zza==0,"idle fighter circled or retreated");
            Duels.begin(b,a,BladeMotion.SLASH);
        });
        h.runAfterDelay(14,()->{
            h.assertTrue(Math.abs(b.getX()-x)<.05 && b.getZ()-z<.06,"attacker dodged during recovery");
            h.assertTrue(a.getHealth()<a.getMaxHealth(),"close swing missed");
            var marks=BloodMarks.data(a).getList("Marks",10);
            var wounds=a.getPersistentData().getList(Bleeding.KEY,10);
            h.assertTrue(!marks.isEmpty() && !wounds.isEmpty(),"cut left no bleeding wound");
            var mark=marks.getCompound(0);
            var wound=wounds.getCompound(0);
            h.assertTrue(mark.getString("Kind").equals("slash") && mark.contains("CutX"),"missing oriented cut");
            h.assertTrue(mark.getInt("Part")==wound.getInt("Part")
                    && Math.abs(mark.getDouble("X")+16*wound.getDouble("X"))<1e-5
                    && Math.abs(mark.getDouble("Y")+16*wound.getDouble("Y"))<1e-5
                    && Math.abs(mark.getDouble("Z")-16*wound.getDouble("Z"))<1e-5,"blood source moved off the cut");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=45)
    public static void delayedStrikeReachesNativeBody(GameTestHelper h) {
        Zombie a=fighter(h,1), b=fighter(h,3);
        b.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
        // Exercise the explicit puncture clip independently of the sword AI's cut selection.
        h.runAfterDelay(3,()->Duels.begin(a,b,BladeMotion.THRUST));
        h.runAfterDelay(13,()->{
            h.assertTrue(b.getHealth()<b.getMaxHealth(),"host never received delayed damage");
            h.assertTrue(BodyManager.hasBody(b),"no native reaction");
            var marks=BloodMarks.data(b).getList("Marks",10);
            h.assertTrue(!marks.isEmpty() && marks.getCompound(0).getString("Kind").equals("stab"),"missing puncture");
            h.assertTrue(!b.getPersistentData().getList(Bleeding.KEY,10).isEmpty(),"puncture did not bleed");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=70,batch="combatBalance")
    public static void ordinaryBladeHitKeepsFooting(GameTestHelper h) {
        Zombie a=fighter(h,1), b=fighter(h,3);
        b.setItemSlot(EquipmentSlot.CHEST,new ItemStack(Items.IRON_CHESTPLATE));
        b.setPos(b.getX(),b.getY(),b.getZ()-.48);
        double floor=b.getY();
        h.runAfterDelay(3,()->a.doHurtTarget(b));
        for (int tick=4;tick<=20;tick++) h.runAfterDelay(tick,()->{
            h.assertTrue(b.getY()<floor+.08,"grounded defender jumped after an ordinary cut");
            h.assertTrue(b.getDeltaMovement().y<.1,"ordinary cut added upward knockback");
        });
        h.runAfterDelay(14,()->h.assertTrue(b.getHealth()<b.getMaxHealth(),"test missed the defender"));
        for (int i=13;i<=41;i++) h.runAfterDelay(i,()->{
            h.assertTrue(!BodyManager.isRecoveringFromHit(b),"ordinary sword strike disabled locomotion at "+b.tickCount);
            h.assertTrue(BodyManager.drawnChest(b).y>b.getY()+.75,"defender collapsed");
        });
        h.runAfterDelay(43,h::succeed);
    }

    @GameTest(template="empty5x5",timeoutTicks=110,batch="exchange")
    public static void swordsCloseFromRangeAndTradeCuts(GameTestHelper h) {
        Zombie a=fighter(h,1), b=fighter(h,3);
        a.setPos(a.getX(),a.getY(),a.getZ()-.25);
        b.setPos(b.getX(),b.getY(),b.getZ()+.25);
        double floor=a.getY();
        int[] cuts={0,0};
        BladeMotion[] last={BladeMotion.STOP,BladeMotion.STOP};
        Zombie[] fighters={a,b};
        for(Zombie mob:fighters) {
            mob.setItemSlot(EquipmentSlot.CHEST,new ItemStack(Items.IRON_CHESTPLATE));
            mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(100);
            mob.setHealth(100);
        }
        h.runAfterDelay(3,()->{
            a.setNoAi(false);
            b.setNoAi(false);
            a.setTarget(b);
            b.setTarget(a);
            a.doHurtTarget(b);
            h.assertTrue(Duels.current(a).cuts(),"sword thrust from outside cutting distance");
        });
        for(int tick=4;tick<=84;tick++) h.runAfterDelay(tick,()->{
            for(int i=0;i<2;i++) {
                Zombie mob=fighters[i];
                var move=Duels.current(mob);
                h.assertTrue(!move.attacks() || move==BladeMotion.SWING || move==BladeMotion.RIPOSTE,
                        "sword switched away from overhead cuts");
                if (move.cuts() && move!=last[i]) cuts[i]++;
                last[i]=move;
                h.assertTrue(mob.getY()<floor+.12,"fighter hopped during exchange at "+mob.tickCount);
            }
        });
        h.runAfterDelay(85,()->{
            h.assertTrue(cuts[0]>=2 && cuts[1]>=2,"missing exchanges: "+cuts[0]+"/"+cuts[1]);
            h.assertTrue(a.getHealth()<100 || b.getHealth()<100,"neither sword connected");
            h.assertTrue(a.distanceTo(b)<2,"fighters drifted out of range");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=40,batch="weapons")
    public static void drownedDrivesTridentFromRange(GameTestHelper h) {
        checkWeapon(h,EntityType.DROWNED,Items.TRIDENT,1.80,BladeMotion.SPEAR);
    }

    @GameTest(template="empty5x5",timeoutTicks=40,batch="weapons")
    public static void vindicatorChopsAtCloseRange(GameTestHelper h) {
        checkWeapon(h,EntityType.VINDICATOR,Items.IRON_AXE,1.30,BladeMotion.CHOP);
    }

    private static void checkWeapon(GameTestHelper h,EntityType<? extends net.minecraft.world.entity.Mob> type,
                                    net.minecraft.world.item.Item item,double distance,BladeMotion expected) {
        var target=fighter(h,3);
        var attacker=h.spawn(type,new BlockPos(2,1,1));
        attacker.setNoAi(true);
        attacker.setOnGround(true);
        attacker.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(item));
        target.setPos(target.getX(),target.getY(),attacker.getZ()+distance);
        h.runAfterDelay(4,()->{
            attacker.doHurtTarget(target);
            h.assertTrue(Duels.current(attacker)==expected,"incorrect attack for "+item);
        });
        h.runAfterDelay(19,()->{
            h.assertTrue(target.getHealth()<target.getMaxHealth(),item+" did not connect");
            h.succeed();
        });
    }

    @GameTest(template="empty5x5",timeoutTicks=120,batch="combatBalance")
    public static void crossbowStrafeCanReverseWhileShooting(GameTestHelper h) {
        strafe(h,false);
    }

    @GameTest(template="empty5x5",timeoutTicks=120,batch="combatBalance")
    public static void crossbowCanFinishStepWhenTargetChanges(GameTestHelper h) {
        strafe(h,true);
    }

    private static void strafe(GameTestHelper h, boolean dropTarget) {
        Zombie archer=fighter(h,1);
        var target=h.spawn(EntityType.COW,new BlockPos(2,1,4));
        target.setNoAi(true);
        archer.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.CROSSBOW));
        target.setInvulnerable(dropTarget);
        archer.setTarget(target);
        archer.setAggressive(true);
        double start=archer.getX();
        for(int i=4;i<90;i++) {
            int tick=i;
            h.runAfterDelay(i,()->{
                archer.setOnGround(true);
                archer.setPos(archer.getX()+(tick%20<10?.11:-.11),archer.getY(),archer.getZ());
                if(dropTarget && tick==74) archer.setTarget(null);
                if((!dropTarget || tick<74) && tick%20==6) {
                    var arrow=new net.minecraft.world.entity.projectile.Arrow(h.getLevel(),archer);
                    arrow.setShotFromCrossbow(true);
                    arrow.setDeltaMovement(0,.02,3);
                    h.getLevel().addFreshEntity(arrow);
                }
                h.assertTrue(!BodyManager.isRecoveringFromHit(archer),"shooter fell on tick "+tick);
                h.assertTrue(BodyManager.drawnChest(archer).y>archer.getY()+.75,"shooter collapsed");
            });
        }
        h.runAfterDelay(90,()->{
            h.assertTrue(Math.abs(archer.getX()-start)<3,"uncontrolled strafe drift");
            h.succeed();
        });
    }
}
