# Licences and credits

## This mod

The mod (`active-ragdoll-<version>.jar`) and the tools in this repository are licensed under the **GNU General Public
License version 3 only** (GPL-3.0-only), see [LICENSE](LICENSE). The source of every release is this repository's tag
of that version.

## Delirium

The mod drives **Delirium Physics** by PVCPC (https://github.com/PVCPC/delirium-physics), GPL-3.0-only, through its C
SDK (`delirium_physics.dll`) loaded at run time with JNA. `tools/getup-export` links Delirium's `delirium` and
`delirium-data` crates. The Forge setup exporter (`gta-export.exe`) links the same crates and uses the PC
export logic from `delirium-room`. Its source and build steps are in [native-patches](native-patches/README.md).

The `delirium_physics.dll` in Forge v0.3.4 and v0.3.5 is Delirium **0.9.3**, built from the numbers-file source at
c110e0e with the detached-part impulse routing and static terrain impact patches. The source and build steps are
documented alongside the patches. Forge v0.3.3 included the detached-part routing patch. Delirium is a
reverse-engineered port of NaturalMotion's Euphoria as it runs in GTA IV.
[SDK source](https://github.com/SpringBridgee/delirium-physics/commit/c110e0ebb47d6abcd203e2e8eb0ba3009a8336b6) · [Patches and build instructions](native-patches/README.md)

## Fabric, Forge and JNA

- **Fabric Loader** and **Fabric API** (https://fabricmc.net), Apache License 2.0
- **Minecraft Forge** (https://minecraftforge.net), LGPL 2.1, for the Forge build (`active-ragdoll-forge-<version>.jar`)
- **Timeless and Classics Zero** (TACZ) is optional and reached at run time only: nothing of it comes with this mod
- **JNA** (https://github.com/java-native-access/jna), Apache License 2.0 / LGPL 2.1; the copy that comes with
  Minecraft is used

## Games

- **Grand Theft Auto IV** is Rockstar Games'. No files of it, and nothing made from them, come with this mod: every
  file Delirium needs is exported or read from your own copy, on your computer, and must not be shared.
- **Minecraft** is Mojang's and Microsoft's.
- NaturalMotion and euphoria are NaturalMotion's.

This mod and Delirium aren't affiliated with or endorsed by Rockstar Games, Take-Two Interactive, NaturalMotion,
Mojang or Microsoft.
