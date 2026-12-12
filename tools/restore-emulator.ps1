$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$dest = Join-Path $root 'vendor/fm1-emu'
if (Test-Path (Join-Path $dest 'crates/fm1-core/Cargo.toml')) { Write-Host 'Emulator bereits vorhanden.'; exit 0 }
$tmp = Join-Path ([System.IO.Path]::GetTempPath()) ('hexenwerk-' + [guid]::NewGuid().ToString())
try {
    git clone --no-checkout https://github.com/criapix/fm1droid.git $tmp
    if ($LASTEXITCODE -ne 0) { throw 'Git clone fehlgeschlagen' }
    git -C $tmp checkout 8facf8221a5bc38a9bba1eddb3f2e7d8c3dca3db
    if ($LASTEXITCODE -ne 0) { throw 'Upstream-Revision nicht erreichbar' }
    git -C $tmp submodule update --init --recursive vendor/fm1-emu
    if ($LASTEXITCODE -ne 0) { throw 'Emulator konnte nicht geladen werden' }
    New-Item -ItemType Directory -Force $dest | Out-Null
    Get-ChildItem (Join-Path $tmp 'vendor/fm1-emu') -Force | Where-Object { $_.Name -ne '.git' } | Copy-Item -Destination $dest -Recurse -Force
    if (!(Test-Path (Join-Path $dest 'crates/fm1-core/Cargo.toml'))) { throw 'Emulator fehlt' }
    Write-Host 'Emulator wiederhergestellt.'
} finally { if (Test-Path $tmp) { Remove-Item $tmp -Recurse -Force } }
