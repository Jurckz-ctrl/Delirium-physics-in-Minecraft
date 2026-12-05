# Delirium SDK patches

Build the patched SDK from [SpringBridgee/delirium-physics at c110e0e](https://github.com/SpringBridgee/delirium-physics/commit/c110e0e). From that checkout, apply `detached-contact-routing.patch`, `static-terrain-impact.patch`, and `item-world-dependency.patch` from this directory in that order with `git apply <path-to-patch>`. Run the build script below to add the Forge exporter and the item physics module.

- `detached-contact-routing.patch` routes state writes and impulses to the detached articulation. It exports `nm_detached_contacts_supported`, which Forge checks before allowing new cuts.
- `static-terrain-impact.patch` reports the strongest fast contact with the static terrain mesh or fallback wall boxes from the last native step. It applies Delirium's building-impact damage formula and returns the struck part, approach speed, normal impulse, point and surface normal. Forge owns the health change and reconciles ground impacts with vanilla fall damage. Older SDKs continue to work with their existing damage behavior.
- `item-world.rs` provides the Rapier rigid-body world for dropped items. `item-world-dependency.patch` adds its Rapier dependency to the SDK crate.
- `gta-export.rs` uses Delirium's data readers to reproduce the playroom's PC export for the in-game setup command.
  The build script adds it to the SDK as `nm_export_gta_files`. Forge calls this function on a separate instance of the
  locally installed SDK while it prepares the player's files. The public mod JAR contains Java code and game resources.

On Windows, the result is `target/debug/delirium_physics.dll`. Place it in your local `config/activeragdoll` directory.
The same GTA IV exports and numbers file used by the Forge 0.3.2 SDK are compatible.

## Reproducible optional release build

`./native-patches/build-sdk.ps1 -SdkRoot <sdk-checkout>` builds the SDK library from the SDK root, preserving its `.cargo/config.toml` target flags. Optional CargoHome/RustupHome support a local toolchain. This does not change the upstream dev-profile recommendation above.

Cargo searches for config relative to its working directory. Build from the SDK root to preserve its x86-64-v3 flags and use hardware that supports the configured target. Apply the three patches before running the script.
