package dev.ragdoll.forge.net;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.AnimationFrames;
import dev.ragdoll.forge.body.BladeHit;
import dev.ragdoll.forge.body.GravityGun;
import dev.ragdoll.forge.body.ImpactMaterial;
import dev.ragdoll.forge.body.ItemPhysics;
import dev.ragdoll.forge.body.ItemPickup;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/** Forge network protocol for ragdoll poses, gaits, wounds/blood, gravity gun actions, manual pickup, and physical dropped-item sync. */
public final class Net {
    private Net() {}

    private static final String VERSION = "23";
    // Optional on both sides: a vanilla client can join, it just sees vanilla mobs.
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(RagdollForge.MOD_ID, "main"), () -> VERSION,
            v -> v.equals(VERSION) || v.equals(NetworkRegistry.ABSENT.version()) || v.equals(NetworkRegistry.ACCEPTVANILLA),
            v -> v.equals(VERSION) || v.equals(NetworkRegistry.ABSENT.version()) || v.equals(NetworkRegistry.ACCEPTVANILLA));

    private static boolean registered;

    public static void register() {
        if (registered) return;
        registered = true;
        int id = 0;
        CHANNEL.registerMessage(id++, State.class, State::write, State::read, State::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, Drop.class, Drop::write, Drop::read, Drop::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, Wounds.class, Wounds::write, Wounds::read, Wounds::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, Marks.class, Marks::write, Marks::read, Marks::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, Blood.class, Blood::write, Blood::read, Blood::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, Blade.class, Blade::write, Blade::read, Blade::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, Impact.class, Impact::write, Impact::read, Impact::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, Shot.class, Shot::write, Shot::read, Shot::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, AnimationGait.class, AnimationGait::write, AnimationGait::read,
                AnimationGait::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, CorpseCreated.class, CorpseCreated::write, CorpseCreated::read, CorpseCreated::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, GravityAction.class, GravityAction::write, GravityAction::read,
                GravityAction::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, PickUpItem.class, PickUpItem::write, PickUpItem::read,
                PickUpItem::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id++, ItemPose.class, ItemPose::write, ItemPose::read,
                ItemPose::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(id++, ItemShapeProfile.class, ItemShapeProfile::write, ItemShapeProfile::read,
                ItemShapeProfile::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    public static void toTracking(Entity e, Object msg) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> e), msg);
    }

    public static void toPlayer(ServerPlayer p, Object msg) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> p), msg);
    }

    /** Only the action is sent. The server picks the body and attachment from the player's look. */
    public record GravityAction(GravityGun.Action action) {
        void write(FriendlyByteBuf buf) { buf.writeEnum(action); }
        static GravityAction read(FriendlyByteBuf buf) { return new GravityAction(buf.readEnum(GravityGun.Action.class)); }
        static void handle(GravityAction msg, Supplier<NetworkEvent.Context> context) {
            var ctx = context.get();
            var player = ctx.getSender();
            if (player != null) ctx.enqueueWork(() -> GravityGun.use(player, msg.action));
            ctx.setPacketHandled(true);
        }
    }

    /** The authoritative look ray, blocking geometry and inventory all come from the server. */
    public record PickUpItem() {
        void write(FriendlyByteBuf buf) {}
        static PickUpItem read(FriendlyByteBuf buf) { return new PickUpItem(); }
        static void handle(PickUpItem message, Supplier<NetworkEvent.Context> context) {
            var ctx = context.get();
            var player = ctx.getSender();
            if (player != null) ctx.enqueueWork(() -> ItemPickup.pickUp(player));
            ctx.setPacketHandled(true);
        }
    }

    public record ItemPose(int id, Vec3 center, Quaternionf orientation, Vec3 velocity, Vector3f angular, boolean sleeping) {
        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(id);
            buf.writeDouble(center.x);
            buf.writeDouble(center.y);
            buf.writeDouble(center.z);
            buf.writeQuaternion(orientation);
            buf.writeFloat((float) velocity.x);
            buf.writeFloat((float) velocity.y);
            buf.writeFloat((float) velocity.z);
            buf.writeVector3f(angular);
            buf.writeBoolean(sleeping);
        }
        static ItemPose read(FriendlyByteBuf buf) {
            int id = buf.readVarInt();
            Vec3 center = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
            Quaternionf orientation = buf.readQuaternion();
            Vec3 velocity = new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
            Vector3f angular = buf.readVector3f();
            boolean sleeping = buf.readBoolean();
            return new ItemPose(id, center, orientation, velocity, angular, sleeping);
        }
        static void handle(ItemPose message, Supplier<NetworkEvent.Context> context) {
            var ctx = context.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.ragdoll.forge.client.ClientNet.itemPose(message)));
            ctx.setPacketHandled(true);
        }
    }

    public record ItemShapeProfile(String key, float x, float y, float z, List<ItemPhysics.Part> parts) {
        void write(FriendlyByteBuf buf) {
            buf.writeUtf(key, 160);
            buf.writeFloat(x);
            buf.writeFloat(y);
            buf.writeFloat(z);
            buf.writeVarInt(parts.size());
            for (var p : parts) {
                buf.writeFloat(p.x());
                buf.writeFloat(p.y());
                buf.writeFloat(p.z());
                buf.writeFloat(p.width());
                buf.writeFloat(p.length());
                buf.writeFloat(p.depth());
                buf.writeFloat(p.radius());
            }
        }
        static ItemShapeProfile read(FriendlyByteBuf buf) {
            String key = buf.readUtf(160);
            float x = buf.readFloat(), y = buf.readFloat(), z = buf.readFloat();
            int count = buf.readVarInt();
            if (count < 1 || count > 10) return new ItemShapeProfile("", 0, 0, 0, List.of());
            List<ItemPhysics.Part> parts = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                parts.add(new ItemPhysics.Part(buf.readFloat(), buf.readFloat(), buf.readFloat(),
                        buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat()));
            }
            return new ItemShapeProfile(key, x, y, z, parts);
        }
        static void handle(ItemShapeProfile message, Supplier<NetworkEvent.Context> context) {
            var ctx = context.get();
            if (ctx.getSender() != null && !message.key.isEmpty()) {
                ctx.enqueueWork(() -> ItemPhysics.registerShapeProfile(message.key, message.x, message.y, message.z, message.parts));
            }
            ctx.setPacketHandled(true);
        }
    }

    /** Remote entities do not accumulate the authoritative walkDist while interpolating network positions. */
    public record AnimationGait(int id, AnimationFrames.Gait gait) {
        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(id);
            buf.writeFloat(gait.previousPhase());
            buf.writeFloat(gait.phase());
            buf.writeFloat(gait.amount());
            buf.writeFloat(gait.previousYaw());
            buf.writeFloat(gait.yaw());
            buf.writeFloat(gait.previousAmount());
        }

        static AnimationGait read(FriendlyByteBuf buf) {
            int id = buf.readVarInt();
            float previousPhase = buf.readFloat(), phase = buf.readFloat(), amount = buf.readFloat();
            float previousYaw = buf.readFloat(), yaw = buf.readFloat();
            float previousAmount = buf.isReadable() ? buf.readFloat() : amount;
            return new AnimationGait(id, new AnimationFrames.Gait(previousPhase, phase, amount, previousYaw, yaw, previousAmount));
        }

        static void handle(AnimationGait msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.ragdoll.forge.client.ClientNet.gait(msg.id, msg.gait)));
            ctx.get().setPacketHandled(true);
        }
    }

    /** Render state: 7 numbers per drawn box (position as doubles, rotation as floats). */
    public record State(int id, double[] state, boolean combatAllowed, int shotAge, int severed) {
        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(id);
            buf.writeVarInt(severed);
            buf.writeBoolean(combatAllowed);
            buf.writeByte(shotAge);
            for (int i = 0; i < Skeleton.PARTS * 7; i++) {
                if (i % 7 < 3) buf.writeDouble(state[i]);
                else buf.writeFloat((float) state[i]);
            }
        }

        static State read(FriendlyByteBuf buf) {
            int id = buf.readVarInt();
            int severed = buf.readVarInt();
            boolean combatAllowed = buf.readBoolean();
            int shotAge = buf.readByte();
            double[] s = new double[Skeleton.PARTS * 7];
            for (int i = 0; i < s.length; i++) s[i] = i % 7 < 3 ? buf.readDouble() : buf.readFloat();
            return new State(id, s, combatAllowed, shotAge, severed);
        }

        static void handle(State msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.ragdoll.forge.client.ClientNet.state(msg.id, msg.state, msg.combatAllowed, msg.shotAge, msg.severed)));
            ctx.get().setPacketHandled(true);
        }
    }

    public record Blade(int attacker, long start, dev.ragdoll.forge.body.DuelPose.Path path) {
        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(attacker).writeVarLong(start);
            buf.writeEnum(path.move());
            buf.writeFloat(path.yaw()).writeFloat(path.slope()).writeFloat(path.length()).writeBoolean(path.left()).writeBoolean(path.support()).writeFloat(path.loadRatio());
        }
        static Blade read(FriendlyByteBuf buf) {
            return new Blade(buf.readVarInt(), buf.readVarLong(), new dev.ragdoll.forge.body.DuelPose.Path(
                    buf.readEnum(dev.ragdoll.forge.body.BladeMotion.class), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readBoolean(), buf.readBoolean(), buf.readFloat()));
        }
        static void handle(Blade msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.ragdoll.forge.client.BladePose.receive(msg)));
            ctx.get().setPacketHandled(true);
        }
    }

    public record Impact(int attacker, int victim, long tick, BladeHit hit) {
        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(attacker).writeVarInt(victim).writeVarLong(tick);
            buf.writeByte(hit.part());
            buf.writeVector3f(hit.local().toVector3f());
            buf.writeVector3f(hit.inset().toVector3f());
            buf.writeVector3f(hit.force().toVector3f());
            buf.writeFloat(hit.phase()).writeFloat(hit.fraction());
            buf.writeEnum(hit.motion());
            buf.writeFloat(hit.strain());
        }
        static Impact read(FriendlyByteBuf buf) {
            return new Impact(buf.readVarInt(),buf.readVarInt(),buf.readVarLong(),
                    new BladeHit(buf.readUnsignedByte(),new Vec3(buf.readVector3f()),new Vec3(buf.readVector3f()),
                            new Vec3(buf.readVector3f()),buf.readFloat(),buf.readFloat(),buf.readEnum(dev.ragdoll.forge.body.BladeMotion.class),buf.readFloat()));
        }
        static void handle(Impact msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.ragdoll.forge.client.BladePose.receive(msg)));
            ctx.get().setPacketHandled(true);
        }
    }

    public record Shot(int id) {
        void write(FriendlyByteBuf buf) { buf.writeVarInt(id); }
        static Shot read(FriendlyByteBuf buf) { return new Shot(buf.readVarInt()); }

        static void handle(Shot msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.ragdoll.forge.client.ClientNet.shot(msg.id)));
            ctx.get().setPacketHandled(true);
        }
    }

    /** Sent after the server has inserted the replacement entity, including to late trackers. */
    public record CorpseCreated(int id) {
        void write(FriendlyByteBuf buf) { buf.writeVarInt(id); }
        static CorpseCreated read(FriendlyByteBuf buf) { return new CorpseCreated(buf.readVarInt()); }
        static void handle(CorpseCreated msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.ragdoll.forge.client.ClientNet.corpseCreated(msg.id)));
            ctx.get().setPacketHandled(true);
        }
    }

    public record Drop(int id) {
        void write(FriendlyByteBuf buf) { buf.writeVarInt(id); }

        static Drop read(FriendlyByteBuf buf) { return new Drop(buf.readVarInt()); }

        static void handle(Drop msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.ragdoll.forge.client.ClientNet.drop(msg.id)));
            ctx.get().setPacketHandled(true);
        }
    }

    /** Arrows stuck in an entity: part, point (model px), direction (model space). */
    public record Wounds(int id, List<float[]> arrows) {
        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(id);
            buf.writeVarInt(arrows.size());
            for (float[] a : arrows) {
                buf.writeByte((int) a[0]);
                for (int k = 1; k < 7; k++) buf.writeFloat(a[k]);
            }
        }

        static Wounds read(FriendlyByteBuf buf) {
            int id = buf.readVarInt();
            int n = buf.readVarInt();
            List<float[]> arrows = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                float[] a = new float[7];
                a[0] = buf.readByte();
                for (int k = 1; k < 7; k++) a[k] = buf.readFloat();
                arrows.add(a);
            }
            return new Wounds(id, arrows);
        }

        static void handle(Wounds msg, Supplier<NetworkEvent.Context> ctx) {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> dev.ragdoll.forge.client.ClientNet.wounds(msg.id, msg.arrows)));
            ctx.get().setPacketHandled(true);
        }
    }
   public static void blood(net.minecraft.server.level.ServerLevel level,double[] at,double[] velocity,int count) {
      blood(level, at, velocity, count, false, ImpactMaterial.BLOOD);
   }
   public static void impactBurst(net.minecraft.server.level.ServerLevel level, double[] at, double[] velocity, int count, ImpactMaterial material) {
      blood(level, at, velocity, count, false, material);
   }
   public static void runoffDrop(net.minecraft.server.level.ServerLevel level, double[] at, int count) {
      blood(level, at, new double[]{0, -.025, 0}, count, true, ImpactMaterial.BLOOD);
   }
   private static void blood(net.minecraft.server.level.ServerLevel level,double[] at,double[] velocity,int count, boolean runoff, ImpactMaterial material) {
      if(at==null || !Double.isFinite(at[0]+at[1]+at[2]+velocity[0]+velocity[1]+velocity[2])) return;
      long seed=level.random.nextLong();
      if (!runoff && !material.isBone()) dev.ragdoll.forge.body.BloodSplashes.burst(level,at,velocity,count,seed);

      CHANNEL.send(PacketDistributor.NEAR.with(()->new PacketDistributor.TargetPoint(at[0],at[1],at[2],48,level.dimension())),
         new Blood(level.dimension().location(),at[0],at[1],at[2],(float)velocity[0],(float)velocity[1],(float)velocity[2],Math.max(1,Math.min(32,count)),seed,runoff,material));
   }
   public record Blood(ResourceLocation dimension,double x,double y,double z,float vx,float vy,float vz,int count,long seed,
                       boolean runoff, ImpactMaterial material) {
      void write(FriendlyByteBuf b) {b.writeResourceLocation(dimension);b.writeDouble(x);b.writeDouble(y);b.writeDouble(z);b.writeFloat(vx);b.writeFloat(vy);b.writeFloat(vz);b.writeByte(count);b.writeLong(seed);b.writeBoolean(runoff);b.writeEnum(material);}
      static Blood read(FriendlyByteBuf b) {return new Blood(b.readResourceLocation(),b.readDouble(),b.readDouble(),b.readDouble(),b.readFloat(),b.readFloat(),b.readFloat(),b.readUnsignedByte(),b.readLong(),b.readBoolean(),b.readEnum(ImpactMaterial.class));}
      static void handle(Blood msg,Supplier<NetworkEvent.Context> ctx) {
         ctx.get().enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->dev.ragdoll.forge.client.ClientBlood.spawn(msg)));
         ctx.get().setPacketHandled(true);
      }
   }


   public record Marks(int id,net.minecraft.nbt.CompoundTag data) {
      void write(FriendlyByteBuf b) {b.writeVarInt(id);b.writeNbt(data);}
      static Marks read(FriendlyByteBuf b) {return new Marks(b.readVarInt(),b.readNbt());}
      static void handle(Marks msg,Supplier<NetworkEvent.Context> ctx) {
         ctx.get().enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->dev.ragdoll.forge.client.BodyBlood.receive(msg.id,msg.data)));
         ctx.get().setPacketHandled(true);
      }
   }


}
