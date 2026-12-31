package dev.ragdoll.forge.body;

import java.util.Arrays;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

/** Opt-in isolated HYW arena. Measures server tick work, excluding the wait between ticks. */
@GameTestHolder("activeragdoll_benchmark")
@PrefixGameTestTemplate(false)
public class CombatBenchmarkGameTests {
    @GameTest(template = "empty5x5", batch = "four", timeoutTicks = 260)
    public static void fourAside(GameTestHelper h) throws Exception { fight(h, 4); }

    @GameTest(template = "empty5x5", batch = "sixteen", timeoutTicks = 260)
    public static void sixteenAside(GameTestHelper h) throws Exception { fight(h, 16); }

    private static final class Timing implements Consumer<TickEvent.ServerTickEvent> {
        final long[] nanos = new long[200];
        long start;
        int ticks, samples, hits;
        @Override public void accept(TickEvent.ServerTickEvent event) {
            if (event.phase == TickEvent.Phase.START) start = System.nanoTime();
            else if (start != 0 && ++ticks > 20 && samples < nanos.length) nanos[samples++] = System.nanoTime() - start;
        }
    }

    private static void fight(GameTestHelper h, int n) throws Exception {
        var type = ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation("hundred_years_war", "spear_man"));
        var base = Class.forName("ydmsama.hundred_years_war.main.entity.entities.BaseCombatEntity");
        var target = base.getMethod("setHywTarget", LivingEntity.class);
        var force = base.getMethod("setForceAttackTarget", boolean.class);
        var owner = Arrays.stream(base.getMethods()).filter(m -> m.getName().equals("setOwnerUUID")
                || m.getName().equals("m_30586_")).findFirst().orElseThrow();
        var rel = Class.forName("ydmsama.hundred_years_war.main.utils.RelationSystem");
        var rt = Class.forName(rel.getName() + "$RelationType");
        var set = rel.getMethod("setRelation", UUID.class, UUID.class, rt);
        var a = UUID.randomUUID();
        var b = UUID.randomUUID();
        set.invoke(null, a, b, rt.getField("HOSTILE").get(null));
        set.invoke(null, b, a, rt.getField("HOSTILE").get(null));
        for (int x = -14; x <= 18; x++) for (int z = -5; z <= 9; z++) h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        Mob[] units = new Mob[2 * n];
        float[] hp = new float[units.length];
        var timing = new Timing();
        for (int i = 0; i < units.length; i++) {
            var mob = units[i] = (Mob) h.spawn(type, new BlockPos(2, 1, i < n ? 0 : 4));
            mob.setPos(mob.getX() + (i % n - (n - 1) * .5) * 1.32, mob.getY(), mob.getZ());
            mob.setYRot(i < n ? 0 : 180);
            mob.setYBodyRot(mob.getYRot());
            mob.setYHeadRot(mob.getYRot());
            base.getMethod("setEquipment", int.class).invoke(mob, 1);
            owner.invoke(mob, i < n ? a : b);
            mob.setPersistenceRequired();
            hp[i] = mob.getHealth();
            h.assertTrue((boolean) base.getMethod("usingBetterCombat").invoke(mob), "Better Combat unavailable");
            BodyManager.ensure(mob, h.getLevel()).locomotion = true;
        }
        MinecraftForge.EVENT_BUS.addListener(timing);
        for (int t = 1; t <= 222; t++) {
            int tick = t;
            h.runAfterDelay(t, () -> {
                for (int i = 0; i < units.length; i++) {
                    var mob = units[i];
                    var opponent = units[(i + n) % units.length];
                    if (mob.getHealth() < hp[i]) timing.hits++;
                    hp[i] = mob.getHealth();
                    if (tick % 4 == 1 && mob.isAlive() && opponent.isAlive()) {
                        try {
                            target.invoke(mob, opponent);
                            force.invoke(mob, true);
                            mob.setTarget(opponent);
                        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
                    }
                }
                if (tick == 222) {
                    MinecraftForge.EVENT_BUS.unregister(timing);
                    for (var mob : units) mob.discard();
                    h.assertTrue(timing.samples == 200 && timing.hits > 0, "incomplete arena run");
                    Arrays.sort(timing.nanos);
                    System.out.printf(java.util.Locale.ROOT, "RAGDOLL_ARENA n=%d samples=%d hits=%d medianMs=%.3f p95Ms=%.3f over50=%d%n",
                            n, timing.samples, timing.hits, timing.nanos[99] / 1e6, timing.nanos[189] / 1e6,
                            Arrays.stream(timing.nanos).filter(v -> v > 50_000_000L).count());
                    h.succeed();
                }
            });
        }
    }
}
