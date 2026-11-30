<h1 align="center">Delirium Physics in Minecraft</h1>

<p align="center"><b>GTA IV's Euphoria physics for Minecraft's mobs</b> · Forge 1.20.1 · <a href="README.zh-CN.md">中文说明</a></p>

<p align="center">
  <img src="docs/media/hero.gif" width="560" alt="A zombie pushed off a wall grabs the edge, hangs on, then drops and lands">
  <br>
  <sub>Pushed off a wall, it reaches for the edge and hangs on. None of this is animated.</sub>
</p>

Active ragdolls for Minecraft's humanoid mobs, driven by [Delirium Physics](https://github.com/PVCPC/delirium-physics)
(a port of the Euphoria character physics as it runs in GTA IV). The body isn't animated: its muscles keep it standing,
so a zombie balances, stumbles, braces, grabs a ledge, falls and gets back up on its own when you push it, hit it,
shoot it with an arrow or blow it up.

<table>
  <tr>
    <td width="33%"><img src="docs/media/shotgun.gif" width="100%" alt="Shotgun"><br><sub><b>Shotgun</b>: every pellet lands as one blast</sub></td>
    <td width="33%"><img src="docs/media/rifle.gif" width="100%" alt="Rifle"><br><sub><b>Rifle</b>: GTA IV's own reaction for the gun type</sub></td>
    <td width="33%"><img src="docs/media/pistol.gif" width="100%" alt="Pistol"><br><sub><b>Pistol</b>: it staggers, fights to stay up, falls</sub></td>
  </tr>
  <tr>
    <td width="33%"><img src="docs/media/tnt.gif" width="100%" alt="TNT"><br><sub><b>TNT</b>: a crowd thrown in every direction</sub></td>
    <td width="33%"><img src="docs/media/golem.gif" width="100%" alt="Iron golem"><br><sub><b>Iron golem</b>: zombies launched by its swings</sub></td>
    <td width="33%"><img src="docs/media/shove.gif" width="100%" alt="Shove"><br><sub><b>Shove</b>: it steps to catch its balance</sub></td>
  </tr>
  <tr>
    <td width="33%"><img src="docs/media/arrows.gif" width="100%" alt="Arrows"><br><sub><b>Arrows</b>: they stay stuck where they hit</sub></td>
    <td width="33%"><img src="docs/media/stairs.gif" width="100%" alt="Stairs"><br><sub><b>Stairs</b>: shot at the top, it tumbles down</sub></td>
    <td width="33%"><img src="docs/media/fire.gif" width="100%" alt="Fire"><br><sub><b>Fire</b>: burning bodies flail and collapse</sub></td>
  </tr>
</table>

<sub>Guns from <a href="https://www.curseforge.com/minecraft/mc-mods/timeless-and-classics-zero">TACZ</a> (optional). Recorded in game, cut and scaled down only.</sub>

> [!IMPORTANT]
> **You need your own copy of Grand Theft Auto IV: The Complete Edition for PC** (Steam, version 1.2.0.59). Delirium
> reads its numbers and the character from your game. Nothing of GTA IV comes with this mod, and the files you export
> from your game are for your computer only: never share them.

> [!NOTE]
> **This project is almost 100% written by AI** ([Claude Code](https://claude.com/claude-code) and Codex). The author
> doesn't program: they decide what it should do, test it in the game and report back. Expect rough edges.
> If you can code, help is very welcome: pull requests for fixes, cleanups or new features are gladly accepted.

## Status

Early and experimental (0.3.0). Minecraft 1.20.1 on Forge (the main target from now on) or Fabric, Windows x64 only.

What works (checked by headless tests; in-game feel still being tried out):

- Standing balance and stumbling; pushes, shoves and bumps; players walking into a body push it with theirs
- Hit reactions where you hit (fists, weapons), arrows that stay in the body with bleeding, explosions
- Death into a ragdoll corpse; GTA IV's own get-up from the front or the back
- Bracing against blocks while stumbling, grabbing and hanging from ledges while falling
- Bodies (dummies, living zombies, corpses) colliding with each other by body part
- Limbs drawn as smooth bending meshes; held items and armour follow the physical body
- Runs from a small numbers file once exported, so the GTA IV install can go (see [docs/install.md](docs/install.md))
- Forge only: guns from [Timeless and Classics Zero](https://www.curseforge.com/minecraft/mc-mods/timeless-and-classics-zero)
  (TACZ, optional) get GTA IV's own weapon reactions by gun type (pistol, SMG, rifle, sniper rifle), a shotgun's
  pellets land as one blast, headshots hit the head, and a body lying on the ground can still be shot
- Forge only: **skeletons** get the same body (thin limbs on their own skin), and draw their bow physically: both
  arms rise toward the target with the hands meeting in front, while the trunk stays with the balancer (no animation)

Not yet / known issues:

- Bodies have no active turning yet: walking, aiming or standing, they are slow and stiff to face a new direction
- Only **zombies** and (Forge) **skeletons** are taken over for now; other humanoids need their own body tuning
- Fabric is behind Forge: no skeletons and no TACZ there; new features land on Forge first
- A hit zombie often clutches its neck (GTA IV's reach-for-wound reaction): may be toned down
- Walking into a ragdoll pushes it like a bulldozer
- The TACZ reactions are tuned headlessly and with TACZ 1.2.0 only; in-game feel still being tried out
- Ready in the SDK but not wired up yet: catching yourself on a fall, high falls, flinching, tackles, vehicle hits
  (minecarts, boats), the player's own bump reaction
- One headless test (`standingWoundedZombieCanStepAfterAHeadHit`) sometimes fails in the full suite with a
  release-profile SDK build; the dev-profile build passes

## Playing

Download the release zip from [Releases](../../releases) and follow [docs/install.md](docs/install.md): installing,
exporting your files from GTA IV, running without the game afterwards, FAQ.

Once you've exported the files from your own GTA IV (three with delirium-room, then `numbers.kv`, which the mod
writes when it reads the game once; see [install.md](docs/install.md)), you can uninstall the game: the mod runs from
those files alone. They are your copy's data and for your use only. Don't share them, and don't use files someone else
shared. This project doesn't and won't provide them.

In game: `/ragdoll` puts a test dummy in front of you, `/ragdoll shove [strength]` shoves the bodies near you,
`/ragdoll clear` removes them.

## Developing

- [docs/dev.md](docs/dev.md): building, tests, the code's layout and the conventions learned the hard way
- [docs/data-setup.md](docs/data-setup.md): what's read from GTA IV and what each file is for

## Licence

GPL-3.0-only, see [LICENSE](LICENSE). Delirium, Fabric, Forge, JNA and the games: [THIRD_PARTY.md](THIRD_PARTY.md).
Not affiliated with or endorsed by Rockstar Games, Take-Two Interactive, NaturalMotion, Mojang or Microsoft.
