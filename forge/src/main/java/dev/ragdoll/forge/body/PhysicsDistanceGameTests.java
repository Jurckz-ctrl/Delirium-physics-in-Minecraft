package dev.ragdoll.forge.body;

import dev.ragdoll.forge.RagdollForge;
import dev.ragdoll.physics.Skeleton;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("activeragdoll_bloodflow")
@PrefixGameTestTemplate(false)
public final class PhysicsDistanceGameTests {
    @GameTest(template = "empty5x5")
    public static void distantCorpseSavesAndRestoresItsPhysics(GameTestHelper helper) {
        var level = helper.getLevel();
        var feet = helper.absoluteVec(new Vec3(2.5, 2, 2.5));
        var corpse = RagdollForge.RAGDOLL.get().create(level);
        helper.assertTrue(corpse != null && corpse.initDummy(feet.x, feet.y, feet.z, 0), "native body unavailable");
        var original = corpse.physicsBody();
        original.die();
        if (BodyManager.detachedContactsSupported()) original.severLimb(Skeleton.L_UARM);
        Vec3 originalHips = HostEnvironment.vector(original.hipsMc());
        corpse.initFromBody(original, true);
        level.addFreshEntity(corpse);
        var before = new CompoundTag();
        corpse.saveWithoutId(before);
        String headless = System.clearProperty(BodyManager.SIMULATE_HEADLESS);
        try {
            for (int tick = 0; tick < 30; tick++) corpse.tick();
            helper.assertTrue(corpse.physicsBody() == null && corpse.shouldBeSaved(),
                    "an out-of-range corpse must hold only its snapshot");
            var saved = new CompoundTag();
            corpse.saveWithoutId(saved);
            helper.assertTrue(before.getList("BodyState", Tag.TAG_DOUBLE).equals(saved.getList("BodyState", Tag.TAG_DOUBLE)),
                    "the dormant pose or velocities changed");
            helper.assertTrue(saved.getInt("CorpseAge") == before.getInt("CorpseAge"), "the dormant corpse still aged");
            corpse.discard();

            corpse = RagdollForge.RAGDOLL.get().create(level);
            helper.assertTrue(corpse != null, "could not recreate the corpse from its snapshot");
            corpse.load(saved);
            level.addFreshEntity(corpse);
            corpse.tick();
            helper.assertTrue(corpse.physicsBody() == null, "loading a distant saved corpse allocated a native body");

            System.setProperty(BodyManager.SIMULATE_HEADLESS, "true");
            corpse.tick();
            var restored = corpse.physicsBody();
            helper.assertTrue(restored != null && restored != original, "entering range did not restore native physics");
            helper.assertTrue(restored.severedMask() == before.getInt("Severed"), "the detached limb did not survive");
            helper.assertTrue(HostEnvironment.vector(restored.hipsMc()).distanceTo(originalHips) < .01,
                    "the restored corpse moved from its saved position");
        } finally {
            if (headless == null) System.clearProperty(BodyManager.SIMULATE_HEADLESS);
            else System.setProperty(BodyManager.SIMULATE_HEADLESS, headless);
            if (corpse != null) corpse.discard();
        }
        helper.succeed();
    }
}
