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
$sdkSources = Join-Path $source 'crates/delirium-sdk/src'
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'gta-export.rs') -Destination (Join-Path $sdkSources 'gta_export.rs') -Force
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'item-world.rs') -Destination (Join-Path $sdkSources 'item_world.rs') -Force
$libSource = Join-Path $sdkSources 'lib.rs'
foreach ($module in 'gta_export', 'item_world') {
    if (-not (Select-String -LiteralPath $libSource -SimpleMatch "mod $module;" -Quiet)) {
        Add-Content -LiteralPath $libSource -Value "`nmod $module;"
    }
}
Push-Location -LiteralPath $source
try {
    # Cargo discovers .cargo/config.toml from the current directory, NOT --manifest-path.
    $cargoArgs = @('build', '--locked', '-p', 'delirium-sdk', '--lib')
    if ($Release) { $cargoArgs += '--release' }
    & cargo @cargoArgs
    if ($LASTEXITCODE -ne 0) { throw "SDK build failed: $LASTEXITCODE" }
} finally { Pop-Location }
