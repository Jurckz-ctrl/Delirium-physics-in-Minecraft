# Builds the Forge jar: forge\build\libs\active-ragdoll-forge-<version>.jar
#   .\tools\build-forge.ps1            # build
#   .\tools\build-forge.ps1 -Install   # build and copy into $env:ACTIVERAGDOLL_FORGE_MODS
#   .\tools\build-forge.ps1 -Private   # your private build: your config folder ($env:ACTIVERAGDOLL_CONFIG) inside
#                                      # the jar, so it runs with no GTA IV install and no config folder. Copied to
#                                      # $env:ACTIVERAGDOLL_PRIVATE_OUT if set. For your own computer only: never share it.
#
# Needs JAVA_HOME (a JDK 17+, runs Gradle and compiles the mod) and ACTIVERAGDOLL_JDK17 (a full JDK 17:
# ForgeGradle recompiles Minecraft with it). Set them in tools/local.ps1 (see tools/local.example.ps1).
# With a non-ASCII user folder, also set ACTIVERAGDOLL_GRADLE_HOME to an ASCII path (a junction to
# your .gradle folder works): Java 17's launcher reads the worker classpath in the system code page.
param([switch]$Install, [switch]$Private)
$ErrorActionPreference = 'Continue'
$local = Join-Path $PSScriptRoot 'local.ps1'
if (Test-Path $local) { . $local }
if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to a JDK 17+ (or in tools/local.ps1)' }
if (-not $env:ACTIVERAGDOLL_JDK17) { throw 'Set ACTIVERAGDOLL_JDK17 to a JDK 17 folder (or in tools/local.ps1)' }
if ($env:ACTIVERAGDOLL_GRADLE_HOME) { $env:GRADLE_USER_HOME = $env:ACTIVERAGDOLL_GRADLE_HOME }
if ($Private -and -not $env:ACTIVERAGDOLL_CONFIG) { throw 'Set ACTIVERAGDOLL_CONFIG to your config\activeragdoll folder' }
$root = Split-Path $PSScriptRoot -Parent
Push-Location $root
try {
    $gradleArgs = @('-p', 'forge', 'clean', 'build', '--console=plain', "-Porg.gradle.java.installations.paths=$env:ACTIVERAGDOLL_JDK17")
    if ($Private) { $gradleArgs += "-PprivateConfig=$env:ACTIVERAGDOLL_CONFIG" }
    & .\gradlew.bat @gradleArgs
    if ($LASTEXITCODE -ne 0) { throw 'Forge build failed' }
    $pattern = if ($Private) { 'active-ragdoll-forge-*-private.jar' } else { 'active-ragdoll-forge-*.jar' }
    $jar = Get-ChildItem (Join-Path $root 'forge\build\libs') -Filter $pattern |
            Where-Object { $_.Name -notmatch 'sources|slim' -and ($Private -or $_.Name -notmatch 'private') } |
            Sort-Object LastWriteTime | Select-Object -Last 1
    "built: $($jar.FullName)"
    if ($Private -and $env:ACTIVERAGDOLL_PRIVATE_OUT) {
        New-Item -ItemType Directory -Force $env:ACTIVERAGDOLL_PRIVATE_OUT | Out-Null
        # "私人-" (private-), spelled as code points: Windows PowerShell reads this script in the system code page
        $name = [string][char]0x79C1 + [char]0x4EBA + '-' + ($jar.Name -replace '-private\.jar$', '.jar')
        Copy-Item $jar.FullName (Join-Path $env:ACTIVERAGDOLL_PRIVATE_OUT $name) -Force
        "private copy: $(Join-Path $env:ACTIVERAGDOLL_PRIVATE_OUT $name)"
    }
    if ($Install) {
        if (-not $env:ACTIVERAGDOLL_FORGE_MODS) { throw 'Set ACTIVERAGDOLL_FORGE_MODS to the Forge instance mods folder' }
        Get-ChildItem $env:ACTIVERAGDOLL_FORGE_MODS -Filter '*active-ragdoll-forge-*.jar' | Remove-Item -Confirm:$false
        Copy-Item $jar.FullName $env:ACTIVERAGDOLL_FORGE_MODS
        "installed into $env:ACTIVERAGDOLL_FORGE_MODS"
    }
} finally { Pop-Location }
