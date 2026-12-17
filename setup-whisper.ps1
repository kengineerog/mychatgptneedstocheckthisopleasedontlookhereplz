$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
$ThirdParty = Join-Path $Root 'third_party'
$Target = Join-Path $ThirdParty 'whisper.cpp'
if (-not (Get-Command git -ErrorAction SilentlyContinue)) { throw 'Install Git for Windows first.' }
New-Item -ItemType Directory -Force -Path $ThirdParty | Out-Null
if (Test-Path (Join-Path $Target '.git')) {
    git -C $Target pull --ff-only
    if ($LASTEXITCODE -ne 0) { throw 'Could not update whisper.cpp.' }
} else {
    git clone --depth 1 https://github.com/ggml-org/whisper.cpp.git $Target
    if ($LASTEXITCODE -ne 0) { throw 'Could not clone whisper.cpp.' }
}
Write-Host 'whisper.cpp source is ready.' -ForegroundColor Green
Write-Host 'Install Android NDK 27.2.12479018 and CMake 3.22.1, then run .\build-apks.ps1 -WithWhisper.'
