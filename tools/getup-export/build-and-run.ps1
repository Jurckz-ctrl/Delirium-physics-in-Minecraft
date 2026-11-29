# Builds getup-export (Rust) and writes GTA IV's get-up clips to <config>/nm/getup.txt.
# The file is made from your own copy of the game: local use only, never share it.
#
#   .\tools\getup-export\build-and-run.ps1 -Gta "C:\...\Grand Theft Auto IV\GTAIV" -Config "C:\...\config\activeragdoll"
#
# Needs Rust (rustup.rs) and delirium-physics checked out next to this repository (../delirium-physics).
# -Toolchain: optional, a portable toolchain folder (cargo, rustup, llvm-mingw, xwin-sdk) instead of an
# installed Rust + Visual Studio. Defaults come from tools/local.ps1 if it's there (see tools/local.example.ps1).
param([string]$Gta = '', [string]$Config = '', [string]$Toolchain = '')
$ErrorActionPreference = 'Continue'
$local = Join-Path $PSScriptRoot '..\local.ps1'
if (Test-Path $local) { . $local }
if (-not $Gta) { $Gta = $env:ACTIVERAGDOLL_GTA }
if (-not $Config) { $Config = $env:ACTIVERAGDOLL_CONFIG }
if (-not $Toolchain) { $Toolchain = $env:ACTIVERAGDOLL_TOOLCHAIN }
if (-not $Gta -or -not $Config) { throw 'Give -Gta (your GTA IV folder with GTAIV.exe) and -Config (the mod''s config\activeragdoll folder)' }
if ($Toolchain) {
    $env:CARGO_HOME = "$Toolchain\cargo"
    $env:RUSTUP_HOME = "$Toolchain\rustup"
    $mingw = Get-ChildItem $Toolchain -Directory -Filter 'llvm-mingw-*' | Select-Object -First 1
    $env:PATH = "$Toolchain\cargo\bin;$($mingw.FullName)\bin;$env:PATH"
    $env:CARGO_TARGET_X86_64_PC_WINDOWS_MSVC_LINKER = 'lld-link.exe'
    $env:LIB = "$Toolchain\xwin-sdk\crt\lib\x86_64;$Toolchain\xwin-sdk\sdk\lib\ucrt\x86_64;$Toolchain\xwin-sdk\sdk\lib\um\x86_64"
}
$env:CARGO_TARGET_DIR = "$env:TEMP\getup-export-target"
Push-Location $PSScriptRoot
try {
    cargo build --release
    if ($LASTEXITCODE -ne 0) { throw 'cargo build failed' }
    $nm = Join-Path $Config 'nm'
    New-Item -ItemType Directory -Force $nm | Out-Null
    & "$env:CARGO_TARGET_DIR\release\getup-export.exe" $Gta (Join-Path $nm 'getup.txt')
} finally { Pop-Location }
