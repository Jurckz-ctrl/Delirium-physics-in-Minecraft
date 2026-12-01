# Installs a built Forge JAR and keeps the previous JARs outside the game's mods directory.
param(
    [Parameter(Mandatory = $true)][string]$JarPath,
    [Parameter(Mandatory = $true)][string]$ModsDirectory
)

$ErrorActionPreference = 'Stop'
$jar = Get-Item -LiteralPath $JarPath
$mods = Get-Item -LiteralPath $ModsDirectory
$modPattern = '^active-ragdoll-forge-[\w.+-]+\.jar$'
if ($jar.PSIsContainer -or $jar.Name -notmatch $modPattern) { throw "Not an Active Ragdoll Forge JAR: $JarPath" }
if (!$mods.PSIsContainer) { throw "Not a mods directory: $ModsDirectory" }

Add-Type -AssemblyName System.IO.Compression.FileSystem
$archive = [IO.Compression.ZipFile]::OpenRead($jar.FullName)
try {
    if (!$archive.GetEntry('META-INF/mods.toml') -or !$archive.GetEntry('dev/ragdoll/forge/RagdollForge.class')) {
        throw "The Forge JAR is missing mod metadata or its entry point: $JarPath"
    }
} finally { $archive.Dispose() }

$hash = (Get-FileHash -LiteralPath $jar.FullName -Algorithm SHA256).Hash
$destination = Join-Path $mods.FullName $jar.Name
$backupRoot = Join-Path $mods.Parent.FullName 'mod-backups\active-ragdoll'
[void][IO.Directory]::CreateDirectory($backupRoot)
$lock = [IO.File]::Open((Join-Path $backupRoot 'install.lock'), 'OpenOrCreate', 'ReadWrite', 'None')
try {
    $previous = @(Get-ChildItem -LiteralPath $mods.FullName -File | Where-Object { $_.Name -match $modPattern })
    if ($previous.Count -eq 1 -and $previous[0].FullName -eq $destination -and
            (Get-FileHash -LiteralPath $destination -Algorithm SHA256).Hash -eq $hash) {
        "Already installed: $destination (SHA-256 $hash)"
        return
    }

    $backup = Join-Path $backupRoot ([guid]::NewGuid().ToString('N'))
    [void][IO.Directory]::CreateDirectory($backup)
    $staged = Join-Path $backup 'incoming.pending'
    [IO.File]::Copy($jar.FullName, $staged)
    if ((Get-FileHash -LiteralPath $staged -Algorithm SHA256).Hash -ne $hash) { throw 'Staged JAR checksum mismatch' }

    $backedUp = @()
    $published = $false
    try {
        foreach ($file in $previous) {
            $saved = Join-Path $backup $file.Name
            [IO.File]::Move($file.FullName, $saved)
            $backedUp += $file
        }
        [IO.File]::Move($staged, $destination)
        $published = $true
        if ((Get-FileHash -LiteralPath $destination -Algorithm SHA256).Hash -ne $hash) {
            throw 'Installed JAR checksum mismatch'
        }
    } catch {
        try {
            if ($published) { [IO.File]::Move($destination, $staged) }
            foreach ($file in $backedUp) {
                [IO.File]::Move((Join-Path $backup $file.Name), $file.FullName)
            }
        } catch {
            throw "Could not restore the previous install. Backup files are in $backup. $_"
        }
        throw
    }

    "Installed: $destination (SHA-256 $hash)"
    if ($backedUp.Count -gt 0) { "Previous JARs: $backup" }
} finally { $lock.Dispose() }
