param(
    [Parameter(Mandatory=$true)][string]$SdkRoot,
    [string]$CargoHome,
    [string]$RustupHome,
    [switch]$Release
)
$ErrorActionPreference = 'Stop'
$source = (Resolve-Path -LiteralPath $SdkRoot).Path
if (!(Test-Path -LiteralPath (Join-Path $source '.cargo/config.toml'))) {
    throw 'Missing SDK .cargo/config.toml; building without its target flags changes physics behavior.'
}
if ($CargoHome) { $env:CARGO_HOME = (Resolve-Path -LiteralPath $CargoHome).Path; $env:PATH = "$env:CARGO_HOME\bin;$env:PATH" }
if ($RustupHome) { $env:RUSTUP_HOME = (Resolve-Path -LiteralPath $RustupHome).Path }
$binSources = Join-Path $source 'crates/delirium-sdk/src/bin'
New-Item -ItemType Directory -Force -Path $binSources | Out-Null
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'gta-export.rs') -Destination (Join-Path $binSources 'gta-export.rs') -Force
Push-Location -LiteralPath $source
try {
    # Cargo discovers .cargo/config.toml from the current directory, NOT --manifest-path.
    $cargoArgs = @('build', '--locked', '-p', 'delirium-sdk', '--lib', '--bin', 'gta-export')
    if ($Release) { $cargoArgs += '--release' }
    & cargo @cargoArgs
    if ($LASTEXITCODE -ne 0) { throw "SDK build failed: $LASTEXITCODE" }
} finally { Pop-Location }
