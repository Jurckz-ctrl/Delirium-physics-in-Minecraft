# Developing

## Setup

Forge 0.4.2 targets Minecraft 1.20.1. Its public JAR includes the Windows x64 physics engine. Fabric 0.3.1 is an older published build. Both source sets compile the same Minecraft-independent physics code.

Copy `tools/local.example.ps1` to the ignored `tools/local.ps1`. Set `JAVA_HOME` to a JDK (21 works) and `ACTIVERAGDOLL_JDK17` to a full JDK 17 for ForgeGradle. An ASCII `ACTIVERAGDOLL_GRADLE_HOME` helps on Windows. Run the public build from the project root in PowerShell.

Forge 0.4.2 is in development. The 0.4.1 release lacks the farm cow controller. For a first build, [rebuild the SDK from public sources](../native-patches/README.md#rebuild-the-farm-cow-sdk). If you already have a compatible development JAR, you can reuse its verified SDK instead.

Run this setup once, then choose one SDK input below. The offline commands assume the Gradle wrapper, ForgeGradle and other build dependencies are cached. Keep inputs outside `forge/build` so a clean build preserves them.

```powershell
. .\tools\local.ps1
if ($env:ACTIVERAGDOLL_GRADLE_HOME) { $env:GRADLE_USER_HOME = $env:ACTIVERAGDOLL_GRADLE_HOME }
$jdk = "-Porg.gradle.java.installations.paths=$env:ACTIVERAGDOLL_JDK17"
```

**Rebuilt DLL and original SDK ZIP.** Follow the [native build instructions](../native-patches/README.md#rebuild-the-farm-cow-sdk). The DLL defaults to `native-patches/build/delirium_physics.dll` and `-PcowSdkDll` overrides it. The [0.4.0 Windows x64 ZIP](https://github.com/SpringBridgee/Delirium-physics-in-Minecraft/releases/download/v0.4.0/active-ragdoll-forge-0.4.0-windows-x64.zip) supplies notices for this route. Gradle checks the archive, original DLL, notices and replacement DLL. Without `-PstandaloneSdkZip`, Gradle resolves the ZIP from its cache or downloads it when online.

```powershell
$sdkZip = 'C:\sdk\active-ragdoll-forge-0.4.0-windows-x64.zip'
$dll = (Resolve-Path '.\native-patches\build\delirium_physics.dll').Path
$sdkArgs = @("-PstandaloneSdkZip=$sdkZip", "-PcowSdkDll=$dll")
.\gradlew.bat -p forge --offline assemble verifyPublicJar --console=plain $jdk @sdkArgs
```

**Existing compatible Forge JAR.** A compatible JAR with the farm cow SDK supplies the DLL and four SDK notices. [Gradle](../forge/standalone-sdk.gradle) checks their individual SHA-256 digests and rejects private builds. This path does not need the 0.4.0 ZIP.

```powershell
$sdkJar = 'C:\sdk\active-ragdoll-forge-0.4.2.jar'
$sdkArgs = @("-PcowSdkJar=$sdkJar")
.\gradlew.bat -p forge --offline assemble verifyPublicJar --console=plain $jdk @sdkArgs
```

The output is `forge/build/libs/active-ragdoll-forge-0.4.2.jar`. Both `assemble` and `check` run `verifyPublicJar` on the reobfuscated JAR. It verifies the pinned resources and project notices, rejecting private data, extra native libraries and GameTest fixtures.

The PowerShell shortcuts are `.\tools\build-forge.ps1 -AssembleOnly -Offline -CowSdkJar $sdkJar` and `.\tools\build-forge.ps1 -AssembleOnly -Offline -StandaloneSdkZip $sdkZip -CowSdkDll $dll`. Omit `-AssembleOnly` to include JUnit tests.

### Tests

- **Forge JUnit** tests live in `forge/src/test`. Public builds also include `forge/src/bundledTest` for SDK extraction and cache checks. Use `-p forge test` in an ASCII checkout, or `compileTestJava` and the argument-file runner with the Forge test runtime classpath when the Gradle worker cannot resolve non-ASCII paths.
- **Core tests** use the Fabric source set and its external SDK loader. Set `ACTIVERAGDOLL_CONFIG` in `tools/local.ps1` to a dedicated test directory containing only the [matching SDK](../native-patches/README.md) as `delirium_physics.dll` for a clean standalone run. Run `.\tools\run-tests.ps1` or select a class and method with `.\tools\run-tests.ps1 dev.ragdoll.nm.NmBodyTest stands`. The runner uses a Java argument file to handle non-ASCII paths on Chinese Windows. To test the [optional local profile](data-setup.md), use a separate directory and start a second JVM.
- **Forge GameTests** use the bundled SDK by default. See the [Forge build](#forge-build-forge) section below. On a fresh run, check for `Delirium Physics 100 ready (standalone`, `Rig check: 0 problem(s)` and `Get-up: built-in keyframes`.

## Delirium SDK

- [Delirium Physics](https://github.com/PVCPC/delirium-physics) provides the C API in `crates/delirium-sdk/include/delirium_physics.h`. See [the patched SDK build](../native-patches/README.md) for the native additions. `NmLib.java` declares the functions used by the physics core.
- The public Forge build compiles its SDK digest into the loader using the `generateSdkDigest` task. The [public loader](../forge/src/bundled/java/dev/ragdoll/nm/SdkLibrary.java) extracts it offline to `config/activeragdoll/natives/<SHA-256>/delirium_physics.dll`. It verifies the cache before loading, repairs a missing or damaged copy from the JAR and ignores `library=`. The optional exporter uses the same verified SDK in a separate library instance.
- The open profile initializes through `nm_build_standalone`. A complete local export uses the original loader. The SDK stores global state, so switching profiles requires a restart. Each profile has its own balance cache.
- Fabric source builds (`.\gradlew.bat build -x test`) and private Forge builds compile the [external SDK loader](../src/local/java/dev/ragdoll/nm/SdkLibrary.java). It resolves `library=` relative to the configuration directory and defaults to `delirium_physics.dll`. The published Fabric 0.3.1 release still needs its matching SDK and local export. Keep the two loaders in separate game directories.
- Pass native paths as UTF-8 byte arrays via `NmSystem.utf8`. JNA's default conversion can break non-ASCII paths.

### Get-up clips

`tools/getup-export` (Rust) reads GTA IV's `get_up_fast` clips from `anim.img` (`get_up.wad`, `get_up_back.wad`) with
the skeleton from `playerped.rpf` (`player.wft`) and writes `nm\getup.txt`. It needs Delirium's repository checked out
next to this one (`../delirium-physics`). Run `.\tools\getup-export\build-and-run.ps1 -Gta <GTAIV folder> -Config <config folder>`.

## Code layout (`src/main/java/dev/ragdoll`)

| File | What it does |
|---|---|
| `nm/NmLib.java` | the JNA interface; declare a new SDK function here, signature as in the header |
| `nm/NmSystem.java` | process-wide setup, profile selection, fitting, tuning, bone mapping and optional get-up clips |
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
- **Size:** the adult fit is about 0.7859 standalone or 0.8012 with the local character. Use the fitted scale. `nm_build_part_frame` is in NM's own metres (times the scale);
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

Keep all player exports, local DLLs, properties, caches and private builds out of the repository and public releases. The public Forge build packages one pinned SDK DLL and four verified SDK notices. The DLL includes three pinned [community replacements](../native-patches/standalone/README.md). See the [SDK source and licences](../THIRD_PARTY.md) for redistribution details.

## Forge build (`forge/`)

The Forge build targets 1.20.1 (47.2.18). The physics core (`nm/`, `physics/`, `pose/`, `entity/PoseSource`)
is the Fabric build's own source, compiled into both: keep it free of Minecraft types (`pose/V3`, `pose/Bounds`
stand in for `Vec3d` / `Box`). Everything Minecraft-facing for Forge is in `forge/src/main/java/dev/ragdoll/forge`,
in Mojang's names.

- **Build:** `.\tools\build-forge.ps1` (`-Install` copies the jar to `ACTIVERAGDOLL_FORGE_MODS`). Needs
  `ACTIVERAGDOLL_JDK17` (a full JDK 17: ForgeGradle recompiles Minecraft with it) and, with a non-ASCII user folder,
  `ACTIVERAGDOLL_GRADLE_HOME` (an ASCII path, e.g. a junction to `.gradle`): Java 17's launcher reads the worker
  classpath in the system code page.
- **GameTests** use a throwaway directory. A fresh one receives [flat world settings](../forge/gametest-server.properties) with a roof to protect undead. Never use a play instance. Run with the SDK arguments from [Setup](#setup) and choose a new absolute directory each time.
- The default run selects nine namespaces. The commands below also select the 25 duel tests. For 0.4.2, use `$base` without optional mods for 157 tests or `$full` with all four integrations for 192 tests. Selecting a missing integration should fail.
- Put a matching TaCZ JAR in `forge/libs`. Add development-mapped Hundred Years War, Better Combat, Better Mob Combat and their dependencies to the development runtime classpath for the full run. See [combat compatibility](forge-combat-compat.md) for versions. Some armed soldier scenarios require both Hundred Years War and TaCZ.

```powershell
$base = 'activeragdoll,activeragdoll_equipment,activeragdoll_swimming,activeragdoll_bloodflow,activeragdoll_animation,activeragdoll_recovery,activeragdoll_ascent,activeragdoll_leads,activeragdoll_cleanup,activeragdoll_duel'
$full = "$base,activeragdoll_tacz,activeragdoll_hyw,activeragdoll_bc,activeragdoll_hyw_bc"
$gameDir = Join-Path $PWD ("forge/build/test-" + [guid]::NewGuid())
.\gradlew.bat -p forge runGameTestServer "-PgameTestDirectory=$gameDir" "-PgameTestNamespaces=$full" $jdk @sdkArgs
```

- **Server load check** uses `-PcombatBenchmark -PgameTestNamespaces=activeragdoll_benchmark` with the same integrations in a fresh world. Use only with `runGameTestServer`. Each side has four or sixteen spearmen. `RAGDOLL_ARENA` logs the hit count and server tick times for 200 ticks after 20 warm-up ticks. Compare several runs and check the hit counts before interpreting timing. Measure client frame times separately.
- **Hit handling** uses `CombatHit` for the selected melee attack and `GunImpact` for a shot. The latter projects all pellets onto one pose. Each `BloodMarks.Batch` writes wound and armor data immediately, then sends a single snapshot when closed. Transfers and new trackers receive full snapshots immediately.

- **TACZ** (Timeless and Classics Zero, optional, reached by reflection in `compat/Tacz`): a bullet's damage goes
  through the usual damage hook, then `body/GunHits` gathers the tick's bullets per body and applies GTA IV's weapon
  reaction before the bodies step: the gun type picks the taskparams set, push and bullet force
  (`NmBody.gunShot`); a shotgun's pellets become one `nm_agent_task_shotgun` blast (`NmBody.gunShotgun`, force
  40-90: at GTA's 400 the pellets throw this body tens of metres). TACZ's headshot verdict aims the reaction at the
  physical head. Bullets crossing a lying body (or a corpse) that miss the upright vanilla hitbox are caught by
  `BodyManager.catchBullets`. The killing shot lands on the corpse.
- **Private builds** use `.\tools\build-forge.ps1 -Private` or `-PprivateConfig=<folder>`. The directory must contain `activeragdoll.properties`. The script uses `ACTIVERAGDOLL_CONFIG` and optionally copies the result to `ACTIVERAGDOLL_PRIVATE_OUT`. Gradle packages the local files under `private-config/` in `*-private.jar`. At startup `BundledConfig` restores missing files before the external loader resolves the SDK. Keep this build on your own computer.
- **Hit what you see (TACZ).** A ragdolled host's vanilla hitbox stays upright at the hips. The gun hurt event
  checks ordinary rounds against the drawn body. `catchBullets` also checks each round's previous and upcoming
  segments for hits outside the vanilla box. Explosive ammunition checks the drawn body during TACZ's own swept
  collision, so TACZ can detonate it at the impact point. Corpses respond to gunfire and explosions through impulses
  on the ragdoll.
- **Neck grab:** GTA IV's shot reaction reaches for the wound. A head hit sends the hand to the head joint at the
  jaw, which on Minecraft's big head reads as clutching the neck; GTA never shows it because its head hits kill.
  `NmBody.keepHandsOffHeadWound` turns that reach off for living hosts hit in the head (test
  `headShotDoesNotClutchTheNeck`). Forge leaves both arms free during the melee flinch and keeps the hit impulse and balance reaction.

## Checking shared sources

From the root of either worktree, pass the other worktree root to the offline PowerShell check.

```powershell
.\tools\check-shared-sources.ps1 -OtherRoot '..\other-worktree'
```

The check scans both trees for Java sources under `nm`, `physics` and `pose` plus `entity/PoseSource.java`.
It flags references to Minecraft and loader packages. `NmLib.java` and `NmBody.java` can differ for platform-specific SDK calls but must still pass the scan.
All other core files, the selected loader helpers listed in the script and the script itself must match across branches after line ending normalization.
