# Runs the mod's tests headlessly (Gradle's own test task fails under the Chinese folder name).
#   .\tools\run-tests.ps1                                   # every test class
#   .\tools\run-tests.ps1 dev.ragdoll.nm.NmBodyTest         # one class
#   .\tools\run-tests.ps1 dev.ragdoll.nm.NmBodyTest stands  # one test
#
# Needs JAVA_HOME (a JDK 17+). The physics tests load the SDK library and your exported files from
# ACTIVERAGDOLL_CONFIG (default: run/config/activeragdoll). Set both in tools/local.ps1 (not committed),
# see tools/local.example.ps1.
param([string]$Class = '', [string]$Test = '')
$ErrorActionPreference = 'Continue'   # javac/gradle notes on stderr aren't failures; exit codes are checked
$local = Join-Path $PSScriptRoot 'local.ps1'
if (Test-Path $local) { . $local }
if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to a JDK 17+ (or in tools/local.ps1)' }
$root = Split-Path $PSScriptRoot -Parent
$out = Join-Path $root 'build\testrunner'
New-Item -ItemType Directory -Force $out | Out-Null
Push-Location $root
try {
    # compile main + tests, then write the test runtime classpath (UTF-8) via the printTestCp task
    & .\gradlew.bat compileTestJava --console=plain -q
    if ($LASTEXITCODE -ne 0) { throw 'compile failed' }
    $env:CP_OUT = Join-Path $out 'cp.txt'
    & .\gradlew.bat printTestCp --console=plain -q
    $cp = [IO.File]::ReadAllText($env:CP_OUT, [Text.Encoding]::UTF8).Trim()
    # the classpath is long: pass it in argfiles. The java launcher reads them in the system code page
    # (GBK here), javac (JDK 18+) in UTF-8.
    $arg = Join-Path $out 'cp.arg'
    $argc = Join-Path $out 'cp-javac.arg'
    $cpq = ("$out;$cp") -replace '\\', '\\'
    [IO.File]::WriteAllText($arg, "-cp `"$cpq`"", [Text.Encoding]::GetEncoding(936))
    [IO.File]::WriteAllText($argc, "-cp `"$cpq`"", (New-Object Text.UTF8Encoding $false))
    & "$env:JAVA_HOME\bin\javac.exe" "@$argc" -encoding UTF-8 -d $out (Join-Path $PSScriptRoot 'testrunner\dev\ragdoll\physics\Run.java')
    if ($LASTEXITCODE -ne 0) { throw 'runner compile failed' }
    $classes = if ($Class) { @($Class) } else { @('dev.ragdoll.nm.NmBodyTest', 'dev.ragdoll.nm.BundledConfigTest', 'dev.ragdoll.client.LimbMeshTest', 'dev.ragdoll.body.WoundsTest') }
    $failed = 0
    foreach ($c in $classes) {
        if ($Test) { & "$env:JAVA_HOME\bin\java.exe" "@$arg" dev.ragdoll.physics.Run $c $Test }
        else { & "$env:JAVA_HOME\bin\java.exe" "@$arg" dev.ragdoll.physics.Run $c }
        $failed += $LASTEXITCODE
    }
    "failures: $failed"
} finally { Pop-Location }
