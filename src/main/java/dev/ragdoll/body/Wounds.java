package dev.ragdoll.body;

import dev.ragdoll.RagdollMod;
import dev.ragdoll.physics.Skeleton;
import dev.ragdoll.physics.BipedSize;
import dev.ragdoll.pose.M;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Arrows stuck where they really hit (on the struck body box, in its model space, so they ride
 * along with the ragdoll and with the vanilla animation) and blood spraying from hits.
 */
public final class Wounds {
    private Wounds() {}

    public static final int MAX_ARROWS = 12;

    /** One stuck arrow: render box index, point in absolute model px, flight direction in model space. */
    public record Arrow(int part, float px, float py, float pz, float dx, float dy, float dz) {}

    private static final Map<Entity, List<Arrow>> ARROWS = new WeakHashMap<>();

    /** Where a ray first enters the drawn body: box index, world point, local L point, local direction. */
    public record Entry(int part, double[] world, double[] local, double[] localDir) {}

    /**
     * The ray `from` + s * dir (s in 0..maxLen) against the drawn body boxes (the Euphoria capsules
     * are thinner than Minecraft's boxes: hits and blood belong on the boxes' surface).
     * @param state render state (7 doubles per box: t, q; world = t + q * L)
     */
    public static Entry entry(double[] state, double[] from, double[] dir, double maxLen) {
        return entry(state, from, dir, maxLen, BipedSize.ADULT);
    }

    public static Entry entry(double[] state, double[] from, double[] dir, double maxLen, BipedSize size) {
        if (state == null) return null;
        double[] d = M.norm(dir);
        Entry best = null;
        double bestS = 1e9;
        for (int p = 0; p < Skeleton.PARTS; p++) {
            int o = p * 7;
            double[] qi = M.qConj(new double[]{state[o + 3], state[o + 4], state[o + 5], state[o + 6]});
            double scale = size.part(p);
            double[] lo = M.mul(M.rot(qi, M.sub(from, new double[]{state[o], state[o + 1], state[o + 2]})), 1 / scale);
            double[] localDir = M.rot(qi, d);
            double[] ld = M.mul(localDir, 1 / scale);
            double s0 = 0, s1 = maxLen;
            boolean miss = false;
            for (int a = 0; a < 3 && !miss; a++) {
                double mn = Skeleton.LMIN[p][a], mx = Skeleton.LMAX[p][a];
                if (Math.abs(ld[a]) < 1e-9) {
                    if (lo[a] < mn || lo[a] > mx) miss = true;
                } else {
                    double ta = (mn - lo[a]) / ld[a], tb = (mx - lo[a]) / ld[a];
                    if (ta > tb) { double t = ta; ta = tb; tb = t; }
                    s0 = Math.max(s0, ta);
                    s1 = Math.min(s1, tb);
                    if (s0 > s1) miss = true;
                }
            }
            if (!miss && s0 < bestS) {
                bestS = s0;
                best = new Entry(p, M.add(from, M.mul(d, s0)), M.add(lo, M.mul(ld, s0)), localDir);
            }
        }
        return best;
    }

    /** Sticks an arrow where its flight line enters the drawn body, its head 1.5 px in. */
    public static Entry addArrow(Entity owner, double[] state, double[] fromMc, double[] dirMc, BipedSize size) {
        Entry e = entry(state, fromMc, dirMc, 12, size);
        if (e != null) addArrow(owner, e);
        return e;
    }

    public static void addArrow(Entity owner, Entry e) {
        double[] l = M.add(e.local(), M.mul(e.localDir(), 1.5 / 16));
        double[] ld = e.localDir();
        // L space -> absolute model px: (-16x, -16y, 16z); directions likewise
        Arrow arrow = new Arrow(e.part(), (float) (-16 * l[0]), (float) (-16 * l[1]), (float) (16 * l[2]),
                (float) -ld[0], (float) -ld[1], (float) ld[2]);
        List<Arrow> list = ARROWS.computeIfAbsent(owner, k -> new ArrayList<>());
        if (list.size() >= MAX_ARROWS) list.remove(0);
        list.add(arrow);
        send(owner, PlayerLookup.tracking(owner));
    }

    /** Blood where a blow along `dirMc` from `fromMc` meets the drawn body (or at `fallback`). */
    public static void bleedAt(ServerWorld world, double[] state, double[] fromMc, double[] dirMc, double[] fallback,
                               double strength, BipedSize size) {
        Entry e = entry(state, fromMc, dirMc, 12, size);
        double[] at = e != null ? M.sub(e.world(), M.mul(M.norm(dirMc), 0.04)) : fallback;
        bleed(world, at, dirMc, strength);
    }

    /** A dead host's arrows go with its corpse. */
    public static void transfer(Entity from, Entity to) {
        List<Arrow> list = ARROWS.remove(from);
        if (list == null) return;
        ARROWS.put(to, list);
        send(from, PlayerLookup.tracking(from));
        send(to, PlayerLookup.tracking(to));
    }

    public static void send(Entity e, Iterable<ServerPlayerEntity> players) {
        List<Arrow> list = ARROWS.getOrDefault(e, List.of());
        for (ServerPlayerEntity player : players) {
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeVarInt(e.getId());
            buf.writeVarInt(list.size());
            for (Arrow a : list) {
                buf.writeByte(a.part());
                buf.writeFloat(a.px()); buf.writeFloat(a.py()); buf.writeFloat(a.pz());
                buf.writeFloat(a.dx()); buf.writeFloat(a.dy()); buf.writeFloat(a.dz());
            }
            ServerPlayNetworking.send(player, RagdollMod.WOUNDS_PACKET, buf);
        }
    }

    public static boolean has(Entity e) {
        List<Arrow> l = ARROWS.get(e);
        return l != null && !l.isEmpty();
    }

    // ------------------------------------------------------------------ blood

    private static final DustParticleEffect MIST = new DustParticleEffect(new Vector3f(0.45f, 0.02f, 0.02f), 1.0f);

    /**
     * Blood from a hit at `at`, sprayed back out of the wound against the blow `dirMc`
     * (strength: 1 an arrow, about 0.4 a punch).
     */
    public static void bleed(ServerWorld world, double[] at, double[] dirMc, double strength) {
        if (at == null) return;
        BlockStateParticleEffect chunk = new BlockStateParticleEffect(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.getDefaultState());
        BlockStateParticleEffect dark = new BlockStateParticleEffect(ParticleTypes.BLOCK, Blocks.NETHER_WART_BLOCK.getDefaultState());
        double[] back = M.mul(M.norm(dirMc), -1);
        var rnd = world.getRandom();
        int n = (int) Math.round(10 * strength) + 2;
        for (int i = 0; i < n; i++) {
            double sx = back[0] * 0.25 + (rnd.nextDouble() - 0.5) * 0.25;
            double sy = back[1] * 0.25 + rnd.nextDouble() * 0.2;
            double sz = back[2] * 0.25 + (rnd.nextDouble() - 0.5) * 0.25;
            world.spawnParticles(i % 3 == 0 ? dark : chunk, at[0], at[1], at[2], 0, sx, sy, sz, 1.0);
        }
        world.spawnParticles(MIST, at[0], at[1], at[2], (int) Math.round(6 * strength) + 1, 0.08, 0.08, 0.08, 0.02);
    }
}
