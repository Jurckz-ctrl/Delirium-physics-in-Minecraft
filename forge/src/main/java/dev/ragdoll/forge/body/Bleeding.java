package dev.ragdoll.forge.body;

import dev.ragdoll.nm.NmBody;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.pose.M;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.damagesource.DamageSource;

/** Bounded, persistent wounds anchored to the physical part rather than the vanilla hitbox. */
public final class Bleeding {
    public static final String KEY="RagdollBleeding";
    private Bleeding() {}

    /** Add a persistent wound at the already confirmed impact. Initial spray belongs to the hit caller. */
    public static void impact(Entity owner,NmBody body,Wounds.Entry entry,float damage,String kind) {
        if(entry!=null)add(owner,body,entry.part(),entry.world(),duration(damage),false,kind);
    }

    static void gunHit(Entity owner, NmBody body, int part, double[] point, float damage) {
        add(owner, body, part, point, duration(damage), false, "gun");
    }

    public static void sever(Entity owner,NmBody body,int upper) {
        double[] pivot=Skeleton.PIVOT[upper];
        double[] local={-pivot[0]/16*body.size().body,-pivot[1]/16*body.size().body,pivot[2]/16*body.size().body};
        double[] state=body.renderState();
        double[] point=world(state,1,local);
        add(owner,body,1,point,900,true);
        // The detached side follows its own native body after separation.
        add(owner,body,upper,point,480,true);
        if(owner.level() instanceof ServerLevel level) Wounds.bleed(level,point,new double[]{0,-1,0},1.5);
    }

    private static void add(Entity owner,NmBody body,int part,double[] point,int ticks,boolean cut) {
        add(owner,body,part,point,ticks,cut,"blood");
    }
    private static void add(Entity owner,NmBody body,int part,double[] point,int ticks,boolean cut,String kind) {
        double[] state=body.renderState(); int o=part*7;
        double[] q={state[o+3],state[o+4],state[o+5],state[o+6]};
        double[] local=M.rot(M.qConj(q),M.sub(point,new double[]{state[o],state[o+1],state[o+2]}));
        ListTag wounds=owner.getPersistentData().getList(KEY,Tag.TAG_COMPOUND);
        while(wounds.size()>=12) wounds.remove(0);
        CompoundTag wound=new CompoundTag();
        wound.putInt("Part",part);wound.putInt("Ticks",ticks);wound.putInt("Total",ticks);wound.putBoolean("Cut",cut);
        wound.putLong("Until",owner.level().getGameTime()+ticks);wound.putInt("NextDrop",8);
        wound.putDouble("X",local[0]);wound.putDouble("Y",local[1]);wound.putDouble("Z",local[2]);
        wounds.add(wound);owner.getPersistentData().put(KEY,wounds);
        long seed=BloodMarks.addSource(owner,part,local,body.size().part(part),cut,kind,ticks);
        wound.putLong("Source",seed);
        double scale=16/body.size().part(part);
        wound.put("Flow",BloodRunoff.start(part,new double[]{-local[0]*scale,-local[1]*scale,local[2]*scale}).save());
    }

    static double[] world(double[] pose,int part,double[] local) {
        int o=part*7;
        return M.add(new double[]{pose[o],pose[o+1],pose[o+2]},M.rot(new double[]{pose[o+3],pose[o+4],pose[o+5],pose[o+6]},local));
    }

    public static int duration(float damage) {
        return 200+(int)(Math.max(0,Math.min(20,Float.isNaN(damage)?0:damage))*20);
    }
    public static float intensity(int left,int total) {
        return (float)Math.pow(Math.max(0,Math.min(1,left/(double)Math.max(1,total))),.7);
    }
    public static int interval(int left,int total) {
        float flow=intensity(left,total);return 3+Math.round((1-flow)*(1-flow)*17);
    }
    public static void tick(Entity owner,NmBody body) {
        if(!(owner.level() instanceof ServerLevel level) || !owner.getPersistentData().contains(KEY))return;
        var data=owner.getPersistentData();ListTag wounds=data.getList(KEY,Tag.TAG_COMPOUND);
        double[] pose=null;int drops=0,stains=0;
        long now=level.getGameTime();
        for(int i=wounds.size()-1;i>=0;i--) {
            var w=wounds.getCompound(i);int part=w.getInt("Part");
            if(!w.contains("Until"))w.putLong("Until",now+Math.max(0,w.getInt("Ticks")));
            int left=(int)Math.max(0,Math.min(w.getInt("Ticks")-1,w.getLong("Until")-now));
            if(left<=0 || part<0 || part>=10){wounds.remove(i);continue;}
            w.putInt("Ticks",left);
            if(!w.contains("Total"))w.putInt("Total",left+1);
            float flow=intensity(left,w.getInt("Total"));
            if((owner.tickCount+i)%4!=0 && w.getInt("NextDrop")>1){w.putInt("NextDrop",w.getInt("NextDrop")-1);continue;}
            if(pose==null)pose=body.renderState();
            var tip=BloodRunoff.load(w.getCompound("Flow"));
            if(tip==null) {
                double scale=16/body.size().part(part);
                double[] local={w.getDouble("X"),w.getDouble("Y"),w.getDouble("Z")};
                if(!Double.isFinite(local[0]+local[1]+local[2])){wounds.remove(i);continue;}
                tip=BloodRunoff.start(part,new double[]{-local[0]*scale,-local[1]*scale,local[2]*scale});
            }
            if((owner.tickCount+i)%4==0 && stains<4 && w.getInt("Steps")<BloodRunoff.MAX_STEPS) {
                var next=BloodRunoff.next(tip,pose,body.size(),body.severedMask());
                if(next!=null){tip=next;w.putInt("Steps",w.getInt("Steps")+1);}
                if(BloodMarks.runoff(owner,tip,w.getLong("Source"),w.getLong("Until"),flow))
                    data.putBoolean("RagdollBloodDirty",true);
                stains++;
            }
            w.put("Flow",tip.save());
            int nextDrop=w.getInt("NextDrop")-1;w.putInt("NextDrop",nextDrop);
            if(nextDrop>0 || drops>=2)continue;
            // Blood pools/soaks on upward-facing clothing; never drip through the torso.
            if(BloodRunoff.normal(tip,pose)[1]>-.15) {w.putInt("NextDrop",4);continue;}
            boolean armor=BloodMarks.equipment(owner,BloodMarks.slot(tip.part())).getItem() instanceof net.minecraft.world.item.ArmorItem;
            double pad=armor?1.12:tip.part()==0?.62:.37;
            var at=BloodRunoff.world(tip,pose,body.size(),pad);
            if(!Double.isFinite(at[0]+at[1]+at[2])){wounds.remove(i);continue;}
            dev.ragdoll.forge.net.Net.blood(level,at,new double[]{0,-.025,0},flow>.22?2:1);
            w.putInt("NextDrop",interval(left,w.getInt("Total")));drops++;
        }
        if(data.getBoolean("RagdollBloodDirty") && (owner.tickCount%20==0 || wounds.isEmpty())) {
            BloodMarks.send(owner);data.remove("RagdollBloodDirty");
        }
        if(wounds.isEmpty())data.remove(KEY);
    }

    public static void transfer(Entity from,Entity to) {
        BloodMarks.transfer(from,to);
        if(from.getPersistentData().contains(KEY)) {
            to.getPersistentData().put(KEY,from.getPersistentData().getList(KEY,Tag.TAG_COMPOUND).copy());
            from.getPersistentData().remove(KEY);
        }
    }
}
