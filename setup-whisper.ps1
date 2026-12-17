$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
$ThirdParty = Join-Path $Root 'third_party'
$Target = Join-Path $ThirdParty 'whisper.cpp'
$WhisperCommit = 'c331e9ca30b539cb5104150cabd654b6d6cd011c'
$WhisperRemote = 'https://github.com/ggml-org/whisper.cpp.git'

if (-not (Get-Command git -ErrorAction SilentlyContinue)) {
    throw 'Install Git for Windows first.'
}

New-Item -ItemType Directory -Force -Path $ThirdParty | Out-Null

if (-not (Test-Path (Join-Path $Target '.git'))) {
    if (Test-Path $Target) {
        Remove-Item -Recurse -Force $Target
    }
    git init $Target
    if ($LASTEXITCODE -ne 0) { throw 'Could not initialize the whisper.cpp source folder.' }
    git -C $Target remote add origin $WhisperRemote
    if ($LASTEXITCODE -ne 0) { throw 'Could not configure the whisper.cpp remote.' }
}

git -C $Target fetch --depth 1 origin $WhisperCommit
if ($LASTEXITCODE -ne 0) { throw "Could not fetch pinned whisper.cpp commit $WhisperCommit." }

git -C $Target checkout --detach FETCH_HEAD
if ($LASTEXITCODE -ne 0) { throw "Could not check out pinned whisper.cpp commit $WhisperCommit." }

if (-not (Test-Path (Join-Path $Target 'CMakeLists.txt'))) {
    throw 'The pinned whisper.cpp source is incomplete.'
}

Write-Host "whisper.cpp source pinned to $WhisperCommit." -ForegroundColor Green
Write-Host 'Install Android NDK 27.2.12479018 and CMake 3.22.1, then run .\build-apks.ps1 -WithWhisper.'
