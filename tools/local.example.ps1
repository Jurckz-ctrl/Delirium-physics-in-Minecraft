# Copy to tools/local.ps1 (not committed) and set your own folders. The scripts in tools/ read it.
$env:JAVA_HOME = 'C:\path\to\jdk-21'                                         # a JDK 17+
$env:ACTIVERAGDOLL_CONFIG = 'C:\path\to\.minecraft\config\activeragdoll'     # the mod's config folder (the SDK library and your exported files)
$env:ACTIVERAGDOLL_GTA = 'C:\path\to\Grand Theft Auto IV\GTAIV'              # your GTA IV folder (only getup-export needs it)
# $env:ACTIVERAGDOLL_TOOLCHAIN = 'C:\path\to\toolchain'                      # optional: a portable Rust toolchain for getup-export
