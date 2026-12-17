param([switch]$SkipWhisper, [switch]$SkipFunctionGemma)
$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$ModelDir = Join-Path $Root 'models\downloaded'
New-Item -ItemType Directory -Force -Path $ModelDir | Out-Null
function Download-Model([string]$Url, [string]$Path) {
    if (Test-Path $Path) { Write-Host "Already exists: $Path"; return }
    Write-Host "Downloading $([IO.Path]::GetFileName($Path)) ..." -ForegroundColor Cyan
    Invoke-WebRequest -Uri $Url -OutFile $Path
    if ((Get-Item $Path).Length -lt 1000000) { Remove-Item $Path -Force; throw "Downloaded file is unexpectedly small: $Path" }
    $hash = (Get-FileHash $Path -Algorithm SHA256).Hash.ToLowerInvariant()
    Write-Host "SHA256 $hash" -ForegroundColor DarkGray
}
if (-not $SkipFunctionGemma) {
    # Community LiteRT-LM conversion of Google's FunctionGemma 270M; inspect its model card/license before use.
    Download-Model 'https://huggingface.co/soniqo/FunctionGemma-270M-LiteRT-LM/resolve/main/model.litertlm' (Join-Path $ModelDir 'functiongemma-270m.litertlm')
}
if (-not $SkipWhisper) {
    $whisper = Join-Path $ModelDir 'ggml-tiny.en.bin'
    Download-Model 'https://huggingface.co/ggerganov/whisper.cpp/resolve/0b364b566045a405be7225ee1e415a073e04da77/ggml-tiny.en.bin' $whisper
    $expected = '921e4cf8686fdd993dcd081a5da5b6c365bfde1162e72b08d75ac75289920b1f'
    $actual = (Get-FileHash $whisper -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($actual -ne $expected) { throw "Whisper model checksum mismatch. Expected $expected but got $actual" }
}
Write-Host "`nModel downloads completed in $ModelDir" -ForegroundColor Green
Write-Host 'YOLO26n is exported separately by running .\scripts\export-yolo26n.ps1.'
Write-Host 'Copy these files to the Redmi with .\scripts\push-models.ps1 after connecting ADB.'
