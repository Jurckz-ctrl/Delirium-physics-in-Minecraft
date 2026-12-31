# Builds the Forge jar: forge\build\libs\active-ragdoll-forge-<version>.jar
#   .\tools\build-forge.ps1            # build
#   .\tools\build-forge.ps1 -AssembleOnly  # skip tests, retain the public archive checks
#   .\tools\build-forge.ps1 -CowSdkJar C:\sdk\active-ragdoll-forge-0.4.2.jar -Offline
#   .\tools\build-forge.ps1 -CowSdkDll C:\sdk\delirium_physics.dll -StandaloneSdkZip C:\sdk\active-ragdoll-forge-0.4.0-windows-x64.zip
#   .\tools\build-forge.ps1 -Install   # build and copy into $env:ACTIVERAGDOLL_FORGE_MODS
#   .\tools\build-forge.ps1 -Private   # for personal backups only. Embeds ACTIVERAGDOLL_CONFIG and
#                                      # copies to ACTIVERAGDOLL_PRIVATE_OUT if set. Never share it.
#
# Needs JAVA_HOME (a JDK 17+, runs Gradle and compiles the mod) and ACTIVERAGDOLL_JDK17 (a full JDK 17:
# ForgeGradle recompiles Minecraft with it). Set them in tools/local.ps1 (see tools/local.example.ps1).
# With a non-ASCII user folder, also set ACTIVERAGDOLL_GRADLE_HOME to an ASCII path (a junction to
# your .gradle folder works): Java 17's launcher reads the worker classpath in the system code page.
param(
    [switch]$Install,
    [switch]$Private,
    [switch]$AssembleOnly,
    [string]$StandaloneSdkZip,
    [string]$CowSdkJar,
    [string]$CowSdkDll,
    [switch]$Offline
)
$ErrorActionPreference = 'Continue'
$local = Join-Path $PSScriptRoot 'local.ps1'
if (Test-Path $local) { . $local }
if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to a JDK 17+ (or in tools/local.ps1)' }
if (-not $env:ACTIVERAGDOLL_JDK17) { throw 'Set ACTIVERAGDOLL_JDK17 to a JDK 17 folder (or in tools/local.ps1)' }
if ($env:ACTIVERAGDOLL_GRADLE_HOME) { $env:GRADLE_USER_HOME = $env:ACTIVERAGDOLL_GRADLE_HOME }
if ($Private -and -not $env:ACTIVERAGDOLL_CONFIG) { throw 'Set ACTIVERAGDOLL_CONFIG to your config\activeragdoll folder' }
if ($Private -and ($StandaloneSdkZip -or $CowSdkJar -or $CowSdkDll)) { throw 'SDK inputs apply only to public builds' }
if ($CowSdkDll -and $CowSdkJar) { throw 'Choose either -CowSdkJar or -CowSdkDll, not both.' }
if ($StandaloneSdkZip) { $StandaloneSdkZip = (Get-Item -LiteralPath $StandaloneSdkZip -ErrorAction Stop).FullName }
if ($CowSdkJar) { $CowSdkJar = (Get-Item -LiteralPath $CowSdkJar -ErrorAction Stop).FullName }
if ($CowSdkDll) { $CowSdkDll = (Get-Item -LiteralPath $CowSdkDll -ErrorAction Stop).FullName }
$root = Split-Path $PSScriptRoot -Parent
Push-Location $root
try {
    $task = if ($AssembleOnly) { 'assemble' } else { 'build' }
    $gradleArgs = @('-p', 'forge', $task, '--console=plain', "-Porg.gradle.java.installations.paths=$env:ACTIVERAGDOLL_JDK17")
    if ($Offline) { $gradleArgs += '--offline' }
    if ($CowSdkJar) { $gradleArgs += "-PcowSdkJar=$CowSdkJar" }
    if ($CowSdkDll) { $gradleArgs += "-PcowSdkDll=$CowSdkDll" }
    if ($Private) { $gradleArgs += "-PprivateConfig=$env:ACTIVERAGDOLL_CONFIG" }
    if ($StandaloneSdkZip) { $gradleArgs += "-PstandaloneSdkZip=$StandaloneSdkZip" }
    & .\gradlew.bat @gradleArgs
    if ($LASTEXITCODE -ne 0) { throw 'Forge build failed' }
    # An incremental build can leave older releases in libs. Select this version explicitly.
    $props = ConvertFrom-StringData (Get-Content -Raw -LiteralPath 'forge\gradle.properties')
    $suffix = if ($Private) { '-private' } else { '' }
    $name = "$($props.archives_base_name)-$($props.mod_version)$suffix.jar"
    $jar = Get-Item -LiteralPath (Join-Path $root "forge\build\libs\$name") -ErrorAction Stop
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
        & (Join-Path $PSScriptRoot 'install-forge.ps1') -JarPath $jar.FullName -ModsDirectory $env:ACTIVERAGDOLL_FORGE_MODS
    }
} finally { Pop-Location }
