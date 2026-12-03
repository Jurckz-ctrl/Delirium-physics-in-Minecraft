# Delirium SDK patches

Build the patched SDK from [SpringBridgee/delirium-physics at c110e0e](https://github.com/SpringBridgee/delirium-physics/commit/c110e0e). From that checkout, apply `detached-contact-routing.patch` and then `static-terrain-impact.patch` from this directory with `git apply <path-to-patch>`. Run `cargo build --locked -p delirium-sdk` from the SDK root to match the Forge dev build.

- `detached-contact-routing.patch` routes state writes and impulses to the detached articulation. It exports `nm_detached_contacts_supported`, which Forge checks before allowing new cuts.
- `static-terrain-impact.patch` reports the strongest fast contact with the static terrain mesh or fallback wall boxes from the last native step. It applies Delirium's building-impact damage formula and returns the struck part, approach speed, normal impulse, point and surface normal. Forge owns the health change and reconciles ground impacts with vanilla fall damage. Older SDKs continue to work with their existing damage behavior.
- `gta-export.rs` uses Delirium's data readers to reproduce the playroom's PC export for the in-game setup command. Run `build-sdk.ps1 -SdkRoot <patched SDK checkout>` to build both the SDK and the exporter. Pass `-PnativeSetup=<Cargo output directory>` to the Forge build, or set `ACTIVERAGDOLL_NATIVE_SETUP`. The directory must contain `delirium_physics.dll` and `gta-export.exe`. Only those two binaries enter the public JAR.

On Windows, the result is `target/debug/delirium_physics.dll`. Use it with your local Active Ragdoll configuration.
The same GTA IV exports and numbers file used by the Forge 0.3.2 SDK are compatible.

## Reproducible optional release build

`./native-patches/build-sdk.ps1 -SdkRoot <sdk-checkout>` builds a release library from the SDK root, preserving its `.cargo/config.toml` target flags. Optional CargoHome/RustupHome support a local toolchain. This does not change the upstream dev-profile recommendation above.

Cargo searches for config relative to its working directory. Build from the SDK root to preserve its x86-64-v3 flags and use hardware that supports the configured target. Apply both patches before running the script.
