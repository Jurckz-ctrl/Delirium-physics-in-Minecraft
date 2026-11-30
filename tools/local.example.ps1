# Copy to tools/local.ps1 (not committed) and set your own folders. The scripts in tools/ read it.
$env:JAVA_HOME = 'C:\path\to\jdk-21'                                         # a JDK 17+
$env:ACTIVERAGDOLL_CONFIG = 'C:\path\to\.minecraft\config\activeragdoll'     # the mod's config folder (the SDK library and your exported files)
$env:ACTIVERAGDOLL_GTA = 'C:\path\to\Grand Theft Auto IV\GTAIV'              # your GTA IV folder (only getup-export needs it)
# $env:ACTIVERAGDOLL_TOOLCHAIN = 'C:\path\to\toolchain'                      # optional: a portable Rust toolchain for getup-export
# Forge build (tools/build-forge.ps1):
# $env:ACTIVERAGDOLL_JDK17 = 'C:\path\to\jdk-17'                          # a full JDK 17: ForgeGradle recompiles Minecraft with it
# $env:ACTIVERAGDOLL_GRADLE_HOME = 'C:\gradle-home'                         # an ASCII Gradle home if your user folder name isn't ASCII
# $env:ACTIVERAGDOLL_FORGE_MODS = 'C:\path\to\forge-instance\mods'          # where -Install copies the Forge jar
# $env:ACTIVERAGDOLL_PRIVATE_OUT = 'C:\path\to\private-backups'            # where build-forge.ps1 -Private copies your private jar
