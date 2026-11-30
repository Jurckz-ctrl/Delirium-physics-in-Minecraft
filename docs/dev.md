# Developing

## Setup

- A **JDK 17+** (21 works). Copy `tools/local.example.ps1` to `tools/local.ps1` (not committed) and set `JAVA_HOME`,
  `ACTIVERAGDOLL_CONFIG` (a config folder with `delirium_physics.dll` and your exported files, see
  [install.md](install.md)) and, for `getup-export`, `ACTIVERAGDOLL_GTA`.
- **Build:** `.\gradlew.bat build -x test` → `build\libs\active-ragdoll-<version>.jar`. Copy it to `<game>\mods`.
- **Tests:** `.\tools\run-tests.ps1 [class] [method]`, for example `.\tools\run-tests.ps1 dev.ragdoll.nm.NmBodyTest stands`.
  Gradle's own `test` task breaks under non-ASCII folder names, so the script compiles, writes the classpath (the
  `printTestCp` task) and runs each `@Test` with a small runner in `tools/testrunner`. `NmBodyTest` drives the real
  SDK with your exported files without starting Minecraft: run it before and after any physics change.
- The game's log says `Delirium Physics 100 ready … Rig check: 0 problem(s)` and `Get-up: GTA IV clips …` on a good
  start.

## Delirium's SDK

- Source: https://github.com/PVCPC/delirium-physics (GPL-3.0). The C API is `crates/delirium-sdk/include/delirium_physics.h`:
  every function's comment there is the reference. The mod declares the ones it uses in `NmLib.java`.
- The release's `delirium_physics.dll` is built from the `feat/numbers-file` branch of
  https://github.com/SpringBridgee/delirium-physics with `cargo build -p delirium-sdk` (the dev profile, which is
  `opt-level = 3` there). A release-profile build makes `standingWoundedZombieCanStepAfterAHeadHit` flaky in the full
  suite.
- `crates/delirium-room` (the Playroom) is the reference implementation: the get-up follows its `getup.rs`.
- JNA paths go to the SDK as UTF-8 `byte[]` (`NmSystem.utf8`): JNA's encoding option doesn't reach them, and folder
  names may be non-ASCII.

### Get-up clips

`tools/getup-export` (Rust) reads GTA IV's `get_up_fast` clips from `anim.img` (`get_up.wad`, `get_up_back.wad`) with
the skeleton from `playerped.rpf` (`player.wft`) and writes `nm\getup.txt`. It needs Delirium's repository checked out
next to this one (`../delirium-physics`). Run `.\tools\getup-export\build-and-run.ps1 -Gta <GTAIV folder> -Config <config folder>`.

## Code layout (`src/main/java/dev/ragdoll`)

| File | What it does |
|---|---|
| `nm/NmLib.java` | the JNA interface; declare a new SDK function here, signature as in the header |
| `nm/NmSystem.java` | process-wide setup: unlock (game or numbers file), init, task params, tune, build, bone mapping, get-up clips |
| `nm/McRig.java` | the Minecraft biped as a rig: 18 Mixamo-named bones, parents, bind pose, FK, render boxes |
| `nm/NmBody.java` | one NM agent in its own small NM world: take-over, tick, terrain, hits, death, get-up, movers |
| `nm/GetUpClips.java` | GTA IV's get-up clips retargeted to the Minecraft rig |
| `nm/BlockMesh.java` | blocks to an outward-facing triangle mesh |
| `body/BodyManager.java` | the server side: when to take a mob over, ticking, hand-back to vanilla, hits, deaths, players' boxes |
| `body/BodyIO.java`, `body/Wounds.java` | terrain sampling and sync; arrows stuck in the body, bleeding |
| `entity/RagdollEntity.java` | a corpse, or the `/ragdoll` test dummy |
| `client/*`, `mixin/client/*` | drawing: head and body parts, bending limb meshes, stuck arrows; replacing the vanilla model while posed |
| `RagdollMod.java` | mod id, start-up check, the `/ragdoll` commands |

## Conventions (learned the hard way)

- **Axes:** NM is Z up. Minecraft → NM position `(x, -z, y)`; rotations `q_nm = r q r⁻¹` with `r` 90° about X. The
  bind pose faces -Y (Minecraft yaw 0, facing +Z), its left side at +X.
- **Size:** the body runs at scale ≈ 0.8012. `nm_build_part_frame` is in NM's own metres (times the scale);
  `nm_rig_pose`'s hips aren't scaled.
- **Impulses:** the SDK divides host impulses by s^3.5, so multiply by s^3.5 first (`NmBody.imp`). Then the numbers
  are on a GTA man's scale: 60 is a firm shove, 200 knocks most over.
- **Terrain** must be a triangle mesh with outward normals (`nm_world_set_mesh`): boxes as walls make the balancer fail.
- **Dummies and corpses getting up** (`finishGetUpAndBalance`) destroy and recreate the agent, or its "fallen" flag
  stays and it loops between falling and getting up.
- **Players' velocity** on the server is about 0 (the client moves them): use `BodyManager.velocity(p)`, from the
  position change per tick.
- **Player collisions:** every tick, nearby players go into each body's world as moving boxes (`nm_world_set_boxes`,
  13 floats each: centre, quaternion, half sizes, velocity).

## Data rules

Nothing exported from GTA IV goes into the jar, the repository or a release: `.gitignore` keeps out `*.kv`, `*.xrt`,
the `nm` files, the SDK library and `activeragdoll.properties`. Each player exports their own.

## Forge build (`forge/`)

A second Gradle build for Forge 1.20.1 (47.2.x). The physics core (`nm/`, `physics/`, `pose/`, `entity/PoseSource`)
is the Fabric build's own source, compiled into both: keep it free of Minecraft types (`pose/V3`, `pose/Bounds`
stand in for `Vec3d` / `Box`). Everything Minecraft-facing for Forge is in `forge/src/main/java/dev/ragdoll/forge`,
in Mojang's names.

- **Build:** `.\tools\build-forge.ps1` (`-Install` copies the jar to `ACTIVERAGDOLL_FORGE_MODS`). Needs
  `ACTIVERAGDOLL_JDK17` (a full JDK 17: ForgeGradle recompiles Minecraft with it) and, with a non-ASCII user folder,
  `ACTIVERAGDOLL_GRADLE_HOME` (an ASCII path, e.g. a junction to `.gradle`): Java 17's launcher reads the worker
  classpath in the system code page.
- **Game tests:** `gradlew -p forge runGameTestServer -x downloadAssets` with your config folder copied to
  `forge/run-test/config/activeragdoll`.
- **TACZ** (Timeless and Classics Zero, optional, reached by reflection in `compat/Tacz`): a bullet's damage goes
  through the usual damage hook, then `body/GunHits` gathers the tick's bullets per body and applies GTA IV's weapon
  reaction before the bodies step: the gun type picks the taskparams set, push and bullet force
  (`NmBody.gunShot`); a shotgun's pellets become one `nm_agent_task_shotgun` blast (`NmBody.gunShotgun`, force
  40-90: at GTA's 400 the pellets throw this body tens of metres). TACZ's headshot verdict aims the reaction at the
  physical head. Bullets crossing a lying body (or a corpse) that miss the upright vanilla hitbox are caught by
  `BodyManager.catchBullets`. The killing shot lands on the corpse.
- **Your private build:** `.\tools\build-forge.ps1 -Private` puts your `ACTIVERAGDOLL_CONFIG` folder into the jar as
  `private-config/` (`-PprivateConfig=<folder>`, see `nm/BundledConfig`), named `*-private.jar` and copied to
  `ACTIVERAGDOLL_PRIVATE_OUT`. On start it writes missing config files back, so it runs with no GTA IV install. It
  holds data from your own GTA IV: keep it on your computer, never share or publish it.
- **Hit what you see (TACZ):** a ragdolled host's vanilla hitbox stays an upright box at the hips. A TACZ hit
  whose path misses the drawn body is cancelled (`EntityHurtByGunEvent.Pre`, `BodyManager.hitsDrawnBody`), and
  a bullet crossing the drawn body outside the hitbox is caught on the stretch it has just flown or will fly next
  (`catchBullets`: a bullet fired close by crosses the body in its first tick). Corpses are only ever hit that way
  (TACZ doesn't target them) and take GTA IV's dying shot reaction (`gunShot` with health 0).
- **Neck grab:** GTA IV's shot reaction reaches for the wound. A head hit sends the hand to the head joint at the
  jaw, which on Minecraft's big head reads as clutching the neck; GTA never shows it because its head hits kill.
  `NmBody.keepHandsOffHeadWound` turns that reach off for living hosts hit in the head (test
  `headShotDoesNotClutchTheNeck`). The melee flinch raises the arms in front of the chest, not to the neck.
