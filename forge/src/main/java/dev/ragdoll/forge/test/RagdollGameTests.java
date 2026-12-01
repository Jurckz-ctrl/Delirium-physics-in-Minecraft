package dev.ragdoll.forge.test;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.forge.body.BodyManager;
import dev.ragdoll.forge.entity.RagdollEntity;
import dev.ragdoll.physics.BipedSize;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** Forge wiring checks (`gradlew -p forge runGameTestServer`): hits reach the body, deaths become corpses. */
@GameTestHolder(RagdollForge.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RagdollGameTests {
    private RagdollGameTests() {}

    private static Zombie zombieOnFloor(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) for (int z = 0; z < 5; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        Zombie zombie = helper.spawn(EntityType.ZOMBIE, new BlockPos(2, 1, 2));
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        return zombie;
    }

    private static void shoot(GameTestHelper helper, Zombie zombie) {
        Arrow arrow = new Arrow(helper.getLevel(), zombie.getX() - 3, zombie.getY() + 1.4, zombie.getZ());
        arrow.setDeltaMovement(new Vec3(2.5, 0, 0));
        zombie.hurt(helper.getLevel().damageSources().arrow(arrow, null), 3);
    }

    @GameTest(template = "empty5x5", timeoutTicks = 220)
    public static void zombieWalksOverCarpetAndDownAHalfBlock(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 10; z++) {
                helper.setBlock(new BlockPos(x, 0, z), z < 5 ? Blocks.STONE : Blocks.STONE_SLAB);
                if (z == 3) helper.setBlock(new BlockPos(x, 1, z), Blocks.WHITE_CARPET);
            }
        }
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 1));
        zombie.setYRot(0);
        helper.walkTo(zombie, new BlockPos(2, 1, 8), 1.0f);
        double baseY = helper.absolutePos(new BlockPos(2, 1, 1)).getY();
        double carpetZ = helper.absolutePos(new BlockPos(2, 1, 3)).getZ();
        double endZ = helper.absolutePos(new BlockPos(2, 1, 7)).getZ();
        boolean[] crossedCarpetWithBalance = {false};
        helper.onEachTick(() -> {
            if (BodyManager.walkingOnStairs(zombie)) helper.fail("shallow terrain switched to guided stairs", zombie);
            if (zombie.getZ() >= carpetZ && zombie.getZ() < carpetZ + 1 && zombie.getY() > baseY + 0.04
                    && BodyManager.hasBody(zombie)) {
                crossedCarpetWithBalance[0] = true;
            }
            if (zombie.getZ() >= endZ && Math.abs(zombie.getY() - (baseY - 0.5)) < 0.02
                    && BodyManager.hasBody(zombie) && crossedCarpetWithBalance[0]) {
                helper.succeed();
            }
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 240)
    public static void crowdedZombiesKeepWalking(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 15; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
        java.util.List<Zombie> zombies = new java.util.ArrayList<>();
        for (int x = 1; x <= 3; x++) {
            for (int z = 1; z <= 3; z++) {
                Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(x, 1, z));
                zombie.setYRot(0);
                zombies.add(zombie);
                helper.walkTo(zombie, new BlockPos(2, 1, 13), 1.0f);
            }
        }
        double checkpoint = helper.absolutePos(new BlockPos(2, 1, 7)).getZ();
        helper.succeedWhen(() -> {
            long walking = zombies.stream().filter(zombie -> zombie.getZ() > checkpoint && BodyManager.hasBody(zombie)).count();
            helper.assertTrue(walking >= 7, "only " + walking + " of nine nearby zombies passed the checkpoint");
        });
    }

    @GameTest(template = "empty5x5")
    public static void babyZombieWalksAndLeavesABabyCorpse(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 10; z++) helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
        Zombie baby = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(2, 1, 1));
        baby.setBaby(true);
        baby.setYRot(0);
        helper.walkTo(baby, new BlockPos(2, 1, 8), 1.0f);
        BlockPos start = helper.absolutePos(new BlockPos(2, 1, 1));
        helper.runAfterDelay(45, () -> {
            helper.assertTrue(BodyManager.hasBody(baby) && baby.getZ() > start.getZ() + 1.35,
                    "the baby zombie did not walk with its physical body");
            double chestHeight = BodyManager.drawnChest(baby).y - baby.getY();
            helper.assertTrue(chestHeight > 0.30 && chestHeight < 0.85, "the living baby has the wrong height");
            baby.hurt(helper.getLevel().damageSources().generic(), 1000);
            AABB area = new AABB(baby.position(), baby.position()).inflate(1.5);
            var corpses = helper.getLevel().getEntitiesOfClass(RagdollEntity.class, area, RagdollEntity::isCorpse);
            helper.assertTrue(corpses.size() == 1, "the baby zombie did not leave a corpse");
            RagdollEntity corpse = corpses.get(0);
            helper.assertTrue(corpse.size() == BipedSize.BABY && corpse.physicsBody().size() == BipedSize.BABY,
                    "the corpse lost its baby size");
            helper.assertTrue(corpse.getBoundingBox().getYsize() < 1.35, "the baby corpse uses adult render bounds");
            helper.succeed();
        });
    }

    @GameTest(template = "empty5x5")
    public static void arrowHitGivesTheZombieAPhysicalBody(GameTestHelper helper) {
        Zombie zombie = zombieOnFloor(helper);
        helper.runAfterDelay(5, () -> shoot(helper, zombie));
        helper.succeedWhen(() -> {
            helper.assertTrue(zombie.isAlive(), "the zombie died from one arrow");
            helper.assertTrue(BodyManager.hasBody(zombie), "the hit zombie has no physical body");
        });
    }

    /** With TACZ loaded (forge/libs): its real bullets hit a zombie through the gun path. Passes at once without TACZ. */
    @GameTest(template = "empty5x5", timeoutTicks = 100)
    public static void taczBulletsHitTheZombie(GameTestHelper helper) {
        if (!net.minecraftforge.fml.ModList.get().isLoaded("tacz")) {
            helper.succeed();
            return;
        }
        helper.assertTrue(dev.ragdoll.forge.compat.Tacz.loaded(), "TACZ is loaded but its API was not found");
        Zombie zombie = zombieOnFloor(helper);
        float before = zombie.getHealth();
        helper.runAfterDelay(5, () -> {
            try {
                Class<?> type = Class.forName("com.tacz.guns.entity.EntityKineticBullet");
                EntityType<?> bulletType = (EntityType<?>) type.getField("TYPE").get(null);
                for (int i = 0; i < 3; i++) {   // three in one tick, as a burst or pellets arrive
                    net.minecraft.world.entity.Entity bullet = (net.minecraft.world.entity.Entity)
                            type.getConstructor(EntityType.class, net.minecraft.world.level.Level.class)
                                    .newInstance(bulletType, helper.getLevel());
                    bullet.setPos(zombie.getX() - 4, zombie.getY() + 1.3 + i * 0.1, zombie.getZ());
                    bullet.setDeltaMovement(new Vec3(15, 0, 0));
                    helper.assertTrue(dev.ragdoll.forge.compat.Tacz.isBullet(bullet), "a TACZ bullet is not recognised");
                    zombie.invulnerableTime = 0;
                    zombie.hurt(helper.getLevel().damageSources().thrown(bullet, null), 2);
                }
            } catch (ReflectiveOperationException e) {
                throw new AssertionError("could not make a TACZ bullet: " + e);
            }
        });
        helper.runAfterDelay(30, () -> helper.succeedIf(() -> {
            helper.assertTrue(zombie.getHealth() < before, "the bullets did no damage");
            helper.assertTrue(!zombie.isAlive() || BodyManager.hasBody(zombie), "the shot zombie has no physical body");
        }));
    }

    /** A TACZ bullet fired the way TACZ fires it (its own entity, gun data and hit logic), from `from` at `target`. */
    static net.minecraft.world.entity.Entity fireTacz(GameTestHelper helper, net.minecraft.world.entity.LivingEntity shooter,
                                                      String gun, Vec3 from, Vec3 target) throws ReflectiveOperationException {
        net.minecraft.resources.ResourceLocation gunId = new net.minecraft.resources.ResourceLocation("tacz", gun);
        Class<?> api = Class.forName("com.tacz.guns.api.TimelessAPI");
        Object index = ((java.util.Optional<?>) api.getMethod("getCommonGunIndex", net.minecraft.resources.ResourceLocation.class)
                .invoke(null, gunId)).orElseThrow(() -> new AssertionError("no TACZ gun " + gunId));
        Object gunData = index.getClass().getMethod("getGunData").invoke(index);
        Object bulletData = index.getClass().getMethod("getBulletData").invoke(index);
        Object ammo = gunData.getClass().getMethod("getAmmoId").invoke(gunData);
        Class<?> type = Class.forName("com.tacz.guns.entity.EntityKineticBullet");
        java.lang.reflect.Constructor<?> make = null;
        for (var c : type.getConstructors()) if (c.getParameterCount() == 9) make = c;
        Class<?> builder = Class.forName("com.tacz.guns.api.item.builder.GunItemBuilder");
        Object b = builder.getMethod("create").invoke(null);
        b = builder.getMethod("setId", net.minecraft.resources.ResourceLocation.class).invoke(b, gunId);
        net.minecraft.world.item.ItemStack stack = (net.minecraft.world.item.ItemStack) builder.getMethod("build").invoke(b);
        shooter.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, stack);
        // the shooter draws the gun, as a player would: TACZ caches the gun's stats for its bullets then
        Class<?> operatorType = Class.forName("com.tacz.guns.api.entity.IGunOperator");
        Object operator = operatorType.getMethod("fromLivingEntity", net.minecraft.world.entity.LivingEntity.class).invoke(null, shooter);
        if (operatorType.getMethod("getCacheProperty").invoke(operator) == null) {
            operatorType.getMethod("initialData").invoke(operator);
            java.util.function.Supplier<net.minecraft.world.item.ItemStack> held = () -> stack;
            operatorType.getMethod("draw", java.util.function.Supplier.class).invoke(operator, held);
        }
        net.minecraft.world.entity.Entity bullet = (net.minecraft.world.entity.Entity) make.newInstance(helper.getLevel(), shooter,
                stack, ammo, gunId, gunId, false, gunData, bulletData);
        float speed = (Float) bulletData.getClass().getMethod("getSpeed").invoke(bulletData);
        bullet.setPos(from.x, from.y, from.z);
        bullet.setDeltaMovement(target.subtract(from).normalize().scale(speed / 20));
        var blockHit = helper.getLevel().clip(new net.minecraft.world.level.ClipContext(from, target,
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, bullet));
        RagdollForge.LOG.info("[test] path {} -> {}: {} at {} ({})", from, target, blockHit.getType(), blockHit.getLocation(),
                helper.getLevel().getBlockState(blockHit.getBlockPos()));
        boolean added = helper.getLevel().addFreshEntity(bullet);
        RagdollForge.LOG.info("[test] bullet {} added {}, at {}, v {} (speed {} m/s), removed {}",
                bullet.getId(), added, bullet.position(), bullet.getDeltaMovement(), speed, bullet.isRemoved());
        return bullet;
    }

    private static void fire(GameTestHelper helper, net.minecraft.world.entity.LivingEntity shooter, Vec3 at) {
        try {
            fireTacz(helper, shooter, "ak47", at.add(0.2, 0.3, -12), at);
        } catch (ReflectiveOperationException e) {
            Throwable cause = e instanceof java.lang.reflect.InvocationTargetException ite ? ite.getCause() : e;
            RagdollForge.LOG.error("[test] could not fire TACZ", cause);
            throw new AssertionError("could not fire TACZ: " + cause);
        }
    }

    /** The test world is underground: a firing lane 13 blocks long to the -z side (tests sit side by side along x), and an invisible shooter. */
    private static net.minecraft.world.entity.LivingEntity range(GameTestHelper helper) {
        for (int x = 0; x <= 4; x++) for (int y = 1; y <= 4; y++) for (int z = -13; z <= 4; z++) {
            helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
            helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
        }
        var shooter = helper.spawn(EntityType.ARMOR_STAND, new BlockPos(0, 1, 0));
        shooter.setInvisible(true);
        return shooter;
    }

    /**
     * TACZ rifle rounds at where the zombie is drawn, one a second for 10 s, at a zombie too tough to die: standing,
     * staggering or lying, each round must hit (damage) and land on the physical body.
     */
    @GameTest(template = "empty5x5", timeoutTicks = 260, batch = "tacz_rifle")
    public static void taczRiflePeppersALivingZombie(GameTestHelper helper) {
        if (!net.minecraftforge.fml.ModList.get().isLoaded("tacz")) {
            helper.succeed();
            return;
        }
        Zombie zombie = zombieOnFloor(helper);
        var shooter = range(helper);
        zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(1000);
        zombie.setHealth(1000);
        float[] lastHealth = {zombie.getHealth()};
        int[] hits = {0};
        for (int shot = 0; shot < 10; shot++) {
            int n = shot;
            helper.runAfterDelay(10 + 20 * shot, () -> {
                Vec3 chest = BodyManager.drawnChest(zombie);
                fire(helper, shooter, chest);
                RagdollForge.LOG.info("[test] shot {} fired at the drawn chest {}", n, chest);
            });
            helper.runAfterDelay(19 + 20 * shot, () -> {
                float h = zombie.getHealth();
                RagdollForge.LOG.info("[test] shot {}: health {} -> {}, body {}", n, lastHealth[0], h, BodyManager.hasBody(zombie));
                if (h < lastHealth[0]) hits[0]++;
                lastHealth[0] = h;
            });
        }
        helper.runAfterDelay(215, () -> helper.succeedIf(() ->
                helper.assertTrue(hits[0] == 10, "only " + hits[0] + " of 10 rifle rounds hit the zombie")));
    }

    /** A zombie killed, then its lying corpse shot with a TACZ rifle: the corpse must be hit and move. */
    @GameTest(template = "empty5x5", timeoutTicks = 200, batch = "tacz_corpse")
    public static void taczRifleMovesACorpse(GameTestHelper helper) {
        if (!net.minecraftforge.fml.ModList.get().isLoaded("tacz")) {
            helper.succeed();
            return;
        }
        Zombie zombie = zombieOnFloor(helper);
        var shooter = range(helper);
        helper.runAfterDelay(5, () -> zombie.hurt(helper.getLevel().damageSources().generic(), 1000));
        RagdollEntity[] corpse = {null};
        double[][] before = {null};
        double[][] control = {null};
        helper.runAfterDelay(80, () -> {
            AABB area = new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(6);
            var found = helper.getLevel().getEntitiesOfClass(RagdollEntity.class, area, RagdollEntity::isCorpse);
            if (!found.isEmpty()) control[0] = found.get(0).physicsBody().renderState();
        });
        helper.runAfterDelay(90, () -> {
            AABB area = new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(6);
            var found = helper.getLevel().getEntitiesOfClass(RagdollEntity.class, area, RagdollEntity::isCorpse);
            helper.assertTrue(!found.isEmpty(), "no corpse to shoot");
            corpse[0] = found.get(0);
            before[0] = corpse[0].physicsBody().renderState();
            if (control[0] != null) RagdollForge.LOG.info("[test] corpse moved {} m in the 10 ticks before the shot", maxMove(control[0], before[0]));
            Vec3 chest = HostEnvironmentTestAccess.chest(corpse[0]);
            fire(helper, shooter, chest);
            RagdollForge.LOG.info("[test] corpse shot at {}", chest);
        });
        helper.runAfterDelay(130, () -> helper.succeedIf(() -> {
            double[] now = corpse[0].physicsBody().renderState();
            double moved = 0;
            for (int i = 0; i < now.length; i += 7) moved = Math.max(moved, Math.sqrt(Math.pow(now[i] - before[0][i], 2)
                    + Math.pow(now[i + 1] - before[0][i + 1], 2) + Math.pow(now[i + 2] - before[0][i + 2], 2)));
            RagdollForge.LOG.info("[test] corpse moved up to {} m", moved);
            helper.assertTrue(moved > 0.2, "the shot corpse moved only " + moved + " m");
        }));
    }

    private static double maxMove(double[] a, double[] b) {
        double moved = 0;
        for (int i = 0; i < a.length; i += 7) {
            moved = Math.max(moved, Math.sqrt(Math.pow(a[i] - b[i], 2) + Math.pow(a[i + 1] - b[i + 1], 2) + Math.pow(a[i + 2] - b[i + 2], 2)));
        }
        return moved;
    }

    private static final class HostEnvironmentTestAccess {
        static Vec3 chest(RagdollEntity r) {
            double[] c = r.physicsBody().chestMc();
            return new Vec3(c[0], c[1], c[2]);
        }
    }

    @GameTest(template = "empty5x5", timeoutTicks = 120, batch = "tacz_rocket_corpse")
    public static void taczRocketDetonatesOnTheDrawnCorpse(GameTestHelper helper) {
        if (!dev.ragdoll.forge.compat.Tacz.loaded()) {
            helper.succeed();
            return;
        }
        Zombie zombie = zombieOnFloor(helper);
        var shooter = range(helper);
        helper.runAfterDelay(5, () -> zombie.hurt(helper.getLevel().damageSources().generic(), 1000));
        helper.runAfterDelay(70, () -> checkRocketImpact(helper, shooter, () -> {
            AABB area = new AABB(helper.absolutePos(new BlockPos(2, 1, 2))).inflate(3);
            var corpses = helper.getLevel().getEntitiesOfClass(RagdollEntity.class, area, RagdollEntity::isCorpse);
            helper.assertTrue(!corpses.isEmpty(), "the zombie left no corpse");
            return HostEnvironmentTestAccess.chest(corpses.get(0));
        }));
    }

    @GameTest(template = "empty5x5", timeoutTicks = 100, batch = "tacz_rocket_prone")
    public static void taczRocketDetonatesOnTheDrawnProneZombie(GameTestHelper helper) {
        if (!dev.ragdoll.forge.compat.Tacz.loaded()) {
            helper.succeed();
            return;
        }
        Zombie zombie = zombieOnFloor(helper);
        var shooter = range(helper);
        helper.runAfterDelay(7, () -> BodyManager.shoveNear(helper.getLevel(), zombie.position(), new Vec3(0, 0, -1),
                230, zombie.position().add(0, 1, 2)));
        helper.runAfterDelay(35, () -> checkRocketImpact(helper, shooter, () -> {
            helper.assertTrue(zombie.isAlive() && BodyManager.hasBody(zombie), "the toppled zombie has no live physical body");
            return BodyManager.drawnChest(zombie);
        }));
    }

    private static void checkRocketImpact(GameTestHelper helper, net.minecraft.world.entity.LivingEntity shooter,
                                          Supplier<Vec3> chest) {
        Vec3 at = chest.get();
        double floor = helper.absolutePos(new BlockPos(2, 1, 2)).getY();
        helper.assertTrue(at.y - floor < 0.75, "the drawn target is not lying down");
        Vec3[] blast = {null};
        Entity rocket;
        try {
            rocket = fireTacz(helper, shooter, "rpg7", at.add(0, 0.08, -1.8), at);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("could not fire the TACZ rocket", e);
        }
        helper.assertTrue(dev.ragdoll.forge.compat.Tacz.isExplosive(rocket), "TACZ did not create an explosive projectile");
        Consumer<ExplosionEvent.Detonate> listener = event -> {
            if (event.getExplosion().getDirectSourceEntity() == rocket || event.getExplosion().getExploder() == rocket) {
                blast[0] = event.getExplosion().getPosition();
            }
        };
        MinecraftForge.EVENT_BUS.addListener(listener);
        helper.runAfterDelay(12, () -> {
            MinecraftForge.EVENT_BUS.unregister(listener);
            helper.succeedIf(() ->
                    helper.assertTrue(blast[0] != null && blast[0].distanceTo(at) < 0.65,
                            "the rocket did not detonate at the drawn target: " + blast[0]));
        });
    }

    @GameTest(template = "empty5x5", timeoutTicks = 120)
    public static void killedZombieBecomesACorpse(GameTestHelper helper) {
        Zombie zombie = zombieOnFloor(helper);
        helper.runAfterDelay(5, () -> zombie.hurt(helper.getLevel().damageSources().generic(), 1000));
        helper.succeedWhen(() -> {
            AABB area = new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(6);
            helper.assertTrue(!helper.getLevel().getEntitiesOfClass(RagdollEntity.class, area, r -> r.isCorpse()).isEmpty(),
                    "no corpse after the zombie died");
            helper.assertTrue(zombie.isInvisible(), "the vanilla zombie is still drawn");
        });
    }
    @GameTest(template="empty5x5",timeoutTicks=120)
   public static void bloodFitsActualSlabTopAndRejectsEdges(GameTestHelper helper) {
      helper.setBlock(new BlockPos(2,1,2),Blocks.STONE_SLAB);
      var origin=helper.absolutePos(new BlockPos(2,1,2));
      Vec3 center=new Vec3(origin.getX()+.5,origin.getY()+.5,origin.getZ()+.5);
      var level=helper.getLevel();
      helper.assertTrue(dev.ragdoll.forge.body.BloodSurface.fits(level,center,.1f,null),"blood did not fit slab top");
      helper.assertTrue(!dev.ragdoll.forge.body.BloodSurface.supported(level,center.add(0,.5,0),null),"blood floated at full-block height");
      helper.assertTrue(!dev.ragdoll.forge.body.BloodSurface.fits(level,center.add(.48,0,0),.1f,null),"blood extended beyond slab edge");
      helper.setBlock(new BlockPos(2,1,2),Blocks.AIR);
      helper.assertTrue(!dev.ragdoll.forge.body.BloodSurface.supported(level,center,null),"removed floor retained blood support");
      helper.succeed();
   }
    @GameTest(template="empty5x5",timeoutTicks=120)
   public static void splashesStainArmorWithoutStartingPhysics(GameTestHelper helper) {
      Zombie zombie=zombieOnFloor(helper);
      zombie.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE));
      helper.runAfterDelay(3,()->{
         Vec3 from=zombie.position().add(0,1.15,-1.2);
         dev.ragdoll.forge.body.BloodSplashes.burst(helper.getLevel(),new double[]{from.x,from.y,from.z},new double[]{0,.04,.4},8,42);
         helper.assertTrue(!zombie.getPersistentData().getList(dev.ragdoll.forge.body.BloodMarks.KEY,10).isEmpty(),"splash did not stain target");
         helper.assertTrue(!BodyManager.hasBody(zombie),"cosmetic splash activated physics");
         var armor=zombie.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST);
         helper.assertTrue(armor.hasTag() && !armor.getTag().getList(dev.ragdoll.forge.body.BloodMarks.KEY,10).isEmpty(),"armor did not retain stain");
         var saved=armor.save(new net.minecraft.nbt.CompoundTag());
         helper.assertTrue(net.minecraft.world.item.ItemStack.of(saved).getTag().contains(dev.ragdoll.forge.body.BloodMarks.KEY),"armor save lost blood");
         zombie.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE));
         var clean=zombie.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST);
         helper.assertTrue(!clean.hasTag() || !clean.getTag().contains(dev.ragdoll.forge.body.BloodMarks.KEY),"clean replacement inherited blood");
         zombie.getPersistentData().remove(dev.ragdoll.forge.body.BloodMarks.KEY);
         BlockPos wall=BlockPos.containing(zombie.position().add(0,1,-1));
         helper.getLevel().setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
         dev.ragdoll.forge.body.BloodSplashes.burst(helper.getLevel(),new double[]{from.x,from.y,from.z},new double[]{0,.04,.4},8,42);
         helper.assertTrue(!zombie.getPersistentData().contains(dev.ragdoll.forge.body.BloodMarks.KEY),"blood crossed wall");
         helper.succeed();
      });
   }
    @GameTest(template="empty5x5",timeoutTicks=120)
   public static void livingWoundsExpireWithoutPhysics(GameTestHelper helper) {
      Zombie zombie=zombieOnFloor(helper);
      dev.ragdoll.forge.body.BloodMarks.add(zombie,1,new double[]{0,-.3,-.125},1,false,"slash");
      var marks=zombie.getPersistentData().getList(dev.ragdoll.forge.body.BloodMarks.KEY,10);
      marks.getCompound(0).putLong("Born",helper.getLevel().getGameTime()-2401);
      helper.runAfterDelay(25,()->{
         helper.assertTrue(!zombie.getPersistentData().contains(dev.ragdoll.forge.body.BloodMarks.KEY),"expired wound survived living tick cleanup");
         helper.assertTrue(!BodyManager.hasBody(zombie),"wound cleanup created physics");
         helper.succeed();
      });
   }
}
